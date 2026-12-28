package com.assistingmikey.assistant

import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView

object Polish {
    val accent = Color.parseColor("#7FD6E0")
    val subtext = Color.parseColor("#B8C4D0")

    fun background(root: View) {
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#17323A"), Color.parseColor("#0C171D"), Color.parseColor("#05080B"))
        )
    }

    fun roundIcon(icon: ImageView) {
        icon.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, v.width * 0.28f)
            }
        }
        icon.clipToOutline = true
    }
}
