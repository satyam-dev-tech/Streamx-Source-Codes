package com.lagradost.cloudstream3.utils

import android.content.Context
import com.lagradost.cloudstream3.CloudStreamApp

internal data class ResumeVisibility(
    val clearedAt: Long = 0L,
    val dismissedAt: Map<Int, Long> = emptyMap(),
) {
    fun includes(id: Int, playbackGeneration: Long): Boolean =
        playbackGeneration >= maxOf(clearedAt, dismissedAt[id] ?: 0L)
}

/** Only controls shelf visibility. Playback progress and resume records live separately. */
internal object ContinueWatchingVisibility {
    private val lock = Any()
    private fun preferences() = CloudStreamApp.context?.applicationContext
        ?.getSharedPreferences("streamx_continue_visibility", Context.MODE_PRIVATE)

    fun playbackGeneration(): Long =
        preferences()?.getLong("${DataStoreHelper.currentAccount}/generation", 0L) ?: 0L

    fun snapshot(account: String): ResumeVisibility {
        val saved = preferences()?.all.orEmpty()
        val prefix = "$account/items/"
        return ResumeVisibility(
            clearedAt = saved["$account/all"] as? Long ?: 0L,
            dismissedAt = saved.entries.mapNotNull { (key, value) ->
                if (!key.startsWith(prefix) || value !is Long) return@mapNotNull null
                key.removePrefix(prefix).toIntOrNull()?.let { it to value }
            }.toMap(),
        )
    }

    fun <T> serialized(action: () -> T): T = synchronized(lock, action)

    fun isResumable(account: String, id: Int, generation: Long): Boolean {
        val prefs = preferences() ?: return true
        return generation >= maxOf(prefs.getLong("$account/all", 0L), prefs.getLong("$account/items/$id", 0L))
    }

    fun recordHistory(account: String, id: Int, generation: Long) {
        val prefs = preferences() ?: return
        if (generation < prefs.getLong("$account/historyCleared", 0L)) return
        val key = "$account/history/$id"
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(key, 0L) !in 0L..30_000L) prefs.edit().putLong(key, now).apply()
    }

    fun history(account: String): Map<Int, Long> {
        val saved = preferences()?.all.orEmpty()
        val prefix = "$account/history/"
        val entries = saved.entries.mapNotNull { (key, value) ->
            if (!key.startsWith(prefix) || value !is Long) null
            else key.removePrefix(prefix).toIntOrNull()?.let { it to value }
        }.toMap()
        if (saved.containsKey("$account/historyCleared")) return entries
        // Before the first clear, titles from older builds can also be recovered from resume records.
        val legacy = DataStoreHelper.getAllResumeStateIds(account).orEmpty().mapNotNull { id ->
            DataStoreHelper.getLastWatched(id, account)?.let { id to it.updateTime }
        }.toMap()
        return legacy + entries
    }

    fun clearHistory(account: String): Boolean = serialized {
        val prefs = preferences() ?: return@serialized false
        val key = "$account/generation"
        val generation = prefs.getLong(key, 0L) + 1L
        val edit = prefs.edit().putLong(key, generation).putLong("$account/historyCleared", generation)
        prefs.all.keys.filter { it.startsWith("$account/history/") }.forEach(edit::remove)
        edit.commit()
    }

    fun undoDismiss(account: String, parentId: Int): Boolean = serialized {
        val prefs = preferences() ?: return@serialized false
        prefs.edit().remove("$account/items/$parentId").commit()
    }

    fun dismiss(account: String, parentId: Int?): Boolean = synchronized(lock) {
        val prefs = preferences() ?: return false
        val key = "$account/generation"
        val generation = prefs.getLong(key, 0L) + 1L
        val edit = prefs.edit().putLong(key, generation)
        val prefix = "$account/items/"
        if (parentId == null) {
            edit.putLong("$account/all", generation)
            prefs.all.keys.filter { it.startsWith(prefix) }.forEach(edit::remove)
        } else {
            edit.putLong("$prefix$parentId", generation)
        }
        if (!edit.commit()) return false
        if (parentId != null) return true
        val ids = DataStoreHelper.getAllResumeStateIds(account).orEmpty()
        ids.forEach { id ->
            val resume = DataStoreHelper.getLastWatched(id, account) ?: return@forEach
            if (resume.playbackGeneration < generation) {
                DataStoreHelper.clearViewPos(account, resume.episodeId)
            }
        }
        true
    }
}
