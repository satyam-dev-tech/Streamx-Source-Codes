package com.example.ui.motion

import android.app.Activity
import android.os.Build
import android.view.Display
import android.view.WindowManager

/**
 * Unlocks the display's highest supported refresh rate (90 / 120 / 144 Hz ProMotion-like mode)
 * matching the current physical resolution so animations and scrolling stay silky smooth.
 */
object DisplayRefreshRate {

    @Volatile
    var detectedMaxHz: Int = 60
        private set

    @Volatile
    var activeTargetHz: Int = 60
        private set

    @Suppress("DEPRECATION")
    fun applyPreferredRefreshRate(activity: Activity, enableHighRefresh: Boolean = true) {
        val window = try {
            activity.window
        } catch (_: Throwable) {
            null
        } ?: return

        val applyNow = {
            try {
                if (activity.isFinishing || activity.isDestroyed) {
                    // Skip stale activity callbacks.
                } else {
                    val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        activity.display
                    } else {
                        val wm = activity.getSystemService(Activity.WINDOW_SERVICE) as? WindowManager
                        wm?.defaultDisplay
                    }
                    if (display != null) {
                        val currentMode = display.mode
                        val supportedModes = display.supportedModes

                        // Match native resolution so we never downgrade sharpness to gain Hz.
                        val sameResModes = supportedModes.filter {
                            it.physicalWidth == currentMode.physicalWidth &&
                                it.physicalHeight == currentMode.physicalHeight
                        }.ifEmpty { supportedModes.toList() }

                        val highestMode = sameResModes.maxByOrNull { it.refreshRate } ?: currentMode
                        detectedMaxHz = highestMode.refreshRate.toInt().coerceAtLeast(60)

                        val params = window.attributes
                        if (enableHighRefresh) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                params.preferredDisplayModeId = highestMode.modeId
                            }
                            params.preferredRefreshRate = highestMode.refreshRate
                            activeTargetHz = detectedMaxHz
                        } else {
                            val standardMode = sameResModes.minByOrNull {
                                kotlin.math.abs(it.refreshRate - 60f)
                            } ?: currentMode
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                params.preferredDisplayModeId = standardMode.modeId
                            }
                            params.preferredRefreshRate = standardMode.refreshRate
                            activeTargetHz = standardMode.refreshRate.toInt().coerceAtLeast(60)
                        }
                        window.attributes = params
                    }
                }
            } catch (_: Throwable) {
                // Gracefully ignore OEM display-mode restrictions.
            }
        }

        try {
            val decor = window.decorView
            if (decor.isAttachedToWindow) {
                applyNow()
            } else {
                decor.post { applyNow() }
            }
        } catch (_: Throwable) {
            applyNow()
        }
    }
}
