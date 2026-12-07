package com.vaipookie.tvremote;

import android.content.Context;
import android.hardware.ConsumerIrManager;

import java.util.HashMap;
import java.util.Map;

/**
 * Hardware IR blaster wrapper using Android's ConsumerIrManager.
 * Supports Samsung (Samsung32 38kHz) and LG (NEC 32-bit 38kHz) TV codes.
 */
public final class IrBlasterManager {
    private static final int CARRIER_38KHZ = 38000;

    private static final Map<String, Long> SAMSUNG_CODES = new HashMap<>();
    private static final Map<String, Long> LG_CODES = new HashMap<>();

    static {
        SAMSUNG_CODES.put("POWER", 0xE0E040BFL);
        SAMSUNG_CODES.put("MUTE", 0xE0E0F00FL);
        SAMSUNG_CODES.put("VOL_UP", 0xE0E0E01FL);
        SAMSUNG_CODES.put("VOL_DOWN", 0xE0E0D02FL);
        SAMSUNG_CODES.put("CH_UP", 0xE0E048B7L);
        SAMSUNG_CODES.put("CH_DOWN", 0xE0E008F7L);
        SAMSUNG_CODES.put("INPUT", 0xE0E0807FL);
        SAMSUNG_CODES.put("MENU", 0xE0E058A7L);

        LG_CODES.put("POWER", 0x20DF10EFL);
        LG_CODES.put("MUTE", 0x20DF906FL);
        LG_CODES.put("VOL_UP", 0x20DF40BFL);
        LG_CODES.put("VOL_DOWN", 0x20DFC03FL);
        LG_CODES.put("CH_UP", 0x20DF00FFL);
        LG_CODES.put("CH_DOWN", 0x20DF807FL);
        LG_CODES.put("INPUT", 0x20DFD02FL);
        LG_CODES.put("MENU", 0x20DFC23DL);
    }

    private final ConsumerIrManager irManager;
    private final boolean emitterAvailable;

    public IrBlasterManager(Context context) {
        ConsumerIrManager mgr = null;
        boolean has = false;
        try {
            mgr = (ConsumerIrManager) context.getSystemService(Context.CONSUMER_IR_SERVICE);
            has = mgr != null && mgr.hasIrEmitter();
        } catch (Throwable ignored) {
            mgr = null;
            has = false;
        }
        this.irManager = mgr;
        this.emitterAvailable = has;
    }

    public boolean hasEmitter() {
        return emitterAvailable;
    }

    public boolean send(String brand, String cmd) {
        if (!emitterAvailable || irManager == null || cmd == null) return false;
        String normBrand = brand == null ? "samsung" : brand.trim().toLowerCase();
        String normCmd = normalizeIrCommand(cmd);

        Long code;
        int leaderMark;
        int leaderSpace;
        if ("lg".equals(normBrand)) {
            code = LG_CODES.get(normCmd);
            leaderMark = 9000;
            leaderSpace = 4500;
        } else {
            code = SAMSUNG_CODES.get(normCmd);
            leaderMark = 4500;
            leaderSpace = 4500;
        }
        if (code == null) return false;

        int[] pattern = encode32BitFrame(leaderMark, leaderSpace, code);
        try {
            irManager.transmit(CARRIER_38KHZ, pattern);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String normalizeIrCommand(String cmd) {
        String norm = cmd.trim().toUpperCase();
        if (norm.startsWith("KEYCODE_")) norm = norm.substring(8);
        switch (norm) {
            case "VOLUME_MUTE": return "MUTE";
            case "VOLUME_UP": return "VOL_UP";
            case "VOLUME_DOWN": return "VOL_DOWN";
            case "CHANNEL_UP": return "CH_UP";
            case "CHANNEL_DOWN": return "CH_DOWN";
            case "TV_INPUT": return "INPUT";
            default: return norm;
        }
    }

    private static int[] encode32BitFrame(int leaderMark, int leaderSpace, long data) {
        // 2 (leader) + 64 (32 bits * mark/space) + 2 (stop mark + trailing idle space) = 68 ints
        int[] pattern = new int[68];
        int idx = 0;
        pattern[idx++] = leaderMark;
        pattern[idx++] = leaderSpace;
        for (int bit = 31; bit >= 0; bit--) {
            boolean one = ((data >>> bit) & 1L) != 0;
            pattern[idx++] = 562;
            pattern[idx++] = one ? 1688 : 562;
        }
        pattern[idx++] = 562;
        pattern[idx] = 39000;
        return pattern;
    }
}
