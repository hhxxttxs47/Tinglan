package org.akanework.gramophone.musicdl

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import org.json.JSONObject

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

    const val DEFAULT_BASE_URL = ""
    private const val DEFAULT_SOURCES = "netease,qq,kugou,kuwo,migu,bilibili,soda"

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
}
