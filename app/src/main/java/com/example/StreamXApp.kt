package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.StreamXDatabase
import com.example.data.local.StreamXPreferences
import com.example.download.DownloadManager
import com.example.extension.ExtensionRepositoryManager
import com.example.network.StreamXNetwork
import java.io.File

class StreamXApp : Application(), ImageLoaderFactory {

    lateinit var database: StreamXDatabase
        private set

    lateinit var preferences: StreamXPreferences
        private set

    lateinit var extensionManager: ExtensionRepositoryManager
        private set

    lateinit var downloadManager: DownloadManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this

        StreamXNetwork.init(this)

        database = StreamXDatabase.getInstance(this)
        preferences = StreamXPreferences(this)
        extensionManager = ExtensionRepositoryManager(
            extensionDao = database.extensionDao(),
            preferences = preferences
        )
        downloadManager = DownloadManager(this, database.downloadDao(), preferences = preferences)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { StreamXNetwork.imageClient }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .strongReferencesEnabled(true)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "streamx_images"))
                    .maxSizeBytes(120L * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .crossfade(180)
            .respectCacheHeaders(false)
            .build()
    }

    companion object {
        lateinit var instance: StreamXApp
            private set
    }
}
