package com.example.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.StreamXApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps active movie/episode downloads alive in the background (even when leaving the app
 * or swiping it away from Recents) with a live progress notification, WakeLock, and WifiLock.
 */
class DownloadForegroundService : Service() {

    companion object {
        private const val TAG = "StreamXDownloadFGS"
        private const val CHANNEL_ID = "streamx_downloads_channel"
        private const val CHANNEL_NAME = "Offline Downloads"
        private const val NOTIF_ID = 4401
        private const val NOTIF_COMPLETE_BASE_ID = 4500

        private const val ACTION_START = "com.example.download.ACTION_START"
        private const val ACTION_PAUSE_ALL = "com.example.download.ACTION_PAUSE_ALL"
        private const val ACTION_CANCEL_ALL = "com.example.download.ACTION_CANCEL_ALL"

        private const val WAKELOCK_TIMEOUT_MS = 6L * 60L * 60L * 1000L // 6 hours max safety timeout

        fun ensureRunning(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, DownloadForegroundService::class.java).apply {
                action = ACTION_START
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(appCtx, intent)
                } else {
                    appCtx.startService(intent)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to start foreground download service: ${t.message}")
            }
        }

        fun showResultNotification(context: Context, idKey: String, title: String, completed: Boolean, detail: String) {
            val appCtx = context.applicationContext
            ensureChannel(appCtx)
            val openIntent = Intent(appCtx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                appCtx,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(appCtx, CHANNEL_ID)
                .setSmallIcon(
                    if (completed) android.R.drawable.stat_sys_download_done
                    else android.R.drawable.stat_notify_error
                )
                .setContentTitle(if (completed) "Downloaded: $title" else "Download failed: $title")
                .setContentText(detail)
                .setContentIntent(openPending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .build()

            runCatching {
                val nm = NotificationManagerCompat.from(appCtx)
                if (nm.areNotificationsEnabled()) {
                    nm.notify(NOTIF_COMPLETE_BASE_ID + (idKey.hashCode() and 0x0FFF), notif)
                }
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows progress for background movie and episode downloads"
                        setShowBadge(false)
                        enableVibration(false)
                        setSound(null, null)
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var lastNotifyMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StreamX::DownloadWakeLock")?.apply {
            setReferenceCounted(false)
        }
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wm?.createWifiLock(wifiMode, "StreamX::DownloadWifiLock")?.apply {
            setReferenceCounted(false)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        val dm = runCatching { StreamXApp.instance.downloadManager }.getOrNull()

        when (intent?.action) {
            ACTION_PAUSE_ALL -> {
                dm?.pauseAllDownloads()
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_CANCEL_ALL -> {
                dm?.cancelAllActiveDownloads()
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
        }

        val initialSummary = dm?.activeDownloadSummary?.value
        val promoted = promoteForeground(buildProgressNotification(initialSummary))
        if (!promoted) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (dm == null) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        acquireLocks()
        startObservingDownloads(dm)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Deliberately keep downloading when user swipes the app away from Recents!
        super.onTaskRemoved(rootIntent)
        val dm = runCatching { StreamXApp.instance.downloadManager }.getOrNull()
        if (dm == null || !dm.hasActiveDownloads()) {
            stopForegroundAndSelf()
        } else {
            acquireLocks()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15/16 safety: pause gracefully instead of crashing at dataSync time limit.
        Log.w(TAG, "Foreground service timeout reached (type=$fgsType); pausing active downloads")
        runCatching { StreamXApp.instance.downloadManager.pauseAllDownloads() }
        stopForegroundAndSelf()
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        releaseLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startObservingDownloads(dm: DownloadManager) {
        if (collectorJob?.isActive == true) return
        collectorJob = serviceScope.launch {
            dm.activeDownloadSummary.collectLatest { summary ->
                if (summary != null) {
                    acquireLocks()
                    val now = System.currentTimeMillis()
                    if (now - lastNotifyMs >= 500L || summary.progressPercent >= 100) {
                        lastNotifyMs = now
                        updateNotification(buildProgressNotification(summary))
                    } else {
                        delay(500L - (now - lastNotifyMs))
                        lastNotifyMs = System.currentTimeMillis()
                        updateNotification(buildProgressNotification(dm.activeDownloadSummary.value ?: summary))
                    }
                } else {
                    // Brief grace period so quick retries or queued handoffs don't flicker/kill the service.
                    delay(1200L)
                    if (!dm.hasActiveDownloads()) {
                        stopForegroundAndSelf()
                    }
                }
            }
        }
    }

    private fun promoteForeground(notification: Notification): Boolean {
        return try {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIF_ID, notification, fgsType)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to promote DownloadForegroundService: ${t.message}")
            false
        }
    }

    private fun updateNotification(notification: Notification) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(NOTIF_ID, notification)
        }
    }

    private fun stopForegroundAndSelf() {
        releaseLocks()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock?.isHeld != true) wakeLock?.acquire(WAKELOCK_TIMEOUT_MS)
        }
        runCatching {
            if (wifiLock?.isHeld != true) wifiLock?.acquire()
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    private fun buildProgressNotification(summary: DownloadNotificationSummary?): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = Intent(this, DownloadForegroundService::class.java).apply {
            action = ACTION_PAUSE_ALL
        }
        val pausePending = PendingIntent.getService(
            this,
            1,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, DownloadForegroundService::class.java).apply {
            action = ACTION_CANCEL_ALL
        }
        val cancelPending = PendingIntent.getService(
            this,
            2,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when {
            summary == null -> "Preparing download…"
            summary.activeCount > 1 -> "${summary.title} (+${summary.activeCount - 1} more)"
            else -> summary.title
        }

        val text = when {
            summary == null -> "Connecting to server"
            summary.totalBytes > 0L -> buildString {
                append("${summary.progressPercent}%")
                append(" · ${formatBytesCompact(summary.downloadedBytes)} / ${formatBytesCompact(summary.totalBytes)}")
                if (summary.bytesPerSecond > 0L) append(" · ${formatBytesCompact(summary.bytesPerSecond)}/s")
                if (summary.etaSeconds > 0L) append(" · ${formatEtaCompact(summary.etaSeconds)}")
            }
            summary.downloadedBytes > 0L -> buildString {
                append(formatBytesCompact(summary.downloadedBytes))
                if (summary.bytesPerSecond > 0L) append(" · ${formatBytesCompact(summary.bytesPerSecond)}/s")
                else append(" · Downloading…")
            }
            else -> "Starting download…"
        }

        val indeterminate = summary == null || summary.totalBytes <= 0L
        val progress = summary?.progressPercent?.coerceIn(0, 100) ?: 0

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(if (summary != null && summary.totalBytes > 0L) "${summary.progressPercent}%" else null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPending)
            .setProgress(100, progress, indeterminate)
            .addAction(android.R.drawable.ic_media_pause, "Pause", pausePending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPending)
            .setColor(0xFF0A84FF.toInt())
            .build()
    }

    private fun formatBytesCompact(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format("%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }

    private fun formatEtaCompact(seconds: Long): String {
        if (seconds < 60L) return "${seconds}s"
        val mins = seconds / 60L
        val secs = seconds % 60L
        if (mins < 60L) return "${mins}m ${secs}s"
        return "${mins / 60L}h ${mins % 60L}m"
    }
}
