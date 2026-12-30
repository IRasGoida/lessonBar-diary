package com.example.widgetandroid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

class ZoomableImageView(context: Context) : ImageView(context) {

    private val matrixValues = Matrix()
    private val m = FloatArray(9)

    private var minScale = 1f
    private var maxScale = 5f
    private var lastX = 0f
    private var lastY = 0f
    private var isDragging = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val current = getCurrentScale()
                val target = (current * detector.scaleFactor).coerceIn(minScale, maxScale)
                val factor = target / current
                matrixValues.postScale(factor, factor, detector.focusX, detector.focusY)
                fixTranslation()
                imageMatrix = matrixValues
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val current = getCurrentScale()
                val target = if (current > minScale * 1.3f) minScale else minScale * 2.6f
                val factor = target / current
                matrixValues.postScale(factor, factor, e.x, e.y)
                fixTranslation()
                imageMatrix = matrixValues
                return true
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageBitmap(bm: Bitmap?) {
        super.setImageBitmap(bm)
        post { fitToScreen() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitToScreen()
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                isDragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging && event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    matrixValues.postTranslate(dx, dy)
                    fixTranslation()
                    imageMatrix = matrixValues
                    lastX = event.x
                    lastY = event.y
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                performClick()
            }
        }
        return true
    }

    private fun fitToScreen() {
        val d = drawable ?: return
        val vw = width.toFloat()
        val vh = height.toFloat()
        val dw = d.intrinsicWidth.toFloat()
        val dh = d.intrinsicHeight.toFloat()
        if (vw <= 0f || vh <= 0f || dw <= 0f || dh <= 0f) return

        val scale = minOf(vw / dw, vh / dh)
        minScale = scale
        maxScale = scale * 5f

        matrixValues.reset()
        matrixValues.postScale(scale, scale)
        matrixValues.postTranslate((vw - dw * scale) / 2f, (vh - dh * scale) / 2f)
        imageMatrix = matrixValues
    }

    private fun getCurrentScale(): Float {
        matrixValues.getValues(m)
        return m[Matrix.MSCALE_X]
    }

    private fun fixTranslation() {
        val d = drawable ?: return
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0f || vh <= 0f) return

        matrixValues.getValues(m)
        val scaleX = m[Matrix.MSCALE_X]
        val scaleY = m[Matrix.MSCALE_Y]
        val transX = m[Matrix.MTRANS_X]
        val transY = m[Matrix.MTRANS_Y]

        val contentW = d.intrinsicWidth * scaleX
        val contentH = d.intrinsicHeight * scaleY

        val fixX = if (contentW <= vw) {
            (vw - contentW) / 2f - transX
        } else {
            when {
                transX > 0f -> -transX
                transX + contentW < vw -> vw - (transX + contentW)
                else -> 0f
            }
        }

        val fixY = if (contentH <= vh) {
            (vh - contentH) / 2f - transY
        } else {
            when {
                transY > 0f -> -transY
                transY + contentH < vh -> vh - (transY + contentH)
                else -> 0f
            }
        }

        if (fixX != 0f || fixY != 0f) {
            matrixValues.postTranslate(fixX, fixY)
        }
    }
}