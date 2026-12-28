package com.assistingmikey.assistant

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.media.AudioManager
import android.view.*
import android.view.animation.OvershootInterpolator
import kotlin.math.roundToInt

object VolumeBar {
    private var dialog: Dialog? = null
    private var panel: Panel? = null

    fun show(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (dialog == null) {
            val view = Panel(activity)
            val overlay = Dialog(activity)
            panel = view
            overlay.requestWindowFeature(Window.FEATURE_NO_TITLE)
            overlay.setContentView(view)
            overlay.setOnDismissListener {
                if (dialog === overlay) { dialog = null; panel = null }
                view.cleanup()
            }
            dialog = overlay
            overlay.show()
            overlay.window?.apply {
                setBackgroundDrawableResource(android.R.color.transparent)
                addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setGravity((if (view.right) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL)
                setLayout((view.col * 4).roundToInt(), (300 * view.dp).roundToInt())
            }
            view.translationX = (if (view.right) 1 else -1) * view.col
            view.animate().translationX(0f).setDuration(350).setInterpolator(OvershootInterpolator()).start()
        }
        panel?.keepOpen()
    }

    fun dismiss() {
        val current = dialog
        panel?.cleanup()
        dialog = null; panel = null
        try { current?.dismiss() } catch (_: Exception) {}
    }

    private class Panel(context: Context) : View(context) {
        private val prefs = context.getSharedPreferences("assistant_settings", Context.MODE_PRIVATE)
        private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val dp = resources.displayMetrics.density
        val right = prefs.getInt("volume_side", 0) == 0
        private val thick = prefs.getInt("volume_width", 44).coerceIn(28, 72) * dp
        val col = maxOf(thick + 16 * dp, 60 * dp)
        private val color = intArrayOf(0xFF7FD6E0.toInt(), 0xFFB18CFF.toInt(), 0xFFFF7FA8.toInt(), Color.WHITE)[prefs.getInt("volume_color", 0).coerceIn(0, 3)]
        private val streams = intArrayOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM)
        private val names = arrayOf("Media", "Ring", "Notify", "Alarm")
        private val shown = FloatArray(4) { i -> audio.getStreamVolume(streams[i]) / audio.getStreamMaxVolume(streams[i]).coerceAtLeast(1).toFloat() }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private var open = 0f
        private var expanded = false
        private var active = -1
        private var animator: ValueAnimator? = null
        private var hiding = false
        val hide = Runnable {
            hiding = true
            animate().translationX((if (right) 1 else -1) * col * 4).setDuration(220)
                .withEndAction { if (panel === this) VolumeBar.dismiss() }.start()
        }
        fun cleanup() {
            removeCallbacks(hide); animate().cancel(); animator?.cancel()
        }
        fun keepOpen() {
            if (hiding) { hiding = false; animate().cancel(); translationX = 0f }
            removeCallbacks(hide); postDelayed(hide, 3000); invalidate()
        }
        private fun panelWidth() = col * (1 + 3 * open.coerceIn(0f, 1f))
        private fun left(i: Int) = if (right) width - col * (i + 1) else col * i

        override fun onDraw(c: Canvas) {
            val w = panelWidth()
            val start = if (right) width - w else 0f
            c.save()
            c.clipRect(start, 0f, start + w, height.toFloat())
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(225, 16, 30, 38)
            c.drawRoundRect(start, 0f, start + w, height.toFloat(), 28 * dp, 28 * dp, paint)
            var moving = false
            for (i in 0..3) {
                val target = audio.getStreamVolume(streams[i]) / audio.getStreamMaxVolume(streams[i]).coerceAtLeast(1).toFloat()
                shown[i] += (target - shown[i]) * .2f
                if (kotlin.math.abs(target - shown[i]) > .005f) moving = true
                val mid = left(i) + col / 2
                val top = 36 * dp; val bottom = 236 * dp
                val pill = Path().apply { addRoundRect(mid - thick / 2, top, mid + thick / 2, bottom, thick / 2, thick / 2, Path.Direction.CW) }
                c.save(); c.clipPath(pill)
                paint.color = Color.argb(60, 255, 255, 255)
                c.drawRect(mid - thick / 2, top, mid + thick / 2, bottom, paint)
                paint.color = color
                c.drawRect(mid - thick / 2, bottom - (bottom - top) * shown[i], mid + thick / 2, bottom, paint)
                c.restore()
                paint.color = Color.WHITE; paint.textSize = 12 * dp
                c.drawText(names[i], mid, 24 * dp, paint)
                c.drawText("${(shown[i] * 100).roundToInt()}%", mid, 256 * dp, paint)
            }
            paint.textSize = 28 * dp
            c.drawText(if (expanded == right) "›" else "‹", left(0) + col / 2, 288 * dp, paint)
            c.restore()
            if (moving) postInvalidateOnAnimation()
        }
        private fun toggle() {
            expanded = !expanded
            animator?.cancel()
            animator = ValueAnimator.ofFloat(open, if (expanded) 1f else 0f).apply {
                duration = 350
                interpolator = OvershootInterpolator(.8f)
                addUpdateListener { open = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val down = e.actionMasked == MotionEvent.ACTION_DOWN
            if (down) {
                val inside = if (right) e.x >= width - panelWidth() else e.x <= panelWidth()
                if (!inside) { VolumeBar.dismiss(); return true }
                active = (0..3).firstOrNull { e.x >= left(it) && e.x < left(it) + col } ?: -1
                if (e.y > 262 * dp) { active = -1; toggle() }
            }
            if (active >= 0 && (down || e.actionMasked == MotionEvent.ACTION_MOVE)) {
                val stream = streams[active]
                val level = ((236 * dp - e.y) / (200 * dp)).coerceIn(0f, 1f) * audio.getStreamMaxVolume(stream)
                try { audio.setStreamVolume(stream, level.roundToInt(), 0) } catch (_: SecurityException) {}
            }
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) active = -1
            keepOpen()
            return true
        }
    }
}
