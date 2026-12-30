package com.nova.assistant

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

enum class Mode { IDLE, LISTENING, PROCESSING, SPEAKING }

class OrbView(c: Context) : View(c) {
    var mode = Mode.IDLE
    var level = 0f
    var color = Color.CYAN
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var size = 0.5f

    override fun onDraw(canvas: Canvas) {
        val t = System.currentTimeMillis() / 1000.0
        val target = when (mode) {
            Mode.IDLE -> 0.5f
            Mode.LISTENING -> 0.8f + level * 0.3f
            Mode.PROCESSING -> 0.7f
            Mode.SPEAKING -> 0.85f + 0.1f * sin(t * 9).toFloat()
        }
        size += (target - size) * 0.15f
        val cx = width / 2f
        val cy = height / 2f
        val r = max(1f, min(cx, cy) * 0.75f * size)
        paint.shader = RadialGradient(cx, cy, r * 1.3f,
            intArrayOf(Color.WHITE, color, Color.TRANSPARENT), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 1.3f, paint)
        paint.shader = null
        paint.color = color
        val speed = if (mode == Mode.PROCESSING) 4.0 else 0.6
        for (i in 0 until 40) {
            val a = i * 0.157 + t * speed * (1 + i % 3 * 0.2)
            val d = r * (0.9 + 0.25 * sin(t * 2 + i))
            canvas.drawCircle(cx + (cos(a) * d).toFloat(), cy + (sin(a) * d).toFloat(), 3f + i % 4, paint)
        }
        postInvalidateOnAnimation()
    }
}
