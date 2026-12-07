package com.vaipookie.tvremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pure native Android UI shell for TV Remote (Liquid Glass) backed by
 * Android TV Remote v2, Bluetooth HID, Wake-on-LAN, and hardware Consumer IR.
 */
public final class MainActivity extends Activity {
    private static final int REQ_PICK_IMAGE = 1001;
    private static final int REQ_BT_PERMS = 1002;
    private static final int REQ_BT_DISCOVERABLE = 1003;

    private static final Map<String, String> APP_LABELS = new HashMap<>();
    static {
        APP_LABELS.put("com.google.android.apps.tv.dreamx", "Google TV Home");
        APP_LABELS.put("com.google.android.tvlauncher", "Android TV Home");
        APP_LABELS.put("com.google.android.youtube.tv", "YouTube");
        APP_LABELS.put("com.google.android.youtube.tvmusic", "YouTube Music");
        APP_LABELS.put("com.netflix.ninja", "Netflix");
        APP_LABELS.put("com.amazon.amazonvideo.livingroom", "Prime Video");
        APP_LABELS.put("com.disney.disneyplus", "Disney+");
        APP_LABELS.put("com.spotify.tv.android", "Spotify");
        APP_LABELS.put("com.plexapp.android", "Plex");
        APP_LABELS.put("com.android.vending", "Play Store");
        APP_LABELS.put("com.android.tv.settings", "TV Settings");
        APP_LABELS.put("org.videolan.vlc", "VLC");
        APP_LABELS.put("org.xbmc.kodi", "Kodi");
        APP_LABELS.put("com.stremio.one", "Stremio");
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService cmdExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService mouseExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService apiExecutor = Executors.newCachedThreadPool();

    private final Object mouseLock = new Object();
    private final Deque<MouseEvent> mouseQueue = new ArrayDeque<>();
    private boolean mouseDrainScheduled = false;
    private final Object btMacroLock = new Object();

    private AppStore store;
    private IrBlasterManager irManager;
    private BluetoothHidManager btManager;
    private LiquidGlassEngine glassEngine;

    private volatile CertHelper certHelper;
    private volatile TvDiscoveryManager discoveryManager;
    private volatile TvRemoteManager remoteManager;
    private volatile boolean destroyed = false;
    private volatile String currentTransport = "wifi";
    private volatile String textMode = "ime";

    private volatile String pendingBtConnectAddress = null;
    private volatile boolean pendingBtDiscoverable = false;
    private BroadcastReceiver btReceiver;
    private boolean btReceiverRegistered = false;

    // UI references
    private LiquidViews.LiquidTabBar tabBar;
    private final View[] tabPages = new View[4];
    private int currentTab = 0;

    private View statusDot;
    private TextView tvNameView;
    private TextView tvSubView;
    private LiquidViews.LiquidButton btnBtQuick;
    private TextView chipAppText;
    private TextView chipVolText;
    private TextView btnImeJump;
    private TextView btnReconnect;
    private TextView toastBanner;
    private final Runnable hideToastRunnable = () -> {
        if (toastBanner != null) toastBanner.setVisibility(View.GONE);
    };

    private LiquidViews.LiquidTouchpadView touchpadView;
    private LiquidViews.LiquidClickpadView clickpadView;
    private LiquidViews.LiquidSegmentedControl sensSeg;

    private TextView imeIndicator;
    private EditText tvTextInput;
    private Switch chkLiveType;
    private String prevLiveText = "";
    private boolean suppressLiveWatch = false;

    private LinearLayout appsGrid;
    private LiquidViews.LiquidCardLayout irCard;
    private LiquidViews.LiquidSegmentedControl irBrandSeg;
    private LinearLayout macrosList;
    private EditText cfgNameInput;
    private EditText cfgMacInput;
    private Switch cfgImeSwitch;
    private TextView transportNoteView;
    private SeekBar seekBgBlur, seekBgDim, seekFrost;
    private TextView valBgBlur, valBgDim, valFrost;

    // Connect modal state
    private Dialog connectDialog;
    private LiquidViews.LiquidSegmentedControl modalTransportSeg;
    private LinearLayout modalWifiPane;
    private LinearLayout modalBtPane;
    private LinearLayout savedDevicesList;
    private LinearLayout discoveredList;
    private LinearLayout btDevicesList;
    private EditText pairHostInput;
    private LinearLayout pinBox;
    private TextView pinPromptLabel;
    private EditText pairPinInput;
    private JSONArray lastDiscovered = new JSONArray();
    private boolean hasScannedOnce = false;
    private String pendingPairHost = "";
    private int pairEpoch = 0;

    private static final class MouseEvent {
        int dx, dy, wheel;
        final int buttons;
        MouseEvent(int dx, int dy, int buttons, int wheel) {
            this.dx = dx;
            this.dy = dy;
            this.buttons = buttons;
            this.wheel = wheel;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window win = getWindow();
        win.setStatusBarColor(0xFF050811);
        win.setNavigationBarColor(0xFF050811);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        store = new AppStore(this);
        currentTransport = store.getTransport();
        irManager = new IrBlasterManager(this);
        glassEngine = new LiquidGlassEngine(this);
        glassEngine.setGlassStyle(store.getGlassStyle(), store.getNavBloom());
        glassEngine.updateState(store.getBackground(), store.readUploadedBackground(), "disconnected", "");

        btManager = new BluetoothHidManager(this, new BluetoothHidManager.Listener() {
            @Override
            public void onBtStateChanged(JSONObject btState) {
                mainHandler.post(() -> {
                    if (!destroyed) renderAll();
                });
            }

            @Override
            public void onBtError(String message) {
                showToast(message, true);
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

        setContentView(buildRootLayout());
        renderAll();

        // Initialize RSA 2048-bit identity & TV Remote v2 manager off the UI thread
        apiExecutor.execute(() -> {
            try {
                File certDir = new File(getFilesDir(), "certs");
                CertHelper helper = CertHelper.loadOrCreate(certDir, "Liquid TV Remote");
                certHelper = helper;
                discoveryManager = new TvDiscoveryManager(MainActivity.this, store, helper);
                remoteManager = new TvRemoteManager(helper, store,
                        tvState -> mainHandler.post(() -> {
                            if (!destroyed) {
                                glassEngine.updateTvAura(tvState.optString("status", "disconnected"), tvState.optString("current_app", ""));
                                renderStatus();
                            }
                        }),
                        new TvRemoteManager.EventCallbacks() {
                            @Override
                            public void onError(String message) {
                                showToast(message, true);
                            }

                            @Override
                            public void onStoreSynced() {
                                mainHandler.post(() -> {
                                    if (!destroyed) renderAll();
                                });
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
                mainHandler.post(() -> {
                    if (!destroyed) renderAll();
                });
            } catch (Exception e) {
                showToast("Crypto init failed: " + e.getMessage(), true);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (btManager != null) {
            btManager.initIfPermitted();
            renderAll();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (connectDialog != null && connectDialog.isShowing()) {
            connectDialog.dismiss();
            return;
        }
        if (currentTab != 0) {
            switchToTab(0, false);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        if (connectDialog != null && connectDialog.isShowing()) {
            connectDialog.dismiss();
        }
        if (btReceiverRegistered && btReceiver != null) {
            try {
                unregisterReceiver(btReceiver);
            } catch (Throwable ignored) {
            }
            btReceiverRegistered = false;
        }
        synchronized (mouseLock) {
            mouseQueue.clear();
        }
        if (remoteManager != null) remoteManager.disconnect();
        if (btManager != null) btManager.shutdown();
        cmdExecutor.shutdownNow();
        mouseExecutor.shutdownNow();
        apiExecutor.shutdownNow();
        super.onDestroy();
    }

    // ---- UI Construction ----

    private View buildRootLayout() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF050811);

        LiquidViews.BackdropView backdrop = new LiquidViews.BackdropView(this, glassEngine);
        root.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(14), dp(10), dp(14), dp(10));
        shell.setFitsSystemWindows(true);

        // 1. Topbar
        shell.addView(buildTopbar(), lpMatchWrap(0, 0, 0, dp(8)));

        // 2. Telemetry strip
        shell.addView(buildTelemetryStrip(), lpMatchWrap(0, 0, 0, dp(6)));

        // 3. Inline toast banner
        toastBanner = new TextView(this);
        toastBanner.setVisibility(View.GONE);
        toastBanner.setGravity(Gravity.CENTER);
        toastBanner.setTextColor(0xFFF5F5F7);
        toastBanner.setTextSize(12.5f);
        toastBanner.setPadding(dp(14), dp(8), dp(14), dp(8));
        toastBanner.setBackground(pillDrawable(0xCC1E293B, 0x55FFFFFF));
        shell.addView(toastBanner, lpMatchWrap(0, 0, 0, dp(6)));

        // 4. Content pages
        FrameLayout contentHost = new FrameLayout(this);
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        tabPages[0] = buildRemotePage();
        tabPages[1] = buildKeyboardPage();
        tabPages[2] = buildAppsPage();
        tabPages[3] = buildToolsPage();
        for (int i = 0; i < 4; i++) {
            tabPages[i].setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            contentHost.addView(tabPages[i], new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        shell.addView(contentHost, contentLp);

        // 5. Floating Liquid Glass TabBar
        tabBar = new LiquidViews.LiquidTabBar(this, glassEngine, idx -> switchToTab(idx, false));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        barLp.topMargin = dp(6);
        shell.addView(tabBar, barLp);

        root.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }

    private View buildTopbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        LiquidViews.LiquidCardLayout pill = new LiquidViews.LiquidCardLayout(this, glassEngine, 16f);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(12), dp(6), dp(12), dp(6));
        pill.setClickable(true);
        pill.setOnClickListener(v -> openConnectDialog(null));

        statusDot = new View(this);
        statusDot.setBackground(circleDrawable(0xFF94A3B8));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(9), dp(9));
        dotLp.rightMargin = dp(10);
        pill.addView(statusDot, dotLp);

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        tvNameView = makeText("No TV Connected", 14f, true, 0xFFF5F5F7);
        tvNameView.setSingleLine(true);
        tvNameView.setEllipsize(TextUtils.TruncateAt.END);
        tvSubView = makeText("Tap to discover or pair TV", 11f, false, 0xB3FFFFFF);
        tvSubView.setSingleLine(true);
        tvSubView.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(tvNameView);
        meta.addView(tvSubView);
        pill.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chev = makeText("▾", 14f, true, 0xAAFFFFFF);
        pill.addView(chev, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.addView(pill, new LinearLayout.LayoutParams(0, dp(42), 1f));

        btnBtQuick = new LiquidViews.LiquidButton(this, glassEngine);
        btnBtQuick.configure("", LiquidViews.LiquidButton.ICON_BT, 13f, false, false);
        btnBtQuick.setOnSimpleClick(() -> openConnectDialog("bt"));
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        btLp.leftMargin = dp(7);
        bar.addView(btnBtQuick, btLp);

        LiquidViews.LiquidButton btnWol = new LiquidViews.LiquidButton(this, glassEngine);
        btnWol.configure("", LiquidViews.LiquidButton.ICON_BOLT, 13f, false, false);
        btnWol.setOnSimpleClick(() -> triggerWol(store.getActiveHost(), ""));
        LinearLayout.LayoutParams wolLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        wolLp.leftMargin = dp(7);
        bar.addView(btnWol, wolLp);

        LiquidViews.LiquidButton btnPower = new LiquidViews.LiquidButton(this, glassEngine);
        btnPower.configure("", LiquidViews.LiquidButton.ICON_POWER, 13f, false, true);
        bindKeyAction(btnPower, "POWER", true, null);
        LinearLayout.LayoutParams pwrLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        pwrLp.leftMargin = dp(7);
        bar.addView(btnPower, pwrLp);

        return bar;
    }

    private View buildTelemetryStrip() {
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);

        chipAppText = makeChip("No App", false);
        chipVolText = makeChip("—", false);
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c1.rightMargin = dp(6);
        strip.addView(chipAppText, c1);
        strip.addView(chipVolText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View spacer = new View(this);
        strip.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        btnImeJump = makeChip("Type on TV", true);
        btnImeJump.setVisibility(View.GONE);
        btnImeJump.setOnClickListener(v -> switchToTab(1, true));
        strip.addView(btnImeJump, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        btnReconnect = makeChip("Reconnect", true);
        btnReconnect.setVisibility(View.GONE);
        btnReconnect.setOnClickListener(v -> {
            String h = store.getActiveHost();
            if (h.isEmpty()) openConnectDialog(null);
            else connectWifiDevice(h);
        });
        LinearLayout.LayoutParams recLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        recLp.leftMargin = dp(6);
        strip.addView(btnReconnect, recLp);

        return strip;
    }

    private View buildRemotePage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        // Mode switcher + Sensitivity
        LinearLayout navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setGravity(Gravity.CENTER_VERTICAL);

        LiquidViews.LiquidSegmentedControl modeSeg = new LiquidViews.LiquidSegmentedControl(this, glassEngine);
        modeSeg.setItems(new String[]{"Touchpad", "Clickpad"}, new String[]{"touchpad", "dpad"}, 0, (idx, val) -> {
            boolean pad = "touchpad".equals(val);
            touchpadView.setVisibility(pad ? View.VISIBLE : View.GONE);
            clickpadView.setVisibility(pad ? View.GONE : View.VISIBLE);
            sensSeg.setVisibility(pad ? View.VISIBLE : View.INVISIBLE);
        });
        LinearLayout.LayoutParams modeLp = new LinearLayout.LayoutParams(0, dp(36), 1.4f);
        modeLp.rightMargin = dp(8);
        navBar.addView(modeSeg, modeLp);

        sensSeg = new LiquidViews.LiquidSegmentedControl(this, glassEngine);
        sensSeg.setItems(new String[]{"Fine", "Med", "Fast"}, new String[]{"52", "34", "22"}, 1, (idx, val) -> {
            touchpadView.setSwipeStepDp(Float.parseFloat(val));
        });
        navBar.addView(sensSeg, new LinearLayout.LayoutParams(0, dp(36), 1f));
        page.addView(navBar, lpMatchWrap(0, 0, 0, dp(8)));

        // Touchpad / Clickpad Stage
        FrameLayout stage = new FrameLayout(this);
        touchpadView = new LiquidViews.LiquidTouchpadView(this, glassEngine, new LiquidViews.LiquidTouchpadView.PadListener() {
            @Override public void onKey(String key, String direction) { sendKey(key, direction); }
            @Override public void onMouseMove(int dx, int dy) { enqueueMouseEvent(dx, dy, 0, 0); }
            @Override public void onMouseClick(int buttons) { enqueueMouseEvent(0, 0, buttons, 0); }
            @Override public void onMouseWheel(int wheel) { enqueueMouseEvent(0, 0, 0, wheel); }
            @Override public void onHaptic(int ms) { doHaptic(ms); }
        });
        clickpadView = new LiquidViews.LiquidClickpadView(this, glassEngine, new LiquidViews.LiquidClickpadView.PadKeyListener() {
            @Override public void onKey(String key, String dir) { sendKey(key, dir); }
            @Override public void onHaptic(int ms) { doHaptic(ms); }
        });
        clickpadView.setVisibility(View.GONE);
        stage.addView(touchpadView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stage.addView(clickpadView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        stageLp.bottomMargin = dp(8);
        page.addView(stage, stageLp);

        // 4-col primary nav row
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        addGridBtn(navRow, "Back", LiquidViews.LiquidButton.ICON_BACK, "BACK", false, null, 14f, 0, false);
        addGridBtn(navRow, "Home", LiquidViews.LiquidButton.ICON_HOME, "HOME", false, "APP_SWITCH", 14f, dp(7), false);
        addGridBtn(navRow, "Search", LiquidViews.LiquidButton.ICON_SEARCH, "SEARCH", false, null, 14f, dp(7), false);
        addGridBtn(navRow, "Menu", LiquidViews.LiquidButton.ICON_MENU, "MENU", false, null, 14f, dp(7), false);
        page.addView(navRow, lpMatchHeight(dp(46), 0, 0, 0, dp(7)));

        // Rocker Grid (VOL | 2x2 | CH)
        LinearLayout rockerGrid = new LinearLayout(this);
        rockerGrid.setOrientation(LinearLayout.HORIZONTAL);

        // Volume Capsule
        LiquidViews.LiquidCardLayout volRocker = new LiquidViews.LiquidCardLayout(this, glassEngine, 18f);
        volRocker.addView(makeRockerBtn("VOL", LiquidViews.LiquidButton.ICON_VOL_UP, "VOLUME_UP", true), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        volRocker.addView(makeDivider());
        volRocker.addView(makeRockerBtn("", LiquidViews.LiquidButton.ICON_VOL_MUTE, "VOLUME_MUTE", false), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.72f));
        volRocker.addView(makeDivider());
        volRocker.addView(makeRockerBtn("", LiquidViews.LiquidButton.ICON_VOL_DOWN, "VOLUME_DOWN", true), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        rockerGrid.addView(volRocker, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.76f));

        // Center 2x2
        LinearLayout centerGrid = new LinearLayout(this);
        centerGrid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout r1 = new LinearLayout(this);
        addGridBtn(r1, "Input", 0, "TV_INPUT", false, null, 14f, 0, false);
        LiquidViews.LiquidButton typeBtn = new LiquidViews.LiquidButton(this, glassEngine);
        typeBtn.configure("Type", 0, 14f, false, false);
        typeBtn.setOnSimpleClick(() -> { doHaptic(10); switchToTab(1, true); });
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        tLp.leftMargin = dp(7);
        r1.addView(typeBtn, tLp);
        centerGrid.addView(r1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout r2 = new LinearLayout(this);
        addGridBtn(r2, "Info", 0, "INFO", false, null, 14f, 0, false);
        addGridBtn(r2, "Setup", 0, "SETTINGS", false, null, 14f, dp(7), false);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        r2Lp.topMargin = dp(7);
        centerGrid.addView(r2, r2Lp);

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.38f);
        cLp.leftMargin = dp(7);
        cLp.rightMargin = dp(7);
        rockerGrid.addView(centerGrid, cLp);

        // Channel Capsule
        LiquidViews.LiquidCardLayout chRocker = new LiquidViews.LiquidCardLayout(this, glassEngine, 18f);
        chRocker.addView(makeRockerBtn("CH", LiquidViews.LiquidButton.ICON_CH_UP, "CHANNEL_UP", true), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        chRocker.addView(makeDivider());
        chRocker.addView(makeRockerBtn("GUIDE", 0, "GUIDE", false), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.72f));
        chRocker.addView(makeDivider());
        chRocker.addView(makeRockerBtn("", LiquidViews.LiquidButton.ICON_CH_DOWN, "CHANNEL_DOWN", true), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        rockerGrid.addView(chRocker, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.76f));

        page.addView(rockerGrid, lpMatchHeight(dp(128), 0, 0, 0, dp(7)));

        // Media Bar
        LinearLayout mediaBar = new LinearLayout(this);
        mediaBar.setOrientation(LinearLayout.HORIZONTAL);
        addMediaBtn(mediaBar, LiquidViews.LiquidButton.ICON_PREV, "MEDIA_PREVIOUS", false, false, 1f, 0);
        addMediaBtn(mediaBar, LiquidViews.LiquidButton.ICON_REW, "MEDIA_REWIND", true, false, 1f, dp(6));
        addMediaBtn(mediaBar, LiquidViews.LiquidButton.ICON_PLAY_PAUSE, "MEDIA_PLAY_PAUSE", false, true, 1.45f, dp(6));
        addMediaBtn(mediaBar, LiquidViews.LiquidButton.ICON_FF, "MEDIA_FAST_FORWARD", true, false, 1f, dp(6));
        addMediaBtn(mediaBar, LiquidViews.LiquidButton.ICON_NEXT, "MEDIA_NEXT", false, false, 1f, dp(6));
        addMediaBtn(mediaBar, LiquidViews.LiquidButton.ICON_CC, "CAPTIONS", false, false, 0.95f, dp(6));
        page.addView(mediaBar, lpMatchHeight(dp(42), 0, 0, 0, 0));

        return page;
    }

    private View buildKeyboardPage() {
        ScrollView sv = makeGlassScrollView();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LiquidViews.LiquidCardLayout kbdCard = makeCard();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(makeText("TV Keyboard & Text Entry", 14.5f, true, 0xFFF5F5F7),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        imeIndicator = makeChip("Ready", false);
        head.addView(imeIndicator);
        kbdCard.addView(head, lpMatchWrap(0, 0, 0, dp(10)));

        LiquidViews.LiquidSegmentedControl modeSeg = new LiquidViews.LiquidSegmentedControl(this, glassEngine);
        modeSeg.setItems(new String[]{"Instant IME", "Keystrokes (YouTube)"}, new String[]{"ime", "keys"}, 0,
                (i, val) -> textMode = val);
        kbdCard.addView(modeSeg, lpMatchHeight(dp(40), 0, 0, 0, dp(10)));

        LinearLayout liveRow = new LinearLayout(this);
        liveRow.setOrientation(LinearLayout.HORIZONTAL);
        liveRow.setGravity(Gravity.CENTER_VERTICAL);
        liveRow.addView(makeText("Stream characters live while typing", 13f, false, 0xCCFFFFFF),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        chkLiveType = makeGlassSwitch();
        liveRow.addView(chkLiveType);
        kbdCard.addView(liveRow, lpMatchWrap(0, 0, 0, dp(10)));

        LinearLayout textRow = new LinearLayout(this);
        textRow.setOrientation(LinearLayout.HORIZONTAL);
        textRow.setGravity(Gravity.CENTER_VERTICAL);
        tvTextInput = makeEditText("Type search query, URL, or password...");
        tvTextInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        tvTextInput.setSingleLine(true);
        textRow.addView(tvTextInput, new LinearLayout.LayoutParams(0, dp(44), 1f));

        LiquidViews.LiquidButton sendBtn = new LiquidViews.LiquidButton(this, glassEngine);
        sendBtn.configure("Send", 0, 13f, true, false);
        Runnable submitAction = () -> {
            String text = tvTextInput.getText().toString();
            if (text.isEmpty() || chkLiveType.isChecked()) {
                sendKey("ENTER", "SHORT");
            } else {
                sendTextCmd(text, textMode);
            }
            suppressLiveWatch = true;
            tvTextInput.setText("");
            prevLiveText = "";
            suppressLiveWatch = false;
        };
        sendBtn.setOnSimpleClick(submitAction);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(dp(76), dp(44));
        sLp.leftMargin = dp(8);
        textRow.addView(sendBtn, sLp);
        kbdCard.addView(textRow, lpMatchWrap(0, 0, 0, dp(10)));

        tvTextInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                submitAction.run();
                return true;
            }
            return false;
        });
        tvTextInput.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DEL
                    && chkLiveType.isChecked() && tvTextInput.getText().length() == 0) {
                sendKey("DEL", "SHORT");
                return true;
            }
            return false;
        });
        tvTextInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (suppressLiveWatch) return;
                if (!chkLiveType.isChecked()) {
                    prevLiveText = s.toString();
                    return;
                }
                if (BaseInputConnection.getComposingSpanStart(s) >= 0) {
                    return; // Wait for IME composition commit
                }
                String cur = s.toString();
                int[] prevCps = toCodePoints(prevLiveText);
                int[] curCps = toCodePoints(cur);
                int prefix = 0;
                int minLen = Math.min(prevCps.length, curCps.length);
                while (prefix < minLen && prevCps[prefix] == curCps[prefix]) prefix++;
                int toDelete = prevCps.length - prefix;
                for (int i = 0; i < toDelete; i++) sendKey("DEL", "SHORT");
                if (prefix < curCps.length) {
                    String toAdd = new String(curCps, prefix, curCps.length - prefix);
                    sendTextCmd(toAdd, textMode);
                }
                prevLiveText = cur;
            }
        });

        LinearLayout actRow = new LinearLayout(this);
        addGridBtn(actRow, "Space", 0, "SPACE", false, null, 15f, 0, false);
        addGridBtn(actRow, "Delete", 0, "DEL", true, null, 15f, dp(8), false);
        addGridBtn(actRow, "Enter", 0, "ENTER", false, null, 15f, dp(8), true);
        addGridBtn(actRow, "Esc", 0, "ESCAPE", false, null, 15f, dp(8), false);
        kbdCard.addView(actRow, lpMatchHeight(dp(44), 0, 0, 0, 0));
        col.addView(kbdCard, lpMatchWrap(0, 0, 0, dp(10)));

        // Number Pad & Color Keys
        LiquidViews.LiquidCardLayout numCard = makeCard();
        numCard.addView(makeText("Number Pad & Color Keys", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(10)));
        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"*", "0", "#"}
        };
        for (String[] row : rows) {
            LinearLayout r = new LinearLayout(this);
            for (int c = 0; c < 3; c++) {
                String lbl = row[c];
                String key = "*".equals(lbl) ? "STAR" : ("#".equals(lbl) ? "POUND" : lbl);
                addGridBtn(r, lbl, 0, key, false, null, 14f, c == 0 ? 0 : dp(8), false);
            }
            numCard.addView(r, lpMatchHeight(dp(46), 0, 0, 0, dp(8)));
        }

        LinearLayout colorRow = new LinearLayout(this);
        String[][] cKeys = {{"Red", "PROG_RED", "#B91C1C"}, {"Green", "PROG_GREEN", "#15803D"},
                {"Yellow", "PROG_YELLOW", "#A16207"}, {"Blue", "PROG_BLUE", "#1D4ED8"}};
        for (int i = 0; i < cKeys.length; i++) {
            final String k = cKeys[i][1];
            TextView cb = new TextView(this);
            cb.setText(cKeys[i][0]);
            cb.setTextColor(0xFFFFFFFF);
            cb.setTextSize(12f);
            cb.setTypeface(Typeface.DEFAULT_BOLD);
            cb.setGravity(Gravity.CENTER);
            cb.setBackground(pillDrawable(Color.parseColor(cKeys[i][2]) & 0xCCFFFFFF | 0xCC000000, 0x44FFFFFF));
            cb.setOnClickListener(v -> sendKey(k, "SHORT"));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i > 0) clp.leftMargin = dp(8);
            colorRow.addView(cb, clp);
        }
        numCard.addView(colorRow);
        col.addView(numCard);

        sv.addView(col);
        return sv;
    }

    private View buildAppsPage() {
        ScrollView sv = makeGlassScrollView();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LiquidViews.LiquidCardLayout srcCard = makeCard();
        srcCard.addView(makeText("HDMI & TV Sources", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(10)));
        String[][] srcRows = {
                {"HDMI 1", "TV_INPUT_HDMI_1", "HDMI 2", "TV_INPUT_HDMI_2", "HDMI 3", "TV_INPUT_HDMI_3"},
                {"HDMI 4", "TV_INPUT_HDMI_4", "Live TV", "TV", "All Apps", "ALL_APPS"}
        };
        for (int r = 0; r < srcRows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < 3; i++) {
                addGridBtn(row, srcRows[r][i * 2], 0, srcRows[r][i * 2 + 1], false, null, 14f, i == 0 ? 0 : dp(8), false);
            }
            srcCard.addView(row, lpMatchHeight(dp(44), 0, 0, 0, r == 0 ? dp(8) : 0));
        }
        col.addView(srcCard, lpMatchWrap(0, 0, 0, dp(10)));

        LiquidViews.LiquidCardLayout launchCard = makeCard();
        launchCard.addView(makeText("App Launcher", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(10)));
        appsGrid = new LinearLayout(this);
        appsGrid.setOrientation(LinearLayout.VERTICAL);
        launchCard.addView(appsGrid);
        col.addView(launchCard, lpMatchWrap(0, 0, 0, dp(10)));

        LiquidViews.LiquidCardLayout addCard = makeCard();
        addCard.addView(makeText("Add Custom App Shortcut", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(8)));
        EditText appNameIn = makeEditText("App name (e.g. VLC, Stremio)");
        EditText appLinkIn = makeEditText("Package ID or URI (org.videolan.vlc)");
        LiquidViews.LiquidButton saveBtn = new LiquidViews.LiquidButton(this, glassEngine);
        saveBtn.configure("Save App Shortcut", 0, 13f, true, false);
        saveBtn.setOnSimpleClick(() -> {
            String n = appNameIn.getText().toString().trim();
            String l = appLinkIn.getText().toString().trim();
            if (n.isEmpty() || l.isEmpty()) {
                showToast("Both app name and package/URI are required", true);
                return;
            }
            store.addCustomApp(n, l, "", "", "");
            appNameIn.setText("");
            appLinkIn.setText("");
            renderApps();
            showToast("Added " + n, false);
        });
        addCard.addView(appNameIn, lpMatchHeight(dp(44), 0, 0, 0, dp(8)));
        addCard.addView(appLinkIn, lpMatchHeight(dp(44), 0, 0, 0, dp(8)));
        addCard.addView(saveBtn, lpMatchHeight(dp(44), 0, 0, 0, 0));
        col.addView(addCard);

        sv.addView(col);
        return sv;
    }

    private View buildToolsPage() {
        ScrollView sv = makeGlassScrollView();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // 1. IR Blaster Card
        irCard = makeCard();
        irCard.addView(makeText("IR Blaster Fallback", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(8)));
        irBrandSeg = new LiquidViews.LiquidSegmentedControl(this, glassEngine);
        irBrandSeg.setItems(new String[]{"Samsung", "LG / NEC"}, new String[]{"samsung", "lg"},
                "lg".equals(store.getIrBrand()) ? 1 : 0, (i, val) -> store.setIrBrand(val));
        irCard.addView(irBrandSeg, lpMatchHeight(dp(40), 0, 0, 0, dp(8)));
        String[][] irRows = {
                {"Power", "POWER", "Mute", "MUTE", "Vol +", "VOL_UP", "Vol -", "VOL_DOWN"},
                {"Ch +", "CH_UP", "Ch -", "CH_DOWN", "Input", "INPUT", "Menu", "MENU"}
        };
        for (int r = 0; r < irRows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < 4; i++) {
                final String cmd = irRows[r][i * 2 + 1];
                LiquidViews.LiquidButton b = new LiquidViews.LiquidButton(this, glassEngine);
                b.configure(irRows[r][i * 2], 0, 14f, false, false);
                b.setOnSimpleClick(() -> {
                    doHaptic(12);
                    cmdExecutor.execute(() -> {
                        if (!irManager.send(store.getIrBrand(), cmd)) {
                            showToast(irManager.hasEmitter() ? "Unsupported IR key" : "No IR blaster on device", true);
                        }
                    });
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
                if (i > 0) lp.leftMargin = dp(6);
                row.addView(b, lp);
            }
            irCard.addView(row, lpMatchWrap(0, 0, 0, r == 0 ? dp(6) : 0));
        }
        col.addView(irCard, lpMatchWrap(0, 0, 0, dp(10)));

        // 2. Liquid Glass Style Card
        LiquidViews.LiquidCardLayout styleCard = makeCard();
        styleCard.addView(makeText("Liquid Glass Style", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(8)));
        styleCard.addView(makeText("Nav & Glass Style", 11.5f, false, 0xAAFFFFFF), lpMatchWrap(0, 0, 0, dp(4)));
        LiquidViews.LiquidSegmentedControl styleSeg = new LiquidViews.LiquidSegmentedControl(this, glassEngine);
        String curStyle = store.getGlassStyle();
        int stIdx = "glassy".equals(curStyle) ? 1 : ("jelly".equals(curStyle) ? 2 : 0);
        styleSeg.setItems(new String[]{"Frosted", "Glassy", "Jelly"}, new String[]{"frosted", "glassy", "jelly"}, stIdx, (i, val) -> {
            doHaptic(12);
            store.setGlassStyle(val);
            double frost = "glassy".equals(val) ? 3.0 : ("jelly".equals(val) ? 11.0 : 8.0);
            try {
                JSONObject patch = new JSONObject().put("frost", frost);
                JSONObject bg = store.updateBackground(patch);
                glassEngine.setGlassStyle(val, store.getNavBloom());
                glassEngine.updateState(bg, store.readUploadedBackground(),
                        remoteManager != null ? remoteManager.getStateJson().optString("status", "disconnected") : "disconnected",
                        remoteManager != null ? remoteManager.getStateJson().optString("current_app", "") : "");
                syncBackgroundSliders(bg);
            } catch (JSONException ignored) {
            }
        });
        styleCard.addView(styleSeg, lpMatchHeight(dp(40), 0, 0, 0, dp(8)));

        styleCard.addView(makeText("Tab Glow", 11.5f, false, 0xAAFFFFFF), lpMatchWrap(0, 0, 0, dp(4)));
        LiquidViews.LiquidSegmentedControl bloomSeg = new LiquidViews.LiquidSegmentedControl(this, glassEngine);
        String curBloom = store.getNavBloom();
        int blIdx = "accent".equals(curBloom) ? 1 : ("off".equals(curBloom) ? 2 : 0);
        bloomSeg.setItems(new String[]{"White", "Aura", "Off"}, new String[]{"white", "accent", "off"}, blIdx, (i, val) -> {
            doHaptic(10);
            store.setNavBloom(val);
            glassEngine.setGlassStyle(store.getGlassStyle(), val);
        });
        styleCard.addView(bloomSeg, lpMatchHeight(dp(40), 0, 0, 0, 0));
        col.addView(styleCard, lpMatchWrap(0, 0, 0, dp(10)));

        // 3. Background & Frosted Glass Card
        LiquidViews.LiquidCardLayout bgCard = makeCard();
        bgCard.addView(makeText("Background & Frosted Glass", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(8)));
        String[][] presets = {
                {"App Aura", "ambient", "ambient", "Glacier", "preset", "glacier", "Aurora", "preset", "aurora"},
                {"Sunset", "preset", "sunset", "Midnight", "preset", "midnight", "Light Mist", "preset", "daylight"}
        };
        for (int r = 0; r < presets.length; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < 3; i++) {
                final String m = presets[r][i * 3 + 1];
                final String p = presets[r][i * 3 + 2];
                LiquidViews.LiquidButton b = new LiquidViews.LiquidButton(this, glassEngine);
                b.configure(presets[r][i * 3], 0, 14f, false, false);
                b.setOnSimpleClick(() -> updateBgPatch("mode", m, "preset", p));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
                if (i > 0) lp.leftMargin = dp(6);
                row.addView(b, lp);
            }
            bgCard.addView(row, lpMatchWrap(0, 0, 0, dp(6)));
        }

        LinearLayout bgBtnRow = new LinearLayout(this);
        LiquidViews.LiquidButton pickPhotoBtn = new LiquidViews.LiquidButton(this, glassEngine);
        pickPhotoBtn.configure("Upload Photo", 0, 13f, true, false);
        pickPhotoBtn.setOnSimpleClick(this::launchImagePicker);
        bgBtnRow.addView(pickPhotoBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        LiquidViews.LiquidButton customGradBtn = new LiquidViews.LiquidButton(this, glassEngine);
        customGradBtn.configure("Custom Gradient", 0, 13f, false, false);
        customGradBtn.setOnSimpleClick(this::showGradientDialog);
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        gLp.leftMargin = dp(8);
        bgBtnRow.addView(customGradBtn, gLp);

        LiquidViews.LiquidButton resetBgBtn = new LiquidViews.LiquidButton(this, glassEngine);
        resetBgBtn.configure("Reset", 0, 13f, false, false);
        resetBgBtn.setOnSimpleClick(() -> {
            store.deleteUploadedBackground();
            double frostPx = "glassy".equals(store.getGlassStyle()) ? 3.0 : ("jelly".equals(store.getGlassStyle()) ? 11.0 : 8.0);
            try {
                JSONObject patch = new JSONObject()
                        .put("mode", "ambient")
                        .put("blur", 14.0)
                        .put("dim", 24.0)
                        .put("frost", frostPx);
                applyAndSaveBg(patch);
                showToast("Background reset to App Aura", false);
            } catch (JSONException ignored) {
            }
        });
        LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(dp(74), dp(42));
        rbLp.leftMargin = dp(8);
        bgBtnRow.addView(resetBgBtn, rbLp);
        bgCard.addView(bgBtnRow, lpMatchWrap(0, dp(4), 0, dp(8)));

        valBgBlur = makeText("Wallpaper Blur: 14px", 12f, false, 0xCCFFFFFF);
        seekBgBlur = makeSeekBar(36, 14, v -> {
            valBgBlur.setText("Wallpaper Blur: " + v + "px");
            updateBgNumber("blur", v);
        });
        valBgDim = makeText("Background Dim: 24%", 12f, false, 0xCCFFFFFF);
        seekBgDim = makeSeekBar(75, 24, v -> {
            valBgDim.setText("Background Dim: " + v + "%");
            updateBgNumber("dim", v);
        });
        valFrost = makeText("Glass Frost: 8px", 12f, false, 0xCCFFFFFF);
        seekFrost = makeSeekBar(28, 6, v -> {
            int val = v + 2;
            valFrost.setText("Glass Frost: " + val + "px");
            updateBgNumber("frost", val);
        });
        bgCard.addView(valBgBlur);
        bgCard.addView(seekBgBlur);
        bgCard.addView(valBgDim);
        bgCard.addView(seekBgDim);
        bgCard.addView(valFrost);
        bgCard.addView(seekFrost);
        col.addView(bgCard, lpMatchWrap(0, 0, 0, dp(10)));

        // 4. Quick Macros Card
        LiquidViews.LiquidCardLayout macroCard = makeCard();
        macroCard.addView(makeText("Quick Macros", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(8)));
        macrosList = new LinearLayout(this);
        macrosList.setOrientation(LinearLayout.VERTICAL);
        macroCard.addView(macrosList, lpMatchWrap(0, 0, 0, dp(8)));
        EditText mNameIn = makeEditText("New macro name");
        EditText mStepsIn = makeEditText("key:HOME, wait:400, launch:https://www.youtube.com");
        LiquidViews.LiquidButton addMacroBtn = new LiquidViews.LiquidButton(this, glassEngine);
        addMacroBtn.configure("Add Macro", 0, 13f, false, false);
        addMacroBtn.setOnSimpleClick(() -> {
            String mn = mNameIn.getText().toString().trim();
            JSONArray steps = parseMacroSteps(mStepsIn.getText().toString().trim());
            if (mn.isEmpty() || steps.length() == 0) {
                showToast("Enter macro name & valid steps (key:HOME, wait:400)", true);
                return;
            }
            store.addMacro(mn, steps);
            mNameIn.setText("");
            mStepsIn.setText("");
            renderMacros();
            showToast("Macro saved", false);
        });
        macroCard.addView(mNameIn, lpMatchHeight(dp(44), 0, 0, 0, dp(6)));
        macroCard.addView(mStepsIn, lpMatchHeight(dp(44), 0, 0, 0, dp(8)));
        macroCard.addView(addMacroBtn, lpMatchHeight(dp(42), 0, 0, 0, 0));
        col.addView(macroCard, lpMatchWrap(0, 0, 0, dp(10)));

        // 5. Active TV Settings & Wake-on-LAN Card
        LiquidViews.LiquidCardLayout devCard = makeCard();
        devCard.addView(makeText("Active TV Settings & Wake-on-LAN", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(8)));
        cfgNameInput = makeEditText("Friendly TV Name");
        cfgMacInput = makeEditText("TV MAC (AA:BB:CC:DD:EE:FF)");
        LinearLayout imeRow = new LinearLayout(this);
        imeRow.setGravity(Gravity.CENTER_VERTICAL);
        imeRow.addView(makeText("Enable IME Text Sync", 13f, false, 0xCCFFFFFF),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cfgImeSwitch = makeGlassSwitch();
        cfgImeSwitch.setChecked(true);
        imeRow.addView(cfgImeSwitch);

        LinearLayout devBtns = new LinearLayout(this);
        LiquidViews.LiquidButton saveDevBtn = new LiquidViews.LiquidButton(this, glassEngine);
        saveDevBtn.configure("Save Settings", 0, 13f, true, false);
        saveDevBtn.setOnSimpleClick(this::saveActiveDeviceSettings);
        devBtns.addView(saveDevBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        LiquidViews.LiquidButton wolBtn = new LiquidViews.LiquidButton(this, glassEngine);
        wolBtn.configure("Send WOL", 0, 13f, false, false);
        wolBtn.setOnSimpleClick(() -> triggerWol(store.getActiveHost(), cfgMacInput.getText().toString().trim()));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        wLp.leftMargin = dp(8);
        devBtns.addView(wolBtn, wLp);

        devCard.addView(cfgNameInput, lpMatchHeight(dp(44), 0, 0, 0, dp(6)));
        devCard.addView(cfgMacInput, lpMatchHeight(dp(44), 0, 0, 0, dp(6)));
        devCard.addView(imeRow, lpMatchWrap(0, 0, 0, dp(8)));
        devCard.addView(devBtns);
        col.addView(devCard, lpMatchWrap(0, 0, 0, dp(10)));

        // 6. Raw Keycode Tester
        LiquidViews.LiquidCardLayout rawCard = makeCard();
        rawCard.addView(makeText("Raw Keycode Tester", 14.5f, true, 0xFFF5F5F7), lpMatchWrap(0, 0, 0, dp(8)));
        LinearLayout rawRow = new LinearLayout(this);
        EditText rawIn = makeEditText("e.g. TV_POWER, SLEEP, WAKEUP, 224");
        rawRow.addView(rawIn, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LiquidViews.LiquidButton rawSend = new LiquidViews.LiquidButton(this, glassEngine);
        rawSend.configure("Send", 0, 13f, false, false);
        rawSend.setOnSimpleClick(() -> {
            String k = rawIn.getText().toString().trim();
            if (!k.isEmpty()) {
                sendKey(k, "SHORT");
                showToast("Sent key: " + k, false);
            }
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(dp(76), dp(44));
        rLp.leftMargin = dp(8);
        rawRow.addView(rawSend, rLp);
        rawCard.addView(rawRow);
        col.addView(rawCard, lpMatchWrap(0, 0, 0, dp(10)));

        LiquidViews.LiquidCardLayout noteCard = makeCard();
        transportNoteView = makeText("", 12.5f, false, 0xB8FFFFFF);
        noteCard.addView(transportNoteView);
        col.addView(noteCard);

        sv.addView(col);
        return sv;
    }

    // ---- Rendering ----

    private void renderAll() {
        syncBackgroundSliders(store.getBackground());
        renderStatus();
        renderApps();
        renderMacros();
        syncDeviceSettingsForm();
        if (connectDialog != null && connectDialog.isShowing()) {
            renderSavedDevices();
            renderDiscoveredDevices();
            renderBtDevices();
        }
    }

    private void renderStatus() {
        JSONObject tv = remoteManager != null ? remoteManager.getStateJson() : new JSONObject();
        JSONObject bt = btManager.getBtState();
        btnBtQuick.setVisibility(bt.optBoolean("supported", false) ? View.VISIBLE : View.GONE);
        irCard.setVisibility(irManager.hasEmitter() ? View.VISIBLE : View.GONE);

        boolean usingBt = "bt".equals(currentTransport);
        btnBtQuick.setActiveAccent(usingBt || bt.optBoolean("connected", false));
        touchpadView.setBtMode(usingBt);
        transportNoteView.setText(usingBt
                ? "Bluetooth HID Mode: Acting as a native Bluetooth mouse, keyboard, and remote."
                : "Wi-Fi Mode: Connected via Android TV Remote v2 on your local Wi-Fi.");

        if (usingBt) {
            boolean btConn = bt.optBoolean("connected", false);
            statusDot.setBackground(circleDrawable(btConn ? 0xFF34D399 : 0xFF64748B));
            String devName = bt.optString("deviceName", "");
            tvNameView.setText(devName.isEmpty() ? "Bluetooth HID Remote" : devName);
            tvSubView.setText(btConn ? "Bluetooth Mouse & Keyboard Active" : "Tap to connect paired Bluetooth TV");
            chipAppText.setText("BT HID");
            chipVolText.setText(btConn ? "Cursor Ready" : "Offline");
            btnReconnect.setVisibility(View.GONE);
            btnImeJump.setVisibility(View.GONE);
            glassEngine.updateTvAura(btConn ? "connected" : "disconnected", "");
            return;
        }

        String st = tv.optString("status", "disconnected");
        String host = tv.optString("host", "");
        String name = tv.optString("name", "");
        String lastErr = tv.optString("last_error", "");
        boolean isOn = tv.optBoolean("is_on", false);

        int dotCol = "connected".equals(st) ? 0xFF34D399
                : ("connecting".equals(st) ? 0xFFFBBF24
                : ("error".equals(st) ? 0xFFF87171 : 0xFF64748B));
        statusDot.setBackground(circleDrawable(dotCol));

        if (host.isEmpty()) {
            tvNameView.setText("No TV Connected");
            tvSubView.setText("Tap to discover or pair TV");
        } else {
            tvNameView.setText(name.isEmpty() ? "Android TV (" + host + ")" : name);
            if ("connected".equals(st)) {
                tvSubView.setText(host + " · " + (isOn ? "Screen On" : "Standby"));
            } else if (!lastErr.isEmpty()) {
                tvSubView.setText(lastErr);
            } else {
                tvSubView.setText(host + " · " + st);
            }
        }

        chipAppText.setText(formatAppName(tv.optString("current_app", "")));

        JSONObject vol = tv.optJSONObject("volume");
        if (vol != null && vol.optInt("max", 0) > 0) {
            chipVolText.setText(vol.optBoolean("muted", false)
                    ? "Muted"
                    : (vol.optInt("level", 0) + "/" + vol.optInt("max", 0)));
        } else {
            chipVolText.setText("—");
        }

        boolean needsReconnect = !store.getActiveHost().isEmpty() && !"connected".equals(st);
        btnReconnect.setVisibility(needsReconnect ? View.VISIBLE : View.GONE);

        JSONObject ime = tv.optJSONObject("ime");
        String imeLabel = ime != null ? ime.optString("label", "") : "";
        btnImeJump.setVisibility(imeLabel.isEmpty() ? View.GONE : View.VISIBLE);
        if (!imeLabel.isEmpty()) {
            btnImeJump.setText("Type: " + imeLabel);
            imeIndicator.setText("Active: " + imeLabel);
        } else {
            imeIndicator.setText("connected".equals(st) ? "Ready" : "Offline");
        }
    }

    private void renderApps() {
        appsGrid.removeAllViews();
        JSONArray def = AppStore.buildDefaultApps();
        JSONArray cust = store.getCustomApps();
        List<JSONObject> all = new ArrayList<>();
        for (int i = 0; i < def.length(); i++) {
            JSONObject o = def.optJSONObject(i);
            if (o != null) {
                try { o.put("_custom", false); } catch (JSONException ignored) {}
                all.add(o);
            }
        }
        for (int i = 0; i < cust.length(); i++) {
            JSONObject o = cust.optJSONObject(i);
            if (o != null) {
                try { o.put("_custom", true); } catch (JSONException ignored) {}
                all.add(o);
            }
        }

        for (int i = 0; i < all.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            for (int c = 0; c < 2; c++) {
                if (i + c >= all.size()) {
                    row.addView(new View(this), new LinearLayout.LayoutParams(0, dp(54), 1f));
                    continue;
                }
                JSONObject app = all.get(i + c);
                String id = app.optString("id", "");
                String name = app.optString("name", "");
                String link = app.optString("link", "");
                String badge = app.optString("badge", "TV");
                String color = app.optString("color", "#38bdf8");
                boolean isCustom = app.optBoolean("_custom", false);

                LiquidViews.LiquidCardLayout tile = new LiquidViews.LiquidCardLayout(this, glassEngine, 16f);
                tile.setOrientation(LinearLayout.HORIZONTAL);
                tile.setGravity(Gravity.CENTER_VERTICAL);
                tile.setPadding(dp(10), dp(8), dp(10), dp(8));
                tile.setClickable(true);
                tile.setOnClickListener(v -> {
                    doHaptic(12);
                    launchAppCmd(name, link);
                });

                LiquidViews.LiquidAppIconView icon = new LiquidViews.LiquidAppIconView(
                        this, glassEngine, id, link, badge, parseColorOr(color, 0xFF38BDF8));
                LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(32), dp(32));
                icLp.rightMargin = dp(10);
                tile.addView(icon, icLp);

                TextView title = makeText(name, 13f, true, 0xFFF5F5F7);
                title.setSingleLine(true);
                title.setEllipsize(TextUtils.TruncateAt.END);
                tile.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (isCustom) {
                    TextView del = makeTwoStepDeleteButton("Remove", () -> {
                        store.deleteCustomApp(id);
                        renderApps();
                        showToast("Removed " + name, false);
                    });
                    tile.addView(del);
                }

                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, dp(50), 1f);
                if (c > 0) tLp.leftMargin = dp(8);
                row.addView(tile, tLp);
            }
            appsGrid.addView(row, lpMatchWrap(0, 0, 0, dp(8)));
        }
    }

    private void renderMacros() {
        macrosList.removeAllViews();
        JSONArray arr = store.getMacros();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject m = arr.optJSONObject(i);
            if (m == null) continue;
            String id = m.optString("id", "");
            String name = m.optString("name", "");
            JSONArray steps = m.optJSONArray("steps");
            StringBuilder summary = new StringBuilder();
            if (steps != null) {
                for (int j = 0; j < steps.length(); j++) {
                    JSONObject s = steps.optJSONObject(j);
                    if (s == null) continue;
                    if (summary.length() > 0) summary.append(" → ");
                    summary.append(s.optString("action")).append(":").append(s.optString("value"));
                }
            }

            LiquidViews.LiquidCardLayout item = new LiquidViews.LiquidCardLayout(this, glassEngine, 14f);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(12), dp(10), dp(12), dp(10));

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(makeText(name, 13.5f, true, 0xFFF5F5F7));
            TextView sub = makeText(summary.toString(), 11f, false, 0xA6FFFFFF);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(sub);
            item.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LiquidViews.LiquidButton runBtn = new LiquidViews.LiquidButton(this, glassEngine);
            runBtn.configure("Run", 0, 13f, true, false);
            runBtn.setOnSimpleClick(() -> {
                doHaptic(14);
                runMacroCmd(steps);
                showToast("Running \"" + name + "\"", false);
            });
            item.addView(runBtn, new LinearLayout.LayoutParams(dp(58), dp(34)));

            TextView del = makeTwoStepDeleteButton("Remove", () -> {
                store.deleteMacro(id);
                renderMacros();
                showToast("Deleted \"" + name + "\"", false);
            });
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.leftMargin = dp(6);
            item.addView(del, dLp);

            macrosList.addView(item, lpMatchWrap(0, 0, 0, dp(8)));
        }
    }

    private void syncDeviceSettingsForm() {
        JSONObject dev = store.getDevice(store.getActiveHost());
        if (dev == null) return;
        if (!cfgNameInput.hasFocus()) cfgNameInput.setText(dev.optString("name", ""));
        if (!cfgMacInput.hasFocus()) cfgMacInput.setText(dev.optString("mac", ""));
        cfgImeSwitch.setChecked(dev.optBoolean("enable_ime", true));
    }

    private void syncBackgroundSliders(JSONObject bg) {
        if (bg == null) return;
        int blur = (int) Math.round(bg.optDouble("blur", 14.0));
        int dim = (int) Math.round(bg.optDouble("dim", 24.0));
        int frost = (int) Math.round(bg.optDouble("frost", 8.0));
        seekBgBlur.setProgress(Math.max(0, Math.min(36, blur)));
        valBgBlur.setText("Wallpaper Blur: " + blur + "px");
        seekBgDim.setProgress(Math.max(0, Math.min(75, dim)));
        valBgDim.setText("Background Dim: " + dim + "%");
        seekFrost.setProgress(Math.max(0, Math.min(28, frost - 2)));
        valFrost.setText("Glass Frost: " + frost + "px");
    }

    // ---- Connect Modal ----

    private void openConnectDialog(String initialPane) {
        if (connectDialog == null) {
            buildConnectDialog();
        }
        String tr = initialPane != null ? initialPane : currentTransport;
        setModalPane("bt".equals(tr) ? "bt" : "wifi", false);
        renderSavedDevices();
        renderDiscoveredDevices();
        renderBtDevices();
        connectDialog.show();
    }

    private void buildConnectDialog() {
        connectDialog = new Dialog(this);
        connectDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window win = connectDialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setGravity(Gravity.BOTTOM);
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setShape(GradientDrawable.RECTANGLE);
        sheetBg.setCornerRadius(dp(24));
        sheetBg.setColor(0xEB0B1220);
        sheetBg.setStroke(dp(1), 0x4DFFFFFF);
        sheet.setBackground(sheetBg);
        sheet.setPadding(dp(16), dp(14), dp(16), dp(22));

        LinearLayout hdr = new LinearLayout(this);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(makeText("Connect TV", 16f, true, 0xFFF5F5F7),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView closeBtn = makeChip("Close", false);
        closeBtn.setOnClickListener(v -> connectDialog.dismiss());
        hdr.addView(closeBtn);
        sheet.addView(hdr, lpMatchWrap(0, 0, 0, dp(12)));

        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        modalTransportSeg = new LiquidViews.LiquidSegmentedControl(this, glassEngine);
        modalTransportSeg.setItems(
                new String[]{"Wi-Fi (Android TV)", "Bluetooth HID"},
                new String[]{"wifi", "bt"},
                "bt".equals(currentTransport) ? 1 : 0,
                (i, val) -> {
                    setModalPane(val, true);
                    if ("wifi".equals(val) || btManager.getBtState().optBoolean("connected", false)) {
                        currentTransport = val;
                        store.setTransport(val);
                        renderStatus();
                    }
                });
        modalTransportSeg.setVisibility(btManager.isSupported() ? View.VISIBLE : View.GONE);
        body.addView(modalTransportSeg, lpMatchHeight(dp(40), 0, 0, 0, dp(12)));

        // Wi-Fi Pane
        modalWifiPane = new LinearLayout(this);
        modalWifiPane.setOrientation(LinearLayout.VERTICAL);
        modalWifiPane.addView(makeText("PAIRED WI-FI TVS", 11f, true, 0x99FFFFFF), lpMatchWrap(0, 0, 0, dp(6)));
        savedDevicesList = new LinearLayout(this);
        savedDevicesList.setOrientation(LinearLayout.VERTICAL);
        modalWifiPane.addView(savedDevicesList, lpMatchWrap(0, 0, 0, dp(12)));

        modalWifiPane.addView(makeText("DISCOVER TVS ON WI-FI", 11f, true, 0x99FFFFFF), lpMatchWrap(0, 0, 0, dp(6)));
        LinearLayout scanRow = new LinearLayout(this);
        LiquidViews.LiquidButton qScanBtn = new LiquidViews.LiquidButton(this, glassEngine);
        qScanBtn.configure("Quick Scan", 0, 13f, false, false);
        qScanBtn.setOnSimpleClick(() -> runDiscovery(false, qScanBtn));
        scanRow.addView(qScanBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        LiquidViews.LiquidButton dScanBtn = new LiquidViews.LiquidButton(this, glassEngine);
        dScanBtn.configure("Deep Subnet Scan", 0, 13f, false, false);
        dScanBtn.setOnSimpleClick(() -> runDiscovery(true, dScanBtn));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        dLp.leftMargin = dp(8);
        scanRow.addView(dScanBtn, dLp);
        modalWifiPane.addView(scanRow, lpMatchWrap(0, 0, 0, dp(8)));

        discoveredList = new LinearLayout(this);
        discoveredList.setOrientation(LinearLayout.VERTICAL);
        modalWifiPane.addView(discoveredList, lpMatchWrap(0, 0, 0, dp(12)));

        modalWifiPane.addView(makeText("PAIR BY IP ADDRESS", 11f, true, 0x99FFFFFF), lpMatchWrap(0, 0, 0, dp(6)));
        LinearLayout pairRow = new LinearLayout(this);
        pairHostInput = makeEditText("TV IP (e.g. 192.168.0.106)");
        pairRow.addView(pairHostInput, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LiquidViews.LiquidButton pairBtn = new LiquidViews.LiquidButton(this, glassEngine);
        pairBtn.configure("Pair", 0, 13f, true, false);
        pairBtn.setOnSimpleClick(() -> {
            String h = pairHostInput.getText().toString().trim();
            if (!h.isEmpty()) startPairingFlow(h, pairBtn);
        });
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dp(76), dp(44));
        pLp.leftMargin = dp(8);
        pairRow.addView(pairBtn, pLp);
        modalWifiPane.addView(pairRow, lpMatchWrap(0, 0, 0, dp(8)));

        pinBox = makeCard();
        pinBox.setVisibility(View.GONE);
        pinPromptLabel = makeText("Enter 6-character PIN shown on TV:", 12.5f, false, 0xEEFFFFFF);
        pinBox.addView(pinPromptLabel, lpMatchWrap(0, 0, 0, dp(8)));
        LinearLayout pinRow = new LinearLayout(this);
        pairPinInput = makeEditText("A1B2C3");
        pairPinInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        pinRow.addView(pairPinInput, new LinearLayout.LayoutParams(0, dp(44), 1f));

        LiquidViews.LiquidButton verifyBtn = new LiquidViews.LiquidButton(this, glassEngine);
        verifyBtn.configure("Verify", 0, 13f, true, false);
        verifyBtn.setOnSimpleClick(() -> finishPairingFlow(verifyBtn));
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(dp(76), dp(44));
        vLp.leftMargin = dp(8);
        pinRow.addView(verifyBtn, vLp);

        LiquidViews.LiquidButton cancelPinBtn = new LiquidViews.LiquidButton(this, glassEngine);
        cancelPinBtn.configure("Cancel", 0, 13f, false, false);
        cancelPinBtn.setOnSimpleClick(() -> hidePinBox(true));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(72), dp(44));
        cLp.leftMargin = dp(6);
        pinRow.addView(cancelPinBtn, cLp);
        pinBox.addView(pinRow);
        modalWifiPane.addView(pinBox);
        body.addView(modalWifiPane);

        // Bluetooth HID Pane
        modalBtPane = new LinearLayout(this);
        modalBtPane.setOrientation(LinearLayout.VERTICAL);
        modalBtPane.setVisibility(View.GONE);
        modalBtPane.addView(makeText("BLUETOOTH MOUSE, KEYBOARD & REMOTE (ANDROID 9+)", 11f, true, 0x99FFFFFF),
                lpMatchWrap(0, 0, 0, dp(6)));
        modalBtPane.addView(makeText("Pair once in your TV's Bluetooth menu, then tap Connect below.", 12f, false, 0xAAFFFFFF),
                lpMatchWrap(0, 0, 0, dp(10)));
        LinearLayout btActions = new LinearLayout(this);
        LiquidViews.LiquidButton discBtn = new LiquidViews.LiquidButton(this, glassEngine);
        discBtn.configure("Make Discoverable", 0, 13f, true, false);
        discBtn.setOnSimpleClick(() -> {
            if (!btManager.hasPermissions() || !btManager.hasAdvertisePermission()) {
                pendingBtDiscoverable = true;
                requestBtPermissions();
            } else {
                launchDiscoverable();
            }
        });
        btActions.addView(discBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));

        LiquidViews.LiquidButton refBtBtn = new LiquidViews.LiquidButton(this, glassEngine);
        refBtBtn.configure("Refresh Paired", 0, 13f, false, false);
        refBtBtn.setOnSimpleClick(() -> {
            if (!btManager.hasPermissions()) requestBtPermissions();
            else btManager.initIfPermitted();
            renderBtDevices();
        });
        LinearLayout.LayoutParams rfLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        rfLp.leftMargin = dp(8);
        btActions.addView(refBtBtn, rfLp);
        modalBtPane.addView(btActions, lpMatchWrap(0, 0, 0, dp(10)));

        btDevicesList = new LinearLayout(this);
        btDevicesList.setOrientation(LinearLayout.VERTICAL);
        modalBtPane.addView(btDevicesList);
        body.addView(modalBtPane);

        sv.addView(body);
        int maxH = Math.min(dp(500), Math.round(getResources().getDisplayMetrics().heightPixels * 0.72f));
        sheet.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));
        connectDialog.setContentView(sheet);
        connectDialog.setOnDismissListener(d -> hidePinBox(true));
    }

    private void setModalPane(String pane, boolean animate) {
        boolean isBt = "bt".equals(pane);
        modalTransportSeg.setSelectedValue(isBt ? "bt" : "wifi", animate);
        modalWifiPane.setVisibility(isBt ? View.GONE : View.VISIBLE);
        modalBtPane.setVisibility(isBt ? View.VISIBLE : View.GONE);
        if (isBt) {
            if (!btManager.hasPermissions()) requestBtPermissions();
            else btManager.initIfPermitted();
            renderBtDevices();
        }
    }

    private void renderSavedDevices() {
        if (savedDevicesList == null) return;
        savedDevicesList.removeAllViews();
        List<JSONObject> devs = store.listDevices();
        if (devs.isEmpty()) {
            savedDevicesList.addView(makeText("No paired TVs yet. Run Quick Scan or enter TV IP below.", 12f, false, 0x99FFFFFF));
            return;
        }
        String activeHost = store.getActiveHost();
        JSONObject tvState = remoteManager != null ? remoteManager.getStateJson() : new JSONObject();

        for (JSONObject dev : devs) {
            String host = dev.optString("host", "");
            String name = dev.optString("name", host);
            String mac = dev.optString("mac", "");
            boolean paired = dev.optBoolean("paired", false);
            boolean isCurrent = host.equals(activeHost);
            boolean isConn = isCurrent && "connected".equals(tvState.optString("status"));
            boolean tlsErr = isCurrent && "error".equals(tvState.optString("status"));

            LinearLayout row = makeListRow();
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(makeText(name + (isConn ? " · Connected" : (isCurrent ? " · Active" : "")), 13.5f, true, 0xFFF5F5F7));
            info.addView(makeText(host + (paired ? " · Paired" : " · Not paired") + (mac.isEmpty() ? "" : " · " + mac), 11f, false, 0xA6FFFFFF));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (!paired || tlsErr) {
                LiquidViews.LiquidButton rp = new LiquidViews.LiquidButton(this, glassEngine);
                rp.configure(tlsErr ? "Re-pair" : "Pair", 0, 13f, true, false);
                rp.setOnSimpleClick(() -> {
                    pairHostInput.setText(host);
                    startPairingFlow(host, rp);
                });
                row.addView(rp, new LinearLayout.LayoutParams(dp(64), dp(34)));
            }

            LiquidViews.LiquidButton useBtn = new LiquidViews.LiquidButton(this, glassEngine);
            useBtn.configure(isCurrent ? (isConn ? "Reconnect" : "Retry") : "Connect", 0, 13f, false, false);
            useBtn.setOnSimpleClick(() -> {
                hidePinBox(true);
                connectWifiDevice(host);
                connectDialog.dismiss();
            });
            LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(dp(78), dp(34));
            uLp.leftMargin = dp(6);
            row.addView(useBtn, uLp);

            TextView del = makeTwoStepDeleteButton("Remove", () -> {
                if (host.equals(pendingPairHost)) hidePinBox(true);
                deleteSavedDevice(host);
            });
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dLp.leftMargin = dp(6);
            row.addView(del, dLp);

            savedDevicesList.addView(row, lpMatchWrap(0, 0, 0, dp(6)));
        }
    }

    private void renderDiscoveredDevices() {
        if (discoveredList == null || !hasScannedOnce) return;
        discoveredList.removeAllViews();
        if (lastDiscovered.length() == 0) {
            discoveredList.addView(makeText("No TVs found automatically. Try Deep Subnet Scan or enter TV IP below.", 12f, false, 0x99FFFFFF));
            return;
        }
        for (int i = 0; i < lastDiscovered.length(); i++) {
            JSONObject tv = lastDiscovered.optJSONObject(i);
            if (tv == null) continue;
            String host = tv.optString("host", "");
            String name = tv.optString("name", host);
            String src = tv.optString("source", "");
            boolean paired = tv.optBoolean("paired", false) || (store.getDevice(host) != null && store.getDevice(host).optBoolean("paired", false));

            LinearLayout row = makeListRow();
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(makeText(name, 13.5f, true, 0xFFF5F5F7));
            info.addView(makeText(host + " · " + src + (paired ? " · Paired" : ""), 11f, false, 0xA6FFFFFF));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LiquidViews.LiquidButton act = new LiquidViews.LiquidButton(this, glassEngine);
            act.configure(paired ? "Connect" : "Pair", 0, 13f, !paired, false);
            act.setOnSimpleClick(() -> {
                if (paired) {
                    hidePinBox(true);
                    connectWifiDevice(host);
                    connectDialog.dismiss();
                } else {
                    pairHostInput.setText(host);
                    startPairingFlow(host, act);
                }
            });
            row.addView(act, new LinearLayout.LayoutParams(dp(74), dp(34)));
            discoveredList.addView(row, lpMatchWrap(0, 0, 0, dp(6)));
        }
    }

    private void renderBtDevices() {
        if (btDevicesList == null) return;
        btDevicesList.removeAllViews();
        JSONObject bt = btManager.getBtState();
        if (bt.optBoolean("permitted", false) && !bt.optBoolean("enabled", false)) {
            btDevicesList.addView(makeText("Bluetooth is off. Turn on Bluetooth first, then tap Refresh Paired.", 12f, false, 0x99FFFFFF));
            return;
        }
        JSONArray devs = bt.optJSONArray("devices");
        if (devs == null || devs.length() == 0) {
            btDevicesList.addView(makeText("No paired Bluetooth devices found. Tap Make Discoverable and pair from TV settings.", 12f, false, 0x99FFFFFF));
            return;
        }
        String connAddr = bt.optString("deviceAddress", "");
        boolean isBtConn = bt.optBoolean("connected", false);
        for (int i = 0; i < devs.length(); i++) {
            JSONObject d = devs.optJSONObject(i);
            if (d == null) continue;
            String addr = d.optString("address", "");
            String name = d.optString("name", addr);
            boolean thisConn = isBtConn && addr.equals(connAddr);

            LinearLayout row = makeListRow();
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.addView(makeText(name, 13.5f, true, 0xFFF5F5F7));
            info.addView(makeText(addr + (thisConn ? " · Connected" : ""), 11f, false, 0xA6FFFFFF));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LiquidViews.LiquidButton btn = new LiquidViews.LiquidButton(this, glassEngine);
            btn.configure(thisConn ? "Disconnect" : "Connect", 0, 13f, !thisConn, false);
            btn.setOnSimpleClick(() -> {
                btn.setEnabled(false);
                btn.configure(thisConn ? "..." : "Wait...", 0, 13f, !thisConn, false);
                if (thisConn) {
                    btManager.disconnect();
                    btn.setEnabled(true);
                    renderBtDevices();
                } else {
                    connectBtDevice(addr, () -> {
                        btn.setEnabled(true);
                        renderBtDevices();
                    });
                }
            });
            row.addView(btn, new LinearLayout.LayoutParams(dp(92), dp(34)));
            btDevicesList.addView(row, lpMatchWrap(0, 0, 0, dp(6)));
        }
    }

    // ---- Native Actions & Backend Calls ----

    private void switchToTab(int idx, boolean focusInput) {
        currentTab = idx;
        for (int i = 0; i < 4; i++) {
            tabPages[i].setVisibility(i == idx ? View.VISIBLE : View.GONE);
        }
        tabBar.setActiveTab(idx, true);
        if (idx == 1 && focusInput && tvTextInput != null) {
            tvTextInput.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(tvTextInput, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void sendKey(String key, String dir) {
        cmdExecutor.execute(() -> {
            try {
                if ("bt".equals(currentTransport)) {
                    if (!btManager.sendKey(key, dir)) {
                        if (!btManager.getBtState().optBoolean("connected", false)) {
                            throw new IllegalStateException("Connect a Bluetooth TV first");
                        }
                        throw new IllegalStateException("Key '" + key + "' not supported over Bluetooth HID");
                    }
                } else {
                    if (remoteManager == null) throw new IllegalStateException("TV engine starting...");
                    remoteManager.sendKey(key, dir);
                }
            } catch (Exception e) {
                showToast(e.getMessage(), true);
            }
        });
    }

    private void sendTextCmd(String text, String mode) {
        cmdExecutor.execute(() -> {
            try {
                if ("bt".equals(currentTransport)) {
                    if (!btManager.sendText(text)) {
                        String err = btManager.getLastError();
                        throw new IllegalStateException(err.isEmpty() ? "Connect a Bluetooth TV first" : err);
                    }
                } else {
                    if (remoteManager == null) throw new IllegalStateException("TV engine starting...");
                    remoteManager.sendText(text, mode);
                }
            } catch (Exception e) {
                showToast(e.getMessage(), true);
            }
        });
    }

    private void launchAppCmd(String name, String link) {
        cmdExecutor.execute(() -> {
            try {
                if ("bt".equals(currentTransport)) {
                    if (link.regionMatches(true, 0, "key:", 0, 4)) {
                        String k = link.substring(4).trim();
                        if (!btManager.sendKey(k, "SHORT")) throw new IllegalStateException("Connect a Bluetooth TV first");
                        showToast("Opened " + name, false);
                    } else if ("com.android.tv.settings".equals(link)) {
                        if (!btManager.sendKey("SETTINGS", "SHORT")) throw new IllegalStateException("Connect a Bluetooth TV first");
                        showToast("Opened " + name, false);
                    } else {
                        throw new IllegalStateException("App launch requires Wi-Fi mode");
                    }
                } else {
                    if (remoteManager == null) throw new IllegalStateException("TV engine starting...");
                    remoteManager.launchApp(link);
                    showToast("Launching " + name + "...", false);
                }
            } catch (Exception e) {
                showToast(e.getMessage(), true);
            }
        });
    }

    private void runMacroCmd(JSONArray steps) {
        if (steps == null) return;
        apiExecutor.execute(() -> {
            try {
                if ("bt".equals(currentTransport)) {
                    if (!btManager.getBtState().optBoolean("connected", false)) {
                        throw new IllegalStateException("Connect a Bluetooth TV first");
                    }
                    synchronized (btMacroLock) {
                        for (int i = 0; i < steps.length(); i++) {
                            JSONObject s = steps.optJSONObject(i);
                            if (s == null) continue;
                            String action = s.optString("action", "").toLowerCase(Locale.US);
                            String value = s.optString("value", "");
                            int delay = Math.max(0, Math.min(10000, s.optInt("delay_ms", 0)));
                            if ("key".equals(action) && !value.isEmpty()) {
                                if (!btManager.sendKey(value, "SHORT")) throw new IllegalStateException("Key not supported over BT: " + value);
                            } else if ("text".equals(action) && !value.isEmpty()) {
                                if (!btManager.sendText(value)) throw new IllegalStateException(btManager.getLastError());
                            } else if ("launch".equals(action) && !value.isEmpty()) {
                                if (value.regionMatches(true, 0, "key:", 0, 4)) {
                                    btManager.sendKey(value.substring(4).trim(), "SHORT");
                                } else {
                                    throw new IllegalStateException("Macro app launch requires Wi-Fi mode");
                                }
                            }
                            if (delay > 0) Thread.sleep(delay);
                        }
                    }
                } else {
                    if (remoteManager == null) throw new IllegalStateException("Not connected");
                    remoteManager.runMacro(steps);
                }
            } catch (Exception e) {
                showToast(e.getMessage(), true);
            }
        });
    }

    private void connectWifiDevice(String host) {
        if (remoteManager == null || host == null || host.trim().isEmpty()) return;
        String h = host.trim();
        JSONObject dev = store.getDevice(h);
        store.setActiveHost(h);
        currentTransport = "wifi";
        store.setTransport("wifi");
        remoteManager.connect(
                h,
                dev != null ? dev.optInt("api_port", 6466) : 6466,
                dev != null ? dev.optString("name", "") : "",
                dev != null ? dev.optString("mac", "") : "",
                dev == null || dev.optBoolean("enable_ime", true)
        );
        renderAll();
        showToast("Connecting to " + (dev != null ? dev.optString("name", h) : h) + "...", false);
    }

    private void deleteSavedDevice(String host) {
        boolean wasActive = host.equals(store.getActiveHost());
        boolean wasRemote = remoteManager != null && host.equals(remoteManager.getStateJson().optString("host", ""));
        store.deleteDevice(host);
        if (remoteManager != null && (wasActive || wasRemote)) {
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
                if (wasActive && !nextActive.isEmpty()) store.setActiveHost("");
                remoteManager.disconnect();
            }
        }
        renderAll();
        showToast("Removed " + host, false);
    }

    private void runDiscovery(boolean deep, LiquidViews.LiquidButton btn) {
        if (discoveryManager == null) {
            showToast("Discovery initializing...", true);
            return;
        }
        btn.setEnabled(false);
        btn.configure(deep ? "Scanning..." : "Searching...", 0, 13f, false, false);
        discoveredList.removeAllViews();
        discoveredList.addView(makeText(deep ? "Scanning local /24 subnet..." : "Searching Wi-Fi (mDNS)...", 12f, false, 0xAAFFFFFF));
        apiExecutor.execute(() -> {
            JSONArray res = discoveryManager.discover(deep);
            mainHandler.post(() -> {
                if (destroyed) return;
                btn.setEnabled(true);
                btn.configure(deep ? "Deep Subnet Scan" : "Quick Scan", 0, 13f, false, false);
                hasScannedOnce = true;
                lastDiscovered = res;
                renderDiscoveredDevices();
            });
        });
    }

    private void startPairingFlow(String host, LiquidViews.LiquidButton btn) {
        if (remoteManager == null) {
            showToast("Remote engine still starting", true);
            return;
        }
        if (!pendingPairHost.isEmpty() && !pendingPairHost.equals(host)) {
            hidePinBox(true);
        }
        final int myEpoch = ++pairEpoch;
        btn.setEnabled(false);
        btn.configure("Pairing...", 0, 13f, true, false);
        showToast("Connecting to " + host + " for pairing...", false);
        apiExecutor.execute(() -> {
            try {
                JSONObject res = remoteManager.startPairing(host, 6467);
                mainHandler.post(() -> {
                    btn.setEnabled(true);
                    btn.configure("Pair", 0, 13f, true, false);
                    if (myEpoch != pairEpoch || connectDialog == null || !connectDialog.isShowing()) {
                        apiExecutor.execute(() -> remoteManager.cancelPairing());
                        return;
                    }
                    pendingPairHost = host;
                    pinBox.setVisibility(View.VISIBLE);
                    String tvName = res.optJSONObject("tv") != null ? res.optJSONObject("tv").optString("name", host) : host;
                    pinPromptLabel.setText("Enter the 6-character code shown on " + tvName + ":");
                    pairPinInput.setText("");
                    pairPinInput.requestFocus();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    btn.setEnabled(true);
                    btn.configure("Pair", 0, 13f, true, false);
                    if (myEpoch == pairEpoch) showToast(e.getMessage(), true);
                });
            }
        });
    }

    private void finishPairingFlow(LiquidViews.LiquidButton btn) {
        if (remoteManager == null) return;
        String pin = pairPinInput.getText().toString().replaceAll("[^0-9A-Fa-f]", "").toUpperCase(Locale.US);
        pairPinInput.setText(pin);
        if (pin.length() != 6) {
            showToast("Enter the 6-character hex code shown on TV", true);
            return;
        }
        btn.setEnabled(false);
        btn.configure("...", 0, 13f, true, false);
        apiExecutor.execute(() -> {
            try {
                JSONObject res = remoteManager.finishPairing(pin, 6466, 6467, "");
                mainHandler.post(() -> {
                    btn.setEnabled(true);
                    btn.configure("Verify", 0, 13f, true, false);
                    hidePinBox(false);
                    currentTransport = "wifi";
                    store.setTransport("wifi");
                    renderAll();
                    JSONObject dev = res.optJSONObject("device");
                    showToast("Paired with " + (dev != null ? dev.optString("name", "TV") : "TV") + "!", false);
                    if (connectDialog != null && connectDialog.isShowing()) connectDialog.dismiss();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    btn.setEnabled(true);
                    btn.configure("Verify", 0, 13f, true, false);
                    showToast(e.getMessage(), true);
                    if (e.getMessage() != null && e.getMessage().contains("No active pairing session")) {
                        hidePinBox(false);
                    }
                });
            }
        });
    }

    private void hidePinBox(boolean cancelRemote) {
        pairEpoch++;
        boolean hadPending = !pendingPairHost.isEmpty() || (pinBox != null && pinBox.getVisibility() == View.VISIBLE);
        pendingPairHost = "";
        if (pinBox != null) pinBox.setVisibility(View.GONE);
        if (pairPinInput != null) pairPinInput.setText("");
        if (cancelRemote && hadPending && remoteManager != null) {
            apiExecutor.execute(() -> remoteManager.cancelPairing());
        }
    }

    private void connectBtDevice(String addr, Runnable onDone) {
        if (!btManager.hasPermissions()) {
            pendingBtConnectAddress = addr;
            requestBtPermissions();
            if (onDone != null) onDone.run();
            return;
        }
        apiExecutor.execute(() -> {
            try {
                boolean ok = btManager.connect(addr);
                mainHandler.post(() -> {
                    if (ok) {
                        currentTransport = "bt";
                        store.setTransport("bt");
                        renderAll();
                        if (connectDialog != null && connectDialog.isShowing()) connectDialog.dismiss();
                        showToast("Bluetooth HID connected", false);
                    } else {
                        String err = btManager.getLastError();
                        showToast(err.isEmpty() ? "Bluetooth connection failed" : err, true);
                    }
                    if (onDone != null) onDone.run();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    showToast(e.getMessage(), true);
                    if (onDone != null) onDone.run();
                });
            }
        });
    }

    private void saveActiveDeviceSettings() {
        String h = store.getActiveHost();
        if (h.isEmpty()) {
            showToast("Connect a TV first", true);
            return;
        }
        JSONObject before = store.getDevice(h);
        boolean prevIme = before == null || before.optBoolean("enable_ime", true);
        boolean nextIme = cfgImeSwitch.isChecked();
        String nextName = cfgNameInput.getText().toString().trim();
        String nextMac = cfgMacInput.getText().toString().trim();
        try {
            JSONObject patch = new JSONObject()
                    .put("host", h)
                    .put("name", nextName)
                    .put("mac", nextMac)
                    .put("enable_ime", nextIme);
            JSONObject updated = store.upsertDevice(patch);
            if (updated != null && remoteManager != null) {
                JSONObject st = remoteManager.getStateJson();
                if (h.equals(st.optString("host", ""))) {
                    String status = st.optString("status", "");
                    boolean activeLink = "connected".equals(status) || "connecting".equals(status);
                    if (!activeLink || nextIme != prevIme) {
                        remoteManager.connect(h, updated.optInt("api_port", 6466),
                                updated.optString("name", ""), updated.optString("mac", ""), nextIme);
                    } else {
                        remoteManager.updateDeviceMetadata(updated.optString("name", ""), updated.optString("mac", ""));
                    }
                }
            }
            renderAll();
            showToast("TV settings saved", false);
        } catch (JSONException ignored) {
        }
    }

    private void triggerWol(String host, String mac) {
        if (discoveryManager == null) {
            showToast("Discovery not ready", true);
            return;
        }
        apiExecutor.execute(() -> {
            try {
                JSONObject res = discoveryManager.sendWol(host, mac);
                showToast("Wake-on-LAN sent to " + res.optString("mac"), false);
            } catch (Exception e) {
                showToast(e.getMessage(), true);
            }
        });
    }

    private void updateBgPatch(String k1, String v1, String k2, String v2) {
        try {
            JSONObject patch = new JSONObject().put(k1, v1).put(k2, v2);
            applyAndSaveBg(patch);
        } catch (JSONException ignored) {
        }
    }

    private void updateBgNumber(String key, double val) {
        try {
            applyAndSaveBg(new JSONObject().put(key, val));
        } catch (JSONException ignored) {
        }
    }

    private void applyAndSaveBg(JSONObject patch) {
        JSONObject bg = store.updateBackground(patch);
        JSONObject tv = remoteManager != null ? remoteManager.getStateJson() : new JSONObject();
        glassEngine.updateState(bg, store.readUploadedBackground(),
                tv.optString("status", "disconnected"), tv.optString("current_app", ""));
    }

    private void showGradientDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(10));
        JSONObject bg = store.getBackground();
        EditText c1In = new EditText(this);
        c1In.setHint("Color 1 hex (e.g. #0ea5e9)");
        c1In.setText(bg.optString("color1", "#0c1324"));
        EditText c2In = new EditText(this);
        c2In.setHint("Color 2 hex (e.g. #6366f1)");
        c2In.setText(bg.optString("color2", "#162544"));
        box.addView(c1In);
        box.addView(c2In);

        new AlertDialog.Builder(this)
                .setTitle("Custom Gradient Colors")
                .setView(box)
                .setPositiveButton("Apply", (d, w) -> {
                    try {
                        JSONObject patch = new JSONObject()
                                .put("mode", "gradient")
                                .put("color1", c1In.getText().toString().trim())
                                .put("color2", c2In.getText().toString().trim());
                        applyAndSaveBg(patch);
                        showToast("Gradient applied", false);
                    } catch (JSONException ignored) {
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- Permissions & Image Picker ----

    private void launchImagePicker() {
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
    }

    private void requestBtPermissions() {
        if (Build.VERSION.SDK_INT < 31) return;
        List<String> needed = new ArrayList<>();
        for (String p : new String[]{"android.permission.BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_ADVERTISE"}) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) needed.add(p);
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
                showToast("Could not open Bluetooth settings: " + e.getMessage(), true);
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            apiExecutor.execute(() -> handlePickedBackground(uri));
        } else if (requestCode == REQ_BT_DISCOVERABLE) {
            if (resultCode > 0) showToast("Phone visible to TV for " + resultCode + "s", false);
            renderAll();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BT_PERMS) {
            if (btManager.hasPermissions()) {
                btManager.initIfPermitted();
                renderAll();
                if (pendingBtDiscoverable) {
                    pendingBtDiscoverable = false;
                    if (btManager.hasAdvertisePermission()) launchDiscoverable();
                    else showToast("Bluetooth advertise permission denied", true);
                }
                String pendingAddr = pendingBtConnectAddress;
                pendingBtConnectAddress = null;
                if (pendingAddr != null) connectBtDevice(pendingAddr, null);
            } else {
                pendingBtConnectAddress = null;
                pendingBtDiscoverable = false;
                showToast("Bluetooth permission denied", true);
            }
        }
    }

    private void handlePickedBackground(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) throw new IllegalStateException("Cannot open image");
                BitmapFactory.decodeStream(is, null, bounds);
            }
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            int sample = 1;
            while (maxDim / sample > 1440) sample *= 2;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) throw new IllegalStateException("Cannot read image");
                bmp = BitmapFactory.decodeStream(is, null, opts);
            }
            if (bmp == null) throw new IllegalStateException("Unsupported image format");

            int rotation = 0;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is != null) {
                    ExifInterface exif = new ExifInterface(is);
                    int o = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                    if (o == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
                    else if (o == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
                    else if (o == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
                }
            } catch (Throwable ignored) {}

            Bitmap finalBmp = bmp;
            if (rotation != 0 || Math.max(bmp.getWidth(), bmp.getHeight()) > 1440) {
                int longest = Math.max(bmp.getWidth(), bmp.getHeight());
                float scale = longest > 1440 ? (1440f / longest) : 1.0f;
                Matrix m = new Matrix();
                if (scale < 1f) m.postScale(scale, scale);
                if (rotation != 0) m.postRotate(rotation);
                Bitmap t = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (t != bmp) { bmp.recycle(); finalBmp = t; }
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            finalBmp.compress(Bitmap.CompressFormat.JPEG, 88, bos);
            finalBmp.recycle();

            JSONObject bg = store.saveUploadedBackground(bos.toByteArray());
            mainHandler.post(() -> {
                if (!destroyed) {
                    JSONObject tv = remoteManager != null ? remoteManager.getStateJson() : new JSONObject();
                    glassEngine.updateState(bg, store.readUploadedBackground(),
                            tv.optString("status", "disconnected"), tv.optString("current_app", ""));
                    showToast("Custom wallpaper applied", false);
                }
            });
        } catch (Throwable e) {
            showToast("Wallpaper error: " + e.getMessage(), true);
        }
    }

    // ---- Mouse Coalescing Queue ----

    private void enqueueMouseEvent(int dx, int dy, int buttons, int wheel) {
        if (destroyed || mouseExecutor.isShutdown()) return;
        synchronized (mouseLock) {
            MouseEvent tail = mouseQueue.peekLast();
            if (tail != null && tail.buttons == buttons) {
                tail.dx += dx;
                tail.dy += dy;
                tail.wheel += wheel;
            } else {
                if (mouseQueue.size() > 64) mouseQueue.pollFirst();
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
            int dx = ev.dx, dy = ev.dy, wheel = ev.wheel, buttons = ev.buttons;
            do {
                int sx = Math.max(-127, Math.min(127, dx));
                int sy = Math.max(-127, Math.min(127, dy));
                int sw = Math.max(-127, Math.min(127, wheel));
                btManager.sendMouse(sx, sy, buttons, sw);
                dx -= sx; dy -= sy; wheel -= sw;
            } while ((dx != 0 || dy != 0 || wheel != 0) && !destroyed);
        }
    }

    // ---- Helpers ----

    @SuppressWarnings("deprecation")
    private void doHaptic(int ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createOneShot(Math.max(5L, Math.min(80L, ms)), VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Throwable ignored) {}
    }

    private void showToast(String msg, boolean isError) {
        if (destroyed || msg == null || msg.isEmpty()) return;
        mainHandler.post(() -> {
            if (destroyed || toastBanner == null) return;
            toastBanner.setText(msg);
            toastBanner.setBackground(pillDrawable(
                    isError ? 0xCC7F1D1D : 0xCC0F172A,
                    isError ? 0x88F87171 : 0x55FFFFFF));
            toastBanner.setVisibility(View.VISIBLE);
            mainHandler.removeCallbacks(hideToastRunnable);
            mainHandler.postDelayed(hideToastRunnable, 3200L);
        });
    }

    private void bindKeyAction(LiquidViews.LiquidButton btn, String key, boolean supportsHold, String longKey) {
        btn.setActionListener(supportsHold || longKey != null, new LiquidViews.LiquidButton.ActionListener() {
            @Override public void onTap() { doHaptic(10); sendKey(key, "SHORT"); }
            @Override public void onLongStart() {
                doHaptic(18);
                if (longKey != null) sendKey(longKey, "SHORT");
                else sendKey(key, "START_LONG");
            }
            @Override public void onLongEnd() {
                if (longKey == null && supportsHold) sendKey(key, "END_LONG");
            }
        });
    }

    private void addGridBtn(LinearLayout row, String label, int icon, String key,
                            boolean hold, String longKey, float radiusDp, int leftMargin, boolean primary) {
        LiquidViews.LiquidButton b = new LiquidViews.LiquidButton(this, glassEngine);
        b.configure(label, icon, radiusDp, primary, false);
        bindKeyAction(b, key, hold, longKey);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.leftMargin = leftMargin;
        row.addView(b, lp);
    }

    private void addMediaBtn(LinearLayout bar, int icon, String key, boolean hold, boolean primary, float weight, int leftMargin) {
        LiquidViews.LiquidButton b = new LiquidViews.LiquidButton(this, glassEngine);
        b.configure("", icon, 13f, primary, false);
        bindKeyAction(b, key, hold, null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.leftMargin = leftMargin;
        bar.addView(b, lp);
    }

    private LiquidViews.LiquidButton makeRockerBtn(String label, int icon, String key, boolean hold) {
        LiquidViews.LiquidButton b = new LiquidViews.LiquidButton(this, glassEngine);
        b.configure(label, icon, 0f, false, false);
        b.setRockerMode(true);
        bindKeyAction(b, key, hold, null);
        return b;
    }

    private ScrollView makeGlassScrollView() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> invalidateGlassTree(sv));
        return sv;
    }

    private void invalidateGlassTree(View v) {
        if (v instanceof LiquidViews.LiquidCardLayout
                || v instanceof LiquidViews.LiquidButton
                || v instanceof LiquidViews.LiquidSegmentedControl) {
            v.invalidate();
        }
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                invalidateGlassTree(vg.getChildAt(i));
            }
        }
    }

    private Switch makeGlassSwitch() {
        Switch sw = new Switch(this);
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        sw.setTrackTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xCC38BDF8, 0x44FFFFFF}
        ));
        return sw;
    }

    private View makeDivider() {
        View v = new View(this);
        v.setBackgroundColor(0x22FFFFFF);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    private LiquidViews.LiquidCardLayout makeCard() {
        LiquidViews.LiquidCardLayout c = new LiquidViews.LiquidCardLayout(this, glassEngine, 18f);
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        return c;
    }

    private LinearLayout makeListRow() {
        LiquidViews.LiquidCardLayout row = new LiquidViews.LiquidCardLayout(this, glassEngine, 14f);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        return row;
    }

    private TextView makeChip(String text, boolean highlight) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(highlight ? 0xFF0A1220 : 0xF0FFFFFF);
        tv.setPadding(dp(11), dp(5), dp(11), dp(5));
        tv.setBackground(pillDrawable(highlight ? 0xEBFFFFFF : 0x22FFFFFF, highlight ? 0xFFFFFFFF : 0x33FFFFFF));
        return tv;
    }

    private TextView makeTwoStepDeleteButton(String idleText, Runnable onConfirm) {
        TextView btn = makeText(idleText, 11.5f, true, 0xBBFFFFFF);
        btn.setPadding(dp(10), dp(6), dp(10), dp(6));
        btn.setTag(Boolean.FALSE);
        Runnable reset = () -> {
            btn.setTag(Boolean.FALSE);
            btn.setText(idleText);
            btn.setTextColor(0xBBFFFFFF);
            btn.setBackground(null);
        };
        btn.setOnClickListener(v -> {
            if (!Boolean.TRUE.equals(btn.getTag())) {
                btn.setTag(Boolean.TRUE);
                btn.setText("Confirm");
                btn.setTextColor(0xFFFECACA);
                btn.setBackground(pillDrawable(0x44EF4444, 0x88F87171));
                mainHandler.postDelayed(reset, 3000L);
            } else {
                mainHandler.removeCallbacks(reset);
                onConfirm.run();
            }
        });
        return btn;
    }

    private EditText makeEditText(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(0x7AFFFFFF);
        et.setTextColor(0xFFF5F5F7);
        et.setTextSize(13f);
        et.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(12));
        d.setColor(0x55080D18);
        d.setStroke(dp(1), 0x38FFFFFF);
        et.setBackground(d);
        return et;
    }

    private interface IntCb { void onVal(int val); }

    private SeekBar makeSeekBar(int max, int val, IntCb cb) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(val);
        sb.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF7DD3FC));
        sb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x44FFFFFF));
        sb.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) cb.onVal(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        return sb;
    }

    private TextView makeText(String text, float sp, boolean bold, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private GradientDrawable pillDrawable(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(12));
        d.setColor(fill);
        d.setStroke(dp(1), stroke);
        return d;
    }

    private GradientDrawable circleDrawable(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private int dp(int v) {
        return Math.round(glassEngine.dp(v));
    }

    private LinearLayout.LayoutParams lpMatchWrap(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private LinearLayout.LayoutParams lpMatchHeight(int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private static String formatAppName(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "No App";
        String known = APP_LABELS.get(pkg);
        if (known != null) return known;
        String[] parts = pkg.split("\\.");
        String last = parts.length > 0 ? parts[parts.length - 1] : pkg;
        return last.isEmpty() ? pkg : Character.toUpperCase(last.charAt(0)) + last.substring(1);
    }

    private static int parseColorOr(String hex, int fallback) {
        try { return Color.parseColor(hex); } catch (Throwable ignored) { return fallback; }
    }

    private static int[] toCodePoints(String s) {
        int count = s.codePointCount(0, s.length());
        int[] out = new int[count];
        int i = 0, off = 0;
        while (off < s.length()) {
            int cp = s.codePointAt(off);
            out[i++] = cp;
            off += Character.charCount(cp);
        }
        return out;
    }

    private static JSONArray parseMacroSteps(String raw) {
        JSONArray arr = new JSONArray();
        if (raw == null || raw.isEmpty()) return arr;
        String[] parts = raw.split(",(?=\\s*(?:key|wait|launch|text)\\s*:)");
        for (String part : parts) {
            String p = part.trim();
            int idx = p.indexOf(':');
            if (idx <= 0) continue;
            String kind = p.substring(0, idx).trim().toLowerCase(Locale.US);
            String val = p.substring(idx + 1).trim();
            try {
                if ("wait".equals(kind)) {
                    int ms = Math.max(0, Math.min(10000, Integer.parseInt(val)));
                    if (arr.length() > 0) {
                        JSONObject prev = arr.getJSONObject(arr.length() - 1);
                        prev.put("delay_ms", Math.min(10000, prev.optInt("delay_ms", 0) + ms));
                    } else if (ms > 0) {
                        arr.put(new JSONObject().put("action", "wait").put("value", ms + "ms").put("delay_ms", ms));
                    }
                } else if (("key".equals(kind) || "launch".equals(kind) || "text".equals(kind)) && !val.isEmpty()) {
                    arr.put(new JSONObject().put("action", kind).put("value", val).put("delay_ms", 0));
                }
            } catch (Exception ignored) {
            }
        }
        return arr;
    }
}
