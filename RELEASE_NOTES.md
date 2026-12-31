# Mystify 0.10.1

## What's new

- **Private Session toggle (Issue #179):**
  - Added a Private Session switch under Settings -> General -> Phone and history, plus a quick right-click toggle and blue indicator badge on your profile avatar.
  - Marks the device as a private session on Spotify Connect and pauses Spotify listening history, local listening history, and Discord Rich Presence while active.
- **Built-in Discord Rich Presence app (Issue #177):**
  - Wired in Mystify's official Discord application ID so Discord Rich Presence works immediately when enabled under Settings -> General (custom Application IDs are still supported).
- **Floating Lyrics Bar & Customizable Global Hotkeys:**
  - Added an always-on-top compact 2-line synced lyrics bar (`Ctrl+Shift+L`, the player bar `...` menu, or the Mini Player lyrics header) with hover transport controls and a hairline progress indicator.
  - Added selectable modifier presets (`Ctrl+Alt+Shift`, `Ctrl+Shift`, `Alt+Shift`, `Ctrl+Alt`) and per-group toggles for Windows global hotkeys (Playback, Volume, Like current song, Seek ±10 s, Toggle mini player, and Pitch shift) under Settings -> Controls.
- **Double-click to play, multi-select batch actions & taskbar preview polish (Issue #186):**
  - Added an optional "Double-click to play songs" toggle under Settings -> Controls so single-clicking a row selects it instead of interrupting playback (clicking the play icon still plays immediately).
  - Expanded the Shift/Ctrl multi-select bar with Add to playlist (picker), Save to Liked Songs, and Add to queue alongside Download, and enabled dragging selected tracks straight onto sidebar playlists or Liked Songs.
  - Updated the Windows taskbar thumbnail preview to display `Artist - Title` while playing (reverting to `Mystify` when paused) and added a Like / Save (`+` / `✓`) button alongside Previous, Play/Pause, and Next.
- **Bug fixes & security:**
  - Fixed a panic when searching or pasting multibyte UTF-8 text into the search bar (Issue #181 / PR #184 by @h0idp).
  - Fixed offline startup getting stuck on "Connecting to Spotify…" with saved or desktop-imported sessions, backfilled missing usernames on reconnect, and added an Open offline button fallback for downloaded playlists and local files (Issue #182 / PR #185 by @h0idp).
  - Playing an artist profile now loads and queues their full discography in the background instead of stopping after the top 10 tracks (Issue #180).
  - Fixed Bluetooth headset disconnects leaving playback stuck on built-in speakers or auto-pausing after ~47 seconds on resume (Issue #183).
  - Replaced hardcoded nonce values in Discord IPC and Cast sign-in with random values (clears all 8 CodeQL alerts).
  - Synced all 13 non-English translation catalogs to 1,571 keys.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.10.1-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.10.1-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
