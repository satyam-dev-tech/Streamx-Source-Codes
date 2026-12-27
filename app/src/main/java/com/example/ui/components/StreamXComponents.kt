package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.WatchHistoryEntity
import com.example.model.MediaItem
import com.example.ui.motion.IosMotion
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGlassBorderBrush
import com.example.ui.theme.StreamXAmber
import com.example.ui.theme.StreamXBorder
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary

/**
 * Apple TV+ / iOS 26 inspired Home navigation header with Large Title and frosted glass circular actions.
 */
@Composable
fun StreamXHeader(
    onSearchClick: () -> Unit,
    onExtensionsClick: () -> Unit,
    onDownloadsClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF141416))
                    .border(0.75.dp, IosGlassBorderBrush, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                StreamXMinimalLogoMark(size = 22.dp)
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                Text(
                    text = "StreamX",
                    color = StreamXTextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IosCircularGlassButton(
                icon = Icons.Default.Search,
                contentDescription = "Search",
                onClick = onSearchClick,
                size = 38.dp,
                modifier = Modifier.testTag("search_header_button")
            )

            if (onDownloadsClick != null) {
                IosCircularGlassButton(
                    icon = Icons.Default.Download,
                    contentDescription = "Downloads",
                    onClick = onDownloadsClick,
                    size = 38.dp,
                    modifier = Modifier.testTag("downloads_header_button")
                )
            }

            IosCircularGlassButton(
                icon = Icons.Default.GridView,
                contentDescription = "Extensions",
                onClick = onExtensionsClick,
                size = 38.dp,
                modifier = Modifier.testTag("extensions_header_button")
            )
        }
    }
}

@Composable
fun RatingBadge(rating: Double, modifier: Modifier = Modifier) {
    if (rating <= 0.0) return
    Surface(
        color = Color(0xB8000000),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.5.dp, Color(0x33FFFFFF)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = StreamXAmber,
                modifier = Modifier.size(10.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = String.format(java.util.Locale.US, "%.1f", rating),
                color = Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun TypeBadge(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = Color(0x28FFFFFF),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.5.dp, Color(0x26FFFFFF)),
        modifier = modifier
    ) {
        Text(
            text = text.uppercase(),
            color = StreamXTextPrimary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp),
            letterSpacing = 0.4.sp
        )
    }
}

@Composable
fun MediaPosterCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp? = 136.dp
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var isFocused by remember { mutableStateOf(false) }

    val targetScale = when {
        isPressed -> 0.94f
        isFocused -> 1.06f
        else -> 1.0f
    }
    val scaleState = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = IosMotion.PressSpring,
        label = "poster_scale"
    )
    val shadowElevation by animateDpAsState(
        targetValue = if (isFocused) 18.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "poster_shadow"
    )

    val displayImage = item.posterUrl.ifBlank { item.backdropUrl }
    val widthModifier = if (cardWidth != null) Modifier.width(cardWidth) else Modifier.fillMaxWidth()

    Column(
        modifier = modifier
            .then(widthModifier)
            .zIndex(if (isFocused) 10f else 0f)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .testTag("media_poster_${item.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(shadowElevation, RoundedCornerShape(14.dp), spotColor = Color.White, ambientColor = Color.Black)
                .clip(RoundedCornerShape(14.dp))
                .background(StreamXSurface)
                .border(
                    width = if (isFocused) 2.dp else 0.5.dp,
                    color = if (isFocused) Color.White else Color(0x26FFFFFF),
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            if (displayImage.isBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(StreamXSurfaceVariant, StreamXSurface)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = StreamXTextSecondary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = item.title,
                            color = StreamXTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                val context = LocalContext.current
                val imageRequest = remember(context, displayImage) {
                    ImageRequest.Builder(context)
                        .data(displayImage)
                        .size(320, 480)
                        .memoryCacheKey(displayImage)
                        .diskCacheKey(displayImage)
                        .crossfade(160)
                        .build()
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Subtle bottom vignette for crisp badge contrast
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xA6000000))
                        )
                    )
            )

            if (item.rating > 0.0) {
                RatingBadge(
                    rating = item.rating,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                )
            }

            if (item.providerName.isNotBlank()) {
                Surface(
                    color = Color(0xB8000000),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.5.dp, Color(0x28FFFFFF)),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                ) {
                    Text(
                        text = item.providerName.take(12),
                        color = Color(0xE6FFFFFF),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Text(
            text = item.title,
            color = StreamXTextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.15).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 1.dp)
        ) {
            if (item.releaseYear > 0) {
                Text(
                    text = "${item.releaseYear}",
                    color = StreamXTextMuted,
                    fontSize = 11.sp
                )
                Text(
                    text = " · ",
                    color = StreamXTextMuted,
                    fontSize = 11.sp
                )
            }
            Text(
                text = item.genres.firstOrNull() ?: item.type.label,
                color = StreamXTextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ContentSectionHeader(
    title: String,
    actionLabel: String? = "See All",
    onActionClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (onActionClick != null) {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onActionClick
                )
            } else Modifier
        ) {
            Text(
                text = title,
                color = StreamXTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            )
            if (onActionClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = StreamXTextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        if (actionLabel != null && onActionClick != null) {
            Text(
                text = actionLabel,
                color = IosBlue,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onActionClick
                    )
                    .padding(vertical = 4.dp)
            )
        }
    }
}

@Composable
fun HorizontalMediaRow(
    title: String,
    items: List<MediaItem>,
    onItemClick: (MediaItem) -> Unit,
    onSeeAllClick: (() -> Unit)? = null
) {
    if (items.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        ContentSectionHeader(
            title = title,
            onActionClick = onSeeAllClick
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { it.id }) { item ->
                MediaPosterCard(
                    item = item,
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}

@Composable
fun ContinueWatchingCard(
    history: WatchHistoryEntity,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var isFocused by remember { mutableStateOf(false) }

    val targetScale = when {
        isPressed -> 0.95f
        isFocused -> 1.05f
        else -> 1.0f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = IosMotion.PressSpring,
        label = "cw_scale"
    )

    Surface(
        color = StreamXSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 0.5.dp,
            color = if (isFocused) Color.White else StreamXBorder
        ),
        modifier = Modifier
            .width(228.dp)
            .zIndex(if (isFocused) 10f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { isFocused = it.isFocused }
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .testTag("continue_watching_${history.mediaId}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(122.dp)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(history.posterUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = history.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Frosted iOS play button
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xB3FFFFFF))
                        .border(0.75.dp, Color.White, CircleShape)
                        .align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Resume",
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Clean iOS progress bar
                LinearProgressIndicator(
                    progress = { history.percentage.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter),
                    color = Color.White,
                    trackColor = Color(0x66000000)
                )
            }

            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = history.title,
                    color = StreamXTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = history.episodeTitle.ifBlank { "Continue Watching" },
                    color = StreamXTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
