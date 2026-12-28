package com.assistingmikey.assistant

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import kotlin.math.roundToInt

/** A compact, launcher-local media volume overlay. */
object VolumeBar {
    private var dialog: Dialog? = null
    private var bar: VolumeView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val hide = Runnable { dismiss() }

    fun show(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return

        val prefs = activity.getSharedPreferences("assistant_settings", Context.MODE_PRIVATE)
        val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val density = activity.resources.displayMetrics.density

        if (dialog == null) {
            val view = VolumeView(activity, audio, prefs)
            val overlay = Dialog(activity)
            overlay.requestWindowFeature(Window.FEATURE_NO_TITLE)
            overlay.setContentView(view)
            overlay.setCanceledOnTouchOutside(false)
            overlay.setOnDismissListener {
                handler.removeCallbacks(hide)
                if (dialog === overlay) {
                    dialog = null
                    bar = null
                }
            }

            overlay.show()
            overlay.window?.apply {
                setBackgroundDrawableResource(android.R.color.transparent)
                addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setGravity(
                    (if (prefs.getInt("volume_side", 0) == 0) Gravity.RIGHT else Gravity.LEFT) or
                        Gravity.CENTER_VERTICAL
                )
                val width = (prefs.getInt("volume_width", 44).coerceIn(28, 72) * density).roundToInt()
                setLayout(width, (220 * density).roundToInt())
                attributes = attributes.apply {
                    x = (12 * density).roundToInt()
                    y = 0
                }
            }
            dialog = overlay
            bar = view
        }

        bar?.invalidate()
        handler.removeCallbacks(hide)
        handler.postDelayed(hide, 2200)
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        val current = dialog
        dialog = null
        bar = null
        try {
            current?.dismiss()
        } catch (_: Exception) {
        }
    }

    private class VolumeView(
        context: Context,
        private val audio: AudioManager,
        private val prefs: android.content.SharedPreferences
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val colors = intArrayOf(
            0xFF7FD6E0.toInt(),
            0xFFB18CFF.toInt(),
            0xFFFF7FA8.toInt(),
            Color.WHITE
        )
        private val rect = RectF()
        private var dragging = false

        init {
            isClickable = true
            contentDescription = "Media volume. Drag to adjust."
        }

        private fun setFromY(y: Float) {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val fraction = (1f - y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
            val level = (fraction * max).roundToInt()
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val level = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()
            val radius = w / 2f
            rect.set(0f, 0f, w, h)

            val clip = Path().apply {
                addRoundRect(rect, radius, radius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clip)

            paint.style = Paint.Style.FILL
            paint.color = Color.argb(218, 13, 23, 34)
            canvas.drawRect(rect, paint)

            val colorIndex = prefs.getInt("volume_color", 0).coerceIn(0, colors.lastIndex)
            paint.color = colors[colorIndex]
            canvas.drawRect(0f, h * (1f - level), w, h, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (context.resources.displayMetrics.density).coerceAtLeast(1f)
            paint.color = Color.argb(145, 220, 245, 255)
            canvas.drawRoundRect(rect, radius, radius, paint)

            canvas.restore()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    setFromY(event.y)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) setFromY(event.y)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) setFromY(event.y)
                    dragging = false
                    performClick()
                    handler.removeCallbacks(hide)
                    handler.postDelayed(hide, 1800)
                    return true
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }
}
