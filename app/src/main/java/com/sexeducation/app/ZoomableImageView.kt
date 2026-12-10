package com.sexeducation.app

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView

/**
 * A simple pinch-to-zoom, pan and double-tap image view used by the
 * fullscreen photo viewer.
 */
@SuppressLint("ClickableViewAccessibility")
class ZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {

    /** Invoked on a confirmed single tap (used to close the viewer). */
    var onSingleTap: (() -> Unit)? = null

    private var scaleFactor = 1f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                scaleFactor = (scaleFactor * detector.scaleFactor).coerceIn(MIN_SCALE, MAX_SCALE)
                scaleX = scaleFactor
                scaleY = scaleFactor
                clampTranslation()
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onSingleTap?.invoke()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (scaleFactor > 1.2f) {
                    scaleFactor = 1f
                    animate().scaleX(1f).scaleY(1f)
                        .translationX(0f).translationY(0f)
                        .setDuration(250)
                        .start()
                } else {
                    scaleFactor = DOUBLE_TAP_SCALE
                    animate().scaleX(DOUBLE_TAP_SCALE).scaleY(DOUBLE_TAP_SCALE)
                        .setDuration(250)
                        .start()
                }
                return true
            }

            override fun onScroll(
                e1: MotionEvent?,
                e2: MotionEvent,
                distanceX: Float,
                distanceY: Float
            ): Boolean {
                if (scaleFactor > 1f) {
                    translationX -= distanceX
                    translationY -= distanceY
                    clampTranslation()
                }
                return true
            }
        }
    )

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handledByGestures = gestureDetector.onTouchEvent(event)
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress && scaleFactor <= 1f) {
            // Fully zoomed out again - snap the pan back.
            translationX = 0f
            translationY = 0f
        }
        return handledByGestures || scaleDetector.isInProgress || super.onTouchEvent(event)
    }

    /** Keeps the zoomed image at least partly visible on screen. */
    private fun clampTranslation() {
        val maxX = (width * (scaleFactor - 1f)) / 2f
        val maxY = (height * (scaleFactor - 1f)) / 2f
        translationX = translationX.coerceIn(-maxX, maxX)
        translationY = translationY.coerceIn(-maxY, maxY)
    }

    companion object {
        private const val MIN_SCALE = 1f
        private const val MAX_SCALE = 5f
        private const val DOUBLE_TAP_SCALE = 2.5f
    }
}
