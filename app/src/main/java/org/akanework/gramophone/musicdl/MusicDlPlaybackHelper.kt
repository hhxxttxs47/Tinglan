package org.akanework.gramophone.musicdl

import android.content.Context
import android.widget.Toast
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.logic.setMediaItemsWithTitle
import org.akanework.gramophone.ui.MainActivity

object MusicDlPlaybackHelper {

    fun createHttpDataSourceFactory(context: Context): DataSource.Factory {
        val appCtx = context.applicationContext
        return DataSource.Factory {
            if (MusicDlPrefs.getCookies(appCtx).isEmpty() && MusicDlPrefs.getPassword(appCtx).isNotBlank()) {
                runCatching { MusicDlClient.tryLoginSync(appCtx) }
            }
            val factory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(45_000)
            val headers = MusicDlClient.getAuthHeaders(appCtx)
            if (headers.isNotEmpty()) {
                factory.setDefaultRequestProperties(headers)
            }
            factory.createDataSource()
        }
    }

    fun playSongs(
        activity: MainActivity,
        songs: List<MusicDlSong>,
        startIndex: Int,
        queueTitle: String = "Music-DL",
    ) {
        val controller = activity.getPlayer()
        if (controller == null) {
            Toast.makeText(activity, "播放器服务尚未就绪", Toast.LENGTH_SHORT).show()
            return
        }
        if (songs.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        MusicDlLocalStore.ensureInitialized(activity)
        val mediaItems = songs.map { song ->
            val localUri = MusicDlLocalStore.getLocalUri(activity, song)
            val streamUrl = MusicDlClient.buildStreamUrl(activity, song)
            val coverUrl = MusicDlClient.resolveCoverUrl(activity, song.cover, song.source)
            val isFav = MusicDlLocalStore.isFavorite(activity, song)
            song.toMediaItem(
                streamUrl = streamUrl,
                artworkUrl = coverUrl,
                localUri = localUri,
                isFavorite = isFav,
            )
        }
        controller.setMediaItemsWithTitle(mediaItems, safeIndex, queueTitle)
        controller.prepare()
        controller.play()
    }

    fun saveSongWithToast(
        activity: MainActivity,
        scope: CoroutineScope,
        song: MusicDlSong,
        quality: String = MusicDlPrefs.getDownloadQuality(activity),
    ) {
        scope.launch {
            val qualityLabel = MusicDlQualityOption.displayLabel(quality)
            Toast.makeText(activity, "开始保存（$qualityLabel）：${song.name}", Toast.LENGTH_SHORT).show()
            val result = MusicDlLocalStore.saveSongToLocal(activity, song, quality) {
                activity.updateLibrary()
            }
            withContext(Dispatchers.Main) {
                result.onSuccess {
                    val dirLabel = MusicDlPrefs.getDownloadDirDisplayPath(activity)
                    Toast.makeText(activity, "已保存到 $dirLabel：${song.name}", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(activity, "保存失败：${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun promptAndSaveSong(
        activity: MainActivity,
        scope: CoroutineScope,
        song: MusicDlSong,
    ) {
        if (!MusicDlPrefs.isAskQualityOnSave(activity)) {
            saveSongWithToast(activity, scope, song, MusicDlPrefs.getDownloadQuality(activity))
            return
        }
        scope.launch {
            val options = MusicDlClient.getQualityOptionsForSource(activity, song.source)
            withContext(Dispatchers.Main) {
                val labels = options.map { it.label }.toTypedArray()
                MaterialAlertDialogBuilder(activity)
                    .setTitle("选择下载品质：${song.name}")
                    .setItems(labels) { _, which ->
                        val chosen = options[which]
                        saveSongWithToast(activity, scope, song, chosen.value)
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
        }
    }
}
