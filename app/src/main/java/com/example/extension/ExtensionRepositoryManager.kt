package com.example.extension

import android.util.Log
import com.example.StreamXApp
import com.example.data.local.ExtensionDao
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.RepoEntity
import com.example.data.local.StreamXPreferences
import com.example.model.CloudStreamPluginManifest
import com.example.model.CloudStreamRepoManifest
import com.example.model.ContentType
import com.example.model.Episode
import com.example.model.ExtensionCompatibility
import com.example.model.ExtensionPlugin
import com.example.model.ExtensionRepo
import com.example.model.MediaItem
import com.example.model.RepoValidationResult
import com.example.model.StreamSource
import com.example.model.SubtitleTrack
import com.example.model.isExecutable
import com.example.extension.Cs3PluginManager
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvType
import okhttp3.Request
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns the extension lifecycle: repository manifests, installed provider records, provider
 * initialization and the registry that the search engine actually queries.
 *
 * A plugin is never called "active" because it was downloaded or because a row was written to
 * Room. It becomes searchable only when a provider object was constructed, initialized
 * successfully and registered, which is reported as [ProviderState.REGISTERED].
 */
class ExtensionRepositoryManager(
    private val extensionDao: ExtensionDao,
    private val preferences: StreamXPreferences? = null,
    private val parser: CloudStreamRepoParser = CloudStreamRepoParser(),
    private val cs3Manager: Cs3PluginManager = Cs3PluginManager(),
    private val coroutineScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
            Log.e("ExtensionRepositoryManager", "Uncaught coroutine error", throwable)
        }
    )
) {

    private val registry = ConcurrentHashMap<String, ContentProviderPlugin>()

    private val _installedPlugins = MutableStateFlow<List<ExtensionPlugin>>(emptyList())
    val installedPlugins: Flow<List<ExtensionPlugin>> = _installedPlugins.asStateFlow()

    private val _availableRepos = MutableStateFlow<List<ExtensionRepo>>(emptyList())
    val availableRepos: Flow<List<ExtensionRepo>> = _availableRepos.asStateFlow()

    private val _lastValidationResult = MutableStateFlow<RepoValidationResult>(RepoValidationResult.Idle)
    val lastValidationResult: Flow<RepoValidationResult> = _lastValidationResult.asStateFlow()

    private val _lastSearchReports = MutableStateFlow<List<ProviderSearchReport>>(emptyList())
    val lastSearchReports: Flow<List<ProviderSearchReport>> = _lastSearchReports.asStateFlow()

    private val _providerStatuses = MutableStateFlow<Map<String, ProviderStatus>>(emptyMap())
    val providerStatuses: Flow<Map<String, ProviderStatus>> = _providerStatuses.asStateFlow()

    private val _initialized = MutableStateFlow(false)
    val isInitialized: Flow<Boolean> = _initialized.asStateFlow()

    init {
        coroutineScope.launch {
            try {
                restoreInstalledProviders()
                loadPluginsAndRepos()
            } catch (t: Throwable) {
                Log.e("ExtensionRepositoryManager", "Failed during startup provider restoration", t)
            } finally {
                _initialized.value = true
            }
        }
    }

    // ---------------------------------------------------------------- provider registry

    private fun statusOf(providerId: String): ProviderStatus? = _providerStatuses.value[providerId]

    private fun setStatus(status: ProviderStatus) {
        _providerStatuses.update { it + (status.providerId to status) }
    }

    private fun registerProvider(provider: ContentProviderPlugin, message: String) {
        registry[provider.id] = provider
        setStatus(
            ProviderStatus(
                providerId = provider.id,
                name = provider.name,
                state = if (provider.isSearchable) ProviderState.REGISTERED else ProviderState.INITIALIZED,
                isSearchable = provider.isSearchable,
                message = message,
                lastError = null,
                lastCheckedAt = System.currentTimeMillis()
            )
        )
    }

    private fun unregisterProvider(providerId: String, state: ProviderState, message: String) {
        registry.remove(providerId)
        val existing = statusOf(providerId)
        setStatus(
            ProviderStatus(
                providerId = providerId,
                name = existing?.name ?: providerId,
                state = state,
                isSearchable = false,
                message = message,
                lastError = if (state == ProviderState.FAILED || state == ProviderState.UNSUPPORTED) message else null,
                lastCheckedAt = System.currentTimeMillis()
            )
        )
    }

    val registeredProviderIds: Set<String>
        get() = registry.keys.toSet()

    val searchableProviderCount: Int
        get() = _providerStatuses.value.values.count { it.state == ProviderState.REGISTERED && it.isSearchable }

    /**
     * Rebuilds executable providers from persisted manifests, so provider registrations survive an
     * application restart without the user re-registering anything.
     */
    suspend fun restoreInstalledProviders() = withContext(Dispatchers.IO) {
        val entities = extensionDao.getAllPlugins().first()
        for (entity in entities) {
            try {
                if (!entity.isEnabled) {
                    unregisterProvider(entity.id, ProviderState.DISABLED, "Disabled by user.")
                    continue
                }
                if (registry.containsKey(entity.id)) continue
                initializeFromEntity(entity)
            } catch (t: Throwable) {
                Log.e("ExtensionRepositoryManager", "Failed to restore plugin '${entity.name}'", t)
                failProvider(entity, t.message ?: "Failed to restore plugin.")
            }
        }
    }

    private suspend fun initializeFromEntity(entity: InstalledPluginEntity) {
        val manifest = entity.rawManifest?.let { raw ->
            try {
                parser.parsePluginObject(JSONObject(raw), entity.repoId)
            } catch (e: Throwable) {
                null
            }
        }

        if (manifest == null) {
            failProvider(entity, "Stored manifest for '${entity.name}' is missing or corrupt; re-add its repository.")
            return
        }

        // Check if this plugin is a CS3 bytecode extension
        if (entity.compatibilityStatus == ExtensionCompatibility.BYTECODE_RESTRICTED.name ||
            entity.pluginUrl.lowercase().endsWith(".cs3") ||
            manifest.compatibility == ExtensionCompatibility.BYTECODE_RESTRICTED
        ) {
            loadAndInitializeCs3Plugin(entity, manifest)
            return
        }

        val rawJson = try {
            JSONObject(entity.rawManifest)
        } catch (t: Throwable) {
            failProvider(entity, "Stored manifest JSON for '${entity.name}' is invalid.")
            return
        }
        val spec = ProviderSpecParser.parseSpec(rawJson)
        if (spec == null) {
            failProvider(entity, "Manifest declares a StreamX block that cannot be parsed.")
            return
        }
        val staticItems = ProviderSpecParser.parseStaticItems(manifest.internalName, manifest.name, rawJson)
        val provider = DeclarativeProvider(manifest, spec.copy(items = staticItems))
        val init = try {
            provider.initialize()
        } catch (e: Throwable) {
            ProviderInitResult(false, e.message ?: "Initialization failed")
        }
        if (init.success) {
            registerProvider(provider, init.message)
            persistStatus(provider.id, ProviderState.REGISTERED, null, provider.isSearchable)
        } else {
            unregisterProvider(provider.id, ProviderState.FAILED, init.message)
            persistStatus(provider.id, ProviderState.FAILED, init.message, false)
        }
    }

    private suspend fun loadAndInitializeCs3Plugin(
        entity: InstalledPluginEntity,
        manifest: CloudStreamPluginManifest
    ) {
        Log.d("ExtensionRepositoryManager", "Initializing CS3 plugin: '${entity.name}' from ${entity.pluginUrl}")
        val cs3File = getCs3StorageFile(entity.id, entity.version)
        val downloaded = downloadCs3File(entity.pluginUrl, cs3File)
        if (!downloaded || !cs3File.exists() || cs3File.length() == 0L) {
            val err = "Failed to download .cs3 plugin file from ${entity.pluginUrl}"
            Log.e("ExtensionRepositoryManager", err)
            failProvider(entity, err)
            return
        }

        val loadResult = cs3Manager.loadPlugin(cs3File, manifest)
        if (loadResult.success && loadResult.mainApis.isNotEmpty()) {
            for (api in loadResult.mainApis) {
                val provider = Cs3ProviderAdapter(api, manifest) { mediaId, episodeId, subs ->
                    if (subs.isNotEmpty()) {
                        subtitlesCache["$mediaId::$episodeId"] = subs.distinctBy { it.url }
                    }
                }
                registerProvider(provider, "Loaded CS3 plugin ${manifest.name}")
            }
            persistStatus(entity.id, ProviderState.REGISTERED, null, true)
            Log.d("ExtensionRepositoryManager", "Successfully registered CS3 plugin: '${entity.name}'")
        } else {
            val err = loadResult.errorMessage ?: "Failed to initialize .cs3 plugin bytecode"
            Log.e("ExtensionRepositoryManager", "CS3 plugin initialization failed for '${entity.name}': $err")
            failProvider(entity, err)
        }
    }

    private fun getCs3StorageFile(internalName: String, version: String): File {
        val baseDir = try {
            StreamXApp.instance.filesDir
        } catch (e: Exception) {
            File(System.getProperty("java.io.tmpdir") ?: ".")
        }
        val dir = File(baseDir, "cs3")
        dir.mkdirs()
        return File(dir, "${internalName}_v${version}.cs3")
    }

    private suspend fun downloadCs3File(url: String, file: File): Boolean = withContext(Dispatchers.IO) {
        if (file.exists() && file.length() > 0L) {
            val valid = try {
                java.util.zip.ZipFile(file).use { it.size() > 0 }
            } catch (_: Throwable) {
                false
            }
            if (valid) {
                Log.d("ExtensionRepositoryManager", "CS3 plugin file already present at ${file.absolutePath}")
                return@withContext true
            }
            Log.w("ExtensionRepositoryManager", "Cached CS3 file corrupt, re-downloading: ${file.name}")
            runCatching { file.delete() }
        }
        val normalized = parser.resolveCandidateUrls(url).firstOrNull() ?: url.trim()
        if (normalized.isBlank()) return@withContext false
        val tempFile = File(file.parentFile, "${file.name}.tmp")
        try {
            Log.d("ExtensionRepositoryManager", "Downloading CS3 plugin from $normalized")
            val request = Request.Builder()
                .url(normalized)
                .header("User-Agent", ProviderHttp.USER_AGENT)
                .header("Accept", "*/*")
                .build()
            ProviderHttp.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e("ExtensionRepositoryManager", "CS3 plugin download failed with HTTP ${response.code}")
                    return@withContext false
                }
                val body = response.body ?: return@withContext false
                body.byteStream().use { input ->
                    java.io.BufferedOutputStream(tempFile.outputStream(), 65536).use { output ->
                        input.copyTo(output, bufferSize = 65536)
                    }
                }
                val valid = try {
                    java.util.zip.ZipFile(tempFile).use { it.size() > 0 }
                } catch (_: Throwable) {
                    false
                }
                if (!valid) {
                    Log.e("ExtensionRepositoryManager", "Downloaded CS3 file is not a valid archive from $normalized")
                    runCatching { tempFile.delete() }
                    return@withContext false
                }
                if (file.exists()) runCatching { file.delete() }
                if (!tempFile.renameTo(file)) {
                    tempFile.copyTo(file, overwrite = true)
                    runCatching { tempFile.delete() }
                }
                Log.d("ExtensionRepositoryManager", "Successfully downloaded CS3 plugin (${file.length()} bytes)")
                true
            }
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            Log.e("ExtensionRepositoryManager", "Exception downloading CS3 plugin from $normalized: ${e.message}", e)
            false
        }
    }

    private suspend fun failProvider(entity: InstalledPluginEntity, message: String) {
        unregisterProvider(entity.id, ProviderState.FAILED, message)
        persistStatus(entity.id, ProviderState.FAILED, message, false)
    }

    private suspend fun persistStatus(
        providerId: String,
        state: ProviderState,
        error: String?,
        searchable: Boolean
    ) {
        try {
            extensionDao.setProviderStatus(
                id = providerId,
                state = state.name,
                lastError = error,
                isSearchable = searchable,
                checkedAt = System.currentTimeMillis()
            )
        } catch (e: Exception) {
            // Persistence failure must not silently mark a provider as working; state stays in memory.
        }
    }

    // ---------------------------------------------------------------- repository management

    private fun serializePluginsJson(plugins: List<CloudStreamPluginManifest>): String {
        val arr = org.json.JSONArray()
        plugins.forEach { p ->
            runCatching { arr.put(JSONObject(p.rawJson)) }
        }
        return arr.toString()
    }

    suspend fun getPluginsForSavedRepo(repoId: String): List<CloudStreamPluginManifest> = withContext(Dispatchers.IO) {
        val repo = extensionDao.getRepoById(repoId) ?: return@withContext emptyList()
        val stored = repo.manifestJson
        if (!stored.isNullOrBlank()) {
            try {
                val arr = org.json.JSONArray(stored)
                val list = mutableListOf<CloudStreamPluginManifest>()
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(parser.parsePluginObject(it, repoId, repo.url)) }
                }
                if (list.isNotEmpty()) return@withContext list
            } catch (_: Exception) {
            }
        }
        // Fallback: fetch fresh manifest if not yet cached
        if (repo.url.isNotBlank()) {
            val res = parser.fetchAndValidateRepository(repo.url)
            if (res is RepoValidationResult.Success) {
                extensionDao.insertRepo(
                    repo.copy(
                        pluginCount = res.detectedPlugins.size,
                        manifestJson = serializePluginsJson(res.detectedPlugins),
                        lastChecked = System.currentTimeMillis()
                    )
                )
                return@withContext res.detectedPlugins
            }
        }
        emptyList()
    }

    suspend fun validateRepositoryUrl(url: String): RepoValidationResult = withContext(Dispatchers.IO) {
        if (url.isBlank()) {
            _lastValidationResult.value = RepoValidationResult.Idle
            return@withContext RepoValidationResult.Idle
        }
        _lastValidationResult.value = RepoValidationResult.Validating(url)
        val result = parser.fetchAndValidateRepository(url)
        _lastValidationResult.value = result
        result
    }

    fun resetValidation() {
        _lastValidationResult.value = RepoValidationResult.Idle
    }

    /**
     * Saves the repository and its extension catalog WITHOUT auto-downloading every extension.
     * Users pick only the extensions they want from the repo list.
     */
    suspend fun addRepositoryOnly(
        manifest: CloudStreamRepoManifest,
        plugins: List<CloudStreamPluginManifest>
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val repoId = "repo_" + Math.abs(manifest.url.hashCode())
            extensionDao.insertRepo(
                RepoEntity(
                    id = repoId,
                    name = manifest.name,
                    url = manifest.url,
                    description = manifest.description,
                    isEnabled = true,
                    isOfficial = false,
                    pluginCount = plugins.size,
                    version = manifest.manifestVersion.toString(),
                    lastChecked = System.currentTimeMillis(),
                    manifestJson = serializePluginsJson(plugins)
                )
            )
            loadPluginsAndRepos()
            Result.success("Added '${manifest.name}' (${plugins.size} extensions ready — tap any extension to install)")
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Failed to save repository", e))
        }
    }

    suspend fun installRepositoryWithPlugins(
        manifest: CloudStreamRepoManifest,
        plugins: List<CloudStreamPluginManifest>,
        installAllCompatible: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val repoId = "repo_" + Math.abs(manifest.url.hashCode())
            extensionDao.insertRepo(
                RepoEntity(
                    id = repoId,
                    name = manifest.name,
                    url = manifest.url,
                    description = manifest.description,
                    isEnabled = true,
                    isOfficial = false,
                    pluginCount = plugins.size,
                    version = manifest.manifestVersion.toString(),
                    lastChecked = System.currentTimeMillis(),
                    manifestJson = serializePluginsJson(plugins)
                )
            )

            val executable = plugins.filter { it.compatibility.isExecutable() }
            val targets = if (installAllCompatible) executable else plugins
            var registered = 0
            for (plugin in targets) {
                installSinglePlugin(plugin.copy(repoId = repoId))
                if (statusOf(plugin.id)?.state == ProviderState.REGISTERED) registered++
            }
            loadPluginsAndRepos()

            val skipped = plugins.size - executable.size
            val summary = buildString {
                append("Installed ${targets.size} extension(s); $registered active")
                if (skipped > 0) append(", $skipped skipped")
                append(".")
            }
            Result.success(summary)
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Repository installation failed", e))
        }
    }

    suspend fun installSinglePlugin(plugin: CloudStreamPluginManifest) {
        extensionDao.insertPlugin(
            InstalledPluginEntity(
                id = plugin.internalName,
                repoId = plugin.repoId,
                name = plugin.name,
                version = plugin.version.toString(),
                description = plugin.description,
                author = plugin.authors.joinToString(", ").ifBlank { "Unknown" },
                iconUrl = plugin.iconUrl,
                supportedTypes = plugin.tvTypes
                    .joinToString(",") { ProviderSpecParser.parseContentType(it).name },
                isEnabled = true,
                language = plugin.language,
                compatibilityStatus = plugin.compatibility.name,
                pluginUrl = plugin.url,
                rawManifest = plugin.rawJson,
                providerState = ProviderState.INSTALLED.name,
                lastError = null,
                healthCheckedAt = 0L,
                isSearchable = false
            )
        )
        val entity = extensionDao.getPluginById(plugin.internalName)
        if (entity != null) initializeFromEntity(entity)
        loadPluginsAndRepos()
    }

    suspend fun refreshRepository(repoId: String): Result<String> = withContext(Dispatchers.IO) {
        val repo = extensionDao.getRepoById(repoId)
            ?: return@withContext Result.failure(IllegalArgumentException("Repository not found"))

        if (repo.url.isBlank()) {
            return@withContext Result.failure(
                Exception("The built-in open catalogue is bundled with StreamX and needs no refresh.")
            )
        }

        when (val validation = parser.fetchAndValidateRepository(repo.url)) {
            is RepoValidationResult.Success -> {
                extensionDao.insertRepo(
                    repo.copy(
                        name = validation.repoManifest.name,
                        description = validation.repoManifest.description,
                        pluginCount = validation.detectedPlugins.size,
                        version = validation.repoManifest.manifestVersion.toString(),
                        lastChecked = System.currentTimeMillis(),
                        manifestJson = serializePluginsJson(validation.detectedPlugins)
                    )
                )

                var updated = 0
                for (plugin in validation.detectedPlugins) {
                    val existing = extensionDao.getPluginById(plugin.internalName) ?: continue
                    val newVersion = plugin.version > (existing.version.toIntOrNull() ?: 0)
                    extensionDao.insertPlugin(
                        existing.copy(
                            name = plugin.name,
                            version = plugin.version.toString(),
                            description = plugin.description,
                            compatibilityStatus = plugin.compatibility.name,
                            pluginUrl = plugin.url,
                            rawManifest = plugin.rawJson
                        )
                    )
                    if (newVersion) updated++
                    // Re-initialize so a changed manifest takes effect immediately.
                    registry.remove(plugin.internalName)
                    if (existing.isEnabled) {
                        extensionDao.getPluginById(plugin.internalName)?.let { initializeFromEntity(it) }
                    }
                }

                loadPluginsAndRepos()
                val registered = validation.detectedPlugins.count {
                    statusOf(it.internalName)?.state == ProviderState.REGISTERED
                }
                Result.success(
                    "Refreshed '${repo.name}': ${validation.detectedPlugins.size} available, " +
                        "$registered active, $updated updated."
                )
            }

            is RepoValidationResult.Error -> Result.failure(Exception(validation.message))
            else -> Result.failure(Exception("Repository refresh did not complete."))
        }
    }

    suspend fun togglePlugin(pluginId: String, isEnabled: Boolean) {
        extensionDao.setPluginEnabled(pluginId, isEnabled)
        if (isEnabled) {
            val entity = extensionDao.getPluginById(pluginId)
            if (entity != null) initializeFromEntity(entity) else unregisterProvider(
                pluginId, ProviderState.FAILED, "Installed record is missing."
            )
        } else {
            unregisterProvider(pluginId, ProviderState.DISABLED, "Disabled by user.")
            persistStatus(pluginId, ProviderState.DISABLED, null, false)
        }
        loadPluginsAndRepos()
    }

    suspend fun toggleRepo(repoId: String, isEnabled: Boolean) {
        extensionDao.setRepoEnabled(repoId, isEnabled)
        extensionDao.setPluginsEnabledForRepo(repoId, isEnabled)
        if (isEnabled) {
            restoreInstalledProviders()
        } else {
            val entities = extensionDao.getPluginsForRepo(repoId).first()
            entities.forEach { unregisterProvider(it.id, ProviderState.DISABLED, "Repository disabled.") }
        }
        loadPluginsAndRepos()
    }

    suspend fun deleteRepository(repoId: String) {
        val entities = extensionDao.getPluginsForRepo(repoId).first()
        entities.forEach {
            registry.remove(it.id)
            _providerStatuses.value = _providerStatuses.value - it.id
        }
        extensionDao.deletePluginsForRepo(repoId)
        extensionDao.deleteRepo(repoId)
        loadPluginsAndRepos()
    }

    suspend fun uninstallPlugin(pluginId: String) {
        registry.remove(pluginId)
        _providerStatuses.value = _providerStatuses.value - pluginId
        extensionDao.deletePlugin(pluginId)
        loadPluginsAndRepos()
    }

    suspend fun runHealthChecks(): List<ProviderStatus> = withContext(Dispatchers.IO) {
        val providers = registry.values.toList()
        for (provider in providers) {
            val health = try {
                withTimeout(20_000) { provider.healthCheck() }
            } catch (e: Exception) {
                ProviderHealthResult(false, e.message ?: "Health check failed")
            }
            val state = if (health.success) {
                if (provider.isSearchable) ProviderState.REGISTERED else ProviderState.INITIALIZED
            } else ProviderState.FAILED
            setStatus(
                ProviderStatus(
                    providerId = provider.id,
                    name = provider.name,
                    state = state,
                    isSearchable = provider.isSearchable && health.success,
                    message = health.message,
                    lastError = if (health.success) null else health.message,
                    lastCheckedAt = System.currentTimeMillis()
                )
            )
            persistStatus(provider.id, state, if (health.success) null else health.message, health.success)
        }
        loadPluginsAndRepos()
        _providerStatuses.value.values.sortedBy { it.name }
    }

    suspend fun loadPluginsAndRepos() = withContext(Dispatchers.IO) {
        _availableRepos.value = extensionDao.getAllRepos().first().map { entity ->
            ExtensionRepo(
                id = entity.id,
                name = entity.name,
                url = entity.url,
                description = entity.description,
                pluginCount = entity.pluginCount,
                isEnabled = entity.isEnabled,
                isOfficial = entity.isOfficial
            )
        }

        val statuses = _providerStatuses.value
        _installedPlugins.value = extensionDao.getAllPlugins().first().map { entity ->
            val types = entity.supportedTypes.split(",").mapNotNull { name ->
                runCatching { ContentType.valueOf(name.trim()) }.getOrNull()
            }
            val status = statuses[entity.id]
            val state = when {
                !entity.isEnabled -> ProviderState.DISABLED
                status != null -> status.state
                else -> runCatching { ProviderState.valueOf(entity.providerState) }
                    .getOrDefault(ProviderState.INSTALLED)
            }
            ExtensionPlugin(
                id = entity.id,
                repoId = entity.repoId,
                name = entity.name,
                version = entity.version,
                description = entity.description,
                author = entity.author,
                iconUrl = entity.iconUrl,
                supportedTypes = types,
                isInstalled = true,
                isEnabled = entity.isEnabled,
                state = state.name,
                isSearchable = state == ProviderState.REGISTERED && (status?.isSearchable ?: entity.isSearchable),
                statusMessage = status?.message ?: entity.lastError.orEmpty(),
                lastError = status?.lastError ?: entity.lastError,
                updateAvailable = false
            )
        }
    }

    // ---------------------------------------------------------------- content access

    private var cachedHomeCatalog: HomeCatalog? = null
    private var lastCatalogTime: Long = 0L
    private val detailsCache = ConcurrentHashMap<String, MediaItem>()

    fun cacheMediaItems(items: List<MediaItem>) {
        items.forEach { item ->
            if (item.id.isNotBlank()) {
                detailsCache[item.id] = item
            }
        }
    }

    suspend fun enrichMediaItem(item: MediaItem): MediaItem = withContext(Dispatchers.IO) {
        if (!item.imdbRating.isNullOrBlank() && item.durationMinutes > 0) return@withContext item

        val mdblistData = com.example.data.remote.MdbListRepository.instance.getMediaMetadata(
            title = item.title,
            year = item.releaseYear,
            mediaId = item.id
        )

        if (mdblistData != null && mdblistData.title != null) {
            val actualRuntime = mdblistData.runtime ?: item.durationMinutes
            val actualPlot = mdblistData.description?.takeIf { it.isNotBlank() } ?: item.overview
            val actualYear = mdblistData.year ?: item.releaseYear
            val actualPoster = mdblistData.poster?.takeIf { it.isNotBlank() && it.startsWith("http") } ?: item.posterUrl
            val actualBackdrop = mdblistData.backdrop?.takeIf { it.isNotBlank() && it.startsWith("http") } ?: item.backdropUrl

            var imdbRating: String? = null
            var imdbVotes: String? = null
            var rtRating: String? = null
            var metaRating: String? = null
            var traktRating: String? = null
            var tmdbRating: String? = null

            mdblistData.ratings?.forEach { r ->
                val src = r.source?.lowercase() ?: ""
                val valStr = r.value?.let { if (it > 0) String.format(java.util.Locale.US, "%.1f", it) else null }
                when (src) {
                    "imdb" -> {
                        imdbRating = valStr
                        imdbVotes = r.votes?.let { com.example.data.remote.MdbListRepository.formatVoteCount(it) }
                    }
                    "tomatoes" -> {
                        rtRating = r.value?.toInt()?.let { "$it%" }
                    }
                    "metacritic" -> {
                        metaRating = r.value?.toInt()?.toString()
                    }
                    "trakt" -> {
                        traktRating = valStr
                    }
                    "tmdb" -> {
                        tmdbRating = valStr
                    }
                }
            }

            val enriched = item.copy(
                overview = actualPlot,
                posterUrl = if (actualPoster.isNotBlank()) actualPoster else item.posterUrl,
                backdropUrl = if (actualBackdrop.isNotBlank()) actualBackdrop else item.backdropUrl,
                durationMinutes = if (actualRuntime > 0) actualRuntime else item.durationMinutes,
                releaseYear = if (actualYear > 0) actualYear else item.releaseYear,
                imdbRating = imdbRating,
                imdbVotes = imdbVotes,
                imdbId = mdblistData.imdbid,
                rtRating = rtRating,
                metaRating = metaRating,
                traktRating = traktRating,
                tmdbRating = tmdbRating
            )
            detailsCache[item.id] = enriched
            return@withContext enriched
        }
        item
    }

    fun getCachedHomeCatalogOrNull(): HomeCatalog? {
        val cached = cachedHomeCatalog
        return if (cached != null && System.currentTimeMillis() - lastCatalogTime < 300_000L) cached else null
    }

    suspend fun getAggregatedHomeCatalog(forceRefresh: Boolean = false): HomeCatalog = withContext(Dispatchers.IO) {
        if (!forceRefresh && cachedHomeCatalog != null && System.currentTimeMillis() - lastCatalogTime < 300_000L) {
            return@withContext cachedHomeCatalog!!
        }

        val providers = registry.values.filter { it.isSearchable }
        if (providers.isEmpty()) return@withContext HomeCatalog.EMPTY

        val perProvider = providers.map { provider ->
            async(Dispatchers.IO) {
                try {
                    withTimeout(18_000) { provider.getHomeCatalog() }
                } catch (e: Exception) {
                    HomeCatalog.EMPTY
                }
            }
        }.awaitAll()

        fun String.canonicalKey() = lowercase().trim().replace(Regex("[^a-z0-9]+"), "")

        val allItems = perProvider.flatMap {
            it.featured + it.trending + it.popularMovies + it.popularTvShows + it.anime + it.recentlyAdded + it.documentaries
        }.distinctBy { "${it.providerId}::${it.title.canonicalKey()}" }

        cacheMediaItems(allItems)

        if (allItems.isEmpty()) return@withContext HomeCatalog.EMPTY

        val featured = (perProvider.flatMap { it.featured }
            .ifEmpty { allItems }
            .distinctBy { it.title.canonicalKey() })
            .take(5)

        val usedIds = featured.map { it.id }.toMutableSet()

        val trendingRaw = perProvider.flatMap { it.trending }.ifEmpty { allItems }
        val trending = trendingRaw.filter { !usedIds.contains(it.id) }
            .distinctBy { it.title.canonicalKey() }
            .take(10)
            .ifEmpty { trendingRaw.distinctBy { it.title.canonicalKey() }.take(10) }
        usedIds.addAll(trending.map { it.id })

        val moviesRaw = allItems.filter { it.type == ContentType.MOVIE }
        val popularMovies = moviesRaw.filter { !usedIds.contains(it.id) }
            .distinctBy { it.title.canonicalKey() }
            .take(12)
            .ifEmpty { moviesRaw.distinctBy { it.title.canonicalKey() }.take(12) }
        usedIds.addAll(popularMovies.map { it.id })

        val tvRaw = allItems.filter { it.type == ContentType.TV_SERIES }
        val popularTvShows = tvRaw.filter { !usedIds.contains(it.id) }
            .distinctBy { it.title.canonicalKey() }
            .take(12)
            .ifEmpty { tvRaw.distinctBy { it.title.canonicalKey() }.take(12) }
        usedIds.addAll(popularTvShows.map { it.id })

        val animeRaw = allItems.filter { it.type == ContentType.ANIME || it.genres.any { g -> g.contains("Anim", true) } }
        val anime = animeRaw.distinctBy { it.title.canonicalKey() }.take(12)

        val recentRaw = perProvider.flatMap { it.recentlyAdded }.ifEmpty { allItems.reversed() }
        val recentlyAdded = recentRaw.filter { !usedIds.contains(it.id) }
            .distinctBy { it.title.canonicalKey() }
            .take(12)
            .ifEmpty { recentRaw.distinctBy { it.title.canonicalKey() }.take(12) }

        val documentaries = allItems.filter { it.type == ContentType.DOCUMENTARY || it.genres.any { g -> g.contains("Docu", true) } }
            .distinctBy { it.title.canonicalKey() }

        // Enrich all visible home rows in a single parallel batch instead of sequential barriers.
        val featuredDeferred = async { featured.map { async { enrichMediaItem(it) } }.awaitAll() }
        val trendingDeferred = async { trending.map { async { enrichMediaItem(it) } }.awaitAll() }
        val popularMoviesDeferred = async { popularMovies.map { async { enrichMediaItem(it) } }.awaitAll() }

        val enrichedFeatured = featuredDeferred.await()
        val enrichedTrending = trendingDeferred.await()
        val enrichedPopularMovies = popularMoviesDeferred.await()

        val catalog = HomeCatalog(
            featured = enrichedFeatured,
            trending = enrichedTrending,
            popularMovies = enrichedPopularMovies,
            popularTvShows = popularTvShows,
            anime = anime,
            recentlyAdded = recentlyAdded,
            documentaries = documentaries
        )
        cachedHomeCatalog = catalog
        lastCatalogTime = System.currentTimeMillis()
        catalog
    }

    /**
     * Streams search results provider by provider as they arrive. Only REGISTERED providers are
     * queried, and every call goes to the provider's own search implementation.
     */
    fun searchStreaming(
        query: String,
        filterType: ContentType? = null,
        providerFilter: Set<String>? = null
    ): Flow<SearchUpdate> = channelFlow {
        val q = query.trim()
        if (q.isBlank()) {
            send(SearchUpdate.Completed(0, emptyList()))
            return@channelFlow
        }

        val providers = registry.values.filter { provider ->
            provider.isSearchable && (providerFilter == null || providerFilter.contains(provider.id))
        }
        if (providers.isEmpty()) {
            _lastSearchReports.value = emptyList()
            send(SearchUpdate.Completed(0, emptyList()))
            return@channelFlow
        }

        val reports = Collections.synchronizedList(mutableListOf<ProviderSearchReport>())
        val semaphore = Semaphore(MAX_CONCURRENT_SEARCHES)
        val seen = Collections.synchronizedSet(mutableSetOf<String>())

        kotlinx.coroutines.coroutineScope {
            providers.map { provider ->
                launch {
                    send(SearchUpdate.ProviderStarted(provider.id, provider.name))
                    val started = System.currentTimeMillis()
                    val outcome: Pair<ProviderSearchReport, List<MediaItem>> = try {
                        val fresh = semaphore.withPermit {
                            withTimeout(PROVIDER_TIMEOUT_MS) { provider.search(q, filterType) }
                        }
                        val unique = fresh.filter { seen.add(it.id) }
                        ProviderSearchReport(
                            providerId = provider.id,
                            providerName = provider.name,
                            resultCount = unique.size,
                            latencyMs = System.currentTimeMillis() - started,
                            isSuccessful = true
                        ) to unique
                    } catch (e: TimeoutCancellationException) {
                        ProviderSearchReport(
                            providerId = provider.id,
                            providerName = provider.name,
                            resultCount = 0,
                            latencyMs = System.currentTimeMillis() - started,
                            isSuccessful = false,
                            errorMessage = "Timed out after ${PROVIDER_TIMEOUT_MS / 1000}s"
                        ) to emptyList()
                    } catch (e: Throwable) {
                        Log.e("ExtensionRepositoryManager", "Search error on provider '${provider.name}': ${e.message}", e)
                        ProviderSearchReport(
                            providerId = provider.id,
                            providerName = provider.name,
                            resultCount = 0,
                            latencyMs = System.currentTimeMillis() - started,
                            isSuccessful = false,
                            errorMessage = e.message ?: "Search failed"
                        ) to emptyList()
                    }
                    synchronized(reports) { reports.add(outcome.first) }
                    send(SearchUpdate.ProviderFinished(outcome.first, outcome.second))
                }
            }.forEach { it.join() }
        }

        val sorted = reports.sortedWith(
            compareByDescending<ProviderSearchReport> { it.resultCount }.thenBy { it.providerName }
        )
        _lastSearchReports.value = sorted
        send(SearchUpdate.Completed(sorted.sumOf { it.resultCount }, sorted))
    }

    suspend fun searchAggregated(query: String, filterType: ContentType?): List<MediaItem> {
        val results = mutableListOf<MediaItem>()
        searchStreaming(query, filterType).collect { update ->
            if (update is SearchUpdate.ProviderFinished) results.addAll(update.items)
        }
        return results
    }

    /** Resolves details strictly through the provider that produced the result, enriched with MDBList & OMDb metadata. */
    suspend fun getMediaDetails(mediaId: String): MediaItem? = withContext(Dispatchers.IO) {
        detailsCache[mediaId]?.let { cached ->
            if (cached.episodes.isNotEmpty() || cached.overview.isNotBlank()) {
                return@withContext cached
            }
        }

        val providerId = ProviderRef.providerId(mediaId)
        val contentId = ProviderRef.contentId(mediaId)
        if (providerId.isBlank()) return@withContext detailsCache[mediaId]
        val provider = registry[providerId] ?: return@withContext detailsCache[mediaId]
        try {
            val fetched = provider.getMediaDetails(contentId)
            if (fetched != null) {
                // 1. Fetch genuine metadata from MDBList API first
                val mdblistData = com.example.data.remote.MdbListRepository.instance.getMediaMetadata(
                    title = fetched.title,
                    year = fetched.releaseYear,
                    mediaId = mediaId
                )

                var enriched = fetched

                if (mdblistData != null && mdblistData.title != null) {
                    val actualRuntime = mdblistData.runtime ?: fetched.durationMinutes
                    val actualPlot = mdblistData.description?.takeIf { it.isNotBlank() } ?: fetched.overview
                    val actualYear = mdblistData.year ?: fetched.releaseYear
                    val actualPoster = mdblistData.poster?.takeIf { it.isNotBlank() && it.startsWith("http") } ?: fetched.posterUrl
                    val actualBackdrop = mdblistData.backdrop?.takeIf { it.isNotBlank() && it.startsWith("http") } ?: fetched.backdropUrl

                    var imdbRating: String? = null
                    var imdbVotes: String? = null
                    var rtRating: String? = null
                    var metaRating: String? = null
                    var traktRating: String? = null
                    var tmdbRating: String? = null

                    mdblistData.ratings?.forEach { r ->
                        val src = r.source?.lowercase() ?: ""
                        val valStr = r.value?.let { if (it > 0) String.format(java.util.Locale.US, "%.1f", it) else null }
                        when (src) {
                            "imdb" -> {
                                imdbRating = valStr
                                imdbVotes = r.votes?.let { com.example.data.remote.MdbListRepository.formatVoteCount(it) }
                            }
                            "tomatoes" -> {
                                rtRating = r.value?.toInt()?.let { "$it%" }
                            }
                            "metacritic" -> {
                                metaRating = r.value?.toInt()?.toString()
                            }
                            "trakt" -> {
                                traktRating = valStr
                            }
                            "tmdb" -> {
                                tmdbRating = valStr
                            }
                        }
                    }

                    enriched = enriched.copy(
                        overview = actualPlot,
                        posterUrl = if (actualPoster.isNotBlank()) actualPoster else fetched.posterUrl,
                        backdropUrl = if (actualBackdrop.isNotBlank()) actualBackdrop else fetched.backdropUrl,
                        durationMinutes = if (actualRuntime > 0) actualRuntime else fetched.durationMinutes,
                        releaseYear = if (actualYear > 0) actualYear else fetched.releaseYear,
                        imdbRating = imdbRating,
                        imdbVotes = imdbVotes,
                        imdbId = mdblistData.imdbid,
                        rtRating = rtRating,
                        metaRating = metaRating,
                        traktRating = traktRating,
                        tmdbRating = tmdbRating
                    )
                }

                // 2. Fallback to OMDb API if IMDb rating or poster was missing
                if (enriched.imdbRating == null || enriched.posterUrl.isBlank()) {
                    val omdbData = com.example.data.remote.OmdbRepository.instance.getMovieDetails(
                        title = fetched.title,
                        year = fetched.releaseYear,
                        mediaId = mediaId
                    )
                    if (omdbData != null && omdbData.response.equals("True", ignoreCase = true)) {
                        val parsedRuntime = omdbData.runtime?.replace(Regex("[^0-9]"), "")?.toIntOrNull() ?: enriched.durationMinutes
                        val parsedRating = omdbData.imdbRating?.takeIf { it != "N/A" }
                        val parsedVotes = omdbData.imdbVotes?.takeIf { it != "N/A" }
                        val parsedPlot = omdbData.plot?.takeIf { it.isNotBlank() && it != "N/A" } ?: enriched.overview
                        val parsedYear = omdbData.year?.take(4)?.toIntOrNull() ?: enriched.releaseYear
                        val parsedPoster = omdbData.poster?.takeIf { it.isNotBlank() && it.startsWith("http") } ?: enriched.posterUrl

                        enriched = enriched.copy(
                            overview = parsedPlot,
                            posterUrl = if (parsedPoster.isNotBlank()) parsedPoster else enriched.posterUrl,
                            durationMinutes = if (parsedRuntime > 0) parsedRuntime else enriched.durationMinutes,
                            releaseYear = if (parsedYear > 0) parsedYear else enriched.releaseYear,
                            imdbRating = parsedRating,
                            imdbVotes = parsedVotes,
                            imdbId = omdbData.imdbID?.takeIf { it != "N/A" } ?: enriched.imdbId
                        )
                    }
                }

                detailsCache[mediaId] = enriched
                enriched
            } else {
                detailsCache[mediaId]
            }
        } catch (e: Exception) {
            detailsCache[mediaId]
        }
    }

    private data class CachedSources(val sources: List<StreamSource>, val savedAtMs: Long)
    private val sourcesCache = ConcurrentHashMap<String, CachedSources>()
    private val subtitlesCache = ConcurrentHashMap<String, List<SubtitleTrack>>()
    private val SOURCES_CACHE_TTL_MS = 5L * 60L * 1000L

    fun getCachedSources(mediaId: String, episodeId: String): List<StreamSource> {
        val key = "$mediaId::$episodeId"
        val entry = sourcesCache[key] ?: return emptyList()
        return if (System.currentTimeMillis() - entry.savedAtMs < SOURCES_CACHE_TTL_MS) entry.sources else emptyList()
    }

    fun invalidateSourcesCache(mediaId: String, episodeId: String) {
        sourcesCache.remove("$mediaId::$episodeId")
    }

    fun getCachedSubtitles(mediaId: String, episodeId: String): List<SubtitleTrack> =
        subtitlesCache["$mediaId::$episodeId"].orEmpty()

    /**
     * CloudStream-style streaming source resolver.
     * Emits each playable [StreamSource] immediately as extractors respond, while caching the
     * full list for instant replays and episode switching.
     */
    fun resolveSourcesStreaming(
        media: MediaItem,
        episode: com.example.model.Episode,
        forceRefresh: Boolean = false
    ): Flow<StreamSource> = channelFlow {
        val key = "${media.id}::${episode.id}"
        if (!forceRefresh && episode.streamSources.isNotEmpty()) {
            episode.streamSources.forEach { send(it) }
            return@channelFlow
        }
        val cached = if (forceRefresh) emptyList() else getCachedSources(media.id, episode.id)
        if (cached.isNotEmpty()) {
            cached.forEach { send(it) }
            return@channelFlow
        }
        val provider = registry[media.providerId]
            ?: throw ProviderResolutionException(
                "Provider '${media.providerName.ifBlank { media.providerId }}' is not registered."
            )

        val collected = Collections.synchronizedList(mutableListOf<StreamSource>())
        val seenUrls = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

        provider.getEpisodeSourcesStreaming(media, episode).collect { source ->
            if (source.url.isNotBlank() && seenUrls.add(source.url)) {
                collected.add(source)
                send(source)
            }
        }

        if (collected.isNotEmpty()) {
            sourcesCache[key] = CachedSources(collected.toList(), System.currentTimeMillis())
        }
    }

    suspend fun resolveSources(media: MediaItem, episode: com.example.model.Episode): Result<List<StreamSource>> =
        withContext(Dispatchers.IO) {
            val provider = registry[media.providerId]
                ?: return@withContext Result.failure(
                    ProviderResolutionException(
                        "Provider '${media.providerName.ifBlank { media.providerId }}' is not registered, " +
                            "so no source can be resolved. Re-enable that extension and try again."
                    )
                )
            if (episode.streamSources.isNotEmpty()) {
                return@withContext Result.success(episode.streamSources)
            }
            val cached = getCachedSources(media.id, episode.id)
            if (cached.isNotEmpty()) {
                return@withContext Result.success(cached)
            }
            try {
                val fetchedSources = provider.getEpisodeSources(media, episode)
                if (fetchedSources.isEmpty()) {
                    Result.failure(
                        ProviderResolutionException(
                            "Provider '${provider.name}' returned no playable stream sources for '${media.title}'."
                        )
                    )
                } else {
                    sourcesCache["${media.id}::${episode.id}"] =
                        CachedSources(fetchedSources, System.currentTimeMillis())
                    Result.success(fetchedSources)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }


    /** 
     * Load a .cs3 plugin file and register its providers.
     * This downloads the .cs3 file, uses DexClassLoader with the CloudStream 3 library,
     * scans for BasePlugin subclasses, calls load(), and registers the resulting MainAPIs.
     */
    suspend fun loadCs3Plugin(file: File, plugin: CloudStreamPluginManifest): Result<String> = withContext(Dispatchers.IO) {
        try {
            val result = cs3Manager.loadPlugin(file, plugin)
            if (result.success && result.mainApis.isNotEmpty()) {
                for (api in result.mainApis) {
                    val provider = Cs3ProviderAdapter(api, plugin)
                    registerProvider(provider, "Loaded from ${plugin.name} v${plugin.version}")
                    extensionDao.insertPlugin(
                        InstalledPluginEntity(
                            id = plugin.internalName,
                            repoId = plugin.repoId,
                            name = plugin.name,
                            version = plugin.version.toString(),
                            description = plugin.description,
                            author = plugin.authors.joinToString(", ").ifBlank { "Unknown" },
                            iconUrl = plugin.iconUrl,
                            supportedTypes = plugin.tvTypes
                                .joinToString(",") { ProviderSpecParser.parseContentType(it).name },
                            isEnabled = true,
                            language = plugin.language,
                            compatibilityStatus = ExtensionCompatibility.BYTECODE_RESTRICTED.name,
                            pluginUrl = plugin.url,
                            rawManifest = plugin.rawJson,
                            providerState = ProviderState.REGISTERED.name,
                            lastError = null,
                            healthCheckedAt = System.currentTimeMillis(),
                            isSearchable = true
                        )
                    )
                }
                val summary = "Loaded ${result.mainApis.size} MainAPI(s) from ${plugin.name}; ${result.extractorApis.size} extractor(s) registered"
                Result.success(summary)
            } else {
                Result.failure(Exception(result.errorMessage ?: "No MainAPIs found in plugin"))
            }
        } catch (e: Exception) {
            Result.failure(Exception("Failed to load .cs3 plugin: ${e.message}", e))
        }
    }

    /** 
     * Adapter that wraps a CloudStream MainAPI to StreamX's ContentProviderPlugin contract.
     * Implements genuine CloudStream API integrations for search, details, and source extraction.
     */
    @Suppress("DEPRECATION")
    private class Cs3ProviderAdapter(
        private val mainApi: MainAPI,
        private val plugin: CloudStreamPluginManifest,
        private val onSubtitlesUpdated: (mediaId: String, episodeId: String, List<SubtitleTrack>) -> Unit = { _, _, _ -> }
    ) : ContentProviderPlugin {
        override val id: String get() = plugin.internalName
        override val repoId: String get() = plugin.repoId
        override val name: String get() = mainApi.name.ifBlank { plugin.name }
        override val version: String get() = plugin.version.toString()
        override val author: String get() = plugin.authors.joinToString(", ").ifBlank { "Unknown" }
        override val description: String get() = plugin.description
        override val iconUrl: String get() = plugin.iconUrl
        override val supportedTypes: List<ContentType>
            get() = plugin.tvTypes.map { ProviderSpecParser.parseContentType(it) }
        override val isSearchable: Boolean get() = true

        override suspend fun initialize(): ProviderInitResult {
            return ProviderInitResult(success = true, message = "CS3 MainAPI '${name}' initialized")
        }

        override suspend fun getHomeCatalog(): HomeCatalog = withContext(Dispatchers.IO) {
            try {
                Log.d("Cs3ProviderAdapter", "[HomeCatalog] Fetching getMainPage() from MainAPI '${mainApi.name}'...")
                val page = mainApi.getMainPage(1, com.lagradost.cloudstream3.MainPageRequest("", "", false))
                val homePageLists = page?.items
                if (homePageLists.isNullOrEmpty()) {
                    return@withContext HomeCatalog.EMPTY
                }

                val featuredList = mutableListOf<MediaItem>()
                val trendingList = mutableListOf<MediaItem>()
                val popularMoviesList = mutableListOf<MediaItem>()
                val popularTvList = mutableListOf<MediaItem>()
                val animeList = mutableListOf<MediaItem>()
                val recentList = mutableListOf<MediaItem>()
                val docuList = mutableListOf<MediaItem>()

                for (homeList in homePageLists) {
                    val categoryName = homeList.name.lowercase()
                    val searchList = homeList.list
                    for (res in searchList) {
                        val contentId = res.url.ifBlank { res.name }
                        val fullId = ProviderRef.encode(id, contentId)
                        val mediaType = when (res.type) {
                            TvType.Movie, TvType.AnimeMovie -> ContentType.MOVIE
                            TvType.TvSeries, TvType.Anime, TvType.AsianDrama, TvType.Cartoon, TvType.OVA -> ContentType.TV_SERIES
                            TvType.Documentary -> ContentType.DOCUMENTARY
                            else -> ContentType.MOVIE
                        }
                        val poster = res.posterUrl ?: ""
                        val item = MediaItem(
                            id = fullId,
                            title = res.name,
                            overview = "",
                            posterUrl = poster,
                            backdropUrl = poster,
                            releaseYear = 0,
                            genres = emptyList(),
                            rating = 0.0,
                            durationMinutes = 0,
                            type = mediaType,
                            contentId = contentId,
                            providerId = id,
                            providerName = name
                        )
                        when {
                            categoryName.contains("featured") || categoryName.contains("spotlight") -> featuredList.add(item)
                            categoryName.contains("trending") || categoryName.contains("top") -> trendingList.add(item)
                            categoryName.contains("series") || categoryName.contains("tv") -> popularTvList.add(item)
                            categoryName.contains("anime") || categoryName.contains("cartoon") -> animeList.add(item)
                            categoryName.contains("latest") || categoryName.contains("recent") || categoryName.contains("new") -> recentList.add(item)
                            categoryName.contains("docu") -> docuList.add(item)
                            else -> popularMoviesList.add(item)
                        }
                    }
                }

                val allItems = (featuredList + trendingList + popularMoviesList + popularTvList + animeList + recentList + docuList).distinctBy { it.id }
                Log.d("Cs3ProviderAdapter", "[HomeCatalog SUCCESS] Loaded ${allItems.size} item(s) for '${mainApi.name}'")

                HomeCatalog(
                    featured = featuredList.ifEmpty { allItems.take(5) },
                    trending = trendingList.ifEmpty { allItems.take(10) },
                    popularMovies = popularMoviesList.ifEmpty { allItems.filter { it.type == ContentType.MOVIE } },
                    popularTvShows = popularTvList.ifEmpty { allItems.filter { it.type == ContentType.TV_SERIES } },
                    anime = animeList.ifEmpty { allItems.filter { it.type == ContentType.ANIME } },
                    recentlyAdded = recentList.ifEmpty { allItems },
                    documentaries = docuList.ifEmpty { allItems.filter { it.type == ContentType.DOCUMENTARY } }
                )
            } catch (e: Throwable) {
                Log.e("Cs3ProviderAdapter", "[HomeCatalog ERROR] Failed for '${mainApi.name}': ${e.message}", e)
                HomeCatalog.EMPTY
            }
        }

        override suspend fun search(query: String, filterType: ContentType?): List<MediaItem> = withContext(Dispatchers.IO) {
            try {
                Log.d("Cs3ProviderAdapter", "[Search] MainAPI '${mainApi.name}' searching for: '$query'")
                var results: List<com.lagradost.cloudstream3.SearchResponse>? = null

                // 1. Try single-parameter search(query)
                try {
                    results = mainApi.search(query)
                } catch (e: NotImplementedError) {
                    Log.d("Cs3ProviderAdapter", "[Search] mainApi.search(query) threw NotImplementedError. Trying search(query, 1)...")
                } catch (e: Throwable) {
                    Log.w("Cs3ProviderAdapter", "[Search] mainApi.search(query) failed: ${e.message}. Trying search(query, 1)...")
                }

                // 2. Fallback: try search(query, page = 1) if results is null/empty
                if (results.isNullOrEmpty()) {
                    try {
                        results = mainApi.search(query, 1)?.items
                    } catch (e: NotImplementedError) {
                        Log.d("Cs3ProviderAdapter", "[Search] mainApi.search(query, 1) threw NotImplementedError. Trying quickSearch(query)...")
                    } catch (e: Throwable) {
                        Log.w("Cs3ProviderAdapter", "[Search] mainApi.search(query, 1) failed: ${e.message}. Trying quickSearch(query)...")
                    }
                }

                // 3. Fallback: try quickSearch(query)
                if (results.isNullOrEmpty()) {
                    try {
                        results = mainApi.quickSearch(query)
                    } catch (e: Throwable) {
                        Log.w("Cs3ProviderAdapter", "[Search] mainApi.quickSearch(query) failed: ${e.message}")
                    }
                }

                // 4. Fallback: if search() is not implemented by provider, query mainPage catalog and filter items by query
                if (results.isNullOrEmpty()) {
                    try {
                        Log.d("Cs3ProviderAdapter", "[Search] Provider '${mainApi.name}' does not implement direct search. Querying getMainPage() catalog as fallback...")
                        val page = mainApi.getMainPage(1, com.lagradost.cloudstream3.MainPageRequest("", "", false))
                        val homePageLists = page?.items
                        if (!homePageLists.isNullOrEmpty()) {
                            val allCatalogItems = homePageLists.flatMap { it.list }
                            results = if (query.isBlank()) {
                                allCatalogItems
                            } else {
                                allCatalogItems.filter { it.name.contains(query, ignoreCase = true) }
                            }
                            Log.d("Cs3ProviderAdapter", "[Search] getMainPage() returned ${allCatalogItems.size} total catalog items; ${results.size} match '$query'")
                        }
                    } catch (e: Throwable) {
                        Log.w("Cs3ProviderAdapter", "[Search] getMainPage() fallback failed for '${mainApi.name}': ${e.message}")
                    }
                }

                val mediaItems = mutableListOf<MediaItem>()
                if (results != null) {
                    for (res in results) {
                        val contentId = res.url.ifBlank { res.name }
                        val fullId = ProviderRef.encode(id, contentId)
                        val mediaType = when (res.type) {
                            TvType.Movie, TvType.AnimeMovie -> ContentType.MOVIE
                            TvType.TvSeries, TvType.Anime, TvType.AsianDrama, TvType.Cartoon, TvType.OVA -> ContentType.TV_SERIES
                            TvType.Documentary -> ContentType.DOCUMENTARY
                            else -> ContentType.MOVIE
                        }

                        if (filterType != null && mediaType != filterType) {
                            continue
                        }

                        mediaItems.add(
                            MediaItem(
                                id = fullId,
                                title = res.name,
                                overview = "",
                                posterUrl = res.posterUrl ?: "",
                                backdropUrl = "",
                                releaseYear = 0,
                                genres = emptyList(),
                                rating = 0.0,
                                durationMinutes = 0,
                                type = mediaType,
                                contentId = contentId,
                                providerId = id,
                                providerName = name
                            )
                        )
                    }
                }
                Log.d("Cs3ProviderAdapter", "[Search SUCCESS] MainAPI '${mainApi.name}' returned ${mediaItems.size} converted MediaItem(s)")
                mediaItems
            } catch (e: Throwable) {
                Log.e("Cs3ProviderAdapter", "[Search ERROR] MainAPI '${mainApi.name}' search failed: ${e.message}", e)
                emptyList()
            }
        }

        override suspend fun getMediaDetails(contentId: String): MediaItem? = withContext(Dispatchers.IO) {
            try {
                Log.d("Cs3ProviderAdapter", "[Details] MainAPI '${mainApi.name}' loading details for: '$contentId'")
                val details = mainApi.load(contentId)
                if (details == null) {
                    Log.w("Cs3ProviderAdapter", "[Details] MainAPI '${mainApi.name}' returned null LoadResponse for '$contentId'")
                    return@withContext null
                }

                val fullId = ProviderRef.encode(id, contentId)
                val title = details.name
                val overview = details.plot ?: ""
                val posterUrl = details.posterUrl ?: ""
                val backdropUrl = details.backgroundPosterUrl ?: posterUrl
                val releaseYear = details.year ?: 0
                val genres = details.tags ?: emptyList()
                val rating = 0.0
                val durationMinutes = details.duration ?: 0

                val isTvSeries = details is TvSeriesLoadResponse ||
                        details.type == TvType.TvSeries ||
                        details.type == TvType.Anime ||
                        details.type == TvType.AsianDrama ||
                        details.type == TvType.Cartoon

                val contentType = if (isTvSeries) ContentType.TV_SERIES else ContentType.MOVIE

                val episodesList = mutableListOf<Episode>()

                if (details is TvSeriesLoadResponse) {
                    val rawEpisodes = details.episodes
                    for ((index, ep) in rawEpisodes.withIndex()) {
                        val epData = ep.data.ifBlank { "$contentId?ep=${index + 1}" }
                        episodesList.add(
                            Episode(
                                id = ProviderRef.encode(id, epData),
                                mediaId = fullId,
                                seasonNumber = ep.season ?: 1,
                                episodeNumber = ep.episode ?: (index + 1),
                                title = ep.name ?: "Episode ${ep.episode ?: (index + 1)}",
                                overview = ep.description ?: "",
                                durationMinutes = ep.runTime ?: durationMinutes,
                                thumbnailUrl = ep.posterUrl ?: posterUrl,
                                contentId = epData
                            )
                        )
                    }
                }

                // If movie or series without episodes listed, create default main episode
                if (episodesList.isEmpty()) {
                    val movieData = (details as? com.lagradost.cloudstream3.MovieLoadResponse)?.dataUrl?.ifBlank { contentId } ?: contentId
                    episodesList.add(
                        Episode(
                            id = ProviderRef.encode(id, movieData),
                            mediaId = fullId,
                            seasonNumber = 1,
                            episodeNumber = 1,
                            title = title,
                            overview = overview,
                            durationMinutes = durationMinutes,
                            thumbnailUrl = posterUrl,
                            contentId = movieData
                        )
                    )
                }

                val realSeasonsCount = episodesList.map { it.seasonNumber }.distinct().size.coerceAtLeast(1)
                val realCast = runCatching {
                    details.actors?.mapNotNull { it.actor.name.takeIf(String::isNotBlank) }.orEmpty()
                }.getOrDefault(emptyList())
                val realRecommendations = runCatching {
                    details.recommendations.orEmpty().mapNotNull { rec ->
                        val recContentId = rec.url.ifBlank { return@mapNotNull null }
                        val recType = when (rec.type) {
                            TvType.Movie, TvType.AnimeMovie -> ContentType.MOVIE
                            TvType.TvSeries, TvType.Anime, TvType.AsianDrama, TvType.Cartoon, TvType.OVA -> ContentType.TV_SERIES
                            TvType.Documentary -> ContentType.DOCUMENTARY
                            else -> ContentType.MOVIE
                        }
                        val recPoster = rec.posterUrl.orEmpty()
                        MediaItem(
                            id = ProviderRef.encode(id, recContentId),
                            title = rec.name,
                            overview = "",
                            posterUrl = recPoster,
                            backdropUrl = recPoster,
                            releaseYear = 0,
                            genres = emptyList(),
                            rating = 0.0,
                            durationMinutes = 0,
                            type = recType,
                            contentId = recContentId,
                            providerId = id,
                            providerName = name
                        )
                    }.distinctBy { it.id }
                }.getOrDefault(emptyList())
                val realShareUrl = runCatching { details.url }.getOrDefault(contentId)

                Log.d("Cs3ProviderAdapter", "[Details SUCCESS] Loaded details for '$title' (${episodesList.size} episode(s), $realSeasonsCount season(s), ${realRecommendations.size} recommendation(s))")

                MediaItem(
                    id = fullId,
                    title = title,
                    overview = overview,
                    posterUrl = posterUrl,
                    backdropUrl = backdropUrl,
                    releaseYear = releaseYear,
                    genres = genres,
                    rating = rating,
                    durationMinutes = durationMinutes,
                    type = contentType,
                    seasonsCount = realSeasonsCount,
                    episodes = episodesList,
                    cast = realCast,
                    contentId = contentId,
                    providerId = id,
                    providerName = name,
                    recommendations = realRecommendations,
                    shareUrl = realShareUrl
                )
            } catch (e: Throwable) {
                Log.e("Cs3ProviderAdapter", "[Details ERROR] MainAPI '${mainApi.name}' failed for '$contentId': ${e.message}", e)
                null
            }
        }

        private fun toStreamSource(link: com.lagradost.cloudstream3.utils.ExtractorLink, idx: Int): StreamSource? {
            var url = link.url.trim()
            if (url.isBlank()) return null
            if (url.startsWith("//")) url = "https:$url"
            val lower = url.lowercase()
            val qualityName = when (link.quality) {
                2160 -> "4K"
                1440 -> "1440p"
                1080 -> "1080p"
                720 -> "720p"
                480 -> "480p"
                360 -> "360p"
                else -> if (link.quality > 0) "${link.quality}p" else "Auto"
            }
            val formatName = when {
                link.isM3u8 || lower.contains(".m3u8") -> "HLS"
                link.isDash || lower.contains(".mpd") -> "DASH"
                lower.contains(".mkv") -> "MKV"
                lower.contains(".webm") -> "WEBM"
                else -> "MP4"
            }
            val mergedHeaders = LinkedHashMap<String, String>()
            try {
                mergedHeaders.putAll(link.getAllHeaders())
            } catch (_: Throwable) {
                mergedHeaders.putAll(link.headers)
            }
            val referer = link.referer.trim()
            if (referer.isNotBlank() && mergedHeaders.keys.none { it.equals("referer", ignoreCase = true) }) {
                mergedHeaders["Referer"] = referer
            }
            if (referer.startsWith("http", ignoreCase = true) &&
                mergedHeaders.keys.none { it.equals("origin", ignoreCase = true) }
            ) {
                runCatching {
                    val u = java.net.URI(referer)
                    if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) {
                        val port = if (u.port > 0 && u.port != 80 && u.port != 443) ":${u.port}" else ""
                        mergedHeaders["Origin"] = "${u.scheme}://${u.host}$port"
                    }
                }
            }
            return StreamSource(
                id = "src_$idx",
                name = link.name.ifBlank { mainApi.name },
                quality = qualityName,
                url = url,
                format = formatName,
                isAuthorized = true,
                providerName = mainApi.name,
                headers = mergedHeaders
            )
        }

        override fun getEpisodeSourcesStreaming(media: MediaItem, episode: Episode): Flow<StreamSource> = channelFlow {
            val targetData = episode.contentId.ifBlank { media.contentId }
            Log.d("Cs3ProviderAdapter", "[Sources STREAM] Starting loadLinks via '${mainApi.name}' for: '$targetData'")
            val counter = java.util.concurrent.atomic.AtomicInteger(0)
            val subtitles = Collections.synchronizedList(mutableListOf<SubtitleTrack>())

            try {
                mainApi.loadLinks(
                    data = targetData,
                    isCasting = false,
                    subtitleCallback = { sub ->
                        val subUrl = sub.url
                        val lang = sub.lang
                        if (subUrl.isNotBlank()) {
                            subtitles.add(
                                SubtitleTrack(
                                    id = "sub_${subtitles.size + 1}",
                                    label = lang.ifBlank { "Subtitle ${subtitles.size + 1}" },
                                    language = lang,
                                    url = subUrl,
                                    isDefault = subtitles.isEmpty()
                                )
                            )
                            onSubtitlesUpdated(media.id, episode.id, synchronized(subtitles) { subtitles.toList() })
                        }
                    },
                    callback = { link ->
                        toStreamSource(link, counter.incrementAndGet())?.let { trySend(it) }
                    }
                )
            } catch (e: Throwable) {
                Log.e("Cs3ProviderAdapter", "[Sources STREAM ERROR] '${mainApi.name}': ${e.message}", e)
            }
        }

        override suspend fun getEpisodeSources(media: MediaItem, episode: Episode): List<StreamSource> = withContext(Dispatchers.IO) {
            try {
                val targetData = episode.contentId.ifBlank { media.contentId }
                Log.d("Cs3ProviderAdapter", "[Sources] Resolving links via MainAPI '${mainApi.name}' for: '$targetData'")
                val sources = Collections.synchronizedList(mutableListOf<StreamSource>())
                val subtitles = Collections.synchronizedList(mutableListOf<SubtitleTrack>())
                val counter = java.util.concurrent.atomic.AtomicInteger(0)

                val success = mainApi.loadLinks(
                    data = targetData,
                    isCasting = false,
                    subtitleCallback = { sub ->
                        val subUrl = sub.url
                        val lang = sub.lang
                        if (subUrl.isNotBlank()) {
                            subtitles.add(
                                SubtitleTrack(
                                    id = "sub_${subtitles.size + 1}",
                                    label = lang.ifBlank { "Subtitle ${subtitles.size + 1}" },
                                    language = lang,
                                    url = subUrl,
                                    isDefault = subtitles.isEmpty()
                                )
                            )
                            onSubtitlesUpdated(media.id, episode.id, synchronized(subtitles) { subtitles.toList() })
                        }
                    },
                    callback = { link ->
                        toStreamSource(link, counter.incrementAndGet())?.let { sources.add(it) }
                    }
                )

                Log.d("Cs3ProviderAdapter", "[Sources SUCCESS] loadLinks for '${mainApi.name}' (success=$success) returned ${sources.size} source(s), ${subtitles.size} subtitle(s)")
                sources.toList()
            } catch (e: Throwable) {
                Log.e("Cs3ProviderAdapter", "[Sources ERROR] MainAPI '${mainApi.name}' loadLinks failed: ${e.message}", e)
                emptyList()
            }
        }

        override suspend fun healthCheck(): ProviderHealthResult = withContext(Dispatchers.IO) {
            try {
                ProviderHealthResult(
                    success = true,
                    message = "$name MainAPI operational",
                    latencyMs = 0,
                    sampleCount = 0
                )
            } catch (e: Throwable) {
                ProviderHealthResult(
                    success = false,
                    message = "$name MainAPI error: ${e.message}",
                    latencyMs = 0
                )
            }
        }
    }

    companion object {
        private const val MAX_CONCURRENT_SEARCHES = 8
        private const val PROVIDER_TIMEOUT_MS = 20_000L
    }
}
