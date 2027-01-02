# Mystify for Android

Android (`arm64-v8a`, API 26+, Vulkan) port of Mystify `0.10.7`.

## Build

Requires Rust (`aarch64-linux-android`), Android SDK 35, NDK r27d (`27.3.13750724`), `libclang`, JDK 17+, and Gradle 8.8+.

```bash
./scripts/build-android.sh release   # or: debug
```

Output: `dist/android/Mystify-0.10.7-arm64-v8a-release.apk` (debug-signed, 16 KB aligned).

## Install & Logs

```bash
adb install -r dist/android/Mystify-0.10.7-arm64-v8a-release.apk
adb logcat -s Mystify
```

## Key Changes

- `android/` — `NativeActivity` wrapper (`MystifyActivity.java`), `MediaPlaybackService.java` (`MediaSession` + foreground notification controls), icons, and manifest.
- `crates/mystify/src/android.rs` — `android_main`, logcat hook, JNI bridge (safe insets, keyboard, URLs, clipboard, media controls).
- `crates/mystify/src/mobile.rs` — Mobile UI (navigation bar, profile button, mini-player, Now Playing, Library & folders, sign-in screen).
- `crates/mystify/src/main.rs` — Minimal `#[cfg(target_os = "android")]` hooks (`[lib]` in `Cargo.toml` points directly to `src/main.rs`).
- `crates/mystify/src/media.rs` — Android `MediaSession` sync backend.
- `vendor/rust-glass/` — Android lifecycle, system font/CJK loading, clipboard/IME/URL hooks, mobile dialog clamping, and interactive `TabBar::show_in_rect`.
