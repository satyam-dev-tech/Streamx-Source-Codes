package com.lagradost.cloudstream3.ui.glass

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class GraphicsPreference { AUTO, HIGH, BALANCED, PERFORMANCE }
internal enum class GlassQuality(val sampleScale: Float, val samplePeriodMs: Long) {
    FLAGSHIP(.75f, 86),
    BALANCED(.5f, 145),
    PERFORMANCE(0f, 0),
    TV(0f, 0),
}

internal object GraphicsQuality {
    private val revision = MutableStateFlow(0)
    val changes = revision.asStateFlow()
    private var adjustment = 0

    private fun storage(context: Context) =
        context.getSharedPreferences("streamx_appearance", Context.MODE_PRIVATE)

    fun preference(context: Context): GraphicsPreference {
        val stored = storage(context).getString("graphics_quality", null)
        return GraphicsPreference.entries.firstOrNull { it.name == stored } ?: GraphicsPreference.AUTO
    }

    fun set(context: Context, choice: GraphicsPreference) {
        storage(context).edit().putString("graphics_quality", choice.name).apply()
        adjustment = 0
        revision.value += 1
    }

    fun tier(context: Context): GlassQuality {
        if (context.getSystemService(UiModeManager::class.java)?.currentModeType ==
            Configuration.UI_MODE_TYPE_TELEVISION
        ) return GlassQuality.TV
        val manager = context.getSystemService(ActivityManager::class.java)
        if (Build.VERSION.SDK_INT < 31 || manager?.isLowRamDevice == true) return GlassQuality.PERFORMANCE
        return when (preference(context)) {
            GraphicsPreference.HIGH -> GlassQuality.FLAGSHIP
            GraphicsPreference.BALANCED -> GlassQuality.BALANCED
            GraphicsPreference.PERFORMANCE -> GlassQuality.PERFORMANCE
            GraphicsPreference.AUTO -> {
                val base = if (Build.VERSION.SDK_INT >= 33 && (manager?.memoryClass ?: 0) >= 256) 0 else 1
                GlassQuality.entries[(base + adjustment).coerceAtMost(2)]
            }
        }
    }

    fun adjust(context: Context, step: Int) {
        if (preference(context) != GraphicsPreference.AUTO) return
        val previous = tier(context)
        adjustment = (adjustment + step).coerceIn(0, 2)
        if (tier(context) != previous) revision.value += 1
    }
}

internal class FrameQualityPolicy {
    private var frames = 0
    private var slow = 0
    private var badWindows = 0
    private var goodWindows = 0

    fun record(durationNs: Long, budgetNs: Long): Int {
        if (durationNs <= 0L || budgetNs <= 0L) return 0
        if (durationNs > budgetNs * 1.2) slow++
        if (++frames < 30) return 0
        badWindows = if (slow >= 8) badWindows + 1 else 0
        goodWindows = if (slow <= 1) goodWindows + 1 else 0
        frames = 0
        slow = 0
        return when {
            badWindows >= 3 -> { badWindows = 0; 1 }
            goodWindows >= 8 -> { goodWindows = 0; -1 }
            else -> 0
        }
    }
}


@RequiresApi(31)
internal class GlassFrameMonitor(
    private val window: Window,
    context: Context,
    isActive: () -> Boolean,
) : AutoCloseable {
    private val policy = FrameQualityPolicy()
    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        if (isActive() && metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L) {
            val step = policy.record(
                metrics.getMetric(FrameMetrics.TOTAL_DURATION),
                metrics.getMetric(FrameMetrics.DEADLINE),
            )
            if (step != 0) GraphicsQuality.adjust(context, step)
        }
    }

    init {
        window.addOnFrameMetricsAvailableListener(listener, Handler(Looper.getMainLooper()))
    }

    override fun close() {
        window.removeOnFrameMetricsAvailableListener(listener)
    }
}
