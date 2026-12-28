# Mystify 0.9.3

## What's new

- **Redesigned Listening History tab:**
  - Rebuilt the **Timeline** view with day-grouped headings, album covers on every row, and **All / Played / Skipped** filter chips.
  - Rebuilt **Listening stats** into structured two-column cards featuring circular artist avatars, song and playlist covers, proportional progress bars, and a bordered Listening calendar card.
  - Added a bounded, retryable artwork cache cleared on history reset, and ensured filtered timeline totals only count active playback matching the current filter.
- **Recommended songs in playlists:**
  - Added a collapsible **Recommended** section at the bottom of owned playlists with album covers, **Add** and **Refresh** buttons, and a hide/show toggle that skips background fetches when collapsed.
  - Artist and album names in recommendations are clickable links to open the artist or album page directly.
  - Recommendations now cycle cleanly when exhausted and keep current tracks visible with an offline toast when refreshing offline.
- **Interactive track-list columns:**
  - Moved column customization out of Settings into a compact sliders button on the right side of the track-list header bar (with clean header sizing for longer translations).
  - Drag column headers left or right (or use the popup arrows) to reorder columns, and drag column dividers to resize widths 1:1 with double-click reset—persisted across restarts without losing columns mid-drag.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.9.3-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.9.3-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
