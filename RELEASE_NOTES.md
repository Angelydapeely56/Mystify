# Mystify 0.8.2

## What's new

- **DLNA / UPnP / Sonos casting fixes & RAM reduction:**
  - Streams cached Spotify tracks straight from disk instead of holding entire FLAC/Ogg files in RAM and unregisters older tracks promptly, eliminating multi-hundred-MB RAM growth during long casting sessions.
  - Shares the live cache limit across casting, adds automatic queue advancement and repeat-track playback when a track finishes on a speaker, retries speakers after transient discovery hiccups, and hardens the LAN media server with connection and header limits.
- **Faster & safer lyrics:**
  - Reuses already-loaded track metadata (skipping a redundant Spotify lookup per song), tightens post-Spotify community lyrics wait times so lyrics appear much faster, validates third-party lyrics URLs against private/local hosts with response size caps, keeps the active song's lyrics in memory while browsing, and eliminates per-frame lyric string allocations.
- **Desktop behind the glass & tray improvements:**
  - Releases raw desktop capture buffers when minimized to tray, trims cover textures when hiding from the tray menu, removes the exit/toggle-off UI pause with instant thread wakeup, and guards monitor-edge zero-size crops.
- **Cleanups & zero-warning Windows builds:**
  - Removed unused assets and Windows-unused `rust_h264` release compilation, boxed large menu states, and resolved compiler deprecation/dead-code warnings.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.8.2-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.8.2-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
