package com.example.download

import android.content.Context
import android.os.StatFs
import android.util.Log
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.StreamXPreferences
import com.example.model.DownloadInfo
import com.example.model.DownloadStatus
import com.example.network.StreamXNetwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.URI
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Live telemetry for an active download, kept in memory to avoid thrashing Room DB at high frame rates.
 */
data class DownloadMetrics(
    val bytesPerSecond: Long = 0L,
    val etaSeconds: Long = -1L,
    val activeConnections: Int = 1,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val progress: Float = 0f
)

data class DownloadNotificationSummary(
    val activeCount: Int,
    val title: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long,
    val etaSeconds: Long,
    val progressPercent: Int
)

private data class DownloadSegment(
    val index: Int,
    val start: Long,
    @Volatile var current: Long,
    val end: Long
) {
    val isComplete: Boolean get() = current > end
    val downloaded: Long get() = (current - start).coerceAtLeast(0L)
}

private data class HlsSegment(
    val url: String,
    val sequence: Long,
    val keyUrl: String? = null,
    val keyIv: ByteArray? = null
)

/**
 * Resilient offline download manager for movies & episodes:
 * - Deterministic short SHA-256 filenames (`dl_<16-hex>`) eliminate `ENAMETOOLONG` crashes on long
 *   CloudStream `.cs3` URL IDs.
 * - Backed by `DownloadForegroundService` (dataSync + WakeLock + WifiLock + live notification)
 *   so downloads keep running when leaving the app or swiping it away from Recents.
 * - Shared `AtomicLong` `totalBytesRef` + byte-by-byte HLS streaming progress ensure smooth,
 *   accurate live percentages for progressive MP4/MKV and HLS `.m3u8` downloads.
 * - Parallel HTTP Range segmentation with 3x segment retry AND automatic fallback to single-stream
 *   HTTP/1.1 download if a CDN rejects/throttles parallel Range connections.
 * - Captures and exposes exact failure reasons (`failureReasons`) for transparent UI debugging.
 */
class DownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val preferences: StreamXPreferences? = null,
    private val client: OkHttpClient = StreamXNetwork.downloadClient
) {
    companion object {
        private const val TAG = "StreamXDownload"
        private const val IO_BUFFER_BYTES = 256 * 1024                // 256 KB per stream
        private const val MIN_PARALLEL_BYTES = 2L * 1024L * 1024L     // 2 MB threshold for multi-segment
        private const val DB_FLUSH_INTERVAL_MS = 1000L
        private const val METRICS_INTERVAL_MS = 350L
        private const val MAX_THREADS = 8
        private const val DEFAULT_THREADS = 4
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        fun makeSafeDownloadId(mediaId: String, episodeId: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$mediaId::$episodeId".toByteArray(Charsets.UTF_8))
            val hex = buildString(16) {
                for (i in 0 until 8) {
                    val b = digest[i].toInt() and 0xFF
                    append("0123456789abcdef"[b ushr 4])
                    append("0123456789abcdef"[b and 0x0F])
                }
            }
            return "dl_$hex"
        }

        private fun parseTotalFromContentRange(header: String?): Long {
            if (header.isNullOrBlank()) return -1L
            val slashIdx = header.lastIndexOf('/')
            if (slashIdx < 0 || slashIdx == header.lastIndex) return -1L
            return header.substring(slashIdx + 1).trim().toLongOrNull()?.takeIf { it > 0L } ?: -1L
        }
    }

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeTitles = ConcurrentHashMap<String, String>()

    private val _liveMetrics = MutableStateFlow<Map<String, DownloadMetrics>>(emptyMap())
    val liveMetrics: StateFlow<Map<String, DownloadMetrics>> = _liveMetrics.asStateFlow()

    private val _activeDownloadSummary = MutableStateFlow<DownloadNotificationSummary?>(null)
    val activeDownloadSummary: StateFlow<DownloadNotificationSummary?> = _activeDownloadSummary.asStateFlow()

    private val _failureReasons = MutableStateFlow<Map<String, String>>(emptyMap())
    val failureReasons: StateFlow<Map<String, String>> = _failureReasons.asStateFlow()

    init {
        recoverStaleDownloads()
    }

    private fun recoverStaleDownloads() {
        coroutineScope.launch {
            runCatching {
                val snapshot = downloadDao.getAllDownloads().first()
                snapshot.forEach { entity ->
                    if ((entity.status == DownloadStatus.DOWNLOADING.name ||
                            entity.status == DownloadStatus.QUEUED.name) &&
                        activeJobs[entity.id]?.isActive != true
                    ) {
                        downloadDao.insertOrUpdate(entity.copy(status = DownloadStatus.PAUSED.name))
                    }
                }
            }
        }
    }

    fun hasActiveDownloads(): Boolean = activeJobs.values.any { it.isActive }

    private fun updateMetricsAndSummary(downloadId: String, metrics: DownloadMetrics) {
        _liveMetrics.update { it + (downloadId to metrics) }
        refreshNotificationSummary(_liveMetrics.value)
    }

    private fun removeMetricsAndRefresh(downloadId: String) {
        _liveMetrics.update { it - downloadId }
        refreshNotificationSummary(_liveMetrics.value)
    }

    private fun refreshNotificationSummary(metricsMap: Map<String, DownloadMetrics> = _liveMetrics.value) {
        val activeIds = activeJobs.entries.filter { it.value.isActive }.map { it.key }
        if (activeIds.isEmpty()) {
            _activeDownloadSummary.value = null
            return
        }
        val primaryId = activeIds.first()
        val primaryTitle = activeTitles[primaryId] ?: "Movie download"
        var totalDownloaded = 0L
        var totalSize = 0L
        var totalSpeed = 0L
        var allHaveKnownSize = true
        for (id in activeIds) {
            val m = metricsMap[id]
            totalDownloaded += m?.downloadedBytes ?: 0L
            totalSpeed += m?.bytesPerSecond ?: 0L
            val t = m?.totalBytes ?: 0L
            if (t > 0L) {
                totalSize += t
            } else {
                allHaveKnownSize = false
            }
        }
        val effectiveTotal = if (allHaveKnownSize && totalSize > 0L) totalSize else {
            val primaryTotal = metricsMap[primaryId]?.totalBytes ?: 0L
            if (activeIds.size == 1 && primaryTotal > 0L) primaryTotal else 0L
        }
        val progressPercent = if (effectiveTotal > 0L) {
            ((totalDownloaded.toDouble() / effectiveTotal.toDouble()) * 100.0).toInt().coerceIn(0, 99)
        } else 0
        val etaSeconds = if (effectiveTotal > 0L && totalSpeed > 0L) {
            ((effectiveTotal - totalDownloaded).coerceAtLeast(0L) / totalSpeed)
        } else -1L

        _activeDownloadSummary.value = DownloadNotificationSummary(
            activeCount = activeIds.size,
            title = primaryTitle,
            downloadedBytes = totalDownloaded,
            totalBytes = effectiveTotal,
            bytesPerSecond = totalSpeed,
            etaSeconds = etaSeconds,
            progressPercent = progressPercent
        )
    }

    val allDownloads: Flow<List<DownloadInfo>> = downloadDao.getAllDownloads().map { list ->
        val loadedErrors = HashMap<String, String>()
        val infos = list.map { entity ->
            val status = try {
                DownloadStatus.valueOf(entity.status)
            } catch (_: Exception) {
                DownloadStatus.FAILED
            }
            if (status == DownloadStatus.FAILED && !_failureReasons.value.containsKey(entity.id)) {
                readErrorFile(entity.id)?.let { loadedErrors[entity.id] = it }
            }
            DownloadInfo(
                id = entity.id,
                mediaId = entity.mediaId,
                episodeId = entity.episodeId,
                title = entity.title,
                subTitle = entity.subTitle,
                posterUrl = entity.posterUrl,
                streamUrl = entity.streamUrl,
                progress = entity.progress,
                status = status,
                totalBytes = entity.totalBytes,
                downloadedBytes = entity.downloadedBytes,
                localFilePath = entity.localFilePath,
                timestamp = entity.timestamp
            )
        }
        if (loadedErrors.isNotEmpty()) {
            _failureReasons.update { it + loadedErrors }
        }
        infos
    }

    private fun getDownloadsDir(): File {
        val dir = File(context.filesDir, "streamx_downloads")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getTempFile(downloadId: String): File =
        File(getDownloadsDir(), "${downloadId}.part")

    private fun getMetaFile(downloadId: String): File =
        File(getDownloadsDir(), "${downloadId}.meta")

    private fun getHeadersFile(downloadId: String): File =
        File(getDownloadsDir(), "${downloadId}.headers.json")

    private fun getErrorFile(downloadId: String): File =
        File(getDownloadsDir(), "${downloadId}.err")

    private fun saveFailureReason(downloadId: String, reason: String) {
        val clean = reason.trim().ifBlank { "Download failed" }
        Log.e(TAG, "[$downloadId] FAILED: $clean")
        _failureReasons.update { it + (downloadId to clean) }
        runCatching { getErrorFile(downloadId).writeText(clean) }
    }

    private fun clearFailureReason(downloadId: String) {
        _failureReasons.update { it - downloadId }
        runCatching { getErrorFile(downloadId).delete() }
    }

    private fun readErrorFile(downloadId: String): String? = runCatching {
        val f = getErrorFile(downloadId)
        if (f.exists()) f.readText().takeIf { it.isNotBlank() } else null
    }.getOrNull()

    private fun saveHeaders(downloadId: String, headers: Map<String, String>) {
        if (headers.isEmpty()) return
        runCatching {
            val obj = JSONObject()
            headers.forEach { (k, v) -> obj.put(k, v) }
            getHeadersFile(downloadId).writeText(obj.toString())
        }
    }

    private fun loadHeaders(downloadId: String): Map<String, String> {
        val f = getHeadersFile(downloadId)
        if (!f.exists()) return emptyMap()
        return runCatching {
            val obj = JSONObject(f.readText())
            val map = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optString(k)
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun applyHeaders(
        builder: Request.Builder,
        headers: Map<String, String>,
        minimal: Boolean = false
    ): Request.Builder {
        var hasUa = false
        var uaValue = DEFAULT_UA
        headers.forEach { (rawK, rawV) ->
            val k = rawK.trim()
            val v = rawV.trim()
            if (k.isBlank() || v.isBlank()) return@forEach
            val lower = k.lowercase()
            if (lower == "host" || lower == "range" || lower == "content-length" || lower == "accept-encoding") {
                return@forEach
            }
            if (lower == "user-agent") {
                hasUa = true
                uaValue = v
                return@forEach
            }
            if (!minimal) {
                runCatching { builder.header(k, v) }
            }
        }
        runCatching { builder.header("User-Agent", if (hasUa) uaValue else DEFAULT_UA) }
            .onFailure { builder.header("User-Agent", DEFAULT_UA) }
        builder.header("Accept", "*/*")
        builder.header("Accept-Encoding", "identity")
        return builder
    }

    private fun chooseExtension(url: String, format: String): String {
        val f = format.lowercase()
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            f.contains("hls") || path.endsWith(".m3u8") -> "ts"
            f.contains("mkv") || path.endsWith(".mkv") -> "mkv"
            f.contains("webm") || path.endsWith(".webm") -> "webm"
            else -> "mp4"
        }
    }

    private fun normalizeDownloadUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    private suspend fun resolveThreadCount(): Int {
        return try {
            (preferences?.downloadThreads?.first() ?: DEFAULT_THREADS).coerceIn(1, MAX_THREADS)
        } catch (_: Exception) {
            DEFAULT_THREADS
        }
    }

    fun startDownload(
        mediaId: String,
        episodeId: String,
        title: String,
        subTitle: String,
        posterUrl: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        format: String = "",
        quality: String = ""
    ) {
        val cleanUrl = normalizeDownloadUrl(streamUrl)
        if (cleanUrl.isBlank()) return
        val downloadId = makeSafeDownloadId(mediaId, episodeId)
        val ext = chooseExtension(cleanUrl, format)
        val targetFile = File(getDownloadsDir(), "${downloadId}.$ext")

        // Avoid duplicating an already running job.
        activeJobs[downloadId]?.let { if (it.isActive) return }

        clearFailureReason(downloadId)
        activeTitles[downloadId] = title.ifBlank { "Movie download" }

        val effectiveHeaders = if (headers.isNotEmpty()) {
            saveHeaders(downloadId, headers)
            headers
        } else {
            loadHeaders(downloadId)
        }

        val displaySubTitle = buildString {
            append(subTitle.ifBlank { "Full video" })
            if (quality.isNotBlank() && !subTitle.contains(quality, ignoreCase = true)) {
                append(" · $quality")
            }
        }

        // Start the foreground service synchronously on caller so Android doesn't kill the process.
        DownloadForegroundService.ensureRunning(context)

        val job = coroutineScope.launch(Dispatchers.IO) {
            val existing = downloadDao.getDownloadById(downloadId)
            val resumeBytes = if (existing?.status == DownloadStatus.PAUSED.name) existing.downloadedBytes else 0L
            val resumeTotal = if (existing?.status == DownloadStatus.PAUSED.name) existing.totalBytes else 0L
            val resumeProgress = if (resumeTotal > 0L) (resumeBytes.toFloat() / resumeTotal.toFloat()).coerceIn(0f, 0.99f) else 0f

            val initialEntity = DownloadEntity(
                id = downloadId,
                mediaId = mediaId,
                episodeId = episodeId,
                title = title,
                subTitle = displaySubTitle,
                posterUrl = posterUrl,
                streamUrl = cleanUrl,
                progress = resumeProgress,
                status = DownloadStatus.DOWNLOADING.name,
                totalBytes = resumeTotal,
                downloadedBytes = resumeBytes,
                localFilePath = targetFile.absolutePath,
                timestamp = System.currentTimeMillis()
            )
            downloadDao.insertOrUpdate(initialEntity)
            updateMetricsAndSummary(
                downloadId,
                DownloadMetrics(
                    bytesPerSecond = 0L,
                    etaSeconds = -1L,
                    activeConnections = 1,
                    downloadedBytes = resumeBytes,
                    totalBytes = resumeTotal,
                    progress = resumeProgress
                )
            )
            performDownload(downloadId, cleanUrl, targetFile, initialEntity, effectiveHeaders, format)
        }
        activeJobs[downloadId] = job
        refreshNotificationSummary()
    }

    private fun isHlsUrl(url: String, format: String): Boolean {
        val f = format.lowercase()
        val p = url.substringBefore('?').substringBefore('#').lowercase()
        return f.contains("hls") || p.endsWith(".m3u8")
    }

    private fun probeServer(url: String, headers: Map<String, String>): Triple<Long, Boolean, String> {
        // 1. Try lightweight HEAD request first.
        try {
            val headReq = applyHeaders(Request.Builder().url(url).head(), headers).build()
            client.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val length = resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
                    val acceptsRanges = resp.header("Accept-Ranges")
                        ?.contains("bytes", ignoreCase = true) == true
                    val ct = resp.header("Content-Type").orEmpty()
                    if (length > 0L || ct.contains("mpegurl", true)) {
                        return Triple(length, acceptsRanges, ct)
                    }
                }
            }
        } catch (_: Exception) {
        }

        // 2. Fallback: GET single byte probe (works on servers that block HEAD).
        return try {
            val rangeReq = applyHeaders(
                Request.Builder().url(url).header("Range", "bytes=0-0"),
                headers
            ).build()
            client.newCall(rangeReq).execute().use { resp ->
                val ct = resp.header("Content-Type").orEmpty()
                when (resp.code) {
                    206 -> {
                        val total = parseTotalFromContentRange(resp.header("Content-Range"))
                        Triple(total, total > 0L, ct)
                    }
                    200 -> {
                        val total = resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
                        Triple(total, false, ct)
                    }
                    else -> Triple(-1L, false, ct)
                }
            }
        } catch (_: Exception) {
            Triple(-1L, false, "")
        }
    }

    private suspend fun performDownload(
        downloadId: String,
        url: String,
        targetFile: File,
        baseEntity: DownloadEntity,
        headers: Map<String, String>,
        format: String
    ) {
        val tempFile = getTempFile(downloadId)
        val metaFile = getMetaFile(downloadId)
        val downloadedCounter = AtomicLong(baseEntity.downloadedBytes.coerceAtLeast(0L))
        val totalBytesRef = AtomicLong(baseEntity.totalBytes.coerceAtLeast(0L))

        try {
            getDownloadsDir().mkdirs()
            val desiredThreads = resolveThreadCount()

            if (isHlsUrl(url, format)) {
                val hlsTarget = File(getDownloadsDir(), "${downloadId}.ts")
                performHlsDownload(
                    downloadId = downloadId,
                    playlistUrl = url,
                    targetFile = hlsTarget,
                    tempFile = tempFile,
                    baseEntity = baseEntity.copy(localFilePath = hlsTarget.absolutePath),
                    headers = headers,
                    threadCount = desiredThreads.coerceAtMost(4),
                    downloadedCounter = downloadedCounter,
                    totalBytesRef = totalBytesRef
                )
                DownloadForegroundService.showResultNotification(
                    context = context,
                    idKey = downloadId,
                    title = baseEntity.title,
                    completed = true,
                    detail = "Saved for offline playback"
                )
                return
            }

            val (probedLength, supportsRanges, contentType) = probeServer(url, headers)
            if (contentType.contains("mpegurl", ignoreCase = true)) {
                val hlsTarget = File(getDownloadsDir(), "${downloadId}.ts")
                performHlsDownload(
                    downloadId = downloadId,
                    playlistUrl = url,
                    targetFile = hlsTarget,
                    tempFile = tempFile,
                    baseEntity = baseEntity.copy(localFilePath = hlsTarget.absolutePath),
                    headers = headers,
                    threadCount = desiredThreads.coerceAtMost(4),
                    downloadedCounter = downloadedCounter,
                    totalBytesRef = totalBytesRef
                )
                DownloadForegroundService.showResultNotification(
                    context = context,
                    idKey = downloadId,
                    title = baseEntity.title,
                    completed = true,
                    detail = "Saved for offline playback"
                )
                return
            }

            if (probedLength > 0L) {
                totalBytesRef.set(probedLength)
            }
            val useParallel = supportsRanges && probedLength >= MIN_PARALLEL_BYTES && desiredThreads > 1

            if (useParallel) {
                try {
                    performParallelDownload(
                        downloadId = downloadId,
                        url = url,
                        targetFile = targetFile,
                        tempFile = tempFile,
                        metaFile = metaFile,
                        baseEntity = baseEntity,
                        probedLength = probedLength,
                        desiredThreads = desiredThreads.coerceAtMost(4),
                        downloadedCounter = downloadedCounter,
                        totalBytesRef = totalBytesRef,
                        headers = headers
                    )
                    DownloadForegroundService.showResultNotification(
                        context = context,
                        idKey = downloadId,
                        title = baseEntity.title,
                        completed = true,
                        detail = "Saved for offline playback"
                    )
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (parallelErr: Exception) {
                    Log.w(TAG, "[$downloadId] Parallel failed (${parallelErr.message}); falling back to single-stream")
                    runCatching { metaFile.delete() }
                    runCatching { tempFile.delete() }
                    downloadedCounter.set(0L)
                }
            }

            val isHlsDetected = performSingleStreamDownload(
                downloadId = downloadId,
                url = url,
                targetFile = targetFile,
                tempFile = tempFile,
                metaFile = metaFile,
                baseEntity = baseEntity,
                totalBytesRef = totalBytesRef,
                supportsRanges = supportsRanges,
                downloadedCounter = downloadedCounter,
                headers = headers
            )
            if (isHlsDetected) {
                val hlsTarget = File(getDownloadsDir(), "${downloadId}.ts")
                performHlsDownload(
                    downloadId = downloadId,
                    playlistUrl = url,
                    targetFile = hlsTarget,
                    tempFile = tempFile,
                    baseEntity = baseEntity.copy(localFilePath = hlsTarget.absolutePath),
                    headers = headers,
                    threadCount = desiredThreads.coerceAtMost(4),
                    downloadedCounter = downloadedCounter,
                    totalBytesRef = totalBytesRef
                )
            }
            DownloadForegroundService.showResultNotification(
                context = context,
                idKey = downloadId,
                title = baseEntity.title,
                completed = true,
                detail = "Saved for offline playback"
            )
        } catch (e: CancellationException) {
            val done = downloadedCounter.get()
            val knownTotal = totalBytesRef.get().coerceAtLeast(0L)
            val savedProgress = if (knownTotal > 0L) (done.toFloat() / knownTotal.toFloat()).coerceIn(0f, 0.99f) else 0f
            downloadDao.insertOrUpdate(
                baseEntity.copy(
                    progress = savedProgress,
                    downloadedBytes = done,
                    totalBytes = knownTotal,
                    status = DownloadStatus.PAUSED.name
                )
            )
            throw e
        } catch (e: Exception) {
            val reason = "${e.javaClass.simpleName}: ${e.message ?: "Unknown error"}"
            saveFailureReason(downloadId, reason)
            val done = downloadedCounter.get()
            val knownTotal = totalBytesRef.get().coerceAtLeast(0L)
            val savedProgress = if (knownTotal > 0L) (done.toFloat() / knownTotal.toFloat()).coerceIn(0f, 0.99f) else 0f
            downloadDao.insertOrUpdate(
                baseEntity.copy(
                    progress = savedProgress,
                    downloadedBytes = done,
                    totalBytes = knownTotal,
                    status = DownloadStatus.FAILED.name
                )
            )
            DownloadForegroundService.showResultNotification(
                context = context,
                idKey = downloadId,
                title = baseEntity.title,
                completed = false,
                detail = reason
            )
        } finally {
            activeJobs.remove(downloadId)
            activeTitles.remove(downloadId)
            removeMetricsAndRefresh(downloadId)
        }
    }

    private suspend fun performParallelDownload(
        downloadId: String,
        url: String,
        targetFile: File,
        tempFile: File,
        metaFile: File,
        baseEntity: DownloadEntity,
        probedLength: Long,
        desiredThreads: Int,
        downloadedCounter: AtomicLong,
        totalBytesRef: AtomicLong,
        headers: Map<String, String>
    ) {
        totalBytesRef.set(probedLength)
        val segments = loadOrCreateSegments(metaFile, url, probedLength, desiredThreads, tempFile)
        val initialDone = segments.sumOf { it.downloaded }
        downloadedCounter.set(initialDone)

        RandomAccessFile(tempFile, "rw").use { raf ->
            if (raf.length() != probedLength) raf.setLength(probedLength)
        }

        val reporterJob = coroutineScope.launchReporter(
            downloadId = downloadId,
            baseEntity = baseEntity,
            totalBytesRef = totalBytesRef,
            activeConnections = desiredThreads,
            downloadedCounter = downloadedCounter,
            metaFile = metaFile,
            url = url,
            segments = segments
        )

        try {
            val fileChannel = RandomAccessFile(tempFile, "rw").channel
            fileChannel.use { channel ->
                coroutineScope {
                    segments.filter { !it.isComplete }.map { segment ->
                        async(Dispatchers.IO) {
                            downloadSegmentWithRetry(url, segment, channel, downloadedCounter, headers)
                        }
                    }.awaitAll()
                }
            }
        } finally {
            reporterJob.cancel()
            saveSegmentsMeta(metaFile, url, probedLength, segments)
        }

        val finalDownloaded = segments.sumOf { it.downloaded }
        if (finalDownloaded < probedLength || !tempFile.exists()) {
            throw IllegalStateException("Incomplete parallel download ($finalDownloaded / $probedLength)")
        }
        finalizeFile(tempFile, targetFile, metaFile)
        clearFailureReason(downloadId)

        downloadDao.insertOrUpdate(
            baseEntity.copy(
                progress = 1.0f,
                downloadedBytes = finalDownloaded,
                totalBytes = probedLength,
                status = DownloadStatus.COMPLETED.name,
                localFilePath = targetFile.absolutePath
            )
        )
    }

    /** Returns `true` if the response body turned out to be an `#EXTM3U` HLS playlist. */
    private suspend fun performSingleStreamDownload(
        downloadId: String,
        url: String,
        targetFile: File,
        tempFile: File,
        metaFile: File,
        baseEntity: DownloadEntity,
        totalBytesRef: AtomicLong,
        supportsRanges: Boolean,
        downloadedCounter: AtomicLong,
        headers: Map<String, String>
    ): Boolean {
        var lastError: Exception? = null
        var useMinimalHeaders = false

        for (attempt in 1..3) {
            currentCoroutineContext().ensureActive()
            val knownTotal = totalBytesRef.get()
            val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
            val canResume = supportsRanges && existingBytes > 0L && (knownTotal <= 0L || existingBytes < knownTotal)
            downloadedCounter.set(if (canResume) existingBytes else 0L)

            val reqBuilder = applyHeaders(Request.Builder().url(url), headers, minimal = useMinimalHeaders)
            if (canResume) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }

            val reporterJob = coroutineScope.launchReporter(
                downloadId = downloadId,
                baseEntity = baseEntity,
                totalBytesRef = totalBytesRef,
                activeConnections = 1,
                downloadedCounter = downloadedCounter,
                metaFile = null,
                url = url,
                segments = null
            )

            try {
                var detectedHls = false
                client.newCall(reqBuilder.build()).execute().use { response ->
                    val code = response.code
                    if (!response.isSuccessful) {
                        if ((code == 403 || code == 400) && !useMinimalHeaders && headers.isNotEmpty()) {
                            useMinimalHeaders = true
                        }
                        throw IllegalStateException("HTTP $code ${response.message}".trim())
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response body")

                    val appending = canResume && code == 206
                    val headerLen = response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
                    val bodyLen = body.contentLength().takeIf { it > 0L } ?: headerLen

                    if (!appending) {
                        downloadedCounter.set(0L)
                        if (bodyLen > 0L) {
                            totalBytesRef.set(bodyLen)
                        }
                    } else {
                        val rangeTotal = parseTotalFromContentRange(response.header("Content-Range"))
                        when {
                            rangeTotal > 0L -> totalBytesRef.set(rangeTotal)
                            bodyLen > 0L -> totalBytesRef.set(existingBytes + bodyLen)
                        }
                    }

                    // Publish total size immediately so the UI updates from "Starting…" to live % right away.
                    val nowTotal = totalBytesRef.get().coerceAtLeast(0L)
                    val nowDone = downloadedCounter.get()
                    updateMetricsAndSummary(
                        downloadId,
                        DownloadMetrics(
                            bytesPerSecond = 0L,
                            etaSeconds = -1L,
                            activeConnections = 1,
                            downloadedBytes = nowDone,
                            totalBytes = nowTotal,
                            progress = if (nowTotal > 0L) (nowDone.toFloat() / nowTotal.toFloat()).coerceIn(0f, 0.99f) else 0f
                        )
                    )

                    val inputStream = body.byteStream()
                    val buffer = ByteArray(IO_BUFFER_BYTES)
                    val firstRead = inputStream.read(buffer)
                    if (firstRead <= 0) throw IllegalStateException("Empty stream body")

                    val prefix = String(buffer, 0, firstRead.coerceAtMost(64), Charsets.UTF_8).trimStart('\uFEFF')
                    if (!appending && prefix.startsWith("#EXTM3U")) {
                        detectedHls = true
                        return@use
                    }

                    BufferedOutputStream(FileOutputStream(tempFile, appending), IO_BUFFER_BYTES).use { out ->
                        out.write(buffer, 0, firstRead)
                        downloadedCounter.addAndGet(firstRead.toLong())
                        var read: Int
                        while (inputStream.read(buffer).also { read = it } != -1) {
                            currentCoroutineContext().ensureActive()
                            out.write(buffer, 0, read)
                            downloadedCounter.addAndGet(read.toLong())
                        }
                        out.flush()
                    }
                }
                reporterJob.cancel()
                if (detectedHls) return true

                val finalBytes = downloadedCounter.get()
                if (finalBytes <= 0L || !tempFile.exists()) {
                    throw IllegalStateException("Downloaded file is empty")
                }
                val finalTotal = totalBytesRef.get().takeIf { it > 0L } ?: finalBytes
                finalizeFile(tempFile, targetFile, metaFile)
                clearFailureReason(downloadId)
                downloadDao.insertOrUpdate(
                    baseEntity.copy(
                        progress = 1.0f,
                        downloadedBytes = finalBytes,
                        totalBytes = finalTotal,
                        status = DownloadStatus.COMPLETED.name,
                        localFilePath = targetFile.absolutePath
                    )
                )
                return false
            } catch (e: CancellationException) {
                reporterJob.cancel()
                throw e
            } catch (e: Exception) {
                reporterJob.cancel()
                lastError = e
                Log.w(TAG, "[$downloadId] Single-stream attempt $attempt failed: ${e.message}")
                if (attempt < 3) delay(500L * attempt)
            }
        }
        throw lastError ?: IllegalStateException("Download failed after 3 attempts")
    }

    private fun finalizeFile(tempFile: File, targetFile: File, metaFile: File) {
        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
        runCatching { metaFile.delete() }
    }

    private fun resolveUri(baseUrl: String, relative: String): String {
        val trimmed = relative.trim()
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
        if (trimmed.startsWith("//")) return "https:$trimmed"
        return try {
            URI(baseUrl).resolve(trimmed).toString()
        } catch (_: Exception) {
            trimmed
        }
    }

    private fun fetchText(url: String, headers: Map<String, String>): String {
        var lastErr: Exception? = null
        for (minimal in listOf(false, true)) {
            try {
                val req = applyHeaders(Request.Builder().url(url), headers, minimal = minimal).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code} fetching playlist")
                    return resp.body?.string().orEmpty()
                }
            } catch (e: Exception) {
                lastErr = e
                if (minimal || headers.isEmpty()) break
            }
        }
        throw lastErr ?: IllegalStateException("Failed to fetch playlist")
    }

    private fun fetchBytesWithRetry(
        url: String,
        headers: Map<String, String>,
        retries: Int = 3,
        onBytesRead: ((Long) -> Unit)? = null
    ): ByteArray {
        var lastErr: Exception? = null
        repeat(retries) { attempt ->
            var readSoFar = 0L
            try {
                val req = applyHeaders(
                    Request.Builder().url(url),
                    headers,
                    minimal = attempt == retries - 1 && headers.isNotEmpty()
                ).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val body = resp.body ?: throw IllegalStateException("Empty segment body")
                    val stream = body.byteStream()
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    var read: Int
                    while (stream.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                        val delta = read.toLong()
                        readSoFar += delta
                        onBytesRead?.invoke(delta)
                    }
                    return out.toByteArray()
                }
            } catch (e: Exception) {
                // Roll back partially counted bytes before retrying this segment.
                if (readSoFar > 0L) onBytesRead?.invoke(-readSoFar)
                lastErr = e
                if (attempt < retries - 1) Thread.sleep(300L * (attempt + 1))
            }
        }
        throw lastErr ?: IllegalStateException("Failed to fetch segment")
    }

    private fun parseHexIv(hex: String): ByteArray {
        val clean = hex.removePrefix("0x").removePrefix("0X").padStart(32, '0').takeLast(32)
        val out = ByteArray(16)
        for (i in 0 until 16) {
            out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun sequenceIv(seq: Long): ByteArray {
        val out = ByteArray(16)
        var v = seq
        for (i in 15 downTo 8) {
            out[i] = (v and 0xFFL).toByte()
            v = v ushr 8
        }
        return out
    }

    private fun decryptAes128(data: ByteArray, keyBytes: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    private suspend fun performHlsDownload(
        downloadId: String,
        playlistUrl: String,
        targetFile: File,
        tempFile: File,
        baseEntity: DownloadEntity,
        headers: Map<String, String>,
        threadCount: Int,
        downloadedCounter: AtomicLong,
        totalBytesRef: AtomicLong
    ) {
        downloadedCounter.set(0L)
        totalBytesRef.set(0L)
        val completedSegs = AtomicInteger(0)
        val completedSegBytes = AtomicLong(0L)

        var mediaPlaylistUrl = playlistUrl
        var playlistText = fetchText(playlistUrl, headers).trimStart('\uFEFF')

        // If master playlist, pick the highest-bandwidth variant stream
        if (playlistText.contains("#EXT-X-STREAM-INF")) {
            val lines = playlistText.lines()
            var bestBandwidth = -1L
            var bestVariant: String? = null
            for (i in lines.indices) {
                val line = lines[i].trim()
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val nextUrlLine = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                    if (!nextUrlLine.isNullOrBlank() && bw >= bestBandwidth) {
                        bestBandwidth = bw
                        bestVariant = resolveUri(playlistUrl, nextUrlLine)
                    }
                }
            }
            if (bestVariant != null) {
                mediaPlaylistUrl = bestVariant
                playlistText = fetchText(bestVariant, headers).trimStart('\uFEFF')
            }
        }

        val segments = mutableListOf<HlsSegment>()
        var initMapUrl: String? = null
        var currentKeyUrl: String? = null
        var currentKeyIv: ByteArray? = null
        var sequence = 0L

        for (rawLine in playlistText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                    if (!uri.isNullOrBlank()) initMapUrl = resolveUri(mediaPlaylistUrl, uri)
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = Regex("""METHOD=([^,]+)""").find(line)?.groupValues?.get(1)?.uppercase()
                    if (method == "NONE") {
                        currentKeyUrl = null
                        currentKeyIv = null
                    } else if (method == "AES-128") {
                        val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1)
                        currentKeyUrl = uri?.let { resolveUri(mediaPlaylistUrl, it) }
                        val ivHex = Regex("""IV=(0[xX][0-9a-fA-F]+)""").find(line)?.groupValues?.get(1)
                        currentKeyIv = ivHex?.let { parseHexIv(it) }
                    }
                }
                !line.startsWith("#") -> {
                    segments.add(
                        HlsSegment(
                            url = resolveUri(mediaPlaylistUrl, line),
                            sequence = sequence++,
                            keyUrl = currentKeyUrl,
                            keyIv = currentKeyIv
                        )
                    )
                }
            }
        }

        if (segments.isEmpty()) {
            throw IllegalStateException("HLS playlist contains no downloadable segments")
        }

        val totalSegs = segments.size
        val keyCache = ConcurrentHashMap<String, ByteArray>()
        val batchSize = threadCount.coerceIn(1, 4)

        val reporterJob = coroutineScope.launchReporter(
            downloadId = downloadId,
            baseEntity = baseEntity,
            totalBytesRef = totalBytesRef,
            activeConnections = batchSize,
            downloadedCounter = downloadedCounter,
            metaFile = null,
            url = playlistUrl,
            segments = null,
            progressOverride = {
                val doneCount = completedSegs.get()
                if (totalSegs > 0 && doneCount > 0) {
                    (doneCount.toFloat() / totalSegs.toFloat()).coerceIn(0f, 0.99f)
                } else {
                    0f
                }
            }
        )

        try {
            BufferedOutputStream(FileOutputStream(tempFile, false), IO_BUFFER_BYTES).use { out ->
                if (initMapUrl != null) {
                    val initBytes = fetchBytesWithRetry(initMapUrl, headers) { delta ->
                        downloadedCounter.updateAndGet { cur -> (cur + delta).coerceAtLeast(0L) }
                    }
                    out.write(initBytes)
                }

                var idx = 0
                while (idx < totalSegs) {
                    currentCoroutineContext().ensureActive()
                    val batch = segments.subList(idx, (idx + batchSize).coerceAtMost(totalSegs))
                    val batchData = coroutineScope {
                        batch.map { seg ->
                            async(Dispatchers.IO) {
                                val raw = fetchBytesWithRetry(seg.url, headers) { delta ->
                                    downloadedCounter.updateAndGet { cur -> (cur + delta).coerceAtLeast(0L) }
                                }
                                val decrypted = if (seg.keyUrl != null) {
                                    val key = keyCache.getOrPut(seg.keyUrl) {
                                        fetchBytesWithRetry(seg.keyUrl, headers)
                                    }
                                    decryptAes128(raw, key, seg.keyIv ?: sequenceIv(seg.sequence))
                                } else {
                                    raw
                                }
                                val doneCount = completedSegs.incrementAndGet()
                                val segBytesTotal = completedSegBytes.addAndGet(decrypted.size.toLong())
                                if (doneCount > 0) {
                                    val estimate = ((segBytesTotal * totalSegs) / doneCount).coerceAtLeast(downloadedCounter.get())
                                    totalBytesRef.set(estimate)
                                }
                                decrypted
                            }
                        }.awaitAll()
                    }

                    for (chunk in batchData) {
                        out.write(chunk)
                    }
                    idx += batchSize
                }
                out.flush()
            }
        } finally {
            reporterJob.cancel()
        }

        val finalBytes = tempFile.length().takeIf { it > 0L } ?: downloadedCounter.get()
        if (finalBytes <= 0L || !tempFile.exists()) {
            throw IllegalStateException("HLS offline file is empty")
        }
        finalizeFile(tempFile, targetFile, getMetaFile(downloadId))
        clearFailureReason(downloadId)
        downloadDao.insertOrUpdate(
            baseEntity.copy(
                progress = 1.0f,
                downloadedBytes = finalBytes,
                totalBytes = finalBytes,
                status = DownloadStatus.COMPLETED.name,
                localFilePath = targetFile.absolutePath
            )
        )
    }

    private suspend fun downloadSegmentWithRetry(
        url: String,
        segment: DownloadSegment,
        channel: java.nio.channels.FileChannel,
        downloadedCounter: AtomicLong,
        headers: Map<String, String>
    ) {
        var lastErr: Exception? = null
        repeat(3) { attempt ->
            currentCoroutineContext().ensureActive()
            try {
                downloadSegment(url, segment, channel, downloadedCounter, headers)
                if (segment.isComplete) return
                throw IllegalStateException("Segment ${segment.index} ended early at ${segment.current}/${segment.end}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = e
                if (attempt < 2) delay(350L * (attempt + 1))
            }
        }
        throw lastErr ?: IllegalStateException("Segment ${segment.index} failed")
    }

    private suspend fun downloadSegment(
        url: String,
        segment: DownloadSegment,
        channel: java.nio.channels.FileChannel,
        downloadedCounter: AtomicLong,
        headers: Map<String, String>
    ) {
        val request = applyHeaders(
            Request.Builder().url(url).header("Range", "bytes=${segment.current}-${segment.end}"),
            headers
        ).build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                throw IllegalStateException("Segment ${segment.index} failed with HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Segment ${segment.index} empty body")
            val input = body.byteStream()
            val buffer = ByteArray(IO_BUFFER_BYTES)
            val byteBuffer = ByteBuffer.wrap(buffer)

            while (segment.current <= segment.end) {
                currentCoroutineContext().ensureActive()
                val remaining = (segment.end - segment.current + 1L).coerceAtMost(buffer.size.toLong()).toInt()
                val read = input.read(buffer, 0, remaining)
                if (read == -1) break

                byteBuffer.position(0)
                byteBuffer.limit(read)
                var writeOffset = segment.current
                while (byteBuffer.hasRemaining()) {
                    val written = channel.write(byteBuffer, writeOffset)
                    writeOffset += written
                }

                segment.current += read
                downloadedCounter.addAndGet(read.toLong())
            }
        }
    }

    private fun CoroutineScope.launchReporter(
        downloadId: String,
        baseEntity: DownloadEntity,
        totalBytesRef: AtomicLong,
        activeConnections: Int,
        downloadedCounter: AtomicLong,
        metaFile: File?,
        url: String,
        segments: List<DownloadSegment>?,
        progressOverride: (() -> Float)? = null
    ): Job = launch(Dispatchers.IO) {
        var lastSampleTime = System.currentTimeMillis()
        var lastSampleBytes = downloadedCounter.get()
        var lastDbFlush = lastSampleTime
        var smoothedSpeed = 0.0

        while (isActive) {
            delay(METRICS_INTERVAL_MS)
            val now = System.currentTimeMillis()
            val currentBytes = downloadedCounter.get()
            val totalBytes = totalBytesRef.get().coerceAtLeast(0L)
            val elapsedMs = (now - lastSampleTime).coerceAtLeast(1L)
            val deltaBytes = (currentBytes - lastSampleBytes).coerceAtLeast(0L)
            val instantSpeed = (deltaBytes * 1000.0) / elapsedMs
            smoothedSpeed = if (smoothedSpeed == 0.0) instantSpeed else (smoothedSpeed * 0.65 + instantSpeed * 0.35)

            lastSampleTime = now
            lastSampleBytes = currentBytes

            val progress = when {
                progressOverride != null -> {
                    val ov = progressOverride()
                    if (ov > 0f) ov else if (totalBytes > 0L) (currentBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f) else 0f
                }
                totalBytes > 0L -> (currentBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                else -> 0f
            }
            val etaSeconds = if (totalBytes > 0L && smoothedSpeed > 1.0) {
                ((totalBytes - currentBytes).coerceAtLeast(0L) / smoothedSpeed).toLong()
            } else {
                -1L
            }

            updateMetricsAndSummary(
                downloadId,
                DownloadMetrics(
                    bytesPerSecond = smoothedSpeed.toLong(),
                    etaSeconds = etaSeconds,
                    activeConnections = activeConnections,
                    downloadedBytes = currentBytes,
                    totalBytes = totalBytes,
                    progress = progress
                )
            )

            if (now - lastDbFlush >= DB_FLUSH_INTERVAL_MS) {
                lastDbFlush = now
                if (metaFile != null && segments != null && totalBytes > 0L) {
                    saveSegmentsMeta(metaFile, url, totalBytes, segments)
                }
                downloadDao.insertOrUpdate(
                    baseEntity.copy(
                        progress = progress,
                        downloadedBytes = currentBytes,
                        totalBytes = totalBytes,
                        status = DownloadStatus.DOWNLOADING.name
                    )
                )
            }
        }
    }

    private fun loadOrCreateSegments(
        metaFile: File,
        url: String,
        totalBytes: Long,
        threadCount: Int,
        tempFile: File
    ): List<DownloadSegment> {
        if (metaFile.exists() && tempFile.exists()) {
            try {
                val json = JSONObject(metaFile.readText())
                if (json.optString("url") == url && json.optLong("totalBytes") == totalBytes) {
                    val arr = json.getJSONArray("segments")
                    val restored = mutableListOf<DownloadSegment>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        restored.add(
                            DownloadSegment(
                                index = obj.getInt("index"),
                                start = obj.getLong("start"),
                                current = obj.getLong("current"),
                                end = obj.getLong("end")
                            )
                        )
                    }
                    if (restored.isNotEmpty()) return restored
                }
            } catch (_: Exception) {
            }
        }

        val count = threadCount.coerceIn(1, MAX_THREADS)
        val chunkSize = totalBytes / count
        val segments = (0 until count).map { i ->
            val start = i * chunkSize
            val end = if (i == count - 1) totalBytes - 1L else ((i + 1) * chunkSize) - 1L
            DownloadSegment(index = i, start = start, current = start, end = end)
        }
        saveSegmentsMeta(metaFile, url, totalBytes, segments)
        return segments
    }

    private fun saveSegmentsMeta(
        metaFile: File,
        url: String,
        totalBytes: Long,
        segments: List<DownloadSegment>
    ) {
        try {
            val arr = JSONArray()
            segments.forEach { seg ->
                arr.put(
                    JSONObject()
                        .put("index", seg.index)
                        .put("start", seg.start)
                        .put("current", seg.current)
                        .put("end", seg.end)
                )
            }
            val root = JSONObject()
                .put("url", url)
                .put("totalBytes", totalBytes)
                .put("segments", arr)
            metaFile.writeText(root.toString())
        } catch (_: Exception) {
        }
    }

    fun pauseDownload(downloadId: String) {
        activeJobs[downloadId]?.cancel()
        activeTitles.remove(downloadId)
        removeMetricsAndRefresh(downloadId)
        coroutineScope.launch {
            val entity = downloadDao.getDownloadById(downloadId)
            if (entity != null && entity.status != DownloadStatus.COMPLETED.name) {
                downloadDao.insertOrUpdate(entity.copy(status = DownloadStatus.PAUSED.name))
            }
        }
    }

    fun pauseAllDownloads() {
        val ids = activeJobs.keys.toList()
        ids.forEach { pauseDownload(it) }
    }

    fun cancelAllActiveDownloads() {
        val ids = activeJobs.keys.toList()
        ids.forEach { cancelOrDeleteDownload(it) }
    }

    fun resumeDownload(downloadInfo: DownloadInfo) {
        val inferredFormat = if (downloadInfo.localFilePath?.endsWith(".ts", ignoreCase = true) == true) {
            "HLS"
        } else ""
        startDownload(
            mediaId = downloadInfo.mediaId,
            episodeId = downloadInfo.episodeId,
            title = downloadInfo.title,
            subTitle = downloadInfo.subTitle,
            posterUrl = downloadInfo.posterUrl,
            streamUrl = downloadInfo.streamUrl,
            headers = loadHeaders(downloadInfo.id),
            format = inferredFormat
        )
    }

    fun cancelOrDeleteDownload(downloadId: String) {
        activeJobs[downloadId]?.cancel()
        activeTitles.remove(downloadId)
        removeMetricsAndRefresh(downloadId)
        clearFailureReason(downloadId)
        coroutineScope.launch {
            val entity = downloadDao.getDownloadById(downloadId)
            if (entity?.localFilePath != null) {
                val file = File(entity.localFilePath)
                if (file.exists()) file.delete()
            }
            getTempFile(downloadId).delete()
            getMetaFile(downloadId).delete()
            getHeadersFile(downloadId).delete()
            getErrorFile(downloadId).delete()
            downloadDao.deleteDownload(downloadId)
        }
    }

    data class StorageStats(
        val appUsedBytes: Long,
        val availableBytes: Long,
        val totalStorageBytes: Long
    )

    fun getStorageStats(): StorageStats {
        val dir = getDownloadsDir()
        var usedBytes = 0L
        dir.listFiles()?.forEach { file ->
            if (!file.name.endsWith(".meta") &&
                !file.name.endsWith(".headers.json") &&
                !file.name.endsWith(".err")
            ) {
                usedBytes += file.length()
            }
        }

        return try {
            val stat = StatFs(context.filesDir.absolutePath)
            StorageStats(
                appUsedBytes = usedBytes,
                availableBytes = stat.availableBytes,
                totalStorageBytes = stat.totalBytes
            )
        } catch (_: Exception) {
            StorageStats(usedBytes, 20L * 1024 * 1024 * 1024, 64L * 1024 * 1024 * 1024)
        }
    }
}
