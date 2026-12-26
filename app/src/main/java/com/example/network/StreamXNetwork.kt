package com.example.network

import android.content.Context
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
 * Replaces five previously isolated OkHttpClient instances with a single shared connection pool,
 * dispatcher, HTTP/2 multiplexing, TTL DNS cache, and disk caching for API/manifest/image calls.
 */
object StreamXNetwork {

    private const val API_CACHE_BYTES = 30L * 1024L * 1024L       // 30 MB
    private const val PROVIDER_CACHE_BYTES = 16L * 1024L * 1024L  // 16 MB
    private const val DNS_TTL_MS = 5L * 60L * 1000L               // 5 minutes

    private val sharedPool = ConnectionPool(
        maxIdleConnections = 16,
        keepAliveDuration = 5,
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
        // Rebuild clients so they pick up the disk caches immediately.
        _apiClient = null
        _providerClient = null
        _imageClient = null
        initialized = true
    }

    private fun baseBuilder(dispatcher: Dispatcher = sharedDispatcher): OkHttpClient.Builder {
        return OkHttpClient.Builder()
            .connectionPool(sharedPool)
            .dispatcher(dispatcher)
            .dns(cachedDns)
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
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
     * Uses a dedicated dispatcher with higher per-host concurrency and skips disk caching.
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

    /** Optimized client for Coil poster/backdrop image loading. */
    val imageClient: OkHttpClient
        get() = _imageClient ?: synchronized(this) {
            _imageClient ?: baseBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
                .also { _imageClient = it }
        }

    /** Evicts cached DNS entries and idle connections (e.g., on user request or network reset). */
    fun resetNetworkCache() {
        cachedDns.clear()
        sharedPool.evictAll()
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
