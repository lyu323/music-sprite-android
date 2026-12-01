package com.yuanbao.musicsprite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * 立绘序列帧仓库。
 * 约定：assets/skins/skin{N}/{state}_{index}.png
 * 换自己的立绘：保持文件名覆盖，或改 FRAMES 与 skinCount。
 */
class SkinManager(private val ctx: Context) {

    data class Skin(val id: Int, val name: String, val accent: Int)

    companion object {
        val FRAMES = mapOf("idle" to 4, "blink" to 2, "sing" to 4, "happy" to 4)
        val SKINS = listOf(
            Skin(0, "星海蓝", Color.parseColor("#7EC8FF")),
            Skin(1, "樱粉", Color.parseColor("#FF7AA2")),
            Skin(2, "夜曜紫", Color.parseColor("#B79BFF"))
        )
        const val PREF_SKIN = "skin_id"
    }

    private val cache = HashMap<String, Bitmap>()

    fun skin(id: Int): Skin = SKINS[id.coerceIn(0, SKINS.lastIndex)]

    fun frameCount(state: String) = FRAMES[state] ?: 4

    fun frame(skinId: Int, state: String, index: Int): Bitmap {
        val n = frameCount(state)
        val i = ((index % n) + n) % n
        val key = "$skinId/$state/$i"
        return cache.getOrPut(key) {
            val path = "skins/skin${skinId.coerceIn(0, SKINS.lastIndex)}/${state}_$i.png"
            runCatching { BitmapFactory.decodeStream(ctx.assets.open(path)) }
                .getOrNull()
                ?.takeIf { it.width > 0 }
                ?: fallback()
        }
    }

    fun release() {
        cache.values.forEach { if (!it.isRecycled) it.recycle() }
        cache.clear()
    }

    private fun fallback(): Bitmap {
        val b = Bitmap.createBitmap(256, 320, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9DB8FF") }
        c.drawCircle(128f, 150f, 90f, p)
        return b
    }
}
