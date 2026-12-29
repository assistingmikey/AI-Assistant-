package com.assistingmikey.assistant

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.media.AudioManager
import android.view.*
import android.view.animation.DecelerateInterpolator
import kotlin.math.roundToInt

object VolumeBar {
    private var dialog: Dialog? = null
    private var panel: Panel? = null

    fun show(activity: Activity) {
        if (dialog == null) {
            val view = Panel(activity)
            panel = view
            dialog = Dialog(activity).apply {
                requestWindowFeature(Window.FEATURE_NO_TITLE)
                setContentView(view)
                window?.apply {
                    setBackgroundDrawableResource(android.R.color.transparent)
                    decorView.setPadding(0, 0, 0, 0)
                    addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                    clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                    setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
                }
                show()
                window?.setLayout((228 * view.d).toInt(), (286 * view.d).toInt())
            }
            view.translationX = 70 * view.d
            view.animate().translationX(0f).setDuration(240).start()
        }
        panel?.keepOpen()
    }

    fun dismiss() {
        panel?.removeCallbacks(panel?.hide)
        try { dialog?.dismiss() } catch (_: Exception) {}
        dialog = null; panel = null
    }

    private class Panel(context: Context) : View(context) {
        private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val d = resources.displayMetrics.density
        private val cyan = Color.parseColor("#22E6FF")
        private val streams = intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING,
            AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM)
        private val names = arrayOf("Media", "Ring", "Notify", "Alarm")
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private var open = 0f
        private var expanded = false
        private var active = -1
        val hide = Runnable { VolumeBar.dismiss() }

        init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

        fun keepOpen() {
            removeCallbacks(hide); postDelayed(hide, 3000); invalidate()
        }

        private fun left(i: Int) = 170f - 52f * i

        private fun glass(c: Canvas, r: RectF) {
            p.style = Paint.Style.FILL; p.color = Color.argb(22, 255, 255, 255)
            c.drawRoundRect(r, r.width() / 2, r.width() / 2, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = Color.argb(60, 255, 255, 255)
            c.drawRoundRect(r, r.width() / 2, r.width() / 2, p)
        }

        private fun edge(c: Canvas, r: RectF, glow: Float, alpha: Int) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f
            p.color = cyan; p.alpha = alpha
            p.setShadowLayer(glow * d, 0f, 0f, Color.argb(alpha, 34, 230, 255))
            c.drawRoundRect(r, r.width() / 2, r.width() / 2, p)
            p.clearShadowLayer()
        }

        private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, alpha: Int) {
            p.style = Paint.Style.FILL; p.textSize = size
            p.color = Color.argb(alpha, 255, 255, 255)
            p.setShadowLayer(3 * d, 0f, 0f, Color.argb(alpha, 0, 0, 0))
            c.drawText(s, x, y, p)
            p.clearShadowLayer()
        }

        override fun onDraw(c: Canvas) {
            c.save(); c.scale(d, d)
            for (i in 3 downTo 0) {
                val a = if (i == 0) 1f else open.coerceIn(0f, 1f)
                if (a < .02f) continue
                val alpha = (255 * a).toInt()
                val x = left(0) + (left(i) - left(0)) * a
                val level = audio.getStreamVolume(streams[i]) / audio.getStreamMaxVolume(streams[i]).coerceAtLeast(1).toFloat()
                glass(c, RectF(x, 14f, x + 46, 220f))
                val fill = RectF(x + 4, 216f - (46 + 152 * level), x + 42, 216f)
                p.style = Paint.Style.FILL; p.color = Color.argb((18 * a).toInt(), 255, 255, 255)
                c.drawRoundRect(fill, 19f, 19f, p)
                edge(c, fill, if (active == i) 9f else 5f, alpha)
                label(c, "${(level * 100).roundToInt()}", x + 23, 190f, 13f, alpha)
                label(c, names[i], x + 23, 205f, 10f, alpha)
            }
            val button = RectF(170f, 231f, 216f, 277f)
            glass(c, button)
            edge(c, button, if (expanded) 9f else 4.5f, 255)
            val t = if (expanded) -4f else 4f
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = Color.WHITE
            c.drawLine(193 + t, 247f, 193 - t, 254f, p)
            c.drawLine(193 - t, 254f, 193 + t, 261f, p)
            c.restore()
        }

        private fun toggle() {
            expanded = !expanded
            ValueAnimator.ofFloat(open, if (expanded) 1f else 0f).apply {
                duration = 280
                interpolator = DecelerateInterpolator()
                addUpdateListener { open = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val x = e.x / d
            val y = e.y / d
            val down = e.actionMasked == MotionEvent.ACTION_DOWN
            if (down) {
                active = -1
                if (x >= 165 && y >= 226) toggle()
                else {
                    active = (0..3).firstOrNull {
                        (it == 0 || expanded) && x >= left(it) - 3 && x < left(it) + 49 && y in 14f..220f
                    } ?: -1
                    if (active < 0) { VolumeBar.dismiss(); return true }
                }
            }
            if (active >= 0 && (down || e.actionMasked == MotionEvent.ACTION_MOVE)) {
                val s = streams[active]
                val level = ((170 - y) / 152).coerceIn(0f, 1f)
                try { audio.setStreamVolume(s, (level * audio.getStreamMaxVolume(s)).roundToInt(), 0) }
                catch (_: SecurityException) {}
            }
            if (e.actionMasked == MotionEvent.ACTION_UP) active = -1
            keepOpen()
            return true
        }
    }
}
