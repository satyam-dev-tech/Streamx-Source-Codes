/*
 * StreamX modification to CloudStream, distributed under GPL-3.0.
 */
package com.lagradost.cloudstream3.plugins

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import com.lagradost.cloudstream3.R
import java.io.File
import java.util.zip.ZipFile
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object ExtensionApproval {
    const val MAX_PACKAGE_BYTES = 64L * 1024 * 1024

    private val promptMutex = Mutex()

    fun requireHttps(url: String) {
        require(url.toHttpUrlOrNull()?.isHttps == true) { "Extension downloads require HTTPS." }
    }

    private fun approvals(context: Context) =
        context.getSharedPreferences("streamx_extension_approvals", Context.MODE_PRIVATE)

    fun isApproved(context: Context, file: File): Boolean {
        val expected = approvals(context).getString(file.absolutePath, null) ?: return false
        return file.isFile && file.length() in 1..MAX_PACKAGE_BYTES &&
            RepositoryManager.sha256(file) == expected
    }

    fun quarantine(context: Context, file: File, report: String? = null): Boolean {
        val path = file.absolutePath
        val preferences = approvals(context)
        val digest = preferences.getString(path, null) ?: return false
        return preferences.edit()
            .putString("quarantine:$path", digest)
            .putString("quarantine-report:$path", report)
            .commit()
    }

    fun isQuarantined(context: Context, file: File): Boolean {
        val path = file.absolutePath
        val preferences = approvals(context)
        val digest = preferences.getString(path, null) ?: return false
        return digest == preferences.getString("quarantine:$path", null)
    }

    fun quarantineReport(context: Context, file: File): String? =
        if (isQuarantined(context, file)) {
            approvals(context).getString("quarantine-report:${file.absolutePath}", null)
        } else null

    fun clearQuarantine(context: Context, file: File) {
        approvals(context).edit(commit = true) {
            remove("quarantine:${file.absolutePath}")
            remove("quarantine-report:${file.absolutePath}")
        }
    }

    fun forget(context: Context, file: File) {
        approvals(context).edit {
            remove(file.absolutePath)
            remove("disabled:${file.absolutePath}")
            remove("quarantine-report:${file.absolutePath}")
            remove("quarantine:${file.absolutePath}")
        }
    }

    suspend fun request(activity: Activity, file: File, name: String, source: String): String? {
        requireHttps(source)
        validatePackage(file)
        val digest = RepositoryManager.sha256(file)
        return promptMutex.withLock {
            withContext(Dispatchers.Main.immediate) {
                prompt(activity, name, source, digest)
            }
        }
    }

    fun validatePackage(file: File) {
        require(file.length() in 1..MAX_PACKAGE_BYTES) { "Invalid extension package size." }
        ZipFile(file).use { zip ->
            val manifest = zip.getEntry("manifest.json")
            val dex = zip.getEntry("classes.dex")
            require(
                manifest != null && !manifest.isDirectory && manifest.size in 1..65536 &&
                    dex != null && !dex.isDirectory && dex.size in 1..MAX_PACKAGE_BYTES,
            ) { "Invalid CloudStream extension package." }
            zip.getInputStream(dex).use { input ->
                require("dex\n".all { input.read() == it.code }) {
                    "Invalid extension bytecode header."
                }
            }
        }
    }

    private suspend fun prompt(activity: Activity, name: String, source: String, digest: String): String? {
        if (activity.isFinishing || activity.isDestroyed) return null
        return suspendCancellableCoroutine { continuation ->
            val dialog = AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.streamx_extension_approval, name))
                .setMessage(activity.getString(R.string.streamx_extension_risk, source, digest))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.streamx_extension_run) { _, _ ->
                    if (continuation.isActive) continuation.resume(digest)
                }
                .create()
            dialog.setOnDismissListener {
                if (continuation.isActive) continuation.resume(null)
            }
            continuation.invokeOnCancellation { activity.runOnUiThread { dialog.dismiss() } }
            if (continuation.isActive) dialog.show()
        }
    }

    fun isEnabled(context: Context, file: File): Boolean =
        !approvals(context).getBoolean("disabled:${file.absolutePath}", false)

    fun setEnabled(context: Context, file: File, enabled: Boolean) {
        approvals(context).edit(commit = true) { putBoolean("disabled:${file.absolutePath}", !enabled) }
    }

    fun save(context: Context, file: File, digest: String) {
        check(approvals(context).edit().putString(file.absolutePath, digest).commit()) {
            "Unable to persist extension approval."
        }
    }
}
