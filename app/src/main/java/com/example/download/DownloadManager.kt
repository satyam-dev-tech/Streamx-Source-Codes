package com.example.download

import android.content.Context
import android.os.StatFs
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.model.DownloadInfo
import com.example.model.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class DownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val activeJobs = ConcurrentHashMap<String, Job>()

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

        coroutineScope.launch {
            val initialEntity = DownloadEntity(
                id = downloadId,
                mediaId = mediaId,
                episodeId = episodeId,
                title = title,
                subTitle = subTitle,
                posterUrl = posterUrl,
                streamUrl = streamUrl,
                progress = 0f,
                status = DownloadStatus.DOWNLOADING.name,
                totalBytes = 0L,
                downloadedBytes = 0L,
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

    private suspend fun performDownload(
        downloadId: String,
        url: String,
        targetFile: File,
        baseEntity: DownloadEntity
    ) {
        var downloaded = 0L
        var total = 0L
        try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    downloadDao.insertOrUpdate(
                        baseEntity.copy(status = DownloadStatus.FAILED.name)
                    )
                    return
                }

                val body = response.body ?: run {
                    downloadDao.insertOrUpdate(baseEntity.copy(status = DownloadStatus.FAILED.name))
                    return
                }

                total = body.contentLength()
                val inputStream: InputStream = body.byteStream()
                val outputStream = FileOutputStream(targetFile)

                val buffer = ByteArray(8192)
                var bytesRead: Int
                var lastUpdate = System.currentTimeMillis()

                outputStream.use { out ->
                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        out.write(buffer, 0, bytesRead)
                        downloaded += bytesRead

                        val now = System.currentTimeMillis()
                        if (now - lastUpdate > 600 || downloaded == total) {
                            lastUpdate = now
                            val progress = if (total > 0) downloaded.toFloat() / total.toFloat() else 0f
                            downloadDao.insertOrUpdate(
                                baseEntity.copy(
                                    progress = progress,
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    status = DownloadStatus.DOWNLOADING.name
                                )
                            )
                        }
                    }
                }

                downloadDao.insertOrUpdate(
                    baseEntity.copy(
                        progress = 1.0f,
                        downloadedBytes = downloaded,
                        totalBytes = downloaded,
                        status = DownloadStatus.COMPLETED.name,
                        localFilePath = targetFile.absolutePath
                    )
                )
            }
        } catch (e: CancellationException) {
            downloadDao.insertOrUpdate(
                baseEntity.copy(
                    progress = if (total > 0) downloaded.toFloat() / total.toFloat() else 0f,
                    downloadedBytes = downloaded,
                    totalBytes = total,
                    status = DownloadStatus.PAUSED.name
                )
            )
        } catch (e: Exception) {
            e.printStackTrace()
            downloadDao.insertOrUpdate(
                baseEntity.copy(
                    status = DownloadStatus.FAILED.name
                )
            )
        } finally {
            activeJobs.remove(downloadId)
        }
    }

    fun pauseDownload(downloadId: String) {
        activeJobs[downloadId]?.cancel()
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
        coroutineScope.launch {
            val entity = downloadDao.getDownloadById(downloadId)
            if (entity?.localFilePath != null) {
                val file = File(entity.localFilePath)
                if (file.exists()) file.delete()
            }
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
            usedBytes += file.length()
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
