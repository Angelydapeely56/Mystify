# Mystify 0.8.0

## What's new

- **DLNA, UPnP, and Sonos casting:**
  - Discovers DLNA/UPnP MediaRenderers and Sonos speakers automatically in the **Devices** panel alongside Spotify Connect and Google Cast, with full Sonos group coordinator, queue metadata, cover art, seek, and volume support.
  - Improves Google Cast discovery reliability on Windows with backoff retries while approving first-run firewall prompts.
- **Desktop behind the glass (Windows):**
  - Enable **Settings → Appearance → Desktop behind the glass** to turn Mystify into live frosted glass over whatever is behind the window in both layouts and the mini player (off by default; dim and blur sliders control the look).
- **Supporting vocals & multi-source synced lyrics:**
  - Renders background harmonies and call-and-response vocals permanently beneath lead lines with independent word-level karaoke highlighting, backed by a concurrent multi-source syllable fetcher (LyricsPlus, BiniLyrics, LRCLIB, and Spotify).
- **Liquid Glass Recently played & Previous after restart:**
  - Added the **Recently played** tab to the Liquid Glass queue (including tracks played on other Spotify devices), and **Previous** now steps back through recently played songs after restarting Mystify.
- **Complete Artist pages & Liked songs by artist:**
  - Artist pages now load full paginated discographies with separate **Albums**, **Singles & EPs**, **Compilations**, and **Features** shelves.
  - Added a Spotify-style **Liked Songs** card on Artist pages showing your liked tracks by that artist with one-click play and an expandable track list.
- **Open Lyrics and Queue at the same time:**
  - Lyrics and Queue can now stay open side-by-side in both the flat Mystify layout and Liquid Glass.
- **Faster startup, remembered window position, and reliability fixes:**
  - Faster app startup with instant cached Home & Library on Frame 1, deferred system/companion font scanning, and deferred non-visual startup hooks.
  - Remembers your exact last window position across monitors and adds a **Startup display** option in **Settings → General**.
  - Fixed shuffle re-adding already-played playlist tracks to the queue when skipping, repeating, or selecting tracks.
  - Fixed the **Settings → Sound** layout jumping when skipping songs.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.8.0-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.8.0-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
