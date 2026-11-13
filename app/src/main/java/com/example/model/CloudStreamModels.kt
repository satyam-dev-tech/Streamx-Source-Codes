package com.example.model

/**
 * How a repository entry can be executed by StreamX.
 *
 * COMPATIBLE                 - the manifest declares a StreamX declarative provider (JSON HTTP adapter
 *                              or static catalog). StreamX can actually run it.
 * COMPATIBLE_WITH_ADAPTER    - the manifest declares a JSON endpoint contract that StreamX's generic
 *                              HTTP adapter can execute.
 * BYTECODE_RESTRICTED        - the manifest points at compiled code (.cs3/.dex/.jar/.apk). StreamX does
 *                              not load APK/DEX bytecode, so it cannot execute it.
 * UNSUPPORTED                - the manifest declares no interface StreamX can execute.
 */
enum class ExtensionCompatibility {
    COMPATIBLE,
    COMPATIBLE_WITH_ADAPTER,
    BYTECODE_RESTRICTED,
    UNSUPPORTED
}

fun ExtensionCompatibility.isExecutable(): Boolean =
    this == ExtensionCompatibility.COMPATIBLE ||
    this == ExtensionCompatibility.COMPATIBLE_WITH_ADAPTER ||
    this == ExtensionCompatibility.BYTECODE_RESTRICTED

data class CloudStreamRepoManifest(
    val name: String,
    val description: String,
    val manifestVersion: Int = 1,
    val url: String = "",
    val pluginLists: List<String> = emptyList(),
    val plugins: List<CloudStreamPluginManifest> = emptyList()
)

data class CloudStreamPluginManifest(
    val id: String,
    val repoId: String,
    val name: String,
    val internalName: String,
    val version: Int,
    val description: String,
    val authors: List<String>,
    val tvTypes: List<String>,
    val language: String = "en",
    val iconUrl: String = "",
    val url: String = "",
    val apiVersion: Int = 1,
    val status: Int = 1,
    val compatibility: ExtensionCompatibility = ExtensionCompatibility.UNSUPPORTED,
    val compatibilityReason: String = "",
    val hasDeclarativeSpec: Boolean = false,
    val rawJson: String = "",
    val isInstalled: Boolean = false,
    val isEnabled: Boolean = false
)

sealed class RepoValidationResult {
    object Idle : RepoValidationResult()
    data class Validating(val url: String) : RepoValidationResult()
    data class Success(
        val repoManifest: CloudStreamRepoManifest,
        val detectedPlugins: List<CloudStreamPluginManifest>,
        val compatibleCount: Int,
        val restrictedCount: Int,
        val unsupportedCount: Int = 0
    ) : RepoValidationResult()
    data class Error(
        val message: String,
        val httpCode: Int? = null,
        val detailedError: String? = null
    ) : RepoValidationResult()
}
