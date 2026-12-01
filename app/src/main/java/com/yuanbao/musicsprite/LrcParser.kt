package com.yuanbao.musicsprite

import android.content.Context
import java.io.File

data class LrcLine(val timeMs: Long, val text: String)

class LrcDocument(val lines: List<LrcLine>) {
    /** 返回当前进度对应的歌词行；offsetMs 用于手动对齐 */
    fun lineAt(positionMs: Long, offsetMs: Long = 0L): String? {
        if (lines.isEmpty()) return null
        val p = positionMs + offsetMs
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= p) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        if (ans < 0) return null
        val text = lines[ans].text
        // 一句唱完后 2.5 秒淡出，避免停在那里不动
        return if (p - lines[ans].timeMs > 2500 && ans == lines.lastIndex) null else text
    }
}

object LrcParser {
    private val TAG = """\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]""".toRegex()
    private val OFFSET = """\[offset:\s*([+-]?\d+)\]""".toRegex()

    fun parse(text: String): LrcDocument {
        var offset = 0L
        OFFSET.find(text)?.let { offset = it.groupValues[1].toLongOrNull() ?: 0L }
        val out = ArrayList<LrcLine>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val matches = TAG.findAll(line).toList()
            if (matches.isEmpty()) continue
            val content = line.substring(matches.last().range.last + 1).trim()
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val frac = when (fracRaw.length) {
                    0 -> 0L
                    1 -> fracRaw.toLong() * 100L
                    2 -> fracRaw.toLong() * 10L
                    else -> fracRaw.take(3).toLong()
                }
                out.add(LrcLine(min * 60_000L + sec * 1000L + frac - offset, content))
            }
        }
        out.sortBy { it.timeMs }
        return LrcDocument(out)
    }

    /** 只读用户手动放置的本地 LRC；没有就返回 null（不再套示例词，避免假歌词） */
    fun loadLocal(context: Context, title: String, artist: String): LrcDocument? {
        if (title.isBlank()) return null
        val names = linkedSetOf(
            "${safe(title)}.lrc",
            "${safe(artist)} - ${safe(title)}.lrc",
            "${safe(title)} - ${safe(artist)}.lrc",
            "lyrics.lrc"
        )
        for (dir in localDirs(context)) {
            for (n in names) {
                val f = File(dir, n)
                if (f.isFile) {
                    val doc = runCatching { parse(f.readText(Charsets.UTF_8)) }.getOrNull()
                    if (doc != null && doc.lines.isNotEmpty()) return doc
                }
            }
        }
        return null
    }

    /** 在线歌词缓存目录（与手动放置目录分开，清缓存不会误删自己的文件） */
    fun cacheDir(context: Context): File =
        File(context.filesDir, "lrc_cache").apply { if (!exists()) mkdirs() }

    fun readCache(context: Context, key: String): LrcDocument? {
        val f = File(cacheDir(context), "${safe(key)}.lrc")
        if (!f.isFile) return null
        return runCatching { parse(f.readText(Charsets.UTF_8)).takeIf { it.lines.isNotEmpty() } }.getOrNull()
    }

    fun writeCache(context: Context, key: String, text: String): Boolean = runCatching {
        File(cacheDir(context), "${safe(key)}.lrc").writeText(text, Charsets.UTF_8)
        true
    }.getOrDefault(false)

    fun clearCache(context: Context): Int {
        val d = cacheDir(context)
        val n = d.listFiles()?.count { it.isFile && it.name.endsWith(".lrc") } ?: 0
        d.listFiles()?.forEach { runCatching { it.delete() } }
        return n
    }

    fun lrcDirectory(context: Context): String =
        (context.getExternalFilesDir("lrc") ?: File(context.filesDir, "lrc")).absolutePath

    private fun localDirs(context: Context): List<File> = listOfNotNull(
        context.getExternalFilesDir("lrc"),
        File(context.filesDir, "lrc")
    )

    private fun safe(s: String) = s.trim().replace(Regex("""[\\/:*?"<>|\r\n]"""), "_")
}
