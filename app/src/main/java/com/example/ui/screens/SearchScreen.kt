package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StreamXApp
import com.example.data.local.SearchHistoryEntity
import com.example.extension.ProviderState
import com.example.extension.ProviderSearchReport
import com.example.extension.SearchUpdate
import com.example.model.ContentType
import com.example.model.MediaItem
import com.example.ui.components.MediaPosterCard
import com.example.ui.theme.StreamXBorder
import com.example.ui.theme.StreamXCyan
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXGreen
import com.example.ui.theme.StreamXPurple
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    onNavigateToDetails: (String) -> Unit
) {
    val app = StreamXApp.instance
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var searchErrorMessage by remember { mutableStateOf<String?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var reports by remember { mutableStateOf<List<ProviderSearchReport>>(emptyList()) }
    var completedProviders by remember { mutableStateOf(0) }
    var totalProvidersQueried by remember { mutableStateOf(0) }

    val recentSearches by app.database.searchHistoryDao().getRecentSearches()
        .collectAsState(initial = emptyList())

    val statuses by app.extensionManager.providerStatuses
        .collectAsState(initial = emptyMap())

    val registeredProviders = remember(statuses) {
        statuses.values.filter { it.state == ProviderState.REGISTERED && it.isSearchable }
    }

    val categories = listOf(null) + ContentType.entries.toList()
    var selectedCategory by remember { mutableStateOf<ContentType?>(null) }
    var selectedProviderId by remember { mutableStateOf<String?>(null) }

    fun runSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        searchJob?.cancel()
        hasSearched = true
        isSearching = true
        searchErrorMessage = null
        searchResults = emptyList()
        reports = emptyList()
        completedProviders = 0
        totalProvidersQueried = registeredProviders.size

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
                            // Results appear as each provider answers.
                            searchResults = (searchResults + update.items).distinctBy { it.id }
                        }
                        is SearchUpdate.Completed -> {
                            reports = update.reports
                            isSearching = false
                        }
                    }
                }
            } catch (e: Exception) {
                searchErrorMessage = e.message ?: "Search failed"
                isSearching = false
            } finally {
                isSearching = false
            }
        }
    }

    // Debounced automatic search while typing.
    LaunchedEffect(searchQuery, selectedCategory, selectedProviderId) {
        val trimmed = searchQuery.trim()
        if (trimmed.length >= 2) {
            delay(400)
            runSearch(trimmed)
        } else if (trimmed.isEmpty()) {
            searchJob?.cancel()
            hasSearched = false
            searchResults = emptyList()
            reports = emptyList()
            isSearching = false
        }
    }

    val catalogSuggestions = remember {
        listOf("Sintel", "Big Buck Bunny", "Tears of Steel", "His Girl Friday")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
            .statusBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Search across ${registeredProviders.size} active provider(s)…",
                        color = StreamXTextMuted,
                        fontSize = 13.sp
                    )
                },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = StreamXCyan, modifier = Modifier.size(20.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            searchJob?.cancel()
                            searchQuery = ""
                            hasSearched = false
                            searchResults = emptyList()
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = StreamXTextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(searchQuery) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = StreamXCyan,
                    unfocusedBorderColor = StreamXBorder,
                    focusedContainerColor = StreamXSurface,
                    unfocusedContainerColor = StreamXSurface,
                    focusedTextColor = StreamXTextPrimary,
                    unfocusedTextColor = StreamXTextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_text_input")
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            items(categories) { category ->
                val isSelected = selectedCategory == category
                Surface(
                    color = if (isSelected) StreamXCyan else StreamXSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(0.5.dp, if (isSelected) StreamXCyan else StreamXBorder),
                    modifier = Modifier.clickable { selectedCategory = category }
                ) {
                    Text(
                        text = category?.label ?: "All types",
                        color = if (isSelected) StreamXDarkBg else StreamXTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (registeredProviders.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                item {
                    val isAll = selectedProviderId == null
                    Surface(
                        color = if (isAll) StreamXPurple else StreamXSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.5.dp, if (isAll) StreamXPurple else StreamXBorder),
                        modifier = Modifier.clickable { selectedProviderId = null }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                Icons.Default.Extension,
                                contentDescription = null,
                                tint = if (isAll) Color.White else StreamXCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "All providers (${registeredProviders.size})",
                                color = if (isAll) Color.White else StreamXTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                items(registeredProviders, key = { it.providerId }) { status ->
                    val isSelected = selectedProviderId == status.providerId
                    Surface(
                        color = if (isSelected) StreamXCyan else StreamXSurfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.5.dp, if (isSelected) StreamXCyan else StreamXBorder),
                        modifier = Modifier.clickable {
                            selectedProviderId = if (isSelected) null else status.providerId
                        }
                    ) {
                        Text(
                            text = status.name,
                            color = if (isSelected) StreamXDarkBg else StreamXTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        if (isSearching) {
            LinearProgressIndicator(
                progress = {
                    if (totalProvidersQueried == 0) 0f
                    else (completedProviders.toFloat() / totalProvidersQueried.toFloat()).coerceIn(0f, 1f)
                },
                color = StreamXCyan,
                trackColor = StreamXSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        when {
            registeredProviders.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Extension, contentDescription = null, tint = StreamXTextMuted, modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "No registered search providers",
                            color = StreamXTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "StreamX only searches providers that were initialized successfully. " +
                                "Add a repository that declares StreamX JSON endpoints, or enable the built-in catalogue " +
                                "in Settings → Extensions.",
                            color = StreamXTextMuted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            hasSearched && !isSearching && searchResults.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(StreamXSurfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = StreamXCyan, modifier = Modifier.size(30.dp))
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No provider returned results for \"$searchQuery\"",
                            color = StreamXTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${registeredProviders.size} provider(s) were queried and answered with 0 results.",
                            color = StreamXTextMuted,
                            fontSize = 12.sp
                        )

                        if (reports.any { !it.isSuccessful }) {
                            Spacer(modifier = Modifier.height(14.dp))
                            reports.filter { !it.isSuccessful }.forEach { report ->
                                Surface(
                                    color = StreamXRed.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(0.5.dp, StreamXRed.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                ) {
                                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = StreamXRed, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${report.providerName}: ${report.errorMessage ?: "failed"}",
                                            color = StreamXTextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = { runSearch(searchQuery) },
                            colors = ButtonDefaults.buttonColors(containerColor = StreamXCyan, contentColor = StreamXDarkBg),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("retry_search_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry search", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = "Titles in the open catalogue:",
                            color = StreamXTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(catalogSuggestions) { title ->
                                Surface(
                                    color = StreamXSurface,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(0.5.dp, StreamXBorder),
                                    modifier = Modifier.clickable {
                                        searchQuery = title
                                        runSearch(title)
                                    }
                                ) {
                                    Text(
                                        text = title,
                                        color = StreamXCyan,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            searchResults.isNotEmpty() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${searchResults.size} result(s)" +
                            if (isSearching) " • searching ${totalProvidersQueried - completedProviders} more…" else "",
                        color = StreamXTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    val okCount = reports.count { it.isSuccessful && it.resultCount > 0 }
                    Text(
                        text = "$okCount responding source(s)",
                        color = StreamXGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 100.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(searchResults, key = { it.id }) { item ->
                        MediaPosterCard(
                            item = item,
                            cardWidth = 110.dp,
                            onClick = { onNavigateToDetails(item.id) }
                        )
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                ) {
                    if (recentSearches.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.History, contentDescription = null, tint = StreamXCyan, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Recent searches", color = StreamXTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "Clear all",
                                color = StreamXTextMuted,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable {
                                    coroutineScope.launch { app.database.searchHistoryDao().clearAllSearches() }
                                }
                            )
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                            items(recentSearches, key = { it.id }) { history ->
                                Surface(
                                    color = StreamXSurfaceVariant,
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(0.5.dp, StreamXBorder)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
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
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove",
                                            tint = StreamXTextMuted,
                                            modifier = Modifier
                                                .size(16.dp)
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
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)) {
                        Icon(Icons.Default.TrendingUp, contentDescription = null, tint = StreamXCyan, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Titles in the open catalogue", color = StreamXTextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        catalogSuggestions.forEach { suggestion ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        searchQuery = suggestion
                                        runSearch(suggestion)
                                    }
                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, tint = StreamXTextMuted, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(suggestion, color = StreamXTextSecondary, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
