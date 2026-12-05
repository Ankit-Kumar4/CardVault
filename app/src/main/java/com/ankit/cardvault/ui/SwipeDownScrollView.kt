package com.ankit.cardvault.ui

import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.ScrollView

/**
 * A ScrollView that reports a downward fling when it is already at the top.
 * Watching dispatchTouchEvent means it still sees the gesture even when a
 * clickable card consumes the touch.
 */
class SwipeDownScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    var onSwipeDown: (() -> Unit)? = null

    private val detector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                first: MotionEvent?,
                second: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (first == null) return false
                val dy = second.y - first.y
                if (dy > 70 * resources.displayMetrics.density && scrollY <= 0) {
                    onSwipeDown?.invoke()
                    return true
                }
                return false
            }
        }
    )

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        detector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }
}
