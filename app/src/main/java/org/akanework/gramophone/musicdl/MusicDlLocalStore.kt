package org.akanework.gramophone.musicdl

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

data class SavedAudioEntry(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val title: String,
    val artist: String,
    val extension: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val hasLrcFile: Boolean,
    val realFile: File? = null,
)

object MusicDlLocalStore {
    private const val FAVORITES_FILE = "musicdl_favorites.json"
    private const val SAVED_MAP_FILE = "musicdl_saved_tracks.json"
    private const val DOWNLOAD_TASKS_FILE = "musicdl_download_tasks.json"

    private val lock = Any()
    @Volatile
    private var initialized = false

    private val _favorites = MutableStateFlow<List<MusicDlSong>>(emptyList())
    val favorites: StateFlow<List<MusicDlSong>> = _favorites.asStateFlow()

    private val _savedTracks = MutableStateFlow<Map<String, String>>(emptyMap())
    val savedTracks: StateFlow<Map<String, String>> = _savedTracks.asStateFlow()

    private val _downloadingKeys = MutableStateFlow<Set<String>>(emptySet())
    val downloadingKeys: StateFlow<Set<String>> = _downloadingKeys.asStateFlow()

    private val _downloadTasks = MutableStateFlow<List<MusicDlDownloadTask>>(emptyList())
    val downloadTasks: StateFlow<List<MusicDlDownloadTask>> = _downloadTasks.asStateFlow()

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            val appCtx = context.applicationContext
            _favorites.value = readFavoritesFile(appCtx)
            _savedTracks.value = readSavedMapFile(appCtx)
            _downloadTasks.value = readDownloadTasksFile(appCtx)
            initialized = true
        }
    }

    fun isFavorite(context: Context, song: MusicDlSong): Boolean {
        ensureInitialized(context)
        return _favorites.value.any { it.uniqueKey == song.uniqueKey }
    }

    fun toggleFavorite(context: Context, song: MusicDlSong): Boolean {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        synchronized(lock) {
            val current = _favorites.value.toMutableList()
            val idx = current.indexOfFirst { it.uniqueKey == song.uniqueKey }
            val nowFav = if (idx >= 0) {
                current.removeAt(idx)
                false
            } else {
                current.add(0, song)
                true
            }
            _favorites.value = current
            writeFavoritesFile(appCtx, current)
            return nowFav
        }
    }

    fun setFavorite(context: Context, song: MusicDlSong, favorite: Boolean) {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        synchronized(lock) {
            val current = _favorites.value.toMutableList()
            val idx = current.indexOfFirst { it.uniqueKey == song.uniqueKey }
            if (favorite && idx < 0) {
                current.add(0, song)
            } else if (!favorite && idx >= 0) {
                current.removeAt(idx)
            } else {
                return
            }
            _favorites.value = current
            writeFavoritesFile(appCtx, current)
        }
    }

    fun getLocalUri(context: Context, song: MusicDlSong): Uri? {
        ensureInitialized(context)
        val raw = _savedTracks.value[song.uniqueKey] ?: return null
        val uri = Uri.parse(raw)
        if (uri.scheme == "file") {
            val f = File(uri.path ?: return null)
            if (!f.exists()) return null
        }
        return uri
    }

    fun isSaved(context: Context, song: MusicDlSong): Boolean {
        ensureInitialized(context)
        return _savedTracks.value.containsKey(song.uniqueKey)
    }

    fun removeDownloadTask(context: Context, uniqueKey: String) {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        synchronized(lock) {
            val updated = _downloadTasks.value.filterNot { it.song.uniqueKey == uniqueKey }
            _downloadTasks.value = updated
            writeDownloadTasksFile(appCtx, updated)
        }
    }

    fun clearCompletedTasks(context: Context) {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        synchronized(lock) {
            val updated = _downloadTasks.value.filter { it.status == DownloadTaskStatus.DOWNLOADING }
            _downloadTasks.value = updated
            writeDownloadTasksFile(appCtx, updated)
        }
    }

    private fun upsertTask(context: Context, task: MusicDlDownloadTask, persist: Boolean) {
        synchronized(lock) {
            val list = _downloadTasks.value.toMutableList()
            val idx = list.indexOfFirst { it.song.uniqueKey == task.song.uniqueKey }
            if (idx >= 0) {
                list[idx] = task
            } else {
                list.add(0, task)
            }
            _downloadTasks.value = list
            if (persist) {
                writeDownloadTasksFile(context.applicationContext, list.take(200))
            }
        }
    }

    suspend fun saveSongToLocal(
        context: Context,
        song: MusicDlSong,
        quality: String = MusicDlPrefs.getDownloadQuality(context),
        onLibraryUpdated: (() -> Unit)? = null,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        val key = song.uniqueKey
        if (_downloadingKeys.value.contains(key)) {
            return@withContext Result.failure(IOException("正在下载中"))
        }
        _downloadingKeys.value = _downloadingKeys.value + key
        upsertTask(
            appCtx,
            MusicDlDownloadTask(
                song = song,
                quality = quality,
                status = DownloadTaskStatus.DOWNLOADING,
                downloadedBytes = 0L,
                totalBytes = -1L,
            ),
            persist = false
        )
        try {
            var activeSong = song
            var activeQuality = quality.trim()
            fun executeDownload(targetSong: MusicDlSong, targetQuality: String): okhttp3.Response {
                val url = MusicDlClient.buildDownloadUrl(
                    appCtx,
                    targetSong,
                    stream = false,
                    embedMeta = MusicDlPrefs.isEmbedMetaEnabled(appCtx),
                    quality = targetQuality,
                )
                val reqBuilder = Request.Builder().url(url)
                MusicDlClient.getAuthHeaders(appCtx).forEach { (k, v) -> reqBuilder.header(k, v) }
                return MusicDlClient.downloadHttpClient.newCall(reqBuilder.build()).execute()
            }

            var resp = executeDownload(activeSong, activeQuality)
            if ((resp.code == 401 || resp.code in 300..399) && MusicDlClient.tryLoginSync(appCtx)) {
                resp.close()
                resp = executeDownload(activeSong, activeQuality)
            }
            // If explicit quality tier isn't supported by this source, retry with auto quality first
            if (resp.code in setOf(400, 404, 502) &&
                activeQuality.isNotBlank() &&
                !activeQuality.equals("auto", ignoreCase = true)
            ) {
                resp.close()
                activeQuality = "auto"
                resp = executeDownload(activeSong, activeQuality)
            }
            // If current source still cannot resolve URL, auto switch source
            if (resp.code == 404 || resp.code == 502) {
                val switched = MusicDlClient.switchSource(appCtx, activeSong)
                if (switched != null && switched.uniqueKey != activeSong.uniqueKey) {
                    resp.close()
                    activeSong = switched
                    resp = executeDownload(activeSong, activeQuality)
                }
            }
            resp.use { response ->
                if (!response.isSuccessful) {
                    throw IOException("下载失败 (HTTP ${response.code})")
                }
                val body = response.body ?: throw IOException("空响应体")
                val totalBytes = body.contentLength()
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val disposition = response.header("Content-Disposition").orEmpty()
                val ext = detectExtension(disposition, contentType)
                val mimeType = mimeTypeForExt(ext)
                val baseName = sanitizeFileName(
                    if (song.artist.isNotBlank()) "${song.artist} - ${song.name}" else song.name
                )
                val fileName = "$baseName.$ext"

                upsertTask(
                    appCtx,
                    MusicDlDownloadTask(
                        song = song,
                        quality = activeQuality.ifBlank { "auto" },
                        status = DownloadTaskStatus.DOWNLOADING,
                        downloadedBytes = 0L,
                        totalBytes = totalBytes,
                        fileName = fileName,
                    ),
                    persist = false
                )

                var totalWritten = 0L
                val onProgress: (Long) -> Unit = { written ->
                    totalWritten = written
                    upsertTask(
                        appCtx,
                        MusicDlDownloadTask(
                            song = song,
                            quality = activeQuality.ifBlank { "auto" },
                            status = DownloadTaskStatus.DOWNLOADING,
                            downloadedBytes = written,
                            totalBytes = totalBytes,
                            fileName = fileName,
                        ),
                        persist = false
                    )
                }

                val customTreeUri = MusicDlPrefs.getDownloadTreeUri(appCtx)
                val savedUri = if (customTreeUri != null) {
                    saveAudioToSafTree(
                        context = appCtx,
                        treeUri = customTreeUri,
                        fileName = fileName,
                        mimeType = mimeType,
                        input = body.byteStream(),
                        onProgress = onProgress,
                    )
                } else {
                    val relDir = MusicDlPrefs.getDownloadRelativeDir(appCtx)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val useDownloadsCollection = relDir.startsWith("Download", ignoreCase = true)
                        val collection = if (useDownloadsCollection) {
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI
                        } else {
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                        }
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                            if (!useDownloadsCollection) {
                                put(MediaStore.Audio.Media.TITLE, song.name)
                                if (song.artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, song.artist)
                                if (song.album.isNotBlank()) put(MediaStore.Audio.Media.ALBUM, song.album)
                            }
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                        val resolver = appCtx.contentResolver
                        val uri = resolver.insert(collection, values)
                            ?: throw IOException("无法在 $relDir 创建本地媒体文件")
                        try {
                            resolver.openOutputStream(uri)?.use { out ->
                                copyWithProgress(body.byteStream(), out, onProgress)
                            } ?: throw IOException("无法写入本地媒体文件")
                            values.clear()
                            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                            resolver.update(uri, values, null, null)
                            if (useDownloadsCollection) {
                                val realFile = File(MusicDlPrefs.getRelativeDirFile(appCtx), fileName)
                                MediaScannerConnection.scanFile(
                                    appCtx,
                                    arrayOf(realFile.absolutePath),
                                    arrayOf(mimeType),
                                    null
                                )
                            }
                            uri
                        } catch (e: Exception) {
                            resolver.delete(uri, null, null)
                            throw e
                        }
                    } else {
                        val dir = MusicDlPrefs.getRelativeDirFile(appCtx)
                        if (!dir.exists()) dir.mkdirs()
                        val outFile = File(dir, fileName)
                        FileOutputStream(outFile).use { out ->
                            copyWithProgress(body.byteStream(), out, onProgress)
                        }
                        MediaScannerConnection.scanFile(appCtx, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
                        Uri.fromFile(outFile)
                    }
                }

                if (MusicDlPrefs.isSaveLrcEnabled(appCtx)) {
                    val lrcText = MusicDlClient.fetchLyric(appCtx, activeSong)
                    if (!lrcText.isNullOrBlank()) {
                        saveLrcCompanion(appCtx, baseName, lrcText)
                    }
                }

                synchronized(lock) {
                    val updated = _savedTracks.value.toMutableMap()
                    updated[key] = savedUri.toString()
                    _savedTracks.value = updated
                    writeSavedMapFile(appCtx, updated)
                }
                upsertTask(
                    appCtx,
                    MusicDlDownloadTask(
                        song = song,
                        quality = activeQuality.ifBlank { "auto" },
                        status = DownloadTaskStatus.COMPLETED,
                        downloadedBytes = totalWritten,
                        totalBytes = if (totalBytes > 0L) totalBytes else totalWritten,
                        fileName = fileName,
                        localUri = savedUri.toString(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                    persist = true
                )
                withContext(Dispatchers.Main) {
                    onLibraryUpdated?.invoke()
                }
                Result.success(savedUri)
            }
        } catch (e: Exception) {
            upsertTask(
                appCtx,
                MusicDlDownloadTask(
                    song = song,
                    quality = quality,
                    status = DownloadTaskStatus.FAILED,
                    errorMessage = e.message ?: "下载失败",
                    updatedAt = System.currentTimeMillis(),
                ),
                persist = true
            )
            Result.failure(e)
        } finally {
            _downloadingKeys.value = _downloadingKeys.value - key
        }
    }

    private fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        onProgress: (Long) -> Unit,
    ) {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        var lastEmit = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            total += read
            val now = SystemClock.elapsedRealtime()
            if (now - lastEmit >= 120L) {
                lastEmit = now
                onProgress(total)
            }
        }
        output.flush()
        onProgress(total)
    }

    fun getCachedLrcFile(context: Context, baseName: String): File {
        val dir = File(context.applicationContext.filesDir, "lyrics")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$baseName.lrc")
    }

    fun findSidecarOrCachedLrc(context: Context, audioFile: File?): File? {
        if (audioFile == null) return null
        val base = audioFile.nameWithoutExtension
        val sibling = File(audioFile.parentFile, "$base.lrc")
        if (sibling.exists() && sibling.length() > 0L) return sibling
        val cached = getCachedLrcFile(context, base)
        if (cached.exists() && cached.length() > 0L) return cached
        return null
    }

    fun hasSidecarLrc(audioFile: File): Boolean {
        val sibling = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
        return sibling.exists() && sibling.length() > 0L
    }

    private val audioExtensions = setOf("mp3", "flac", "m4a", "ogg", "wav", "aac", "opus")

    private fun findChildDocumentUri(
        context: Context,
        treeUri: Uri,
        displayName: String,
    ): Uri? {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                if (name.equals(displayName, ignoreCase = true) && idIdx >= 0) {
                    val docId = cursor.getString(idIdx)
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                }
            }
        }
        return null
    }

    private fun saveAudioToSafTree(
        context: Context,
        treeUri: Uri,
        fileName: String,
        mimeType: String,
        input: InputStream,
        onProgress: (Long) -> Unit,
    ): Uri {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        // Overwrite cleanly if exact same file already exists
        findChildDocumentUri(context, treeUri, fileName)?.let { existing ->
            runCatching { DocumentsContract.deleteDocument(resolver, existing) }
        }
        val docUri = DocumentsContract.createDocument(resolver, parentDocUri, mimeType, fileName)
            ?: throw IOException("无法在自定义目录创建文件，请重新授权下载目录")
        try {
            resolver.openOutputStream(docUri, "w")?.use { out ->
                copyWithProgress(input, out, onProgress)
            } ?: throw IOException("无法写入自定义目录文件")
            MusicDlPrefs.resolveTreeUriToFile(treeUri)?.let { realDir ->
                val realFile = File(realDir, fileName)
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(realFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
            }
            return docUri
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, docUri) }
            throw e
        }
    }

    private fun saveLrcToSafTree(
        context: Context,
        treeUri: Uri,
        lrcFileName: String,
        bytes: ByteArray,
    ): Boolean = runCatching {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val existing = findChildDocumentUri(context, treeUri, lrcFileName)
        val docUri = existing
            ?: DocumentsContract.createDocument(resolver, parentDocUri, "application/octet-stream", lrcFileName)
            ?: return@runCatching false
        resolver.openOutputStream(docUri, "wt")?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: return@runCatching false
        true
    }.getOrDefault(false)

    fun scanSavedAudioEntries(context: Context): List<SavedAudioEntry> {
        val appCtx = context.applicationContext
        val customTreeUri = MusicDlPrefs.getDownloadTreeUri(appCtx)
        if (customTreeUri != null) {
            val fromSaf = scanSafTreeDirectory(appCtx, customTreeUri)
            if (fromSaf != null) return fromSaf
        }
        return scanLocalFileDirectory(MusicDlPrefs.getRelativeDirFile(appCtx))
    }

    private fun scanSafTreeDirectory(context: Context, treeUri: Uri): List<SavedAudioEntry>? = runCatching {
        val resolver = context.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val lrcBaseNames = HashSet<String>()
        val rawAudio = ArrayList<Triple<Uri, String, Pair<Long, Long>>>()
        val realDir = MusicDlPrefs.resolveTreeUriToFile(treeUri)

        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR || name.startsWith(".")) continue
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                val mod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                if (ext == "lrc" && size > 0L) {
                    lrcBaseNames.add(name.substringBeforeLast('.').lowercase(Locale.US))
                } else if (ext in audioExtensions && size > 0L) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    rawAudio.add(Triple(docUri, name, size to mod))
                }
            }
        } ?: return null

        rawAudio.sortedByDescending { it.third.second }.map { (docUri, name, meta) ->
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            val base = name.substringBeforeLast('.')
            val parts = base.split(" - ", limit = 2)
            val (artist, title) = if (parts.size == 2) {
                parts[0].trim() to parts[1].trim()
            } else {
                "" to base
            }
            SavedAudioEntry(
                id = docUri.toString(),
                uri = docUri,
                displayName = name,
                title = title,
                artist = artist,
                extension = ext,
                sizeBytes = meta.first,
                modifiedAt = meta.second,
                hasLrcFile = lrcBaseNames.contains(base.lowercase(Locale.US)),
                realFile = realDir?.let { File(it, name) }?.takeIf { it.exists() },
            )
        }
    }.getOrNull()

    private fun scanLocalFileDirectory(dir: File): List<SavedAudioEntry> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            .orEmpty()
            .filter { f ->
                f.isFile &&
                    !f.name.startsWith(".") &&
                    f.extension.lowercase(Locale.US) in audioExtensions &&
                    f.length() > 0L
            }
            .sortedByDescending { it.lastModified() }
            .map { f ->
                val base = f.nameWithoutExtension
                val parts = base.split(" - ", limit = 2)
                val (artist, title) = if (parts.size == 2) {
                    parts[0].trim() to parts[1].trim()
                } else {
                    "" to base
                }
                SavedAudioEntry(
                    id = f.absolutePath,
                    uri = Uri.fromFile(f),
                    displayName = f.name,
                    title = title,
                    artist = artist,
                    extension = f.extension.lowercase(Locale.US),
                    sizeBytes = f.length(),
                    modifiedAt = f.lastModified(),
                    hasLrcFile = hasSidecarLrc(f),
                    realFile = f,
                )
            }
    }

    suspend fun backfillLyricsForSavedFiles(
        context: Context,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        val entries = scanSavedAudioEntries(appCtx)
        val missing = entries.filterNot { it.hasLrcFile }
        if (missing.isEmpty()) return@withContext (0 to 0)

        var success = 0
        val knownTasks = _downloadTasks.value
        for (entry in missing) {
            val baseName = entry.displayName.substringBeforeLast('.')
            val matchedTask = knownTasks.firstOrNull {
                it.fileName.substringBeforeLast('.').equals(baseName, ignoreCase = true)
            }
            var lrcText: String? = null
            if (matchedTask != null) {
                lrcText = MusicDlClient.fetchLyric(appCtx, matchedTask.song)
            }
            if (lrcText.isNullOrBlank()) {
                val parts = baseName.split(" - ", limit = 2)
                val query = if (parts.size == 2) "${parts[1]} ${parts[0]}" else baseName
                val searched = MusicDlClient.searchSongs(appCtx, query).getOrNull().orEmpty()
                for (candidate in searched.take(4)) {
                    val fetched = MusicDlClient.fetchLyric(appCtx, candidate)
                    if (!fetched.isNullOrBlank()) {
                        lrcText = fetched
                        break
                    }
                }
            }
            if (!lrcText.isNullOrBlank()) {
                if (saveLrcCompanion(appCtx, baseName, lrcText)) {
                    success++
                }
            }
        }
        success to missing.size
    }

    private fun saveLrcCompanion(context: Context, baseName: String, lrcText: String): Boolean {
        val bytes = lrcText.toByteArray(Charsets.UTF_8)
        // Always persist a private offline copy so playback service always has synced lyrics
        runCatching {
            getCachedLrcFile(context, baseName).writeBytes(bytes)
        }

        // Strategy 0: Custom SAF folder (supports arbitrary directories & .lrc natively)
        val customTreeUri = MusicDlPrefs.getDownloadTreeUri(context)
        if (customTreeUri != null) {
            if (saveLrcToSafTree(context, customTreeUri, "$baseName.lrc", bytes)) {
                return true
            }
        }

        val relDir = MusicDlPrefs.getDownloadRelativeDir(context)

        // Strategy 1: direct write into configured relative directory
        val directOk = runCatching {
            val dir = MusicDlPrefs.getRelativeDirFile(context)
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, "$baseName.lrc")
            outFile.writeBytes(bytes)
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf("application/octet-stream"), null)
            outFile.exists() && outFile.length() > 0L
        }.getOrDefault(false)
        if (directOk) return true

        // Strategy 2 (Android 10+ Scoped Storage): insert into MediaStore.Files with non-text/plain MIME or Downloads fallback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val candidates = listOf(
                Triple(
                    MediaStore.Files.getContentUri("external"),
                    relDir,
                    "audio/x-lrc"
                ),
                Triple(
                    MediaStore.Files.getContentUri("external"),
                    relDir,
                    "application/octet-stream"
                ),
                Triple(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    if (relDir.startsWith("Download", ignoreCase = true)) relDir else "${Environment.DIRECTORY_DOWNLOADS}/music-dl-lyrics",
                    "application/octet-stream"
                )
            )
            for ((collection, relPath, mime) in candidates) {
                val ok = runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, "$baseName.lrc")
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(collection, values) ?: return@runCatching false
                    try {
                        resolver.openOutputStream(uri)?.use { out -> out.write(bytes) }
                            ?: return@runCatching false
                        values.clear()
                        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        true
                    } catch (e: Exception) {
                        resolver.delete(uri, null, null)
                        false
                    }
                }.getOrDefault(false)
                if (ok) return true
            }
        }
        return false
    }

    private fun detectExtension(disposition: String, contentType: String): String {
        val filenameMatch = Regex("""filename\*?=.*?\.([a-zA-Z0-9]{2,5})["']?""").find(disposition)
        val fromDisp = filenameMatch?.groupValues?.getOrNull(1)?.lowercase()
        if (fromDisp in setOf("flac", "mp3", "m4a", "ogg", "wav", "aac", "opus")) {
            return fromDisp!!
        }
        return when {
            contentType.contains("flac") -> "flac"
            contentType.contains("mp4") || contentType.contains("m4a") || contentType.contains("aac") -> "m4a"
            contentType.contains("ogg") -> "ogg"
            contentType.contains("wav") -> "wav"
            else -> "mp3"
        }
    }

    private fun mimeTypeForExt(ext: String): String = when (ext) {
        "flac" -> "audio/flac"
        "m4a" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        "aac" -> "audio/aac"
        "opus" -> "audio/opus"
        else -> "audio/mpeg"
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(120)
            .ifBlank { "music_dl_${System.currentTimeMillis()}" }
    }

    private fun readFavoritesFile(context: Context): List<MusicDlSong> {
        val file = File(context.filesDir, FAVORITES_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    add(MusicDlSong.fromJson(arr.getJSONObject(i)))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeFavoritesFile(context: Context, list: List<MusicDlSong>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            File(context.filesDir, FAVORITES_FILE).writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    private fun readSavedMapFile(context: Context): Map<String, String> {
        val file = File(context.filesDir, SAVED_MAP_FILE)
        if (!file.exists()) return emptyMap()
        return runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val map = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optString(k)
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun writeSavedMapFile(context: Context, map: Map<String, String>) {
        runCatching {
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, v) }
            File(context.filesDir, SAVED_MAP_FILE).writeText(obj.toString(), Charsets.UTF_8)
        }
    }

    private fun readDownloadTasksFile(context: Context): List<MusicDlDownloadTask> {
        val file = File(context.filesDir, DOWNLOAD_TASKS_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    MusicDlDownloadTask.fromJson(arr.getJSONObject(i))?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeDownloadTasksFile(context: Context, list: List<MusicDlDownloadTask>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            File(context.filesDir, DOWNLOAD_TASKS_FILE).writeText(arr.toString(), Charsets.UTF_8)
        }
    }
}
