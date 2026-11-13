package com.example

import android.app.Application
import com.example.data.local.StreamXDatabase
import com.example.data.local.StreamXPreferences
import com.example.download.DownloadManager
import com.example.extension.ExtensionRepositoryManager

class StreamXApp : Application() {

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

        database = StreamXDatabase.getInstance(this)
        preferences = StreamXPreferences(this)
        extensionManager = ExtensionRepositoryManager(
            extensionDao = database.extensionDao(),
            preferences = preferences
        )
        downloadManager = DownloadManager(this, database.downloadDao())
    }

    companion object {
        lateinit var instance: StreamXApp
            private set
    }
}
