# TV Remote (Liquid Glass)

A lightweight native Android TV remote app (`com.vaipookie.tvremote`) with an Apple-style Liquid Glass UI (AGSL `RuntimeShader` optical refraction on Android 13+ and native blurred glass on Android 8–12, zero WebView). Works over local Wi-Fi, Bluetooth HID, or a phone's built-in IR blaster.

> **Alpha release (`v1.0.1-alpha`):** Still in early testing, so **bugs and glitches can appear**. Feel free to open an issue if something breaks on your phone or TV.
>
> Built with AI.

## What it does

- **Wi-Fi (Android TV / Google TV):** Pairs over the Android TV Remote v2 protocol (6-char hex PIN) with auto-reconnect, live foreground app name, volume status, app launcher shortcuts, and Wake-on-LAN.
- **Touchpad & Clickpad:** Swipe navigation, tap for OK, double-tap for Play/Pause, 2-finger tap for Back, edge scroll strip, or switch to a classic D-pad.
- **Text Input:** Instant IME text sync (works with Gboard composition) and a keystroke fallback mode for apps like YouTube, plus a numpad and color keys.
- **Bluetooth HID (Android 9+):** Acts as a standard Bluetooth keyboard, mouse cursor, and media remote without needing Wi-Fi pairing.
- **IR Fallback:** Basic Samsung and LG 38 kHz IR codes if your phone has an IR emitter.
- **Custom Look:** Switchable glass styles (`Frosted`, `Glassy`, `Jelly`), dynamic app glow, presets, gradients, or local photo wallpapers with blur/dim/frost sliders.

## Requirements

- **Android 8.0+** (`minSdk 26`) to install (`targetSdk 34`).
- **Android 9.0+** for Bluetooth HID mouse/keyboard mode.
- **IR blaster** hardware only needed for the IR fallback panel.
- Wi-Fi mode works with **Android TV / Google TV** devices on the same local network (non-Android smart TVs need Bluetooth HID or IR).

## Download & Install

Grab `TVRemote-LiquidGlass.apk` from [Releases](../../releases).

Because this APK is sideloaded and self-signed outside Google Play, Play Protect may ask you to **Scan app** (or tap *More details -> Install anyway*) before installing.

## Build from Source

You need JDK 8+ (or 17), Python 3, `keytool`, and Android SDK 34 (`aapt2`, `d8`, `zipalign`, `apksigner`).

```bash
./build_apk.sh
```

To use your own keystore instead of generating a local one:

```bash
TVREMOTE_KEYSTORE=/path/to/release.jks \
TVREMOTE_KEY_ALIAS=tvremote \
TVREMOTE_STORE_PASS='your-store-pass' \
TVREMOTE_KEY_PASS='your-key-pass' \
./build_apk.sh
```

Run the quick checks:

```bash
./tests/run_tests.sh
```

## License

[MIT](LICENSE)
