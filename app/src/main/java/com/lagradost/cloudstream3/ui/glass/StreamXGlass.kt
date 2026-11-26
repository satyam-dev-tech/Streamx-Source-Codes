package com.lagradost.cloudstream3.ui.glass

import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.ui.settings.Globals.PHONE
import com.lagradost.cloudstream3.ui.settings.Globals.isLayout
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border

internal object GlassMotion {
    private fun preferences(context: Context) =
        context.getSharedPreferences("streamx_appearance", Context.MODE_PRIVATE)

    fun reduced(context: Context): Boolean =
        preferences(context).getBoolean("reduce_motion", false)

    fun update(context: Context, reduced: Boolean) {
        preferences(context).edit().putBoolean("reduce_motion", reduced).apply()
    }
}

@Composable
internal fun streamXDockClearance(): Dp {
    val systemBottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
    if (!isLayout(PHONE) || LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        return systemBottom
    }
    val fontExtra = ((LocalDensity.current.fontScale - 1f).coerceIn(0f, 1f) * 22).toInt().dp
    return systemBottom + dimensionResource(R.dimen.streamx_dock_height) + fontExtra + 8.dp
}

internal val GlassEdge = Color(0x4DFFFFFF)

internal fun Modifier.glassPill(accent: Boolean = false): Modifier = clip(CircleShape)
    .background(
        Brush.verticalGradient(
            if (accent) listOf(Color(0xFFF0F1F2), Color(0xFFC7D0D8))
            else listOf(Color(0x604A525C), Color(0xB11D2229)),
        )
    )
    .border(BorderStroke(1.dp, GlassEdge), CircleShape)

@Composable
internal fun GlassAction(
    label: String,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.95f else 1f,
        animationSpec = if (reducedMotion) snap() else spring(stiffness = 750f),
        label = "glass pressure",
    )
    Box(
        modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (enabled) 1f else 0.6f
        }.glassPill(primary).clickable(
            enabled = enabled,
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        ).defaultMinSize(minHeight = 48.dp).padding(horizontal = 17.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (primary) Color(0xFF13171C) else Color.White,
        )
    }
}
