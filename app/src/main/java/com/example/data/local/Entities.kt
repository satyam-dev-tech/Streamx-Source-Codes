package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val posterUrl: String,
    val type: String,
    val rating: Double,
    val releaseYear: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "watch_history")
data class WatchHistoryEntity(
    @PrimaryKey val mediaId: String,
    val episodeId: String,
    val title: String,
    val episodeTitle: String,
    val posterUrl: String,
    val positionMs: Long,
    val durationMs: Long,
    val percentage: Float,
    val lastWatchedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val searchedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "extension_repos")
data class RepoEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val description: String,
    val isEnabled: Boolean = true,
    val isOfficial: Boolean = true,
    val pluginCount: Int = 0,
    val version: String = "1",
    val lastChecked: Long = System.currentTimeMillis(),
    val manifestJson: String? = null
)

@Entity(tableName = "installed_plugins")
data class InstalledPluginEntity(
    @PrimaryKey val id: String,
    val repoId: String,
    val name: String,
    val version: String,
    val description: String,
    val author: String,
    val iconUrl: String,
    val supportedTypes: String, // comma separated ContentType names
    val isEnabled: Boolean = true,
    val language: String = "",
    val compatibilityStatus: String = "UNSUPPORTED",
    val pluginUrl: String = "",
    /** Raw JSON of the plugin manifest entry; used to rebuild the executable provider on restart. */
    val rawManifest: String? = null,
    /** Provider lifecycle state name (ProviderState). */
    val providerState: String = "INSTALLED",
    /** Human readable reason when the provider is not registered. */
    val lastError: String? = null,
    val healthCheckedAt: Long = 0L,
    val isSearchable: Boolean = false
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val mediaId: String,
    val episodeId: String,
    val title: String,
    val subTitle: String,
    val posterUrl: String,
    val streamUrl: String,
    val progress: Float,
    val status: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val localFilePath: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)
