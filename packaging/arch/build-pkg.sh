#!/usr/bin/env bash
# Builds an Arch Linux package of Mystify from the current checkout.
#
#   ./packaging/arch/build-pkg.sh
#
# The result lands in dist/arch/. Needs makepkg (base-devel), a Rust 1.90+
# toolchain, and the libraries listed in the PKGBUILD's depends.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
pkgbuild="$root/packaging/arch/PKGBUILD"
version=$(sed -n 's/^version = "\(.*\)"$/\1/p' "$root/Cargo.toml" | head -1)

command -v makepkg >/dev/null || { echo "makepkg not found; install base-devel" >&2; exit 1; }
command -v cargo >/dev/null || { echo "cargo not found; install Rust 1.90+" >&2; exit 1; }
[ -n "$version" ] || { echo "could not read version from Cargo.toml" >&2; exit 1; }

pkgver=$(sed -n 's/^pkgver=\(.*\)$/\1/p' "$pkgbuild" | head -1)
if [ "$pkgver" != "$version" ]; then
  echo "PKGBUILD pkgver ($pkgver) does not match Cargo.toml ($version)" >&2
  exit 1
fi

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# Pack tracked plus untracked, minus ignored files, as Mystify-<version>/ like
# the GitHub tag tarball. dist/ and target/ are ignored.
tarball="$work/mystify-$version.tar.gz"
(cd "$root" && git ls-files -z --cached --others --exclude-standard \
  | tar --null -T - --transform "s,^,Mystify-$version/," -czf "$tarball")
cp "$pkgbuild" "$work/PKGBUILD"

mkdir -p "$root/dist/arch"
# --nodeps because Rust may come from rustup rather than the Arch packages.
(cd "$work" && PKGDEST="$root/dist/arch" makepkg --nodeps --noconfirm --force --cleanbuild --clean)

echo "Arch package written to $root/dist/arch/"
ls -l "$root/dist/arch/"*.pkg.tar.*
