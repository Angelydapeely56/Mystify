plugins {
    id("com.android.application")
}

android {
    namespace = "com.mystify.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mystify.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.10.3"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("src/main/jniLibs")
        }
    }
}
