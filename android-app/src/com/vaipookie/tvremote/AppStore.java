package com.vaipookie.tvremote;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Thread-safe persistent JSON store for paired TVs, quick-launch apps, macros,
 * transport preference, and custom background configuration/image.
 */
public final class AppStore {
    private static final String STORE_FILE = "tvremote_store.json";
    private static final String BG_IMAGE_FILE = "custom_bg.bin";

    private final File storeFile;
    private final File bgImageFile;
    private JSONObject root;

    public AppStore(Context context) {
        File dir = context.getFilesDir();
        this.storeFile = new File(dir, STORE_FILE);
        this.bgImageFile = new File(dir, BG_IMAGE_FILE);
        this.root = loadOrInit();
    }

    private JSONObject loadOrInit() {
        JSONObject obj = null;
        if (storeFile.exists()) {
            try {
                byte[] data = readFileBytes(storeFile);
                obj = new JSONObject(new String(data, StandardCharsets.UTF_8));
            } catch (Exception ignored) {
                obj = null;
            }
        }
        if (obj == null) {
            obj = new JSONObject();
        }
        try {
            if (!obj.has("active_host")) obj.put("active_host", "");
            if (!obj.has("transport")) obj.put("transport", "wifi");
            if (!obj.has("ir_brand")) obj.put("ir_brand", "samsung");
            if (!(obj.opt("devices") instanceof JSONObject)) obj.put("devices", new JSONObject());
            if (!(obj.opt("custom_apps") instanceof JSONArray)) obj.put("custom_apps", new JSONArray());
            if (!obj.has("macros") || !(obj.opt("macros") instanceof JSONArray)) {
                obj.put("macros", buildDefaultMacros());
            } else {
                upgradeLegacyMacroLinks(obj.optJSONArray("macros"));
            }
            JSONObject bg = obj.optJSONObject("background");
            if (bg == null) {
                bg = buildDefaultBackground();
                obj.put("background", bg);
            } else {
                ensureBgDefaults(bg);
            }
        } catch (JSONException ignored) {
        }
        return obj;
    }

    private static void ensureBgDefaults(JSONObject bg) throws JSONException {
        if (!bg.has("mode")) bg.put("mode", "ambient");
        if (!bg.has("preset") || "obsidian".equals(bg.optString("preset"))) bg.put("preset", "glacier");
        if (!bg.has("color1")) bg.put("color1", "#0c1324");
        if (!bg.has("color2")) bg.put("color2", "#162544");
        if (!bg.has("image_url")) bg.put("image_url", "");
        if (!bg.has("has_upload")) bg.put("has_upload", false);
        if (!bg.has("upload_version")) bg.put("upload_version", 0);
        if (!bg.has("blur")) bg.put("blur", 14.0);
        if (!bg.has("dim") || bg.optDouble("dim", 24.0) < 1.0 && bg.optDouble("dim", 24.0) > 0.0) bg.put("dim", 24.0);
        if (!bg.has("frost") || bg.optDouble("frost", 8.0) < 1.0) bg.put("frost", 8.0);
    }

    private static JSONObject buildDefaultBackground() throws JSONException {
        JSONObject bg = new JSONObject();
        ensureBgDefaults(bg);
        return bg;
    }

    public static JSONArray buildDefaultApps() {
        JSONArray arr = new JSONArray();
        addApp(arr, "youtube", "YouTube", "https://www.youtube.com", "YT", "#ef4444");
        addApp(arr, "netflix", "Netflix", "https://www.netflix.com", "NF", "#dc2626");
        addApp(arr, "prime", "Prime Video", "https://app.primevideo.com", "PV", "#0ea5e9");
        addApp(arr, "disney", "Disney+", "https://www.disneyplus.com", "D+", "#2563eb");
        addApp(arr, "spotify", "Spotify", "spotify://", "SP", "#22c55e");
        addApp(arr, "plex", "Plex", "plex://", "PX", "#f59e0b");
        addApp(arr, "playstore", "Play Store", "https://play.google.com/store", "PS", "#14b8a6");
        addApp(arr, "settings", "TV Settings", "key:SETTINGS", "ST", "#64748b");
        return arr;
    }

    private static void addApp(JSONArray arr, String id, String name, String link, String badge, String color) {
        try {
            JSONObject app = new JSONObject();
            app.put("id", id);
            app.put("name", name);
            app.put("link", link);
            app.put("badge", badge);
            app.put("color", color);
            arr.put(app);
        } catch (JSONException ignored) {
        }
    }

    private static JSONArray buildDefaultMacros() {
        JSONArray macros = new JSONArray();
        try {
            macros.put(makeMacro("yt-search", "Open YouTube & Search",
                    stepAction("launch", "https://www.youtube.com", 1400),
                    stepAction("key", "SEARCH", 0)));
            macros.put(makeMacro("hdmi-1", "Switch to HDMI 1",
                    stepAction("key", "TV_INPUT_HDMI_1", 0)));
            macros.put(makeMacro("hdmi-2", "Switch to HDMI 2",
                    stepAction("key", "TV_INPUT_HDMI_2", 0)));
            macros.put(makeMacro("quick-mute-home", "Mute + Home",
                    stepAction("key", "VOLUME_MUTE", 200),
                    stepAction("key", "HOME", 0)));
        } catch (JSONException ignored) {
        }
        return macros;
    }

    private static JSONObject makeMacro(String id, String name, JSONObject... steps)
            throws JSONException {
        JSONObject m = new JSONObject();
        m.put("id", id);
        m.put("name", name);
        JSONArray arr = new JSONArray();
        for (JSONObject s : steps) arr.put(s);
        m.put("steps", arr);
        return m;
    }

    private static JSONObject stepAction(String action, String value, int delayMs) throws JSONException {
        JSONObject s = new JSONObject();
        s.put("action", action);
        s.put("value", value);
        s.put("delay_ms", delayMs);
        return s;
    }

    private void save() {
        try {
            byte[] bytes = root.toString(2).getBytes(StandardCharsets.UTF_8);
            File tmp = new File(storeFile.getParentFile(), STORE_FILE + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(bytes);
                fos.getFD().sync();
            }
            if (!tmp.renameTo(storeFile)) {
                try (FileOutputStream fos = new FileOutputStream(storeFile)) {
                    fos.write(bytes);
                }
                tmp.delete();
            }
        } catch (Exception ignored) {
        }
    }

    public synchronized String getActiveHost() {
        return root.optString("active_host", "");
    }

    public synchronized void setActiveHost(String host) {
        try {
            root.put("active_host", host == null ? "" : host);
            save();
        } catch (JSONException ignored) {
        }
    }

    public synchronized String getTransport() {
        String t = root.optString("transport", "wifi");
        return "bt".equals(t) ? "bt" : "wifi";
    }

    public synchronized void setTransport(String transport) {
        try {
            root.put("transport", "bt".equals(transport) ? "bt" : "wifi");
            save();
        } catch (JSONException ignored) {
        }
    }

    public synchronized String getIrBrand() {
        String b = root.optString("ir_brand", "samsung");
        return "lg".equals(b) ? "lg" : "samsung";
    }

    public synchronized void setIrBrand(String brand) {
        try {
            root.put("ir_brand", "lg".equals(brand) ? "lg" : "samsung");
            save();
        } catch (JSONException ignored) {
        }
    }

    public synchronized String getGlassStyle() {
        String s = root.optString("glass_style", "frosted");
        return ("glassy".equals(s) || "jelly".equals(s)) ? s : "frosted";
    }

    public synchronized void setGlassStyle(String style) {
        try {
            String s = ("glassy".equals(style) || "jelly".equals(style)) ? style : "frosted";
            root.put("glass_style", s);
            save();
        } catch (JSONException ignored) {
        }
    }

    public synchronized String getNavBloom() {
        String b = root.optString("nav_bloom", "white");
        return ("accent".equals(b) || "off".equals(b)) ? b : "white";
    }

    public synchronized void setNavBloom(String bloom) {
        try {
            String b = ("accent".equals(bloom) || "off".equals(bloom)) ? bloom : "white";
            root.put("nav_bloom", b);
            save();
        } catch (JSONException ignored) {
        }
    }

    public synchronized JSONObject getDevice(String host) {
        String norm = host == null ? "" : host.trim();
        if (norm.isEmpty()) return null;
        JSONObject devices = root.optJSONObject("devices");
        if (devices == null) return null;
        JSONObject dev = devices.optJSONObject(norm);
        if (dev == null) return null;
        try {
            return new JSONObject(dev.toString());
        } catch (JSONException e) {
            return dev;
        }
    }

    public synchronized JSONObject findDeviceByMac(String mac) {
        String normMac = mac == null ? "" : mac.trim().toUpperCase();
        if (normMac.isEmpty()) return null;
        for (JSONObject dev : listDevices()) {
            if (normMac.equalsIgnoreCase(dev.optString("mac", "").trim())) {
                return dev;
            }
        }
        return null;
    }

    public synchronized List<JSONObject> listDevices() {
        List<JSONObject> list = new ArrayList<>();
        JSONObject devices = root.optJSONObject("devices");
        if (devices == null) return list;
        Iterator<String> keys = devices.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            JSONObject d = devices.optJSONObject(k);
            if (d != null) {
                try {
                    list.add(new JSONObject(d.toString()));
                } catch (JSONException ignored) {
                }
            }
        }
        return list;
    }

    public synchronized JSONArray getDevicesArray() {
        JSONArray arr = new JSONArray();
        for (JSONObject d : listDevices()) {
            arr.put(d);
        }
        return arr;
    }

    public synchronized JSONObject upsertDevice(JSONObject dev) {
        try {
            String host = dev.optString("host", "").trim();
            if (host.isEmpty()) return null;
            JSONObject devices = root.optJSONObject("devices");
            if (devices == null) {
                devices = new JSONObject();
                root.put("devices", devices);
            }
            JSONObject existing = devices.optJSONObject(host);
            JSONObject priorByMac = null;
            String incomingMac = dev.optString("mac", "").trim();
            if (!incomingMac.isEmpty()) {
                List<String> staleHosts = new ArrayList<>();
                Iterator<String> keys = devices.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    if (host.equals(k)) continue;
                    JSONObject d = devices.optJSONObject(k);
                    if (d != null && incomingMac.equalsIgnoreCase(d.optString("mac", "").trim())) {
                        if (priorByMac == null) priorByMac = d;
                        if (dev.optBoolean("paired", false) || d.optBoolean("paired", false)) {
                            staleHosts.add(k);
                        }
                    }
                }
                if (dev.optBoolean("paired", false)) {
                    for (String stale : staleHosts) {
                        devices.remove(stale);
                        if (stale.equals(getActiveHost())) {
                            root.put("active_host", host);
                        }
                    }
                }
            }

            JSONObject base = existing != null ? existing : priorByMac;
            JSONObject merged = existing != null ? new JSONObject(existing.toString()) : new JSONObject();
            merged.put("host", host);
            String incomingName = dev.optString("name", "").trim();
            if (!incomingName.isEmpty() && !incomingName.startsWith("Android TV (")) {
                merged.put("name", incomingName);
            } else if (base != null && !base.optString("name", "").trim().isEmpty()
                    && !base.optString("name", "").trim().startsWith("Android TV (")) {
                merged.put("name", base.optString("name").trim());
            } else if (!incomingName.isEmpty()) {
                merged.put("name", incomingName);
            } else if (!merged.has("name")) {
                merged.put("name", "Android TV (" + host + ")");
            }
            if (dev.has("mac") && !incomingMac.isEmpty()) {
                merged.put("mac", incomingMac.toUpperCase());
            } else if (base != null && !base.optString("mac", "").isEmpty()) {
                merged.put("mac", base.optString("mac").trim().toUpperCase());
            } else if (!merged.has("mac")) {
                merged.put("mac", "");
            }

            int apiPort = dev.has("api_port") ? dev.optInt("api_port", 6466)
                    : (dev.has("port") ? dev.optInt("port", 6466)
                    : (base != null ? base.optInt("api_port", 6466) : 6466));
            int pairPort = dev.has("pair_port") ? dev.optInt("pair_port", 6467)
                    : (base != null ? base.optInt("pair_port", 6467) : 6467);
            merged.put("api_port", apiPort);
            merged.put("port", apiPort);
            merged.put("pair_port", pairPort);
            if (dev.has("paired")) {
                merged.put("paired", dev.optBoolean("paired", false));
            } else if (base != null && base.has("paired")) {
                merged.put("paired", base.optBoolean("paired", false));
            } else if (!merged.has("paired")) {
                merged.put("paired", false);
            }
            if (dev.has("enable_ime")) {
                merged.put("enable_ime", dev.optBoolean("enable_ime", true));
            } else if (base != null && base.has("enable_ime")) {
                merged.put("enable_ime", base.optBoolean("enable_ime", true));
            } else if (!merged.has("enable_ime")) {
                merged.put("enable_ime", true);
            }

            devices.put(host, merged);
            save();
            return new JSONObject(merged.toString());
        } catch (JSONException e) {
            return null;
        }
    }

    private static void upgradeLegacyMacroLinks(JSONArray macros) {
        if (macros == null) return;
        for (int i = 0; i < macros.length(); i++) {
            JSONObject m = macros.optJSONObject(i);
            if (m == null) continue;
            String id = m.optString("id");
            JSONArray steps = m.optJSONArray("steps");
            if (steps == null) continue;
            if ("yt-search".equals(id)) {
                for (int j = 0; j < steps.length(); j++) {
                    JSONObject s = steps.optJSONObject(j);
                    if (s != null && "launch".equalsIgnoreCase(s.optString("action"))
                            && "com.google.android.youtube.tv".equals(s.optString("value"))) {
                        try {
                            s.put("value", "https://www.youtube.com");
                        } catch (JSONException ignored) {
                        }
                    }
                }
            } else if ("quick-mute-home".equals(id)) {
                for (int j = 0; j < steps.length(); j++) {
                    JSONObject s = steps.optJSONObject(j);
                    if (s != null && "key".equalsIgnoreCase(s.optString("action"))
                            && "MUTE".equals(s.optString("value"))) {
                        try {
                            s.put("value", "VOLUME_MUTE");
                        } catch (JSONException ignored) {
                        }
                    }
                }
            }
        }
    }

    public synchronized boolean deleteDevice(String host) {
        String norm = host == null ? "" : host.trim();
        JSONObject devices = root.optJSONObject("devices");
        if (devices == null || !devices.has(norm)) return false;
        devices.remove(norm);
        if (norm.equals(getActiveHost())) {
            String next = "";
            Iterator<String> keys = devices.keys();
            while (keys.hasNext()) {
                String candKey = keys.next();
                JSONObject cand = devices.optJSONObject(candKey);
                if (cand != null && cand.optBoolean("paired", false)) {
                    next = candKey;
                    break;
                }
            }
            try {
                root.put("active_host", next);
            } catch (JSONException ignored) {
            }
        }
        save();
        return true;
    }

    public synchronized JSONArray getCustomApps() {
        try {
            return new JSONArray(root.optJSONArray("custom_apps").toString());
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public synchronized JSONObject addCustomApp(String name, String link, String idOpt, String badgeOpt, String colorOpt) {
        try {
            JSONArray arr = root.optJSONArray("custom_apps");
            if (arr == null) {
                arr = new JSONArray();
                root.put("custom_apps", arr);
            }
            String appId = (idOpt != null && !idOpt.trim().isEmpty())
                    ? idOpt.trim()
                    : "app_" + System.currentTimeMillis();
            String trimmedName = name.trim();
            String badge = (badgeOpt != null && !badgeOpt.trim().isEmpty())
                    ? takeCodePoints(badgeOpt.trim(), 2).toUpperCase()
                    : takeCodePoints(trimmedName, 2).toUpperCase();
            String color = (colorOpt != null && !colorOpt.trim().isEmpty()) ? colorOpt.trim() : "#6366f1";

            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item != null && !appId.equals(item.optString("id"))) {
                    next.put(item);
                }
            }
            JSONObject app = new JSONObject();
            app.put("id", appId);
            app.put("name", trimmedName);
            app.put("link", link.trim());
            app.put("badge", badge);
            app.put("color", color);
            next.put(app);
            root.put("custom_apps", next);
            save();
            return app;
        } catch (JSONException e) {
            return null;
        }
    }

    public synchronized boolean deleteCustomApp(String id) {
        JSONArray arr = root.optJSONArray("custom_apps");
        if (arr == null) return false;
        JSONArray next = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) {
                removed = true;
            } else if (item != null) {
                next.put(item);
            }
        }
        if (removed) {
            try {
                root.put("custom_apps", next);
                save();
            } catch (JSONException ignored) {
            }
        }
        return removed;
    }

    public synchronized JSONArray getMacros() {
        try {
            JSONArray arr = root.optJSONArray("macros");
            return arr != null ? new JSONArray(arr.toString()) : new JSONArray();
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public synchronized JSONObject addMacro(String name, JSONArray steps) {
        try {
            JSONArray arr = root.optJSONArray("macros");
            if (arr == null) {
                arr = new JSONArray();
                root.put("macros", arr);
            }
            JSONObject m = new JSONObject();
            m.put("id", "macro_" + System.currentTimeMillis());
            m.put("name", name);
            m.put("description", steps.length() + " steps");
            m.put("steps", steps);
            arr.put(m);
            save();
            return m;
        } catch (JSONException e) {
            return null;
        }
    }

    public synchronized boolean deleteMacro(String id) {
        JSONArray arr = root.optJSONArray("macros");
        if (arr == null) return false;
        JSONArray next = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) {
                removed = true;
            } else if (item != null) {
                next.put(item);
            }
        }
        if (removed) {
            try {
                root.put("macros", next);
                save();
            } catch (JSONException ignored) {
            }
        }
        return removed;
    }

    public synchronized JSONObject getBackground() {
        try {
            JSONObject bg = new JSONObject(root.optJSONObject("background").toString());
            boolean hasUpload = bgImageFile.exists() && bgImageFile.length() > 0;
            bg.put("has_upload", hasUpload);
            return bg;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    public synchronized JSONObject updateBackground(JSONObject patch) {
        try {
            JSONObject bg = root.optJSONObject("background");
            if (bg == null) {
                bg = buildDefaultBackground();
                root.put("background", bg);
            }
            String[] strKeys = {"mode", "preset", "color1", "color2", "image_url"};
            for (String k : strKeys) {
                if (patch.has(k)) bg.put(k, patch.optString(k, bg.optString(k)));
            }
            if (patch.has("blur")) bg.put("blur", clamp(patch.optDouble("blur", 14.0), 0.0, 40.0));
            if (patch.has("dim")) bg.put("dim", clamp(patch.optDouble("dim", 24.0), 0.0, 90.0));
            if (patch.has("frost")) bg.put("frost", clamp(patch.optDouble("frost", 8.0), 2.0, 36.0));
            bg.put("has_upload", bgImageFile.exists() && bgImageFile.length() > 0);
            save();
            return new JSONObject(bg.toString());
        } catch (JSONException e) {
            return getBackground();
        }
    }

    public synchronized JSONObject saveUploadedBackground(byte[] imageBytes) throws IOException {
        File tmp = new File(bgImageFile.getParentFile(), BG_IMAGE_FILE + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(imageBytes);
            fos.getFD().sync();
        }
        if (!tmp.renameTo(bgImageFile)) {
            try (FileOutputStream fos = new FileOutputStream(bgImageFile)) {
                fos.write(imageBytes);
            }
            tmp.delete();
        }
        try {
            JSONObject bg = root.optJSONObject("background");
            if (bg == null) {
                bg = buildDefaultBackground();
                root.put("background", bg);
            }
            int ver = bg.optInt("upload_version", 0) + 1;
            bg.put("mode", "upload");
            bg.put("has_upload", true);
            bg.put("upload_version", ver);
            save();
            return new JSONObject(bg.toString());
        } catch (JSONException e) {
            return getBackground();
        }
    }

    public synchronized JSONObject deleteUploadedBackground() {
        if (bgImageFile.exists()) {
            bgImageFile.delete();
        }
        try {
            JSONObject bg = root.optJSONObject("background");
            if (bg == null) bg = buildDefaultBackground();
            bg.put("has_upload", false);
            if ("upload".equals(bg.optString("mode"))) {
                bg.put("mode", "preset");
            }
            save();
            return new JSONObject(bg.toString());
        } catch (JSONException e) {
            return getBackground();
        }
    }

    public synchronized byte[] readUploadedBackground() {
        if (!bgImageFile.exists()) return null;
        try {
            return readFileBytes(bgImageFile);
        } catch (IOException e) {
            return null;
        }
    }

    private static String takeCodePoints(String s, int maxCp) {
        if (s == null || s.isEmpty() || maxCp <= 0) return "";
        int end = s.offsetByCodePoints(0, Math.min(maxCp, s.codePointCount(0, s.length())));
        return s.substring(0, end);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static byte[] readFileBytes(File f) throws IOException {
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }
}
