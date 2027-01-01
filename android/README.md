# Mystify for Android

This folder contains the NativeActivity-based Android application wrapper.

The native Rust library is built for `arm64-v8a` with cargo-ndk and staged in
`app/src/main/jniLibs/arm64-v8a/libMystify.so` by the Android APK workflow.
The resulting debug APK is uploaded as the `mystify-android-arm64-debug`
GitHub Actions artifact.

The current wrapper targets phones and tablets and uses Android's built-in
NativeActivity. The Rust app still needs additional Android-specific work
before it is ready for everyday use.
