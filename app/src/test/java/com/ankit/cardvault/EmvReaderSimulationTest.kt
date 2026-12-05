package com.ankit.cardvault

import com.ankit.cardvault.nfc.EmvReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Drives the whole APDU conversation against a scripted card, so the reader can
 * be verified without physical NFC hardware.
 */
class EmvReaderSimulationTest {

    private val ppseVisa = hex(
        "6F29" + "840E" + "325041592E5359532E4444463031" +
            "A517" + "BF0C14" + "6112" +
            "4F07" + "A0000000031010" +
            "5004" + "56495341" +
            "870101"
    )

    private val appFci = hex(
        "6F17" + "8407" + "A0000000031010" +
            "A50C" + "880102" + "9F3806" + "9F6604" + "9F0206"
    )

    /** Same FCI, plus 9F12 "HDFC BANK" and 5F50 "www.hdfcbank.com". */
    private val appFciWithIssuer = hex(
        "6F36" + "8407" + "A0000000031010" +
            "A52B" + "880102" + "9F3806" + "9F6604" + "9F0206" +
            "9F1209" + "484446432042414E4B" +
            "5F5010" + "7777772E6864666362616E6B2E636F6D"
    )

    private val gpoOk = hex("770A" + "82021980" + "9404" + "08010100") + sw(0x9000)
    /** SFI 1 record 1: name, track 2, and 5F24 for good measure. */
    private val recordWithTrack2 = hex(
        "7024" +
            "5F2008" + "444F452F4A4F484E" +
            "5711" + "4242424242424242D2912201123456789F" +
            "5F2403" + "291231"
    )

    // ------------------------------------------------------------------ tests

    @Test
    fun `reads a full visa card end to end`() {
        val card = FakeCard(ppseVisa, appFci, listOf(gpoOk), mapOf((1 to 1) to recordWithTrack2))

        val result = try {
            EmvReader.readWith(card::handle)
        } catch (e: EmvReader.EmvReadException) {
            throw AssertionError("trace:\n${e.trace}")
        }

        assertEquals("4242424242424242", result.pan)
        assertEquals(12, result.expiryMonth)
        assertEquals(2029, result.expiryYear)
        assertEquals("DOE/JOHN", result.holderName)
        assertEquals("VISA", result.label)
        assertTrue(result.trace.contains("SW=9000"))
    }

    @Test
    fun `captures issuer preferred name and url when present`() {
        val card = FakeCard(
            ppseVisa,
            appFciWithIssuer,
            listOf(gpoOk),
            mapOf((1 to 1) to recordWithTrack2)
        )

        val result = EmvReader.readWith(card::handle)

        assertEquals("HDFC BANK", result.issuerLabel)
        assertEquals("www.hdfcbank.com", result.issuerUrl)
        assertEquals("4242424242424242", result.pan)
    }

    @Test
    fun `issuer hints are absent when the card omits them`() {
        val card = FakeCard(ppseVisa, appFci, listOf(gpoOk), mapOf((1 to 1) to recordWithTrack2))

        val result = EmvReader.readWith(card::handle)

        assertEquals(null, result.issuerLabel)
        assertEquals(null, result.issuerUrl)
    }

    @Test
    fun `falls back to known aids when ppse is rejected`() {
        val card = FakeCard(null, appFci, listOf(gpoOk), mapOf((1 to 1) to recordWithTrack2))

        val result = EmvReader.readWith(card::handle)

        assertEquals("4242424242424242", result.pan)
        assertEquals(12, result.expiryMonth)
    }

    @Test
    fun `retries gpo without a pdol when the card rejects our terminal data`() {
        val card = FakeCard(
            ppseVisa,
            appFci,
            listOf(sw(0x6985), gpoOk),
            mapOf((1 to 1) to recordWithTrack2)
        )

        val result = EmvReader.readWith(card::handle)

        assertEquals("4242424242424242", result.pan)
        assertTrue(result.trace.contains("no-pdol"))
    }

    @Test
    fun `reads pan from tag 5A and expiry from 5F24`() {
        val record = hex("7010" + "5A08" + "4242424242424242" + "5F2403" + "291231")
        val card = FakeCard(ppseVisa, appFci, listOf(gpoOk), mapOf((1 to 1) to record))

        val result = EmvReader.readWith(card::handle)

        assertEquals("4242424242424242", result.pan)
        assertEquals(12, result.expiryMonth)
        assertEquals(2029, result.expiryYear)
    }

    @Test
    fun `keeps the pan even when no expiry is exposed`() {
        val record = hex("700A" + "5A08" + "4242424242424242")
        val card = FakeCard(ppseVisa, appFci, listOf(gpoOk), mapOf((1 to 1) to record))

        val result = EmvReader.readWith(card::handle)

        assertEquals("4242424242424242", result.pan)
        assertFalse(result.hasExpiry)
    }

    @Test
    fun `sweeps records when the afl is missing`() {
        val gpoWithoutAfl = hex("7704" + "82021980") + sw(0x9000)
        val card = FakeCard(
            ppseVisa,
            appFci,
            listOf(gpoWithoutAfl),
            mapOf((1 to 1) to recordWithTrack2)
        )

        val result = EmvReader.readWith(card::handle)

        assertEquals("4242424242424242", result.pan)
        assertTrue(result.trace.contains("sweeping records"))
    }

    @Test
    fun `aborts immediately when the link drops`() {
        var apduCount = 0

        val failure = try {
            EmvReader.readWith {
                apduCount++
                throw IOException("Tag was lost.")
            }
            null
        } catch (e: EmvReader.CardMovedException) {
            e
        }

        assertNotNull(failure)
        // One SELECT PPSE, then stop — not a storm of eight AID selects.
        assertEquals(1, apduCount)
        assertTrue(failure!!.trace.contains("Tag was lost"))
    }

    @Test
    fun `failure carries an apdu trace`() {
        val card = FakeCard(null, appFci, listOf(gpoOk), emptyMap())

        val failure = try {
            EmvReader.readWith(card::handle)
            null
        } catch (e: IOException) {
            e
        }

        assertTrue(failure is EmvReader.EmvReadException)
        assertTrue((failure as EmvReader.EmvReadException).trace.contains("SW="))
        assertTrue(failure.trace.contains("SELECT PPSE"))
    }

    // ---------------------------------------------------------------- harness

    private class FakeCard(
        private val ppse: ByteArray?,
        private val appFci: ByteArray,
        private val gpoResponses: List<ByteArray>,
        private val records: Map<Pair<Int, Int>, ByteArray>
    ) {
        private var gpoIndex = 0

        fun handle(apdu: ByteArray): ByteArray {
            val ins = apdu[1].toInt() and 0xFF
            return when (ins) {
                0xA4 -> select(apdu)
                0xA8 -> {
                    val response = gpoResponses[minOf(gpoIndex, gpoResponses.size - 1)]
                    gpoIndex++
                    response
                }
                0xB2 -> {
                    val record = apdu[2].toInt() and 0xFF
                    val sfi = (apdu[3].toInt() and 0xFF) shr 3
                    val data = records[sfi to record] ?: return sw(0x6A83)
                    data + sw(0x9000)
                }
                else -> sw(0x6A86)
            }
        }

        private fun select(apdu: ByteArray): ByteArray {
            val lc = apdu[4].toInt() and 0xFF
            val data = apdu.copyOfRange(5, 5 + lc)

            if (String(data, Charsets.US_ASCII) == "2PAY.SYS.DDF01") {
                return ppse?.let { it + sw(0x9000) } ?: sw(0x6A82)
            }
            if (data.contentEquals(EmvReaderSimulationTest.AID_VISA)) {
                return appFci + sw(0x9000)
            }
            return sw(0x6A82)
        }
    }

    private companion object {
        val AID_VISA = hex("A0000000031010")

        fun sw(code: Int): ByteArray = byteArrayOf(
            ((code shr 8) and 0xFF).toByte(),
            (code and 0xFF).toByte()
        )

        fun hex(text: String): ByteArray {
            val clean = text.filter { it.isDigit() || it in 'A'..'F' || it in 'a'..'f' }
            return ByteArray(clean.length / 2) { i ->
                ((Character.digit(clean[i * 2], 16) shl 4) or
                    Character.digit(clean[i * 2 + 1], 16)).toByte()
            }
        }
    }
}
