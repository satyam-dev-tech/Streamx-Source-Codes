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

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 16
    }

    private val downloadDispatcher = Dispatcher().apply {
        maxRequests = 32
        maxRequestsPerHost = 16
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

    /** High-throughput client tuned for multi-segment parallel media downloads. */
    val downloadClient: OkHttpClient
        get() = _downloadClient ?: synchronized(this) {
            _downloadClient ?: baseBuilder(downloadDispatcher)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
                .also { _downloadClient = it }
        }

    /**
     * Dedicated live video streaming client:
     * - Isolated pool & dispatcher so background downloads never starve playback or Range seeks.
     * - HTTP/1.1 keep-alive avoids HTTP/2 RST_STREAM & omitted Content-Length bugs on video proxies.
     * - [ProgressiveRangeInterceptor] adds `Range: bytes=0-` on progressive video requests so servers
     *   return `206 Partial Content` with exact `Content-Range` totals (fixes "Server blocks skipping"
     *   across 4K/1080p/720p/480p MKV/MP4 streams). Automatically falls back without `Range` on
     *   capped partial chunks or `400/416/501` responses so playback is never truncated.
     */
    val streamClient: OkHttpClient
        get() = _streamClient ?: synchronized(this) {
            _streamClient ?: baseBuilder(
                dispatcher = streamDispatcher,
                pool = streamPool,
                protocols = listOf(Protocol.HTTP_1_1)
            )
                .addNetworkInterceptor(ProgressiveRangeInterceptor)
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
        sharedPool.evictAll()
        streamPool.evictAll()
        try {
            apiCache?.evictAll()
            providerCache?.evictAll()
        } catch (_: Exception) {
        }
    }

    /**
     * Forces open-ended `Range: bytes=0-` on progressive video GET requests that omit `Range`,
     * ensuring CDNs/proxies that otherwise use `Transfer-Encoding: chunked` expose their real
     * byte length for ExoPlayer MKV/MP4 seeking. Retries cleanly without `Range` if rejected
     * or if the server caps the chunk below the full file size.
     */
    private object ProgressiveRangeInterceptor : okhttp3.Interceptor {
        private val SKIP_EXTENSIONS = listOf(".m3u8", ".mpd", ".vtt", ".srt", ".ass", ".ssa", ".ttml", ".json")
        private val CONTENT_RANGE_REGEX = Regex("""bytes\s+(\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)

        override fun intercept(chain: okhttp3.Interceptor.Chain): okhttp3.Response {
            val original = chain.request()
            if (original.method != "GET" || original.header("Range") != null) {
                return chain.proceed(original)
            }
            val lowerPath = original.url.encodedPath.lowercase()
            if (SKIP_EXTENSIONS.any { lowerPath.endsWith(it) }) {
                return chain.proceed(original)
            }

            val rangedReq = original.newBuilder()
                .header("Range", "bytes=0-")
                .header("Accept-Encoding", "identity")
                .build()

            val resp = chain.proceed(rangedReq)
            val code = resp.code
            if (code == 416 || code == 400 || code == 501) {
                resp.close()
                return chain.proceed(original)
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
                        return chain.proceed(original)
                    }
                }
            }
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
