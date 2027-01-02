#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-/opt/android-sdk}"
NDK_VER="${ANDROID_NDK_VERSION:-27.3.13750724}"
NDK="${ANDROID_NDK_HOME:-$SDK/ndk/$NDK_VER}"
API="${ANDROID_API_LEVEL:-26}"
PROFILE="${1:-release}"

if [ ! -d "$NDK" ]; then
  echo "ERROR: Android NDK not found at $NDK" >&2
  exit 1
fi

TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CC_aarch64_linux_android="$TOOLCHAIN/aarch64-linux-android${API}-clang"
export CXX_aarch64_linux_android="$TOOLCHAIN/aarch64-linux-android${API}-clang++"
export AR_aarch64_linux_android="$TOOLCHAIN/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN/aarch64-linux-android${API}-clang"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_AR="$TOOLCHAIN/llvm-ar"
if [ -z "${LIBCLANG_PATH:-}" ] && [ -d /usr/lib/llvm-18/lib ]; then
  export LIBCLANG_PATH=/usr/lib/llvm-18/lib
fi
export BINDGEN_EXTRA_CLANG_ARGS="--target=aarch64-linux-android${API} --sysroot=$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot"

# Ensure 16 KB ELF page alignment for Android 15+ devices.
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"

cd "$ROOT"
if [ "$PROFILE" = "release" ]; then
  cargo build --lib -p mystify --target aarch64-linux-android --release
  SO_SRC="$ROOT/target/aarch64-linux-android/release/libmystify.so"
  GRADLE_TASK="assembleRelease"
  APK_SRC="$ROOT/android/app/build/outputs/apk/release/app-release.apk"
else
  cargo build --lib -p mystify --target aarch64-linux-android
  SO_SRC="$ROOT/target/aarch64-linux-android/debug/libmystify.so"
  GRADLE_TASK="assembleDebug"
  APK_SRC="$ROOT/android/app/build/outputs/apk/debug/app-debug.apk"
fi

JNI_DIR="$ROOT/android/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$JNI_DIR"
cp -f "$SO_SRC" "$JNI_DIR/libmystify.so"

# Include libc++_shared.so if dynamically linked by any dependency (e.g. oboe/c++).
if "$TOOLCHAIN/llvm-readelf" -d "$JNI_DIR/libmystify.so" 2>/dev/null | grep -q "libc++_shared.so"; then
  LIBCXX="$(find "$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android" -name 'libc++_shared.so' | head -n1)"
  if [ -n "$LIBCXX" ]; then
    cp -f "$LIBCXX" "$JNI_DIR/libc++_shared.so"
  fi
fi

cd "$ROOT/android"
gradle "$GRADLE_TASK" --no-daemon

mkdir -p "$ROOT/dist/android"
OUT_APK="$ROOT/dist/android/Mystify-0.10.8-arm64-v8a-${PROFILE}.apk"
cp -f "$APK_SRC" "$OUT_APK"
echo "Built APK: $OUT_APK"
ls -lh "$OUT_APK"
