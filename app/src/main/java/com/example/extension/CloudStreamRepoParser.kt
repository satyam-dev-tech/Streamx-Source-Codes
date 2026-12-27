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
    private val client: OkHttpClient = com.example.network.StreamXNetwork.providerClient
) {

    /**
     * Resolves raw user input into ordered candidate manifest URLs.
     * GitHub web URLs are normalized onto raw.githubusercontent.com while preserving the exact
     * branch, including non-default branches such as `builds`.
     */
    fun resolveCandidateUrls(rawUrl: String): List<String> {
        var url = rawUrl.trim()
        if (url.isEmpty()) return emptyList()

        // Support CloudStream deep-link scheme
        if (url.startsWith("cloudstreamrepo://", ignoreCase = true)) {
            url = "https://" + url.substringAfter("://").trimStart('/')
        } else if (url.startsWith("//")) {
            url = "https:$url"
        } else if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            url = "https://$url"
        }

        // Strip common query params on GitHub web links (e.g. ?raw=1, ?plain=1)
        val urlNoQuery = url.substringBefore('?').substringBefore('#')
        val candidates = mutableListOf<String>()

        // 1. Raw GitHub URLs / jsDelivr / direct raw hosts
        if (urlNoQuery.contains("raw.githubusercontent.com", ignoreCase = true) ||
            urlNoQuery.contains("cdn.jsdelivr.net", ignoreCase = true)
        ) {
            candidates.add(url)
            if (!urlNoQuery.endsWith(".json", ignoreCase = true)) {
                val clean = urlNoQuery.trimEnd('/')
                candidates.add("$clean/repo.json")
                candidates.add("$clean/plugins.json")
            }
            return candidates.distinct()
        }

        // 2. GitHub web URLs
        if (urlNoQuery.contains("github.com", ignoreCase = true)) {
            val blobOrRaw = Regex("""^https?://(?:www\.)?github\.com/([^/]+)/([^/]+)/(?:blob|raw)/(.+)$""").find(urlNoQuery)
            if (blobOrRaw != null) {
                val owner = blobOrRaw.groupValues[1]
                val repo = blobOrRaw.groupValues[2].removeSuffix(".git")
                val path = blobOrRaw.groupValues[3]
                if (path.startsWith("refs/heads/")) {
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/$path")
                } else {
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/refs/heads/$path")
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/$path")
                }
                return candidates.distinct()
            }

            val tree = Regex("""^https?://(?:www\.)?github\.com/([^/]+)/([^/]+)/tree/(.+)$""").find(urlNoQuery)
            if (tree != null) {
                val owner = tree.groupValues[1]
                val repo = tree.groupValues[2].removeSuffix(".git")
                val branch = tree.groupValues[3].trimEnd('/').removePrefix("refs/heads/")
                for (file in listOf("repo.json", "plugins.json")) {
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/refs/heads/$branch/$file")
                    candidates.add("https://raw.githubusercontent.com/$owner/$repo/$branch/$file")
                }
                return candidates.distinct()
            }

            val bareRepo = Regex("""^https?://(?:www\.)?github\.com/([^/]+)/([^/]+)/?$""").find(urlNoQuery)
            if (bareRepo != null) {
                val owner = bareRepo.groupValues[1]
                val repo = bareRepo.groupValues[2].removeSuffix(".git")
                for (branch in listOf("builds", "main", "master")) {
                    for (file in listOf("repo.json", "plugins.json")) {
                        candidates.add("https://raw.githubusercontent.com/$owner/$repo/refs/heads/$branch/$file")
                        candidates.add("https://raw.githubusercontent.com/$owner/$repo/$branch/$file")
                    }
                }
                return candidates.distinct()
            }
        }

        // 3. GitLab web URLs (/-/blob/ -> /-/raw/)
        if (urlNoQuery.contains("gitlab.com", ignoreCase = true)) {
            if (urlNoQuery.contains("/-/blob/")) {
                candidates.add(urlNoQuery.replace("/-/blob/", "/-/raw/"))
                return candidates.distinct()
            }
            if (!urlNoQuery.endsWith(".json", ignoreCase = true)) {
                val clean = urlNoQuery.trimEnd('/').removeSuffix(".git")
                for (branch in listOf("builds", "main", "master")) {
                    candidates.add("$clean/-/raw/$branch/repo.json")
                    candidates.add("$clean/-/raw/$branch/plugins.json")
                }
            }
        }

        // 4. Codeberg web URLs (/src/ -> /raw/)
        if (urlNoQuery.contains("codeberg.org", ignoreCase = true)) {
            if (urlNoQuery.contains("/src/")) {
                candidates.add(urlNoQuery.replace("/src/", "/raw/"))
                return candidates.distinct()
            }
        }

        // 5. Direct JSON or generic URLs
        candidates.add(url)
        if (!urlNoQuery.endsWith(".json", ignoreCase = true)) {
            val clean = urlNoQuery.trimEnd('/')
            candidates.add("$clean/repo.json")
            candidates.add("$clean/plugins.json")
        }
        return candidates.distinct()
    }

    fun normalizeUrl(rawUrl: String): String = resolveCandidateUrls(rawUrl).firstOrNull() ?: rawUrl.trim()

    fun isValidUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("cloudstreamrepo://", ignoreCase = true)
    }

    private fun stripBom(text: String): String =
        text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').trimEnd()

    private fun resolveRelativeUrl(baseUrl: String, maybeRelative: String): String {
        val trimmed = maybeRelative.trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("//")) return "https:$trimmed"
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return resolveCandidateUrls(trimmed).firstOrNull() ?: trimmed
        }
        return try {
            java.net.URI(baseUrl).resolve(trimmed).toString()
        } catch (_: Exception) {
            trimmed
        }
    }

    suspend fun fetchAndValidateRepository(rawUrl: String): RepoValidationResult = withContext(Dispatchers.IO) {
        val candidateUrls = resolveCandidateUrls(rawUrl)
        if (candidateUrls.isEmpty()) {
            return@withContext RepoValidationResult.Error(
                message = "Invalid URL format. Enter an http(s) or cloudstreamrepo:// URL."
            )
        }

        var lastHttpCode: Int? = null
        var lastHttpMessage: String? = null
        var lastParseError: RepoValidationResult.Error? = null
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
                    .header("Cache-Control", "no-cache")
                    .build()

                client.newCall(request).execute().use { response ->
                    lastHttpCode = response.code
                    lastHttpMessage = response.message
                    if (response.isSuccessful) {
                        val body = response.body?.string()
                        if (!body.isNullOrBlank()) {
                            val parsed = parseManifestPayload(body, response.request.url.toString())
                            if (parsed is RepoValidationResult.Success) {
                                return@withContext parsed
                            } else if (parsed is RepoValidationResult.Error) {
                                // Keep trying remaining candidate URLs (e.g. HTML 200 or wrong branch)
                                lastParseError = parsed
                            }
                        }
                    }
                }
            } catch (e: SocketTimeoutException) {
                timeoutError = "Timed out requesting $candidate"
            } catch (e: IOException) {
                networkError = e.message ?: "Network error contacting $candidate"
            } catch (e: IllegalArgumentException) {
                networkError = e.message ?: "Invalid URL: $candidate"
            }
        }

        lastParseError?.let { parseErr ->
            return@withContext parseErr.copy(
                detailedError = buildString {
                    parseErr.detailedError?.let { append(it).append('\n') }
                    append("Attempted ${attempted.size} endpoint(s):\n")
                    append(attempted.joinToString("\n"))
                }
            )
        }

        val message = when {
            timeoutError != null -> "Network timeout: $timeoutError"
            lastHttpCode != null -> "HTTP $lastHttpCode${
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
            val trimmed = stripBom(jsonString)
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
                                array.optJSONObject(i)?.let {
                                    plugins.add(parsePluginObject(it, repoId, sourceUrl))
                                }
                            }
                        }

                        val pluginLists = mutableListOf<String>()
                        val listErrors = mutableListOf<String>()
                        json.optJSONArray("pluginLists")?.let { array ->
                            for (i in 0 until array.length()) {
                                val rawListUrl = array.optString(i)
                                if (rawListUrl.isBlank()) continue
                                val resolvedListUrl = resolveRelativeUrl(sourceUrl, rawListUrl)
                                pluginLists.add(resolvedListUrl)
                                try {
                                    plugins.addAll(fetchPluginList(resolvedListUrl, repoId))
                                } catch (e: Exception) {
                                    listErrors.add("$resolvedListUrl → ${e.message}")
                                }
                            }
                        }

                        val uniquePlugins = plugins.distinctBy { it.internalName }
                        if (uniquePlugins.isEmpty()) {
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
                                plugins = uniquePlugins
                            ),
                            uniquePlugins
                        )
                    }

                    trimmed.startsWith("[") -> {
                        val array = JSONArray(trimmed)
                        val plugins = mutableListOf<CloudStreamPluginManifest>()
                        for (i in 0 until array.length()) {
                            array.optJSONObject(i)?.let {
                                plugins.add(parsePluginObject(it, repoId, sourceUrl))
                            }
                        }
                        val uniquePlugins = plugins.distinctBy { it.internalName }
                        if (uniquePlugins.isEmpty()) {
                            return@withContext RepoValidationResult.Error(
                                message = "Plugin list contains no usable extension definitions.",
                                httpCode = 200
                            )
                        }
                        return@withContext buildSuccess(
                            CloudStreamRepoManifest(
                                name = "Plugin list (${uniquePlugins.size} extensions)",
                                description = "Direct plugin list loaded from $sourceUrl",
                                manifestVersion = 1,
                                url = sourceUrl,
                                plugins = uniquePlugins
                            ),
                            uniquePlugins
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
        val candidates = resolveCandidateUrls(listUrl)
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", ProviderHttp.USER_AGENT)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Cache-Control", "no-cache")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body?.string() ?: throw IOException("empty body")
                    val trimmed = stripBom(body)
                    val base = response.request.url.toString()
                    val array: JSONArray = when {
                        trimmed.startsWith("[") -> JSONArray(trimmed)
                        trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("plugins")
                            ?: throw IOException("JSON object has no 'plugins' array")
                        else -> throw IOException("plugin list is not valid JSON")
                    }
                    val results = mutableListOf<CloudStreamPluginManifest>()
                    for (i in 0 until array.length()) {
                        array.optJSONObject(i)?.let {
                            results.add(parsePluginObject(it, repoId, base))
                        }
                    }
                    return results
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("Unable to load plugin list: $listUrl")
    }

    fun parsePluginObject(
        json: JSONObject,
        repoId: String,
        baseUrl: String = ""
    ): CloudStreamPluginManifest {
        val name = json.optString("name", "").ifBlank { "Unnamed extension" }
        val internalName = json.optString("internalName", "")
            .ifBlank { name.replace(Regex("[^a-zA-Z0-9._-]"), "_") }
            .ifBlank { "plugin_" + Math.abs(json.toString().hashCode()) }
        val version = json.optInt("version", 1)
        val description = json.optString("description", "")
        val language = json.optString("language", "")
        val rawIconUrl = json.optString("iconUrl", "")
        val iconUrl = if (baseUrl.isNotBlank() && rawIconUrl.isNotBlank()) {
            resolveRelativeUrl(baseUrl, rawIconUrl)
        } else rawIconUrl
        val rawPluginUrl = json.optString("url", "")
        val pluginUrl = if (baseUrl.isNotBlank() && rawPluginUrl.isNotBlank()) {
            resolveRelativeUrl(baseUrl, rawPluginUrl)
        } else rawPluginUrl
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
                    "Ready: static catalog ($staticCount entries)"

            spec != null && spec.search != null ->
                ExtensionCompatibility.COMPATIBLE_WITH_ADAPTER to
                    "Ready: JSON adapter (${spec.baseUrl})"

            spec != null ->
                ExtensionCompatibility.UNSUPPORTED to
                    "Incomplete 'streamx' block (missing search endpoint or items)."

            isBytecodeUrl(pluginUrl) ->
                ExtensionCompatibility.BYTECODE_RESTRICTED to
                    "CloudStream .${pluginUrl.substringAfterLast('.').substringBefore('?')} extension (ready to install)"

            hasSpec ->
                ExtensionCompatibility.UNSUPPORTED to
                    "Malformed 'streamx' block (missing baseUrl or endpoints)."

            else ->
                ExtensionCompatibility.UNSUPPORTED to
                    "No downloadable .cs3 URL or 'streamx' block found in manifest."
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
        val lower = url.substringBefore('?').substringBefore('#').lowercase()
        return lower.endsWith(".cs3") || lower.endsWith(".dex") || lower.endsWith(".jar") ||
            lower.endsWith(".apk")
    }
}
