package com.example.network

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Unified, high-throughput HTTP networking stack for StreamX.
 *
 * Isolates live video streaming ([streamClient]) from background downloads ([downloadClient])
 * and uses HTTP/1.1 keep-alive for video streams to avoid HTTP/2 multiplexing stalls on video CDNs.
 */
object StreamXNetwork {

    private const val API_CACHE_BYTES = 30L * 1024L * 1024L       // 30 MB
    private const val PROVIDER_CACHE_BYTES = 16L * 1024L * 1024L  // 16 MB
    private const val VIDEO_CACHE_BYTES = 250L * 1024L * 1024L    // 250 MB LRU stream cache
    private const val DNS_TTL_MS = 5L * 60L * 1000L               // 5 minutes

    private val sharedPool = ConnectionPool(
        maxIdleConnections = 16,
        keepAliveDuration = 5,
        timeUnit = TimeUnit.MINUTES
    )

    private val streamPool = ConnectionPool(
        maxIdleConnections = 12,
        keepAliveDuration = 3,
        timeUnit = TimeUnit.MINUTES
    )

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 12
    }

    private val downloadDispatcher = Dispatcher().apply {
        maxRequests = 32
        maxRequestsPerHost = 16
    }

    private val streamDispatcher = Dispatcher().apply {
        maxRequests = 32
        maxRequestsPerHost = 12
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

    @Volatile
    private var _videoCache: SimpleCache? = null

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

    /** Fast-fail client with HTTP disk cache for metadata APIs (OMDb, MDBList). */
    val apiClient: OkHttpClient
        get() = _apiClient ?: synchronized(this) {
            _apiClient ?: baseBuilder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .apply { apiCache?.let { cache(it) } }
                .build()
                .also { _apiClient = it }
        }

    /** Resilient client with HTTP disk cache for repository manifests and provider endpoints. */
    val providerClient: OkHttpClient
        get() = _providerClient ?: synchronized(this) {
            _providerClient ?: baseBuilder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .apply { providerCache?.let { cache(it) } }
                .build()
                .also { _providerClient = it }
        }

    /**
     * High-throughput client tuned for multi-segment parallel media downloads.
     */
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
     * - Completely isolated pool & dispatcher so background downloads never starve playback.
     * - Uses HTTP/1.1 keep-alive to avoid HTTP/2 head-of-line stalling/throttling on video CDNs.
     */
    val streamClient: OkHttpClient
        get() = _streamClient ?: synchronized(this) {
            _streamClient ?: baseBuilder(
                dispatcher = streamDispatcher,
                pool = streamPool,
                protocols = listOf(Protocol.HTTP_1_1)
            )
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .build()
                .also { _streamClient = it }
        }

    /** Optimized client for Coil poster/backdrop image loading. */
    val imageClient: OkHttpClient
        get() = _imageClient ?: synchronized(this) {
            _imageClient ?: baseBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
                .also { _imageClient = it }
        }

    /**
     * Shared 250 MB LRU Media3 streaming cache for smooth playback and instant seeking.
     */
    @OptIn(UnstableApi::class)
    fun getVideoCache(context: Context): SimpleCache {
        return _videoCache ?: synchronized(this) {
            _videoCache ?: run {
                val dir = File(context.applicationContext.cacheDir, "streamx_video_cache")
                val evictor = LeastRecentlyUsedCacheEvictor(VIDEO_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(context.applicationContext)
                SimpleCache(dir, evictor, dbProvider).also { _videoCache = it }
            }
        }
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
     * Lightweight thread-safe DNS cache with TTL and stale-entry fallback on transient failures.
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
