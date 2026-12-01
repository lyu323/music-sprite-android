package com.yuanbao.musicsprite

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.Executors

/** Kotlin 不支持嵌套 typealias，必须放在顶层 */
typealias LyricsResult = (LrcDocument?, String) -> Unit

/**
 * 在线歌词：双源自动切换
 *   A. LRCLIB       https://lrclib.net      国际曲库、标准 syncedLyrics
 *   B. 网易云公开接口 https://music.163.com  中文曲命中率高、国内直连快
 *
 * 解析优先级：本地 LRC > 在线缓存 > 源A/源B（按设置的优先顺序互补） > 歌名兜底
 * 全部为系统 API（HttpURLConnection + org.json），零第三方依赖、不引入协程。
 *
 * 隐私：开启在线会把「歌名 + 歌手」发送给上述两个服务用于检索；设置页有明文提示。
 */
object OnlineLyrics {

    private const val PREF = "lyrics"
    private const val KEY_ENABLED = "online_enabled"
    private const val KEY_PREFERRED = "preferred_source"
    private const val UA = "MusicSprite/1.0 (Android desktop pet; lyrics sync)"
    private const val UA_NETEASE = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 MusicSprite"
    private const val TIMEOUT = 8000

    const val SRC_LRCLIB = 0
    const val SRC_NETEASE = 1

    /** 回调：(解析好的歌词 / null, 来源描述) —— 一定在主线程 */
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "online-lyrics").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())
    private val inflight = Collections.synchronizedSet(HashSet<String>())
    private val failed = Collections.synchronizedSet(HashSet<String>())

    fun isEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, on).apply()
        if (on) failed.clear()
    }

    fun preferred(ctx: Context): Int =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_PREFERRED, SRC_LRCLIB)

    fun setPreferred(ctx: Context, src: Int) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putInt(KEY_PREFERRED, src).apply()
        failed.clear()
    }

    fun preferredName(ctx: Context): String =
        if (preferred(ctx) == SRC_NETEASE) "网易云优先" else "LRCLIB 优先"

    fun cacheCount(ctx: Context): Int =
        LrcParser.cacheDir(ctx).listFiles()?.count { it.isFile && it.name.endsWith(".lrc") } ?: 0

    fun clearCache(ctx: Context): Int {
        failed.clear()
        return LrcParser.clearCache(ctx)
    }

    fun cachePath(ctx: Context): String = LrcParser.cacheDir(ctx).absolutePath

    /**
     * 解析歌词。可能回调两次：先给「正在搜索」占位，联网结束后再给最终结果。
     * 切歌时通过 req 序号丢弃过期回调，避免串词。
     */
    fun resolve(ctx: Context, title: String, artist: String, onResult: LyricsResult) {
        if (title.isBlank()) {
            main.post { onResult(null, "等待播放") }
            return
        }
        val key = "${artist.trim()} - ${title.trim()}"

        // 1. 手动放置的本地 LRC（最高优先级，不受在线开关影响）
        LrcParser.loadLocal(ctx, title, artist)?.let {
            main.post { onResult(it, "本地 LRC") }
            return
        }

        // 2. 本机缓存，离线可用
        LrcParser.readCache(ctx, key)?.let {
            main.post { onResult(it, "在线缓存") }
            return
        }

        if (!isEnabled(ctx)) {
            main.post { onResult(null, "在线歌词已关闭") }
            return
        }
        if (failed.contains(key) || !inflight.add(key)) {
            main.post { onResult(null, "在线未收录 / 请求中") }
            return
        }

        main.post { onResult(null, "正在双源搜索歌词…") }
        val pref = preferred(ctx)
        executor.execute {
            var doc: LrcDocument? = null
            var source = "双源均未收录"
            try {
                val first = if (pref == SRC_NETEASE) SRC_NETEASE else SRC_LRCLIB
                val second = if (first == SRC_LRCLIB) SRC_NETEASE else SRC_LRCLIB
                var hit = fetch(first, title, artist)
                if (hit == null) hit = fetch(second, title, artist)
                if (hit != null) {
                    val parsed = LrcParser.parse(hit.first)
                    if (parsed.lines.isNotEmpty()) {
                        LrcParser.writeCache(ctx, key, hit.first)
                        doc = parsed
                        source = hit.second
                    }
                }
            } catch (_: Exception) {
                source = "网络不可用 · 可手动放 LRC"
            } finally {
                inflight.remove(key)
                if (doc == null) failed.add(key)
            }
            val d = doc
            val s = source
            main.post { onResult(d, s) }
        }
    }

    /** 返回 (带时间轴的 LRC 文本, 来源名) */
    private fun fetch(src: Int, title: String, artist: String): Pair<String, String>? =
        when (src) {
            SRC_NETEASE -> fetchNetease(title, artist)?.let { it to "网易云 · 逐句同步" }
            else -> fetchLrclib(title, artist)?.let { it to "LRCLIB · 逐句同步" }
        }

    // ---------- 源 A：LRCLIB ----------
    private fun fetchLrclib(title: String, artist: String): String? {
        val exact = getJson(
            "https://lrclib.net/api/get?track_name=${enc(title)}&artist_name=${enc(artist)}"
        )
        if (exact != null) {
            val s = exact.optString("syncedLyrics", "").takeIf { it.contains("[") }
            if (!s.isNullOrBlank()) return s
        }
        var arr = getArray(
            "https://lrclib.net/api/search?track_name=${enc(title)}&artist_name=${enc(artist)}"
        )
        if (arr == null || arr.length() == 0) {
            arr = getArray("https://lrclib.net/api/search?track_name=${enc(title)}")
        }
        if (arr != null) {
            for (i in 0 until arr.length().coerceAtMost(8)) {
                val obj = arr.optJSONObject(i) ?: continue
                val s = obj.optString("syncedLyrics", "").takeIf { it.contains("[") }
                if (!s.isNullOrBlank()) return s
            }
        }
        return null
    }

    // ---------- 源 B：网易云公开接口 ----------
    private fun fetchNetease(title: String, artist: String): String? {
        val kw = if (artist.isBlank()) title else "$artist $title"
        val body = "s=${enc(kw)}&type=1&offset=0&limit=8"
        val search = postJson(
            "https://music.163.com/api/search/get",
            body,
            mapOf(
                "Referer" to "https://music.163.com",
                "User-Agent" to UA_NETEASE,
                "Content-Type" to "application/x-www-form-urlencoded",
                "Cookie" to "appver=2.0.2; os=android"
            )
        ) ?: return null

        val songs = search.optJSONObject("result")?.optJSONArray("songs") ?: return null
        val ids = ArrayList<Long>()
        for (i in 0 until songs.length().coerceAtMost(6)) {
            val id = songs.optJSONObject(i)?.optLong("id") ?: 0L
            if (id > 0L) ids.add(id)
        }
        for (id in ids) {
            val j = getJson(
                "https://music.163.com/api/song/lyric?id=$id&lv=1&kv=1&tv=-1",
                mapOf("Referer" to "https://music.163.com", "User-Agent" to UA_NETEASE)
            ) ?: continue
            val lrc = j.optJSONObject("lrc")?.optString("lyric", "").orEmpty()
            // 只接受带时间轴的词，纯文本不假装能逐句同步
            if (lrc.isNotBlank() && lrc.contains("[")) return lrc
        }
        return null
    }

    // ---------- HTTP ----------
    private fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject? {
        val body = http(url, "GET", null, headers) ?: return null
        return runCatching { JSONObject(body) }.getOrNull()
    }

    private fun getArray(url: String): JSONArray? {
        val body = http(url, "GET", null, emptyMap()) ?: return null
        return runCatching { JSONArray(body) }.getOrNull()
    }

    private fun postJson(url: String, body: String, headers: Map<String, String>): JSONObject? {
        val res = http(url, "POST", body, headers) ?: return null
        return runCatching { JSONObject(res) }.getOrNull()
    }

    private fun http(
        urlStr: String,
        method: String,
        body: String?,
        headers: Map<String, String>
    ): String? {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT
                readTimeout = TIMEOUT
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json, */*")
                for ((k, v) in headers) setRequestProperty(k, v)
                if (body != null) {
                    doOutput = true
                    OutputStreamWriter(outputStream, Charsets.UTF_8).use {
                        it.write(body)
                        it.flush()
                    }
                }
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            return null
        } finally {
            conn?.disconnect()
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s.trim(), "UTF-8")
}
