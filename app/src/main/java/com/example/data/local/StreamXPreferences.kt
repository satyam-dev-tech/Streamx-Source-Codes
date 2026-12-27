package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "streamx_settings")

enum class AudioPreference(val label: String, val description: String) {
    AUTOMATIC("Automatic (Recommended)", "Auto-select 4K / highest quality with compatible AAC stereo sound"),
    PREFER_4K_AAC("Prefer 4K + AAC Stereo", "Prioritize 4K (2160p) video paired with AAC stereo audio"),
    HIGHEST_QUALITY("Highest Video Quality", "Always pick maximum resolution first (4K > 1080p > 720p)"),
    BEST_COMPATIBLE_AUDIO("Best Compatible Audio", "Auto-select highest quality with supported sound"),
    PREFER_STEREO("Prefer Stereo Audio", "Prioritize 2.0 channel audio tracks for mobile speakers")
}

class StreamXPreferences(private val context: Context) {

    companion object {
        val KEY_SUBTITLE_LANG = stringPreferencesKey("sub_lang")
        val KEY_PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val KEY_AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val KEY_PREFERRED_QUALITY = stringPreferencesKey("preferred_quality")
        val KEY_CELLULAR_DOWNLOADS = booleanPreferencesKey("cellular_downloads")
        val KEY_RESIZE_MODE = stringPreferencesKey("resize_mode")
        val KEY_AUTO_INSTALL_EXTENSIONS = booleanPreferencesKey("auto_install_extensions_v2")
        val KEY_AUDIO_PREFERENCE = stringPreferencesKey("audio_preference")
        val KEY_DOWNLOAD_THREADS = intPreferencesKey("download_threads")
        val KEY_HIGH_REFRESH_RATE = booleanPreferencesKey("high_refresh_rate")
        val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
    }

    val subtitleLanguage: Flow<String> = context.dataStore.data.map { it[KEY_SUBTITLE_LANG] ?: "English" }
    val playbackSpeed: Flow<Float> = context.dataStore.data.map { it[KEY_PLAYBACK_SPEED] ?: 1.0f }
    val autoPlayNext: Flow<Boolean> = context.dataStore.data.map { it[KEY_AUTO_PLAY_NEXT] ?: true }
    val preferredQuality: Flow<String> = context.dataStore.data.map { it[KEY_PREFERRED_QUALITY] ?: "1080p" }
    val cellularDownloads: Flow<Boolean> = context.dataStore.data.map { it[KEY_CELLULAR_DOWNLOADS] ?: false }
    val resizeMode: Flow<String> = context.dataStore.data.map { it[KEY_RESIZE_MODE] ?: "FIT" }
    val autoInstallExtensions: Flow<Boolean> =
        context.dataStore.data.map { it[KEY_AUTO_INSTALL_EXTENSIONS] ?: false }
    val audioPreference: Flow<String> =
        context.dataStore.data.map { it[KEY_AUDIO_PREFERENCE] ?: AudioPreference.AUTOMATIC.name }
    val downloadThreads: Flow<Int> =
        context.dataStore.data.map { (it[KEY_DOWNLOAD_THREADS] ?: 6).coerceIn(1, 8) }
    val highRefreshRate: Flow<Boolean> =
        context.dataStore.data.map { it[KEY_HIGH_REFRESH_RATE] ?: true }
    val hapticsEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[KEY_HAPTICS_ENABLED] ?: true }

    suspend fun setSubtitleLanguage(lang: String) {
        context.dataStore.edit { it[KEY_SUBTITLE_LANG] = lang }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.dataStore.edit { it[KEY_PLAYBACK_SPEED] = speed }
    }

    suspend fun setAutoPlayNext(auto: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_PLAY_NEXT] = auto }
    }

    suspend fun setPreferredQuality(quality: String) {
        context.dataStore.edit { it[KEY_PREFERRED_QUALITY] = quality }
    }

    suspend fun setCellularDownloads(allowed: Boolean) {
        context.dataStore.edit { it[KEY_CELLULAR_DOWNLOADS] = allowed }
    }

    suspend fun setResizeMode(mode: String) {
        context.dataStore.edit { it[KEY_RESIZE_MODE] = mode }
    }

    suspend fun setAutoInstallExtensions(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_INSTALL_EXTENSIONS] = enabled }
    }

    suspend fun setAudioPreference(pref: String) {
        context.dataStore.edit { it[KEY_AUDIO_PREFERENCE] = pref }
    }

    suspend fun setDownloadThreads(threads: Int) {
        context.dataStore.edit { it[KEY_DOWNLOAD_THREADS] = threads.coerceIn(1, 8) }
    }

    suspend fun setHighRefreshRate(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HIGH_REFRESH_RATE] = enabled }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HAPTICS_ENABLED] = enabled }
    }
}
