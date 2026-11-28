package com.lagradost.cloudstream3.plugins

import android.content.Context
import android.os.Build
import com.lagradost.cloudstream3.BuildConfig

internal class ExtensionLoadException(message: String, cause: Throwable?) : Exception(message, cause)

internal class ExtensionLoadTrace(val data: PluginData, context: Context) {
    private val targetSdk = context.applicationInfo.targetSdkVersion
    @Volatile var stage = "activation"
    @Volatile var manifestVersion: Int? = null
    @Volatile var entryPoint: String? = null
    @Volatile var classLoader: String? = null

    fun failure(reason: String, cause: Throwable? = null, previousReport: String? = null): ExtensionLoadException =
        ExtensionLoadException(
            buildString {
                appendLine(reason)
                appendLine("Extension: ${data.internalName}")
                appendLine("Stage: $stage")
                val version = manifestVersion ?: data.version.takeUnless { it == PLUGIN_VERSION_NOT_SET }
                appendLine("Extension version: ${version ?: "unknown"}")
                appendLine("Extension API version: ${data.apiVersion ?: "not declared"}")
                appendLine("StreamX ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}, target $targetSdk)")
                appendLine("Entry class: ${entryPoint ?: "not resolved"}")
                append("Class loader: ${classLoader ?: "not created"}")
                if (previousReport != null) append("\n\nPrevious failure:\n").append(previousReport)
            },
            cause,
        )
}
