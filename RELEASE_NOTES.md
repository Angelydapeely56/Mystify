# Mystify 0.9.5

## What's new

- **Desktop glass and scrolling (#101).** Mystify now waits before copying the desktop, so moving other windows causes fewer screen copies. Flat screens skip invisible reflection updates after scrolling.
- **Graphics presets.** Maximum keeps smooth hover fades, equalizer motion and the original desktop refresh timing. Medium and Energy Saver use instant row highlights and update visualizer bars with each audio sample group. With no saved frame limit, Maximum follows the display and Medium defaults to 60 fps. Energy Saver still caps the app at 30 fps.
- **Local Apple Lossless playback (#103, #104).** Mystify can now play ALAC files in M4A containers and read titles and durations from high-sample-rate files correctly.

If GPU usage is still high, try Medium with a 60 fps limit and turn off **Desktop behind the glass**. Changing themes alone leaves that setting unchanged.

## Downloads

| File | Use it to |
| --- | --- |
| `Mystify-0.9.5-Setup.exe` | Install Mystify on Windows 10 or 11 |
| `Mystify-0.9.5-Portable.exe` | Run Mystify without installing |
| `SHA256SUMS.txt` | Check the SHA-256 hash of each download |

The Windows builds are unsigned. Compare the SHA-256 hash of your download with its entry in `SHA256SUMS.txt` before running it.
