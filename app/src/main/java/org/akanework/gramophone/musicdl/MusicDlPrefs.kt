package org.akanework.gramophone.musicdl

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.preference.PreferenceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File

object MusicDlPrefs {
    private const val KEY_BASE_URL = "musicdl_base_url"
    private const val KEY_USERNAME = "musicdl_username"
    private const val KEY_PASSWORD = "musicdl_password"
    private const val KEY_COOKIES_JSON = "musicdl_cookies_json"
    private const val KEY_SOURCES = "musicdl_sources"
    private const val KEY_AUTO_FALLBACK = "musicdl_auto_fallback"
    private const val KEY_EMBED_META = "musicdl_embed_meta"
    private const val KEY_SAVE_LRC = "musicdl_save_lrc"
    private const val KEY_DOWNLOAD_QUALITY = "musicdl_download_quality"
    private const val KEY_ASK_QUALITY_ON_SAVE = "musicdl_ask_quality_on_save"
    private const val KEY_DOWNLOAD_TREE_URI = "musicdl_download_tree_uri"
    private const val KEY_DOWNLOAD_RELATIVE_DIR = "musicdl_download_relative_dir"

    const val DEFAULT_BASE_URL = ""
    const val DEFAULT_DOWNLOAD_RELATIVE_DIR = "Music/music-dl"
    private const val DEFAULT_SOURCES = "netease,qq,kugou,kuwo,migu,bilibili,soda"

    private val _downloadDirVersion = MutableStateFlow(0)
    val downloadDirVersion: StateFlow<Int> = _downloadDirVersion.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    fun getRawBaseUrl(context: Context): String =
        prefs(context).getString(KEY_BASE_URL, DEFAULT_BASE_URL)?.trim().orEmpty()

    fun isConfigured(context: Context): Boolean = getRawBaseUrl(context).isNotBlank()

    fun getNormalizedBaseUrl(context: Context): String {
        val raw = getRawBaseUrl(context)
        if (raw.isBlank()) return ""
        var url = raw.trim().trimEnd('/')
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            url = "https://$url"
        }
        // If user entered only scheme://host[:port] with no path, append default /music
        val afterScheme = url.substringAfter("://")
        if (!afterScheme.contains('/')) {
            url = "$url/music"
        }
        return url
    }

    fun setBaseUrl(context: Context, value: String) {
        prefs(context).edit().putString(KEY_BASE_URL, value.trim()).apply()
    }

    fun getUsername(context: Context): String =
        prefs(context).getString(KEY_USERNAME, "")?.trim().orEmpty()

    fun setUsername(context: Context, value: String) {
        prefs(context).edit().putString(KEY_USERNAME, value.trim()).apply()
    }

    fun getPassword(context: Context): String =
        prefs(context).getString(KEY_PASSWORD, "").orEmpty()

    fun setPassword(context: Context, value: String) {
        prefs(context).edit().putString(KEY_PASSWORD, value).apply()
    }

    fun getCookies(context: Context): Map<String, String> {
        val raw = prefs(context).getString(KEY_COOKIES_JSON, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = LinkedHashMap<String, String>()
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = obj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) {
                    map[k] = v
                }
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun getCookieHeader(context: Context): String {
        val cookies = getCookies(context)
        if (cookies.isEmpty()) return ""
        return cookies.entries.joinToString("; ") { (k, v) -> "$k=$v" }
    }

    fun mergeCookies(context: Context, newCookies: Map<String, String>) {
        if (newCookies.isEmpty()) return
        val merged = LinkedHashMap(getCookies(context))
        newCookies.forEach { (k, v) ->
            if (k.isNotBlank()) {
                if (v.isBlank()) merged.remove(k) else merged[k] = v
            }
        }
        val obj = JSONObject()
        merged.forEach { (k, v) -> obj.put(k, v) }
        prefs(context).edit().putString(KEY_COOKIES_JSON, obj.toString()).apply()
    }

    fun clearCookies(context: Context) {
        prefs(context).edit().remove(KEY_COOKIES_JSON).apply()
    }

    fun getSources(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_SOURCES, DEFAULT_SOURCES).orEmpty()
        return raw.split(',', '，', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { DEFAULT_SOURCES.split(',') }
    }

    fun getSourcesRaw(context: Context): String =
        prefs(context).getString(KEY_SOURCES, DEFAULT_SOURCES).orEmpty()

    fun setSourcesRaw(context: Context, value: String) {
        prefs(context).edit().putString(KEY_SOURCES, value.trim()).apply()
    }

    fun isAutoFallbackEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_FALLBACK, true)

    fun setAutoFallbackEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_FALLBACK, enabled).apply()
    }

    fun isEmbedMetaEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EMBED_META, true)

    fun setEmbedMetaEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_EMBED_META, enabled).apply()
    }

    fun isSaveLrcEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SAVE_LRC, true)

    fun setSaveLrcEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SAVE_LRC, enabled).apply()
    }

    fun getDownloadQuality(context: Context): String =
        prefs(context).getString(KEY_DOWNLOAD_QUALITY, "auto")?.trim().orEmpty().ifBlank { "auto" }

    fun setDownloadQuality(context: Context, quality: String) {
        prefs(context).edit().putString(KEY_DOWNLOAD_QUALITY, quality.trim().ifBlank { "auto" }).apply()
    }

    fun isAskQualityOnSave(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ASK_QUALITY_ON_SAVE, true)

    fun setAskQualityOnSave(context: Context, ask: Boolean) {
        prefs(context).edit().putBoolean(KEY_ASK_QUALITY_ON_SAVE, ask).apply()
    }

    fun getDownloadTreeUri(context: Context): Uri? {
        val raw = prefs(context).getString(KEY_DOWNLOAD_TREE_URI, "")?.trim().orEmpty()
        if (raw.isBlank()) return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    fun setDownloadTreeUri(context: Context, uri: Uri?) {
        val appCtx = context.applicationContext
        if (uri == null) {
            prefs(appCtx).edit().remove(KEY_DOWNLOAD_TREE_URI).apply()
        } else {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                appCtx.contentResolver.takePersistableUriPermission(uri, flags)
            }
            prefs(appCtx).edit().putString(KEY_DOWNLOAD_TREE_URI, uri.toString()).apply()
        }
        _downloadDirVersion.value = _downloadDirVersion.value + 1
    }

    fun getDownloadRelativeDir(context: Context): String {
        val raw = prefs(context).getString(KEY_DOWNLOAD_RELATIVE_DIR, DEFAULT_DOWNLOAD_RELATIVE_DIR).orEmpty()
        return normalizeRelativeDir(raw)
    }

    fun setDownloadRelativeDir(context: Context, rawPath: String) {
        val normalized = normalizeRelativeDir(rawPath)
        prefs(context).edit()
            .putString(KEY_DOWNLOAD_RELATIVE_DIR, normalized)
            .remove(KEY_DOWNLOAD_TREE_URI)
            .apply()
        _downloadDirVersion.value = _downloadDirVersion.value + 1
    }

    fun resetDownloadDir(context: Context) {
        prefs(context).edit()
            .putString(KEY_DOWNLOAD_RELATIVE_DIR, DEFAULT_DOWNLOAD_RELATIVE_DIR)
            .remove(KEY_DOWNLOAD_TREE_URI)
            .apply()
        _downloadDirVersion.value = _downloadDirVersion.value + 1
    }

    fun isCustomDownloadDir(context: Context): Boolean {
        return getDownloadTreeUri(context) != null ||
            !getDownloadRelativeDir(context).equals(DEFAULT_DOWNLOAD_RELATIVE_DIR, ignoreCase = true)
    }

    fun getDownloadDirDisplayPath(context: Context): String {
        val treeUri = getDownloadTreeUri(context)
        if (treeUri != null) {
            return formatTreeUriDisplayPath(treeUri)
        }
        return "${getDownloadRelativeDir(context)}/"
    }

    fun resolveTreeUriToFile(uri: Uri): File? {
        if (!"com.android.externalstorage.documents".equals(uri.authority, ignoreCase = true)) {
            return null
        }
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        if (!docId.startsWith("primary:", ignoreCase = true)) return null
        val subPath = docId.substringAfter(':').trim('/')
        @Suppress("DEPRECATION")
        val root = Environment.getExternalStorageDirectory()
        return if (subPath.isBlank()) root else File(root, subPath)
    }

    fun getRelativeDirFile(context: Context): File {
        val rel = getDownloadRelativeDir(context)
        @Suppress("DEPRECATION")
        val root = Environment.getExternalStorageDirectory()
        return File(root, rel)
    }

    internal fun normalizeRelativeDir(raw: String): String {
        val cleaned = raw.trim()
            .replace('\\', '/')
            .removePrefix("/sdcard/")
            .removePrefix("/storage/emulated/0/")
            .trim('/')
        if (cleaned.isBlank()) return DEFAULT_DOWNLOAD_RELATIVE_DIR
        val segments = cleaned.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
        if (segments.isEmpty()) return DEFAULT_DOWNLOAD_RELATIVE_DIR
        val first = segments[0]
        val allowedRoots = listOf("Music", "Download", "Audiobooks", "Podcasts", "Recordings")
        val matchedRoot = allowedRoots.firstOrNull { it.equals(first, ignoreCase = true) }
        return if (matchedRoot != null) {
            (listOf(matchedRoot) + segments.drop(1)).joinToString("/")
        } else {
            (listOf("Music") + segments).joinToString("/")
        }
    }

    internal fun formatTreeUriDisplayPath(uri: Uri): String {
        val decoded = Uri.decode(uri.toString())
        val treePart = decoded.substringAfter("/tree/", "")
        if (treePart.isNotBlank()) {
            val clean = treePart.substringBefore("/document/")
            if (clean.startsWith("primary:", ignoreCase = true)) {
                val sub = clean.substringAfter(':').trim('/')
                return if (sub.isBlank()) "内部存储/" else "内部存储/$sub/"
            }
            if (clean.contains(':')) {
                val vol = clean.substringBefore(':')
                val sub = clean.substringAfter(':').trim('/')
                return if (sub.isBlank()) "存储 ($vol)/" else "存储 ($vol)/$sub/"
            }
            return "$clean/"
        }
        return uri.lastPathSegment?.trim('/')?.let { "$it/" } ?: "自定义目录"
    }
}
