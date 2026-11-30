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
        edit.commit()
    }
}
