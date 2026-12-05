package com.ankit.cardvault

import com.ankit.cardvault.autofill.CardFieldDetector
import com.ankit.cardvault.autofill.CardFields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The autofill suggestions only appeared for forms whose ids happened to match
 * the old regexes. Android ids are usually snake_case, so `card_number` and
 * `security_code` were silently missed. These tests pin the normalisation down.
 */
class CardFieldDetectorTest {

    private fun kind(text: String): CardFields.Kind? = CardFieldDetector.kindFor(text)

    @Test
    fun `recognises snake case ids`() {
        assertEquals(CardFields.Kind.NUMBER, kind("com.shop:id/card_number"))
        assertEquals(CardFields.Kind.NUMBER, kind("credit_card_number"))
        assertEquals(CardFields.Kind.CVV, kind("security_code"))
        assertEquals(CardFields.Kind.CVV, kind("card_cvv"))
        assertEquals(CardFields.Kind.NAME, kind("name_on_card"))
        assertEquals(CardFields.Kind.NAME, kind("cardholder_name"))
    }

    @Test
    fun `recognises camel case ids`() {
        assertEquals(CardFields.Kind.NUMBER, kind("cardNumber"))
        assertEquals(CardFields.Kind.CVV, kind("securityCode"))
        assertEquals(CardFields.Kind.EXP_MONTH, kind("expMonth"))
        assertEquals(CardFields.Kind.EXP_YEAR, kind("expYear"))
        assertEquals(CardFields.Kind.EXP_DATE, kind("expiryDate"))
        assertEquals(CardFields.Kind.NAME, kind("cardHolderName"))
    }

    @Test
    fun `recognises hyphenated html attributes`() {
        assertEquals(CardFields.Kind.NUMBER, kind("autocomplete=cc-number"))
        assertEquals(CardFields.Kind.CVV, kind("name=cc-csc"))
        assertEquals(CardFields.Kind.EXP_MONTH, kind("cc-exp-month"))
        assertEquals(CardFields.Kind.NAME, kind("name=cc-name"))
    }

    @Test
    fun `recognises plain english hints`() {
        assertEquals(CardFields.Kind.NUMBER, kind("Card number"))
        assertEquals(CardFields.Kind.CVV, kind("CVV"))
        assertEquals(CardFields.Kind.CVV, kind("CVC"))
        assertEquals(CardFields.Kind.EXP_DATE, kind("Expiry date"))
        assertEquals(CardFields.Kind.EXP_DATE, kind("MM/YY"))
        assertEquals(CardFields.Kind.NAME, kind("Name on card"))
    }

    @Test
    fun `unrelated fields are not matched`() {
        assertNull(kind("email"))
        assertNull(kind("phone number"))
        assertNull(kind("password"))
        assertNull(kind("search"))
    }

    @Test
    fun `blank text is not matched`() {
        assertNull(kind(""))
        assertNull(kind("   ///   "))
    }
}
