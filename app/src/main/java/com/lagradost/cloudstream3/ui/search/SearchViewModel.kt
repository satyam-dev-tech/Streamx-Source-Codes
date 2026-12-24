package com.lagradost.cloudstream3.ui.search

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lagradost.cloudstream3.APIHolder.apis
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getKey
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getKeys
import com.lagradost.cloudstream3.CloudStreamApp.Companion.setKey
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.mvvm.Resource
import com.lagradost.cloudstream3.mvvm.launchSafe
import com.lagradost.cloudstream3.ui.APIRepository
import com.lagradost.cloudstream3.ui.home.HomeViewModel
import com.lagradost.cloudstream3.utils.Coroutines.ioSafe
import com.lagradost.cloudstream3.utils.DataStoreHelper.currentAccount
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


data class ExpandableSearchList(
    var list: List<SearchResponse>, var currentPage: Int, var hasNext: Boolean,
)

const val SEARCH_HISTORY_KEY = "search_history"

class SearchViewModel : ViewModel() {
    private val _searchResponse: MutableLiveData<Resource<ExpandableSearchList>> =
        MutableLiveData()
    val searchResponse: LiveData<Resource<ExpandableSearchList>> get() = _searchResponse

    private val _currentSearch: MutableLiveData<Map<String, ExpandableSearchList>> =
        MutableLiveData()
    val currentSearch: LiveData<Map<String, ExpandableSearchList>> get() = _currentSearch

    private val _currentHistory: MutableLiveData<List<SearchHistoryItem>> = MutableLiveData()
    val currentHistory: LiveData<List<SearchHistoryItem>> get() = _currentHistory

    private val _searchSuggestions: MutableLiveData<List<String>> = MutableLiveData()
    val searchSuggestions: LiveData<List<String>> get() = _searchSuggestions

    private var suggestionJob: Job? = null

    private var repos = apis.withLock { apis.map { APIRepository(it) } }

    fun clearSearch() {
        _searchResponse.postValue(Resource.Success(ExpandableSearchList(emptyList(), 0, false)))
        _currentSearch.postValue(emptyMap())
        expandableSearches.clear()
    }

    var lastQuery: String? = null

    /** Save which providers can searched again and which search result page they are on.
     * Maps provider name to search list.
     * @see [HomeViewModel.expandable] */
    private val expandableSearches: MutableMap<String, ExpandableSearchList> = mutableMapOf()

    internal var restoredQueryText = ""
    private var currentSearchIndex = 0
    private var onGoingSearch: Job? = null
    private val providerSlots = Semaphore(4)

    fun reloadRepos() {
        repos = apis.withLock { apis.map { APIRepository(it) } }
    }

    fun searchAndCancel(
        query: String,
        providersActive: Set<String> = setOf(),
        ignoreSettings: Boolean = false,
        isQuickSearch: Boolean = false,
    ) {
        currentSearchIndex++
        onGoingSearch?.cancel()
        onGoingSearch = search(query, providersActive, ignoreSettings, isQuickSearch)
    }

    fun updateHistory() = ioSafe {
        val items = getKeys("$currentAccount/$SEARCH_HISTORY_KEY")?.mapNotNull {
            getKey<SearchHistoryItem>(it)
        }?.sortedByDescending { it.searchedAt } ?: emptyList()
        _currentHistory.postValue(items)
    }

    /**
     * Fetches search suggestions with debouncing.
     * Waits 300ms before making the API call to avoid too many requests.
     * 
     * @param query The search query to get suggestions for
     */
    fun fetchSuggestions(query: String) {
        suggestionJob?.cancel()
        
        if (query.isBlank() || query.length < 2) {
            _searchSuggestions.postValue(emptyList())
            return
        }
        
        suggestionJob = ioSafe {
            delay(300) // Debounce
            val suggestions = SearchSuggestionApi.getSuggestions(query)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            _searchSuggestions.postValue(suggestions)
        }
    }

    /**
     * Clears the current search suggestions.
     */
    fun clearSuggestions() {
        suggestionJob?.cancel()
        _searchSuggestions.postValue(emptyList())
    }

    private val lock: MutableSet<String> = mutableSetOf()

    // ExpandableHomepageList because the home adapter is reused in the search fragment
    suspend fun expandAndReturn(name: String): HomeViewModel.ExpandableHomepageList? =
        withContext(Dispatchers.Main.immediate) {
            val query = lastQuery ?: return@withContext null
            val index = currentSearchIndex
            val repo = repos.find { it.name == name } ?: return@withContext null
            val current = expandableSearches[name] ?: return@withContext null
            if (!current.hasNext || !lock.add(name)) return@withContext null
            try {
                val nextPage = current.currentPage + 1
                val next = providerSlots.withPermit {
                    withContext(Dispatchers.IO) { repo.search(query, nextPage) }
                }
                if (currentSearchIndex != index || expandableSearches[name] !== current) return@withContext null
                val item = if (next is Resource.Success) {
                    ExpandableSearchList(
                        (current.list + next.value.items).distinctBy { it.url },
                        nextPage,
                        next.value.hasNext,
                    )
                } else current.copy(hasNext = false)
                expandableSearches[name] = item
                val snapshot = expandableSearches.toMap()
                _currentSearch.value = snapshot
                val results = withContext(Dispatchers.Default) { bundleSearch(snapshot) }
                if (currentSearchIndex != index) return@withContext null
                _searchResponse.value = Resource.Success(results)
                HomeViewModel.ExpandableHomepageList(HomePageList(name, item.list), item.currentPage, item.hasNext)
            } finally {
                lock.remove(name)
            }
        }

    private fun bundleSearch(lists: Map<String, ExpandableSearchList>): ExpandableSearchList {
        if (lists.size == 1) {
            val result = lists.values.first()
            return ExpandableSearchList(result.list.distinctBy { it.apiName to it.url }, 1, result.hasNext)
        }

        val list = ArrayList<SearchResponse>()
        val nestedList =
            lists.map { it.value.list }

        // I do it this way to move the relevant search results to the top
        var index = 0
        while (true) {
            var added = 0
            for (sublist in nestedList) {
                if (sublist.size > index) {
                    list.add(sublist[index])
                    added++
                }
            }
            if (added == 0) break
            index++
        }

        return ExpandableSearchList(list.distinctBy { it.apiName to it.url }, 1, false)
    }

    private fun search(
        query: String,
        providersActive: Set<String>,
        ignoreSettings: Boolean = false,
        isQuickSearch: Boolean = false,
    ) =
        viewModelScope.launchSafe {
            val currentIndex = currentSearchIndex
            if (query.length <= 1) {
                clearSearch()
                return@launchSafe
            }

            if (!isQuickSearch) {
                val key = query.hashCode().toString()
                setKey(
                    "$currentAccount/$SEARCH_HISTORY_KEY",
                    key,
                    SearchHistoryItem(
                        searchedAt = System.currentTimeMillis(),
                        searchText = query,
                        type = emptyList(), // TODO implement tv type
                        key = key,
                    )
                )
            }

            _searchResponse.postValue(Resource.Loading())
            _currentSearch.postValue(emptyMap())
            expandableSearches.clear()

            lastQuery = query

            val providers = repos.filter { provider ->
                (ignoreSettings || providersActive.isEmpty() || provider.name in providersActive) &&
                    (!isQuickSearch || provider.hasQuickSearch)
            }
            coroutineScope {
                providers.forEach { provider ->
                    launch {
                        val result = providerSlots.withPermit {
                            withContext(Dispatchers.IO) {
                                if (isQuickSearch) provider.quickSearch(query) else provider.search(query, 1)
                            }
                        }
                        if (currentSearchIndex == currentIndex && result is Resource.Success) {
                            expandableSearches[provider.name] =
                                ExpandableSearchList(result.value.items, 1, result.value.hasNext)
                            _currentSearch.value = expandableSearches.toMap()
                        }
                    }
                }
            }
            if (currentSearchIndex != currentIndex) return@launchSafe
            val snapshot = expandableSearches.toMap()
            _currentSearch.value = snapshot
            val results = withContext(Dispatchers.Default) { bundleSearch(snapshot) }
            if (currentSearchIndex == currentIndex) _searchResponse.value = Resource.Success(results)

        }
}
