package com.ankit.cardvault.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import com.ankit.cardvault.R
import kotlin.math.abs

/**
 * A row that reveals Edit / Delete when swiped to the left.
 *
 * Horizontal drags are intercepted here; taps still fall through to the card
 * face (which opens the editor), except when the row is open, in which case a
 * tap on the card closes it and a tap on the revealed buttons fires them.
 */
class SwipeCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var onEdit: (() -> Unit)? = null
    var onDelete: (() -> Unit)? = null
    var onOpen: ((SwipeCardView) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val actionsWidth = (150 * density).toInt()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val snap = PathInterpolator(0.2f, 0f, 0f, 1f)

    private val content = FrameLayout(context).apply {
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private var downX = 0f
    private var downY = 0f
    private var startX = 0f
    private var dragging = false
    private var opened = false

    init {
        val actions = LayoutInflater.from(context)
            .inflate(R.layout.item_card_actions, this, false)
        actions.layoutParams = LayoutParams(actionsWidth, LayoutParams.MATCH_PARENT, Gravity.END)
        addView(actions)

        actions.findViewById<TextView>(R.id.actionEdit).setOnClickListener {
            close()
            onEdit?.invoke()
        }
        actions.findViewById<TextView>(R.id.actionDelete).setOnClickListener {
            close()
            onDelete?.invoke()
        }

        addView(content)
    }

    fun setFace(view: View) {
        content.removeAllViews()
        content.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
    }

    val isOpen: Boolean get() = opened

    fun close() {
        if (!opened && content.translationX == 0f) return
        opened = false
        content.animate().translationX(0f).setDuration(160).setInterpolator(snap).start()
    }

    private fun open() {
        opened = true
        onOpen?.invoke(this)
        content.animate()
            .translationX(-actionsWidth.toFloat())
            .setDuration(190)
            .setInterpolator(snap)
            .start()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                startX = content.translationX
                dragging = false
                // Open: a tap on the card should close it, not open the editor.
                if (opened && ev.x < width - actionsWidth) return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!dragging && abs(dx) > slop && abs(dx) > abs(dy)) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val target = (startX + ev.x - downX).coerceIn(-actionsWidth.toFloat(), 0f)
                content.translationX = target
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (opened && !dragging) {
                    close()
                } else if (content.translationX < -actionsWidth / 2f) {
                    open()
                } else {
                    close()
                }
            }
        }
        return true
    }
}
