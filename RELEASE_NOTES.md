# Mystify 0.9.12

## What's new

- **Manual skip crossfade (Issue #173):**
  - Added an optional **Crossfade on manual skip** toggle under **Settings → Audio → Playback** (shown when **Crossfade songs** is enabled). Turn it on to smoothly crossfade when manually skipping tracks or selecting another song, using your configured crossfade length.
- **Auto-update refresh fix (Issue #172, PR #174):**
  - Opening an update from the sidebar, Settings, or the app menu now re-checks GitHub Releases for the latest version, and **Update Now** / **Try Again** confirms the release hasn't changed before downloading. Staying open across multiple releases now jumps directly to the newest version in a single update.
- **Original artwork download (PR #164):**
  - Added the option to download original cover artwork directly from the expanded player and image preview lightbox (with size limit, timeout, and safe file creation).
- **UI & performance polish:**
  - Frame rate now follows the display refresh rate (`Adaptive`) by default for smoother rendering and better efficiency (PR #169).
  - Made the buttons that open and close the side panels easier to find with a clearer icon (PR #170).
  - In the Liquid Glass layout, album art now fills the left end of the player bar cleanly (PR #171).
- **Spotify Connect improvements (Issue #165):**
  - Removed the stale UI guard that blocked clicking an idle Connect or Web API speaker when no device was currently active.
  - Added a **Refresh** button and empty-state hint inside the **Devices** panel while connected.
  - Improved Web API device discovery to retry once after refreshing an expired token (HTTP 401), use a shorter cooldown on manual refresh, and preserve the reported active device when the cluster active ID is empty.
- **macOS source-build improvements (PR #167, PR #168):**
  - Added macOS CI checks and a `scripts/package-macos.sh` script for local source builds (official prebuilt releases remain Windows-only).
  - Added optional macOS menu bar and notch now-playing integration behind `#[cfg(target_os = "macos")]`.
- **Cleanup:**
  - Cleaned up unused imports and gated test-only helpers in `mixer.rs` so release builds finish with zero compiler warnings.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.9.12-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.9.12-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
