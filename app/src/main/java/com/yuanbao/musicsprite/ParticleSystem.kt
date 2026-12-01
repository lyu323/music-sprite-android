package com.yuanbao.musicsprite

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** 轻量粒子引擎：音符 / 四角星 / 光点 + 拖尾，纯 Canvas 绘制，无 OpenGL 依赖 */
class ParticleSystem(private val w: Int, private val h: Int) {

    private class P(
        var x: Float, var y: Float, var px: Float, var py: Float,
        var vx: Float, var vy: Float, var life: Float, var maxLife: Float,
        var size: Float, var color: Int, var kind: Int, var rot: Float, var spin: Float
    )

    private val parts = ArrayList<P>(200)
    private val rnd = Random(System.nanoTime())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPath = Path()
    private val notePath = Path()

    fun burst(cx: Float, cy: Float, count: Int, color: Int) {
        repeat(count) {
            if (parts.size >= 220) return@repeat
            val a = rnd.nextFloat() * 2f * PI.toFloat()
            val speed = 50f + rnd.nextFloat() * 240f
            val life = 0.65f + rnd.nextFloat() * 1.15f
            parts.add(
                P(
                    cx, cy, cx, cy,
                    cos(a) * speed, sin(a) * speed - 70f,
                    life, life,
                    4f + rnd.nextFloat() * 8f,
                    color,
                    rnd.nextInt(3),
                    rnd.nextFloat() * 360f,
                    (rnd.nextFloat() - 0.5f) * 420f
                )
            )
        }
    }

    /** 持续飘落的氛围粒子 */
    fun ambient(dt: Float, color: Int) {
        if (rnd.nextFloat() > dt * 6f) return
        if (parts.size >= 220) return
        val x = rnd.nextFloat() * w
        parts.add(
            P(x, -20f, x, -20f,
                (rnd.nextFloat() - 0.5f) * 30f, 18f + rnd.nextFloat() * 26f,
                3.2f, 3.2f, 2f + rnd.nextFloat() * 3f,
                color, 0, 0f, 20f)
        )
    }

    fun update(dt: Float) {
        val it = parts.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.px = p.x; p.py = p.y
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vy += 260f * dt
            p.vx *= (1f - 0.8f * dt).coerceAtLeast(0f)
            p.rot += p.spin * dt
            p.life -= dt
            if (p.life <= 0f || p.y > h + 60f) it.remove()
        }
    }

    fun draw(canvas: Canvas) {
        for (p in parts) {
            val t = (p.life / p.maxLife).coerceIn(0f, 1f)
            val r = Color.red(p.color); val g = Color.green(p.color); val b = Color.blue(p.color)

            // 拖尾
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = p.size * 0.45f * t
            paint.color = Color.argb((60 * t).toInt(), r, g, b)
            canvas.drawLine(p.px, p.py, p.x, p.y, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.argb((225 * t).toInt(), r, g, b)
            canvas.save()
            canvas.translate(p.x, p.y)
            canvas.rotate(p.rot)
            when (p.kind) {
                0 -> canvas.drawCircle(0f, 0f, p.size * t, paint)
                1 -> {
                    starPath.rewind()
                    val s = p.size * 1.7f * t
                    for (i in 0 until 8) {
                        val ang = -PI.toFloat() / 2 + i * PI.toFloat() / 4
                        val rad = if (i % 2 == 0) s else s * 0.36f
                        val xx = cos(ang) * rad; val yy = sin(ang) * rad
                        if (i == 0) starPath.moveTo(xx, yy) else starPath.lineTo(xx, yy)
                    }
                    starPath.close()
                    canvas.drawPath(starPath, paint)
                }
                else -> {
                    notePath.rewind()
                    val s = p.size * t
                    notePath.addOval(-s, -s * 0.4f, s * 0.2f, s * 0.4f, Path.Direction.CW)
                    notePath.addRect(s * 0.1f, -s * 2f, s * 0.35f, -s * 0.2f, Path.Direction.CW)
                    canvas.drawPath(notePath, paint)
                }
            }
            canvas.restore()
        }
        paint.style = Paint.Style.FILL
    }

    fun clear() = parts.clear()
}
