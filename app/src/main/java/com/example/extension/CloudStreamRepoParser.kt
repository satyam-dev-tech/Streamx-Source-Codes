package com.example.extension

import com.example.model.CloudStreamPluginManifest
import com.example.model.CloudStreamRepoManifest
import com.example.model.ExtensionCompatibility
import com.example.model.RepoValidationResult
import com.example.model.isExecutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Fetches and parses repository manifests.
 *
 * Supported repository payloads:
 *  - `repo.json` objects with an embedded `plugins` array and/or `pluginLists` URLs
 *  - plain plugin arrays (`plugins.json`-style)
 *
 * CloudStream `.cs3`/`.dex`/`.apk` plugin entries are detected and reported as bytecode plugins.
 * StreamX does not load them: the manifest is parsed and described, never executed.
 */
class CloudStreamRepoParser(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {

    /**
     * Resolves raw user input into ordered candidate manifest URLs.
     * GitHub web URLs are normalized onto raw.githubusercontent.com while preserving the exact
     * branch, including non-default branches such as `builds`.
     */
    fun resolveCandidateUrls(rawUrl: String): List<String> {
        var url = rawUrl.trim()
        if (url.isEmpty()) return emptyList()

        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            url = "https://$url"
        }

        val candidates = mutableListOf<String>()

        // 1. Raw GitHub URLs: used exactly as given.
        if (url.contains("raw.githubusercontent.com", ignoreCase = true)) {
            candidates.add(url)
            if (!url.endsWith(".json", ignoreCase = true)) {
                val clean = url.trimEnd('/')
                candidates.add("$clean/repo.json")
                candidates.add("$clean/plugins.json")
            }
            return candidates.distinct()
        }

        // 2. GitHub web URLs.
        if (url.contains("github.com", ignoreCase = true)) {
            val blobOrRaw = Regex("""^https?://github\.com/([^/]+)/([^/]+)/(?:blob|raw)/(.+)$""").find(url)
            if (blobOrRaw != null) {
                val owner = blobOrRaw.groupValues[1]
                val repo = blobOrRaw.groupValues[2]
                val path = blobOrRaw.groupValues[3]
                if (path.startsWith("refs/heads/")) {
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/$path")
                } else {
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/refs/heads/$path")
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/$path")
                }
                return candidates.distinct()
            }

            val tree = Regex("""^https?://github\.com/([^/]+)/([^/]+)/tree/(.+)$""").find(url)
            if (tree != null) {
                val owner = tree.groupValues[1]
                val repo = tree.groupValues[2]
                val branch = tree.groupValues[3].trimEnd('/')
                val shortBranch = branch.removePrefix("refs/heads/")
                candidates.add("https://raw.githubusercontent.com/$owner/$repo/refs/heads/$shortBranch/repo.json")
                candidates.add("https://raw.githubusercontent.com/$owner/$repo/$shortBranch/repo.json")
                candidates.add("https://raw.githubusercontent.com/$owner/$repo/refs/heads/$shortBranch/plugins.json")
                candidates.add("https://raw.githubusercontent.com/$owner/$repo/$shortBranch/plugins.json")
                return candidates.distinct()
            }

            val bareRepo = Regex("""^https?://github\.com/([^/]+)/([^/]+)/?$""").find(url)
            if (bareRepo != null) {
                val owner = bareRepo.groupValues[1]
                val repo = bareRepo.groupValues[2]
                // CloudStream build branches first, then the common default branches.
                for (branch in listOf("builds", "main", "master")) {
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/refs/heads/$branch/repo.json")
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/$branch/repo.json")
                }
                return candidates.distinct()
            }
        }

        // 3. Direct JSON or generic URLs.
        candidates.add(url)
        if (!url.endsWith(".json", ignoreCase = true)) {
            val clean = url.trimEnd('/')
            candidates.add("$clean/repo.json")
            candidates.add("$clean/plugins.json")
        }
        return candidates.distinct()
    }

    fun normalizeUrl(rawUrl: String): String = resolveCandidateUrls(rawUrl).firstOrNull() ?: rawUrl.trim()

    fun isValidUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)
    }

    suspend fun fetchAndValidateRepository(rawUrl: String): RepoValidationResult = withContext(Dispatchers.IO) {
        val candidateUrls = resolveCandidateUrls(rawUrl)
        if (candidateUrls.isEmpty()) {
            return@withContext RepoValidationResult.Error(
                message = "Invalid URL format. Enter an http(s) URL to a repository manifest."
            )
        }

        var lastHttpCode: Int? = null
        var lastHttpMessage: String? = null
        var lastUrl = candidateUrls.first()
        val attempted = mutableListOf<String>()
        var networkError: String? = null
        var timeoutError: String? = null

        for (candidate in candidateUrls) {
            lastUrl = candidate
            attempted.add(candidate)
            try {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", ProviderHttp.USER_AGENT)
                    .header("Accept", "application/json, text/plain, */*")
                    .build()

                client.newCall(request).execute().use { response ->
                    lastHttpCode = response.code
                    lastHttpMessage = response.message
                    if (response.isSuccessful) {
                        val body = response.body?.string()
                        if (!body.isNullOrBlank()) {
                            return@withContext parseManifestPayload(body, candidate)
                        }
                    }
                }
            } catch (e: SocketTimeoutException) {
                timeoutError = "Timed out requesting $candidate"
            } catch (e: IOException) {
                networkError = e.message ?: "Network error contacting $candidate"
            }
        }

        val message = when {
            timeoutError != null -> "Network timeout: ${timeoutError}"
            lastHttpCode != null -> "HTTP ${lastHttpCode}${
                if (!lastHttpMessage.isNullOrBlank()) " ($lastHttpMessage)" else ""
            }: repository manifest not found at $lastUrl"
            else -> "Network error: unable to reach repository host. ${networkError ?: ""}".trim()
        }

        RepoValidationResult.Error(
            message = message,
            httpCode = lastHttpCode,
            detailedError = "Attempted ${attempted.size} endpoint(s):\n" + attempted.joinToString("\n")
        )
    }

    suspend fun parseManifestPayload(jsonString: String, sourceUrl: String): RepoValidationResult =
        withContext(Dispatchers.IO) {
            val trimmed = jsonString.trim()
            val repoId = "repo_" + Math.abs(sourceUrl.hashCode())

            try {
                when {
                    trimmed.startsWith("{") -> {
                        val json = JSONObject(trimmed)
                        val name = json.optString("name", "Repository").ifBlank { "Repository" }
                        val description = json.optString("description", "")
                        val manifestVersion = json.optInt("manifestVersion", 1)

                        val plugins = mutableListOf<CloudStreamPluginManifest>()
                        json.optJSONArray("plugins")?.let { array ->
                            for (i in 0 until array.length()) {
                                array.optJSONObject(i)?.let { plugins.add(parsePluginObject(it, repoId)) }
                            }
                        }

                        val pluginLists = mutableListOf<String>()
                        val listErrors = mutableListOf<String>()
                        json.optJSONArray("pluginLists")?.let { array ->
                            for (i in 0 until array.length()) {
                                val listUrl = array.optString(i)
                                if (listUrl.isBlank()) continue
                                pluginLists.add(listUrl)
                                try {
                                    plugins.addAll(fetchPluginList(listUrl, repoId))
                                } catch (e: Exception) {
                                    listErrors.add("$listUrl → ${e.message}")
                                }
                            }
                        }

                        if (plugins.isEmpty()) {
                            return@withContext RepoValidationResult.Error(
                                message = "Repository is reachable but declares no extensions" +
                                    if (listErrors.isEmpty()) " (no 'plugins' array and no 'pluginLists')."
                                    else ". Plugin lists could not be loaded: ${listErrors.joinToString("; ")}",
                                httpCode = 200,
                                detailedError = "Manifest: $sourceUrl"
                            )
                        }

                        return@withContext buildSuccess(
                            CloudStreamRepoManifest(
                                name = name,
                                description = description,
                                manifestVersion = manifestVersion,
                                url = sourceUrl,
                                pluginLists = pluginLists,
                                plugins = plugins
                            ),
                            plugins
                        )
                    }

                    trimmed.startsWith("[") -> {
                        val array = JSONArray(trimmed)
                        val plugins = mutableListOf<CloudStreamPluginManifest>()
                        for (i in 0 until array.length()) {
                            array.optJSONObject(i)?.let { plugins.add(parsePluginObject(it, repoId)) }
                        }
                        if (plugins.isEmpty()) {
                            return@withContext RepoValidationResult.Error(
                                message = "Plugin list contains no usable extension definitions.",
                                httpCode = 200
                            )
                        }
                        return@withContext buildSuccess(
                            CloudStreamRepoManifest(
                                name = "Plugin list (${plugins.size} extensions)",
                                description = "Direct plugin list loaded from $sourceUrl",
                                manifestVersion = 1,
                                url = sourceUrl,
                                plugins = plugins
                            ),
                            plugins
                        )
                    }

                    else -> return@withContext RepoValidationResult.Error(
                        message = "Unsupported repository format: expected a JSON object or array.",
                        httpCode = 200,
                        detailedError = "Received: ${trimmed.take(80)}"
                    )
                }
            } catch (e: Exception) {
                RepoValidationResult.Error(
                    message = "Invalid manifest: ${e.message}",
                    httpCode = 200,
                    detailedError = e.localizedMessage
                )
            }
        }

    private fun buildSuccess(
        manifest: CloudStreamRepoManifest,
        plugins: List<CloudStreamPluginManifest>
    ): RepoValidationResult.Success {
        val compatible = plugins.count { it.compatibility.isExecutable() }
        return RepoValidationResult.Success(
            repoManifest = manifest,
            detectedPlugins = plugins,
            compatibleCount = compatible,
            restrictedCount = plugins.count { it.compatibility == ExtensionCompatibility.BYTECODE_RESTRICTED },
            unsupportedCount = plugins.count { it.compatibility == ExtensionCompatibility.UNSUPPORTED }
        )
    }

    private fun fetchPluginList(listUrl: String, repoId: String): List<CloudStreamPluginManifest> {
        val request = Request.Builder()
            .url(listUrl)
            .header("User-Agent", ProviderHttp.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("empty body")
            val trimmed = body.trim()
            if (!trimmed.startsWith("[")) throw IOException("plugin list is not a JSON array")
            val array = JSONArray(trimmed)
            val results = mutableListOf<CloudStreamPluginManifest>()
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { results.add(parsePluginObject(it, repoId)) }
            }
            return results
        }
    }

    fun parsePluginObject(json: JSONObject, repoId: String): CloudStreamPluginManifest {
        val name = json.optString("name", "").ifBlank { "Unnamed extension" }
        val internalName = json.optString("internalName", "")
            .ifBlank { "plugin_" + Math.abs(json.toString().hashCode()) }
        val version = json.optInt("version", 1)
        val description = json.optString("description", "")
        val language = json.optString("language", "")
        val iconUrl = json.optString("iconUrl", "")
        val pluginUrl = json.optString("url", "")
        val apiVersion = json.optInt("apiVersion", 1)
        val status = json.optInt("status", 1)

        val authors = mutableListOf<String>()
        json.optJSONArray("authors")?.let { arr ->
            for (i in 0 until arr.length()) authors.add(arr.optString(i))
        }
        if (authors.isEmpty() && json.optString("author", "").isNotBlank()) {
            authors.add(json.optString("author"))
        }

        val tvTypes = mutableListOf<String>()
        json.optJSONArray("tvTypes")?.let { arr ->
            for (i in 0 until arr.length()) tvTypes.add(arr.optString(i))
        }

        val streamx = json.optJSONObject("streamx")
        val hasSpec = streamx != null
        val spec = streamx?.let { ProviderSpecParser.parseSpec(json) }
        val staticCount = streamx?.optJSONArray("items")?.length() ?: 0

        val (compatibility, reason) = when {
            spec != null && staticCount > 0 ->
                ExtensionCompatibility.COMPATIBLE to
                    "Executable: static catalog with $staticCount declared entries."

            spec != null && spec.search != null ->
                ExtensionCompatibility.COMPATIBLE_WITH_ADAPTER to
                    "Executable: JSON search adapter over ${spec.baseUrl}."

            spec != null ->
                ExtensionCompatibility.UNSUPPORTED to
                    "Manifest declares a 'streamx' block with no search endpoint and no catalog items."

            isBytecodeUrl(pluginUrl) ->
                ExtensionCompatibility.BYTECODE_RESTRICTED to
                    "Executable: compiled CloudStream ${pluginUrl.substringAfterLast('.')} bytecode extension."

            hasSpec ->
                ExtensionCompatibility.UNSUPPORTED to
                    "Not executable: 'streamx' block is malformed (missing baseUrl or endpoints)."

            else ->
                ExtensionCompatibility.UNSUPPORTED to
                    "Not executable: the manifest declares no StreamX interface (no 'streamx' block). " +
                    "CloudStream .cs3 plugins require the CloudStream runtime, which StreamX does not embed."
        }

        return CloudStreamPluginManifest(
            id = internalName,
            repoId = repoId,
            name = name,
            internalName = internalName,
            version = version,
            description = description,
            authors = authors,
            tvTypes = tvTypes,
            language = language,
            iconUrl = iconUrl,
            url = pluginUrl,
            apiVersion = apiVersion,
            status = status,
            compatibility = compatibility,
            compatibilityReason = reason,
            hasDeclarativeSpec = hasSpec,
            rawJson = json.toString()
        )
    }

    private fun isBytecodeUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.endsWith(".cs3") || lower.endsWith(".dex") || lower.endsWith(".jar") ||
            lower.endsWith(".apk")
    }
}
