# Mystify 0.9.2

## What's new

- **Cover art zoom crash fixed:**
  - Fixed a floating-point clamp panic when zooming cover art in the lightbox and added non-finite guards across zoom and pan helpers.
  - Prevented an integer underflow in `ArtCache::trim` when the artwork cache shrinks.
- **Automatic online and offline mode:**
  - Mystify now detects when your internet connection drops and switches automatically to offline mode (downloads and local music files) without restarting, then reconnects smoothly when you are back online.
- **Local files in Liked Songs:**
  - You can now like and unlike local music files from track rows, the player bar, and context menus, or drag local tracks directly onto **Liked Songs**.
  - Existing saved local tracks now appear inside **Liked Songs** alongside Spotify tracks, and the sidebar song count includes them.
- **What's New feed for followed artists:**
  - Added a **What's New** button in the header (with an unseen dot when new releases arrive) opening a dedicated feed of recent albums, singles, and EPs from artists you follow, with **All**, **Albums**, and **Singles & EPs** filter chips and a Refresh button.
- **Keep manually queued songs when changing tracks:**
  - Added a **Keep queue when changing song** toggle under **Settings → Audio → Everyday listening** so manually queued songs stay in your queue when you switch tracks or playlists.
- **Liquid Glass customization and dynamic cover accent:**
  - Added **Glass blur** (`0–64 px`) and **Glass opacity** (`0–100%`) sliders plus a **Reset glass** button under **Settings → Appearance** for Liquid Glass.
  - Added **Dynamic accent from cover art** so buttons and highlights smoothly adapt to the artwork of the track currently playing.
- **Free-account playback improvements:**
  - Free accounts now try Ogg 160 and 96 kbps before Premium-only FLAC and 320 kbps formats, cutting out wasted license requests that could trigger Spotify rate limits.
  - Signing out now clears cached license cooldowns and client tokens, and rate-limit errors explain Spotify's free-account limit clearly.
- **Better crash reports and debug diagnostics:**
  - Unexpected crashes now write a sanitized report to `logs/last-crash.log` (including build info, thread, source location, panic message, recent events, recent errors, and a full backtrace) and show a crash dialog on Windows pointing to the file.
  - **Settings → System → About → Copy debug info** now includes recent sanitized errors and any saved crash summary, alongside a new **Open logs folder** button.
- **Linux source-build improvements:**
  - Added translucent desktop glass on Linux (Wayland/Hyprland), PulseAudio/PipeWire stream corking while paused, MPRIS play/pause and tray icon fixes, live cache-size refresh in Settings, hybrid-GPU NVIDIA Vulkan avoidance, and `.desktop` launcher packaging.
- **Expanded documentation and reworked README:**
  - Reworked `README.md` for a clearer overview and expanded developer guides in `docs/` for building extensions, custom themes, and contributing to the app.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.9.2-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.9.2-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
