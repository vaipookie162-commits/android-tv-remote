package com.vaipookie.tvremote;

import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocket;

/**
 * Android TV Remote v2 client over mutual TLS:
 * - Polo pairing session on port 6467 (HEX 6-char PIN + SHA-256 verification)
 * - Persistent control session on port 6466 with ping/pong keepalive and auto-reconnect
 * - Key inject, IME & keystroke text entry, app deep-link launch, and macro execution.
 */
public final class TvRemoteManager {

    public interface StateListener {
        void onStateChanged(JSONObject state);
    }

    public interface EventCallbacks {
        void onError(String message);
        void onStoreSynced();
    }

    private final CertHelper certHelper;
    private final AppStore store;
    private final StateListener listener;
    private final EventCallbacks callbacks;

    private final Object pairingLock = new Object();
    private SSLSocket pairingSocket;
    private BufferedInputStream pairingIn;
    private BufferedOutputStream pairingOut;
    private X509Certificate pairingServerCert;
    private String pairingHost = "";
    private int pairingPort = 6467;
    private String pairingTvName = "";
    private String pairingTvMac = "";

    private final Object connLock = new Object();
    private final Object writeLock = new Object();
    private final Object macroLock = new Object();

    private volatile boolean wantConnected = false;
    private volatile boolean ready = false;
    private volatile int generation = 0;
    private Thread connThread;
    private SSLSocket controlSocket;
    private BufferedOutputStream controlOut;

    private volatile String host = "";
    private volatile String name = "";
    private volatile String mac = "";
    private volatile int apiPort = 6466;
    private volatile boolean enableIme = true;

    private volatile String status = "disconnected";
    private volatile boolean isOn = false;
    private volatile String currentApp = "";
    private volatile int volumeLevel = 0;
    private volatile int volumeMax = 0;
    private volatile boolean volumeMuted = false;
    private volatile String imeLabel = "";
    private volatile String imeValue = "";
    private volatile JSONObject deviceInfo = new JSONObject();
    private volatile String lastError = "";
    private volatile int supportedFeatures = 0;

    private volatile int activeFeatures = 0;
    private volatile int imeCounter = 0;
    private volatile int fieldCounter = 0;
    private volatile boolean hasImeCounter = false;
    private volatile boolean hasFieldCounter = false;

    public TvRemoteManager(CertHelper certHelper, AppStore store, StateListener listener) {
        this(certHelper, store, listener, null);
    }

    public TvRemoteManager(CertHelper certHelper, AppStore store, StateListener listener, EventCallbacks callbacks) {
        this.certHelper = certHelper;
        this.store = store;
        this.listener = listener;
        this.callbacks = callbacks;
    }

    public JSONObject getStateJson() {
        JSONObject obj = new JSONObject();
        try {
            obj.put("host", host);
            obj.put("name", name);
            obj.put("mac", mac);
            obj.put("status", status);
            obj.put("is_on", isOn);
            obj.put("current_app", currentApp);

            JSONObject vol = new JSONObject();
            vol.put("level", volumeLevel);
            vol.put("max", volumeMax);
            vol.put("muted", volumeMuted);
            obj.put("volume", vol);

            JSONObject ime = new JSONObject();
            ime.put("label", imeLabel);
            ime.put("value", imeValue);
            obj.put("ime", ime);

            obj.put("device_info", deviceInfo != null ? deviceInfo : new JSONObject());
            obj.put("last_error", lastError);
            obj.put("supported_features", supportedFeatures);
        } catch (JSONException ignored) {
        }
        return obj;
    }

    private void emitState() {
        if (listener != null) {
            listener.onStateChanged(getStateJson());
        }
    }

    // ---- Pairing ----

    public void cancelPairing() {
        synchronized (pairingLock) {
            closePairingLocked();
            pairingHost = "";
            pairingTvName = "";
            pairingTvMac = "";
        }
    }

    public JSONObject startPairing(String targetHost, int targetPairPort) throws Exception {
        String h = targetHost == null ? "" : targetHost.trim();
        if (h.isEmpty()) throw new IllegalArgumentException("TV host IP is required");
        int p = targetPairPort > 0 ? targetPairPort : 6467;

        // Pause any colliding background control reconnect loop to the same TV during pairing
        if (wantConnected && h.equals(this.host)) {
            disconnect();
        }

        synchronized (pairingLock) {
            closePairingLocked();
            try { Thread.sleep(100); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            SSLContext ctx = certHelper.createMutualTlsContext();
            Socket raw = new Socket();
            try {
                raw.connect(new InetSocketAddress(h, p), 8000);
                SSLSocket ssl = (SSLSocket) ctx.getSocketFactory().createSocket(raw, h, p, true);
                ssl.setSoTimeout(12000);
                ssl.startHandshake();

                Certificate[] certs = ssl.getSession().getPeerCertificates();
                if (certs == null || certs.length == 0 || !(certs[0] instanceof X509Certificate)) {
                    throw new IOException("TV did not present an X.509 certificate");
                }
                X509Certificate serverCert = (X509Certificate) certs[0];
                String[] info = CertHelper.extractNameAndMac(serverCert);

                BufferedInputStream in = new BufferedInputStream(ssl.getInputStream());
                BufferedOutputStream out = new BufferedOutputStream(ssl.getOutputStream());

                this.pairingSocket = ssl;
                this.pairingIn = in;
                this.pairingOut = out;
                this.pairingServerCert = serverCert;
                this.pairingHost = h;
                this.pairingPort = p;
                this.pairingTvName = info[0];
                this.pairingTvMac = info[1];

                String clientName = (Build.MODEL != null && !Build.MODEL.isEmpty()) ? Build.MODEL : "Android Remote";
                writeFramed(out, ProtoWire.buildPairingRequest(clientName));

                while (true) {
                    byte[] frame = ProtoWire.readVarintDelimitedFrame(in);
                    List<ProtoWire.Field> fields = ProtoWire.parseFields(frame);
                    int msgStatus = 0;
                    String payloadType = "";
                    String ackServerName = "";
                    for (ProtoWire.Field f : fields) {
                        if (f.num == 2 && f.wireType == 0) {
                            msgStatus = (int) f.varintVal;
                        } else if (f.num == 11 && f.wireType == 2 && f.bytesVal != null) {
                            payloadType = "request_ack";
                            for (ProtoWire.Field sf : ProtoWire.parseFields(f.bytesVal)) {
                                if (sf.num == 1 && sf.wireType == 2) ackServerName = sf.asString();
                            }
                        } else if (f.num == 20 && f.wireType == 2) {
                            payloadType = "options";
                        } else if (f.num == 31 && f.wireType == 2) {
                            payloadType = "config_ack";
                        }
                    }
                    if (msgStatus != ProtoWire.STATUS_OK) {
                        throw new IllegalStateException("TV returned pairing error status " + msgStatus);
                    }
                    if ("request_ack".equals(payloadType)) {
                        if (!ackServerName.isEmpty() && pairingTvName.isEmpty()) {
                            pairingTvName = ackServerName;
                        }
                        writeFramed(out, ProtoWire.buildPairingOptionsHex());
                    } else if ("options".equals(payloadType)) {
                        writeFramed(out, ProtoWire.buildPairingConfigHex());
                    } else if ("config_ack".equals(payloadType)) {
                        ssl.setSoTimeout(90000);
                        JSONObject tv = new JSONObject();
                        tv.put("host", pairingHost);
                        tv.put("name", !pairingTvName.isEmpty() ? pairingTvName : "Android TV (" + pairingHost + ")");
                        tv.put("mac", pairingTvMac);
                        JSONObject res = new JSONObject();
                        res.put("ok", true);
                        res.put("tv", tv);
                        return res;
                    } else {
                        throw new IllegalStateException("Unexpected pairing step from TV");
                    }
                }
            } catch (Exception e) {
                closePairingLocked();
                throw e;
            }
        }
    }

    public JSONObject finishPairing(String pin, int targetApiPort, int targetPairPort, String customName)
            throws Exception {
        synchronized (pairingLock) {
            if (pairingSocket == null || pairingSocket.isClosed() || pairingServerCert == null
                    || pairingIn == null || pairingOut == null) {
                throw new IllegalStateException("No active pairing session — tap Pair again");
            }
            // Validate and compute proof BEFORE closing socket so PIN typos can be retried cleanly
            byte[] secret;
            try {
                secret = CertHelper.computePairingSecret(certHelper.clientCert, pairingServerCert, pin);
            } catch (IllegalArgumentException e) {
                throw e;
            }
            try {
                writeFramed(pairingOut, ProtoWire.buildPairingSecret(secret));

                pairingSocket.setSoTimeout(12000);
                byte[] frame = ProtoWire.readVarintDelimitedFrame(pairingIn);
                int msgStatus = 0;
                boolean hasSecretAck = false;
                for (ProtoWire.Field f : ProtoWire.parseFields(frame)) {
                    if (f.num == 2 && f.wireType == 0) msgStatus = (int) f.varintVal;
                    if (f.num == 41 && f.wireType == 2) hasSecretAck = true;
                }
                if (msgStatus != ProtoWire.STATUS_OK || !hasSecretAck) {
                    throw new IllegalArgumentException("TV rejected PIN (status " + msgStatus + ")");
                }

                JSONObject existing = store.getDevice(pairingHost);
                boolean keepIme = existing == null || existing.optBoolean("enable_ime", true);
                String devName = (customName != null && !customName.trim().isEmpty())
                        ? customName.trim()
                        : (!pairingTvName.isEmpty() ? pairingTvName
                            : (existing != null && !existing.optString("name", "").isEmpty()
                                ? existing.optString("name") : "Android TV (" + pairingHost + ")"));
                int aPort = targetApiPort > 0 ? targetApiPort : 6466;
                int pPort = targetPairPort > 0 ? targetPairPort : pairingPort;

                JSONObject dev = new JSONObject();
                dev.put("host", pairingHost);
                dev.put("name", devName);
                dev.put("mac", pairingTvMac);
                dev.put("api_port", aPort);
                dev.put("pair_port", pPort);
                dev.put("paired", true);
                dev.put("enable_ime", keepIme);

                JSONObject saved = store.upsertDevice(dev);
                store.setActiveHost(pairingHost);
                String h = pairingHost;
                String m = pairingTvMac;
                closePairingLocked();
                pairingHost = "";
                pairingTvName = "";
                pairingTvMac = "";

                connect(h, aPort, devName, m, keepIme);

                JSONObject res = new JSONObject();
                res.put("ok", true);
                res.put("device", saved);
                return res;
            } finally {
                closePairingLocked();
            }
        }
    }

    private void closePairingLocked() {
        if (pairingSocket != null) {
            try { pairingSocket.close(); } catch (IOException ignored) {}
        }
        pairingSocket = null;
        pairingIn = null;
        pairingOut = null;
        pairingServerCert = null;
    }

    // ---- Persistent Control Session ----

    public void connect(String targetHost, int targetPort, String devName, String devMac, boolean ime) {
        if (targetHost == null || targetHost.trim().isEmpty()) return;
        cancelPairing();
        disconnectInternal(false);
        synchronized (connLock) {
            this.host = targetHost.trim();
            this.apiPort = targetPort > 0 ? targetPort : 6466;
            this.name = (devName != null && !devName.isEmpty()) ? devName : "Android TV (" + this.host + ")";
            this.mac = devMac != null ? devMac : "";
            this.enableIme = ime;
            this.status = "connecting";
            this.isOn = false;
            this.currentApp = "";
            this.volumeLevel = 0;
            this.volumeMax = 0;
            this.volumeMuted = false;
            this.deviceInfo = new JSONObject();
            this.supportedFeatures = 0;
            this.activeFeatures = 0;
            this.imeCounter = 0;
            this.fieldCounter = 0;
            this.hasImeCounter = false;
            this.hasFieldCounter = false;
            this.imeLabel = "";
            this.imeValue = "";
            this.lastError = "";
            this.ready = false;
            this.wantConnected = true;
            final int myGen = ++this.generation;
            emitState();

            connThread = new Thread(() -> runConnectionLoop(myGen), "atv-ctrl-" + myGen);
            connThread.setDaemon(true);
            connThread.start();
        }
    }

    public void updateDeviceMetadata(String devName, String devMac) {
        synchronized (connLock) {
            if (devName != null && !devName.trim().isEmpty()) {
                this.name = devName.trim();
            }
            if (devMac != null) {
                this.mac = devMac.trim().toUpperCase();
            }
        }
        emitState();
    }

    public void disconnect() {
        disconnectInternal(true);
    }

    private void disconnectInternal(boolean emitStateAfter) {
        Thread oldThread;
        SSLSocket oldSock;
        synchronized (connLock) {
            wantConnected = false;
            ready = false;
            generation++;
            oldThread = connThread;
            oldSock = controlSocket;
            connThread = null;
            controlSocket = null;
            controlOut = null;
            volumeLevel = 0;
            volumeMax = 0;
            volumeMuted = false;
            deviceInfo = new JSONObject();
            supportedFeatures = 0;
            activeFeatures = 0;
            imeCounter = 0;
            fieldCounter = 0;
            hasImeCounter = false;
            hasFieldCounter = false;
            host = "";
            name = "";
            mac = "";
            currentApp = "";
            imeLabel = "";
            imeValue = "";
            lastError = "";
        }
        if (oldSock != null) {
            try { oldSock.close(); } catch (IOException ignored) {}
        }
        if (oldThread != null && oldThread != Thread.currentThread()) {
            oldThread.interrupt();
        }
        status = "disconnected";
        isOn = false;
        if (emitStateAfter) {
            emitState();
        }
    }

    private void runConnectionLoop(int myGen) {
        long backoffMs = 1500;
        while (wantConnected && generation == myGen) {
            SSLSocket ssl = null;
            boolean wasReadyThisAttempt = false;
            try {
                status = "connecting";
                lastError = "";
                emitState();

                SSLContext ctx = certHelper.createMutualTlsContext();
                Socket raw = new Socket();
                raw.connect(new InetSocketAddress(host, apiPort), 8000);
                ssl = (SSLSocket) ctx.getSocketFactory().createSocket(raw, host, apiPort, true);
                ssl.setSoTimeout(35000);
                ssl.startHandshake();

                try {
                    Certificate[] certs = ssl.getSession().getPeerCertificates();
                    if (certs != null && certs.length > 0 && certs[0] instanceof X509Certificate) {
                        String[] info = CertHelper.extractNameAndMac((X509Certificate) certs[0]);
                        boolean changed = false;
                        if (!info[0].isEmpty() && (name.isEmpty() || name.startsWith("Android TV ("))) {
                            name = info[0];
                            changed = true;
                        }
                        if (!info[1].isEmpty() && mac.isEmpty()) {
                            mac = info[1];
                            changed = true;
                        }
                        if (changed) {
                            persistPeerIdentityToExistingDevice();
                        }
                    }
                } catch (Throwable ignored) {
                }

                synchronized (connLock) {
                    if (!wantConnected || generation != myGen) {
                        ssl.close();
                        return;
                    }
                    controlSocket = ssl;
                    controlOut = new BufferedOutputStream(ssl.getOutputStream());
                }

                backoffMs = 1500;
                readControlLoop(myGen, new BufferedInputStream(ssl.getInputStream()));
                wasReadyThisAttempt = ready;
            } catch (SSLException e) {
                wasReadyThisAttempt = ready;
                if (wantConnected && generation == myGen) {
                    status = "error";
                    isOn = false;
                    lastError = "TLS rejected by TV — re-pair may be needed";
                    emitState();
                }
            } catch (Exception e) {
                wasReadyThisAttempt = ready;
                if (wantConnected && generation == myGen) {
                    status = "connecting";
                    isOn = false;
                    String detail = e.getMessage();
                    lastError = wasReadyThisAttempt
                            ? "Reconnecting..."
                            : ("Reconnecting" + (detail != null && !detail.isEmpty() ? " (" + detail + ")" : "..."));
                    emitState();
                }
            } finally {
                synchronized (connLock) {
                    if (generation == myGen) ready = false;
                    if (controlSocket == ssl) {
                        controlSocket = null;
                        controlOut = null;
                    }
                }
                if (ssl != null) {
                    try { ssl.close(); } catch (IOException ignored) {}
                }
            }

            if (!wantConnected || generation != myGen) break;
            long waitMs = wasReadyThisAttempt ? 350L : backoffMs;
            try {
                Thread.sleep(waitMs);
            } catch (InterruptedException ignored) {
                break;
            }
            backoffMs = wasReadyThisAttempt ? 1500L : Math.min((long) (backoffMs * 1.6), 10000L);
        }
    }

    private void readControlLoop(int myGen, BufferedInputStream in) throws IOException {
        int requested = ProtoWire.FEATURE_PING
                | ProtoWire.FEATURE_KEY
                | ProtoWire.FEATURE_POWER
                | ProtoWire.FEATURE_VOLUME
                | ProtoWire.FEATURE_APP_LINK
                | (enableIme ? ProtoWire.FEATURE_IME : 0);
        hasImeCounter = false;
        hasFieldCounter = false;

        while (wantConnected && generation == myGen) {
            byte[] frame;
            try {
                frame = ProtoWire.readVarintDelimitedFrame(in);
            } catch (SocketTimeoutException timeout) {
                throw new IOException("Keepalive timeout");
            }
            List<ProtoWire.Field> top = ProtoWire.parseFields(frame);
            for (ProtoWire.Field f : top) {
                if (f.wireType != 2 || f.bytesVal == null) continue;
                switch (f.num) {
                    case 1: // remote_configure
                        handleRemoteConfigure(f.bytesVal, requested);
                        break;
                    case 2: // remote_set_active
                        sendControlFrame(ProtoWire.buildRemoteSetActive(activeFeatures));
                        break;
                    case 3: // remote_error
                        handleRemoteError(f.bytesVal);
                        break;
                    case 8: // remote_ping_request
                        int val1 = 0;
                        for (ProtoWire.Field sf : ProtoWire.parseFields(f.bytesVal)) {
                            if (sf.num == 1 && sf.wireType == 0) val1 = (int) sf.varintVal;
                        }
                        sendControlFrame(ProtoWire.buildRemotePingResponse(val1));
                        break;
                    case 20: // remote_ime_key_inject
                        handleImeKeyInject(f.bytesVal);
                        break;
                    case 21: // remote_ime_batch_edit
                        handleImeBatchEdit(f.bytesVal);
                        break;
                    case 22: // remote_ime_show_request
                        handleImeShowRequest(f.bytesVal);
                        break;
                    case 40: // remote_start
                        boolean started = false;
                        for (ProtoWire.Field sf : ProtoWire.parseFields(f.bytesVal)) {
                            if (sf.num == 1 && sf.wireType == 0) started = sf.varintVal != 0;
                        }
                        status = "connected";
                        isOn = started;
                        lastError = "";
                        ready = true;
                        syncPairedStatusInStore();
                        emitState();
                        break;
                    case 50: // remote_set_volume_level
                        handleVolume(f.bytesVal);
                        break;
                    default:
                        break;
                }
            }
        }
    }

    private void handleRemoteConfigure(byte[] payload, int requested) throws IOException {
        int code1 = 0;
        JSONObject info = new JSONObject();
        for (ProtoWire.Field sf : ProtoWire.parseFields(payload)) {
            if (sf.num == 1 && sf.wireType == 0) {
                code1 = (int) sf.varintVal;
            } else if (sf.num == 2 && sf.wireType == 2 && sf.bytesVal != null) {
                for (ProtoWire.Field df : ProtoWire.parseFields(sf.bytesVal)) {
                    if (df.wireType == 2) {
                        try {
                            if (df.num == 1) info.put("model", df.asString());
                            else if (df.num == 2) info.put("vendor", df.asString());
                            else if (df.num == 5) info.put("package_name", df.asString());
                            else if (df.num == 6) info.put("sw_version", df.asString());
                        } catch (JSONException ignored) {
                        }
                    }
                }
            }
        }
        deviceInfo = info;
        supportedFeatures = code1;
        activeFeatures = requested & (code1 != 0 ? code1 : requested);
        sendControlFrame(ProtoWire.buildRemoteConfigure(activeFeatures));
    }

    private void handleImeKeyInject(byte[] payload) throws IOException {
        for (ProtoWire.Field sf : ProtoWire.parseFields(payload)) {
            if (sf.num == 1 && sf.wireType == 2 && sf.bytesVal != null) {
                for (ProtoWire.Field af : ProtoWire.parseFields(sf.bytesVal)) {
                    if (af.num == 1 && af.wireType == 0) {
                        imeCounter = (int) af.varintVal;
                        hasImeCounter = true;
                    } else if (af.num == 12 && af.wireType == 2) {
                        String pkg = af.asString();
                        if (!pkg.isEmpty()) {
                            if (!pkg.equals(currentApp)) {
                                imeLabel = "";
                                imeValue = "";
                            }
                            currentApp = pkg;
                        }
                    }
                }
            } else if (sf.num == 2 && sf.wireType == 2 && sf.bytesVal != null) {
                parseTextFieldStatus(sf.bytesVal);
            }
        }
        emitState();
    }

    private void handleImeBatchEdit(byte[] payload) throws IOException {
        for (ProtoWire.Field sf : ProtoWire.parseFields(payload)) {
            if (sf.num == 1 && sf.wireType == 0 && !hasImeCounter) {
                imeCounter = (int) sf.varintVal;
            } else if (sf.num == 2 && sf.wireType == 0 && !hasFieldCounter) {
                fieldCounter = (int) sf.varintVal;
            }
        }
    }

    private void handleImeShowRequest(byte[] payload) throws IOException {
        for (ProtoWire.Field sf : ProtoWire.parseFields(payload)) {
            if (sf.num == 2 && sf.wireType == 2 && sf.bytesVal != null) {
                parseTextFieldStatus(sf.bytesVal);
            }
        }
        emitState();
    }

    private void parseTextFieldStatus(byte[] payload) throws IOException {
        fieldCounter = 0;
        imeLabel = "";
        imeValue = "";
        for (ProtoWire.Field tf : ProtoWire.parseFields(payload)) {
            if (tf.num == 1 && tf.wireType == 0) {
                fieldCounter = (int) tf.varintVal;
            } else if (tf.num == 2 && tf.wireType == 2) {
                imeValue = tf.asString();
            } else if (tf.num == 6 && tf.wireType == 2) {
                imeLabel = tf.asString();
            }
        }
        hasFieldCounter = true;
    }

    private void handleVolume(byte[] payload) throws IOException {
        volumeLevel = 0;
        volumeMax = 0;
        volumeMuted = false;
        for (ProtoWire.Field sf : ProtoWire.parseFields(payload)) {
            if (sf.num == 6 && sf.wireType == 0) volumeMax = (int) sf.varintVal;
            else if (sf.num == 7 && tfOk(sf)) volumeLevel = (int) sf.varintVal;
            else if (sf.num == 8 && sf.wireType == 0) volumeMuted = sf.varintVal != 0;
        }
        emitState();
    }

    private static boolean tfOk(ProtoWire.Field f) {
        return f.wireType == 0;
    }

    private void sendControlFrame(byte[] payload) throws IOException {
        synchronized (writeLock) {
            BufferedOutputStream out = controlOut;
            if (out == null) throw new IOException("TV is not connected");
            writeFramed(out, payload);
        }
    }

    private static void writeFramed(BufferedOutputStream out, byte[] payload) throws IOException {
        out.write(ProtoWire.frameMessage(payload));
        out.flush();
    }

    // ---- Commands ----

    public void sendKey(String key, String direction) throws IOException {
        if (!ready) throw new IOException("Not connected to TV yet");
        int kc = ProtoWire.resolveKeycode(key);
        int dr = ProtoWire.resolveDirection(direction);
        sendControlFrame(ProtoWire.buildRemoteKeyInject(kc, dr));
    }

    public void sendText(String text, String mode) throws IOException {
        if (!ready) throw new IOException("Not connected to TV yet");
        if (text == null || text.isEmpty()) return;

        if ("ime".equalsIgnoreCase(mode) && enableIme && (activeFeatures & ProtoWire.FEATURE_IME) != 0) {
            sendControlFrame(ProtoWire.buildRemoteImeText(text, imeCounter, fieldCounter));
            return;
        }

        int shiftKc = ProtoWire.resolveKeycode("SHIFT_LEFT");
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ProtoWire.SHIFT_CHAR_MAP.containsKey(ch) || (ch >= 'A' && ch <= 'Z')) {
                String targetName = ProtoWire.SHIFT_CHAR_MAP.containsKey(ch)
                        ? ProtoWire.SHIFT_CHAR_MAP.get(ch)
                        : String.valueOf(ch);
                int kc = ProtoWire.resolveKeycode(targetName);
                sendControlFrame(ProtoWire.buildRemoteKeyInject(shiftKc, ProtoWire.DIR_START_LONG));
                sendControlFrame(ProtoWire.buildRemoteKeyInject(kc, ProtoWire.DIR_SHORT));
                sendControlFrame(ProtoWire.buildRemoteKeyInject(shiftKc, ProtoWire.DIR_END_LONG));
            } else if (ProtoWire.CHAR_TO_KEY.containsKey(ch)) {
                int kc = ProtoWire.resolveKeycode(ProtoWire.CHAR_TO_KEY.get(ch));
                sendControlFrame(ProtoWire.buildRemoteKeyInject(kc, ProtoWire.DIR_SHORT));
            } else if (enableIme && (activeFeatures & ProtoWire.FEATURE_IME) != 0) {
                sendControlFrame(ProtoWire.buildRemoteImeText(String.valueOf(ch), imeCounter, fieldCounter));
            } else {
                throw new IOException("Character cannot be sent without IME support: " + ch);
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private void persistPeerIdentityToExistingDevice() {
        String h = host == null ? "" : host.trim();
        if (h.isEmpty()) return;
        JSONObject existing = store.getDevice(h);
        if (existing == null) return;
        boolean needSave = (!mac.isEmpty() && existing.optString("mac", "").isEmpty())
                || (!name.isEmpty() && !name.startsWith("Android TV (")
                    && (existing.optString("name", "").isEmpty()
                        || existing.optString("name", "").equals(h)
                        || existing.optString("name", "").startsWith("Android TV (")));
        if (!needSave) return;
        try {
            JSONObject patch = new JSONObject();
            patch.put("host", h);
            if (!mac.isEmpty() && existing.optString("mac", "").isEmpty()) patch.put("mac", mac);
            if (!name.isEmpty() && !name.startsWith("Android TV (")) patch.put("name", name);
            store.upsertDevice(patch);
            if (callbacks != null) callbacks.onStoreSynced();
        } catch (JSONException ignored) {
        }
    }

    private void syncPairedStatusInStore() {
        String h = host == null ? "" : host.trim();
        if (h.isEmpty()) return;
        JSONObject existing = store.getDevice(h);
        boolean needSave = existing == null || !existing.optBoolean("paired", false)
                || (!mac.isEmpty() && existing.optString("mac", "").isEmpty())
                || (!name.isEmpty() && !name.startsWith("Android TV (")
                    && (existing.optString("name", "").isEmpty()
                        || existing.optString("name", "").equals(h)
                        || existing.optString("name", "").startsWith("Android TV (")));
        if (!needSave) return;
        try {
            JSONObject patch = new JSONObject();
            patch.put("host", h);
            patch.put("paired", true);
            patch.put("api_port", apiPort);
            patch.put("enable_ime", enableIme);
            if (!mac.isEmpty()) patch.put("mac", mac);
            if (!name.isEmpty() && !name.startsWith("Android TV (")) patch.put("name", name);
            store.upsertDevice(patch);
            if (store.getActiveHost().isEmpty()) {
                store.setActiveHost(h);
            }
            if (callbacks != null) callbacks.onStoreSynced();
        } catch (JSONException ignored) {
        }
    }

    private void handleRemoteError(byte[] payload) {
        String failedLink = "";
        try {
            for (ProtoWire.Field sf : ProtoWire.parseFields(payload)) {
                if (sf.num == 2 && sf.wireType == 2 && sf.bytesVal != null) {
                    for (ProtoWire.Field mf : ProtoWire.parseFields(sf.bytesVal)) {
                        if (mf.num == 90 && mf.wireType == 2 && mf.bytesVal != null) {
                            for (ProtoWire.Field af : ProtoWire.parseFields(mf.bytesVal)) {
                                if (af.num == 1 && af.wireType == 2) failedLink = af.asString();
                            }
                        }
                    }
                }
            }
        } catch (IOException ignored) {
        }
        String msg = !failedLink.isEmpty()
                ? "TV could not open app link (" + failedLink + ")"
                : "TV could not perform remote command";
        lastError = msg;
        emitState();
        if (callbacks != null) {
            callbacks.onError(msg);
        }
    }

    public void launchApp(String appLinkOrId) throws IOException {
        if (!ready) throw new IOException("Still connecting to TV — try again in a second");
        if (appLinkOrId == null) throw new IllegalArgumentException("Empty app link");
        String raw = appLinkOrId.trim();
        if (raw.isEmpty()) throw new IllegalArgumentException("App link cannot be empty");

        // Hardware key shortcut (e.g. "key:SETTINGS" or system Settings package)
        if (raw.regionMatches(true, 0, "key:", 0, 4)) {
            String keyName = raw.substring(4).trim();
            if (keyName.isEmpty()) throw new IllegalArgumentException("Key name cannot be empty");
            sendKey(keyName, "SHORT");
            return;
        }
        if ("com.android.tv.settings".equals(raw)) {
            sendKey("SETTINGS", "SHORT");
            return;
        }

        // Map known legacy package IDs to native App Links so AtvRemoteService never crashes on market://
        String link = mapKnownAppLink(raw);
        if (supportedFeatures != 0 && (activeFeatures & ProtoWire.FEATURE_APP_LINK) == 0) {
            throw new IllegalStateException("This TV does not support remote app-link launches (use Apps or Home key)");
        }
        try {
            sendControlFrame(ProtoWire.buildRemoteAppLinkLaunch(link));
        } catch (IOException writeErr) {
            ready = false;
            SSLSocket sock = controlSocket;
            if (sock != null) {
                try { sock.close(); } catch (IOException ignored) {}
            }
            throw new IOException("Reconnecting to TV — please tap again", writeErr);
        }
    }

    private static String mapKnownAppLink(String raw) {
        switch (raw) {
            case "com.google.android.youtube.tv":
                return "https://www.youtube.com";
            case "com.netflix.ninja":
                return "https://www.netflix.com";
            case "com.amazon.amazonvideo.livingroom":
                return "https://app.primevideo.com";
            case "com.disney.disneyplus":
                return "https://www.disneyplus.com";
            case "com.spotify.tv.android":
                return "spotify://";
            case "com.plexapp.android":
                return "plex://";
            case "com.android.vending":
                return "https://play.google.com/store";
            default:
                if (raw.contains("://") || raw.startsWith("market:") || raw.startsWith("package:")) {
                    return raw;
                }
                return "market://launch?id=" + raw;
        }
    }

    public void runMacro(JSONArray steps) throws IOException {
        if (steps == null || steps.length() == 0) return;
        synchronized (macroLock) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step == null) continue;
                String action = step.optString("action", step.optString("type", "")).trim().toLowerCase();
                String value = step.optString("value",
                        "launch".equals(action) ? step.optString("app", "") : step.optString("key", ""));
                int delayMs = Math.max(0, Math.min(10000, step.optInt("delay_ms", 0)));

                if ("key".equals(action) && !value.isEmpty()) {
                    sendKey(value, step.optString("direction", "SHORT"));
                } else if ("text".equals(action) && !value.isEmpty()) {
                    sendText(value, step.optString("mode", "ime"));
                } else if ("launch".equals(action) && !value.isEmpty()) {
                    launchApp(value);
                }

                if (delayMs > 0) {
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
    }
}
