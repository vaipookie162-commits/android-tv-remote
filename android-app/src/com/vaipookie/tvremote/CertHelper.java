package com.vaipookie.tvremote;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509TrustManager;

/**
 * Pure-Java 2048-bit RSA self-signed X.509 certificate generator, ASN.1 DER helper,
 * and mutual-TLS SSLContext factory for Android TV Remote v2 (zero external JARs).
 */
public final class CertHelper {
    private static final Pattern MAC_RE = Pattern.compile("([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5})");
    private static final byte[] OID_COMMON_NAME = new byte[]{0x55, 0x04, 0x03};   // 2.5.4.3
    private static final byte[] OID_DN_QUALIFIER = new byte[]{0x55, 0x04, 0x2E};  // 2.5.4.46

    public final X509Certificate clientCert;
    public final PrivateKey clientKey;

    private CertHelper(X509Certificate cert, PrivateKey key) {
        this.clientCert = cert;
        this.clientKey = key;
    }

    public static CertHelper loadOrCreate(File dir, String commonName) throws Exception {
        if (!dir.exists()) dir.mkdirs();
        File certFile = new File(dir, "client_cert.der");
        File keyFile = new File(dir, "client_key.pk8");

        if (certFile.exists() && keyFile.exists()) {
            try {
                byte[] certBytes = readFile(certFile);
                byte[] keyBytes = readFile(keyFile);
                CertificateFactory cf = CertificateFactory.getInstance("X.509");
                X509Certificate cert = (X509Certificate) cf.generateCertificate(new ByteArrayInputStream(certBytes));
                PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
                return new CertHelper(cert, key);
            } catch (Exception ignored) {
                // Regenerate below if corrupted
            }
        }

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        byte[] certDer = buildSelfSignedV3Cert(kp, commonName);
        byte[] keyDer = kp.getPrivate().getEncoded();

        writeFile(certFile, certDer);
        writeFile(keyFile, keyDer);

        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        X509Certificate cert = (X509Certificate) cf.generateCertificate(new ByteArrayInputStream(certDer));
        return new CertHelper(cert, kp.getPrivate());
    }

    public SSLContext createMutualTlsContext() throws Exception {
        X509ExtendedKeyManager km = new X509ExtendedKeyManager() {
            private final String alias = "atvremote";

            @Override
            public String[] getClientAliases(String keyType, java.security.Principal[] issuers) {
                return new String[]{alias};
            }

            @Override
            public String chooseClientAlias(String[] keyType, java.security.Principal[] issuers, Socket socket) {
                return alias;
            }

            @Override
            public String chooseEngineClientAlias(String[] keyType, java.security.Principal[] issuers, javax.net.ssl.SSLEngine engine) {
                return alias;
            }

            @Override
            public String[] getServerAliases(String keyType, java.security.Principal[] issuers) {
                return null;
            }

            @Override
            public String chooseServerAlias(String keyType, java.security.Principal[] issuers, Socket socket) {
                return null;
            }

            @Override
            public X509Certificate[] getCertificateChain(String alias) {
                return new X509Certificate[]{clientCert};
            }

            @Override
            public PrivateKey getPrivateKey(String alias) {
                return clientKey;
            }
        };

        TrustManager tm = new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) {}
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {}
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };

        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(new KeyManager[]{km}, new TrustManager[]{tm}, null);
        return ctx;
    }

    public static byte[] computePairingSecret(X509Certificate clientCert, X509Certificate serverCert, String pairingCode) throws Exception {
        String code = pairingCode == null ? "" : pairingCode.replaceAll("[\\s-]+", "").toUpperCase(Locale.US);
        if (code.length() != 6) {
            throw new IllegalArgumentException("PIN must be exactly 6 hex characters");
        }
        byte[] pinBytes = hexToBytes(code);
        RSAPublicKey cPub = (RSAPublicKey) clientCert.getPublicKey();
        RSAPublicKey sPub = (RSAPublicKey) serverCert.getPublicKey();

        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(unsignedBigEndian(cPub.getModulus()));
        sha.update(unsignedBigEndian(cPub.getPublicExponent()));
        sha.update(unsignedBigEndian(sPub.getModulus()));
        sha.update(unsignedBigEndian(sPub.getPublicExponent()));
        sha.update(pinBytes, 1, 2);
        byte[] digest = sha.digest();

        if ((digest[0] & 0xFF) != (pinBytes[0] & 0xFF)) {
            throw new IllegalArgumentException("Incorrect PIN '" + code + "' — check the code on TV and try again");
        }
        return digest;
    }

    public static String[] extractNameAndMac(X509Certificate cert) {
        String name = "";
        String mac = "";
        try {
            byte[] encoded = cert.getSubjectX500Principal().getEncoded();
            DerTlv root = readDerTlv(encoded, 0);
            if (root.tag != 0x30) return new String[]{"", ""};

            String cnVal = "";
            String dnVal = "";
            int rdnPos = 0;
            while (rdnPos < root.value.length) {
                DerTlv rdn = readDerTlv(root.value, rdnPos);
                rdnPos = rdn.nextOffset;
                if (rdn.tag != 0x31) continue;
                int atvPos = 0;
                while (atvPos < rdn.value.length) {
                    DerTlv atv = readDerTlv(rdn.value, atvPos);
                    atvPos = atv.nextOffset;
                    if (atv.tag != 0x30) continue;
                    DerTlv oidTlv = readDerTlv(atv.value, 0);
                    if (oidTlv.tag != 0x06 || oidTlv.nextOffset >= atv.value.length) continue;
                    DerTlv valTlv = readDerTlv(atv.value, oidTlv.nextOffset);
                    String strVal = decodeAsn1String(valTlv);
                    if (mac.isEmpty()) {
                        Matcher mm = MAC_RE.matcher(strVal);
                        if (mm.find()) {
                            mac = mm.group(1).toUpperCase(Locale.US);
                        }
                    }
                    if (Arrays.equals(oidTlv.value, OID_COMMON_NAME)) {
                        cnVal = strVal;
                    } else if (Arrays.equals(oidTlv.value, OID_DN_QUALIFIER)) {
                        dnVal = strVal;
                    }
                }
            }

            String dnName = extractFriendlySegment(dnVal);
            if (!dnName.isEmpty() && !MAC_RE.matcher(dnName).matches()) {
                name = dnName;
            } else {
                String cnName = extractFriendlySegment(cnVal);
                if (!cnName.isEmpty() && !MAC_RE.matcher(cnName).matches()) {
                    name = cnName;
                }
            }
        } catch (Exception ignored) {
        }
        return new String[]{name.trim(), mac};
    }

    private static String extractFriendlySegment(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";
        String[] segs = trimmed.split("/");
        if (segs.length >= 2) {
            String tail = segs[segs.length - 1].trim();
            if (MAC_RE.matcher(tail).matches()) {
                return segs[segs.length - 2].trim();
            }
            return tail;
        }
        return trimmed;
    }

    private static final class DerTlv {
        final int tag;
        final byte[] value;
        final int nextOffset;

        DerTlv(int tag, byte[] value, int nextOffset) {
            this.tag = tag;
            this.value = value;
            this.nextOffset = nextOffset;
        }
    }

    private static DerTlv readDerTlv(byte[] data, int offset) {
        if (offset >= data.length) throw new IllegalArgumentException("Unexpected end of DER data");
        int tag = data[offset++] & 0xFF;
        if ((tag & 0x1F) == 0x1F) {
            while (offset < data.length && (data[offset] & 0x80) != 0) {
                offset++;
            }
            if (offset >= data.length) throw new IllegalArgumentException("Truncated DER tag");
            offset++;
        }
        if (offset >= data.length) throw new IllegalArgumentException("Truncated DER length");
        int firstLen = data[offset++] & 0xFF;
        int len;
        if ((firstLen & 0x80) != 0) {
            int count = firstLen & 0x7F;
            if (count == 0 || count > 4 || offset + count > data.length) {
                throw new IllegalArgumentException("Invalid DER length");
            }
            len = 0;
            for (int i = 0; i < count; i++) {
                len = (len << 8) | (data[offset++] & 0xFF);
            }
        } else {
            len = firstLen;
        }
        if (len < 0 || offset + len > data.length) {
            throw new IllegalArgumentException("DER value exceeds bounds");
        }
        byte[] val = new byte[len];
        System.arraycopy(data, offset, val, 0, len);
        return new DerTlv(tag, val, offset + len);
    }

    private static String decodeAsn1String(DerTlv tlv) {
        if (tlv.tag == 0x1E) {
            return new String(tlv.value, StandardCharsets.UTF_16BE);
        }
        return new String(tlv.value, StandardCharsets.UTF_8);
    }

    public static byte[] unsignedBigEndian(BigInteger val) {
        byte[] raw = val.toByteArray();
        if (raw.length > 1 && raw[0] == 0) {
            byte[] out = new byte[raw.length - 1];
            System.arraycopy(raw, 1, out, 0, out.length);
            return out;
        }
        return raw;
    }

    private static byte[] hexToBytes(String s) {
        if (s.length() % 2 != 0) throw new IllegalArgumentException("Odd hex string");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(s.charAt(i * 2), 16);
            int lo = Character.digit(s.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("PIN must contain only hex characters (0-9, A-F)");
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    // ---- Pure-Java ASN.1 DER Self-Signed X.509 v3 Generator ----

    private static byte[] buildSelfSignedV3Cert(KeyPair kp, String cn) throws Exception {
        // sha256WithRSAEncryption: 1.2.840.113549.1.1.11 + NULL
        byte[] sha256RsaAlg = derSeq(concat(
                derTlv(0x06, new byte[]{0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x0b}),
                new byte[]{0x05, 0x00}
        ));

        byte[] cnAttr = derSeq(concat(
                derTlv(0x06, new byte[]{0x55, 0x04, 0x03}),
                derTlv(0x0C, cn.getBytes(StandardCharsets.UTF_8))
        ));
        byte[] name = derSeq(derTlv(0x31, cnAttr));

        byte[] notBefore = derTlv(0x17, "250101000000Z".getBytes(StandardCharsets.US_ASCII));
        byte[] notAfter = derTlv(0x17, "361231235959Z".getBytes(StandardCharsets.US_ASCII));
        byte[] validity = derSeq(concat(notBefore, notAfter));

        // BasicConstraints CA:TRUE, pathlen:0
        byte[] bcVal = derSeq(concat(new byte[]{0x01, 0x01, (byte) 0xFF}, derInt(0)));
        byte[] bcExt = derSeq(concat(
                derTlv(0x06, new byte[]{0x55, 0x1d, 0x13}),
                derTlv(0x04, bcVal)
        ));
        // SubjectAltName DNS:cn
        byte[] sanVal = derSeq(derTlv(0x82, cn.getBytes(StandardCharsets.US_ASCII)));
        byte[] sanExt = derSeq(concat(
                derTlv(0x06, new byte[]{0x55, 0x1d, 0x11}),
                derTlv(0x04, sanVal)
        ));
        byte[] extensions = derTlv(0xA3, derSeq(concat(bcExt, sanExt)));

        byte[] tbs = derSeq(concat(
                derTlv(0xA0, derInt(2)), // v3
                derInt(1000),
                sha256RsaAlg,
                name,
                validity,
                name,
                kp.getPublic().getEncoded(),
                extensions
        ));

        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(kp.getPrivate());
        sig.update(tbs);
        byte[] sigBytes = sig.sign();

        byte[] bitSig = new byte[1 + sigBytes.length];
        bitSig[0] = 0;
        System.arraycopy(sigBytes, 0, bitSig, 1, sigBytes.length);

        return derSeq(concat(tbs, sha256RsaAlg, derTlv(0x03, bitSig)));
    }

    private static byte[] derSeq(byte[] content) {
        return derTlv(0x30, content);
    }

    private static byte[] derInt(int v) {
        byte[] b = BigInteger.valueOf(v).toByteArray();
        return derTlv(0x02, b);
    }

    private static byte[] derTlv(int tag, byte[] content) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        int len = content.length;
        if (len < 128) {
            out.write(len);
        } else {
            byte[] lb = BigInteger.valueOf(len).toByteArray();
            int start = lb[0] == 0 ? 1 : 0;
            int count = lb.length - start;
            out.write(0x80 | count);
            out.write(lb, start, count);
        }
        out.write(content, 0, content.length);
        return out.toByteArray();
    }

    private static byte[] concat(byte[]... arrays) {
        int total = 0;
        for (byte[] a : arrays) total += a.length;
        byte[] out = new byte[total];
        int pos = 0;
        for (byte[] a : arrays) {
            System.arraycopy(a, 0, out, pos, a.length);
            pos += a.length;
        }
        return out;
    }

    private static byte[] readFile(File f) throws Exception {
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int n = fis.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            return buf;
        }
    }

    private static void writeFile(File f, byte[] data) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(data);
        }
    }
}
