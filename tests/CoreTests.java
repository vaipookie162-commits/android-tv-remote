import com.vaipookie.tvremote.CertHelper;
import com.vaipookie.tvremote.ProtoWire;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;

public final class CoreTests {
    public static void main(String[] args) throws Exception {
        testProtoWireVarintAndFraming();
        testProtoWireAsciiCoverage();
        testCertHelperGenerateAndPairingSecret();
        testIrCommandAliases();
        System.out.println("ALL_JAVA_CORE_TESTS_PASSED");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static void testProtoWireVarintAndFraming() throws Exception {
        long[] vals = {0L, 1L, 127L, 128L, 300L, 16384L, Integer.MAX_VALUE};
        for (long v : vals) {
            byte[] enc = ProtoWire.encodeVarint(v);
            byte[] framed = ProtoWire.frameMessage(enc);
            byte[] out = ProtoWire.readVarintDelimitedFrame(new ByteArrayInputStream(framed));
            assertTrue(out.length == enc.length, "Varint roundtrip length mismatch for " + v);
        }

        byte[] keyMsg = ProtoWire.buildRemoteKeyInject(ProtoWire.resolveKeycode("DPAD_UP"), ProtoWire.DIR_SHORT);
        assertTrue(ProtoWire.parseFields(keyMsg).size() == 1, "Key inject field count");
        byte[] imeMsg = ProtoWire.buildRemoteImeText("hello tv", 3, 7);
        assertTrue(ProtoWire.parseFields(imeMsg).size() == 1, "IME batch field count");
        assertTrue(ProtoWire.resolveKeycode("KEYCODE_TV_INPUT") == 178, "TV_INPUT keycode");
        assertTrue(ProtoWire.resolveKeycode("ALL_APPS") == 284, "ALL_APPS keycode");
    }

    private static void testProtoWireAsciiCoverage() {
        for (int cp = 32; cp <= 126; cp++) {
            char ch = (char) cp;
            boolean mapped = ProtoWire.CHAR_TO_KEY.containsKey(ch)
                    || ProtoWire.SHIFT_CHAR_MAP.containsKey(ch);
            assertTrue(mapped, "Printable ASCII char missing from ProtoWire maps: " + ch + " (" + cp + ")");
        }
    }

    private static void testCertHelperGenerateAndPairingSecret() throws Exception {
        File tmpDir1 = Files.createTempDirectory("tvremote-cert-c").toFile();
        File tmpDir2 = Files.createTempDirectory("tvremote-cert-s").toFile();
        try {
            CertHelper client = CertHelper.loadOrCreate(tmpDir1, "Liquid TV Remote");
            CertHelper server = CertHelper.loadOrCreate(tmpDir2, "atvremote/mock/Mock Sony TV/AA:BB:CC:DD:EE:FF");
            assertTrue(client.clientCert != null && client.clientKey != null, "Client cert/key created");

            String[] clientInfo = CertHelper.extractNameAndMac(client.clientCert);
            assertTrue("Liquid TV Remote".equals(clientInfo[0]), "Extracted CN mismatch: " + clientInfo[0]);
            String[] serverInfo = CertHelper.extractNameAndMac(server.clientCert);
            assertTrue("Mock Sony TV".equals(serverInfo[0]), "TV name mismatch: " + serverInfo[0]);
            assertTrue("AA:BB:CC:DD:EE:FF".equals(serverInfo[1]), "TV MAC mismatch: " + serverInfo[1]);

            RSAPublicKey cPub = (RSAPublicKey) client.clientCert.getPublicKey();
            RSAPublicKey sPub = (RSAPublicKey) server.clientCert.getPublicKey();
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            sha.update(CertHelper.unsignedBigEndian(cPub.getModulus()));
            sha.update(CertHelper.unsignedBigEndian(cPub.getPublicExponent()));
            sha.update(CertHelper.unsignedBigEndian(sPub.getModulus()));
            sha.update(CertHelper.unsignedBigEndian(sPub.getPublicExponent()));
            sha.update(new byte[]{0x12, 0x34});
            byte[] expected = sha.digest();
            String validPin = String.format("%02X1234", expected[0] & 0xFF);
            byte[] got = CertHelper.computePairingSecret(client.clientCert, server.clientCert, validPin);
            assertTrue(java.util.Arrays.equals(expected, got), "Pairing secret SHA-256 mismatch");

            String badPin = ((expected[0] & 0xFF) == 0 ? "FF" : "00") + "1234";
            try {
                CertHelper.computePairingSecret(client.clientCert, server.clientCert, badPin);
                throw new AssertionError("Wrong PIN should throw IllegalArgumentException");
            } catch (IllegalArgumentException expectedErr) {
                // Expected
            }

            Method segMethod = CertHelper.class.getDeclaredMethod("extractFriendlySegment", String.class);
            segMethod.setAccessible(true);
            assertTrue("Living Room TV".equals(segMethod.invoke(null, "atvremote/darcy/Living Room TV/AA:BB:CC:11:22:33")),
                    "Slash path extraction failed");
            assertTrue("AA:BB:CC:11:22:33".equals(segMethod.invoke(null, "AA:BB:CC:11:22:33")),
                    "Single MAC segment expected");
        } finally {
            for (File dir : new File[]{tmpDir1, tmpDir2}) {
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) f.delete();
                }
                dir.delete();
            }
        }
    }

    private static void testIrCommandAliases() throws Exception {
        Class<?> irCls = Class.forName("com.vaipookie.tvremote.IrBlasterManager");
        Method m = irCls.getDeclaredMethod("normalizeIrCommand", String.class);
        m.setAccessible(true);
        assertTrue("MUTE".equals(m.invoke(null, "KEYCODE_VOLUME_MUTE")), "VOLUME_MUTE alias");
        assertTrue("VOL_UP".equals(m.invoke(null, "VOLUME_UP")), "VOLUME_UP alias");
        assertTrue("VOL_DOWN".equals(m.invoke(null, "volume_down")), "volume_down alias");
        assertTrue("CH_UP".equals(m.invoke(null, "CHANNEL_UP")), "CHANNEL_UP alias");
        assertTrue("CH_DOWN".equals(m.invoke(null, "CHANNEL_DOWN")), "CHANNEL_DOWN alias");
        assertTrue("INPUT".equals(m.invoke(null, "TV_INPUT")), "TV_INPUT alias");
    }
}
