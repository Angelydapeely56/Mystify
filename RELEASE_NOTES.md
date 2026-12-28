# Mystify 0.9.4

## What's new

- **Lower GPU usage & eliminated background GPU spikes (#101):**
  - Throttled unfocused synced lyrics, seekbar quantization, spinners, session wake timers, and desktop-glass capture.
  - Paused Canvas video uploads and equalizer spectrum/visualizer polling while unfocused.
  - Removed an infinite sticky-profile repaint loop and extended the toast/status bar show timer in `rust-glass`.
- **Direct track playback & context menus from Search / Recent searches (#100):**
  - Clicking a track in Search or Recent searches now plays/toggles it directly (with hover Play/Pause overlay) instead of opening its album.
  - Right-clicking items in Recent searches now opens the track/artist/details context menu.
- **Richer, privacy-safe debug logs & crash reports:**
  - Clicking **Copy debug info** or **Open logs folder** writes a fresh `<data_dir>/logs/debug.log` (and **Open logs folder** no longer overwrites `last-crash.log` with a CSS template).
  - Added peak frame timings (2s), render stats (`passes`, `shapes`, `glasses`, redrawn/captured kpx), active visual effects, software renderer & focus state, detailed audio/playback state, cache usage, privacy-safe session/route summary, slow-frame spike logging, and periodic runtime snapshots in crash reports, plus stricter redaction (`spotify:user:<id>` and all drive-letter user paths).

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.9.4-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.9.4-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
