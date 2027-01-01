# Mystify 0.10.5

## What's new

- Spicetify theme importer: added an "Import from Spicetify" button and standalone "Import color.ini…" picker in Settings -> Appearance -> Themes (available in both Liquid Glass and Mystify layouts). Mystify scans your Spicetify `Themes` folder, converts multi-scheme `color.ini` files into native color scheme pickers, pulls `--spice-*` colors and font hints from `user.css`, and supports dropping `.ini` files onto the window.
- Controllable debloat settings: added a "Features & Debloat" card under Settings -> General with a 1-click Minimal Mode preset, Restore defaults, and individual switches for Extensions (JavaScript runtime), Playlist Mix & BPM/Key analysis, Friend Activity, DJ X, Spotify Connect, and Canvas in Now Playing. Turning subsystems off stops or skips them in the background to lower RAM, CPU, and network use.
- Playback bar sync fix (#240): remote Spotify Connect playback now compensates for PC-to-server clock offset using `Cluster.server_timestamp_ms` and pauses playbar advancement while the remote player is buffering, preventing the progress bar from running several seconds ahead.
- Playlist Mix shuffle guard & local backup (#215): disabled Mix transition triggers while shuffle is active so shuffled tracks do not run mismatched transitions, and added Copy mix JSON / Paste mix JSON backup controls with a local-storage note inside the Mix editor.
- Idle RAM and GPU cleanup: added extra idle shrinking for decoded cover caches, right-click target buffers, background track caches, Spicetify scan lists, Listening History buffers, and `rust-glass` idle draw/morph pools without changing visual quality or animations.
- Translations: synced all 14 non-English language catalogs to 1,634 keys.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.10.5-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.10.5-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
