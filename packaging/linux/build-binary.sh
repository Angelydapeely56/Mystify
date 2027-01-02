#!/usr/bin/env bash
# Builds a portable Linux binary tarball of Mystify from the current checkout.
#
#   ./packaging/linux/build-binary.sh
#
# The result lands in dist/linux/ as Mystify-<version>-linux-<arch>.tar.gz
# with a SHA256SUMS.txt beside it. It needs a Rust 1.90+ toolchain, a C
# compiler, pkg-config, and the audio/SSL/D-Bus/windowing development
# libraries listed in README.md. It does not need Vulkan: Mystify falls back
# to CPU rendering when Vulkan is unavailable.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
version=$(sed -n 's/^version = "\(.*\)"$/\1/p' "$root/Cargo.toml" | head -1)
arch="${ARCH:-$(uname -m)}"

command -v cargo >/dev/null || { echo "cargo not found; install Rust 1.90+" >&2; exit 1; }
[ -n "$version" ] || { echo "could not read version from Cargo.toml" >&2; exit 1; }

(cd "$root" && cargo build --locked --release -p mystify)

stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT

install -m755 "$root/target/release/Mystify" "$stage/Mystify"
install -m644 "$root/packaging/linux/mystify.desktop" "$stage/mystify.desktop"
install -m644 "$root/packaging/linux/INSTALL.txt" "$stage/INSTALL.txt"
install -m644 "$root/assets/logo-256.png" "$stage/mystify.png"
install -m644 "$root/LICENSE" "$stage/LICENSE"
install -m644 "$root/THIRD_PARTY_LICENSES.md" "$stage/THIRD_PARTY_LICENSES.md"

out="$root/dist/linux"
mkdir -p "$out"
tarball="$out/Mystify-$version-linux-$arch.tar.gz"
tar -czf "$tarball" -C "$stage" \
  Mystify mystify.desktop mystify.png INSTALL.txt LICENSE THIRD_PARTY_LICENSES.md
(cd "$out" && sha256sum "$(basename "$tarball")" > SHA256SUMS.txt)

echo "Linux binary written to $out/"
ls -l "$tarball" "$out/SHA256SUMS.txt"
