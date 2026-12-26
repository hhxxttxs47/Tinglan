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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

object MusicDlPrefs {
    private const val KEY_BASE_URL = "musicdl_base_url"
    private const val KEY_USERNAME = "musicdl_username"
    private const val KEY_PASSWORD = "musicdl_password"
    private const val KEY_COOKIES_JSON = "musicdl_cookies_json"
    private const val KEY_SOURCES = "musicdl_sources"
    private const val KEY_SITES_JSON = "musicdl_sites_json"
    private const val KEY_ACTIVE_SITE_ID = "musicdl_active_site_id"
    private const val KEY_AUTO_FALLBACK = "musicdl_auto_fallback"
    private const val KEY_EMBED_META = "musicdl_embed_meta"
    private const val KEY_SAVE_LRC = "musicdl_save_lrc"
    private const val KEY_DOWNLOAD_QUALITY = "musicdl_download_quality"
    private const val KEY_ASK_QUALITY_ON_SAVE = "musicdl_ask_quality_on_save"
    private const val KEY_DOWNLOAD_TREE_URI = "musicdl_download_tree_uri"
    private const val KEY_DOWNLOAD_RELATIVE_DIR = "musicdl_download_relative_dir"

    const val DEFAULT_BASE_URL = ""
    const val DEFAULT_DOWNLOAD_RELATIVE_DIR = "Music/music-dl"
    const val DEFAULT_SOURCES = "netease,qq,kugou,kuwo,migu,bilibili,soda"

    private val siteLock = Any()

    private val _downloadDirVersion = MutableStateFlow(0)
    val downloadDirVersion: StateFlow<Int> = _downloadDirVersion.asStateFlow()

    private val _activeSiteVersion = MutableStateFlow(0)
    val activeSiteVersion: StateFlow<Int> = _activeSiteVersion.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    private fun readSitesLocked(p: SharedPreferences): MutableList<MusicDlSite> {
        val raw = p.getString(KEY_SITES_JSON, "").orEmpty()
        if (raw.isNotBlank()) {
            val parsed = runCatching {
                val arr = JSONArray(raw)
                val out = ArrayList<MusicDlSite>(arr.length())
                for (i in 0 until arr.length()) {
                    MusicDlSite.fromJson(arr.getJSONObject(i))?.let { out.add(it) }
                }
                out
            }.getOrNull()
            if (parsed != null) return parsed
        }
        // Auto-migrate legacy single-site prefs on first access
        val legacyUrl = p.getString(KEY_BASE_URL, DEFAULT_BASE_URL)?.trim().orEmpty()
        if (legacyUrl.isNotBlank()) {
            val migrated = MusicDlSite(
                id = "default_site",
                name = deriveSiteName(legacyUrl),
                baseUrl = legacyUrl,
                username = p.getString(KEY_USERNAME, "")?.trim().orEmpty(),
                password = p.getString(KEY_PASSWORD, "").orEmpty(),
                cookiesJson = p.getString(KEY_COOKIES_JSON, "").orEmpty(),
                sources = p.getString(KEY_SOURCES, DEFAULT_SOURCES)?.trim().orEmpty(),
            )
            val list = mutableListOf(migrated)
            writeSitesLocked(p, list, migrated.id)
            return list
        }
        return mutableListOf()
    }

    private fun writeSitesLocked(p: SharedPreferences, sites: List<MusicDlSite>, activeId: String) {
        val arr = JSONArray()
        sites.forEach { arr.put(it.toJson()) }
        val active = sites.firstOrNull { it.id == activeId } ?: sites.firstOrNull()
        val editor = p.edit()
            .putString(KEY_SITES_JSON, arr.toString())
            .putString(KEY_ACTIVE_SITE_ID, active?.id.orEmpty())
        // Mirror active site into legacy keys for compatibility
        if (active != null) {
            editor.putString(KEY_BASE_URL, active.baseUrl)
                .putString(KEY_USERNAME, active.username)
                .putString(KEY_PASSWORD, active.password)
                .putString(KEY_COOKIES_JSON, active.cookiesJson)
                .putString(KEY_SOURCES, active.sources.ifBlank { DEFAULT_SOURCES })
        } else {
            editor.putString(KEY_BASE_URL, "")
                .putString(KEY_USERNAME, "")
                .putString(KEY_PASSWORD, "")
                .remove(KEY_COOKIES_JSON)
        }
        editor.apply()
    }

    fun getSites(context: Context): List<MusicDlSite> = synchronized(siteLock) {
        readSitesLocked(prefs(context)).toList()
    }

    fun getActiveSiteId(context: Context): String = synchronized(siteLock) {
        val p = prefs(context)
        val sites = readSitesLocked(p)
        if (sites.isEmpty()) return ""
        val stored = p.getString(KEY_ACTIVE_SITE_ID, "").orEmpty()
        sites.firstOrNull { it.id == stored }?.id ?: sites.first().id
    }

    fun getActiveSite(context: Context): MusicDlSite? = synchronized(siteLock) {
        val p = prefs(context)
        val sites = readSitesLocked(p)
        if (sites.isEmpty()) return null
        val stored = p.getString(KEY_ACTIVE_SITE_ID, "").orEmpty()
        sites.firstOrNull { it.id == stored } ?: sites.first()
    }

    fun getActiveSiteDisplayName(context: Context): String =
        getActiveSite(context)?.displayName ?: "未配置站点"

    fun upsertSite(
        context: Context,
        site: MusicDlSite,
        makeActive: Boolean = true,
    ): MusicDlSite {
        val cleanUrl = site.baseUrl.trim()
        val finalId = site.id.trim().ifBlank { "site_${UUID.randomUUID().toString().take(8)}" }
        val cleanSite = site.copy(
            id = finalId,
            name = site.name.trim(),
            baseUrl = cleanUrl,
            username = site.username.trim(),
            sources = site.sources.trim(),
        )
        synchronized(siteLock) {
            val p = prefs(context)
            val sites = readSitesLocked(p)
            val idx = sites.indexOfFirst { it.id == finalId }
            if (idx >= 0) {
                sites[idx] = cleanSite
            } else {
                sites.add(cleanSite)
            }
            val currentActive = p.getString(KEY_ACTIVE_SITE_ID, "").orEmpty()
            val nextActive = if (makeActive || currentActive.isBlank()) finalId else currentActive
            writeSitesLocked(p, sites, nextActive)
        }
        MusicDlClient.clearRuntimeCaches()
        _activeSiteVersion.value = _activeSiteVersion.value + 1
        return cleanSite
    }

    fun setActiveSite(context: Context, siteId: String): Boolean {
        val changed = synchronized(siteLock) {
            val p = prefs(context)
            val sites = readSitesLocked(p)
            if (sites.none { it.id == siteId }) return@synchronized false
            writeSitesLocked(p, sites, siteId)
            true
        }
        if (changed) {
            MusicDlClient.clearRuntimeCaches()
            _activeSiteVersion.value = _activeSiteVersion.value + 1
        }
        return changed
    }

    fun deleteSite(context: Context, siteId: String) {
        synchronized(siteLock) {
            val p = prefs(context)
            val sites = readSitesLocked(p)
            val removed = sites.removeAll { it.id == siteId }
            if (!removed) return
            val currentActive = p.getString(KEY_ACTIVE_SITE_ID, "").orEmpty()
            val nextActive = if (currentActive == siteId) {
                sites.firstOrNull()?.id.orEmpty()
            } else {
                currentActive
            }
            writeSitesLocked(p, sites, nextActive)
        }
        MusicDlClient.clearRuntimeCaches()
        _activeSiteVersion.value = _activeSiteVersion.value + 1
    }

    private fun updateActiveSite(context: Context, transform: (MusicDlSite) -> MusicDlSite) {
        synchronized(siteLock) {
            val p = prefs(context)
            val sites = readSitesLocked(p)
            val storedId = p.getString(KEY_ACTIVE_SITE_ID, "").orEmpty()
            val idx = sites.indexOfFirst { it.id == storedId }.takeIf { it >= 0 }
                ?: if (sites.isNotEmpty()) 0 else -1
            if (idx >= 0) {
                val updated = transform(sites[idx])
                sites[idx] = updated
                writeSitesLocked(p, sites, updated.id)
            }
        }
    }

    fun getRawBaseUrl(context: Context): String =
        getActiveSite(context)?.baseUrl?.trim()
            ?: prefs(context).getString(KEY_BASE_URL, DEFAULT_BASE_URL)?.trim().orEmpty()

    fun isConfigured(context: Context): Boolean = getRawBaseUrl(context).isNotBlank()

    fun getNormalizedBaseUrl(context: Context): String = normalizeServerUrl(getRawBaseUrl(context))

    internal fun normalizeServerUrl(raw: String): String {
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

    internal fun deriveSiteName(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return "新站点"
        val afterScheme = trimmed.substringAfter("://", trimmed)
        val hostPort = afterScheme.substringBefore('/').trim()
        return hostPort.ifBlank { "Music-DL 站点" }
    }

    fun setBaseUrl(context: Context, value: String) {
        val trimmed = value.trim()
        synchronized(siteLock) {
            val p = prefs(context)
            val sites = readSitesLocked(p)
            val active = getActiveSite(context)
            if (active != null) {
                updateActiveSite(context) { it.copy(baseUrl = trimmed) }
            } else if (trimmed.isNotBlank()) {
                val created = MusicDlSite(
                    id = "site_${UUID.randomUUID().toString().take(8)}",
                    name = deriveSiteName(trimmed),
                    baseUrl = trimmed,
                    username = p.getString(KEY_USERNAME, "")?.trim().orEmpty(),
                    password = p.getString(KEY_PASSWORD, "").orEmpty(),
                    sources = p.getString(KEY_SOURCES, DEFAULT_SOURCES)?.trim().orEmpty(),
                )
                sites.add(created)
                writeSitesLocked(p, sites, created.id)
            } else {
                p.edit().putString(KEY_BASE_URL, "").apply()
            }
        }
        MusicDlClient.clearRuntimeCaches()
        _activeSiteVersion.value = _activeSiteVersion.value + 1
    }

    fun getUsername(context: Context): String =
        getActiveSite(context)?.username?.trim()
            ?: prefs(context).getString(KEY_USERNAME, "")?.trim().orEmpty()

    fun setUsername(context: Context, value: String) {
        val trimmed = value.trim()
        if (getActiveSite(context) != null) {
            updateActiveSite(context) { it.copy(username = trimmed) }
        } else {
            prefs(context).edit().putString(KEY_USERNAME, trimmed).apply()
        }
    }

    fun getPassword(context: Context): String =
        getActiveSite(context)?.password
            ?: prefs(context).getString(KEY_PASSWORD, "").orEmpty()

    fun setPassword(context: Context, value: String) {
        if (getActiveSite(context) != null) {
            updateActiveSite(context) { it.copy(password = value) }
        } else {
            prefs(context).edit().putString(KEY_PASSWORD, value).apply()
        }
    }

    fun getCookies(context: Context): Map<String, String> {
        val raw = getActiveSite(context)?.cookiesJson
            ?: prefs(context).getString(KEY_COOKIES_JSON, "").orEmpty()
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
        val serialized = obj.toString()
        if (getActiveSite(context) != null) {
            updateActiveSite(context) { it.copy(cookiesJson = serialized) }
        } else {
            prefs(context).edit().putString(KEY_COOKIES_JSON, serialized).apply()
        }
    }

    fun clearCookies(context: Context) {
        if (getActiveSite(context) != null) {
            updateActiveSite(context) { it.copy(cookiesJson = "") }
        } else {
            prefs(context).edit().remove(KEY_COOKIES_JSON).apply()
        }
    }

    fun getSources(context: Context): List<String> {
        val raw = getSourcesRaw(context)
        return raw.split(',', '，', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { DEFAULT_SOURCES.split(',') }
    }

    fun getSourcesRaw(context: Context): String {
        val siteSources = getActiveSite(context)?.sources?.trim().orEmpty()
        if (siteSources.isNotBlank()) return siteSources
        return prefs(context).getString(KEY_SOURCES, DEFAULT_SOURCES)?.trim().orEmpty()
            .ifBlank { DEFAULT_SOURCES }
    }

    fun setSourcesRaw(context: Context, value: String) {
        val trimmed = value.trim()
        if (getActiveSite(context) != null) {
            updateActiveSite(context) { it.copy(sources = trimmed) }
        } else {
            prefs(context).edit().putString(KEY_SOURCES, trimmed).apply()
        }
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
