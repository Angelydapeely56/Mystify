# Mystify for Android

Personal test build • Expo SDK 58 • React Native • TypeScript

This mobile app is a separate adaptation of [Pushpak1203/Mystify](https://github.com/Pushpak1203/Mystify/tree/f7ddc0e2f5c6e68f11cf763bb4336ad840234be5). It uses the repository's logo and a new mobile interface. The Windows app and its Rust engine are unchanged. No tracks, credentials, signing keys or compiled APK are included.

## 1. Try it in Expo Go on Android

1. Extract the ZIP on Windows. Open the inner **Mystify** folder containing package.json in VS Code. Use Node.js 24 LTS with npm. Open a Command Prompt terminal in this folder.
2. Install the dependencies and start Metro.

```bat
npm ci
npm start
```

3. Put the phone and computer on the same Wi-Fi. Open an SDK 58 compatible [Expo Go for Android](https://expo.dev/go) and scan the QR code. If Windows asks, allow Node on your private network. If your Wi-Fi isolates devices, stop Metro with Ctrl+C and try `npx expo start --go --tunnel`.
4. Choose **Import** and select two or three audio files you own. Tap a track, try **Queue**, and use **Lyrics → Attach LRC** with your own timestamped file. Minimize the player using the down arrow.
5. Tap **•••** to edit titles and artists, create a playlist, queue tracks or remove an app copy. The heart saves a local favorite. **Profile** shows local track starts and lets you pause history or change the accent.

The Spotify tab in Expo Go opens searches in Spotify. A signed-in remote needs the APK because Expo Go cannot register this project's OAuth redirect scheme. Use the installed APK for lock-screen and screen-off testing. Expo Go and the APK use different app storage, so import files separately in each.

## 2. Make an installable APK

Expo Go previews the app. EAS Build runs the Android build in the cloud using your Expo account. From the same directory, with Git installed, run these one at a time.

```bat
npx eas-cli@latest login
npx eas-cli@latest init
npm run build:apk
```

Allow EAS to create or link a project in your account. If prompted to initialize Git, use a new local repository for this extracted folder. For a first personal build, let EAS generate the Android keystore and keep the same project and keystore for updates. The preview profile in eas.json requests an internally distributed APK. Open the build link on your Android phone and download it after the build succeeds. This does not publish to Google Play. EAS may apply account limits or queuing.

The preview APK loads independently of Metro. Do not copy a generated android folder into the source bundle. EAS generates it from app.json and the installed Expo plugins.

## 3. Connect Spotify in the APK

1. In the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard) create a personal Web API app. Set this exact redirect address, including capitalization and no trailing slash.

```text
com.pushpak.mystify.login://callback
```

2. Save the settings. Add the intended test account if your dashboard requires it. The Android package identifier is `com.pushpak.mystify`.
3. Install your APK, open **Spotify** and enter your public **Client ID**. Never enter a client secret. Sign in in the browser. The app uses authorization code with PKCE and holds the refresh token in Expo SecureStore. Disconnect removes the stored session. To revoke access, use your Spotify account's connected apps page.
4. To control playback, use a Premium account and start a track on an available Spotify Connect device first. Use **Devices** or refresh the playback card. A command may affect the active device on another computer or phone.
5. Search tracks, open playlists, browse Liked Songs and tap a track to request playback. Tap artwork to open Spotify, or **•••** for queue and save actions. Device support, playlists, and available operations depend on Spotify access. Playback status refreshes periodically. Local playback is separate from Spotify playback.

No client secret, desktop login cookie, unofficial Spotify playback engine or Spotify audio files are used. This app never downloads Spotify audio. The Web API controls an existing Spotify player. It does not turn Mystify into an independent Spotify streaming device.

## Desktop comparison

| Area | Android version |
| --- | --- |
| Library | User-selected local copies, multiple selection, search, favorites, playlists, recent and most played |
| Metadata | Basic ID3v2.3/2.4 titles, artist and embedded JPEG/PNG covers in supported tags up to 3 MB. Other files use their names or manual edits |
| Playback | Native queue, seek, shuffle, repeat, previous/next, speed, volume, mini player, Android media controls configured |
| Lyrics | Local line-timed LRC import and tap to seek. No online lyric service or word-level synchronization |
| Spotify | APK login, browse/search, save tracks, queue requests, controls and device transfer through Spotify Web API |
| Appearance | Dark interface with four accent colors. Desktop shaders, CSS and extensions are absent |
| Missing | Desktop DSP and EQ, crossfade, independent Spotify playback, Spotify offline downloads, Friend Activity, Jam, native Google Cast, Sonos and DLNA |

## Storage and limits

Import copies audio into the app's private documents directory and may need temporary free space for the picker cache. Files with identical names and byte sizes are treated as duplicates. Removing a track deletes the app copy, embedded cover copy and associated LRC. Uninstalling can erase your imports and playlists. Keep your originals. No automatic whole-device scan runs. Codec support varies by device. Playlists, favorites and history persist. The live queue and position reset when the app process exits. Counts track starts observed by the app, not verified full plays.

## Verification

Run these in a clean checkout with Node 24.

```bat
npm ci
npm test
npm run typecheck
npx expo-doctor@latest
npx expo export --platform android
```

The last command creates an Android JavaScript bundle, not an APK. To inspect the native project locally, run `npx expo prebuild --platform android --no-install` in a spare copy.

Before relying on this build, test on a real phone. Start a queue, turn the screen off for five minutes and try headset controls. Restart and check the library. Test Spotify login, cancellation and disconnect, changing devices, airplane mode and restoring connectivity. Never assume an export proves these work on your device.

## References and credits

- [Desktop source and license](https://github.com/Pushpak1203/Mystify) and [original upstream](https://github.com/Angelydapeely56/Mystify). The original MIT notice is preserved in LICENSE. The logo is from assets/logo-256.png at the linked revision. This is an independent adaptation.
- [Expo Audio](https://docs.expo.dev/versions/v58.0.0/sdk/audio/) • [OAuth redirects](https://docs.expo.dev/guides/authentication/) • [EAS APK builds](https://docs.expo.dev/build-reference/apk/)
- [Spotify redirects](https://developer.spotify.com/documentation/web-api/concepts/redirect_uri) • [Playback requirements](https://developer.spotify.com/documentation/web-api/reference/start-a-users-playback) • [Developer policy](https://developer.spotify.com/policy)

Spotify is a trademark of Spotify AB. This project is independent of Spotify. Check the applicable policies and branding rights before any wider distribution.

