package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StreamXApp
import com.example.data.local.SearchHistoryEntity
import com.example.extension.ProviderSearchReport
import com.example.extension.ProviderState
import com.example.extension.SearchUpdate
import com.example.model.ContentType
import com.example.model.MediaItem
import com.example.ui.components.IosGlassChip
import com.example.ui.components.IosGroupedCard
import com.example.ui.components.IosInsetDivider
import com.example.ui.components.IosLargeTitleHeader
import com.example.ui.components.IosSectionLabel
import com.example.ui.components.MediaPosterCard
import com.example.ui.theme.IosBlue
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXGreen
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class ProviderSearchSection(
    val providerId: String,
    val providerName: String,
    val items: List<MediaItem>,
    val latencyMs: Long
)

@Composable
fun SearchScreen(
    onNavigateToDetails: (String) -> Unit
) {
    val app = StreamXApp.instance
    val coroutineScope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var providerSections by remember { mutableStateOf<List<ProviderSearchSection>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var reports by remember { mutableStateOf<List<ProviderSearchReport>>(emptyList()) }
    var completedProviders by remember { mutableIntStateOf(0) }
    var totalProvidersQueried by remember { mutableIntStateOf(0) }
    var showEmptyProviders by remember { mutableStateOf(false) }

    val recentSearches by app.database.searchHistoryDao().getRecentSearches()
        .collectAsState(initial = emptyList())

    val statuses by app.extensionManager.providerStatuses
        .collectAsState(initial = emptyMap())

    val registeredProviders = remember(statuses) {
        statuses.values.filter { it.state == ProviderState.REGISTERED && it.isSearchable }
    }

    val categories = remember { listOf(null) + ContentType.entries.toList() }
    var selectedCategory by remember { mutableStateOf<ContentType?>(null) }
    var selectedProviderId by remember { mutableStateOf<String?>(null) }

    fun runSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        searchJob?.cancel()
        hasSearched = true
        isSearching = true
        searchResults = emptyList()
        providerSections = emptyList()
        reports = emptyList()
        completedProviders = 0
        showEmptyProviders = false
        totalProvidersQueried = if (selectedProviderId != null) 1 else registeredProviders.size

        searchJob = coroutineScope.launch {
            app.database.searchHistoryDao().insertSearch(SearchHistoryEntity(query = trimmed))
            try {
                app.extensionManager.searchStreaming(
                    query = trimmed,
                    filterType = selectedCategory,
                    providerFilter = selectedProviderId?.let { setOf(it) }
                ).collect { update ->
                    when (update) {
                        is SearchUpdate.ProviderStarted -> Unit
                        is SearchUpdate.ProviderFinished -> {
                            completedProviders += 1
                            reports = reports + update.report
                            if (update.items.isNotEmpty()) {
                                val distinctItems = update.items.distinctBy { it.id }
                                searchResults = (searchResults + distinctItems).distinctBy { it.id }
                                val section = ProviderSearchSection(
                                    providerId = update.report.providerId,
                                    providerName = update.report.providerName,
                                    items = distinctItems,
                                    latencyMs = update.report.latencyMs
                                )
                                // CloudStream-style live section streaming (sorted as results arrive).
                                providerSections = (providerSections.filterNot { it.providerId == section.providerId } + section)
                                    .sortedByDescending { it.items.size }
                            }
                        }
                        is SearchUpdate.Completed -> {
                            reports = update.reports
                            isSearching = false
                        }
                    }
                }
            } finally {
                isSearching = false
            }
        }
    }

    LaunchedEffect(searchQuery, selectedCategory, selectedProviderId) {
        val trimmed = searchQuery.trim()
        if (trimmed.length >= 2) {
            delay(360)
            runSearch(trimmed)
        } else if (trimmed.isEmpty()) {
            searchJob?.cancel()
            hasSearched = false
            searchResults = emptyList()
            providerSections = emptyList()
            reports = emptyList()
            isSearching = false
        }
    }

    val catalogSuggestions = remember {
        listOf("Action", "Anime", "Comedy", "Drama", "Sci-Fi", "Thriller")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
            .statusBarsPadding()
    ) {
        IosLargeTitleHeader(title = "Search")

        // Authentic iOS pill UISearchBar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Movies, Shows, ${registeredProviders.size} provider(s)",
                        color = StreamXTextMuted,
                        fontSize = 15.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = null,
                        tint = StreamXTextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            searchJob?.cancel()
                            searchQuery = ""
                            hasSearched = false
                            searchResults = emptyList()
                            providerSections = emptyList()
                        }) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x55EBEBF5)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = "Clear search",
                                    tint = Color.Black,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(searchQuery) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0x44FFFFFF),
                    unfocusedBorderColor = Color(0x1CFFFFFF),
                    focusedContainerColor = StreamXSurface,
                    unfocusedContainerColor = StreamXSurface,
                    focusedTextColor = StreamXTextPrimary,
                    unfocusedTextColor = StreamXTextPrimary,
                    cursorColor = IosBlue
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_text_input")
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            items(categories) { category ->
                IosGlassChip(
                    label = category?.label ?: "All Types",
                    isSelected = selectedCategory == category,
                    onClick = { selectedCategory = category }
                )
            }
        }

        if (registeredProviders.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                item {
                    IosGlassChip(
                        label = "All Providers (${registeredProviders.size})",
                        isSelected = selectedProviderId == null,
                        selectedBgColor = IosBlue,
                        selectedTextColor = Color.White,
                        onClick = { selectedProviderId = null }
                    )
                }
                items(registeredProviders, key = { it.providerId }) { status ->
                    val isSelected = selectedProviderId == status.providerId
                    IosGlassChip(
                        label = status.name,
                        isSelected = isSelected,
                        selectedBgColor = IosBlue,
                        selectedTextColor = Color.White,
                        onClick = { selectedProviderId = if (isSelected) null else status.providerId }
                    )
                }
            }
        }

        if (isSearching) {
            LinearProgressIndicator(
                progress = {
                    if (totalProvidersQueried == 0) 0f
                    else (completedProviders.toFloat() / totalProvidersQueried.toFloat()).coerceIn(0f, 1f)
                },
                color = IosBlue,
                trackColor = StreamXSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        when {
            registeredProviders.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Extension,
                            contentDescription = null,
                            tint = StreamXTextMuted,
                            modifier = Modifier.size(46.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "No Registered Providers",
                            color = StreamXTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Add a repository in Settings → Extensions to enable global search.",
                            color = StreamXTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            hasSearched && !isSearching && searchResults.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(StreamXSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = StreamXTextSecondary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No Results for \"$searchQuery\"",
                            color = StreamXTextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${totalProvidersQueried} provider(s) returned 0 matches.",
                            color = StreamXTextSecondary,
                            fontSize = 13.sp
                        )

                        if (reports.any { !it.isSuccessful }) {
                            Spacer(modifier = Modifier.height(14.dp))
                            reports.filter { !it.isSuccessful }.forEach { report ->
                                Surface(
                                    color = StreamXRed.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(0.5.dp, StreamXRed.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.WarningAmber,
                                            contentDescription = null,
                                            tint = StreamXRed,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${report.providerName}: ${report.errorMessage ?: "failed"}",
                                            color = StreamXTextPrimary,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = { runSearch(searchQuery) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.testTag("retry_search_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry Search", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }

            // Single provider selected -> Full 3-column CloudStream drill-down grid
            selectedProviderId != null && searchResults.isNotEmpty() -> {
                val activeProviderName = providerSections.firstOrNull { it.providerId == selectedProviderId }?.providerName
                    ?: registeredProviders.firstOrNull { it.providerId == selectedProviderId }?.name
                    ?: "Provider"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$activeProviderName · ${searchResults.size}" +
                            if (isSearching) " · Searching…" else "",
                        color = StreamXTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "All Providers",
                        color = IosBlue,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedProviderId = null }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(searchResults, key = { it.id }) { item ->
                        MediaPosterCard(
                            item = item,
                            cardWidth = null,
                            onClick = { onNavigateToDetails(item.id) }
                        )
                    }
                }
            }

            // CloudStream 3-style grouped search: horizontal scrolling rows per provider!
            providerSections.isNotEmpty() -> {
                val emptyOrFailedReports = remember(reports) {
                    reports.filter { it.resultCount == 0 || !it.isSuccessful }
                }

                LazyColumn(
                    contentPadding = PaddingValues(top = 4.dp, bottom = 112.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "search_summary_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${searchResults.size} Results" +
                                    if (isSearching) " · $completedProviders/$totalProvidersQueried" else "",
                                color = StreamXTextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${providerSections.size} provider(s)",
                                color = StreamXGreen,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    items(providerSections, key = { it.providerId }) { section ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // CloudStream provider row header (tappable to expand full 3-col grid)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedProviderId = section.providerId }
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = section.providerName,
                                    color = StreamXTextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = StreamXSurface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(0.5.dp, Color(0x22FFFFFF))
                                ) {
                                    Text(
                                        text = "${section.items.size}",
                                        color = StreamXTextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                Text(
                                    text = "See All",
                                    color = IosBlue,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "See all from ${section.providerName}",
                                    tint = IosBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Horizontal scrolling poster row for this provider
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(section.items, key = { it.id }) { item ->
                                    MediaPosterCard(
                                        item = item,
                                        cardWidth = 114.dp,
                                        onClick = { onNavigateToDetails(item.id) }
                                    )
                                }
                            }
                        }
                    }

                    // Collapsible footer for providers with 0 matches or errors
                    if (!isSearching && emptyOrFailedReports.isNotEmpty()) {
                        item(key = "empty_providers_footer") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(StreamXSurface)
                                        .clickable { showEmptyProviders = !showEmptyProviders }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${emptyOrFailedReports.size} other provider(s) had no results",
                                        color = StreamXTextSecondary,
                                        fontSize = 12.5.sp
                                    )
                                    Icon(
                                        imageVector = if (showEmptyProviders) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = StreamXTextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (showEmptyProviders) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    emptyOrFailedReports.forEach { rep ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 6.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = rep.providerName,
                                                color = StreamXTextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = if (!rep.isSuccessful) (rep.errorMessage ?: "Failed") else "0 matches",
                                                color = if (!rep.isSuccessful) StreamXRed else StreamXTextMuted,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp)
                ) {
                    if (recentSearches.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.History,
                                    contentDescription = null,
                                    tint = StreamXTextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "RECENT",
                                    color = StreamXTextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.5.sp
                                )
                            }
                            Text(
                                text = "Clear",
                                color = IosBlue,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.clickable {
                                    coroutineScope.launch {
                                        app.database.searchHistoryDao().clearAllSearches()
                                    }
                                }
                            )
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 18.dp)
                        ) {
                            items(recentSearches, key = { it.id }) { history ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(17.dp))
                                        .background(StreamXSurface)
                                        .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(17.dp))
                                        .padding(start = 13.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
                                ) {
                                    Text(
                                        text = history.query,
                                        color = StreamXTextPrimary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clickable {
                                            searchQuery = history.query
                                            runSearch(history.query)
                                        }
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove",
                                        tint = StreamXTextMuted,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable {
                                                coroutineScope.launch {
                                                    app.database.searchHistoryDao().deleteSearch(history.query)
                                                }
                                            }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    IosSectionLabel(text = "Explore Categories", modifier = Modifier.padding(start = 0.dp))
                    IosGroupedCard {
                        catalogSuggestions.forEachIndexed { index, suggestion ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        searchQuery = suggestion
                                        runSearch(suggestion)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.TrendingUp,
                                    contentDescription = null,
                                    tint = IosBlue,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    suggestion,
                                    color = StreamXTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                            if (index < catalogSuggestions.lastIndex) {
                                IosInsetDivider(startIndent = 45.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}
