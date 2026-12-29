package com.assistingmikey.assistant

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.MotionEvent
import android.view.View
import android.widget.*

private val CYAN = Color.parseColor("#22E6FF")

class ShadeService : NotificationListenerService() {
    override fun onListenerConnected() { live = this }
    override fun onListenerDisconnected() { live = null }
    companion object { var live: ShadeService? = null }
}

private fun View.slab(c: Canvas, p: Paint, r: RectF, radius: Float, on: Boolean) {
    val d = resources.displayMetrics.density
    p.style = Paint.Style.FILL; p.shader = null
    p.color = Color.rgb(34, 44, 56)
    c.drawRoundRect(RectF(r.left, r.top + 4 * d, r.right, r.bottom + 4 * d), radius, radius, p)
    p.shader = LinearGradient(r.left, r.top, r.right, r.bottom,
        if (on) Color.rgb(20, 190, 215) else Color.rgb(26, 33, 44),
        if (on) Color.rgb(6, 80, 100) else Color.rgb(9, 12, 19), Shader.TileMode.CLAMP)
    if (on) p.setShadowLayer(9 * d, 0f, 0f, CYAN)
    c.drawRoundRect(r, radius, radius, p)
    p.clearShadowLayer(); p.shader = null
    p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d
    p.color = if (on) CYAN else Color.argb(80, 200, 235, 255)
    c.drawRoundRect(r, radius, radius, p)
}

private class Tile(context: Context, val name: String, var on: Boolean) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    override fun onDraw(c: Canvas) {
        val size = minOf(width - 20 * d, 72 * d)
        val box = RectF((width - size) / 2, 10 * d, (width + size) / 2, 10 * d + size)
        slab(c, p, box, 20 * d, on)

        c.save()
        c.translate(box.centerX() - 14 * d, box.centerY() - 14 * d)
        c.scale(28 * d / 24, 28 * d / 24)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f
        p.strokeCap = Paint.Cap.ROUND; p.color = Color.WHITE
        fun line(vararg v: Float) {
            val path = Path().apply { moveTo(v[0], v[1]) }
            for (i in 2 until v.size step 2) path.lineTo(v[i], v[i + 1])
            c.drawPath(path, p)
        }
        when (name) {
            "Wi-Fi" -> {
                for (r in listOf(5f, 9.5f, 14f)) c.drawArc(12 - r, 19 - r, 12 + r, 19 + r, 225f, 90f, false, p)
                c.drawPoint(12f, 19f, p)
            }
            "Data" -> { line(8f, 20f, 8f, 5f, 4f, 9f); line(16f, 4f, 16f, 19f, 20f, 15f) }
            "Sound" -> {
                line(3f, 9f, 7f, 9f, 12f, 4f, 12f, 20f, 7f, 15f, 3f, 15f, 3f, 9f)
                c.drawArc(8f, 7f, 18f, 17f, -50f, 100f, false, p)
                c.drawArc(6f, 3f, 22f, 21f, -50f, 100f, false, p)
            }
            "Bluetooth" -> line(6f, 7f, 18f, 17f, 12f, 22f, 12f, 2f, 18f, 7f, 6f, 17f)
            "Torch" -> {
                line(7f, 3f, 17f, 3f, 17f, 7f, 15f, 10f, 15f, 21f, 9f, 21f, 9f, 10f, 7f, 7f, 7f, 3f)
                c.drawPoint(12f, 13f, p)
            }
            "Location" -> {
                c.drawCircle(12f, 9f, 6.5f, p); c.drawCircle(12f, 9f, 2f, p)
                line(6.8f, 13f, 12f, 22f, 17.2f, 13f)
            }
        }
        c.restore()

        p.style = Paint.Style.FILL; p.textSize = 12 * d; p.textAlign = Paint.Align.CENTER
        p.color = if (on) CYAN else Color.rgb(190, 200, 212)
        c.drawText(name, width / 2f, box.bottom + 22 * d, p)
    }
}

private class Brightness(context: Context, var level: Float, val change: (Float) -> Unit) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

    override fun onDraw(c: Canvas) {
        val box = RectF(4 * d, 8 * d, width - 4 * d, height - 12 * d)
        slab(c, p, box, box.height() / 2, false)
        val y = box.centerY()
        val start = box.left + 52 * d
        val end = box.right - 28 * d
        val x = start + (end - start) * level
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 2 * d; p.color = Color.WHITE
        c.drawCircle(box.left + 28 * d, y, 5 * d, p)
        for (i in 0..7) {
            val a = i * Math.PI.toFloat() / 4
            val cos = kotlin.math.cos(a); val sin = kotlin.math.sin(a)
            c.drawLine(box.left + 28 * d + cos * 8 * d, y + sin * 8 * d,
                box.left + 28 * d + cos * 11 * d, y + sin * 11 * d, p)
        }
        p.strokeWidth = 5 * d; p.color = Color.rgb(45, 55, 68)
        c.drawLine(start, y, end, y, p)
        p.color = CYAN; p.setShadowLayer(8 * d, 0f, 0f, CYAN)
        c.drawLine(start, y, x, y, p)
        p.style = Paint.Style.FILL; c.drawCircle(x, y, 11 * d, p)
        p.clearShadowLayer()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        level = ((e.x - 56 * d) / (width - 88 * d)).coerceIn(0f, 1f)
        change(level); invalidate()
        return true
    }
}

object Shade {
    private var dialog: Dialog? = null
    private var torch = false

    fun dismiss() {
        try { dialog?.dismiss() } catch (_: Exception) {}
        dialog = null
    }

    fun show(a: Activity) {
        if (dialog?.isShowing == true) return
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val cr = a.contentResolver
        fun open(action: String) {
            dismiss()
            try { a.startActivity(Intent(action)) }
            catch (_: Exception) { a.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        val list = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(44), dp(16), dp(30))
        }
        fun add(v: View, h: Int = -2) =
            list.addView(v, LinearLayout.LayoutParams(-1, h).apply { bottomMargin = dp(12) })
        fun text(s: CharSequence, size: Float = 14f) = TextView(a).apply {
            text = s; textSize = size; setTextColor(Color.WHITE)
        }
        fun card(v: TextView) = v.apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(26, 33, 44), Color.rgb(9, 12, 19))).apply {
                cornerRadius = 22 * d
                setStroke(dp(1), Color.argb(80, 200, 235, 255))
            }
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        fun tile(name: String, on: Boolean, run: (Tile) -> Unit) = Tile(a, name, on).apply {
            setOnClickListener {
                animate().scaleX(.85f).scaleY(.85f).setDuration(80).withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(180).start()
                    run(this)
                }.start()
            }
        }
        fun row(vararg tiles: View) = add(LinearLayout(a).apply {
            tiles.forEach { addView(it, LinearLayout.LayoutParams(0, dp(114), 1f)) }
        })

        add(TextClock(a).apply {
            format12Hour = "h:mm"; format24Hour = "HH:mm"
            textSize = 46f; setTextColor(Color.WHITE)
        })
        row(tile("Wi-Fi", Settings.Global.getInt(cr, "wifi_on", 0) != 0) { open(Settings.ACTION_WIFI_SETTINGS) },
            tile("Data", false) { open(Settings.ACTION_DATA_ROAMING_SETTINGS) },
            tile("Sound", false) { dismiss(); VolumeBar.show(a) })
        row(tile("Bluetooth", Settings.Global.getInt(cr, "bluetooth_on", 0) != 0) {
                open(Settings.ACTION_BLUETOOTH_SETTINGS)
            },
            tile("Torch", torch) { t ->
                try {
                    val cm = a.getSystemService(CameraManager::class.java)
                    val id = cm.cameraIdList.first {
                        cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    }
                    cm.setTorchMode(id, !torch)
                    torch = !torch; t.on = torch; t.invalidate()
                } catch (_: Exception) {}
            },
            tile("Location", Settings.Secure.getInt(cr, "location_mode", 0) != 0) {
                open(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            })

        val now = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 120) / 255f
        add(Brightness(a, now.coerceIn(0f, 1f)) { level ->
            if (Settings.System.canWrite(a)) Settings.System.putInt(
                cr, Settings.System.SCREEN_BRIGHTNESS, (level * 255).toInt().coerceAtLeast(5))
            else {
                if (dialog != null) a.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + a.packageName)))
                dismiss()
            }
        }, dp(80))

        val service = ShadeService.live
        if (service == null) add(card(text("Allow notification access")).apply {
            setOnClickListener { open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
        }) else {
            val items = try { service.activeNotifications.toList() } catch (_: Exception) { emptyList() }
            add(text(if (items.isEmpty()) "No notifications" else "Notifications", 16f))
            items.sortedByDescending { it.postTime }.forEach { n ->
                val extras = n.notification.extras
                val title = extras.getCharSequence("android.title") ?: return@forEach
                val body = extras.getCharSequence("android.text") ?: ""
                add(card(text("$title\n$body")).apply {
                    setOnClickListener {
                        try { n.notification.contentIntent?.send(); dismiss() } catch (_: Exception) {}
                    }
                })
            }
            if (items.isNotEmpty()) add(card(text("Clear all")).apply {
                setTextColor(CYAN); gravity = android.view.Gravity.CENTER
                setOnClickListener { service.cancelAllNotifications(); dismiss() }
            })
        }
        add(text("Close").apply {
            setTextColor(CYAN); gravity = android.view.Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
            setOnClickListener { dismiss() }
        })

        dialog = Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar).apply {
            setContentView(ScrollView(a).apply {
                setBackgroundColor(Color.argb(242, 4, 7, 14)); addView(list)
            })
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            show()
            window?.setLayout(-1, -1)
        }
        for (i in 0 until list.childCount) {
            val v = list.getChildAt(i)
            v.alpha = 0f; v.translationY = -dp(50).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(i * 45L).setDuration(360)
                .setInterpolator(android.view.animation.OvershootInterpolator()).start()
        }
    }
}
