package com.vaipookie.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Zero-dependency Protobuf wire codec and Android TV Remote v2 message schemas.
 */
public final class ProtoWire {
    public static final int STATUS_OK = 200;

    public static final int ENCODING_HEX = 3;
    public static final int ROLE_INPUT = 1;

    public static final int FEATURE_PING = 1 << 0;
    public static final int FEATURE_KEY = 1 << 1;
    public static final int FEATURE_IME = 1 << 2;
    public static final int FEATURE_POWER = 1 << 5;
    public static final int FEATURE_VOLUME = 1 << 6;
    public static final int FEATURE_APP_LINK = 1 << 9;

    public static final int DIR_START_LONG = 1;
    public static final int DIR_END_LONG = 2;
    public static final int DIR_SHORT = 3;

    public static final Map<String, Integer> KEYCODES = new HashMap<>();
    public static final Map<Character, String> CHAR_TO_KEY = new HashMap<>();
    public static final Map<Character, String> SHIFT_CHAR_MAP = new HashMap<>();

    static {
        KEYCODES.put("UNKNOWN", 0);
        KEYCODES.put("SOFT_LEFT", 1);
        KEYCODES.put("SOFT_RIGHT", 2);
        KEYCODES.put("HOME", 3);
        KEYCODES.put("BACK", 4);
        for (int i = 0; i <= 9; i++) {
            KEYCODES.put(String.valueOf(i), 7 + i);
        }
        KEYCODES.put("STAR", 17);
        KEYCODES.put("POUND", 18);
        KEYCODES.put("DPAD_UP", 19);
        KEYCODES.put("DPAD_DOWN", 20);
        KEYCODES.put("DPAD_LEFT", 21);
        KEYCODES.put("DPAD_RIGHT", 22);
        KEYCODES.put("DPAD_CENTER", 23);
        KEYCODES.put("VOLUME_UP", 24);
        KEYCODES.put("VOLUME_DOWN", 25);
        KEYCODES.put("POWER", 26);
        KEYCODES.put("CLEAR", 28);
        for (int i = 0; i < 26; i++) {
            KEYCODES.put(String.valueOf((char) ('A' + i)), 29 + i);
        }
        KEYCODES.put("COMMA", 55);
        KEYCODES.put("PERIOD", 56);
        KEYCODES.put("ALT_LEFT", 57);
        KEYCODES.put("SHIFT_LEFT", 59);
        KEYCODES.put("TAB", 61);
        KEYCODES.put("SPACE", 62);
        KEYCODES.put("ENTER", 66);
        KEYCODES.put("DEL", 67);
        KEYCODES.put("GRAVE", 68);
        KEYCODES.put("MINUS", 69);
        KEYCODES.put("EQUALS", 70);
        KEYCODES.put("LEFT_BRACKET", 71);
        KEYCODES.put("RIGHT_BRACKET", 72);
        KEYCODES.put("BACKSLASH", 73);
        KEYCODES.put("SEMICOLON", 74);
        KEYCODES.put("APOSTROPHE", 75);
        KEYCODES.put("SLASH", 76);
        KEYCODES.put("AT", 77);
        KEYCODES.put("PLUS", 81);
        KEYCODES.put("MENU", 82);
        KEYCODES.put("SEARCH", 84);
        KEYCODES.put("MEDIA_PLAY_PAUSE", 85);
        KEYCODES.put("MEDIA_STOP", 86);
        KEYCODES.put("MEDIA_NEXT", 87);
        KEYCODES.put("MEDIA_PREVIOUS", 88);
        KEYCODES.put("MEDIA_REWIND", 89);
        KEYCODES.put("MEDIA_FAST_FORWARD", 90);
        KEYCODES.put("MUTE", 91);
        KEYCODES.put("PAGE_UP", 92);
        KEYCODES.put("PAGE_DOWN", 93);
        KEYCODES.put("ESCAPE", 111);
        KEYCODES.put("FORWARD_DEL", 112);
        KEYCODES.put("MEDIA_PLAY", 126);
        KEYCODES.put("MEDIA_PAUSE", 127);
        KEYCODES.put("VOLUME_MUTE", 164);
        KEYCODES.put("INFO", 165);
        KEYCODES.put("CHANNEL_UP", 166);
        KEYCODES.put("CHANNEL_DOWN", 167);
        KEYCODES.put("TV", 170);
        KEYCODES.put("GUIDE", 172);
        KEYCODES.put("CAPTIONS", 175);
        KEYCODES.put("SETTINGS", 176);
        KEYCODES.put("TV_POWER", 177);
        KEYCODES.put("TV_INPUT", 178);
        KEYCODES.put("PROG_RED", 183);
        KEYCODES.put("PROG_GREEN", 184);
        KEYCODES.put("PROG_YELLOW", 185);
        KEYCODES.put("PROG_BLUE", 186);
        KEYCODES.put("APP_SWITCH", 187);
        KEYCODES.put("ASSIST", 219);
        KEYCODES.put("SLEEP", 223);
        KEYCODES.put("WAKEUP", 224);
        KEYCODES.put("VOICE_ASSIST", 231);
        KEYCODES.put("TV_INPUT_HDMI_1", 243);
        KEYCODES.put("TV_INPUT_HDMI_2", 244);
        KEYCODES.put("TV_INPUT_HDMI_3", 245);
        KEYCODES.put("TV_INPUT_HDMI_4", 246);
        KEYCODES.put("ALL_APPS", 284);

        CHAR_TO_KEY.put(' ', "SPACE");
        CHAR_TO_KEY.put('\n', "ENTER");
        CHAR_TO_KEY.put('\t', "TAB");
        CHAR_TO_KEY.put(',', "COMMA");
        CHAR_TO_KEY.put('.', "PERIOD");
        CHAR_TO_KEY.put('-', "MINUS");
        CHAR_TO_KEY.put('=', "EQUALS");
        CHAR_TO_KEY.put('[', "LEFT_BRACKET");
        CHAR_TO_KEY.put(']', "RIGHT_BRACKET");
        CHAR_TO_KEY.put('\\', "BACKSLASH");
        CHAR_TO_KEY.put(';', "SEMICOLON");
        CHAR_TO_KEY.put('\'', "APOSTROPHE");
        CHAR_TO_KEY.put('/', "SLASH");
        CHAR_TO_KEY.put('@', "AT");
        CHAR_TO_KEY.put('+', "PLUS");
        CHAR_TO_KEY.put('`', "GRAVE");
        CHAR_TO_KEY.put('*', "STAR");
        CHAR_TO_KEY.put('#', "POUND");
        for (char c = '0'; c <= '9'; c++) {
            CHAR_TO_KEY.put(c, String.valueOf(c));
        }
        for (char c = 'A'; c <= 'Z'; c++) {
            CHAR_TO_KEY.put(c, String.valueOf(c));
            CHAR_TO_KEY.put(Character.toLowerCase(c), String.valueOf(c));
        }

        SHIFT_CHAR_MAP.put('!', "1");
        SHIFT_CHAR_MAP.put('$', "4");
        SHIFT_CHAR_MAP.put('%', "5");
        SHIFT_CHAR_MAP.put('^', "6");
        SHIFT_CHAR_MAP.put('&', "7");
        SHIFT_CHAR_MAP.put('(', "9");
        SHIFT_CHAR_MAP.put(')', "0");
        SHIFT_CHAR_MAP.put('_', "MINUS");
        SHIFT_CHAR_MAP.put('~', "GRAVE");
        SHIFT_CHAR_MAP.put('{', "LEFT_BRACKET");
        SHIFT_CHAR_MAP.put('}', "RIGHT_BRACKET");
        SHIFT_CHAR_MAP.put('|', "BACKSLASH");
        SHIFT_CHAR_MAP.put(':', "SEMICOLON");
        SHIFT_CHAR_MAP.put('"', "APOSTROPHE");
        SHIFT_CHAR_MAP.put('<', "COMMA");
        SHIFT_CHAR_MAP.put('>', "PERIOD");
        SHIFT_CHAR_MAP.put('?', "SLASH");
    }

    private ProtoWire() {}

    public static int resolveKeycode(String key) {
        if (key == null) throw new IllegalArgumentException("Key is null");
        String norm = key.trim().toUpperCase(Locale.US);
        if (norm.matches("\\d+")) {
            return Integer.parseInt(norm);
        }
        if (norm.startsWith("KEYCODE_")) {
            norm = norm.substring(8);
        }
        Integer code = KEYCODES.get(norm);
        if (code == null) {
            throw new IllegalArgumentException("Unknown keycode: " + key);
        }
        return code;
    }

    public static int resolveDirection(String dir) {
        if (dir == null) return DIR_SHORT;
        String d = dir.trim().toUpperCase(Locale.US);
        if ("START_LONG".equals(d)) return DIR_START_LONG;
        if ("END_LONG".equals(d)) return DIR_END_LONG;
        return DIR_SHORT;
    }

    public static byte[] encodeVarint(long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(10);
        long v = value;
        while (true) {
            int b = (int) (v & 0x7FL);
            v >>>= 7;
            if (v != 0) {
                out.write(b | 0x80);
            } else {
                out.write(b);
                break;
            }
        }
        return out.toByteArray();
    }

    public static byte[] frameMessage(byte[] payload) {
        byte[] len = encodeVarint(payload.length);
        byte[] out = new byte[len.length + payload.length];
        System.arraycopy(len, 0, out, 0, len.length);
        System.arraycopy(payload, 0, out, len.length, payload.length);
        return out;
    }

    public static byte[] readVarintDelimitedFrame(InputStream in) throws IOException {
        int result = 0;
        int shift = 0;
        while (true) {
            int b = in.read();
            if (b < 0) throw new EOFException("Stream closed");
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
            if (shift >= 35) throw new IOException("Malformed varint frame length");
        }
        if (result < 0 || result > 4 * 1024 * 1024) {
            throw new IOException("Frame too large: " + result);
        }
        byte[] buf = new byte[result];
        int off = 0;
        while (off < result) {
            int n = in.read(buf, off, result - off);
            if (n < 0) throw new EOFException("Truncated frame");
            off += n;
        }
        return buf;
    }

    private static void writeVarintField(ByteArrayOutputStream out, int fieldNum, long value) {
        byte[] tag = encodeVarint(((long) fieldNum << 3));
        byte[] val = encodeVarint(value);
        out.write(tag, 0, tag.length);
        out.write(val, 0, val.length);
    }

    private static void writeBytesField(ByteArrayOutputStream out, int fieldNum, byte[] data) {
        byte[] tag = encodeVarint(((long) fieldNum << 3) | 2L);
        byte[] len = encodeVarint(data.length);
        out.write(tag, 0, tag.length);
        out.write(len, 0, len.length);
        out.write(data, 0, data.length);
    }

    private static void writeStringField(ByteArrayOutputStream out, int fieldNum, String text) {
        writeBytesField(out, fieldNum, text.getBytes(StandardCharsets.UTF_8));
    }

    public static final class Field {
        public final int num;
        public final int wireType;
        public final long varintVal;
        public final byte[] bytesVal;

        Field(int num, int wireType, long varintVal, byte[] bytesVal) {
            this.num = num;
            this.wireType = wireType;
            this.varintVal = varintVal;
            this.bytesVal = bytesVal;
        }

        public String asString() {
            return bytesVal == null ? "" : new String(bytesVal, StandardCharsets.UTF_8);
        }
    }

    public static List<Field> parseFields(byte[] data) throws IOException {
        List<Field> list = new ArrayList<>();
        int pos = 0;
        while (pos < data.length) {
            long tag = 0;
            int shift = 0;
            while (true) {
                if (pos >= data.length) throw new IOException("Truncated tag");
                int b = data[pos++] & 0xFF;
                tag |= (long) (b & 0x7F) << shift;
                if ((b & 0x80) == 0) break;
                shift += 7;
            }
            int fnum = (int) (tag >>> 3);
            int wtype = (int) (tag & 0x07);
            if (wtype == 0) {
                long v = 0;
                int s = 0;
                while (true) {
                    if (pos >= data.length) throw new IOException("Truncated varint");
                    int b = data[pos++] & 0xFF;
                    v |= (long) (b & 0x7F) << s;
                    if ((b & 0x80) == 0) break;
                    s += 7;
                }
                list.add(new Field(fnum, wtype, v, null));
            } else if (wtype == 1) {
                if (pos + 8 > data.length) throw new IOException("Truncated 64-bit");
                pos += 8;
                list.add(new Field(fnum, wtype, 0, null));
            } else if (wtype == 2) {
                int len = 0;
                int s = 0;
                while (true) {
                    if (pos >= data.length) throw new IOException("Truncated length");
                    int b = data[pos++] & 0xFF;
                    len |= (b & 0x7F) << s;
                    if ((b & 0x80) == 0) break;
                    s += 7;
                }
                if (len < 0 || pos + len > data.length) throw new IOException("Truncated payload");
                byte[] slice = new byte[len];
                System.arraycopy(data, pos, slice, 0, len);
                pos += len;
                list.add(new Field(fnum, wtype, 0, slice));
            } else if (wtype == 5) {
                if (pos + 4 > data.length) throw new IOException("Truncated 32-bit");
                pos += 4;
                list.add(new Field(fnum, wtype, 0, null));
            } else {
                throw new IOException("Unsupported wire type " + wtype);
            }
        }
        return list;
    }

    // ---- Polo Pairing Builders ----

    public static byte[] buildPairingRequest(String clientName) {
        ByteArrayOutputStream req = new ByteArrayOutputStream();
        writeStringField(req, 1, "atvremote");
        writeStringField(req, 2, clientName);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarintField(out, 1, 2);
        writeVarintField(out, 2, STATUS_OK);
        writeBytesField(out, 10, req.toByteArray());
        return out.toByteArray();
    }

    public static byte[] buildPairingOptionsHex() {
        ByteArrayOutputStream enc = new ByteArrayOutputStream();
        writeVarintField(enc, 1, ENCODING_HEX);
        writeVarintField(enc, 2, 6);

        ByteArrayOutputStream opt = new ByteArrayOutputStream();
        writeBytesField(opt, 1, enc.toByteArray());
        writeVarintField(opt, 3, ROLE_INPUT);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarintField(out, 1, 2);
        writeVarintField(out, 2, STATUS_OK);
        writeBytesField(out, 20, opt.toByteArray());
        return out.toByteArray();
    }

    public static byte[] buildPairingConfigHex() {
        ByteArrayOutputStream enc = new ByteArrayOutputStream();
        writeVarintField(enc, 1, ENCODING_HEX);
        writeVarintField(enc, 2, 6);

        ByteArrayOutputStream cfg = new ByteArrayOutputStream();
        writeBytesField(cfg, 1, enc.toByteArray());
        writeVarintField(cfg, 2, ROLE_INPUT);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarintField(out, 1, 2);
        writeVarintField(out, 2, STATUS_OK);
        writeBytesField(out, 30, cfg.toByteArray());
        return out.toByteArray();
    }

    public static byte[] buildPairingSecret(byte[] secretDigest) {
        ByteArrayOutputStream sec = new ByteArrayOutputStream();
        writeBytesField(sec, 1, secretDigest);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeVarintField(out, 1, 2);
        writeVarintField(out, 2, STATUS_OK);
        writeBytesField(out, 40, sec.toByteArray());
        return out.toByteArray();
    }

    // ---- Remote Control Builders ----

    public static byte[] buildRemoteConfigure(int activeFeatures) {
        ByteArrayOutputStream dev = new ByteArrayOutputStream();
        writeStringField(dev, 1, android.os.Build.MODEL != null ? android.os.Build.MODEL : "Android");
        writeStringField(dev, 2, android.os.Build.MANUFACTURER != null ? android.os.Build.MANUFACTURER : "Android");
        writeVarintField(dev, 3, 1);
        writeStringField(dev, 4, "1");
        writeStringField(dev, 5, "atvremote");
        writeStringField(dev, 6, "1.0.0");

        ByteArrayOutputStream cfg = new ByteArrayOutputStream();
        writeVarintField(cfg, 1, activeFeatures);
        writeBytesField(cfg, 2, dev.toByteArray());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeBytesField(out, 1, cfg.toByteArray());
        return out.toByteArray();
    }

    public static byte[] buildRemoteSetActive(int activeFeatures) {
        ByteArrayOutputStream act = new ByteArrayOutputStream();
        writeVarintField(act, 1, activeFeatures);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeBytesField(out, 2, act.toByteArray());
        return out.toByteArray();
    }

    public static byte[] buildRemotePingResponse(int val1) {
        ByteArrayOutputStream p = new ByteArrayOutputStream();
        writeVarintField(p, 1, val1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeBytesField(out, 9, p.toByteArray());
        return out.toByteArray();
    }

    public static byte[] buildRemoteKeyInject(int keyCode, int direction) {
        ByteArrayOutputStream k = new ByteArrayOutputStream();
        writeVarintField(k, 1, keyCode);
        writeVarintField(k, 2, direction);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeBytesField(out, 10, k.toByteArray());
        return out.toByteArray();
    }

    public static byte[] buildRemoteImeText(String text, int imeCounter, int fieldCounter) {
        int utf16Len = text.length();
        ByteArrayOutputStream imeObj = new ByteArrayOutputStream();
        writeVarintField(imeObj, 1, utf16Len);
        writeVarintField(imeObj, 2, utf16Len);
        writeStringField(imeObj, 3, text);

        ByteArrayOutputStream edit = new ByteArrayOutputStream();
        writeVarintField(edit, 1, 1);
        writeBytesField(edit, 2, imeObj.toByteArray());

        ByteArrayOutputStream batch = new ByteArrayOutputStream();
        writeVarintField(batch, 1, imeCounter);
        writeVarintField(batch, 2, fieldCounter);
        writeBytesField(batch, 3, edit.toByteArray());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeBytesField(out, 21, batch.toByteArray());
        return out.toByteArray();
    }

    public static byte[] buildRemoteAppLinkLaunch(String appLink) {
        ByteArrayOutputStream a = new ByteArrayOutputStream();
        writeStringField(a, 1, appLink);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeBytesField(out, 90, a.toByteArray());
        return out.toByteArray();
    }
}
