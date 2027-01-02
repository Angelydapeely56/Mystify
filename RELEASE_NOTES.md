# Mystify 0.10.8

## What's new

### Audio and playback
- Upgraded audio resampling from linear interpolation to a 16-tap Blackman-windowed sinc filter, with bit-exact 1:1 passthrough when source and output sample rates match (#255).
- Windows idle sleep works normally while paused: Mystify pauses the WASAPI stream ~650 ms after playback pauses once the fade-out finishes (#270).
- Fixed `"Playback stopped (metadata)"` errors by sending `Client-Token` on extended metadata requests, falling back to `/metadata/4`, and classifying metadata failures more accurately (PR #259, fixes #252).
- Added offline album downloads and a Downloaded library filter (PR #262).

### Lyrics, Canvas, and navigation
- Added community lyrics lookups for cloud and local tracks along with faster LRCLIB matching (PR #264).
- Vertically centered the active synced lyric line from the first line and centered short unsynced lyric blocks in full-screen Now Playing (#256).
- Scoped the Song lyric offset popup to whichever lyrics view opened it so the drawer and full-screen views do not interfere (#278).
- Sent desktop `Client-Token` and `Win32` app headers on Canvas requests, added diagnostic logging, and noted Spotify's account Canvas setting in Settings (#268).
- Pressing Forward (Mouse Button 5) after backing out of full-screen Now Playing with Back (Mouse Button 4) now reopens full-screen Now Playing (#258).

### Windowing, playlists, and UI
- Fixed mixed-DPI monitor dragging so moving Mystify between differently-scaled displays (for example 100% and 125%) stops double-rescaling or snapping the window back to the origin (#277).
- Added drag-and-drop insertion of songs from the player bar (cover or title) and Recent Searches directly to a specific row inside custom-order owned playlists (#260).
- Truncated overflowing menu labels before shortcuts, widened the player overflow menu, deepened the top scroll fade (#253), added smoother wheel scrolling (PR #272), and added a Hide scrollbars toggle under Settings -> Appearance (#279).
- Added the Warp moving background style (PR #266), an example `pause-after-n-tracks.js` extension (PR #275), and CPU rendering fallback plus a self-build script for Linux source builds (PR #272).

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.10.8-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.10.8-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
