package com.lagradost.cloudstream3.ui.glass

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.recyclerview.widget.RecyclerView
import androidx.core.view.doOnAttach
import com.lagradost.cloudstream3.R
import kotlin.math.abs

/** Positive deltas move toward later items. Reversing directions resets progress toward the threshold. */
internal class AdaptiveNavScroll(private val collapseDistance: Float, private val expandDistance: Float) {
    var compact = false
        private set
    private var distance = 0f

    fun accept(delta: Float, atTop: Boolean): Boolean {
        if (atTop) return expand()
        if (delta == 0f) return false
        if (compact == (delta > 0f)) {
            distance = 0f
            return false
        }

        distance += abs(delta)
        if (distance < if (compact) expandDistance else collapseDistance) return false
        compact = !compact
        distance = 0f
        return true
    }

    fun finishGesture() {
        distance = 0f
    }

    fun expand(): Boolean {
        val changed = compact
        compact = false
        distance = 0f
        return changed
    }
}

private fun View.adaptiveCapsule() =
    rootView.findViewById<View>(R.id.nav_view) as? AdaptiveGlassNavigation

@Composable
internal fun adaptiveNavigationScroll(screen: Int, canScrollBackward: () -> Boolean): Modifier {
    val view = LocalView.current
    val canScrollBack by rememberUpdatedState(canScrollBackward)
    val connection = remember(view, screen) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (abs(consumed.y) > abs(consumed.x)) {
                    val capsule = view.adaptiveCapsule()
                    if (source == NestedScrollSource.UserInput) {
                        capsule?.onContentScroll(screen, -consumed.y, !canScrollBack())
                    } else capsule?.refreshBackdrop(screen)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                view.adaptiveCapsule()?.finishScroll(screen)
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }
    LaunchedEffect(view, screen) {
        snapshotFlow { canScrollBack() }.collect { canScroll ->
            if (!canScroll) view.adaptiveCapsule()?.onContentScroll(screen, 0f, atTop = true)
        }
    }
    return Modifier.nestedScroll(connection)
}

internal fun RecyclerView.observeAdaptiveNavigation(screen: Int) {
    addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            if (dy == 0 || abs(dy) <= abs(dx)) return
            val atTop = !recyclerView.canScrollVertically(-1)
            if (atTop || recyclerView.scrollState == RecyclerView.SCROLL_STATE_DRAGGING) {
                adaptiveCapsule()?.onContentScroll(screen, dy.toFloat(), atTop)
            } else adaptiveCapsule()?.refreshBackdrop(screen)
        }

        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            if (newState != RecyclerView.SCROLL_STATE_DRAGGING) adaptiveCapsule()?.finishScroll(screen)
        }
    })
}

/** Keep end-of-list items reachable while the capsule overlays the scroll surface. */
internal fun RecyclerView.reserveAdaptiveDockSpace() {
    val baseBottom = paddingBottom
    clipToPadding = false
    androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        val capsule = adaptiveCapsule()
        val portrait = resources.configuration.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val safe = insets.getInsets(
            androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                androidx.core.view.WindowInsetsCompat.Type.displayCutout(),
        ).bottom
        val keyboard = insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
        val extra = ((resources.configuration.fontScale - 1f).coerceIn(0f, 1f) * 22 + 8) *
            resources.displayMetrics.density
        val clearance = if (portrait && capsule != null && !keyboard)
            resources.getDimensionPixelSize(R.dimen.streamx_dock_height) + extra.toInt() + safe else 0
        if (paddingBottom != baseBottom + clearance) {
            setPadding(paddingLeft, paddingTop, paddingRight, baseBottom + clearance)
        }
        insets
    }
    doOnAttach { androidx.core.view.ViewCompat.requestApplyInsets(it) }
}
