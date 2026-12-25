package com.lagradost.cloudstream3.ui.download

import android.content.DialogInterface
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import com.google.android.material.snackbar.Snackbar
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getKey
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getKeys
import com.lagradost.cloudstream3.CommonActivity.activity
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.mvvm.logError
import com.lagradost.cloudstream3.ui.player.DownloadFileGenerator
import com.lagradost.cloudstream3.ui.player.ExtractorUri
import com.lagradost.cloudstream3.ui.player.GeneratorPlayer
import com.lagradost.cloudstream3.utils.AppContextUtils.getNameFull
import com.lagradost.cloudstream3.utils.AppContextUtils.setDefaultFocus
import com.lagradost.cloudstream3.utils.DOWNLOAD_EPISODE_CACHE
import com.lagradost.cloudstream3.utils.DOWNLOAD_HEADER_CACHE
import com.lagradost.cloudstream3.utils.SnackbarHelper.showSnackbar
import com.lagradost.cloudstream3.utils.UIHelper.navigate
import com.lagradost.cloudstream3.utils.downloader.DownloadObjects
import com.lagradost.cloudstream3.utils.downloader.DownloadQueueManager
import com.lagradost.cloudstream3.utils.downloader.VideoDownloadManager
import kotlinx.coroutines.MainScope

object DownloadButtonSetup {
    /** Match both ids so a similarly named title or another episode can never be substituted. */
    fun openSavedEpisode(parentId: Int?, id: Int): Boolean {
        if (parentId == null) return false
        val episode = getKey<DownloadObjects.DownloadEpisodeCached>(
            "$DOWNLOAD_EPISODE_CACHE/$parentId", id.toString()
        ) ?: return false
        if (episode.id != id || episode.parentId != parentId) return false
        getKey<DownloadObjects.DownloadedFileInfo>(VideoDownloadManager.KEY_DOWNLOAD_INFO, id.toString())
            ?: return false
        handleDownloadClick(DownloadClickEvent(DOWNLOAD_ACTION_PLAY_FILE, episode))
        return true
    }

    fun handleDownloadClick(click: DownloadClickEvent) {
        val id = click.data.id
        when (click.action) {
            DOWNLOAD_ACTION_DELETE_FILE -> {
                activity?.let { ctx ->
                    val builder: AlertDialog.Builder = AlertDialog.Builder(ctx)
                    val dialogClickListener =
                        DialogInterface.OnClickListener { _, which ->
                            when (which) {
                                DialogInterface.BUTTON_POSITIVE -> {
                                    VideoDownloadManager.deleteFilesAndUpdateSettings(
                                        ctx,
                                        setOf(id),
                                        MainScope()
                                    )
                                }

                                DialogInterface.BUTTON_NEGATIVE -> {
                                    // Do nothing on cancel
                                }
                            }
                        }

                    try {
                        builder.setTitle(R.string.delete_file)
                            .setMessage(
                                ctx.getString(R.string.delete_message).format(
                                    ctx.getNameFull(
                                        click.data.name,
                                        click.data.episode,
                                        click.data.season
                                    )
                                )
                            )
                            .setPositiveButton(R.string.delete, dialogClickListener)
                            .setNegativeButton(R.string.cancel, dialogClickListener)
                            .show().setDefaultFocus()
                    } catch (e: Exception) {
                        logError(e)
                        // ye you somehow fucked up formatting did you?
                    }
                }
            }

            DOWNLOAD_ACTION_PAUSE_DOWNLOAD -> {
                VideoDownloadManager.downloadEvent.invoke(
                    Pair(click.data.id, VideoDownloadManager.DownloadActionType.Pause)
                )
            }

            DOWNLOAD_ACTION_RESUME_DOWNLOAD -> {
                activity?.let { ctx ->
                    if (VideoDownloadManager.downloadStatus.containsKey(id) && VideoDownloadManager.downloadStatus[id] == VideoDownloadManager.DownloadType.IsPaused) {
                        VideoDownloadManager.downloadEvent.invoke(
                            Pair(click.data.id, VideoDownloadManager.DownloadActionType.Resume)
                        )
                    } else {
                        val pkg = VideoDownloadManager.getDownloadResumePackage(ctx, id)
                        if (pkg != null) {
                            DownloadQueueManager.addToQueue(pkg.toWrapper())
                        } else {
                            VideoDownloadManager.downloadEvent.invoke(
                                Pair(click.data.id, VideoDownloadManager.DownloadActionType.Resume)
                            )
                        }
                    }
                }
            }

            DOWNLOAD_ACTION_LONG_CLICK -> {
                activity?.let { act ->
                    val length =
                        VideoDownloadManager.getDownloadFileInfo(
                            act,
                            click.data.id
                        )?.fileLength
                            ?: 0
                    if (length > 0) {
                        showSnackbar(
                            act,
                            R.string.offline_file,
                            Snackbar.LENGTH_LONG
                        )
                    }
                }
            }

            DOWNLOAD_ACTION_CANCEL_PENDING -> {
                DownloadQueueManager.cancelDownload(id)
            }

            DOWNLOAD_ACTION_PLAY_FILE -> {
                val act = activity ?: return
                val owner = act as? LifecycleOwner ?: return
                owner.lifecycleScope.launch {
                    val info = withContext(Dispatchers.IO) {
                        VideoDownloadManager.getDownloadFileInfo(act, id)
                    }
                    if (activity !== act || act.isFinishing) return@launch
                    if (info == null || !info.complete) {
                        val progress = if (info != null && info.totalBytes > info.fileLength) {
                            act.getString(R.string.streamx_download_partial,
                                (100.0 * info.fileLength / info.totalBytes).toInt())
                        } else act.getString(R.string.streamx_offline_file_missing)
                        val dialog = AlertDialog.Builder(act).setMessage(progress)
                            .setNegativeButton(android.R.string.cancel, null)
                        if (info != null && VideoDownloadManager.getDownloadResumePackage(act, id) != null &&
                            VideoDownloadManager.downloadStatus[id] != VideoDownloadManager.DownloadType.IsDownloading) {
                            dialog.setPositiveButton(R.string.popup_resume_download) { _, _ ->
                                handleDownloadClick(click.copy(action = DOWNLOAD_ACTION_RESUME_DOWNLOAD))
                            }
                        }
                        dialog.show()
                        return@launch
                    }
                    val items = withContext(Dispatchers.IO) {
                        val parent = getKey<DownloadObjects.DownloadHeaderCached>(
                            DOWNLOAD_HEADER_CACHE,
                            click.data.parentId.toString()
                        )

                        val episodes = getKeys("$DOWNLOAD_EPISODE_CACHE/${click.data.parentId}")
                            ?.mapNotNull {
                                getKey<DownloadObjects.DownloadEpisodeCached>(it)
                            }
                            ?.filter { it.parentId == click.data.parentId }
                            .orEmpty().plus(click.data).distinctBy { it.id }

                        val items = mutableListOf<ExtractorUri>()
                        val allRelevantEpisodes =
                            episodes.sortedWith(compareBy<DownloadObjects.DownloadEpisodeCached> {
                                it.season ?: 0
                            }.thenBy { it.episode })

                        allRelevantEpisodes.forEach {
                            val keyInfo = getKey<DownloadObjects.DownloadedFileInfo>(
                                VideoDownloadManager.KEY_DOWNLOAD_INFO,
                                it.id.toString()
                            ) ?: return@forEach

                            if (it.id != id && keyInfo.completed == false) return@forEach
                            items.add(
                                ExtractorUri(
                                    // Resolve subsequent episodes lazily when the user advances.
                                    uri = if (it.id == id) info.path else Uri.EMPTY,
                                    id = it.id,
                                    parentId = it.parentId,
                                    name = it.name ?: act.getString(R.string.downloaded_file),
                                    season = it.season,
                                    episode = it.episode,
                                    headerName = parent?.name,
                                    tvType = parent?.type,
                                    basePath = keyInfo.basePath,
                                    displayName = keyInfo.displayName,
                                    relativePath = keyInfo.relativePath,
                                )
                            )
                        }
                        items
                    }
                    if (activity !== act || act.isFinishing) return@launch
                    val index = items.indexOfFirst { it.id == id }
                    if (index < 0) {
                        showSnackbar(act, R.string.streamx_offline_file_missing, Snackbar.LENGTH_LONG)
                        return@launch
                    }
                    act.navigate(
                        R.id.global_to_navigation_player, GeneratorPlayer.newInstance(
                            DownloadFileGenerator(items),
                            index
                        )
                    )
                }
            }
        }
    }
}