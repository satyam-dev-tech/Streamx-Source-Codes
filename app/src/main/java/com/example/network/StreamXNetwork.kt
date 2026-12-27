package com.example.network

import android.content.Context
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Unified, high-throughput, resilient HTTP networking stack for StreamX.
 *
 * - IPv4-first TTL DNS cache prevents dual-stack IPv6 blackhole timeouts on mobile/Wi-Fi networks.
 * - Isolated connection pools & dispatchers prevent background downloads from starving live playback.
 * - Supports HTTP/2 with automatic HTTP/1.1 fallback across all CDNs.
 */
object StreamXNetwork {

    private const val API_CACHE_BYTES = 30L * 1024L * 1024L       // 30 MB
    private const val PROVIDER_CACHE_BYTES = 16L * 1024L * 1024L  // 16 MB
    private const val DNS_TTL_MS = 10L * 60L * 1000L              // 10 minutes

    private val sharedPool = ConnectionPool(
        maxIdleConnections = 20,
        keepAliveDuration = 5,
        timeUnit = TimeUnit.MINUTES
    )

    private val streamPool = ConnectionPool(
        maxIdleConnections = 16,
        keepAliveDuration = 5,
        timeUnit = TimeUnit.MINUTES
    )

    private val downloadPool = ConnectionPool(
        maxIdleConnections = 24,
        keepAliveDuration = 5,
        timeUnit = TimeUnit.MINUTES
    )

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 16
    }

    private val downloadDispatcher = Dispatcher().apply {
        maxRequests = 48
        maxRequestsPerHost = 24
    }

    private val streamDispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 24
    }

    private val cachedDns = TtlDnsCache(DNS_TTL_MS)

    @Volatile
    private var apiCache: Cache? = null

    @Volatile
    private var providerCache: Cache? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var _apiClient: OkHttpClient? = null

    @Volatile
    private var _providerClient: OkHttpClient? = null

    @Volatile
    private var _downloadClient: OkHttpClient? = null

    @Volatile
    private var _streamClient: OkHttpClient? = null

    @Volatile
    private var _imageClient: OkHttpClient? = null

    /**
     * Initializes disk caches once on app startup. Safe to call multiple times.
     */
    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val cacheRoot = File(context.applicationContext.cacheDir, "streamx_http")
        apiCache = Cache(File(cacheRoot, "api"), API_CACHE_BYTES)
        providerCache = Cache(File(cacheRoot, "providers"), PROVIDER_CACHE_BYTES)
        _apiClient = null
        _providerClient = null
        _imageClient = null
        initialized = true
    }

    private fun baseBuilder(
        dispatcher: Dispatcher = sharedDispatcher,
        pool: ConnectionPool = sharedPool,
        protocols: List<Protocol> = listOf(Protocol.HTTP_2, Protocol.HTTP_1_1)
    ): OkHttpClient.Builder {
        return OkHttpClient.Builder()
            .connectionPool(pool)
            .dispatcher(dispatcher)
            .dns(cachedDns)
            .protocols(protocols)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
    }

    /** Metadata APIs (OMDb, MDBList) with disk cache and resilient timeouts. */
    val apiClient: OkHttpClient
        get() = _apiClient ?: synchronized(this) {
            _apiClient ?: baseBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .apply { apiCache?.let { cache(it) } }
                .build()
                .also { _apiClient = it }
        }

    /** Repository manifests and provider endpoints with HTTP disk cache. */
    val providerClient: OkHttpClient
        get() = _providerClient ?: synchronized(this) {
            _providerClient ?: baseBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .apply { providerCache?.let { cache(it) } }
                .build()
                .also { _providerClient = it }
        }

    /**
     * High-throughput isolated client tuned for stable parallel media downloads:
     * - Dedicated [downloadPool] prevents images/metadata from evicting warm keep-alive sockets.
     * - HTTP/1.1 avoids HTTP/2 single-TCP head-of-line blocking & CDN RST_STREAM drops.
     * - 45s readTimeout recovers stalled half-open sockets quickly without dropping healthy links.
     */
    val downloadClient: OkHttpClient
        get() = _downloadClient ?: synchronized(this) {
            _downloadClient ?: baseBuilder(
                dispatcher = downloadDispatcher,
                pool = downloadPool,
                protocols = listOf(Protocol.HTTP_1_1)
            )
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
                .also { _downloadClient = it }
        }

    /** Live HTTP response diagnostics captured per stream URL for player seek troubleshooting. */
    data class StreamHttpDiag(
        val statusCode: Int,
        val contentLength: String,
        val contentRange: String,
        val acceptRanges: String,
        val contentType: String,
        val transferEncoding: String,
        val timestampMs: Long = System.currentTimeMillis()
    ) {
        fun summary(): String {
            val parts = mutableListOf<String>()
            parts.add("HTTP $statusCode")
            if (acceptRanges.isNotBlank()) parts.add("AR:$acceptRanges")
            if (contentRange.isNotBlank()) parts.add("CR:$contentRange")
            else if (contentLength.isNotBlank()) parts.add("CL:$contentLength")
            if (transferEncoding.isNotBlank()) parts.add("TE:$transferEncoding")
            if (contentType.isNotBlank()) parts.add(contentType.substringBefore(';'))
            return parts.joinToString(" · ")
        }
    }

    private val streamDiagMap = ConcurrentHashMap<String, StreamHttpDiag>()

    fun getStreamDiag(url: String): StreamHttpDiag? = streamDiagMap[url]

    /**
     * Dedicated live video streaming client:
     * - Isolated pool & dispatcher so background downloads never starve playback or Range seeks.
     * - HTTP/1.1 keep-alive avoids HTTP/2 RST_STREAM & omitted Content-Length bugs on video proxies.
     * - [ProgressiveRangeInterceptor] runs as an **application interceptor** (allowed to retry;
     *   OkHttp forbids calling `chain.proceed()` twice inside a network interceptor!). It adds
     *   `Range: bytes=0-` + `Accept-Encoding: identity` on progressive video requests so servers
     *   expose exact `Content-Range` byte totals instead of `Transfer-Encoding: chunked`, and
     *   safely retries without `Range` on `400/416/501` or capped partial-chunk responses.
     */
    val streamClient: OkHttpClient
        get() = _streamClient ?: synchronized(this) {
            _streamClient ?: baseBuilder(
                dispatcher = streamDispatcher,
                pool = streamPool,
                protocols = listOf(Protocol.HTTP_1_1)
            )
                .addInterceptor(ProgressiveRangeInterceptor)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(35, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
                .also { _streamClient = it }
        }

    /** Optimized client for Coil poster/backdrop image loading. */
    val imageClient: OkHttpClient
        get() = _imageClient ?: synchronized(this) {
            _imageClient ?: baseBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
                .also { _imageClient = it }
        }

    /** Evicts cached DNS entries and idle connections. */
    fun resetNetworkCache() {
        cachedDns.clear()
        streamDiagMap.clear()
        sharedPool.evictAll()
        streamPool.evictAll()
        downloadPool.evictAll()
        try {
            apiCache?.evictAll()
            providerCache?.evictAll()
        } catch (_: Exception) {
        }
    }

    /**
     * Forces open-ended `Range: bytes=0-` on progressive video GET requests that omit `Range`,
     * ensuring CDNs/proxies that otherwise use `Transfer-Encoding: chunked` expose their real
     * byte length for ExoPlayer MKV/MP4 seeking. Runs as an application interceptor so retrying
     * cleanly without `Range` on `400/416/501` or capped chunks never throws OkHttp's
     * `IllegalStateException: network interceptor must call proceed() exactly once`.
     */
    private object ProgressiveRangeInterceptor : okhttp3.Interceptor {
        private val PROGRESSIVE_EXTENSIONS = listOf(".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi", ".ts")
        private val CONTENT_RANGE_REGEX = Regex("""bytes\s+(\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
        private val RETRY_WITHOUT_RANGE_CODES = setOf(400, 403, 405, 416, 500, 501, 502)

        private fun recordDiag(originalUrl: String, resp: okhttp3.Response) {
            val diag = StreamHttpDiag(
                statusCode = resp.code,
                contentLength = resp.header("Content-Length").orEmpty(),
                contentRange = resp.header("Content-Range").orEmpty(),
                acceptRanges = resp.header("Accept-Ranges").orEmpty(),
                contentType = resp.header("Content-Type").orEmpty(),
                transferEncoding = resp.header("Transfer-Encoding").orEmpty()
            )
            streamDiagMap[originalUrl] = diag
            val finalUrl = resp.request.url.toString()
            if (finalUrl != originalUrl) {
                streamDiagMap[finalUrl] = diag
            }
        }

        override fun intercept(chain: okhttp3.Interceptor.Chain): okhttp3.Response {
            val original = chain.request()
            val originalUrl = original.url.toString()
            if (original.method != "GET") {
                return chain.proceed(original)
            }
            if (original.header("Range") != null) {
                val resp = chain.proceed(original)
                recordDiag(originalUrl, resp)
                return resp
            }
            val lowerPath = original.url.encodedPath.lowercase()
            // Only inject Range: bytes=0- on known progressive video files; extensionless proxy URLs
            // and HLS/DASH manifests frequently reject forced Range headers with 403/405/500!
            if (PROGRESSIVE_EXTENSIONS.none { lowerPath.endsWith(it) }) {
                return chain.proceed(original).also { recordDiag(originalUrl, it) }
            }

            val rangedReq = original.newBuilder()
                .header("Range", "bytes=0-")
                .header("Accept-Encoding", "identity")
                .build()

            val resp = chain.proceed(rangedReq)
            val code = resp.code
            if (code in RETRY_WITHOUT_RANGE_CODES) {
                resp.close()
                val fallback = chain.proceed(original)
                recordDiag(originalUrl, fallback)
                return fallback
            }
            if (code == 206) {
                val cr = resp.header("Content-Range")
                val match = cr?.let { CONTENT_RANGE_REGEX.find(it) }
                if (match != null) {
                    val end = match.groupValues[2].toLongOrNull()
                    val total = match.groupValues[3].toLongOrNull()
                    if (end != null && total != null && total > 0L && end + 1L < total) {
                        // Server capped an open-ended range to a partial chunk; retry without Range
                        // so ExoPlayer doesn't prematurely hit EOF after the first chunk.
                        resp.close()
                        val fallback = chain.proceed(original)
                        recordDiag(originalUrl, fallback)
                        return fallback
                    }
                }
            }
            recordDiag(originalUrl, resp)
            return resp
        }
    }

    /**
     * IPv4-first thread-safe DNS cache with TTL and stale-entry fallback.
     * Sorting IPv4 ahead of IPv6 prevents blackholed/slow IPv6 routes on mobile & Wi-Fi networks
     * from causing phantom connection timeouts when internet connectivity is actually fast.
     */
    private class TtlDnsCache(private val ttlMs: Long) : Dns {
        private data class Entry(val addresses: List<InetAddress>, val expiresAt: Long)

        private val cache = ConcurrentHashMap<String, Entry>()

        override fun lookup(hostname: String): List<InetAddress> {
            val key = hostname.lowercase()
            val now = System.currentTimeMillis()
            val cached = cache[key]
            if (cached != null && now < cached.expiresAt && cached.addresses.isNotEmpty()) {
                return cached.addresses
            }
            return try {
                val resolved = Dns.SYSTEM.lookup(hostname)
                    .sortedBy { addr -> if (addr is Inet4Address) 0 else 1 }
                if (resolved.isNotEmpty()) {
                    cache[key] = Entry(resolved, now + ttlMs)
                }
                resolved
            } catch (e: UnknownHostException) {
                if (cached != null && cached.addresses.isNotEmpty()) {
                    cached.addresses
                } else {
                    throw e
                }
            }
        }

        fun clear() {
            cache.clear()
        }
    }
}
