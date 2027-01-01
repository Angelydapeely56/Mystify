# macOS WidgetKit Extension (`MystifyWidget.appex`)

## Build

On macOS with Xcode / Command Line Tools installed:

```bash
packaging/macos/widget/build.sh dist/macos/Mystify.app/Contents/PlugIns/MystifyWidget.appex
```

Set `ARCHS="arm64"` or `ARCHS="x86_64"` to build a single slice; default is universal (`arm64 x86_64`).

> **Note:** Written on Windows and **not yet compiled or verified on macOS**. Run on GitHub Actions `macos-latest` or a Mac before releasing.

## Entitlements & Provisioning Profiles

- **Widget extension (`MystifyWidget.entitlements`)**:
  - `com.apple.security.app-sandbox = true` (required by WidgetKit on macOS)
  - `com.apple.security.application-groups = ["group.io.github.angelydapeely56.mystify"]`
- **Host app (`Mystify.app`)** must declare the matching App Group `group.io.github.angelydapeely56.mystify` (with Developer ID provisioning profile / App Group capability when signing for distribution outside ad-hoc local builds).
- **Distribution signing order**: sign `MystifyWidget.appex` **first** with hardened runtime (`--options runtime --timestamp --entitlements packaging/macos/widget/MystifyWidget.entitlements`), embed into `Mystify.app/Contents/PlugIns/MystifyWidget.appex`, then sign `Mystify.app` (never `--deep` with mismatched entitlements). Notarize and staple the `.dmg` with `xcrun notarytool` + `xcrun stapler`.

## Shared Data Contract

The widget reads `now-playing.json` (max 32 KB) inside App Group `group.io.github.angelydapeely56.mystify`:

```json
{
  "title": "Song Title",
  "artist": "Artist Name",
  "isPlaying": true,
  "updatedAt": 1735730000
}
```
