package com.assistingmikey.assistant

import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.*

private val CYAN = Color.parseColor("#22E6FF")

private class Glow(val d: Float, val fill: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val r = RectF(bounds).apply { inset(3 * d, 3 * d) }
        p.style = Paint.Style.FILL; p.color = fill
        c.drawRoundRect(r, 22 * d, 22 * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = CYAN
        p.setShadowLayer(6 * d, 0f, 0f, CYAN)
        c.drawRoundRect(r, 22 * d, 22 * d, p)
        p.clearShadowLayer()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

object CyanSettings {
    fun apply(content: LinearLayout) {
        val context = content.context
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun glow(v: View, fill: Int = Color.argb(12, 255, 255, 255)) {
            v.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            v.background = Glow(d, fill)
            v.setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        val views = (0 until content.childCount).map { content.getChildAt(it) }
        content.removeAllViews()
        var card: LinearLayout? = null
        var section = ""
        var field = 0
        for (v in views) {
            val text = (v as? TextView)?.text?.toString() ?: ""
            val title = text.uppercase()
            if (title in listOf("YOUR IDENTITY", "ASSISTANT", "AI CONNECTION", "VOICE")) {
                section = title; field = 0
                (v as TextView).setTextColor(CYAN)
                v.setShadowLayer(8 * d, 0f, 0f, CYAN)
                content.addView(v)
                card = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                glow(card)
                content.addView(card, LinearLayout.LayoutParams(-1, -2))
                continue
            }
            val isButton = v is TextView && v !is EditText && v !is Switch && v.isClickable
            if (isButton || text.startsWith("API keys")) {
                card = null
                if (isButton) {
                    glow(v, if (text.startsWith("Save")) Color.argb(90, 34, 230, 255) else Color.TRANSPARENT)
                    (v as TextView).gravity = Gravity.CENTER
                }
                content.addView(v, LinearLayout.LayoutParams(-1, -2))
                continue
            }
            val box = card ?: content
            if (v is Switch) {
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                v.thumbTintList = ColorStateList(states, intArrayOf(CYAN, Color.LTGRAY))
                v.trackTintList = ColorStateList(states, intArrayOf(Color.argb(110, 34, 230, 255), Color.DKGRAY))
            }
            if (v is EditText || v is Spinner) {
                val names = when (section) {
                    "YOUR IDENTITY" -> listOf("Your name", "Call me")
                    "ASSISTANT" -> listOf("Assistant")
                    "AI CONNECTION" -> listOf("Provider", "API key", "Groq model", "Gemini model")
                    else -> emptyList()
                }
                if (v is EditText) {
                    v.background = null
                    v.gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    v.setSingleLine()
                    v.setPadding(0, dp(12), 0, dp(12))
                    if (v.hint?.startsWith("API key") == true) v.hint = "Not set"
                }
                val fieldName = names.getOrElse(field) { "" }
                box.addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(TextView(context).apply {
                        this.text = fieldName
                        textSize = 14f; setTextColor(Color.WHITE)
                    })
                    addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
                }, LinearLayout.LayoutParams(-1, -2))
                field++
                continue
            }
            box.addView(v, LinearLayout.LayoutParams(-1, -2))
        }
    }
}
