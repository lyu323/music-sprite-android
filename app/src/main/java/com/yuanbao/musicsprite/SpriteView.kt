package com.yuanbao.musicsprite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * 桌宠本体：透明悬浮窗里的自定义 View。
 * 立绘 PNG 序列帧 + 状态机 / 换装 / LRC 同步歌词 / Canvas 粒子特效 / 拖拽。
 */
class SpriteView(context: Context) : View(context), Choreographer.FrameCallback {

    interface Callback {
        fun moveBy(dx: Float, dy: Float)
        fun onDoubleTap()
    }

    var callback: Callback? = null

    private val den = resources.displayMetrics.density
    private val vw = (300 * den).toInt()
    private val vh = (400 * den).toInt()

    private val skins = SkinManager(context)
    private val particles = ParticleSystem(vw, vh)
    private val prefs = context.getSharedPreferences("sprite", Context.MODE_PRIVATE)

    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubbleRect = RectF()

    private var skinId = prefs.getInt(SkinManager.PREF_SKIN, 0)
    private var np = NowPlayingBus.current
    private var lyricDoc: LrcDocument? = null
    private var lyricKey = ""
    private var lyricSource = ""
    private var lyricReq = 0
    private var lastLine: String? = null

    private var lastFrameNs = 0L
    private var frameAcc = 0f
    private var frameIndex = 0
    private var state = "idle"
    private var happyUntil = 0L
    private var blinkUntil = 0L
    private var nextBlink = 0L
    private var lastBeat = 0L
    private var pulse = 0f
    private var running = true

    // 触摸
    private var downX = 0f; private var downY = 0f
    private var lastX = 0f; private var lastY = 0f
    private var moved = false
    private var lastTap = 0L

    init {
        textPaint.apply {
            color = Color.parseColor("#1F2A44")
            textSize = 14f * den
        }
        subPaint.apply {
            color = Color.parseColor("#7A87A8")
            textSize = 11f * den
        }
        boxPaint.color = Color.argb(232, 255, 255, 255)
        nextBlink = System.currentTimeMillis() + 3500
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(vw, vh)
    }

    // ---------- 帧循环 ----------
    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (lastFrameNs == 0L) lastFrameNs = frameTimeNanos
        val dt = ((frameTimeNanos - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastFrameNs = frameTimeNanos
        val now = System.currentTimeMillis()

        // 状态机
        state = when {
            now < happyUntil -> "happy"
            now < blinkUntil -> "blink"
            np.isPlaying -> "sing"
            else -> "idle"
        }
        if (now > nextBlink && state != "blink") {
            blinkUntil = now + 190
            nextBlink = now + 3500 + (0..2500).random()
        }

        val speed = if (state == "idle" || state == "blink") 0.18f else 0.11f
        frameAcc += dt
        if (frameAcc >= speed) {
            frameAcc = 0f
            frameIndex++
        }

        // 节拍脉冲：系统不向第三方开放全局 PCM，用播放进度 + 歌词切换驱动视觉律动
        if (np.isPlaying && now - lastBeat > 480) {
            lastBeat = now
            pulse = 0.5f
            particles.burst(
                vw * 0.5f + (-70..70).random() * den,
                vh * 0.62f,
                4,
                skins.skin(skinId).accent
            )
        }
        if (!np.isPlaying && (0..100).random() < 8) {
            particles.ambient(dt, skins.skin(skinId).accent)
        }
        particles.ambient(dt, Color.parseColor("#FFE07A"))
        pulse *= (1f - 3.2f * dt).coerceAtLeast(0f)
        particles.update(dt)

        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    // ---------- 播放器状态回调 ----------
    fun onNowPlaying(n: NowPlaying) {
        np = n
        val key = "${n.title}|${n.artist}"
        if (key != lyricKey) {
            lyricKey = key
            lyricDoc = null
            lastLine = null
            lyricSource = ""
            val req = ++lyricReq

            if (n.title.isNotBlank()) {
                burst(26)
                happyUntil = System.currentTimeMillis() + 900
                // 本地 LRC → 在线缓存 → LRCLIB 在线拉取，结果回主线程
                OnlineLyrics.resolve(context, n.title, n.artist) { doc, source ->
                    if (!running || req != lyricReq) return@resolve
                    lyricSource = source
                    if (doc != null) {
                        lyricDoc = doc
                        happyUntil = System.currentTimeMillis() + 700
                        pulse = 1f
                        burst(16)
                    }
                    invalidate()
                }
            }
        }
        val line = lyricDoc?.lineAt(n.positionMs)
        if (!line.isNullOrBlank() && line != lastLine) {
            lastLine = line
            if (n.isPlaying) {
                happyUntil = System.currentTimeMillis() + 650
                pulse = 1f
                burst(14)
            }
        }
    }

    /** 在线歌词开关变化 / 清缓存后，强制按当前歌曲重新解析 */
    fun refreshLyrics() {
        lyricKey = ""
        onNowPlaying(NowPlayingBus.current)
    }

    private fun burst(count: Int) {
        particles.burst(vw * 0.5f, vh * 0.55f, count, skins.skin(skinId).accent)
        particles.burst(vw * 0.5f, vh * 0.55f, count / 2, Color.parseColor("#FFE07A"))
    }

    // ---------- 绘制 ----------
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = skins.skin(skinId)
        val bmp = skins.frame(skinId, state, frameIndex)
        val targetW = 210f * den
        val scale = targetW / bmp.width
        val targetH = bmp.height * scale
        val left = (vw - targetW) / 2f
        val top = vh - targetH - 16f * den

        canvas.save()
        val k = 1f + 0.055f * pulse
        canvas.scale(k, k, vw / 2f, vh - targetH / 2f)
        canvas.drawBitmap(bmp, null, RectF(left, top, left + targetW, top + targetH), bmpPaint)
        canvas.restore()

        particles.draw(canvas)
        drawLyrics(canvas, s.accent)
    }

    private fun drawLyrics(canvas: Canvas, accent: Int) {
        val pad = 14f * den
        val left = 12f * den
        val right = vw - 12f * den
        val maxTextW = right - left - pad * 2

        val main = lastLine?.takeIf { it.isNotBlank() && np.isPlaying }
            ?: if (np.title.isBlank()) "♪ 等一首歌响起…"
            else "♪ ${np.title}"

        val sub = when {
            np.title.isBlank() -> "开启通知使用权后，自动跟随播放器"
            lyricDoc != null && lyricDoc!!.lines.isNotEmpty() ->
                listOfNotNull(lyricSource, np.artist.takeIf { it.isNotBlank() })
                    .joinToString(" · ")
            else -> (lyricSource.ifBlank { "正在找歌词…" }) + " · 也可手动放 LRC"
        }

        val lines = wrap(main, textPaint, maxTextW, 2)
        val subLines = wrap(sub, subPaint, maxTextW, 1)
        val lineH = 20f * den
        val subH = 16f * den
        val height = pad * 2 + lines.size * lineH + subLines.size * subH + 4f * den

        bubbleRect.set(left, 8f * den, right, 8f * den + height)
        boxPaint.color = Color.argb(236, 255, 255, 255)
        boxPaint.setShadowLayer(8f * den, 0f, 3f * den, Color.argb(60, 40, 60, 100))
        canvas.drawRoundRect(bubbleRect, 16f * den, 16f * den, boxPaint)
        boxPaint.clearShadowLayer()

        // 左侧小竖条用当前皮肤色
        boxPaint.color = accent
        canvas.drawRoundRect(
            RectF(left + 6f * den, bubbleRect.top + pad * 0.7f,
                left + 9f * den, bubbleRect.bottom - pad * 0.7f),
            2f * den, 2f * den, boxPaint
        )

        var y = bubbleRect.top + pad + 14f * den
        for (l in lines) {
            textPaint.color = Color.parseColor("#1F2A44")
            canvas.drawText(l, left + pad + 6f * den, y, textPaint)
            y += lineH
        }
        for (l in subLines) {
            canvas.drawText(l, left + pad + 6f * den, y, subPaint)
            y += subH
        }
    }

    private fun wrap(text: String, paint: Paint, maxW: Float, maxLines: Int): List<String> {
        val out = ArrayList<String>()
        var cur = ""
        var truncated = false
        for (ch in text) {
            val test = cur + ch
            if (paint.measureText(test) > maxW && cur.isNotEmpty()) {
                out.add(cur)
                cur = ch.toString()
                if (out.size >= maxLines) { truncated = true; break }
            } else cur = test
        }
        if (cur.isNotEmpty() && out.size < maxLines) out.add(cur)
        if (truncated || (out.size == maxLines && cur.isNotEmpty())) {
            out[maxLines - 1] = out[maxLines - 1].trimEnd() + "…"
        }
        return out
    }

    // ---------- 交互 ----------
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY
                lastX = e.rawX; lastY = e.rawY
                moved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - lastX
                val dy = e.rawY - lastY
                if (abs(e.rawX - downX) + abs(e.rawY - downY) > 8f) moved = true
                if (moved) callback?.moveBy(dx, dy)
                lastX = e.rawX; lastY = e.rawY
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    val now = System.currentTimeMillis()
                    if (now - lastTap < 320) {
                        callback?.onDoubleTap()
                        lastTap = 0L
                    } else {
                        lastTap = now
                        happyUntil = now + 900
                        pulse = 1f
                        burst(18)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    /** 双击换装：由 Service 调用 */
    fun nextSkin() {
        skinId = (skinId + 1) % SkinManager.SKINS.size
        prefs.edit().putInt(SkinManager.PREF_SKIN, skinId).apply()
        happyUntil = System.currentTimeMillis() + 1100
        pulse = 1f
        burst(36)
        invalidate()
    }

    fun setSkin(id: Int) {
        skinId = id.coerceIn(0, SkinManager.SKINS.lastIndex)
        prefs.edit().putInt(SkinManager.PREF_SKIN, skinId).apply()
        burst(20)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        particles.clear()
        skins.release()
        super.onDetachedFromWindow()
    }
}
