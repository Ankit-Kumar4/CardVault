package com.ankit.cardvault

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.test.core.app.ApplicationProvider
import com.ankit.cardvault.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The glass theme is almost entirely resources, so a wrong attribute or a
 * missing drawable only fails at runtime. These tests inflate the real screens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlassUiTest {

    @Test
    fun `main screen inflates with the paper theme`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertNotNull(activity.findViewById<View>(R.id.stack))
        assertNotNull(activity.findViewById<View>(R.id.addButton))
    }

    @Test
    fun `add card screen inflates with the glass theme`() {
        val activity = Robolectric.buildActivity(
            com.ankit.cardvault.ui.AddCardActivity::class.java
        ).setup().get()
        assertNotNull(activity.findViewById<View>(R.id.inputNumber))
        assertNotNull(activity.findViewById<View>(R.id.scanButton))
    }

    @Test
    fun `scan screen inflates with the glass theme`() {
        val activity = Robolectric.buildActivity(
            com.ankit.cardvault.ui.ScanCardActivity::class.java
        ).setup().get()
        assertNotNull(activity.findViewById<View>(R.id.status))
        assertNotNull(activity.findViewById<View>(R.id.retry))
    }

    @Test
    fun `bank field padding matches the other fields`() {
        val activity = Robolectric.buildActivity(
            com.ankit.cardvault.ui.AddCardActivity::class.java
        ).setup().get()

        val bankTil = activity
            .findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.tilBank)
        val numberTil = activity
            .findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.tilNumber)

        bankTil.editText!!.setText("State Bank of India")
        numberTil.editText!!.setText("6522940344738235")

        val bank = bankTil.editText!!
        val number = numberTil.editText!!

        val bankPad = "top=${bank.paddingTop} start=${bank.paddingStart}"
        val numPad = "top=${number.paddingTop} start=${number.paddingStart}"

        org.junit.Assert.assertEquals(
            "bankTil=[$bankPad hint=${bankTil.hint}] numberTil=[$numPad hint=${numberTil.hint}]",
            numPad,
            bankPad
        )
    }

    @Test
    fun `expanding and collapsing the deck does not crash`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val cards = listOf(
            com.ankit.cardvault.data.Card(
                bank = "HDFC Bank",
                holderName = "Ankit Kumar",
                number = "4242424242424242",
                expiryMonth = 12,
                expiryYear = 2029,
                cvv = "123"
            ),
            com.ankit.cardvault.data.Card(
                bank = "State Bank of India",
                holderName = "Ankit Kumar",
                number = "6522940344738235",
                expiryMonth = 3,
                expiryYear = 2027,
                cvv = "456"
            )
        )

        activity.findViewById<com.ankit.cardvault.ui.CardStackView>(R.id.stack).submit(cards)
        activity.populateExpanded(cards)
        activity.findViewById<View>(R.id.collapsedArea).visibility = View.VISIBLE

        activity.findViewById<View>(R.id.expandButton).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.expandedScroll).visibility)

        activity.findViewById<View>(R.id.collapseButton).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun `expanded rows expose edit and delete actions`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.populateExpanded(
            listOf(
                com.ankit.cardvault.data.Card(
                    bank = "HDFC Bank",
                    number = "4242424242424242",
                    expiryMonth = 12,
                    expiryYear = 2029,
                    cvv = "123"
                )
            )
        )

        val list = activity.findViewById<LinearLayout>(R.id.expandedList)
        val row = list.getChildAt(1)

        assertTrue(row is com.ankit.cardvault.ui.SwipeCardView)
        assertNotNull(row.findViewById<View>(R.id.actionEdit))
        assertNotNull(row.findViewById<View>(R.id.actionDelete))
    }

    @Test
    fun `the deck stacks upward and can thin card by card`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val stack = com.ankit.cardvault.ui.CardStackView(activity)

        stack.submit(
            listOf(
                com.ankit.cardvault.data.Card(
                    bank = "HDFC Bank",
                    number = "4242424242424242",
                    expiryMonth = 12,
                    expiryYear = 2029,
                    cvv = "123"
                ),
                com.ankit.cardvault.data.Card(
                    bank = "State Bank of India",
                    number = "6522940344738235",
                    expiryMonth = 3,
                    expiryYear = 2027,
                    cvv = "456"
                ),
                com.ankit.cardvault.data.Card(
                    bank = "Kotak Mahindra Bank",
                    number = "5555555555554444",
                    expiryMonth = 6,
                    expiryYear = 2030,
                    cvv = "789"
                )
            )
        )

        stack.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        stack.layout(0, 0, 1000, stack.measuredHeight)

        // Front card sits lowest, each card behind is higher up.
        assertTrue(stack.deckCentreY(0) > stack.deckCentreY(1))
        assertTrue(stack.deckCentreY(1) > stack.deckCentreY(2))

        // A card can leave the deck and come back independently.
        stack.setDeckCardVisible(1, false)
        assertEquals(0f, stack.getChildAt(1).alpha, 0.01f)
        stack.setDeckCardVisible(1, true)
        assertEquals(1f, stack.getChildAt(1).alpha, 0.01f)
    }

    @Test
    fun `autofill suggestion item inflates`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = LayoutInflater.from(context).inflate(R.layout.autofill_dataset, null)
        assertNotNull(view.findViewById<View>(R.id.dataset_title))
        assertNotNull(view.findViewById<View>(R.id.dataset_subtitle))
    }
}
