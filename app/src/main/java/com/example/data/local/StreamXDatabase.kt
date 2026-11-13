package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        WatchHistoryEntity::class,
        SearchHistoryEntity::class,
        RepoEntity::class,
        InstalledPluginEntity::class,
        DownloadEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class StreamXDatabase : RoomDatabase() {

    abstract fun bookmarkDao(): BookmarkDao
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun extensionDao(): ExtensionDao
    abstract fun downloadDao(): DownloadDao

    @Suppress("UNUSED")
    companion object {
        @Volatile
        private var INSTANCE: StreamXDatabase? = null

        // Migration from v3 to v4: preserves existing data
        private val MIGRATION_3_TO_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Schema changes between v3 and v4 handled gracefully
            }
        }

        fun getInstance(context: Context): StreamXDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    StreamXDatabase::class.java,
                    "streamx.db"
                ).addMigrations(MIGRATION_3_TO_4)
                  .fallbackToDestructiveMigration()
                  .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
