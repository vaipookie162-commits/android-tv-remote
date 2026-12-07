package com.vaipookie.tvremote;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hardware-accelerated native WebView shell for the Liquid Glass TV Remote UI
 * backed directly by native Java Android TV Remote v2, Bluetooth HID, Wake-on-LAN,
 * and hardware Consumer IR emitter engines.
 */
public final class MainActivity extends Activity {
    private static final String VIRTUAL_ORIGIN = "https://remote.local";
    private static final int REQ_PICK_IMAGE = 1001;
    private static final int REQ_BT_PERMS = 1002;
    private static final int REQ_BT_DISCOVERABLE = 1003;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService cmdExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService mouseExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService apiExecutor = Executors.newCachedThreadPool();

    private final Object mouseLock = new Object();
    private final Deque<MouseEvent> mouseQueue = new ArrayDeque<>();
    private boolean mouseDrainScheduled = false;

    private final Object eventBufferLock = new Object();
    private final List<String> pendingJsEvents = new ArrayList<>();
    private final Object btMacroLock = new Object();

    private WebView webView;
    private AppStore store;
    private IrBlasterManager irManager;
    private BluetoothHidManager btManager;

    private volatile CertHelper certHelper;
    private volatile TvDiscoveryManager discoveryManager;
    private volatile TvRemoteManager remoteManager;
    private volatile boolean pageReady = false;
    private volatile boolean destroyed = false;
    private volatile String currentTransport = "wifi";

    private volatile String pendingBtConnectAddress = null;
    private volatile boolean pendingBtDiscoverable = false;
    private BroadcastReceiver btReceiver;
    private boolean btReceiverRegistered = false;

    private static final class MouseEvent {
        int dx;
        int dy;
        final int buttons;
        int wheel;

        MouseEvent(int dx, int dy, int buttons, int wheel) {
            this.dx = dx;
            this.dy = dy;
            this.buttons = buttons;
            this.wheel = wheel;
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window win = getWindow();
        win.setStatusBarColor(0xFF000000);
        win.setNavigationBarColor(0xFF000000);

        store = new AppStore(this);
        currentTransport = store.getTransport();
        irManager = new IrBlasterManager(this);
        btManager = new BluetoothHidManager(this, new BluetoothHidManager.Listener() {
            @Override
            public void onBtStateChanged(JSONObject btState) {
                emitEvent("bt_state", btState);
            }

            @Override
            public void onBtError(String message) {
                emitToast(message, "error");
            }
        });
        btManager.initIfPermitted();

        btReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                if (destroyed || btManager == null || intent == null) return;
                String act = intent.getAction();
                if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(act)
                        || BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(act)) {
                    btManager.handleSystemBtStateChanged();
                }
            }
        };
        try {
            IntentFilter btFilter = new IntentFilter();
            btFilter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            btFilter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(btReceiver, btFilter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(btReceiver, btFilter);
            }
            btReceiverRegistered = true;
        } catch (Throwable ignored) {
            btReceiverRegistered = false;
        }

        webView = new WebView(this);
        webView.setBackgroundColor(0xFF000000);
        webView.setFitsSystemWindows(true);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setCacheMode(WebSettings.LOAD_NO_CACHE);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        webView.setWebViewClient(new LocalAssetWebViewClient());
        setContentView(webView);

        webView.loadUrl(VIRTUAL_ORIGIN + "/");

        // Initialize RSA 2048-bit identity & TV Remote v2 manager off the UI thread
        apiExecutor.execute(() -> {
            try {
                File certDir = new File(getFilesDir(), "certs");
                CertHelper helper = CertHelper.loadOrCreate(certDir, "Liquid TV Remote");
                certHelper = helper;
                discoveryManager = new TvDiscoveryManager(MainActivity.this, store, helper);
                remoteManager = new TvRemoteManager(helper, store,
                        tvState -> emitEvent("state", tvState),
                        new TvRemoteManager.EventCallbacks() {
                            @Override
                            public void onError(String message) {
                                emitEvent("error", message);
                            }

                            @Override
                            public void onStoreSynced() {
                                emitEvent("store_updated", buildStatusPayload());
                            }
                        });

                String active = store.getActiveHost();
                if (!active.isEmpty()) {
                    JSONObject dev = store.getDevice(active);
                    if (dev != null) {
                        remoteManager.connect(
                                dev.optString("host"),
                                dev.optInt("api_port", 6466),
                                dev.optString("name", ""),
                                dev.optString("mac", ""),
                                dev.optBoolean("enable_ime", true)
                        );
                    }
                }
                emitEvent("init", buildStatusPayload());
            } catch (Exception e) {
                emitToast("Crypto init failed: " + e.getMessage(), "error");
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (btManager != null) {
            btManager.initIfPermitted();
            emitEvent("bt_state", btManager.getBtState());
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (!destroyed && !isDestroyed() && !isFinishing() && webView != null && pageReady) {
            webView.evaluateJavascript("window.__handleBack ? window.__handleBack() : false", value -> {
                if (!destroyed && !isDestroyed() && !isFinishing() && !"true".equals(value)) {
                    MainActivity.super.onBackPressed();
                }
            });
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        pageReady = false;
        if (btReceiverRegistered && btReceiver != null) {
            try {
                unregisterReceiver(btReceiver);
            } catch (Throwable ignored) {
            }
            btReceiverRegistered = false;
        }
        synchronized (eventBufferLock) {
            pendingJsEvents.clear();
        }
        synchronized (mouseLock) {
            mouseQueue.clear();
        }
        if (remoteManager != null) remoteManager.disconnect();
        if (btManager != null) btManager.shutdown();
        cmdExecutor.shutdownNow();
        mouseExecutor.shutdownNow();
        apiExecutor.shutdownNow();
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            apiExecutor.execute(() -> handlePickedBackground(uri));
        } else if (requestCode == REQ_BT_DISCOVERABLE) {
            if (resultCode > 0) {
                emitToast("Phone visible to TV via Bluetooth for " + resultCode + "s", "ok");
            }
            emitEvent("bt_state", btManager.getBtState());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BT_PERMS) {
            if (btManager.hasPermissions()) {
                btManager.initIfPermitted();
                emitEvent("bt_state", btManager.getBtState());
                if (pendingBtDiscoverable) {
                    pendingBtDiscoverable = false;
                    if (btManager.hasAdvertisePermission()) {
                        launchDiscoverable();
                    } else {
                        emitToast("Bluetooth advertise permission denied", "error");
                    }
                }
                String pendingAddr = pendingBtConnectAddress;
                pendingBtConnectAddress = null;
                if (pendingAddr != null) {
                    apiExecutor.execute(() -> {
                        try {
                            if (btManager.connect(pendingAddr)) {
                                currentTransport = "bt";
                                store.setTransport("bt");
                                emitEvent("store_updated", buildStatusPayload());
                            } else {
                                String err = btManager.getLastError();
                                emitToast(err.isEmpty() ? "Bluetooth connection failed" : err, "error");
                            }
                        } catch (Exception e) {
                            emitToast(e.getMessage(), "error");
                        }
                    });
                }
            } else {
                pendingBtConnectAddress = null;
                pendingBtDiscoverable = false;
                emitToast("Bluetooth permission denied", "error");
            }
        }
    }

    private void requestBtPermissions() {
        if (Build.VERSION.SDK_INT < 31) return;
        List<String> needed = new ArrayList<>();
        String[] perms = {
                "android.permission.BLUETOOTH_CONNECT",
                "android.permission.BLUETOOTH_ADVERTISE"
        };
        for (String p : perms) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
                needed.add(p);
            }
        }
        if (!needed.isEmpty()) {
            mainHandler.post(() -> {
                if (!destroyed && !isDestroyed() && !isFinishing()) {
                    requestPermissions(needed.toArray(new String[0]), REQ_BT_PERMS);
                }
            });
        }
    }

    private void launchDiscoverable() {
        mainHandler.post(() -> {
            if (destroyed || isDestroyed() || isFinishing()) return;
            try {
                startActivityForResult(btManager.buildDiscoverableIntent(), REQ_BT_DISCOVERABLE);
            } catch (Throwable e) {
                emitToast("Could not open Bluetooth settings: " + e.getMessage(), "error");
            }
        });
    }

    private void handlePickedBackground(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) throw new IllegalStateException("Cannot open selected image");
                BitmapFactory.decodeStream(is, null, bounds);
            }
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            int sample = 1;
            while (maxDim / sample > 1440) {
                sample *= 2;
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) throw new IllegalStateException("Cannot read image stream");
                bmp = BitmapFactory.decodeStream(is, null, decodeOpts);
            }
            if (bmp == null) throw new IllegalStateException("Unsupported image format");

            int rotation = 0;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is != null) {
                    ExifInterface exif = new ExifInterface(is);
                    int orient = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                    if (orient == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
                    else if (orient == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
                    else if (orient == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
                }
            } catch (Throwable ignored) {
            }

            Bitmap finalBmp = bmp;
            if (rotation != 0 || Math.max(bmp.getWidth(), bmp.getHeight()) > 1440) {
                float scale = 1.0f;
                int longest = Math.max(bmp.getWidth(), bmp.getHeight());
                if (longest > 1440) {
                    scale = 1440f / (float) longest;
                }
                Matrix m = new Matrix();
                if (scale < 1.0f) m.postScale(scale, scale);
                if (rotation != 0) m.postRotate(rotation);
                Bitmap transformed = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (transformed != bmp) {
                    bmp.recycle();
                    finalBmp = transformed;
                }
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            finalBmp.compress(Bitmap.CompressFormat.JPEG, 88, bos);
            finalBmp.recycle();

            store.saveUploadedBackground(bos.toByteArray());
            emitEvent("store_updated", buildStatusPayload());
            emitToast("Custom wallpaper applied", "ok");
        } catch (Throwable e) {
            emitToast("Wallpaper error: " + e.getMessage(), "error");
        }
    }

    private JSONObject buildStatusPayload() {
        JSONObject payload = new JSONObject();
        try {
            JSONObject tvState;
            if (remoteManager != null) {
                tvState = remoteManager.getStateJson();
            } else {
                tvState = new JSONObject();
                String active = store.getActiveHost();
                JSONObject dev = store.getDevice(active);
                tvState.put("host", active);
                tvState.put("name", dev != null ? dev.optString("name", "") : "");
                tvState.put("mac", dev != null ? dev.optString("mac", "") : "");
                tvState.put("status", active.isEmpty() ? "disconnected" : "connecting");
                tvState.put("is_on", false);
                tvState.put("current_app", "");
                JSONObject vol = new JSONObject();
                vol.put("level", 0); vol.put("max", 0); vol.put("muted", false);
                tvState.put("volume", vol);
                JSONObject ime = new JSONObject();
                ime.put("label", ""); ime.put("value", "");
                tvState.put("ime", ime);
                tvState.put("device_info", new JSONObject());
                tvState.put("last_error", "");
                tvState.put("supported_features", 0);
            }

            payload.put("state", tvState);
            payload.put("active_host", store.getActiveHost());
            payload.put("devices", store.getDevicesArray());
            payload.put("default_apps", AppStore.buildDefaultApps());
            payload.put("custom_apps", store.getCustomApps());
            payload.put("macros", store.getMacros());
            payload.put("background", store.getBackground());
            payload.put("transport", currentTransport);
            payload.put("bt", btManager.getBtState());

            JSONObject ir = new JSONObject();
            ir.put("hasEmitter", irManager.hasEmitter());
            ir.put("brand", store.getIrBrand());
            payload.put("ir", ir);
        } catch (JSONException ignored) {
        }
        return payload;
    }

    private void dispatchOrBufferJs(String js) {
        if (destroyed || isDestroyed() || isFinishing()) return;
        synchronized (eventBufferLock) {
            if (!pageReady || webView == null) {
                if (pendingJsEvents.size() < 64) {
                    pendingJsEvents.add(js);
                }
                return;
            }
        }
        mainHandler.post(() -> {
            if (destroyed || isDestroyed() || isFinishing() || webView == null) return;
            webView.evaluateJavascript(js, null);
        });
    }

    private void emitEvent(String type, Object data) {
        if (destroyed || isDestroyed() || isFinishing()) return;
        if ("init".equals(type) && !pageReady) return;
        JSONObject msg = new JSONObject();
        try {
            msg.put("type", type);
            if ("state".equals(type) || "error".equals(type) || "bt_state".equals(type)) {
                msg.put(type, data);
            } else {
                msg.put("data", data);
            }
        } catch (JSONException ignored) {
            return;
        }
        dispatchOrBufferJs("window.__onNativeEvent && window.__onNativeEvent(" + JSONObject.quote(msg.toString()) + ");");
    }

    private void emitToast(String message, String kind) {
        if (destroyed || isDestroyed() || isFinishing()) return;
        JSONObject msg = new JSONObject();
        try {
            msg.put("type", "toast");
            msg.put("message", message);
            msg.put("kind", kind);
        } catch (JSONException ignored) {
            return;
        }
        dispatchOrBufferJs("window.__onNativeEvent && window.__onNativeEvent(" + JSONObject.quote(msg.toString()) + ");");
    }

    private void replyApiAsync(String reqId, boolean ok, JSONObject body) {
        if (destroyed || isDestroyed() || isFinishing() || webView == null) return;
        String jsonStr = body != null ? body.toString() : "{}";
        final String js = "window.__onNativeApiResult && window.__onNativeApiResult("
                + JSONObject.quote(reqId) + ","
                + (ok ? "true" : "false") + ","
                + JSONObject.quote(jsonStr) + ");";
        mainHandler.post(() -> {
            if (destroyed || isDestroyed() || isFinishing() || webView == null) return;
            webView.evaluateJavascript(js, null);
        });
    }

    private JSONObject dispatchApi(String path, String method, String bodyJson) throws Exception {
        Uri uri = Uri.parse(VIRTUAL_ORIGIN + (path.startsWith("/") ? path : "/" + path));
        String cleanPath = uri.getPath();
        JSONObject body = (bodyJson == null || bodyJson.trim().isEmpty())
                ? new JSONObject()
                : new JSONObject(bodyJson);

        if ("/api/discover".equals(cleanPath)) {
            if (discoveryManager == null) {
                throw new IllegalStateException("Initializing discovery — try again in a moment");
            }
            String scan = uri.getQueryParameter("scan");
            boolean deep = "1".equals(scan) || "true".equals(scan) || "yes".equals(scan);
            JSONObject res = new JSONObject();
            res.put("devices", discoveryManager.discover(deep));
            return res;
        }

        if ("/api/pair/start".equals(cleanPath)) {
            if (remoteManager == null) throw new IllegalStateException("Remote engine still starting");
            return remoteManager.startPairing(body.optString("host", ""), body.optInt("pair_port", 6467));
        }

        if ("/api/pair/finish".equals(cleanPath)) {
            if (remoteManager == null) throw new IllegalStateException("Remote engine still starting");
            JSONObject res = remoteManager.finishPairing(
                    body.optString("pin", ""),
                    body.optInt("api_port", 6466),
                    body.optInt("pair_port", 6467),
                    body.optString("name", "")
            );
            emitEvent("store_updated", buildStatusPayload());
            return res;
        }

        if ("/api/pair/cancel".equals(cleanPath)) {
            if (remoteManager != null) {
                remoteManager.cancelPairing();
                String active = store.getActiveHost();
                if (!active.isEmpty() && !remoteManager.getStateJson().optString("status", "").equals("connected")) {
                    JSONObject dev = store.getDevice(active);
                    if (dev != null && dev.optBoolean("paired", false)) {
                        remoteManager.connect(
                                dev.optString("host"),
                                dev.optInt("api_port", 6466),
                                dev.optString("name", ""),
                                dev.optString("mac", ""),
                                dev.optBoolean("enable_ime", true)
                        );
                    }
                }
            }
            return new JSONObject().put("ok", true);
        }

        if ("/api/connect".equals(cleanPath)) {
            if (remoteManager == null) throw new IllegalStateException("Remote engine still starting");
            String h = body.optString("host", store.getActiveHost()).trim();
            if (h.isEmpty()) throw new IllegalArgumentException("Host IP is required");
            JSONObject dev = store.getDevice(h);
            int port = body.has("api_port") ? body.optInt("api_port", 6466)
                    : (dev != null ? dev.optInt("api_port", 6466) : 6466);
            boolean ime = body.has("enable_ime") ? body.optBoolean("enable_ime", true)
                    : (dev == null || dev.optBoolean("enable_ime", true));
            if (dev != null && (body.has("api_port") || body.has("enable_ime"))) {
                JSONObject patch = new JSONObject();
                patch.put("host", h);
                if (body.has("api_port")) patch.put("api_port", port);
                if (body.has("enable_ime")) patch.put("enable_ime", ime);
                dev = store.upsertDevice(patch);
            }
            store.setActiveHost(h);
            currentTransport = "wifi";
            store.setTransport("wifi");
            remoteManager.connect(
                    h, port,
                    dev != null ? dev.optString("name", "") : body.optString("name", ""),
                    dev != null ? dev.optString("mac", "") : body.optString("mac", ""),
                    ime
            );
            emitEvent("store_updated", buildStatusPayload());
            return new JSONObject().put("ok", true);
        }

        if ("/api/disconnect".equals(cleanPath)) {
            store.setActiveHost("");
            if (remoteManager != null) remoteManager.disconnect();
            emitEvent("store_updated", buildStatusPayload());
            return new JSONObject().put("ok", true);
        }

        if ("/api/device/update".equals(cleanPath)) {
            String h = body.optString("host", store.getActiveHost()).trim();
            if (h.isEmpty()) throw new IllegalArgumentException("Device host required");
            JSONObject before = store.getDevice(h);
            int prevPort = before != null ? before.optInt("api_port", 6466) : 6466;
            boolean prevIme = before == null || before.optBoolean("enable_ime", true);

            JSONObject patch = new JSONObject(body.toString());
            patch.put("host", h);
            JSONObject updated = store.upsertDevice(patch);
            if (updated != null && remoteManager != null) {
                JSONObject st = remoteManager.getStateJson();
                String curHost = st.optString("host", "");
                String curStatus = st.optString("status", "");
                if (h.equals(curHost)) {
                    int nextPort = updated.optInt("api_port", 6466);
                    boolean nextIme = updated.optBoolean("enable_ime", true);
                    boolean activeLink = "connected".equals(curStatus) || "connecting".equals(curStatus);
                    if (!activeLink || nextPort != prevPort || nextIme != prevIme) {
                        remoteManager.connect(
                                h,
                                nextPort,
                                updated.optString("name", ""),
                                updated.optString("mac", ""),
                                nextIme
                        );
                    } else {
                        remoteManager.updateDeviceMetadata(
                                updated.optString("name", ""),
                                updated.optString("mac", "")
                        );
                    }
                }
            }
            emitEvent("store_updated", buildStatusPayload());
            JSONObject res = new JSONObject();
            res.put("ok", true);
            res.put("device", updated != null ? updated : new JSONObject());
            return res;
        }

        if ("/api/device/delete".equals(cleanPath)) {
            String h = body.optString("host", "").trim();
            boolean wasActive = !h.isEmpty() && h.equals(store.getActiveHost());
            boolean wasRemoteHost = remoteManager != null && !h.isEmpty()
                    && h.equals(remoteManager.getStateJson().optString("host", ""));
            store.deleteDevice(h);
            if (remoteManager != null && (wasActive || wasRemoteHost)) {
                String nextActive = store.getActiveHost();
                JSONObject nextDev = !nextActive.isEmpty() ? store.getDevice(nextActive) : null;
                if (wasActive && nextDev != null && nextDev.optBoolean("paired", false)) {
                    remoteManager.connect(
                            nextDev.optString("host"),
                            nextDev.optInt("api_port", 6466),
                            nextDev.optString("name", ""),
                            nextDev.optString("mac", ""),
                            nextDev.optBoolean("enable_ime", true)
                    );
                } else {
                    if (wasActive && !nextActive.isEmpty()) {
                        store.setActiveHost("");
                    }
                    remoteManager.disconnect();
                }
            }
            emitEvent("store_updated", buildStatusPayload());
            return new JSONObject().put("ok", true);
        }

        if ("/api/apps".equals(cleanPath)) {
            if ("DELETE".equalsIgnoreCase(method)) {
                store.deleteCustomApp(body.optString("id", ""));
            } else {
                String name = body.optString("name", "").trim();
                String link = body.optString("link", "").trim();
                if (name.isEmpty() || link.isEmpty()) {
                    throw new IllegalArgumentException("Both app name and package/URI are required");
                }
                store.addCustomApp(name, link, body.optString("id", ""), body.optString("badge", ""), body.optString("color", ""));
            }
            emitEvent("store_updated", buildStatusPayload());
            JSONObject res = new JSONObject();
            res.put("ok", true);
            res.put("custom_apps", store.getCustomApps());
            return res;
        }

        if ("/api/macros".equals(cleanPath)) {
            if ("DELETE".equalsIgnoreCase(method)) {
                store.deleteMacro(body.optString("id", ""));
            } else {
                String name = body.optString("name", "").trim();
                JSONArray steps = body.optJSONArray("steps");
                if (name.isEmpty() || steps == null || steps.length() == 0) {
                    throw new IllegalArgumentException("Macro name and steps are required");
                }
                store.addMacro(name, steps);
            }
            emitEvent("store_updated", buildStatusPayload());
            JSONObject res = new JSONObject();
            res.put("ok", true);
            res.put("macros", store.getMacros());
            return res;
        }

        if ("/api/wol".equals(cleanPath)) {
            if (discoveryManager == null) throw new IllegalStateException("Discovery not ready");
            String h = body.optString("host", store.getActiveHost());
            String mac = body.optString("mac", "");
            return discoveryManager.sendWol(h, mac);
        }

        if ("/api/background".equals(cleanPath)) {
            JSONObject bg = store.updateBackground(body);
            emitEvent("store_updated", buildStatusPayload());
            return new JSONObject().put("ok", true).put("background", bg);
        }

        if ("/api/background/image".equals(cleanPath) && "DELETE".equalsIgnoreCase(method)) {
            JSONObject bg = store.deleteUploadedBackground();
            emitEvent("store_updated", buildStatusPayload());
            return new JSONObject().put("ok", true).put("background", bg);
        }

        if ("/api/transport".equals(cleanPath)) {
            String tr = body.optString("transport", "wifi");
            currentTransport = "bt".equals(tr) ? "bt" : "wifi";
            store.setTransport(currentTransport);
            emitEvent("store_updated", buildStatusPayload());
            return new JSONObject().put("ok", true).put("transport", currentTransport);
        }

        if ("/api/bt/devices".equals(cleanPath)) {
            if (!btManager.hasPermissions()) {
                requestBtPermissions();
            } else {
                btManager.initIfPermitted();
            }
            return new JSONObject().put("bt", btManager.getBtState());
        }

        if ("/api/bt/connect".equals(cleanPath)) {
            String addr = body.optString("address", "").trim();
            if (!btManager.hasPermissions()) {
                pendingBtConnectAddress = addr;
                requestBtPermissions();
                throw new IllegalStateException("Grant Bluetooth permission and try again");
            }
            boolean connected = btManager.connect(addr);
            if (!connected) {
                String err = btManager.getLastError();
                throw new IllegalStateException(err.isEmpty() ? "Bluetooth connection failed" : err);
            }
            currentTransport = "bt";
            store.setTransport("bt");
            emitEvent("store_updated", buildStatusPayload());
            return new JSONObject().put("ok", true).put("connected", true).put("bt", btManager.getBtState());
        }

        if ("/api/bt/disconnect".equals(cleanPath)) {
            btManager.disconnect();
            return new JSONObject().put("ok", true).put("bt", btManager.getBtState());
        }

        if ("/api/bt/discoverable".equals(cleanPath)) {
            if (!btManager.hasPermissions() || !btManager.hasAdvertisePermission()) {
                pendingBtDiscoverable = true;
                requestBtPermissions();
                return new JSONObject().put("ok", true);
            }
            launchDiscoverable();
            return new JSONObject().put("ok", true);
        }

        if ("/api/ir".equals(cleanPath)) {
            String brand = body.optString("brand", "samsung").trim().toLowerCase();
            store.setIrBrand(brand);
            emitEvent("store_updated", buildStatusPayload());
            return new JSONObject().put("ok", true).put("brand", store.getIrBrand());
        }

        throw new IllegalArgumentException("Unknown API path: " + cleanPath);
    }

    private void enqueueMouseEvent(int dx, int dy, int buttons, int wheel) {
        if (destroyed || mouseExecutor.isShutdown()) return;
        synchronized (mouseLock) {
            MouseEvent tail = mouseQueue.peekLast();
            if (tail != null && tail.buttons == buttons) {
                tail.dx += dx;
                tail.dy += dy;
                tail.wheel += wheel;
            } else {
                if (mouseQueue.size() > 64) {
                    mouseQueue.pollFirst();
                }
                mouseQueue.addLast(new MouseEvent(dx, dy, buttons, wheel));
            }
            if (!mouseDrainScheduled) {
                mouseDrainScheduled = true;
                try {
                    mouseExecutor.execute(this::drainMouseQueue);
                } catch (Throwable ignored) {
                    mouseDrainScheduled = false;
                }
            }
        }
    }

    private void drainMouseQueue() {
        while (!destroyed) {
            MouseEvent ev;
            synchronized (mouseLock) {
                ev = mouseQueue.pollFirst();
                if (ev == null) {
                    mouseDrainScheduled = false;
                    return;
                }
            }
            int dx = ev.dx;
            int dy = ev.dy;
            int wheel = ev.wheel;
            int buttons = ev.buttons;
            do {
                int sx = Math.max(-127, Math.min(127, dx));
                int sy = Math.max(-127, Math.min(127, dy));
                int sw = Math.max(-127, Math.min(127, wheel));
                btManager.sendMouse(sx, sy, buttons, sw);
                dx -= sx;
                dy -= sy;
                wheel -= sw;
            } while ((dx != 0 || dy != 0 || wheel != 0) && !destroyed);
        }
    }

    private void sendBtKeyOrThrow(String key, String dir) {
        if (!btManager.sendKey(key, dir)) {
            if (!btManager.getBtState().optBoolean("connected", false)) {
                throw new IllegalStateException("Connect a Bluetooth TV first");
            }
            throw new IllegalStateException("Key '" + key + "' is not supported over Bluetooth HID");
        }
    }

    private void launchViaBtOrThrow(String appLinkOrId) {
        String raw = appLinkOrId == null ? "" : appLinkOrId.trim();
        if (raw.regionMatches(true, 0, "key:", 0, 4)) {
            String keyName = raw.substring(4).trim();
            if (!keyName.isEmpty()) {
                sendBtKeyOrThrow(keyName, "SHORT");
                return;
            }
        }
        if ("com.android.tv.settings".equals(raw)) {
            sendBtKeyOrThrow("SETTINGS", "SHORT");
            return;
        }
        throw new IllegalStateException("App launch is not supported over Bluetooth HID (switch to Wi-Fi)");
    }

    private void runBtMacro(JSONArray steps) throws Exception {
        if (steps == null || steps.length() == 0) return;
        synchronized (btMacroLock) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                if (step == null) continue;
                String action = step.optString("action", step.optString("type", "")).trim().toLowerCase();
                String value = step.optString("value",
                        "launch".equals(action) ? step.optString("app", "") : step.optString("key", ""));
                int delayMs = Math.max(0, Math.min(10000, step.optInt("delay_ms", 0)));

                if ("key".equals(action) && !value.isEmpty()) {
                    sendBtKeyOrThrow(value, step.optString("direction", "SHORT"));
                } else if ("text".equals(action) && !value.isEmpty()) {
                    if (!btManager.sendText(value)) {
                        String err = btManager.getLastError();
                        throw new IllegalStateException(err.isEmpty() ? "Connect a Bluetooth TV first" : err);
                    }
                } else if ("launch".equals(action) && !value.isEmpty()) {
                    launchViaBtOrThrow(value);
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

    private final class AndroidBridge {
        @JavascriptInterface
        public String getStatusJson() {
            return buildStatusPayload().toString();
        }

        @JavascriptInterface
        public void sendCommand(String json) {
            if (json == null || json.isEmpty() || destroyed) return;
            JSONObject cmd;
            try {
                cmd = new JSONObject(json);
            } catch (JSONException e) {
                return;
            }
            String type = cmd.optString("type", "");
            if ("bt_mouse".equals(type)) {
                enqueueMouseEvent(
                        cmd.optInt("dx", 0),
                        cmd.optInt("dy", 0),
                        cmd.optInt("buttons", 0),
                        cmd.optInt("wheel", 0)
                );
                return;
            }
            if ("macro".equals(type)) {
                JSONArray steps = cmd.optJSONArray("steps");
                if (steps != null) {
                    String tr = cmd.optString("transport", "");
                    apiExecutor.execute(() -> {
                        try {
                            boolean useBt = "bt".equals(tr)
                                    || (tr.isEmpty() && "bt".equals(currentTransport));
                            if (useBt) {
                                if (!btManager.getBtState().optBoolean("connected", false)) {
                                    throw new IllegalStateException("Connect a Bluetooth TV first");
                                }
                                runBtMacro(steps);
                            } else {
                                if (remoteManager == null) throw new IllegalStateException("Not connected");
                                remoteManager.runMacro(steps);
                            }
                        } catch (Exception e) {
                            emitEvent("error", e.getMessage());
                        }
                    });
                }
                return;
            }

            cmdExecutor.execute(() -> {
                try {
                    String tr = cmd.optString("transport", "");
                    boolean useBt = "bt".equals(tr)
                            || (tr.isEmpty() && "bt".equals(currentTransport));

                    if ("key".equals(type)) {
                        String key = cmd.optString("key", "");
                        String dir = cmd.optString("direction", "SHORT");
                        if (useBt) {
                            sendBtKeyOrThrow(key, dir);
                        } else {
                            if (remoteManager == null) throw new IllegalStateException("TV engine starting...");
                            remoteManager.sendKey(key, dir);
                        }
                    } else if ("text".equals(type)) {
                        String text = cmd.optString("text", "");
                        String mode = cmd.optString("mode", "ime");
                        if (useBt) {
                            if (!btManager.sendText(text)) {
                                String err = btManager.getLastError();
                                throw new IllegalStateException(err.isEmpty() ? "Connect a Bluetooth TV first" : err);
                            }
                        } else {
                            if (remoteManager == null) throw new IllegalStateException("TV engine starting...");
                            remoteManager.sendText(text, mode);
                        }
                    } else if ("launch".equals(type)) {
                        String app = cmd.optString("app", "");
                        if (useBt) {
                            launchViaBtOrThrow(app);
                        } else {
                            if (remoteManager == null) throw new IllegalStateException("TV engine starting...");
                            remoteManager.launchApp(app);
                        }
                    }
                } catch (Exception e) {
                    emitEvent("error", e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void apiAsync(String reqId, String path, String method, String bodyJson) {
            apiExecutor.execute(() -> {
                try {
                    JSONObject result = dispatchApi(path, method, bodyJson);
                    replyApiAsync(reqId, true, result);
                } catch (Exception e) {
                    JSONObject err = new JSONObject();
                    try {
                        err.put("error", e.getMessage() != null ? e.getMessage() : "Request failed");
                    } catch (JSONException ignored) {
                    }
                    replyApiAsync(reqId, false, err);
                }
            });
        }

        @JavascriptInterface
        @SuppressWarnings("deprecation")
        public void haptic(int ms) {
            try {
                Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                if (v != null && v.hasVibrator()) {
                    long dur = Math.max(5L, Math.min(80L, ms));
                    v.vibrate(VibrationEffect.createOneShot(dur, VibrationEffect.DEFAULT_AMPLITUDE));
                }
            } catch (Throwable ignored) {
            }
        }

        @JavascriptInterface
        public boolean hasIr() {
            return irManager.hasEmitter();
        }

        @JavascriptInterface
        public void sendIr(String brand, String cmd) {
            cmdExecutor.execute(() -> {
                if (!irManager.send(brand, cmd)) {
                    emitToast(irManager.hasEmitter() ? "Unsupported IR key" : "No IR blaster on this device", "error");
                }
            });
        }

        @JavascriptInterface
        public void pickBackgroundImage() {
            mainHandler.post(() -> {
                if (destroyed || isDestroyed() || isFinishing()) return;
                try {
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("image/*");
                    startActivityForResult(intent, REQ_PICK_IMAGE);
                } catch (Throwable e) {
                    Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                    fallback.setType("image/*");
                    startActivityForResult(Intent.createChooser(fallback, "Choose Wallpaper"), REQ_PICK_IMAGE);
                }
            });
        }
    }

    private final class LocalAssetWebViewClient extends WebViewClient {
        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            if (destroyed || isDestroyed() || isFinishing() || webView == null) return;
            List<String> toFlush;
            synchronized (eventBufferLock) {
                pageReady = true;
                toFlush = new ArrayList<>(pendingJsEvents);
                pendingJsEvents.clear();
            }
            if (!toFlush.isEmpty()) {
                mainHandler.post(() -> {
                    if (destroyed || isDestroyed() || isFinishing() || webView == null) return;
                    for (String js : toFlush) {
                        webView.evaluateJavascript(js, null);
                    }
                });
            }
            emitEvent("init", buildStatusPayload());
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (url == null || !"remote.local".equalsIgnoreCase(url.getHost())) {
                return super.shouldInterceptRequest(view, request);
            }
            String path = url.getPath();
            if (path == null || path.isEmpty() || "/".equals(path)) {
                path = "/index.html";
            }

            Map<String, String> headers = new HashMap<>();
            headers.put("Cache-Control", "no-store, max-age=0");

            if ("/api/background/image".equals(path)) {
                byte[] img = store.readUploadedBackground();
                if (img == null || img.length == 0) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers,
                            new ByteArrayInputStream(new byte[0]));
                }
                String mime = detectImageMime(img);
                return new WebResourceResponse(mime, null, 200, "OK", headers, new ByteArrayInputStream(img));
            }

            if ("/favicon.ico".equals(path)) {
                return new WebResourceResponse("image/svg+xml", "utf-8", 200, "OK", headers,
                        new ByteArrayInputStream("<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8)));
            }

            String assetRel = path.startsWith("/") ? path.substring(1) : path;
            if (assetRel.contains("..")) {
                return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", headers,
                        new ByteArrayInputStream(new byte[0]));
            }
            try {
                InputStream is = getAssets().open("web/" + assetRel);
                return new WebResourceResponse(guessMime(assetRel), "utf-8", 200, "OK", headers, is);
            } catch (Exception e) {
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers,
                        new ByteArrayInputStream(new byte[0]));
            }
        }

        private String guessMime(String rel) {
            if (rel.endsWith(".html")) return "text/html";
            if (rel.endsWith(".css")) return "text/css";
            if (rel.endsWith(".js")) return "application/javascript";
            if (rel.endsWith(".json")) return "application/manifest+json";
            if (rel.endsWith(".svg")) return "image/svg+xml";
            if (rel.endsWith(".png")) return "image/png";
            return "application/octet-stream";
        }

        private String detectImageMime(byte[] bytes) {
            if (bytes.length >= 8 && bytes[0] == (byte) 0x89 && bytes[1] == 0x50
                    && bytes[2] == 0x4E && bytes[3] == 0x47) {
                return "image/png";
            }
            if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F') {
                return "image/webp";
            }
            return "image/jpeg";
        }
    }
}
