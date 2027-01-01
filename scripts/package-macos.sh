#!/bin/bash
# Makes Mystify.app out of one or more builds of the binary, and the zip the updater looks for.
#
#   scripts/package-macos.sh target/release/Mystify
#   scripts/package-macos.sh target/{aarch64,x86_64}-apple-darwin/release/Mystify
#
# CI builds ad hoc test images. Distribution requires an installed Developer ID
# Application identity and a notarytool keychain profile on a trusted Mac.
set -euo pipefail
[ $# -gt 0 ] || { echo "usage: $0 <Mystify binary>..." >&2; exit 2; }
root=$(cd "$(dirname "$0")/.." && pwd)
version=$(sed -n 's/^version = "\(.*\)"$/\1/p' "$root/Cargo.toml" | head -1)
out="$root/dist/macos"
app="$out/Mystify.app"
if [[ -e "$out" ]]; then
    previous=$(mktemp -d "$root/dist/macos-previous.XXXXXX")
    mv "$out" "$previous/"
fi
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"

lipo -create "$@" -output "$app/Contents/MacOS/Mystify"
chmod 755 "$app/Contents/MacOS/Mystify"
archs=$(lipo -archs "$app/Contents/MacOS/Mystify")
case "$archs" in *" "*) archs=universal ;; esac

icons=$(mktemp -d)/Mystify.iconset
mkdir "$icons"
for size in 16 32 128 256; do
    sips -z $size $size "$root/assets/logo-256.png" --out "$icons/icon_${size}x$size.png" >/dev/null
done
cp "$icons/icon_32x32.png" "$icons/icon_16x16@2x.png"
cp "$icons/icon_256x256.png" "$icons/icon_128x128@2x.png"
iconutil -c icns "$icons" -o "$app/Contents/Resources/Mystify.icns"

cat > "$app/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleName</key><string>Mystify</string>
<key>CFBundleIdentifier</key><string>io.github.angelydapeely56.mystify</string>
<key>CFBundleExecutable</key><string>Mystify</string>
<key>CFBundleIconFile</key><string>Mystify</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleShortVersionString</key><string>$version</string>
<key>CFBundleVersion</key><string>$version</string>
<key>LSMinimumSystemVersion</key><string>12.0</string>
<key>LSApplicationCategoryType</key><string>public.app-category.music</string>
<key>NSHighResolutionCapable</key><true/>
<key>CFBundleURLTypes</key><array><dict>
<key>CFBundleURLName</key><string>io.github.angelydapeely56.mystify.open</string>
<key>CFBundleURLSchemes</key><array><string>mystify</string></array>
</dict></array>
<key>NSLocalNetworkUsageDescription</key><string>Mystify looks for Cast, Sonos and DLNA speakers on your network.</string>
<key>NSBonjourServices</key><array><string>_googlecast._tcp</string></array>
</dict></plist>
PLIST
plutil -lint "$app/Contents/Info.plist"

identity=${MYSTIFY_SIGN_IDENTITY:-}
profile=${MYSTIFY_NOTARY_PROFILE:-}
if [[ -n "$identity" || -n "$profile" ]]; then
    [[ "$identity" == "Developer ID Application: "* && -n "$profile" ]] || {
        echo "Set both Developer ID Application identity and notarytool profile" >&2
        exit 2
    }
    signing=(--sign "$identity" --timestamp --options runtime)
else
    echo "Ad hoc test build only. No Gatekeeper distribution verification." >&2
    signing=(--sign -)
fi

# Sign nested code before signing the containing bundle.
widget="$app/Contents/PlugIns/MystifyWidget.appex"
build_widget() {
    mkdir -p "$app/Contents/PlugIns"
    bash "$root/packaging/macos/widget/build.sh" "$widget"
    plutil -lint "$widget/Contents/Info.plist"
    if [[ -n "$profile" ]]; then
        cp "${MYSTIFY_APP_PROFILE:?Missing host provisioning profile}" "$app/Contents/embedded.provisionprofile"
        cp "${MYSTIFY_WIDGET_PROFILE:?Missing widget provisioning profile}" "$widget/Contents/embedded.provisionprofile"
    fi
    plutil -lint "$root/packaging/macos/Mystify.entitlements" "$root/packaging/macos/widget/MystifyWidget.entitlements"
    codesign --force "${signing[@]}" --entitlements "$root/packaging/macos/widget/MystifyWidget.entitlements" "$widget"
}
build_widget
codesign --force "${signing[@]}" --entitlements "$root/packaging/macos/Mystify.entitlements" "$app"
codesign --verify --deep --strict --verbose=2 "$app"

base="$out/Mystify-$version-macos-$archs"
stage=$(mktemp -d)
if [[ -n "$profile" ]]; then
    ditto -c -k --keepParent "$app" "$stage/submit.zip"
    xcrun notarytool submit "$stage/submit.zip" --keychain-profile "$profile" --wait
    xcrun stapler staple "$app"
    xcrun stapler validate "$app"
    spctl --assess --type execute --verbose=4 "$app"
fi
ditto -c -k --keepParent "$app" "$base.zip"
mkdir "$stage/image"
ditto "$app" "$stage/image/Mystify.app"
ln -s /Applications "$stage/image/Applications"
hdiutil create -volname Mystify -srcfolder "$stage/image" -format UDZO "$base.dmg"
if [[ -n "$profile" ]]; then
    codesign --sign "$identity" --timestamp "$base.dmg"
    xcrun notarytool submit "$base.dmg" --keychain-profile "$profile" --wait
    xcrun stapler staple "$base.dmg"
    xcrun stapler validate "$base.dmg"
    spctl --assess --type open --context context:primary-signature --verbose=4 "$base.dmg"
fi
hdiutil verify "$base.dmg"
(cd "$out" && shasum -a 256 ./*.zip ./*.dmg | tee SHA256SUMS.txt)
