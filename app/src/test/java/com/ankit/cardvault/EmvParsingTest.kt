package com.ankit.cardvault

import com.ankit.cardvault.data.CardBrand
import com.ankit.cardvault.data.CardHolderName
import com.ankit.cardvault.data.Luhn
import com.ankit.cardvault.nfc.EmvReader
import com.ankit.cardvault.nfc.Tlv
import com.ankit.cardvault.nfc.TlvEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmvParsingTest {

    // ------------------------------------------------------------ TAG PARSING

    @Test
    fun `parses a two byte tag with a short length`() {
        val raw = byteArrayOf(0x5F, 0x24, 0x03, 0x29, 0x12, 0x31)
        val entries = Tlv.parse(raw)

        assertEquals(1, entries.size)
        assertEquals(0x5F24, entries[0].tag)
        assertEquals(3, entries[0].value.size)
        assertEquals(0x29.toByte(), entries[0].value[0])
    }

    @Test
    fun `parses a long form length`() {
        val raw = byteArrayOf(0x6F.toByte(), 0x81.toByte(), 0x03, 0x84.toByte(), 0x01, 0x00)
        val entries = Tlv.parse(raw)

        assertEquals(1, entries.size)
        assertEquals(0x6F, entries[0].tag)
        assertEquals(3, entries[0].value.size)
    }

    @Test
    fun `parses consecutive entries`() {
        val raw = byteArrayOf(
            0x4F, 0x07, 0xA0.toByte(), 0x00, 0x00, 0x00, 0x03, 0x10, 0x10,
            0x50, 0x04, 0x56, 0x49, 0x53, 0x41
        )
        val entries = Tlv.parse(raw)

        assertEquals(2, entries.size)
        assertEquals(0x4F, entries[0].tag)
        assertEquals(0x50, entries[1].tag)
        assertEquals("VISA", String(entries[1].value, Charsets.US_ASCII))
    }

    // ---------------------------------------------------------- TRACK 2 DATA

    /** Builds the 0x57 record for a Visa test PAN expiring 12/2029. */
    private fun track2Record(): List<TlvEntry> {
        // PAN 4242424242424242 D 2912 201 123456789 F  -> 17 bytes
        val nibbles = "4242424242424242D2912201123456789F"
        val bytes = ByteArray(nibbles.length / 2) { i ->
            ((Character.digit(nibbles[i * 2], 16) shl 4) or
                Character.digit(nibbles[i * 2 + 1], 16)).toByte()
        }
        return listOf(TlvEntry(0x57, bytes))
    }

    @Test
    fun `reads pan and expiry from track 2`() {
        val accumulator = EmvReader.Accumulator()
        accumulator.merge(track2Record())

        val result = accumulator.toResult("VISA", "")
        assertTrue(accumulator.isComplete())
        assertEquals("4242424242424242", result!!.pan)
        assertEquals(12, result.expiryMonth)
        assertEquals(2029, result.expiryYear)
        assertEquals("VISA", result.label)
    }

    @Test
    fun `reads expiry from the dedicated 5F24 tag`() {
        val accumulator = EmvReader.Accumulator()
        accumulator.merge(
            listOf(
                TlvEntry(0x5A, byteArrayOf(0x42, 0x42, 0x42, 0x42, 0x42, 0x42, 0x42, 0x42)),
                TlvEntry(0x5F24, byteArrayOf(0x29, 0x12, 0x31))
            )
        )

        val result = accumulator.toResult(null, "")
        assertEquals("4242424242424242", result!!.pan)
        assertEquals(12, result.expiryMonth)
        assertEquals(2029, result.expiryYear)
    }

    @Test
    fun `descends into a 0x70 record template`() {
        // 70 14 57 11 <17 bytes of track 2>
        val inner = track2Record().first().let {
            byteArrayOf(0x57, it.value.size.toByte()) + it.value
        }
        val record = byteArrayOf(0x70, inner.size.toByte()) + inner

        val accumulator = EmvReader.Accumulator()
        accumulator.merge(Tlv.parse(record))

        assertEquals("4242424242424242", accumulator.toResult(null, "")!!.pan)
    }

    @Test
    fun `keeps the pan when only a pan is present`() {
        val accumulator = EmvReader.Accumulator()
        accumulator.merge(listOf(TlvEntry(0x5A, byteArrayOf(0x42, 0x42, 0x42, 0x42, 0x42, 0x42, 0x42, 0x42))))

        val result = accumulator.toResult(null, "")
        assertEquals("4242424242424242", result!!.pan)
        assertEquals(false, result.hasExpiry)
    }

    @Test
    fun `reads cardholder name from track 1`() {
        // Track 1 equivalent data: "B<pan>^<name>^<discretionary>"
        val track1 = "B4242424242424242^DOE/JOHN^29122011234567890"
            .toByteArray(Charsets.US_ASCII)

        val accumulator = EmvReader.Accumulator()
        accumulator.merge(track2Record() + TlvEntry(0x56, track1))

        assertEquals("DOE/JOHN", accumulator.toResult(null, "")!!.holderName)
    }

    @Test
    fun `picks up the optional cardholder name tag`() {        val accumulator = EmvReader.Accumulator()
        accumulator.merge(
            track2Record() +
                TlvEntry(0x5F20, "DOE/JOHN".toByteArray(Charsets.US_ASCII))
        )
        assertEquals("DOE/JOHN", accumulator.toResult(null, "")!!.holderName)
    }

    // -------------------------------------------------------- CARDHOLDER NAME

    @Test
    fun `turns surname slash given name into natural order`() {
        assertEquals("John Doe", CardHolderName.normalizeEmv("DOE/JOHN"))
        assertEquals("John Doe", CardHolderName.normalizeEmv("  DOE / JOHN  "))
    }

    @Test
    fun `keeps apostrophes and hyphens sensible`() {
        assertEquals("Mary-Jane O'Brien", CardHolderName.normalizeEmv("O'BRIEN/MARY-JANE"))
    }

    @Test
    fun `leaves an already natural name alone`() {
        assertEquals("John Doe", CardHolderName.normalizeEmv("JOHN DOE"))
    }

    @Test
    fun `blank name stays blank`() {
        assertEquals("", CardHolderName.normalizeEmv("   "))
    }

    // ------------------------------------------------------------- CARD LOGIC

    @Test
    fun `luhn accepts a valid number and rejects a typo`() {
        assertTrue(Luhn.isValid("4242424242424242"))
        assertTrue(Luhn.isValid("5555555555554444"))
        assertTrue(Luhn.isValid("378282246310005"))
        assertEquals(false, Luhn.isValid("4242424242424241"))
    }

    @Test
    fun `detects brands from the bin`() {
        assertEquals(CardBrand.VISA, CardBrand.of("4242424242424242"))
        assertEquals(CardBrand.MASTERCARD, CardBrand.of("5555555555554444"))
        assertEquals(CardBrand.AMEX, CardBrand.of("378282246310005"))
        assertEquals(CardBrand.DISCOVER, CardBrand.of("6011111111111117"))
        assertEquals(CardBrand.RUPAY, CardBrand.of("6521123412341234"))
    }

    @Test
    fun `formats numbers per brand`() {
        assertEquals("4242 4242 4242 4242", CardBrand.format("4242424242424242", CardBrand.VISA))
        assertEquals("3782 822463 10005", CardBrand.format("378282246310005", CardBrand.AMEX))
    }
}
