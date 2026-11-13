package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun getAllBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE mediaId = :mediaId)")
    fun isBookmarked(mediaId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE mediaId = :mediaId")
    suspend fun deleteBookmark(mediaId: String)
}

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY lastWatchedAt DESC")
    fun getAllHistory(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getHistoryForMedia(mediaId: String): WatchHistoryEntity?

    @Query("SELECT * FROM watch_history WHERE mediaId = :mediaId LIMIT 1")
    fun observeHistoryForMedia(mediaId: String): Flow<WatchHistoryEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(entity: WatchHistoryEntity)

    @Query("DELETE FROM watch_history WHERE mediaId = :mediaId")
    suspend fun deleteHistory(mediaId: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAllHistory()
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 20")
    fun getRecentSearches(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearch(search: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun deleteSearch(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAllSearches()
}

@Dao
interface ExtensionDao {
    @Query("SELECT * FROM extension_repos")
    fun getAllRepos(): Flow<List<RepoEntity>>

    @Query("SELECT * FROM extension_repos WHERE id = :id LIMIT 1")
    suspend fun getRepoById(id: String): RepoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRepo(repo: RepoEntity)

    @Query("DELETE FROM extension_repos WHERE id = :id")
    suspend fun deleteRepo(id: String)

    @Query("UPDATE extension_repos SET isEnabled = :isEnabled WHERE id = :id")
    suspend fun setRepoEnabled(id: String, isEnabled: Boolean)

    @Query("UPDATE installed_plugins SET isEnabled = :isEnabled WHERE repoId = :repoId")
    suspend fun setPluginsEnabledForRepo(repoId: String, isEnabled: Boolean)

    @Query("SELECT * FROM installed_plugins")
    fun getAllPlugins(): Flow<List<InstalledPluginEntity>>

    @Query("SELECT * FROM installed_plugins WHERE repoId = :repoId")
    fun getPluginsForRepo(repoId: String): Flow<List<InstalledPluginEntity>>

    @Query("SELECT * FROM installed_plugins WHERE id = :id LIMIT 1")
    suspend fun getPluginById(id: String): InstalledPluginEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlugin(plugin: InstalledPluginEntity)

    @Query("UPDATE installed_plugins SET isEnabled = :isEnabled WHERE id = :id")
    suspend fun setPluginEnabled(id: String, isEnabled: Boolean)

    @Query(
        "UPDATE installed_plugins SET providerState = :state, lastError = :lastError, " +
            "isSearchable = :isSearchable, healthCheckedAt = :checkedAt WHERE id = :id"
    )
    suspend fun setProviderStatus(
        id: String,
        state: String,
        lastError: String?,
        isSearchable: Boolean,
        checkedAt: Long
    )

    @Query("SELECT * FROM installed_plugins WHERE repoId = :repoId AND isEnabled = 1")
    suspend fun getEnabledPluginsForRepo(repoId: String): List<InstalledPluginEntity>

    @Query("DELETE FROM installed_plugins WHERE id = :id")
    suspend fun deletePlugin(id: String)

    @Query("DELETE FROM installed_plugins WHERE repoId = :repoId")
    suspend fun deletePluginsForRepo(repoId: String)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY timestamp DESC")
    fun getAllDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getDownloadById(id: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(download: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteDownload(id: String)
}
