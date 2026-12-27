# Mystify 0.8.1

## What's new

- **Playable exported `.ogg` downloads:**
  - Exported Spotify `.ogg` tracks now strip Spotify's proprietary leading metadata page and any trailing zero padding so downloaded files start cleanly at the standard Vorbis header and play reliably in external media players (VLC, Windows Media Player, Foobar2000, etc.) as well as Mystify Local Files.
  - Exported FLAC tracks are validated and saved with the matching `.flac` extension, and corrupted streams are rejected instead of being saved as broken files.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.8.1-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.8.1-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
