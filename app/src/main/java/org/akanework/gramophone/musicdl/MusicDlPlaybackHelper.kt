package org.akanework.gramophone.musicdl

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.logic.dpToPx
import org.akanework.gramophone.logic.setMediaItemsWithTitle
import org.akanework.gramophone.ui.MainActivity
import kotlin.math.abs

data class SwitchCandidate(
    val song: MusicDlSong,
    val suspectedTrial: Boolean,
    val isCurrentTrack: Boolean,
    val score: Int,
)

object MusicDlPlaybackHelper {

    val ALL_SWITCH_PLATFORMS = listOf(
        "netease",
        "qq",
        "kugou",
        "kuwo",
        "migu",
        "soda",
        "bilibili",
        "joox",
    )

    fun isSuspectedTrialClip(durationSec: Int, referenceDurationSec: Int = 0): Boolean {
        if (durationSec <= 0) return false
        if (referenceDurationSec >= 120 && durationSec <= 75 && durationSec < referenceDurationSec * 0.55) {
            return true
        }
        return durationSec in 15..62
    }

    fun buildSwitchQuery(title: String, artist: String): String {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
            .takeUnless {
                it.isBlank() ||
                    it.equals("<unknown>", ignoreCase = true) ||
                    it.equals("unknown", ignoreCase = true) ||
                    it.equals("未知歌手", ignoreCase = true) ||
                    it.equals("未知艺术家", ignoreCase = true)
            }.orEmpty()
        return listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
    }

    fun rankSwitchCandidates(
        candidates: List<MusicDlSong>,
        currentSong: MusicDlSong?,
        actualDurationSec: Int = 0,
    ): List<SwitchCandidate> {
        if (candidates.isEmpty()) return emptyList()
        val targetName = currentSong?.name?.trim()?.lowercase().orEmpty()
        val targetArtist = currentSong?.artist?.trim()?.lowercase().orEmpty()
        val currentSource = currentSong?.source?.trim()?.lowercase().orEmpty()
        val currentKey = currentSong?.uniqueKey.orEmpty()

        val maxCandidateDur = candidates.maxOfOrNull { it.durationSec } ?: 0
        val referenceDur = maxOf(
            currentSong?.durationSec ?: 0,
            actualDurationSec,
            maxCandidateDur,
        )

        val deduped = LinkedHashMap<String, MusicDlSong>()
        for (song in candidates) {
            if (song.uniqueKey !in deduped) {
                deduped[song.uniqueKey] = song
            }
        }

        return deduped.values.map { song ->
            val trial = isSuspectedTrialClip(song.durationSec, referenceDur)
            val isSameTrack = currentKey.isNotBlank() && song.uniqueKey == currentKey
            val candName = song.name.trim().lowercase()
            val candArtist = song.artist.trim().lowercase()
            val candSource = song.source.trim().lowercase()

            var score = 0
            // Strongly prefer full-length tracks over short trial clips
            score += if (trial) -500 else 300
            if (song.durationSec >= 120) score += 120
            else if (song.durationSec >= 80) score += 60

            // Prefer switching away from the current broken/trial item or source
            if (isSameTrack) score -= 220
            if (currentSource.isNotBlank() && candSource != currentSource) score += 90

            // Title & artist relevance
            if (targetName.isNotBlank()) {
                when {
                    candName == targetName -> score += 160
                    candName.contains(targetName) || targetName.contains(candName) -> score += 95
                }
            }
            if (targetArtist.isNotBlank()) {
                val firstArtist = targetArtist.split("/", "、", ",", "&").first().trim()
                when {
                    candArtist == targetArtist -> score += 100
                    firstArtist.isNotBlank() && candArtist.contains(firstArtist) -> score += 65
                }
            }

            // Duration closeness to full reference (when not trial)
            if (!trial && referenceDur >= 120 && song.durationSec >= 90) {
                val diff = abs(song.durationSec - referenceDur)
                if (diff <= 10) score += 50
                else if (diff <= 25) score += 25
            }

            // Bitrate bonus
            val brNum = Regex("(\\d+)").find(song.bitrate)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            if (brNum >= 900 || song.bitrate.contains("flac", ignoreCase = true)) score += 35
            else if (brNum >= 300) score += 20

            SwitchCandidate(
                song = song,
                suspectedTrial = trial,
                isCurrentTrack = isSameTrack,
                score = score,
            )
        }.sortedWith(
            compareByDescending<SwitchCandidate> { it.score }
                .thenByDescending { it.song.durationSec }
        )
    }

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

    fun switchCurrentTrackTo(
        activity: MainActivity,
        targetSong: MusicDlSong,
        previousTriedSources: Collection<String> = emptyList(),
    ) {
        val controller = activity.getPlayer()
        if (controller == null) {
            Toast.makeText(activity, "播放器服务尚未就绪", Toast.LENGTH_SHORT).show()
            return
        }
        val idx = controller.currentMediaItemIndex
        MusicDlLocalStore.ensureInitialized(activity)
        // Always stream the newly chosen online source (localUri = null) so a broken/trial cached file isn't replayed.
        val newItem = targetSong.toMediaItem(
            streamUrl = MusicDlClient.buildStreamUrl(activity, targetSong),
            artworkUrl = MusicDlClient.resolveCoverUrl(activity, targetSong.cover, targetSong.source),
            localUri = null,
            isFavorite = MusicDlLocalStore.isFavorite(activity, targetSong),
            switched = false,
            triedSources = previousTriedSources + targetSong.source,
        )
        if (idx in 0 until controller.mediaItemCount) {
            controller.replaceMediaItem(idx, newItem)
            controller.seekTo(idx, 0L)
        } else {
            controller.setMediaItem(newItem)
        }
        controller.prepare()
        controller.play()
        val platformName = MusicDlClient.sourceDisplayName(targetSong.source)
        val durSuffix = if (targetSong.durationSec > 0) " · ${targetSong.formattedDuration}" else ""
        Toast.makeText(
            activity,
            "已切换至 $platformName：${targetSong.name}$durSuffix",
            Toast.LENGTH_SHORT,
        ).show()
    }

    fun promptSwitchSource(
        activity: MainActivity,
        scope: CoroutineScope,
        currentItem: MediaItem,
        actualDurationMs: Long = 0L,
    ) {
        if (!MusicDlPrefs.isConfigured(activity)) {
            Toast.makeText(activity, "请先在设置中配置 Music-DL 站点", Toast.LENGTH_SHORT).show()
            return
        }
        val existingSong = MusicDlSong.fromMediaItem(currentItem)
        val title = existingSong?.name?.ifBlank { null }
            ?: currentItem.mediaMetadata.title?.toString().orEmpty().trim()
        val artist = existingSong?.artist?.ifBlank { null }
            ?: currentItem.mediaMetadata.artist?.toString().orEmpty().trim()
        val metaDurationSec = existingSong?.durationSec?.takeIf { it > 0 }
            ?: ((currentItem.mediaMetadata.durationMs ?: 0L) / 1000L).toInt().coerceAtLeast(0)
        val actualDurationSec = if (actualDurationMs > 0L && actualDurationMs != C.TIME_UNSET) {
            (actualDurationMs / 1000L).toInt()
        } else 0
        val seedSong = existingSong ?: MusicDlSong(
            id = currentItem.mediaId,
            source = "local",
            name = title,
            artist = artist,
            durationSec = maxOf(metaDurationSec, actualDurationSec),
        )
        val previousTried = MusicDlSong.getTriedSources(currentItem)

        val onSurface = MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorOnSurface,
            Color.BLACK,
        )
        val onSurfaceVariant = MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            Color.DKGRAY,
        )
        val primaryColor = MaterialColors.getColor(
            activity,
            androidx.appcompat.R.attr.colorPrimary,
            Color.parseColor("#D9433B"),
        )
        val isNight = (activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val isLandscape = activity.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val surfaceContainer = if (isNight) Color.parseColor("#26262B") else Color.parseColor("#EFEFF1")
        val cardBorderColor = if (isNight) Color.parseColor("#2AFFFFFF") else Color.parseColor("#18000000")
        val warnColor = Color.parseColor("#D9433B")
        val okColor = Color.parseColor("#2E7D32")

        var dialogRef: AlertDialog? = null
        var activeSearchJob: Job? = null
        var latestCandidates: List<SwitchCandidate> = emptyList()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dpToPx(activity), 12.dpToPx(activity), 20.dpToPx(activity), 8.dpToPx(activity))
        }

        // Current track summary + trial warning
        val currentPlatformLabel = if (seedSong.source == "local") "本地音频" else MusicDlClient.sourceDisplayName(seedSong.source)
        val displayDurSec = if (actualDurationSec > 0) actualDurationSec else metaDurationSec
        val currentDurText = if (displayDurSec > 0) "%d:%02d".format(displayDurSec / 60, displayDurSec % 60) else "--:--"
        val currentInfoView = TextView(activity).apply {
            text = "当前：$title${if (artist.isNotBlank()) " - $artist" else ""}  [$currentPlatformLabel · $currentDurText]"
            textSize = 13f
            setTextColor(onSurfaceVariant)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        root.addView(currentInfoView)

        if (actualDurationSec in 1..75) {
            val warnView = TextView(activity).apply {
                text = "⚠ 当前播放时长仅 $currentDurText，疑似 VIP 试听片段，建议选择下方完整版音源"
                textSize = 12f
                setTextColor(warnColor)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 6.dpToPx(activity), 0, 2.dpToPx(activity))
            }
            root.addView(warnView)
        }

        // Quick platform switch row
        val quickLabel = TextView(activity).apply {
            text = "指定平台一键直换"
            textSize = 12f
            setTextColor(onSurfaceVariant)
            setPadding(0, 12.dpToPx(activity), 0, 6.dpToPx(activity))
        }
        root.addView(quickLabel)

        val chipRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val chipScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(chipRow)
        }
        root.addView(chipScroll)

        // Editable search bar for custom keywords (e.g. removing Live/0.8x suffixes)
        val searchRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 12.dpToPx(activity), 0, 6.dpToPx(activity))
        }
        val queryInput = EditText(activity).apply {
            setText(buildSwitchQuery(title, artist))
            hint = "输入歌名或歌手重搜..."
            textSize = 13.5f
            isSingleLine = true
            setTextColor(onSurface)
            setHintTextColor(onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val searchBtn = TextView(activity).apply {
            text = "重搜"
            textSize = 13f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(14.dpToPx(activity), 7.dpToPx(activity), 14.dpToPx(activity), 7.dpToPx(activity))
            background = GradientDrawable().apply {
                setColor(primaryColor)
                cornerRadius = 18.dpToPx(activity).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = 8.dpToPx(activity)
            }
        }
        searchRow.addView(queryInput)
        searchRow.addView(searchBtn)
        root.addView(searchRow)

        val statusRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 4.dpToPx(activity), 0, 6.dpToPx(activity))
        }
        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleSmall).apply {
            layoutParams = LinearLayout.LayoutParams(18.dpToPx(activity), 18.dpToPx(activity)).apply {
                marginEnd = 8.dpToPx(activity)
            }
        }
        val statusText = TextView(activity).apply {
            text = "正在全平台检索完整音源..."
            textSize = 12.5f
            setTextColor(onSurfaceVariant)
        }
        statusRow.addView(progressBar)
        statusRow.addView(statusText)
        root.addView(statusRow)

        val listContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val listScroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (if (isLandscape) 230 else 330).dpToPx(activity),
            )
            addView(listContainer)
        }
        root.addView(listScroll)

        fun renderCandidates(ranked: List<SwitchCandidate>) {
            listContainer.removeAllViews()
            if (ranked.isEmpty()) {
                val empty = TextView(activity).apply {
                    text = "未搜到候选结果，可以删掉歌名括号后缀后点「重搜」"
                    textSize = 13f
                    setTextColor(onSurfaceVariant)
                    gravity = Gravity.CENTER
                    setPadding(8.dpToPx(activity), 28.dpToPx(activity), 8.dpToPx(activity), 28.dpToPx(activity))
                }
                listContainer.addView(empty)
                return
            }
            for (cand in ranked.take(30)) {
                val s = cand.song
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(12.dpToPx(activity), 8.dpToPx(activity), 12.dpToPx(activity), 8.dpToPx(activity))
                    background = GradientDrawable().apply {
                        setColor(surfaceContainer)
                        cornerRadius = 11.dpToPx(activity).toFloat()
                        setStroke(1.dpToPx(activity), if (cand.isCurrentTrack) primaryColor else cardBorderColor)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = 7.dpToPx(activity)
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        dialogRef?.dismiss()
                        switchCurrentTrackTo(activity, s, previousTried)
                    }
                }

                val topLine = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val sourceTag = TextView(activity).apply {
                    text = MusicDlClient.sourceDisplayName(s.source)
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(if (cand.isCurrentTrack) Color.WHITE else primaryColor)
                    setPadding(7.dpToPx(activity), 2.dpToPx(activity), 7.dpToPx(activity), 2.dpToPx(activity))
                    background = GradientDrawable().apply {
                        setColor(if (cand.isCurrentTrack) primaryColor else Color.argb(26, Color.red(primaryColor), Color.green(primaryColor), Color.blue(primaryColor)))
                        cornerRadius = 6.dpToPx(activity).toFloat()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        marginEnd = 8.dpToPx(activity)
                    }
                }
                val titleTv = TextView(activity).apply {
                    text = s.name + if (cand.isCurrentTrack) "（当前）" else ""
                    textSize = 14f
                    setTextColor(onSurface)
                    setTypeface(typeface, Typeface.BOLD)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val durTv = TextView(activity).apply {
                    text = if (cand.suspectedTrial) "⚠ 试听 ${s.formattedDuration}" else s.formattedDuration
                    textSize = 12f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(
                        when {
                            cand.suspectedTrial -> warnColor
                            s.durationSec >= 120 -> okColor
                            else -> onSurfaceVariant
                        }
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        marginStart = 8.dpToPx(activity)
                    }
                }
                topLine.addView(sourceTag)
                topLine.addView(titleTv)
                topLine.addView(durTv)
                card.addView(topLine)

                val metaParts = buildList {
                    if (s.artist.isNotBlank()) add(s.artist)
                    if (s.album.isNotBlank()) add(s.album)
                    if (s.bitrate.isNotBlank()) add(s.bitrate)
                    if (s.size.isNotBlank()) add(s.size)
                }
                val subTv = TextView(activity).apply {
                    text = metaParts.joinToString(" · ").ifBlank { s.source }
                    textSize = 12f
                    setTextColor(onSurfaceVariant)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, 4.dpToPx(activity), 0, 0)
                }
                card.addView(subTv)
                listContainer.addView(card)
            }
        }

        fun runSearch(keyword: String) {
            activeSearchJob?.cancel()
            val q = keyword.trim()
            if (q.isBlank()) {
                progressBar.visibility = View.GONE
                statusText.text = "请输入搜索关键词"
                return
            }
            progressBar.visibility = View.VISIBLE
            statusText.text = "正在全平台搜索「$q」..."
            activeSearchJob = scope.launch {
                val res = MusicDlClient.searchSongs(activity, q, ALL_SWITCH_PLATFORMS)
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    res.onSuccess { list ->
                        val ranked = rankSwitchCandidates(list, existingSong ?: seedSong, actualDurationSec)
                        latestCandidates = ranked
                        val fullCount = ranked.count { !it.suspectedTrial }
                        statusText.text = "找到 ${ranked.size} 个候选（完整版 $fullCount 个，点击直接切换）"
                        renderCandidates(ranked)
                    }.onFailure { err ->
                        statusText.text = "搜索失败：${err.message}"
                        renderCandidates(emptyList())
                    }
                }
            }
        }

        // Populate platform quick-switch chips
        for (platform in ALL_SWITCH_PLATFORMS) {
            val isCurrentPlatform = existingSong?.source?.equals(platform, ignoreCase = true) == true
            val chip = TextView(activity).apply {
                text = MusicDlClient.sourceDisplayName(platform) + if (isCurrentPlatform) " ✓" else ""
                textSize = 12.5f
                setTextColor(if (isCurrentPlatform) primaryColor else onSurface)
                setTypeface(typeface, if (isCurrentPlatform) Typeface.BOLD else Typeface.NORMAL)
                setPadding(12.dpToPx(activity), 6.dpToPx(activity), 12.dpToPx(activity), 6.dpToPx(activity))
                background = GradientDrawable().apply {
                    setColor(surfaceContainer)
                    cornerRadius = 16.dpToPx(activity).toFloat()
                    setStroke(1.dpToPx(activity), if (isCurrentPlatform) primaryColor else cardBorderColor)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginEnd = 8.dpToPx(activity)
                }
                setOnClickListener {
                    progressBar.visibility = View.VISIBLE
                    statusText.text = "正在直换至 ${MusicDlClient.sourceDisplayName(platform)}..."
                    scope.launch {
                        // Prefer a verified full-length candidate on this platform if already fetched
                        val localBest = latestCandidates.firstOrNull {
                            it.song.source.equals(platform, ignoreCase = true) && !it.suspectedTrial
                        }?.song
                        val switched = MusicDlClient.switchSource(activity, seedSong, target = platform)
                        val chosen = when {
                            switched != null && !isSuspectedTrialClip(switched.durationSec, maxOf(metaDurationSec, actualDurationSec)) -> switched
                            localBest != null -> localBest
                            switched != null -> switched
                            else -> latestCandidates.firstOrNull { it.song.source.equals(platform, ignoreCase = true) }?.song
                        }
                        withContext(Dispatchers.Main) {
                            progressBar.visibility = View.GONE
                            if (chosen != null) {
                                dialogRef?.dismiss()
                                switchCurrentTrackTo(activity, chosen, previousTried)
                            } else {
                                statusText.text = "${MusicDlClient.sourceDisplayName(platform)} 未找到匹配音源，请试试其他平台"
                                Toast.makeText(
                                    activity,
                                    "${MusicDlClient.sourceDisplayName(platform)} 暂无可用音源",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                }
            }
            chipRow.addView(chip)
        }

        searchBtn.setOnClickListener {
            runSearch(queryInput.text?.toString().orEmpty())
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle("手动换源")
            .setView(root)
            .setNegativeButton("关闭", null)
            .create()
        dialogRef = dialog
        dialog.setOnDismissListener { activeSearchJob?.cancel() }
        dialog.show()

        runSearch(queryInput.text?.toString().orEmpty())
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
