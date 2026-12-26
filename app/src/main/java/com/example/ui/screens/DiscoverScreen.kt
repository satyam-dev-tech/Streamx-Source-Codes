package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StreamXApp
import com.example.model.ContentType
import com.example.model.MediaItem
import com.example.ui.components.IosGlassChip
import com.example.ui.components.IosLargeTitleHeader
import com.example.ui.components.MediaPosterCard
import com.example.ui.motion.iosPressable
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGlassBorderBrush
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary

enum class DiscoverSortOption(val label: String) {
    TRENDING("Trending"),
    POPULARITY("Popularity"),
    LATEST("Latest"),
    RELEASE_YEAR("Release Year"),
    TITLE("A–Z")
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

    val contentTypes = remember { listOf(null) + ContentType.entries.toList() }
    var selectedType by remember { mutableStateOf<ContentType?>(null) }

    val canonicalGenres = remember {
        listOf(
            "All Genres", "Action", "Adventure", "Animation", "Comedy", "Crime",
            "Documentary", "Drama", "Family", "Fantasy", "History", "Horror",
            "Mystery", "Romance", "Science Fiction", "Thriller", "War", "Western"
        )
    }
    var selectedGenre by remember { mutableStateOf("All Genres") }

    var selectedSort by remember { mutableStateOf(DiscoverSortOption.TRENDING) }
    var showSortMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        isLoading = true
        val catalog = app.extensionManager.getAggregatedHomeCatalog()
        allItems = (catalog.featured + catalog.trending + catalog.popularMovies +
            catalog.popularTvShows + catalog.anime + catalog.documentaries + catalog.recentlyAdded)
            .distinctBy { it.id }
        isLoading = false
    }

    val filteredItems = remember(allItems, selectedType, selectedGenre, selectedSort) {
        var result = allItems
        if (selectedType != null) {
            result = result.filter { it.type == selectedType }
        }
        if (selectedGenre != "All Genres") {
            val targetNormalized = normalizeGenreName(selectedGenre)
            result = result.filter { item ->
                item.genres.any { g -> normalizeGenreName(g) == targetNormalized } ||
                    (targetNormalized == "Animation" && item.type == ContentType.ANIME) ||
                    (targetNormalized == "Documentary" && item.type == ContentType.DOCUMENTARY)
            }
        }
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
        IosLargeTitleHeader(
            title = "Discover",
            subtitle = "${filteredItems.size} titles available",
            trailing = {
                Box {
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .iosPressable(pressedScale = 0.94f) { showSortMenu = true }
                            .clip(RoundedCornerShape(17.dp))
                            .background(StreamXSurface)
                            .border(0.75.dp, IosGlassBorderBrush, RoundedCornerShape(17.dp))
                            .padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort",
                            tint = IosBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = selectedSort.label,
                            color = StreamXTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        modifier = Modifier.background(StreamXSurface)
                    ) {
                        DiscoverSortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        color = if (selectedSort == option) IosBlue else StreamXTextPrimary,
                                        fontWeight = if (selectedSort == option) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                trailingIcon = if (selectedSort == option) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = IosBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    selectedSort = option
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            items(contentTypes) { type ->
                IosGlassChip(
                    label = type?.label ?: "All",
                    isSelected = selectedType == type,
                    onClick = { selectedType = type }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(canonicalGenres) { genre ->
                    IosGlassChip(
                        label = genre,
                        isSelected = selectedGenre == genre,
                        selectedBgColor = IosBlue,
                        selectedTextColor = Color.White,
                        onClick = { selectedGenre = genre }
                    )
                }
            }

            if (hasActiveFilters) {
                Box(
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .size(32.dp)
                        .iosPressable(pressedScale = 0.9f) {
                            selectedType = null
                            selectedGenre = "All Genres"
                        }
                        .clip(CircleShape)
                        .background(StreamXSurface)
                        .border(0.5.dp, Color(0x28FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear Filters",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(34.dp)
                )
            }
        } else if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        tint = StreamXTextMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No Matching Titles",
                        color = StreamXTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Try adjusting your category or genre filters.",
                        color = StreamXTextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = {
                            selectedType = null
                            selectedGenre = "All Genres"
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Text("Reset Filters", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredItems, key = { it.id }) { item ->
                    MediaPosterCard(
                        item = item,
                        cardWidth = null,
                        onClick = { onNavigateToDetails(item.id) }
                    )
                }
            }
        }
    }
}
