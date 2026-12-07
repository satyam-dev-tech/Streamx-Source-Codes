package com.lagradost.cloudstream3.ui.home

import android.app.Application
import android.content.Context
import android.util.AtomicFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lagradost.cloudstream3.APIHolder.apis
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getKey
import com.lagradost.cloudstream3.utils.downloader.DownloadObjects
import com.lagradost.cloudstream3.utils.DOWNLOAD_HEADER_CACHE
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchQuality
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.ui.APIRepository
import com.lagradost.cloudstream3.utils.AppContextUtils.filterProviderByPreferredMedia
import com.lagradost.cloudstream3.utils.ContinueWatchingVisibility
import com.lagradost.cloudstream3.utils.DataStoreHelper
import com.lagradost.cloudstream3.utils.DataStoreHelper.ResumeWatchingResult
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val featureTypes = setOf(TvType.Movie, TvType.AnimeMovie, TvType.TvSeries, TvType.Anime, TvType.AsianDrama, TvType.Cartoon, TvType.Documentary)
private const val REFRESH_INTERVAL = 2 * 60 * 1000L
private const val CACHE_LIFETIME = 6 * 60 * 60 * 1000L

internal data class HomeShelf(val provider: String, val label: String, val cards: List<CatalogCard>)

@Serializable
internal data class CatalogCard(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType?,
    override var posterUrl: String?,
    val year: Int?,
    val horizontal: Boolean,
    override var score: Score?,
    override var quality: SearchQuality?,
    override var id: Int? = null,
    @kotlinx.serialization.Transient override var posterHeaders: Map<String, String>? = null,
) : SearchResponse {
    val identity: List<String>
        get() = if (year != null && type != null) {
            listOf(type.toString(), year.toString(), name.trim().replace(Regex("\\s+"), " ").lowercase())
        } else {
            listOf(apiName, url)
        }
}

@Serializable
private data class StoredShelf(val label: String, val cards: List<CatalogCard>)

@Serializable
private data class StoredCatalog(val stamp: String, val savedAt: Long, val shelves: List<StoredShelf>)

internal data class StreamXHomeState(
    val providers: List<String> = emptyList(),
    val searchableOnly: List<String> = emptyList(),
    val shelves: List<HomeShelf> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
)

internal class StreamXHomeViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("streamx_home", Context.MODE_PRIVATE)
    private val cacheDir = File(application.cacheDir, "streamx_catalog")
    private val manualRefresh = MutableStateFlow(0)
    private val _catalog = MutableStateFlow(StreamXHomeState())
    val catalog = _catalog.asStateFlow()
    private val _selected = MutableStateFlow(preferences.getString("provider", null))
    val selected = _selected.asStateFlow()
    private val _resume = MutableStateFlow<List<ResumeWatchingResult>>(emptyList())
    val resume = _resume.asStateFlow()
    private val _watchHistory = MutableStateFlow<List<CatalogCard>>(emptyList())
    val watchHistory = _watchHistory.asStateFlow()
    private val historyLock = Mutex()

    fun openWatchHistory() {
        viewModelScope.launch { historyLock.withLock { loadWatchHistory() } }
    }

    private suspend fun loadWatchHistory() {
        val account = DataStoreHelper.currentAccount
        val items = withContext(Dispatchers.IO) {
            ContinueWatchingVisibility.history(account).entries.sortedByDescending { it.value }.mapNotNull { (id, _) ->
                val item = getKey<DownloadObjects.DownloadHeaderCached>(DOWNLOAD_HEADER_CACHE, id.toString())
                    ?: getKey<DownloadObjects.DownloadHeaderCached>(
                        com.lagradost.cloudstream3.utils.DOWNLOAD_HEADER_CACHE_BACKUP, id.toString(),
                    ) ?: return@mapNotNull null
                CatalogCard(item.name, item.url, item.apiName, item.type, item.poster, null, false, null, null)
            }.distinctBy { it.apiName to it.url }
        }
        if (account == DataStoreHelper.currentAccount) _watchHistory.value = items
    }

    suspend fun clearWatchHistory(): Boolean = historyLock.withLock {
        val account = DataStoreHelper.currentAccount
        val cleared = withContext(Dispatchers.IO) { ContinueWatchingVisibility.clearHistory(account) }
        if (cleared && account == DataStoreHelper.currentAccount) _watchHistory.value = emptyList()
        cleared
    }

    private val slots = Semaphore(3)
    private val detailsSlots = Semaphore(2)
    private val inFlightDetails = ConcurrentHashMap<Pair<MainAPI, String>, Deferred<LoadResponse?>>()
    private var lastManualRefresh = 0
    private val cachedThisSession = mutableSetOf<String>()
    private val resumeLock = Mutex()
    private var resumeJob: Job? = null
    private val onHomeReload: (Boolean) -> Unit = { reload() }

    init {
        MainActivity.reloadHomeEvent += onHomeReload
        viewModelScope.launch {
            combine(PluginManager.providerRevision, manualRefresh) { revision, request -> revision to request }
                .collectLatest { (_, request) ->
                    refreshCatalog(force = request != lastManualRefresh)
                    lastManualRefresh = request
                }
        }
    }

    fun select(provider: String?) {
        _selected.value = provider
        preferences.edit().putString("provider", provider).apply()
    }

    fun reload() {
        manualRefresh.update { it + 1 }
        readResume()
    }

    fun readResume() {
        viewModelScope.launch {
            resumeJob?.cancel()
            resumeJob = launch { resumeLock.withLock { refreshResume() } }
        }
    }

    private suspend fun refreshResume() {
        val account = DataStoreHelper.currentAccount
        val entries = HomeViewModel.getResumeWatching(account).orEmpty()
        if (DataStoreHelper.currentAccount == account) _resume.value = entries
    }

    suspend fun dismissResume(parentId: Int?): Boolean = resumeLock.withLock {
        val account = DataStoreHelper.currentAccount
        val saved = withContext(Dispatchers.IO) { ContinueWatchingVisibility.dismiss(account, parentId) }
        if (saved && DataStoreHelper.currentAccount == account) {
            _resume.update { entries -> if (parentId == null) emptyList() else entries.filterNot { it.parentId == parentId } }
            refreshResume()
        }
        saved
    }

    suspend fun undoDismissResume(parentId: Int) = resumeLock.withLock {
        val account = DataStoreHelper.currentAccount
        withContext(Dispatchers.IO) { ContinueWatchingVisibility.undoDismiss(account, parentId) }
        if (account == DataStoreHelper.currentAccount) refreshResume()
    }

    override fun onCleared() {
        MainActivity.reloadHomeEvent -= onHomeReload
        super.onCleared()
    }

    suspend fun details(card: SearchResponse): LoadResponse? {
        return withContext(Dispatchers.IO) {
            val api = apis.firstOrNull {
                PluginManager.isProviderReady(it) &&
                    PluginManager.guardProvider(it, "Provider name") { it.name == card.apiName } == true
            } ?: return@withContext null
            val key = api to card.url
            inFlightDetails[key]?.let { return@withContext it.await() }
            val request = viewModelScope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
                detailsSlots.withPermit {
                    PluginManager.guardProvider(api, "Featured details") {
                        (APIRepository(api).load(card.url) as? Resource.Success)?.value
                    }
                }
            }
            val existing = inFlightDetails.putIfAbsent(key, request)
            if (existing != null) {
                request.cancel()
                existing.await()
            } else {
                request.invokeOnCompletion { inFlightDetails.remove(key, request) }
                request.await()
            }
        }
    }

    private suspend fun refreshCatalog(force: Boolean) = coroutineScope {
        val active = getApplication<Application>().filterProviderByPreferredMedia(hasHomePageIsRequired = false)
            .mapNotNull { api ->
                PluginManager.guardProvider(api, "Homepage discovery") {
                    if (api.supportedTypes.none { it in featureTypes }) null
                    else Triple(api.name, api, api.hasMainPage && api.mainPage.isNotEmpty())
                }
            }.distinctBy { it.first }
        val browseable = active.filter { it.third }
        val names = browseable.map { it.first }
        val cached = withContext(Dispatchers.IO) {
            browseable.associate { (name, api) -> name to readCache(api) }
        }
        val now = System.currentTimeMillis()
        val pending = browseable.filter { (name, _) ->
            force || name !in cachedThisSession ||
                cached[name]?.let { now - it.savedAt !in 0..REFRESH_INTERVAL } != false
        }
        val shelves = cached.mapValues { (name, stored) ->
            stored?.shelves.orEmpty().map { HomeShelf(name, it.label, it.cards) }
        }.toMutableMap()
        // Keep complete in-memory results when the same extension set is refreshed.
        _catalog.value.shelves.groupBy { it.provider }.forEach { (name, existing) ->
            if (cached[name] != null) shelves[name] = existing
        }
        _catalog.value = StreamXHomeState(
            providers = names,
            searchableOnly = active.filterNot { it.third }.map { it.first },
            shelves = names.flatMap { shelves[it].orEmpty() },
            loading = pending.isNotEmpty(),
        )

        var errors = 0
        pending.map { (name, api) ->
            async {
                val fresh = slots.withPermit {
                    withContext(Dispatchers.IO) {
                        PluginManager.guardProvider(api, "Homepage load") { fetch(api, name) }
                    }
                }
                if (fresh == null) {
                    errors++
                } else {
                    shelves[name] = fresh
                    cachedThisSession.add(name)
                }
                _catalog.update { it.copy(shelves = names.flatMap { name -> shelves[name].orEmpty() }) }
            }
        }.awaitAll()
        _catalog.update { it.copy(loading = false, failed = errors != 0) }
    }

    private suspend fun fetch(api: MainAPI, providerName: String): List<HomeShelf>? {
        val repository = APIRepository(api)
        // Use the provider's request scheduling, which honors sequential homepage implementations.
        val first = repository.getMainPage(1)
        val response = if (first is Resource.Failure && first.isNetworkError) {
            delay(750)
            repository.getMainPage(1)
        } else {
            first
        }
        val result = response as? Resource.Success ?: return null
        val shelves = result.value.filterNotNull().flatMap { page ->
            page.items.mapNotNull { shelf ->
                PluginManager.guardProvider(api, "Homepage shelf") {
                    val cards = shelf.list.asSequence().mapNotNull { response ->
                        PluginManager.guardProvider(api, "Homepage item") {
                            response.toCatalogCard(shelf.isHorizontalImages).takeIf {
                                (it.type == null || it.type in featureTypes) &&
                                    it.name.isNotBlank() && it.url.isNotBlank()
                            }
                        }
                    }.distinctBy { it.identity }.take(36).toList()
                    cards.takeIf { it.isNotEmpty() }?.let { HomeShelf(providerName, shelf.name, it) }
                }
            }
        }.take(24)
        writeCache(api, shelves)
        return shelves
    }

    private fun stamp(api: MainAPI): String = listOf(
        api.name, api.mainUrl, api.lang, api.sourcePlugin,
        api.sourcePlugin?.let { File(it).lastModified() },
    ).joinToString("\u0000")

    private fun cacheFile(api: MainAPI) = AtomicFile(File(cacheDir, api.name.hashCode().toUInt().toString(16) + ".json"))

    private fun readCache(api: MainAPI): StoredCatalog? = runCatching {
        val cache = Json.decodeFromString<StoredCatalog>(cacheFile(api).readFully().decodeToString())
        check(cache.stamp == stamp(api) && System.currentTimeMillis() - cache.savedAt in 0..CACHE_LIFETIME)
        cache.copy(shelves = cache.shelves.filter { it.cards.isNotEmpty() })
    }.getOrNull()

    private fun writeCache(api: MainAPI, shelves: List<HomeShelf>) {
        runCatching {
            cacheDir.mkdirs()
            val stored = StoredCatalog(stamp(api), System.currentTimeMillis(), shelves.map { shelf ->
                StoredShelf(shelf.label, shelf.cards.filter { it.posterHeaders.isNullOrEmpty() })
            })
            val file = cacheFile(api)
            val stream = file.startWrite()
            try {
                stream.write(Json.encodeToString(stored).encodeToByteArray())
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
        }
    }
}

private fun SearchResponse.toCatalogCard(horizontal: Boolean) = CatalogCard(
    name = name,
    url = url,
    apiName = apiName,
    type = type,
    posterUrl = posterUrl,
    year = when (this) {
        is MovieSearchResponse -> year
        is TvSeriesSearchResponse -> year
        is AnimeSearchResponse -> year
        else -> null
    },
    horizontal = horizontal,
    score = score,
    quality = quality,
    id = id,
    posterHeaders = posterHeaders?.mapNotNull { (name, value) ->
        if (name.isBlank() || name.any { it <= ' ' || it >= '\u007f' } ||
            value.any { it < ' ' && it != '\t' || it == '\u007f' }
        ) null else name to value
    }?.toMap(),
)
