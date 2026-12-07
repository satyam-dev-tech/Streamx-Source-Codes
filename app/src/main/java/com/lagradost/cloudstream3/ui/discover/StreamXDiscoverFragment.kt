package com.lagradost.cloudstream3.ui.discover

import android.os.Bundle
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import androidx.lifecycle.ViewModel
import androidx.navigation.fragment.findNavController
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.lagradost.cloudstream3.APIHolder.apis
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.ui.glass.GlassAction
import com.lagradost.cloudstream3.ui.glass.GlassMotion
import com.lagradost.cloudstream3.ui.glass.streamXDockClearance
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.ui.APIRepository
import com.lagradost.cloudstream3.utils.AppContextUtils.loadSearchResult
import com.lagradost.cloudstream4.compose.CloudStreamThemeAppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class StreamXDiscoverFragment : Fragment() {
    private val catalog by activityViewModels<DiscoverCatalogViewModel>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        ComposeView(requireContext()).apply {
            id = R.id.streamx_discover_content
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                CloudStreamThemeAppSettings {
                    Discover(
                        catalog = catalog,
                        manageProviders = {
                            findNavController().navigate(R.id.action_navigation_global_to_navigation_settings_extensions)
                        },
                        open = { activity.loadSearchResult(it) },
                    )
                }
            }
        }
}

internal data class DiscoverCatalogPage(
    val page: Int,
    val items: List<SearchResponse>,
    val hasMore: Boolean,
)

internal class DiscoverFilterKey(
    private val items: List<SearchResponse>,
    private val types: Set<TvType>,
    private val year: Int?,
    private val rating: Int,
) {
    // Catalog pages publish immutable list snapshots. Cache by snapshot identity
    // rather than hashing every poster on the UI thread when Discover is reopened.
    override fun equals(other: Any?): Boolean = other is DiscoverFilterKey &&
        items === other.items && types == other.types && year == other.year && rating == other.rating

    override fun hashCode(): Int {
        var hash = System.identityHashCode(items)
        hash = 31 * hash + types.hashCode()
        hash = 31 * hash + (year ?: 0)
        return 31 * hash + rating
    }
}
internal data class DiscoverFiltered(
    val years: List<Int>, val items: List<SearchResponse>,
)

internal class DiscoverCatalogViewModel : ViewModel() {
    val filtered = LruCache<DiscoverFilterKey, DiscoverFiltered>(8)

    private val shelves = object : LruCache<Pair<MainAPI, Int>, DiscoverCatalogPage>(1_200) {
        override fun sizeOf(key: Pair<MainAPI, Int>, value: DiscoverCatalogPage) = value.items.size + 1
    }
    private var revision = PluginManager.providerRevision.value
    private val requests = mutableMapOf<Triple<MainAPI, Int, Int>, Deferred<DiscoverCatalogPage?>>()

    private fun synchronizeProviders() {
        val current = PluginManager.providerRevision.value
        if (current == revision) return
        revision = current
        requests.values.forEach { it.cancel() }
        requests.clear()
        shelves.evictAll()
        filtered.evictAll()
    }

    fun cached(provider: MainAPI, category: Int): DiscoverCatalogPage? {
        synchronizeProviders()
        return shelves.get(provider to category)
    }

    suspend fun load(provider: MainAPI, category: Int, page: Int): DiscoverCatalogPage? {
        synchronizeProviders()
        val key = Triple(provider, category, page)
        val cached = shelves.get(provider to category)
        if (cached != null && cached.page >= page) return cached
        val existing = requests[key]
        val request = existing ?: viewModelScope.async {
            val generation = revision
            val result = withContext(Dispatchers.IO) {
                val repository = APIRepository(provider)
                if (page > 1) repository.waitForHomeDelay()
                val response = repository.getMainPage(page, category)
                if (response !is Resource.Success) return@withContext null
                val sections = response.value.filterNotNull()
                DiscoverCatalogPage(page,
                    (cached?.items.orEmpty() + sections.flatMap { section ->
                        section.items.flatMap { it.list }
                    }).distinctBy { it.apiName to it.url },
                    sections.any { it.hasNext })
            }
            if (generation == PluginManager.providerRevision.value && result != null) {
                shelves.put(provider to category, result)
            }
            result
        }.also { requests[key] = it }
        try {
            return request.await()
        } finally {
            if (request.isCompleted && requests[key] === request) requests.remove(key)
        }
    }

}

private val movies = setOf(TvType.Movie, TvType.AnimeMovie)
private val series = setOf(TvType.TvSeries, TvType.AsianDrama, TvType.Anime, TvType.Cartoon, TvType.OVA)

@Composable
private fun Discover(catalog: DiscoverCatalogViewModel, manageProviders: () -> Unit, open: (SearchResponse) -> Unit) {
    var shows by rememberSaveable { mutableStateOf(false) }
    var providerName by rememberSaveable { mutableStateOf<String?>(null) }
    var minRating by rememberSaveable { mutableIntStateOf(0) }
    val types = if (shows) series else movies
    val revision by PluginManager.providerRevision.collectAsStateWithLifecycle()
    val activeProviders = remember(revision) { apis.toList() }
    val reduced = GlassMotion.reduced(LocalContext.current)
    val providers = remember(activeProviders, types) {
        activeProviders.filter { api ->
            PluginManager.isProviderReady(api) && PluginManager.guardProvider(api, "Discover catalog") {
                api.hasMainPage && api.mainPage.isNotEmpty() && api.supportedTypes.any { it in types }
            } == true
        }.distinctBy { it.name }
    }
    val provider = providers.firstOrNull { it.name == providerName } ?: providers.firstOrNull()

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .statusBarsPadding().padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.streamx_brand),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(stringResource(R.string.streamx_discover), style = MaterialTheme.typography.displaySmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(!shows, { shows = false }, label = { Text(stringResource(R.string.streamx_movies)) }) }
            item { FilterChip(shows, { shows = true }, label = { Text(stringResource(R.string.streamx_series)) }) }
            item { FilterChip(minRating == 7, { minRating = if (minRating == 7) 0 else 7 }, label = { Text(stringResource(R.string.streamx_rating_filter)) }) }
        }
        if (provider == null) {
            Text(stringResource(R.string.streamx_no_catalog), Modifier.padding(vertical = 16.dp))
            GlassAction(stringResource(R.string.streamx_manage_extensions), reduced, onClick = manageProviders)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(providers) { _, api ->
                    FilterChip(
                        selected = api.name == provider.name,
                        onClick = { providerName = api.name },
                        label = { Text(listOf(api.name, api.lang).filter { it.isNotBlank() }.joinToString(" · ")) },
                    )
                }
            }
            key(provider.name, shows) {
                val repository = remember(provider) { APIRepository(provider) }
                Catalog(provider, repository, catalog, types, minRating, open)
            }
        }
    }
}

@Composable
private fun Catalog(
    provider: MainAPI,
    repository: APIRepository,
    catalog: DiscoverCatalogViewModel,
    types: Set<TvType>,
    minRating: Int,
    open: (SearchResponse) -> Unit,
) {
    var category by rememberSaveable { mutableIntStateOf(0) }
    if (category !in repository.mainPage.indices) {
        LaunchedEffect(repository, category) { category = 0 }
        return
    }
    key(category) {
        val revision by PluginManager.providerRevision.collectAsStateWithLifecycle()
        val cacheKey = Triple(provider, category, revision)
        val cached = remember(cacheKey) { catalog.cached(provider, category) }
        var page by remember(cacheKey) { mutableIntStateOf(cached?.page ?: 1) }
        var retry by remember(cacheKey) { mutableIntStateOf(0) }
        var results by remember(cacheKey) { mutableStateOf(cached?.items.orEmpty()) }
        var more by remember(cacheKey) { mutableStateOf(cached?.hasMore ?: false) }
        var loading by remember(cacheKey) { mutableStateOf(cached == null) }
        var error by remember(cacheKey) { mutableStateOf(false) }
        LaunchedEffect(cacheKey, page, retry) {
            if (cached?.page == page && retry == 0) return@LaunchedEffect
            loading = true
            error = false
            val response = catalog.load(provider, category, page)
            if (response != null) {
                results = response.items
                more = response.hasMore
            } else error = true
            loading = false
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(repository.mainPage) { index, entry ->
                FilterChip(category == index, { category = index }, label = { Text(entry.name) })
            }
        }
        var year by rememberSaveable { mutableStateOf<Int?>(null) }
        val filterKey = remember(results, types, year, minRating) {
            DiscoverFilterKey(results, types, year, minRating)
        }
        val cachedFilter = remember(filterKey) { catalog.filtered.get(filterKey) }
        val projection by produceState(
            cachedFilter ?: DiscoverFiltered(emptyList(), results),
            filterKey,
        ) {
            value = cachedFilter ?: withContext(Dispatchers.Default) {
                val matching = results.filter { it.type in types }
                DiscoverFiltered(
                    matching.mapNotNull { it.releaseYear }.distinct().sortedDescending(),
                    matching.filter {
                        (year == null || it.releaseYear == year) &&
                            (minRating == 0 || (it.score?.toFloat() ?: 0f) >= minRating)
                    },
                )
            }.also { catalog.filtered.put(filterKey, it) }
        }
        val years = projection.years
        if (years.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(year == null, { year = null }, label = {
                        Text(stringResource(R.string.streamx_all_years))
                    })
                }
                itemsIndexed(years) { _, option ->
                    FilterChip(year == option, { year = option }, label = { Text(option.toString()) })
                }
            }
        }
        val visible = projection.items
        val gridState = rememberLazyGridState()
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(118.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = streamXDockClearance() + 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(visible, key = { it.url }) { item -> Poster(item) { open(item) } }
            item(span = { GridItemSpan(maxLineSpan) }) {
                when {
                    loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    error -> OutlinedButton({ retry++ }) { Text(stringResource(R.string.streamx_catalog_retry)) }
                    more -> OutlinedButton({ loading = true; page++ }) { Text(stringResource(R.string.streamx_catalog_more)) }
                    visible.isEmpty() -> Text(stringResource(R.string.streamx_catalog_empty))
                }
            }
        }
    }
}

private val SearchResponse.releaseYear: Int?
    get() = when (this) {
        is MovieSearchResponse -> year
        is TvSeriesSearchResponse -> year
        is AnimeSearchResponse -> year
        else -> null
    }

@Composable
private fun Poster(item: SearchResponse, open: () -> Unit) {
    val context = LocalContext.current
    val request = remember(context, item.posterUrl, item.posterHeaders) {
        val headers = NetworkHeaders.Builder()
        item.posterHeaders.orEmpty().forEach { (name, value) -> headers[name] = value }
        ImageRequest.Builder(context).data(item.posterUrl).httpHeaders(headers.build()).build()
    }
    Surface(
        modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = open),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(0.69f),
            )
            Column(Modifier.padding(10.dp)) {
                Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    item.apiName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
