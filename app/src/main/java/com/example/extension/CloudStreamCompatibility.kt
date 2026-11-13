package com.lagradost.cloudstream3.plugins

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi

/**
 * Compatibility bridge for CloudStream .cs3 extensions that extend
 * com.lagradost.cloudstream3.plugins.Plugin (the legacy/alternative plugin base class)
 * instead of com.lagradost.cloudstream3.plugins.BasePlugin directly.
 */
open class Plugin : BasePlugin() {
    open fun openPath(path: String) {}
}
