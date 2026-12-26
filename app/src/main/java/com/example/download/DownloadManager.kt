package com.example.download

import android.content.Context
import android.os.StatFs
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
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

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

private data class DownloadSegment(
    val index: Int,
    val start: Long,
    @Volatile var current: Long,
    val end: Long
) {
    val isComplete: Boolean get() = current > end
    val downloaded: Long get() = (current - start).coerceAtLeast(0L)
}

/**
 * High-speed multi-connection download manager with HTTP Range segmentation, pause/resume,
 * 256 KB I/O buffers, lock-free positional FileChannel writes, and real-time speed/ETA telemetry.
 */
class DownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val preferences: StreamXPreferences? = null,
    private val client: OkHttpClient = StreamXNetwork.downloadClient
) {
    companion object {
        private const val IO_BUFFER_BYTES = 256 * 1024                // 256 KB per stream
        private const val MIN_PARALLEL_BYTES = 2L * 1024L * 1024L     // 2 MB threshold for multi-segment
        private const val DB_FLUSH_INTERVAL_MS = 1000L
        private const val METRICS_INTERVAL_MS = 350L
        private const val MAX_THREADS = 8
        private const val DEFAULT_THREADS = 4
    }

    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val _liveMetrics = MutableStateFlow<Map<String, DownloadMetrics>>(emptyMap())
    val liveMetrics: StateFlow<Map<String, DownloadMetrics>> = _liveMetrics.asStateFlow()

    val allDownloads: Flow<List<DownloadInfo>> = downloadDao.getAllDownloads().map { list ->
        list.map { entity ->
            val status = try {
                DownloadStatus.valueOf(entity.status)
            } catch (e: Exception) {
                DownloadStatus.FAILED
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
        streamUrl: String
    ) {
        val downloadId = "dl_${mediaId}_${episodeId}"
        val targetFile = File(getDownloadsDir(), "${downloadId}.mp4")

        // Avoid duplicating an already running job.
        activeJobs[downloadId]?.let { if (it.isActive) return }

        coroutineScope.launch {
            val existing = downloadDao.getDownloadById(downloadId)
            val initialEntity = DownloadEntity(
                id = downloadId,
                mediaId = mediaId,
                episodeId = episodeId,
                title = title,
                subTitle = subTitle,
                posterUrl = posterUrl,
                streamUrl = streamUrl,
                progress = existing?.progress ?: 0f,
                status = DownloadStatus.DOWNLOADING.name,
                totalBytes = existing?.totalBytes ?: 0L,
                downloadedBytes = existing?.downloadedBytes ?: 0L,
                localFilePath = targetFile.absolutePath,
                timestamp = System.currentTimeMillis()
            )
            downloadDao.insertOrUpdate(initialEntity)

            val job = launch(Dispatchers.IO) {
                performDownload(downloadId, streamUrl, targetFile, initialEntity)
            }
            activeJobs[downloadId] = job
        }
    }

    private suspend fun probeServer(url: String): Pair<Long, Boolean> {
        // 1. Try lightweight HEAD request first.
        try {
            val headReq = Request.Builder()
                .url(url)
                .head()
                .header("Accept-Encoding", "identity")
                .build()
            client.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val length = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptsRanges = resp.header("Accept-Ranges")
                        ?.contains("bytes", ignoreCase = true) == true
                    if (length > 0L) return Pair(length, acceptsRanges)
                }
            }
        } catch (_: Exception) {
        }

        // 2. Fallback: GET single byte probe (works on servers that block HEAD).
        return try {
            val rangeReq = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-0")
                .header("Accept-Encoding", "identity")
                .build()
            client.newCall(rangeReq).execute().use { resp ->
                when (resp.code) {
                    206 -> {
                        val contentRange = resp.header("Content-Range")
                        val total = contentRange?.substringAfter('/')?.trim()?.toLongOrNull() ?: -1L
                        Pair(total, total > 0L)
                    }
                    200 -> {
                        val total = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                        Pair(total, false)
                    }
                    else -> Pair(-1L, false)
                }
            }
        } catch (_: Exception) {
            Pair(-1L, false)
        }
    }

    private suspend fun performDownload(
        downloadId: String,
        url: String,
        targetFile: File,
        baseEntity: DownloadEntity
    ) {
        val tempFile = getTempFile(downloadId)
        val metaFile = getMetaFile(downloadId)
        val downloadedCounter = AtomicLong(0L)
        var totalBytes = 0L
        var activeConnections = 1

        try {
            val desiredThreads = resolveThreadCount()
            val (probedLength, supportsRanges) = probeServer(url)
            totalBytes = probedLength

            val useParallel = supportsRanges && probedLength >= MIN_PARALLEL_BYTES && desiredThreads > 1

            if (useParallel) {
                activeConnections = desiredThreads
                val segments = loadOrCreateSegments(metaFile, url, probedLength, desiredThreads, tempFile)
                val initialDone = segments.sumOf { it.downloaded }
                downloadedCounter.set(initialDone)

                // Pre-allocate target temp file once to prevent fragmentation and allow parallel writes.
                RandomAccessFile(tempFile, "rw").use { raf ->
                    if (raf.length() != probedLength) {
                        raf.setLength(probedLength)
                    }
                }

                // Launch lightweight progress/speed/ETA reporter.
                val reporterJob = coroutineScope.launchReporter(
                    downloadId = downloadId,
                    baseEntity = baseEntity,
                    totalBytes = probedLength,
                    activeConnections = activeConnections,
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
                                    downloadSegment(url, segment, channel, downloadedCounter)
                                }
                            }.awaitAll()
                        }
                    }
                } finally {
                    reporterJob.cancel()
                    saveSegmentsMeta(metaFile, url, probedLength, segments)
                }

                val finalDownloaded = segments.sumOf { it.downloaded }
                if (tempFile.exists()) {
                    if (targetFile.exists()) targetFile.delete()
                    tempFile.renameTo(targetFile)
                }
                metaFile.delete()

                downloadDao.insertOrUpdate(
                    baseEntity.copy(
                        progress = 1.0f,
                        downloadedBytes = finalDownloaded,
                        totalBytes = if (totalBytes > 0L) totalBytes else finalDownloaded,
                        status = DownloadStatus.COMPLETED.name,
                        localFilePath = targetFile.absolutePath
                    )
                )
            } else {
                // Single-stream high-speed path with Range resume support & 256 KB buffer.
                val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
                val canResume = supportsRanges && existingBytes > 0L && (totalBytes <= 0L || existingBytes < totalBytes)
                downloadedCounter.set(if (canResume) existingBytes else 0L)

                val requestBuilder = Request.Builder()
                    .url(url)
                    .header("Accept-Encoding", "identity")
                if (canResume) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                }

                val reporterJob = coroutineScope.launchReporter(
                    downloadId = downloadId,
                    baseEntity = baseEntity,
                    totalBytes = totalBytes,
                    activeConnections = 1,
                    downloadedCounter = downloadedCounter,
                    metaFile = null,
                    url = url,
                    segments = null
                )

                try {
                    client.newCall(requestBuilder.build()).execute().use { response ->
                        if (!response.isSuccessful) {
                            downloadDao.insertOrUpdate(baseEntity.copy(status = DownloadStatus.FAILED.name))
                            return
                        }
                        val body = response.body ?: run {
                            downloadDao.insertOrUpdate(baseEntity.copy(status = DownloadStatus.FAILED.name))
                            return
                        }

                        val appending = canResume && response.code == 206
                        if (!appending) {
                            downloadedCounter.set(0L)
                            totalBytes = body.contentLength()
                        } else if (totalBytes <= 0L) {
                            val bodyLen = body.contentLength()
                            if (bodyLen > 0L) totalBytes = existingBytes + bodyLen
                        }

                        val inputStream = body.byteStream()
                        val buffer = ByteArray(IO_BUFFER_BYTES)
                        BufferedOutputStream(FileOutputStream(tempFile, appending), IO_BUFFER_BYTES).use { out ->
                            var read: Int
                            while (inputStream.read(buffer).also { read = it } != -1) {
                                currentCoroutineContext().ensureActive()
                                out.write(buffer, 0, read)
                                downloadedCounter.addAndGet(read.toLong())
                            }
                            out.flush()
                        }
                    }
                } finally {
                    reporterJob.cancel()
                }

                val finalBytes = downloadedCounter.get()
                if (tempFile.exists()) {
                    if (targetFile.exists()) targetFile.delete()
                    tempFile.renameTo(targetFile)
                }
                metaFile.delete()

                downloadDao.insertOrUpdate(
                    baseEntity.copy(
                        progress = 1.0f,
                        downloadedBytes = finalBytes,
                        totalBytes = if (totalBytes > 0L) totalBytes else finalBytes,
                        status = DownloadStatus.COMPLETED.name,
                        localFilePath = targetFile.absolutePath
                    )
                )
            }
        } catch (e: CancellationException) {
            val done = downloadedCounter.get()
            downloadDao.insertOrUpdate(
                baseEntity.copy(
                    progress = if (totalBytes > 0L) (done.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f,
                    downloadedBytes = done,
                    totalBytes = totalBytes.coerceAtLeast(0L),
                    status = DownloadStatus.PAUSED.name
                )
            )
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            val done = downloadedCounter.get()
            downloadDao.insertOrUpdate(
                baseEntity.copy(
                    progress = if (totalBytes > 0L) (done.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f,
                    downloadedBytes = done,
                    totalBytes = totalBytes.coerceAtLeast(0L),
                    status = DownloadStatus.FAILED.name
                )
            )
        } finally {
            activeJobs.remove(downloadId)
            _liveMetrics.update { it - downloadId }
        }
    }

    private suspend fun downloadSegment(
        url: String,
        segment: DownloadSegment,
        channel: java.nio.channels.FileChannel,
        downloadedCounter: AtomicLong
    ) {
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=${segment.current}-${segment.end}")
            .header("Accept-Encoding", "identity")
            .build()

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

                // Positional FileChannel write is thread-safe for disjoint byte ranges.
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
        totalBytes: Long,
        activeConnections: Int,
        downloadedCounter: AtomicLong,
        metaFile: File?,
        url: String,
        segments: List<DownloadSegment>?
    ): Job = launch(Dispatchers.IO) {
        var lastSampleTime = System.currentTimeMillis()
        var lastSampleBytes = downloadedCounter.get()
        var lastDbFlush = lastSampleTime
        var smoothedSpeed = 0.0

        while (isActive) {
            delay(METRICS_INTERVAL_MS)
            val now = System.currentTimeMillis()
            val currentBytes = downloadedCounter.get()
            val elapsedMs = (now - lastSampleTime).coerceAtLeast(1L)
            val deltaBytes = (currentBytes - lastSampleBytes).coerceAtLeast(0L)
            val instantSpeed = (deltaBytes * 1000.0) / elapsedMs
            smoothedSpeed = if (smoothedSpeed == 0.0) instantSpeed else (smoothedSpeed * 0.65 + instantSpeed * 0.35)

            lastSampleTime = now
            lastSampleBytes = currentBytes

            val progress = if (totalBytes > 0L) (currentBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
            val etaSeconds = if (totalBytes > 0L && smoothedSpeed > 1.0) {
                ((totalBytes - currentBytes).coerceAtLeast(0L) / smoothedSpeed).toLong()
            } else {
                -1L
            }

            _liveMetrics.update {
                it + (downloadId to DownloadMetrics(
                    bytesPerSecond = smoothedSpeed.toLong(),
                    etaSeconds = etaSeconds,
                    activeConnections = activeConnections,
                    downloadedBytes = currentBytes,
                    totalBytes = totalBytes.coerceAtLeast(0L),
                    progress = progress
                ))
            }

            if (now - lastDbFlush >= DB_FLUSH_INTERVAL_MS) {
                lastDbFlush = now
                if (metaFile != null && segments != null) {
                    saveSegmentsMeta(metaFile, url, totalBytes, segments)
                }
                downloadDao.insertOrUpdate(
                    baseEntity.copy(
                        progress = progress,
                        downloadedBytes = currentBytes,
                        totalBytes = totalBytes.coerceAtLeast(0L),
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
                // Corrupt metadata; recreate cleanly.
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
        _liveMetrics.update { it - downloadId }
        coroutineScope.launch {
            val entity = downloadDao.getDownloadById(downloadId)
            if (entity != null) {
                downloadDao.insertOrUpdate(entity.copy(status = DownloadStatus.PAUSED.name))
            }
        }
    }

    fun resumeDownload(downloadInfo: DownloadInfo) {
        startDownload(
            downloadInfo.mediaId,
            downloadInfo.episodeId,
            downloadInfo.title,
            downloadInfo.subTitle,
            downloadInfo.posterUrl,
            downloadInfo.streamUrl
        )
    }

    fun cancelOrDeleteDownload(downloadId: String) {
        activeJobs[downloadId]?.cancel()
        _liveMetrics.update { it - downloadId }
        coroutineScope.launch {
            val entity = downloadDao.getDownloadById(downloadId)
            if (entity?.localFilePath != null) {
                val file = File(entity.localFilePath)
                if (file.exists()) file.delete()
            }
            getTempFile(downloadId).delete()
            getMetaFile(downloadId).delete()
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
            if (!file.name.endsWith(".meta")) {
                usedBytes += file.length()
            }
        }

        return try {
            val stat = StatFs(context.filesDir.absolutePath)
            val available = stat.availableBytes
            val total = stat.totalBytes
            StorageStats(
                appUsedBytes = usedBytes,
                availableBytes = available,
                totalStorageBytes = total
            )
        } catch (e: Exception) {
            StorageStats(usedBytes, 20L * 1024 * 1024 * 1024, 64L * 1024 * 1024 * 1024)
        }
    }
}
