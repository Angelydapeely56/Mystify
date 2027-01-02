# Mystify for Android

Native Android (`arm64-v8a`) client powered by the **Mystify** Rust core (`mystify-core`, `mystify-audio`, `mystify-player`, `mystify-proto`) with a **Kotlin + Jetpack Compose** Liquid Glass UI and background playback via `Foreground Service` + `MediaSessionCompat`.

> Unofficial community port built on top of [`Angelydapeely56/Mystify`](https://github.com/Angelydapeely56/Mystify).

## Architecture

```mermaid
flowchart TB
    subgraph Android["Android App (Kotlin / Jetpack Compose)"]
        UI["Screens<br/>(Home, Library, Search, Artist, Now Playing, Lyrics, Audio Settings, Friends, New Releases)"]
        SVC["PlaybackService<br/>(Foreground Service + MediaSessionCompat + WakeLock)"]
        BRIDGE["MystifyCore.kt (JNI Bridge)"]
    end

    subgraph Rust["crates/mystify-android (libmystify_android.so, arm64-v8a)"]
        FFI["JNI API + Tokio Runtime + Resumable Downloader"]
        PLAYER["mystify-player (queue, shuffle, PreviousInContext, A/B repeat)"]
        AUDIO["mystify-audio (decoders, 6/12-band EQ, effects, pitch shift, cpal/AAudio)"]
        CORE["mystify-core (Spotify API, Device Login, lyrics, offline cache)"]
    end

    UI <--> BRIDGE
    SVC <--> BRIDGE
    BRIDGE <--> FFI
    FFI --> PLAYER
    PLAYER --> AUDIO
    PLAYER --> CORE
```

## Minimal Upstream Changes (`Mystify`)

Only 6 existing files are touched in the main repository (`+52 / -6` lines):
- `Cargo.toml` / `Cargo.lock` — adds workspace member `crates/mystify-android`
- `crates/mystify-core/src/user_data.rs` — adds `set_data_dir_override(path)` for Android `context.filesDir`
- `crates/mystify-player/src/{lib,engine,queue}.rs` — adds `PlayerCommand::PreviousInContext` / `previous_context_track()` so Android Prev steps backward in context order instead of listening history (desktop `Previous` behavior is unchanged)

All Android bridge code lives isolated in `crates/mystify-android/` gated with `#![cfg(target_os = "android")]`.

## Features

- **Liquid Glass UI** matching Mystify's aesthetic (ambient cover-color glow, translucent frosted cards, lavender `#D6C8FF` accents, floating mini-player + floating bottom nav)
- **OAuth 2.0 Device Login** (via `mystify-core::login`, no WebView needed)
- **Home** with greeting, filter chips, 2×4 quick-access grid, and carousels
- **Library** with type filters (`All`, `Playlists`, `Albums`, `Artists`), `pinned` items, and **persistent `LibrarySort` + `↑/↓`** (`played_at`, `added_at`, title, creator, custom)
- **Playlists** — full CRUD (create, rename/edit description, delete, add track from any screen or Now Playing, remove track by `uid`), **`PlaylistSort` + `↑/↓`** (custom, title, artist, album, `playcount`, `added_at`, `duration_ms`), sorted order preserved on `playContext`
- **Search** with category filters (`All`, `Tracks`, `Artists`, `Albums`, `Playlists`)
- **Full Artist Page** (hero art, verified badge, monthly listeners & followers, top tracks, albums, singles/EPs, compilations, appears on, bio)
- **Synced Lyrics** (auto-scroll, word-by-word highlight from `syllables`, tap line to seek)
- **Queue** management (view upcoming, play next, add to queue, jump, remove)
- **Audio & Equalizer**: quality (`Auto` → `Lossless`), loudness normalization (`-14 LUFS`), gapless, crossfade (`0–12 s`), **6/12-band EQ** with presets, **8 audio effects** (Underwater, Wave, Lo-Fi, Telephone, Echo, Chorus, Reverb), pitch shift (`-12..+12 st`), sleep timer, A/B repeat
- **Resumable Offline Downloads** with per-track download badges, live progress bar (`done / total`), safe pause/resume, polite pacing (1.5 s), and automatic HTTP 429 cooldown countdown + retry
- **Friend Activity** & **New Releases**
- **Background Playback** (`Foreground Service`, `MediaSessionCompat`, notification/lockscreen controls, `PARTIAL_WAKE_LOCK`)

## Prerequisites

- **JDK 17** (`JAVA_HOME`)
- **Android SDK** (`ANDROID_HOME` or `ANDROID_SDK_ROOT`) with:
  - `platforms;android-35`
  - `build-tools;35.0.0` (and `34.0.0`)
  - `ndk;27.2.12479018` (or newer LTS via `ANDROID_NDK_HOME`)
- **Rust** toolchain with:
  ```bash
  rustup target add aarch64-linux-android
  cargo install cargo-ndk
  ```

## Build

Place this directory either at `Mystify/android` or alongside `Mystify/` (or set `MYSTIFY_ROOT=/path/to/Mystify`), then run:

```bash
./build-android.sh
```

Output APK:
```
app/build/outputs/apk/debug/app-debug.apk
```

Install via ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Notes

- **PlayPlay HTTP 429 Rate Limits:** Spotify rate-limits `/playplay/v1/key` more aggressively on OAuth Device Login bearer sessions than on desktop DPoP sessions. Normal listening works fine (tracks are cached in `AudioCache`); for large offline downloads, prefer `High` / `Very High` quality and let the built-in cooldown timer handle retries.
- **Upcoming Queue Window:** `mystify-player` publishes a rolling snapshot of 64 upcoming tracks in `PlayerState::upcoming` (`crates/mystify-player/src/engine.rs`). Full playlists play continuously past track 64.
