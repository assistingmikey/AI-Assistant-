package com.assistingmikey.assistant

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.widget.LinearLayout
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions

class DepthLayout(context: Context, uri: String?, dim: Int) : LinearLayout(context) {
    private var subject: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(Color.argb(dim.coerceIn(0, 255), 7, 13, 26), PorterDuff.Mode.SRC_ATOP)
    }

    init {
        orientation = VERTICAL
        setWillNotDraw(false)
        if (uri != null && uri == cachedUri) subject = cached
        else if (uri != null) try {
            fun open() = context.contentResolver.openInputStream(Uri.parse(uri))
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open()?.use { BitmapFactory.decodeStream(it, null, size) }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (maxOf(size.outWidth, size.outHeight) / inSampleSize > 2400) inSampleSize *= 2
            }
            val source = open()?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (source != null) {
                val client = SubjectSegmentation.getClient(
                    SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
                )
                client.process(InputImage.fromBitmap(source, 0)).addOnSuccessListener {
                    cached = it.foregroundBitmap; cachedUri = uri
                    subject = cached; invalidate()
                }.addOnCompleteListener { client.close() }
            }
        } catch (_: Exception) {}
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val image = subject ?: return
        val screen = rootView
        if (screen.width <= 0 || screen.height <= 0) return
        val at = IntArray(2); getLocationInWindow(at)
        val scale = maxOf(screen.width / image.width.toFloat(), screen.height / image.height.toFloat())
        val m = Matrix()
        m.postScale(scale, scale)
        m.postTranslate((screen.width - image.width * scale) / 2 - at[0],
            (screen.height - image.height * scale) / 2 - at[1])
        canvas.drawBitmap(image, m, paint)
    }

    companion object {
        private var cached: Bitmap? = null
        private var cachedUri: String? = null
    }
}
