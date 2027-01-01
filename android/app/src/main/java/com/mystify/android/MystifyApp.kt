package com.mystify.android

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.mystify.android.data.DefaultAppContainer
import com.mystify.android.domain.AppContainer

class MystifyApp : Application(), ImageLoaderFactory {
    val container: AppContainer by lazy {
        DefaultAppContainer(applicationContext)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_art"))
                    .maxSizeBytes(50L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .respectCacheHeaders(false)
            .build()
    }
}
