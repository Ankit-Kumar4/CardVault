package com.ankit.cardvault

import com.ankit.cardvault.data.Card
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CardDisplayTest {

    private fun card(nickname: String = "", bank: String = "") = Card(
        nickname = nickname,
        bank = bank,
        holderName = "John Doe",
        number = "4242424242424242",
        expiryMonth = 12,
        expiryYear = 2029,
        cvv = "123"
    )

    @Test
    fun `bank is used when there is no nickname`() {
        assertEquals("HDFC Bank", card(bank = "HDFC Bank").displayName())
    }

    @Test
    fun `nickname wins over bank`() {
        assertEquals(
            "Travel card",
            card(nickname = "Travel card", bank = "HDFC Bank").displayName()
        )
    }

    @Test
    fun `falls back to brand and last four when bank is unknown`() {
        assertEquals("Visa •••• 4242", card().displayName())
    }

    @Test
    fun `bank survives a json round trip`() {
        val original = card(bank = "ICICI Bank")
        val restored = Card.fromJson(original.toJson())
        assertEquals("ICICI Bank", restored.bank)
        assertEquals("ICICI Bank", restored.displayName())
    }
}
