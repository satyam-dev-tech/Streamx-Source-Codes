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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StreamXApp
import com.example.model.ContentType
import com.example.model.MediaItem
import com.example.ui.components.MediaPosterCard
import com.example.ui.theme.StreamXAmber
import com.example.ui.theme.StreamXBorder
import com.example.ui.theme.StreamXCyan
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXGlassBorder
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary

enum class DiscoverSortOption(val label: String) {
    TRENDING("Trending"),
    POPULARITY("Popularity"),
    LATEST("Latest"),
    RELEASE_YEAR("Release Year"),
    TITLE("Alphabetical A–Z")
}

fun normalizeGenreName(raw: String): String {
    val trimmed = raw.trim()
    val lower = trimmed.lowercase()
    return when {
        lower.contains("sci-fi") || lower.contains("science fiction") || lower.contains("science-fiction") -> "Science Fiction"
        lower.contains("action") -> "Action"
        lower.contains("adventure") -> "Adventure"
        lower.contains("animation") || lower.contains("anime") || lower.contains("cartoon") -> "Animation"
        lower.contains("comedy") -> "Comedy"
        lower.contains("crime") -> "Crime"
        lower.contains("documentary") || lower.contains("docu") -> "Documentary"
        lower.contains("drama") -> "Drama"
        lower.contains("family") || lower.contains("kids") -> "Family"
        lower.contains("fantasy") -> "Fantasy"
        lower.contains("history") || lower.contains("historical") -> "History"
        lower.contains("horror") -> "Horror"
        lower.contains("mystery") -> "Mystery"
        lower.contains("romance") || lower.contains("romantic") -> "Romance"
        lower.contains("thriller") || lower.contains("suspense") -> "Thriller"
        lower.contains("war") -> "War"
        lower.contains("western") -> "Western"
        else -> trimmed.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}

@Composable
fun DiscoverScreen(
    onNavigateToDetails: (String) -> Unit
) {
    val app = StreamXApp.instance
    var allItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    // Content Type Filter
    val contentTypes = listOf(null) + ContentType.values().toList()
    var selectedType by remember { mutableStateOf<ContentType?>(null) }

    // Genre Filter
    val canonicalGenres = listOf(
        "All Genres", "Action", "Adventure", "Animation", "Comedy", "Crime",
        "Documentary", "Drama", "Family", "Fantasy", "History", "Horror",
        "Mystery", "Romance", "Science Fiction", "Thriller", "War", "Western"
    )
    var selectedGenre by remember { mutableStateOf("All Genres") }

    // Sorting
    var selectedSort by remember { mutableStateOf(DiscoverSortOption.TRENDING) }
    var showSortMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        isLoading = true
        val catalog = app.extensionManager.getAggregatedHomeCatalog()
        val combined = (catalog.featured + catalog.trending + catalog.popularMovies +
                catalog.popularTvShows + catalog.anime + catalog.documentaries + catalog.recentlyAdded)
            .distinctBy { it.id }
        allItems = combined
        isLoading = false
    }

    // Advanced filtering & normalized genre matching
    val filteredItems = remember(allItems, selectedType, selectedGenre, selectedSort) {
        var result = allItems

        // 1. Content Type Filter
        if (selectedType != null) {
            result = result.filter { it.type == selectedType }
        }

        // 2. Genre Filter with Normalization
        if (selectedGenre != "All Genres") {
            val targetNormalized = normalizeGenreName(selectedGenre)
            result = result.filter { item ->
                item.genres.any { g -> normalizeGenreName(g) == targetNormalized } ||
                (targetNormalized == "Animation" && item.type == ContentType.ANIME) ||
                (targetNormalized == "Documentary" && item.type == ContentType.DOCUMENTARY)
            }
        }

        // 3. Sorting Options
        when (selectedSort) {
            DiscoverSortOption.TRENDING -> result.sortedByDescending { it.rating }
            DiscoverSortOption.POPULARITY -> result.sortedByDescending { it.rating }
            DiscoverSortOption.LATEST -> result.sortedByDescending { it.releaseYear }
            DiscoverSortOption.RELEASE_YEAR -> result.sortedByDescending { it.releaseYear }
            DiscoverSortOption.TITLE -> result.sortedBy { it.title }
        }
    }

    val hasActiveFilters = selectedType != null || selectedGenre != "All Genres"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
            .statusBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Discover",
                    color = StreamXTextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "Explore catalog by category & genre",
                    color = StreamXTextMuted,
                    fontSize = 12.sp
                )
            }

            // Sort Dropdown Trigger
            Box {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0x26FFFFFF))
                        .border(1.dp, StreamXGlassBorder, RoundedCornerShape(20.dp))
                        .clickable { showSortMenu = true }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Sort,
                            contentDescription = "Sort",
                            tint = StreamXAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = selectedSort.label,
                            color = StreamXTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    modifier = Modifier.background(StreamXSurfaceElevated)
                ) {
                    DiscoverSortOption.values().forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    color = if (selectedSort == option) StreamXAmber else StreamXTextPrimary,
                                    fontWeight = if (selectedSort == option) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                selectedSort = option
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }

        // Content Type Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 4.dp)
        ) {
            items(contentTypes) { type ->
                val isSelected = selectedType == type
                val label = type?.label ?: "All Media"
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFFFFC107), Color(0xFFFF8F00))
                                )
                            )
                            .clickable { selectedType = type }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = Color.Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0x26FFFFFF))
                            .border(1.dp, StreamXGlassBorder, RoundedCornerShape(18.dp))
                            .clickable { selectedType = type }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = StreamXTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Genre Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(canonicalGenres) { genre ->
                    val isSelected = selectedGenre == genre
                    Surface(
                        color = if (isSelected) StreamXAmber.copy(alpha = 0.2f) else Color.Transparent,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            0.5.dp,
                            if (isSelected) StreamXAmber else Color(0x33FFFFFF)
                        ),
                        modifier = Modifier.clickable { selectedGenre = genre }
                    ) {
                        Text(
                            text = genre,
                            color = if (isSelected) StreamXAmber else StreamXTextMuted,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (hasActiveFilters) {
                Box(
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .size(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x33FFFFFF))
                        .clickable {
                            selectedType = null
                            selectedGenre = "All Genres"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear Filters",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Grid Content
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = StreamXAmber,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(48.dp)
                )
            }
        } else if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        tint = StreamXTextMuted,
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "No media matching selected filters",
                        color = StreamXTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Try clearing or changing content type and genre filters.",
                        color = StreamXTextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = {
                            selectedType = null
                            selectedGenre = "All Genres"
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StreamXAmber,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = "Clear All Filters",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredItems, key = { it.id }) { item ->
                    MediaPosterCard(
                        item = item,
                        cardWidth = 110.dp,
                        onClick = { onNavigateToDetails(item.id) }
                    )
                }
            }
        }
    }
}
