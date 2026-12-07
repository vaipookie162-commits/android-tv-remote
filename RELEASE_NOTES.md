# v1.0.1-alpha

Early alpha build (`com.vaipookie.tvremote`). **Bugs and glitches can appear** depending on your TV firmware, Bluetooth stack, router multicast behavior, or Android System WebView version.

Built with AI.

## What changed

- Package renamed to `com.vaipookie.tvremote` (`versionCode 2`, `versionName 1.0.1-alpha`)
- Fixed duplicate saved TV entries when a TV's IP changes via DHCP
- Editing TV name or MAC in settings no longer drops and reconnects an active Wi-Fi session
- Fixed LAN discovery when Wi-Fi has no internet or a VPN/cellular connection is active; checks cached/saved hosts before scanning the whole `/24` subnet
- Added live Bluetooth state/bond change listener so Quick Settings toggles update the UI right away
- Improved Bluetooth HID key timing, timeout cleanup, and `key:SETTINGS` shortcut support
- Fixed Gboard/IME composition flooding during live typing, 2-finger Back drift, modal keyboard shortcuts, and wallpaper URL validation
- Made `build_apk.sh` portable across standard Android SDK setups

## Checksums

- File: `TVRemote-LiquidGlass.apk` (`1.0.1-alpha`)
- SHA-256: `daf81d0e7e1a7eaa130378be2b7435cb4d33c3740910b478fba965458bbe272c`
- Signer SHA-256: `certificate SHA-256 digest`

> **Install note:** Because the package ID changed to `com.vaipookie.tvremote` and this uses a fresh signing key, uninstall any older build if you don't want two copies installed. Play Protect may prompt to **Scan app** on sideload.
