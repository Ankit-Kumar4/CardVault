package com.ankit.cardvault.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.ankit.cardvault.R
import com.ankit.cardvault.data.Card
import com.ankit.cardvault.data.CardBrand
import java.util.Locale

/**
 * A fanned deck of card faces, like a wallet held in the hand.
 *
 * The front card sits at the bottom and is fully visible; the cards behind it
 * are pushed up by [peekPx] each and scaled down slightly, so only their top
 * edge shows. Tapping a peeking card calls [onCardClick] with it, which the
 * owner normally uses to rotate it to the front.
 */
class CardStackView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var onCardClick: ((Card) -> Unit)? = null
    var onCardLongClick: ((Card) -> Unit)? = null
    var onSwipeUp: (() -> Unit)? = null
    var onSwipeDown: (() -> Unit)? = null

    private val cards = mutableListOf<Card>()
    private val density = resources.displayMetrics.density
    private val peekPx = (52 * density).toInt()
    private val maxVisible = 4

    /** Card faces keep roughly the physical 85.6 x 54 mm ratio. */
    private val aspect = 0.58f

    init {
        clipChildren = false
        clipToPadding = false
    }

    private val flingDetector = android.view.GestureDetector(
        context,
        object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                first: android.view.MotionEvent?,
                second: android.view.MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (first == null) return false
                val dy = second.y - first.y
                val threshold = 64 * density
                return when {
                    dy < -threshold -> {
                        onSwipeUp?.invoke()
                        true
                    }
                    dy > threshold -> {
                        onSwipeDown?.invoke()
                        true
                    }
                    else -> false
                }
            }
        }
    )

    val frontCard: Card? get() = cards.firstOrNull()

    fun count(): Int = cards.size

    /** Window Y of the centre of card [index] as it currently sits in the deck. */
    fun deckCentreY(index: Int): Float {
        if (childCount == 0) return 0f
        val visible = minOf(childCount, maxVisible)
        val extra = (visible - 1).coerceAtLeast(0) * peekPx
        val depth = index.coerceIn(0, visible - 1)
        val location = IntArray(2)
        getLocationInWindow(location)
        return location[1] + extra - depth * peekPx + getChildAt(0).height / 2f
    }

    fun deckScale(index: Int): Float =
        1f - index.coerceIn(0, maxVisible - 1) * 0.022f

    /** Show or hide a single card inside the deck, so it can thin out one by one. */
    fun setDeckCardVisible(index: Int, visible: Boolean) {
        val child = getChildAt(index) ?: return
        child.animate().cancel()
        child.alpha = if (visible) 1f else 0f
    }

    fun submit(list: List<Card>) {
        cards.clear()
        cards.addAll(list)
        rebuild()
    }

    /** Rotate the deck so [card] becomes the front card. */
    fun rotateTo(card: Card) {
        val index = cards.indexOfFirst { it.id == card.id }
        if (index <= 0) return
        val rotated = cards.drop(index) + cards.take(index)
        cards.clear()
        cards.addAll(rotated)
        rebuild()
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        // Observe flings without swallowing them, so taps still open a card.
        flingDetector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun rebuild() {
        removeAllViews()

        for ((index, card) in cards.take(maxVisible).withIndex()) {
            val face = LayoutInflater.from(context)
                .inflate(R.layout.item_card_face, this, false)
            CardFaceBinder.bind(face, card)

            face.isClickable = true
            face.isFocusable = true
            face.setOnClickListener { onCardClick?.invoke(card) }

            // Long-press is only wired when the owner asks for it.
            onCardLongClick?.let { callback ->
                face.setOnLongClickListener {
                    callback(card)
                    true
                }
            }
            // The front card must draw above the ones behind it.
            face.translationZ = (maxVisible - index).toFloat()
            addView(face)
        }

        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val cardHeightPx = (width * aspect).toInt()

        val childWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val childHeight = MeasureSpec.makeMeasureSpec(cardHeightPx, MeasureSpec.EXACTLY)

        for (i in 0 until childCount) {
            getChildAt(i).measure(childWidth, childHeight)
        }

        val visible = minOf(cards.size, maxVisible).coerceAtLeast(1)
        val height = cardHeightPx + (visible - 1) * peekPx
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val visible = minOf(cards.size, maxVisible)
        val extra = ((visible - 1).coerceAtLeast(0)) * peekPx

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.layout(0, 0, child.measuredWidth, child.measuredHeight)
            child.translationY = (extra - i * peekPx).toFloat()

            val scale = 1f - i * 0.022f
            child.scaleX = scale
            child.scaleY = scale

            // Cards further back sit under a scrim so the front card reads as
            // the top of the deck.
            child.findViewById<View>(R.id.faceScrim)?.alpha = (i * 0.22f).coerceAtMost(0.66f)
        }
    }
}

/** Paints a [Card] onto item_card_face. */
object CardFaceBinder {

    fun bind(view: View, card: Card) {
        val density = view.resources.displayMetrics.density
        val (start, end) = gradientFor(card.brand)

        view.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(start, end)
        ).apply {
            cornerRadius = 20f * density
        }
        view.elevation = 8f * density
        view.clipToOutline = true

        view.findViewById<TextView>(R.id.faceBank).text =
            if (card.bank.isNotBlank()) card.bank else card.brand.label

        view.findViewById<TextView>(R.id.faceBrand).text =
            card.brand.shortLabel

        view.findViewById<TextView>(R.id.faceNumber).text = card.masked

        view.findViewById<TextView>(R.id.faceHolder).text =
            card.holderName.uppercase(Locale.US).ifBlank { "—" }

        view.findViewById<TextView>(R.id.faceExpiry).text = card.expiryMmYy
    }

    private fun gradientFor(brand: CardBrand): Pair<Int, Int> = when (brand) {
        CardBrand.VISA -> 0xFF2B3F97.toInt() to 0xFF121A4B.toInt()
        CardBrand.MASTERCARD -> 0xFF9E2530.toInt() to 0xFF4E1017.toInt()
        CardBrand.AMEX -> 0xFF2C6EA8.toInt() to 0xFF123A5E.toInt()
        CardBrand.RUPAY -> 0xFF1C7A52.toInt() to 0xFF0A3A26.toInt()
        CardBrand.DISCOVER -> 0xFFB45A22.toInt() to 0xFF5C2A0E.toInt()
        CardBrand.DINERS -> 0xFF1F6C93.toInt() to 0xFF0C3548.toInt()
        CardBrand.JCB -> 0xFF21558C.toInt() to 0xFF0F2B47.toInt()
        CardBrand.UNIONPAY -> 0xFF8C1F2F.toInt() to 0xFF430D16.toInt()
        CardBrand.UNKNOWN -> 0xFF3A3F47.toInt() to 0xFF1B1E23.toInt()
    }
}
