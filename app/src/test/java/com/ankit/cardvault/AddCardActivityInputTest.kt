package com.ankit.cardvault

import android.widget.EditText
import com.ankit.cardvault.ui.AddCardActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for the manual-entry crash: the field formatter inserted
 * spaces and '/' and then moved the caret to `formatted.length`, but an
 * `inputType="number"` field strips those characters, leaving the text shorter
 * than the caret index and throwing IndexOutOfBoundsException.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AddCardActivityInputTest {

    private fun activity(): AddCardActivity =
        Robolectric.buildActivity(AddCardActivity::class.java).setup().get()

    @Test
    fun `typing a full card number keeps the grouping`() {
        val input = activity().findViewById<EditText>(R.id.inputNumber)
        input.setText("4242424242424242")
        assertEquals("4242 4242 4242 4242", input.text.toString())
    }

    @Test
    fun `typing digit by digit keeps the grouping`() {
        val input = activity().findViewById<EditText>(R.id.inputNumber)
        for (ch in "378282246310005") {
            input.text.append(ch)
            // The original crash: the caret was moved past the end of the text.
            assertTrue(
                "caret ${input.selectionStart} beyond length ${input.text.length}",
                input.selectionStart <= input.text.length
            )
        }
        assertEquals("3782 822463 10005", input.text.toString())
    }

    @Test
    fun `typing an expiry inserts the slash`() {
        val input = activity().findViewById<EditText>(R.id.inputExpiry)
        input.setText("1234")
        assertEquals("12/34", input.text.toString())
    }

    @Test
    fun `deleting back to empty is safe`() {
        val input = activity().findViewById<EditText>(R.id.inputExpiry)
        input.setText("1229")
        input.setText("")
        assertEquals("", input.text.toString())
    }

    @Test
    fun `over-long input is truncated without crashing`() {
        val input = activity().findViewById<EditText>(R.id.inputNumber)
        input.setText("42424242424242424242424242")
        assertEquals("4242 4242 4242 4242 424", input.text.toString())
    }

    @Test
    fun `typing a known bin fills the bank automatically`() {
        val activity = activity()
        val number = activity.findViewById<EditText>(R.id.inputNumber)
        number.setText("4214241234567890")

        val bank = activity.findViewById<EditText>(R.id.inputBank)
        assertEquals("HDFC Bank", bank.text.toString())
    }

    @Test
    fun `a bank you typed is not overwritten by the bin lookup`() {
        val activity = activity()
        val bank = activity.findViewById<EditText>(R.id.inputBank)
        bank.setText("My Own Bank")

        val number = activity.findViewById<EditText>(R.id.inputNumber)
        number.setText("4214241234567890")

        assertEquals("My Own Bank", bank.text.toString())
    }
}
