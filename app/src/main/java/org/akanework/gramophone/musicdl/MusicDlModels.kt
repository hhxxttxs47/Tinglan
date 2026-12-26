package org.akanework.gramophone.musicdl

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.HeartRating
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONObject

object MusicDlExtras {
    const val IS_ONLINE = "musicdl_is_online"
    const val SONG_ID = "musicdl_song_id"
    const val SOURCE = "musicdl_source"
    const val NAME = "musicdl_name"
    const val ARTIST = "musicdl_artist"
    const val ALBUM = "musicdl_album"
    const val ALBUM_ID = "musicdl_album_id"
    const val COVER = "musicdl_cover"
    const val DURATION_SEC = "musicdl_duration_sec"
    const val EXTRA_JSON = "musicdl_extra_json"
    const val SIZE = "musicdl_size"
    const val BITRATE = "musicdl_bitrate"
    const val SWITCHED = "musicdl_switched"
    const val TRIED_SOURCES = "musicdl_tried_sources"
}

data class MusicDlSong(
    val id: String,
    val source: String,
    val name: String,
    val artist: String,
    val album: String = "",
    val albumId: String = "",
    val durationSec: Int = 0,
    val cover: String = "",
    val extraJson: String = "",
    val size: String = "",
    val bitrate: String = "",
) {
    val uniqueKey: String
        get() = "${source.trim()}:${id.trim()}"

    val formattedDuration: String
        get() {
            if (durationSec <= 0) return "--:--"
            val m = durationSec / 60
            val s = durationSec % 60
            return "%d:%02d".format(m, s)
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("source", source)
        put("name", name)
        put("artist", artist)
        put("album", album)
        put("album_id", albumId)
        put("duration", durationSec)
        put("cover", cover)
        put("extra", extraJson)
        put("size", size)
        put("bitrate", bitrate)
    }

    fun toMediaItem(
        streamUrl: String,
        artworkUrl: String,
        localUri: Uri? = null,
        isFavorite: Boolean = false,
        switched: Boolean = false,
        triedSources: Collection<String> = emptyList(),
    ): MediaItem {
        val normalizedTried = (triedSources + source)
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
        val extras = Bundle().apply {
            putBoolean(MusicDlExtras.IS_ONLINE, localUri == null)
            putBoolean(MusicDlExtras.SWITCHED, switched)
            putString(MusicDlExtras.TRIED_SOURCES, normalizedTried.joinToString(","))
            putString(MusicDlExtras.SONG_ID, id)
            putString(MusicDlExtras.SOURCE, source)
            putString(MusicDlExtras.NAME, name)
            putString(MusicDlExtras.ARTIST, artist)
            putString(MusicDlExtras.ALBUM, album)
            putString(MusicDlExtras.ALBUM_ID, albumId)
            putString(MusicDlExtras.COVER, cover)
            putInt(MusicDlExtras.DURATION_SEC, durationSec)
            putString(MusicDlExtras.EXTRA_JSON, extraJson)
            putString(MusicDlExtras.SIZE, size)
            putString(MusicDlExtras.BITRATE, bitrate)
        }
        val uri = localUri ?: Uri.parse(streamUrl)
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(name)
            .setArtist(artist.ifBlank { source })
            .setAlbumTitle(album.ifBlank { "music-dl ($source)" })
            .setUserRating(HeartRating(isFavorite))
            .setExtras(extras)
        if (artworkUrl.isNotBlank()) {
            metadataBuilder.setArtworkUri(Uri.parse(artworkUrl))
        }
        if (durationSec > 0) {
            metadataBuilder.setDurationMs(durationSec * 1000L)
        }
        return MediaItem.Builder()
            .setMediaId("musicdl:$uniqueKey")
            .setUri(uri)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    companion object {
        fun fromJson(obj: JSONObject): MusicDlSong {
            val extraRaw = obj.opt("extra")
            val extraStr = when (extraRaw) {
                null, JSONObject.NULL -> ""
                is String -> extraRaw
                else -> extraRaw.toString()
            }
            return MusicDlSong(
                id = obj.optString("id", obj.optString("song_id", "")),
                source = obj.optString("source", ""),
                name = obj.optString("name", ""),
                artist = obj.optString("artist", ""),
                album = obj.optString("album", ""),
                albumId = obj.optString("album_id", ""),
                durationSec = obj.optInt("duration", 0),
                cover = obj.optString("cover", ""),
                extraJson = extraStr,
                size = obj.optString("size", ""),
                bitrate = obj.optString("bitrate", ""),
            )
        }

        fun fromMediaItem(item: MediaItem?): MusicDlSong? {
            val extras = item?.mediaMetadata?.extras ?: return null
            val id = extras.getString(MusicDlExtras.SONG_ID)?.takeIf { it.isNotBlank() } ?: return null
            val source = extras.getString(MusicDlExtras.SOURCE)?.takeIf { it.isNotBlank() } ?: return null
            return MusicDlSong(
                id = id,
                source = source,
                name = extras.getString(MusicDlExtras.NAME).orEmpty()
                    .ifBlank { item.mediaMetadata.title?.toString().orEmpty() },
                artist = extras.getString(MusicDlExtras.ARTIST).orEmpty()
                    .ifBlank { item.mediaMetadata.artist?.toString().orEmpty() },
                album = extras.getString(MusicDlExtras.ALBUM).orEmpty(),
                albumId = extras.getString(MusicDlExtras.ALBUM_ID).orEmpty(),
                durationSec = extras.getInt(MusicDlExtras.DURATION_SEC, 0),
                cover = extras.getString(MusicDlExtras.COVER).orEmpty(),
                extraJson = extras.getString(MusicDlExtras.EXTRA_JSON).orEmpty(),
                size = extras.getString(MusicDlExtras.SIZE).orEmpty(),
                bitrate = extras.getString(MusicDlExtras.BITRATE).orEmpty(),
            )
        }

        fun isMusicDlItem(item: MediaItem?): Boolean {
            val extras = item?.mediaMetadata?.extras ?: return false
            return !extras.getString(MusicDlExtras.SONG_ID).isNullOrBlank() &&
                !extras.getString(MusicDlExtras.SOURCE).isNullOrBlank()
        }

        fun getTriedSources(item: MediaItem?): Set<String> {
            val extras = item?.mediaMetadata?.extras ?: return emptySet()
            val out = LinkedHashSet<String>()
            extras.getString(MusicDlExtras.TRIED_SOURCES)
                ?.split(",")
                ?.map { it.trim().lowercase() }
                ?.filter { it.isNotBlank() }
                ?.let { out.addAll(it) }
            extras.getString(MusicDlExtras.SOURCE)
                ?.trim()
                ?.lowercase()
                ?.takeIf { it.isNotBlank() }
                ?.let { out.add(it) }
            return out
        }
    }
}

data class MusicDlCollection(
    val id: Long,
    val name: String,
    val description: String = "",
    val cover: String = "",
    val kind: String = "manual",
    val contentType: String = "playlist",
    val source: String = "local",
    val externalId: String = "",
    val link: String = "",
    val creator: String = "",
    val trackCount: Int = 0,
) {
    val isImported: Boolean get() = kind == "imported"
}

data class MusicDlPlaylistCard(
    val id: String,
    val source: String,
    val name: String,
    val creator: String = "",
    val cover: String = "",
    val trackCount: Int = 0,
    val link: String = "",
    val kind: String = "playlist", // playlist | album | collection
    val description: String = "",
)

data class MusicDlPlaylistSourceTab(
    val source: String,
    val label: String,
    val count: Int,
    val playlists: List<MusicDlPlaylistCard>,
    val error: String = "",
)

data class MusicDlSite(
    val id: String,
    val name: String,
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
    val cookiesJson: String = "",
    val sources: String = "",
) {
    val displayName: String
        get() = name.trim().ifBlank { MusicDlPrefs.deriveSiteName(baseUrl) }

    val hasCookies: Boolean
        get() = cookiesJson.trim().length > 2

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("base_url", baseUrl)
        put("username", username)
        put("password", password)
        put("cookies_json", cookiesJson)
        put("sources", sources)
    }

    companion object {
        fun fromJson(obj: JSONObject): MusicDlSite? {
            val id = obj.optString("id").trim()
            val baseUrl = obj.optString("base_url").trim()
            if (id.isBlank() || baseUrl.isBlank()) return null
            return MusicDlSite(
                id = id,
                name = obj.optString("name").trim(),
                baseUrl = baseUrl,
                username = obj.optString("username").trim(),
                password = obj.optString("password"),
                cookiesJson = obj.optString("cookies_json"),
                sources = obj.optString("sources").trim(),
            )
        }
    }
}

data class MusicDlQualityOption(
    val value: String,
    val label: String,
) {
    companion object {
        val DEFAULT_OPTIONS = listOf(
            MusicDlQualityOption("auto", "自动最高品质（推荐）"),
            MusicDlQualityOption("master", "母带 / 至臻音质"),
            MusicDlQualityOption("hires", "Hi-Res 高解析无损"),
            MusicDlQualityOption("lossless", "无损音质 (FLAC)"),
            MusicDlQualityOption("high", "高品质 (320k)"),
            MusicDlQualityOption("standard", "标准品质 (128k)"),
        )

        fun displayLabel(value: String): String =
            DEFAULT_OPTIONS.firstOrNull { it.value.equals(value, ignoreCase = true) }?.label ?: value
    }
}

enum class DownloadTaskStatus {
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

data class MusicDlDownloadTask(
    val song: MusicDlSong,
    val quality: String = "auto",
    val status: DownloadTaskStatus = DownloadTaskStatus.DOWNLOADING,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val fileName: String = "",
    val localUri: String = "",
    val errorMessage: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val progress: Float?
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }

    val progressPercent: Int?
        get() = progress?.let { (it * 100f).toInt().coerceIn(0, 100) }

    fun toJson(): JSONObject = JSONObject().apply {
        put("song", song.toJson())
        put("quality", quality)
        put("status", status.name)
        put("downloaded_bytes", downloadedBytes)
        put("total_bytes", totalBytes)
        put("file_name", fileName)
        put("local_uri", localUri)
        put("error_message", errorMessage)
        put("updated_at", updatedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): MusicDlDownloadTask? {
            val songObj = obj.optJSONObject("song") ?: return null
            val statusStr = obj.optString("status", DownloadTaskStatus.COMPLETED.name)
            val status = runCatching { DownloadTaskStatus.valueOf(statusStr) }
                .getOrDefault(DownloadTaskStatus.COMPLETED)
            return MusicDlDownloadTask(
                song = MusicDlSong.fromJson(songObj),
                quality = obj.optString("quality", "auto"),
                status = if (status == DownloadTaskStatus.DOWNLOADING) DownloadTaskStatus.FAILED else status,
                downloadedBytes = obj.optLong("downloaded_bytes", 0L),
                totalBytes = obj.optLong("total_bytes", -1L),
                fileName = obj.optString("file_name", ""),
                localUri = obj.optString("local_uri", ""),
                errorMessage = obj.optString("error_message", ""),
                updatedAt = obj.optLong("updated_at", System.currentTimeMillis()),
            )
        }
    }
}
