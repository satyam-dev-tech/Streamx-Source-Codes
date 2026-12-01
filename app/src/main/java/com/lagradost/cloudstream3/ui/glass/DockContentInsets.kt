package com.lagradost.cloudstream3.ui.glass

import android.view.View
import androidx.core.view.doOnAttach
import androidx.recyclerview.widget.RecyclerView
import com.lagradost.cloudstream3.R

private fun View.adaptiveCapsule() =
    rootView.findViewById<View>(R.id.nav_view) as? AdaptiveGlassNavigation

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
