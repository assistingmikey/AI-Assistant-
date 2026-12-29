package com.assistingmikey.assistant

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class Space3D(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint()
    private val idle = .1f
    private var turn = 0f
    private var speed = idle
    private var lastX = 0f
    private var lastFrame = 0L
    private val random = java.util.Random(7)
    private val points = List(450) {
        val y = random.nextFloat() * 2 - 1
        val a = random.nextFloat() * 6.283f
        val r = sqrt(1 - y * y)
        val d = .25f + random.nextFloat() * .75f
        floatArrayOf(r * cos(a) * d, y * d, r * sin(a) * d)
    }

    fun swipe(e: MotionEvent) {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) lastX = e.rawX
        if (e.actionMasked == MotionEvent.ACTION_MOVE && width > 0) {
            val dx = (e.rawX - lastX) / width
            lastX = e.rawX
            turn -= dx * 3f
            speed = (speed - dx * 25f).coerceIn(-6f, 6f)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        glow.shader = RadialGradient(w / 2f, h * .5f, w * .45f + 1,
            Color.argb(70, 220, 235, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val now = android.os.SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(.05f)
        lastFrame = now
        turn += speed * dt
        val rest = if (speed < 0) -idle else idle
        speed = rest + (speed - rest) * exp(-1.5f * dt)

        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)
        for (p in points) {
            val x = p[0] * cos(turn) - p[2] * sin(turn)
            val z = p[0] * sin(turn) + p[2] * cos(turn)
            val k = 2.2f / (2.2f + z)
            paint.color = Color.argb((110 - z * 80).toInt().coerceIn(20, 200), 215, 232, 255)
            c.drawCircle(width / 2f + x * k * width * .55f, height * .5f + p[1] * k * width * .55f,
                k * k * resources.displayMetrics.density * 0.55f, paint)
        }
        postInvalidateOnAnimation()
    }
}
