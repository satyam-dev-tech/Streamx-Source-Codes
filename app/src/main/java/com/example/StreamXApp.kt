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
        try {
            com.lagradost.cloudstream3.CloudStreamApp.context = applicationContext
        } catch (_: Throwable) {
        }

        installCrashLogger()

        try {
            StreamXNetwork.init(this)
        } catch (t: Throwable) {
            android.util.Log.e("StreamXApp", "Network cache init failed; falling back to uncached clients", t)
        }

        database = StreamXDatabase.getInstance(this)
        preferences = StreamXPreferences(this)
        extensionManager = ExtensionRepositoryManager(
            extensionDao = database.extensionDao(),
            preferences = preferences
        )
        downloadManager = DownloadManager(this, database.downloadDao(), preferences = preferences)
    }

    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val report = buildString {
                    appendLine("Thread: ${thread.name}")
                    appendLine("Time: ${System.currentTimeMillis()}")
                    appendLine(android.util.Log.getStackTraceString(throwable))
                }
                File(filesDir, CRASH_LOG_FILE).writeText(report.take(12_000))
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun consumeLastCrashLog(): String? {
        return try {
            val file = File(filesDir, CRASH_LOG_FILE)
            if (file.exists() && file.length() > 0L) {
                val text = file.readText()
                file.delete()
                text
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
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

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND || level >= TRIM_MEMORY_RUNNING_LOW) {
            runCatching {
                coil.Coil.imageLoader(this).memoryCache?.trimMemory(level)
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching {
            coil.Coil.imageLoader(this).memoryCache?.clear()
        }
    }

    companion object {
        private const val CRASH_LOG_FILE = "last_crash.txt"
        lateinit var instance: StreamXApp
            private set
    }
}
