#!/bin/bash
# Builds the unsigned macOS WidgetKit extension bundle (.appex) at the path given as $1.
# Signing, provisioning profile embedding, and placement in Mystify.app/Contents/PlugIns/
# are performed by scripts/package-macos.sh.
#
#   packaging/macos/widget/build.sh dist/macos/Mystify.app/Contents/PlugIns/MystifyWidget.appex
#   ARCHS="arm64 x86_64" packaging/macos/widget/build.sh /path/to/MystifyWidget.appex
set -euo pipefail
[ $# -eq 1 ] || { echo "usage: $0 <output.appex>" >&2; exit 2; }
if [ "$(uname -s)" != "Darwin" ]; then
    echo "error: MystifyWidget.appex must be built on macOS with Xcode Command Line Tools" >&2
    exit 1
fi

out_appex="$1"
case "$out_appex" in
    *MystifyWidget.appex) ;;
    *) echo "error: output path must end in MystifyWidget.appex" >&2; exit 2 ;;
esac
if [ -e "$out_appex" ]; then
    echo "error: output path already exists: $out_appex" >&2
    exit 1
fi
script_dir=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$script_dir/../../.." && pwd)
version=$(sed -n 's/^version = "\(.*\)"$/\1/p' "$root/Cargo.toml" | head -1)
sdk_path=$(xcrun --show-sdk-path --sdk macosx)
archs=${ARCHS:-"arm64 x86_64"}

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

bins=()
for arch in $archs; do
    bin="$tmp/MystifyWidget-$arch"
    xcrun swiftc \
        -module-name MystifyWidget \
        -sdk "$sdk_path" \
        -target "${arch}-apple-macos12.0" \
        -application-extension \
        -O \
        -parse-as-library \
        -emit-executable \
        -framework SwiftUI \
        -framework WidgetKit \
        -o "$bin" \
        "$script_dir/MystifyWidget.swift"
    bins+=("$bin")
done

mkdir -p "$out_appex/Contents/MacOS"
lipo -create "${bins[@]}" -output "$out_appex/Contents/MacOS/MystifyWidget"
chmod 755 "$out_appex/Contents/MacOS/MystifyWidget"

sed "s/__VERSION__/$version/g" "$script_dir/Info.plist" > "$out_appex/Contents/Info.plist"
plutil -lint "$out_appex/Contents/Info.plist"
