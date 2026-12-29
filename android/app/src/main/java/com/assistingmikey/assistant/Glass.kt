package com.assistingmikey.assistant

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.TextView

object Glass {
    private fun View.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    fun card(v: View, radius: Int = 24, pad: Int = 14) {
        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.argb(60, 255, 255, 255), Color.argb(22, 255, 255, 255))
        ).apply {
            cornerRadius = v.dp(radius).toFloat()
            setStroke(v.dp(1), Color.argb(50, 255, 255, 255))
        }
        v.background = RippleDrawable(
            ColorStateList.valueOf(Color.argb(50, 255, 255, 255)), bg, null
        )
        v.setPadding(v.dp(pad), v.dp(pad), v.dp(pad), v.dp(pad))
        v.clipToOutline = true
    }

    fun clock(t: TextView) {
        t.typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
        t.textSize = 128f
        t.textScaleX = 0.75f
        t.setTextColor(Color.argb(170, 255, 255, 255))
        t.includeFontPadding = false
    }
}
