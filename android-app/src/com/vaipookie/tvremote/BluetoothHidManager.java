package com.vaipookie.tvremote;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Bluetooth HID (Keyboard + Relative Mouse + Consumer Control TV/Media keys) controller
 * using Android 9+ BluetoothHidDevice profile so Android/Google TVs accept cursor & keys natively.
 */
public final class BluetoothHidManager {

    public interface Listener {
        void onBtStateChanged(JSONObject btState);
        void onBtError(String message);
    }

    private static final int REPORT_KEYBOARD = 1;
    private static final int REPORT_MOUSE = 2;
    private static final int REPORT_CONSUMER = 3;

    // Composite HID descriptor: Keyboard (ID 1), Relative Mouse + Wheel (ID 2), 16-bit Consumer Control (ID 3)
    private static final byte[] HID_DESCRIPTOR = new byte[]{
            // --- Report ID 1: Keyboard ---
            (byte) 0x05, (byte) 0x01,       // Usage Page (Generic Desktop)
            (byte) 0x09, (byte) 0x06,       // Usage (Keyboard)
            (byte) 0xA1, (byte) 0x01,       // Collection (Application)
            (byte) 0x85, (byte) 0x01,       //   Report ID (1)
            (byte) 0x05, (byte) 0x07,       //   Usage Page (Keyboard/Keypad)
            (byte) 0x19, (byte) 0xE0,       //   Usage Min (224 - Left Control)
            (byte) 0x29, (byte) 0xE7,       //   Usage Max (231 - Right GUI)
            (byte) 0x15, (byte) 0x00,       //   Logical Min (0)
            (byte) 0x25, (byte) 0x01,       //   Logical Max (1)
            (byte) 0x75, (byte) 0x01,       //   Report Size (1)
            (byte) 0x95, (byte) 0x08,       //   Report Count (8)
            (byte) 0x81, (byte) 0x02,       //   Input (Data, Variable, Absolute)
            (byte) 0x95, (byte) 0x01,       //   Report Count (1)
            (byte) 0x75, (byte) 0x08,       //   Report Size (8)
            (byte) 0x81, (byte) 0x01,       //   Input (Constant - Reserved)
            (byte) 0x95, (byte) 0x06,       //   Report Count (6)
            (byte) 0x75, (byte) 0x08,       //   Report Size (8)
            (byte) 0x15, (byte) 0x00,       //   Logical Min (0)
            (byte) 0x26, (byte) 0xFF, (byte) 0x00, // Logical Max (255)
            (byte) 0x05, (byte) 0x07,       //   Usage Page (Keyboard/Keypad)
            (byte) 0x19, (byte) 0x00,       //   Usage Min (0)
            (byte) 0x29, (byte) 0xFF,       //   Usage Max (255)
            (byte) 0x81, (byte) 0x00,       //   Input (Data, Array, Absolute)
            (byte) 0xC0,                    // End Collection

            // --- Report ID 2: Mouse + Scroll Wheel ---
            (byte) 0x05, (byte) 0x01,       // Usage Page (Generic Desktop)
            (byte) 0x09, (byte) 0x02,       // Usage (Mouse)
            (byte) 0xA1, (byte) 0x01,       // Collection (Application)
            (byte) 0x85, (byte) 0x02,       //   Report ID (2)
            (byte) 0x09, (byte) 0x01,       //   Usage (Pointer)
            (byte) 0xA1, (byte) 0x00,       //   Collection (Physical)
            (byte) 0x05, (byte) 0x09,       //     Usage Page (Button)
            (byte) 0x19, (byte) 0x01,       //     Usage Min (Button 1)
            (byte) 0x29, (byte) 0x03,       //     Usage Max (Button 3)
            (byte) 0x15, (byte) 0x00,       //     Logical Min (0)
            (byte) 0x25, (byte) 0x01,       //     Logical Max (1)
            (byte) 0x95, (byte) 0x03,       //     Report Count (3)
            (byte) 0x75, (byte) 0x01,       //     Report Size (1)
            (byte) 0x81, (byte) 0x02,       //     Input (Data, Variable, Absolute)
            (byte) 0x95, (byte) 0x01,       //     Report Count (1)
            (byte) 0x75, (byte) 0x05,       //     Report Size (5)
            (byte) 0x81, (byte) 0x01,       //     Input (Constant)
            (byte) 0x05, (byte) 0x01,       //     Usage Page (Generic Desktop)
            (byte) 0x09, (byte) 0x30,       //     Usage (X)
            (byte) 0x09, (byte) 0x31,       //     Usage (Y)
            (byte) 0x09, (byte) 0x38,       //     Usage (Wheel)
            (byte) 0x15, (byte) 0x81,       //     Logical Min (-127)
            (byte) 0x25, (byte) 0x7F,       //     Logical Max (127)
            (byte) 0x75, (byte) 0x08,       //     Report Size (8)
            (byte) 0x95, (byte) 0x03,       //     Report Count (3)
            (byte) 0x81, (byte) 0x06,       //     Input (Data, Variable, Relative)
            (byte) 0xC0,                    //   End Collection (Physical)
            (byte) 0xC0,                    // End Collection (Application)

            // --- Report ID 3: Consumer Control (Media & TV Controls) ---
            (byte) 0x05, (byte) 0x0C,       // Usage Page (Consumer)
            (byte) 0x09, (byte) 0x01,       // Usage (Consumer Control)
            (byte) 0xA1, (byte) 0x01,       // Collection (Application)
            (byte) 0x85, (byte) 0x03,       //   Report ID (3)
            (byte) 0x15, (byte) 0x00,       //   Logical Min (0)
            (byte) 0x26, (byte) 0xFF, (byte) 0x03, // Logical Max (1023)
            (byte) 0x19, (byte) 0x00,       //   Usage Min (0)
            (byte) 0x2A, (byte) 0xFF, (byte) 0x03, // Usage Max (1023)
            (byte) 0x75, (byte) 0x10,       //   Report Size (16)
            (byte) 0x95, (byte) 0x01,       //   Report Count (1)
            (byte) 0x81, (byte) 0x00,       //   Input (Data, Array, Absolute)
            (byte) 0xC0                     // End Collection
    };

    private static final Map<String, Integer> HID_KEYBOARD_MAP = new HashMap<>();
    private static final Map<String, Integer> HID_CONSUMER_MAP = new HashMap<>();

    static {
        // Keyboard HID usages (Page 0x07)
        HID_KEYBOARD_MAP.put("DPAD_UP", 0x52);
        HID_KEYBOARD_MAP.put("UP", 0x52);
        HID_KEYBOARD_MAP.put("DPAD_DOWN", 0x51);
        HID_KEYBOARD_MAP.put("DOWN", 0x51);
        HID_KEYBOARD_MAP.put("DPAD_LEFT", 0x50);
        HID_KEYBOARD_MAP.put("LEFT", 0x50);
        HID_KEYBOARD_MAP.put("DPAD_RIGHT", 0x4F);
        HID_KEYBOARD_MAP.put("RIGHT", 0x4F);
        HID_KEYBOARD_MAP.put("DPAD_CENTER", 0x28);
        HID_KEYBOARD_MAP.put("ENTER", 0x28);
        HID_KEYBOARD_MAP.put("OK", 0x28);
        HID_KEYBOARD_MAP.put("ESCAPE", 0x29);
        HID_KEYBOARD_MAP.put("DEL", 0x2A);
        HID_KEYBOARD_MAP.put("BACKSPACE", 0x2A);
        HID_KEYBOARD_MAP.put("TAB", 0x2B);
        HID_KEYBOARD_MAP.put("SPACE", 0x2C);
        HID_KEYBOARD_MAP.put("FORWARD_DEL", 0x4C);
        HID_KEYBOARD_MAP.put("PAGE_UP", 0x4B);
        HID_KEYBOARD_MAP.put("PAGE_DOWN", 0x4E);
        HID_KEYBOARD_MAP.put("STAR", (0x02 << 8) | 0x25);
        HID_KEYBOARD_MAP.put("POUND", (0x02 << 8) | 0x20);
        for (int i = 0; i < 26; i++) {
            HID_KEYBOARD_MAP.put(String.valueOf((char) ('A' + i)), 0x04 + i);
        }
        for (int i = 1; i <= 9; i++) {
            HID_KEYBOARD_MAP.put(String.valueOf(i), 0x1E + (i - 1));
        }
        HID_KEYBOARD_MAP.put("0", 0x27);

        // Consumer HID usages (Page 0x0C)
        HID_CONSUMER_MAP.put("POWER", 0x0030);
        HID_CONSUMER_MAP.put("MENU", 0x0040);
        HID_CONSUMER_MAP.put("SETTINGS", 0x0040);
        HID_CONSUMER_MAP.put("HOME", 0x0223);
        HID_CONSUMER_MAP.put("BACK", 0x0224);
        HID_CONSUMER_MAP.put("SEARCH", 0x0221);
        HID_CONSUMER_MAP.put("VOLUME_UP", 0x00E9);
        HID_CONSUMER_MAP.put("VOL_UP", 0x00E9);
        HID_CONSUMER_MAP.put("VOLUME_DOWN", 0x00EA);
        HID_CONSUMER_MAP.put("VOL_DOWN", 0x00EA);
        HID_CONSUMER_MAP.put("VOLUME_MUTE", 0x00E2);
        HID_CONSUMER_MAP.put("MUTE", 0x00E2);
        HID_CONSUMER_MAP.put("MEDIA_PLAY_PAUSE", 0x00CD);
        HID_CONSUMER_MAP.put("MEDIA_PLAY", 0x00B0);
        HID_CONSUMER_MAP.put("MEDIA_PAUSE", 0x00B1);
        HID_CONSUMER_MAP.put("MEDIA_STOP", 0x00B7);
        HID_CONSUMER_MAP.put("MEDIA_NEXT", 0x00B5);
        HID_CONSUMER_MAP.put("MEDIA_PREVIOUS", 0x00B6);
        HID_CONSUMER_MAP.put("MEDIA_FAST_FORWARD", 0x00B3);
        HID_CONSUMER_MAP.put("MEDIA_REWIND", 0x00B4);
        HID_CONSUMER_MAP.put("CHANNEL_UP", 0x009C);
        HID_CONSUMER_MAP.put("CHANNEL_DOWN", 0x009D);
        HID_CONSUMER_MAP.put("GUIDE", 0x008D);
        HID_CONSUMER_MAP.put("INFO", 0x0209);
        HID_CONSUMER_MAP.put("CAPTIONS", 0x0061);
        HID_CONSUMER_MAP.put("PROG_RED", 0x0069);
        HID_CONSUMER_MAP.put("PROG_GREEN", 0x006A);
        HID_CONSUMER_MAP.put("PROG_BLUE", 0x006B);
        HID_CONSUMER_MAP.put("PROG_YELLOW", 0x006C);
        HID_CONSUMER_MAP.put("TV", 0x0089);
        HID_CONSUMER_MAP.put("TV_INPUT", 0x01BB);
        HID_CONSUMER_MAP.put("INPUT", 0x01BB);
        HID_CONSUMER_MAP.put("TV_INPUT_HDMI_1", 0x01BC);
        HID_CONSUMER_MAP.put("TV_INPUT_HDMI_2", 0x01BD);
        HID_CONSUMER_MAP.put("TV_INPUT_HDMI_3", 0x01BE);
        HID_CONSUMER_MAP.put("TV_INPUT_HDMI_4", 0x01BF);
        HID_CONSUMER_MAP.put("APP_SWITCH", 0x029F);
        HID_CONSUMER_MAP.put("ALL_APPS", 0x02A2);
    }

    private final Context context;
    private final Listener listener;
    private final BluetoothAdapter adapter;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Object api28Impl; // Lazy-typed Api28Impl to preserve API 26/27 compatibility
    private volatile boolean registered = false;
    private volatile String connectedName = "";
    private volatile String connectedAddress = "";
    private volatile String lastError = "";

    @SuppressWarnings("deprecation")
    public BluetoothHidManager(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothAdapter adp = null;
        try {
            BluetoothManager bm = (BluetoothManager) this.context.getSystemService(Context.BLUETOOTH_SERVICE);
            adp = bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
        } catch (Throwable ignored) {
        }
        this.adapter = adp;
    }

    public boolean isSupported() {
        return Build.VERSION.SDK_INT >= 28 && adapter != null;
    }

    public boolean hasPermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return context.checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public boolean hasAdvertisePermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            return context.checkSelfPermission("android.permission.BLUETOOTH_ADVERTISE")
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public String getLastError() {
        return lastError;
    }

    public synchronized void initIfPermitted() {
        if (!isSupported() || !hasPermissions()) return;
        if (adapter == null || !adapter.isEnabled()) return;
        if (api28Impl == null) {
            api28Impl = new Api28Impl();
        }
        ((Api28Impl) api28Impl).ensureRegistered();
    }

    @SuppressLint("MissingPermission")
    public JSONObject getBtState() {
        JSONObject bt = new JSONObject();
        try {
            bt.put("supported", isSupported());
            bt.put("permitted", hasPermissions());
            bt.put("advertisePermitted", hasAdvertisePermission());
            bt.put("enabled", adapter != null && adapter.isEnabled());
            bt.put("registered", registered);
            boolean connected = !connectedAddress.isEmpty();
            bt.put("connected", connected);
            bt.put("deviceName", connectedName);
            bt.put("deviceAddress", connectedAddress);
            bt.put("lastError", lastError);

            JSONArray list = new JSONArray();
            if (adapter != null && adapter.isEnabled() && hasPermissions()) {
                Set<BluetoothDevice> bonded = adapter.getBondedDevices();
                if (bonded != null) {
                    for (BluetoothDevice d : bonded) {
                        JSONObject item = new JSONObject();
                        String n = d.getName();
                        item.put("name", (n == null || n.isEmpty()) ? d.getAddress() : n);
                        item.put("address", d.getAddress());
                        list.put(item);
                    }
                }
            }
            bt.put("devices", list);
        } catch (JSONException ignored) {
        }
        return bt;
    }

    @SuppressLint("MissingPermission")
    public boolean connect(String address) throws Exception {
        if (!isSupported()) throw new IllegalStateException("Bluetooth HID requires Android 9+");
        if (!hasPermissions()) throw new SecurityException("Bluetooth permission required");
        if (adapter == null || !adapter.isEnabled()) throw new IllegalStateException("Turn on Bluetooth first");
        if (address == null || address.trim().isEmpty()) {
            throw new IllegalArgumentException("Bluetooth device address is required");
        }

        lastError = "";
        initIfPermitted();
        BluetoothDevice target = adapter.getRemoteDevice(address.trim());
        if (target == null) throw new IllegalArgumentException("Device not found: " + address);

        Api28Impl impl = (Api28Impl) api28Impl;
        if (impl == null) {
            lastError = "Bluetooth HID profile unavailable";
            return false;
        }
        return impl.connectAndWait(target);
    }

    @SuppressLint("MissingPermission")
    public void disconnect() {
        if (!isSupported() || !hasPermissions()) return;
        Api28Impl impl = (Api28Impl) api28Impl;
        if (impl != null) {
            impl.disconnectAll();
        }
    }

    @SuppressLint("MissingPermission")
    public Intent buildDiscoverableIntent() {
        if (!hasAdvertisePermission()) {
            throw new SecurityException("Bluetooth advertise permission required");
        }
        Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
        i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
        return i;
    }

    public void sendMouse(int dx, int dy, int buttons, int wheel) {
        if (!isSupported() || connectedAddress.isEmpty() || api28Impl == null) return;
        byte[] report = new byte[]{
                (byte) (buttons & 0x07),
                (byte) Math.max(-127, Math.min(127, dx)),
                (byte) Math.max(-127, Math.min(127, dy)),
                (byte) Math.max(-127, Math.min(127, wheel))
        };
        ((Api28Impl) api28Impl).send(REPORT_MOUSE, report);
    }

    public boolean sendKey(String keyName, String direction) {
        if (!isSupported() || connectedAddress.isEmpty() || api28Impl == null || keyName == null) {
            return false;
        }
        String norm = keyName.trim().toUpperCase();
        if (norm.startsWith("KEYCODE_")) norm = norm.substring(8);

        boolean startLong = "START_LONG".equalsIgnoreCase(direction);
        boolean endLong = "END_LONG".equalsIgnoreCase(direction);

        Integer kbdUsage = HID_KEYBOARD_MAP.get(norm);
        if (kbdUsage != null) {
            Api28Impl impl = (Api28Impl) api28Impl;
            byte mod = (byte) ((kbdUsage >>> 8) & 0xFF);
            byte key = (byte) (kbdUsage & 0xFF);
            if (startLong) {
                return impl.send(REPORT_KEYBOARD, new byte[]{mod, 0, key, 0, 0, 0, 0, 0});
            } else if (endLong) {
                return impl.send(REPORT_KEYBOARD, new byte[8]);
            } else {
                boolean ok = impl.send(REPORT_KEYBOARD, new byte[]{mod, 0, key, 0, 0, 0, 0, 0});
                if (ok) briefPause(8L);
                impl.send(REPORT_KEYBOARD, new byte[8]);
                return ok;
            }
        }

        Integer consUsage = HID_CONSUMER_MAP.get(norm);
        if (consUsage != null) {
            Api28Impl impl = (Api28Impl) api28Impl;
            byte lo = (byte) (consUsage & 0xFF);
            byte hi = (byte) ((consUsage >>> 8) & 0xFF);
            if (startLong) {
                return impl.send(REPORT_CONSUMER, new byte[]{lo, hi});
            } else if (endLong) {
                return impl.send(REPORT_CONSUMER, new byte[]{0, 0});
            } else {
                boolean ok = impl.send(REPORT_CONSUMER, new byte[]{lo, hi});
                if (ok) briefPause(8L);
                impl.send(REPORT_CONSUMER, new byte[]{0, 0});
                return ok;
            }
        }
        return false;
    }

    public boolean sendText(String text) {
        if (!isSupported() || connectedAddress.isEmpty() || api28Impl == null || text == null) {
            return false;
        }
        if (text.isEmpty()) return true;
        Api28Impl impl = (Api28Impl) api28Impl;
        int sentChars = 0;
        for (int i = 0; i < text.length(); i++) {
            if (connectedAddress.isEmpty()) return false;
            char ch = text.charAt(i);
            byte[] pair = charToHidKey(ch);
            if (pair == null) continue;
            if (!impl.send(REPORT_KEYBOARD, new byte[]{pair[0], 0, pair[1], 0, 0, 0, 0, 0})) {
                lastError = "Failed sending Bluetooth keystroke";
                return false;
            }
            briefPause(8L);
            impl.send(REPORT_KEYBOARD, new byte[8]);
            sentChars++;
            briefPause(12L);
        }
        if (sentChars == 0) {
            lastError = "Bluetooth HID supports ASCII typing only (switch to Wi-Fi IME for non-ASCII text)";
            return false;
        }
        return true;
    }

    public void handleSystemBtStateChanged() {
        if (adapter == null || !adapter.isEnabled()) {
            registered = false;
            connectedName = "";
            connectedAddress = "";
            lastError = "";
            Api28Impl impl = (Api28Impl) api28Impl;
            if (impl != null) {
                impl.clearOnAdapterOff();
            }
            notifyState();
            return;
        }
        lastError = "";
        initIfPermitted();
        notifyState();
    }

    private static void briefPause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    public void shutdown() {
        if (api28Impl != null) {
            ((Api28Impl) api28Impl).release();
            api28Impl = null;
        }
        executor.shutdownNow();
    }

    private void notifyState() {
        if (listener != null) {
            listener.onBtStateChanged(getBtState());
        }
    }

    private void notifyError(String message) {
        lastError = message == null ? "" : message;
        if (listener != null && !lastError.isEmpty()) {
            listener.onBtError(lastError);
        }
    }

    private static byte[] charToHidKey(char ch) {
        if (ch >= 'a' && ch <= 'z') {
            return new byte[]{0x00, (byte) (0x04 + (ch - 'a'))};
        }
        if (ch >= 'A' && ch <= 'Z') {
            return new byte[]{0x02, (byte) (0x04 + (ch - 'A'))};
        }
        if (ch >= '1' && ch <= '9') {
            return new byte[]{0x00, (byte) (0x1E + (ch - '1'))};
        }
        switch (ch) {
            case '0': return new byte[]{0x00, 0x27};
            case '\n': case '\r': return new byte[]{0x00, 0x28};
            case '\t': return new byte[]{0x00, 0x2B};
            case ' ': return new byte[]{0x00, 0x2C};
            case '!': return new byte[]{0x02, 0x1E};
            case '@': return new byte[]{0x02, 0x1F};
            case '#': return new byte[]{0x02, 0x20};
            case '$': return new byte[]{0x02, 0x21};
            case '%': return new byte[]{0x02, 0x22};
            case '^': return new byte[]{0x02, 0x23};
            case '&': return new byte[]{0x02, 0x24};
            case '*': return new byte[]{0x02, 0x25};
            case '(': return new byte[]{0x02, 0x26};
            case ')': return new byte[]{0x02, 0x27};
            case '-': return new byte[]{0x00, 0x2D};
            case '_': return new byte[]{0x02, 0x2D};
            case '=': return new byte[]{0x00, 0x2E};
            case '+': return new byte[]{0x02, 0x2E};
            case '[': return new byte[]{0x00, 0x2F};
            case '{': return new byte[]{0x02, 0x2F};
            case ']': return new byte[]{0x00, 0x30};
            case '}': return new byte[]{0x02, 0x30};
            case '\\': return new byte[]{0x00, 0x31};
            case '|': return new byte[]{0x02, 0x31};
            case ';': return new byte[]{0x00, 0x33};
            case ':': return new byte[]{0x02, 0x33};
            case '\'': return new byte[]{0x00, 0x34};
            case '"': return new byte[]{0x02, 0x34};
            case '`': return new byte[]{0x00, 0x35};
            case '~': return new byte[]{0x02, 0x35};
            case ',': return new byte[]{0x00, 0x36};
            case '<': return new byte[]{0x02, 0x36};
            case '.': return new byte[]{0x00, 0x37};
            case '>': return new byte[]{0x02, 0x37};
            case '/': return new byte[]{0x00, 0x38};
            case '?': return new byte[]{0x02, 0x38};
            default: return null;
        }
    }

    @SuppressLint({"MissingPermission", "NewApi"})
    private final class Api28Impl {
        private final Object regLock = new Object();
        private final Object connLock = new Object();
        private volatile BluetoothHidDevice hidProfile;
        private volatile BluetoothDevice activeDevice;
        private volatile boolean bindingInFlight = false;
        private BluetoothDevice connectingDevice;
        private CountDownLatch connectingLatch;
        private Boolean connectOutcome;

        private final BluetoothProfile.ServiceListener serviceListener = new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (profile != BluetoothProfile.HID_DEVICE) return;
                bindingInFlight = false;
                BluetoothHidDevice prev = hidProfile;
                if (prev != null && prev != proxy && adapter != null) {
                    try {
                        adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, prev);
                    } catch (Throwable ignored) {
                    }
                }
                hidProfile = (BluetoothHidDevice) proxy;
                registerHidApp(hidProfile);
            }

            @Override
            public void onServiceDisconnected(int profile) {
                bindingInFlight = false;
                hidProfile = null;
                registered = false;
                activeDevice = null;
                connectedName = "";
                connectedAddress = "";
                synchronized (regLock) {
                    regLock.notifyAll();
                }
                synchronized (connLock) {
                    if (connectingLatch != null) {
                        connectOutcome = Boolean.FALSE;
                        connectingLatch.countDown();
                    }
                    connectingDevice = null;
                }
                notifyState();
            }
        };

        private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
            @Override
            public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean reg) {
                registered = reg;
                if (!reg) {
                    activeDevice = null;
                    connectedName = "";
                    connectedAddress = "";
                } else {
                    if (pluggedDevice != null && hidProfile != null
                            && hidProfile.getConnectionState(pluggedDevice) == BluetoothProfile.STATE_CONNECTED) {
                        setConnectedDevice(pluggedDevice);
                    }
                }
                synchronized (regLock) {
                    regLock.notifyAll();
                }
                notifyState();
            }

            @Override
            public void onConnectionStateChanged(BluetoothDevice device, int state) {
                if (state == BluetoothProfile.STATE_CONNECTED && device != null) {
                    setConnectedDevice(device);
                    synchronized (connLock) {
                        if (connectingDevice != null && device.equals(connectingDevice)) {
                            connectOutcome = Boolean.TRUE;
                            connectingDevice = null;
                            if (connectingLatch != null) connectingLatch.countDown();
                        }
                    }
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    if (activeDevice == null || (device != null && device.equals(activeDevice))) {
                        activeDevice = null;
                        connectedName = "";
                        connectedAddress = "";
                    }
                    boolean lateFailure = false;
                    synchronized (connLock) {
                        if (connectingDevice != null && (device == null || device.equals(connectingDevice))) {
                            connectOutcome = Boolean.FALSE;
                            connectingDevice = null;
                            if (connectingLatch != null) {
                                connectingLatch.countDown();
                            } else {
                                lateFailure = true;
                            }
                        }
                    }
                    if (lateFailure) {
                        String label = (device != null && device.getName() != null && !device.getName().isEmpty())
                                ? device.getName() : "Bluetooth TV";
                        notifyError("Bluetooth HID connection to " + label + " failed — pair/connect from TV Bluetooth settings");
                    }
                }
                notifyState();
            }
        };

        private void setConnectedDevice(BluetoothDevice device) {
            activeDevice = device;
            String n = device.getName();
            connectedName = (n == null || n.isEmpty()) ? device.getAddress() : n;
            connectedAddress = device.getAddress();
            lastError = "";
        }

        void ensureRegistered() {
            if (adapter == null || !adapter.isEnabled()) return;
            BluetoothHidDevice p = hidProfile;
            if (p == null) {
                bindProxy();
            } else if (!registered) {
                registerHidApp(p);
            }
        }

        void bindProxy() {
            if (adapter == null || !adapter.isEnabled() || bindingInFlight) return;
            bindingInFlight = true;
            boolean ok = false;
            try {
                ok = adapter.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE);
            } catch (Throwable ignored) {
            }
            if (!ok) {
                bindingInFlight = false;
            }
        }

        private void registerHidApp(BluetoothHidDevice p) {
            if (p == null || executor.isShutdown()) return;
            BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                    "Liquid TV Remote",
                    "Android TV Keyboard, Mouse & Media Controller",
                    "vaipookie",
                    BluetoothHidDevice.SUBCLASS1_COMBO,
                    HID_DESCRIPTOR
            );
            boolean ok = false;
            try {
                ok = p.registerApp(sdp, null, null, executor, callback);
            } catch (Throwable ignored) {
            }
            if (!ok) {
                if (adapter != null) {
                    try {
                        adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, p);
                    } catch (Throwable ignored) {
                    }
                }
                hidProfile = null;
                registered = false;
                bindProxy();
            }
        }

        boolean connectAndWait(BluetoothDevice device) {
            long regDeadline = System.currentTimeMillis() + 3000L;
            synchronized (regLock) {
                while ((hidProfile == null || !registered) && System.currentTimeMillis() < regDeadline) {
                    if (hidProfile == null && !bindingInFlight) {
                        bindProxy();
                    } else if (hidProfile != null && !registered) {
                        registerHidApp(hidProfile);
                    }
                    long rem = regDeadline - System.currentTimeMillis();
                    if (rem <= 0) break;
                    try {
                        regLock.wait(Math.min(400L, rem));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        lastError = "Bluetooth connection interrupted";
                        return false;
                    }
                }
            }

            BluetoothHidDevice p = hidProfile;
            if (p == null || !registered) {
                lastError = "Bluetooth HID profile not ready — toggle Bluetooth or try again";
                return false;
            }

            if (p.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED) {
                setConnectedDevice(device);
                notifyState();
                return true;
            }

            CountDownLatch latch = new CountDownLatch(1);
            synchronized (connLock) {
                connectingDevice = device;
                connectingLatch = latch;
                connectOutcome = null;
            }

            boolean initiated;
            try {
                initiated = p.connect(device);
            } catch (Throwable e) {
                initiated = false;
            }
            if (!initiated) {
                synchronized (connLock) {
                    connectingDevice = null;
                    connectingLatch = null;
                    connectOutcome = null;
                }
                String label = (device.getName() != null && !device.getName().isEmpty())
                        ? device.getName() : device.getAddress();
                lastError = "Could not connect to " + label + " — pair from TV Bluetooth menu first";
                return false;
            }

            try {
                latch.await(8000L, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            synchronized (connLock) {
                connectingLatch = null;
                boolean matched = Boolean.TRUE.equals(connectOutcome)
                        || (activeDevice != null && device.equals(activeDevice));
                boolean rejected = Boolean.FALSE.equals(connectOutcome);
                connectingDevice = null;
                if (matched) {
                    lastError = "";
                    return true;
                }
                if (rejected) {
                    lastError = "TV rejected or closed Bluetooth HID connection — connect from TV Bluetooth settings";
                    return false;
                }
                lastError = "Bluetooth connection timed out — check TV Bluetooth prompt";
                return false;
            }
        }

        void clearOnAdapterOff() {
            synchronized (connLock) {
                connectingDevice = null;
                if (connectingLatch != null) {
                    connectOutcome = Boolean.FALSE;
                    connectingLatch.countDown();
                }
            }
            hidProfile = null;
            activeDevice = null;
            bindingInFlight = false;
        }

        void disconnectAll() {
            synchronized (connLock) {
                connectingDevice = null;
                if (connectingLatch != null) {
                    connectOutcome = Boolean.FALSE;
                    connectingLatch.countDown();
                }
            }
            BluetoothHidDevice p = hidProfile;
            if (p == null) return;
            for (BluetoothDevice d : p.getConnectedDevices()) {
                p.disconnect(d);
            }
            activeDevice = null;
            connectedName = "";
            connectedAddress = "";
            notifyState();
        }

        boolean send(int reportId, byte[] data) {
            BluetoothHidDevice p = hidProfile;
            BluetoothDevice d = activeDevice;
            if (p == null || d == null) return false;
            return p.sendReport(d, reportId, data);
        }

        void release() {
            BluetoothHidDevice p = hidProfile;
            if (p != null) {
                try {
                    p.unregisterApp();
                } catch (Throwable ignored) {
                }
                if (adapter != null) {
                    try {
                        adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, p);
                    } catch (Throwable ignored) {
                    }
                }
            }
            hidProfile = null;
            activeDevice = null;
            registered = false;
            bindingInFlight = false;
        }
    }
}
