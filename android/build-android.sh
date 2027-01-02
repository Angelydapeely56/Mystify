#!/bin/bash
set -euo pipefail

APP_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# Locate Mystify Rust workspace: explicit $MYSTIFY_ROOT, parent dir (if placed at Mystify/android), or sibling ../Mystify.
if [[ -n "${MYSTIFY_ROOT:-}" ]]; then
    RUST_ROOT="$MYSTIFY_ROOT"
elif [[ -f "$APP_ROOT/../Cargo.toml" && -d "$APP_ROOT/../crates/mystify-android" ]]; then
    RUST_ROOT="$(cd "$APP_ROOT/.." && pwd)"
elif [[ -f "$APP_ROOT/../Mystify/Cargo.toml" ]]; then
    RUST_ROOT="$(cd "$APP_ROOT/../Mystify" && pwd)"
else
    echo "ERROR: Could not locate Mystify Rust workspace. Set MYSTIFY_ROOT=/path/to/Mystify" >&2
    exit 1
fi

# Detect ANDROID_HOME / ANDROID_SDK_ROOT.
if [[ -z "${ANDROID_HOME:-}" ]]; then
    if [[ -n "${ANDROID_SDK_ROOT:-}" ]]; then
        export ANDROID_HOME="$ANDROID_SDK_ROOT"
    elif [[ -d "$HOME/Library/Android/sdk" ]]; then
        export ANDROID_HOME="$HOME/Library/Android/sdk"
    elif [[ -d "$HOME/Android/Sdk" ]]; then
        export ANDROID_HOME="$HOME/Android/Sdk"
    else
        echo "ERROR: ANDROID_HOME is not set and no default Android SDK directory was found." >&2
        exit 1
    fi
fi

# Detect latest installed NDK if ANDROID_NDK_HOME is unset.
if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
    NDK_CANDIDATE="$(ls -d "$ANDROID_HOME"/ndk/* 2>/dev/null | sort -V | tail -n 1 || true)"
    if [[ -z "$NDK_CANDIDATE" ]]; then
        echo "ERROR: ANDROID_NDK_HOME is not set and no NDK was found under $ANDROID_HOME/ndk/" >&2
        exit 1
    fi
    export ANDROID_NDK_HOME="$NDK_CANDIDATE"
fi

# Optional local toolchain fallback for machines without global JAVA_HOME.
if [[ -z "${JAVA_HOME:-}" && -d "$APP_ROOT/../android-toolchain" ]]; then
    JDK_CANDIDATE="$(ls -d "$APP_ROOT"/../android-toolchain/jdk-17*/Contents/Home 2>/dev/null | head -n 1 || true)"
    if [[ -z "$JDK_CANDIDATE" ]]; then
        JDK_CANDIDATE="$(ls -d "$APP_ROOT"/../android-toolchain/jdk-17* 2>/dev/null | head -n 1 || true)"
    fi
    if [[ -n "$JDK_CANDIDATE" ]]; then
        export JAVA_HOME="$JDK_CANDIDATE"
    fi
fi

if [[ -n "${JAVA_HOME:-}" ]]; then
    export PATH="$JAVA_HOME/bin:$PATH"
fi
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$HOME/.cargo/bin:$PATH"

API_LEVEL="${ANDROID_API_LEVEL:-26}"
BUILD_TYPE="${1:-debug}"

echo "=== Mystify Android Build ==="
echo "RUST_ROOT:        $RUST_ROOT"
echo "ANDROID_HOME:     $ANDROID_HOME"
echo "ANDROID_NDK_HOME: $ANDROID_NDK_HOME"
echo "JAVA_HOME:        ${JAVA_HOME:-<system>}"
echo "API_LEVEL:        $API_LEVEL"
echo "BUILD_TYPE:       $BUILD_TYPE"

echo "=== 1. Building Rust library (arm64-v8a) ==="
(
    cd "$RUST_ROOT"
    cargo ndk -t arm64-v8a --platform "$API_LEVEL" -o "$APP_ROOT/app/src/main/jniLibs" build --release -p mystify-android
)
ls -lh "$APP_ROOT/app/src/main/jniLibs/arm64-v8a/libmystify_android.so"

echo "=== 2. Building Android APK ==="
(
    cd "$APP_ROOT"
    GRADLE_CMD="./gradlew"
    if [[ ! -x "$GRADLE_CMD" ]]; then
        GRADLE_CMD="gradle"
    fi
    if [[ "$BUILD_TYPE" == "release" ]]; then
        "$GRADLE_CMD" assembleRelease --no-daemon
    else
        "$GRADLE_CMD" assembleDebug --no-daemon
    fi
)

echo "=== DONE ==="
ls -lh "$APP_ROOT/app/build/outputs/apk/$BUILD_TYPE/"*.apk
