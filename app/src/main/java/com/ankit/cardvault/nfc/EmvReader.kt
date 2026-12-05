package com.ankit.cardvault.nfc

import android.nfc.Tag
import android.nfc.tech.IsoDep
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Calendar
import kotlin.random.Random

/**
 * Reads the card number, expiry and (when present) cardholder name from an EMV
 * contactless card.
 *
 * Sequence: SELECT PPSE -> SELECT AID -> GET PROCESSING OPTIONS -> READ RECORD.
 * The card returns tag 57 (Track 2 Equivalent Data) containing the PAN and
 * expiry in the clear, because a terminal needs them to build the
 * authorisation request. We never authenticate and never ask for a cryptogram.
 *
 * The reader is deliberately forgiving: it tries every application the card
 * offers, retries GPO without a PDOL, falls back to a record sweep, and returns
 * whatever it found instead of throwing it away when one tag is missing.
 *
 * An APDU trace is collected and surfaced on failure, because "detected but no
 * data" is otherwise impossible to diagnose from the UI.
 */
object EmvReader {

    data class Result(
        val pan: String,
        /** 0 when the card did not expose an expiry. */
        val expiryMonth: Int,
        /** 0 when the card did not expose an expiry. */
        val expiryYear: Int,
        val holderName: String?,
        val label: String?,
        /** Tag 9F12 Application Preferred Name, when the card carries one. */
        val issuerLabel: String?,
        /** Tag 5F50 Issuer URL, when the card carries one. */
        val issuerUrl: String?,
        val trace: String
    ) {
        val hasExpiry: Boolean get() = expiryMonth in 1..12 && expiryYear in 2000..2100
    }

    /** Carries the APDU trace so the UI can show where the conversation died. */
    class EmvReadException(val summary: String, val trace: String) : IOException(summary)

    /**
     * The RF link died mid-conversation. There is no point continuing: every
     * subsequent APDU would fail the same way, so the read aborts immediately.
     */
    class CardMovedException(val trace: String) : IOException("Card moved out of range")

    private data class App(val aid: ByteArray, val label: String?)

    private class Status(val data: ByteArray, val sw: Int) {
        val ok: Boolean
            get() = sw == 0x9000 || (sw and 0xFF00) == 0x6200 || (sw and 0xFF00) == 0x6300
    }

    private class Trace {
        private val lines = ArrayList<String>()
        fun add(line: String) {
            if (lines.size < 96) lines.add(line)
        }

        fun text(): String = lines.joinToString("\n")
    }

    private val PPSE = "2PAY.SYS.DDF01".toByteArray(Charsets.US_ASCII)

    private val KNOWN_AIDS = listOf(
        "A0000000031010", // Visa
        "A0000000041010", // Mastercard
        "A0000000043060", // Maestro
        "A00000002501",   // American Express
        "A0000001523010", // Discover
        "A0000003330101", // UnionPay
        "A0000005241010", // RuPay
        "A0000000651010"  // JCB
    ).map { hexToBytes(it) }

    // --------------------------------------------------------------- entry point

    fun read(tag: Tag): Result {
        val isoDep = IsoDep.get(tag)
            ?: throw IOException(
                "This card does not support contactless reading. " +
                    "Try another card, or enter the details manually."
            )
        isoDep.timeout = 8000

        // Some devices report the tech before the link is usable; one retry
        // costs nothing and rescues those cases.
        var lastError: Exception? = null
        var connected = false
        for (attempt in 0 until 2) {
            try {
                isoDep.connect()
                connected = true
                break
            } catch (t: Exception) {
                lastError = t
                try {
                    Thread.sleep(60)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
        if (!connected) {
            throw IOException(
                "Could not open a session with the card: ${lastError?.message}",
                lastError
            )
        }

        try {
            return readWith { apdu -> isoDep.transceive(apdu) }
        } finally {
            try {
                isoDep.close()
            } catch (_: Exception) {
            }
        }
    }

    /** Testable core: every APDU goes through [raw]. */
    internal fun readWith(raw: (ByteArray) -> ByteArray): Result {
        val trace = Trace()
        val apps = discoverApplications(raw, trace)
        if (apps.isEmpty()) {
            throw EmvReadException("No payment application answered on this card.", trace.text())
        }

        var partial: Result? = null
        for (app in apps) {
            val result = tryReadApplication(raw, app, trace) ?: continue
            if (result.hasExpiry) return result
            if (partial == null) partial = result
        }

        partial?.let { return it }
        throw EmvReadException(
            "The card answered but did not return a card number.",
            trace.text()
        )
    }

    // ----------------------------------------------------------------- discovery

    private fun discoverApplications(raw: (ByteArray) -> ByteArray, trace: Trace): List<App> {
        val response = exchange(raw, selectPpse(), trace, "SELECT PPSE")
        val fromPpse = if (response.ok) parsePpse(response.data) else emptyList()
        if (fromPpse.isNotEmpty()) trace.add("PPSE offers ${fromPpse.size} app(s)")

        // Always keep the known AIDs as a fallback: a card can answer PPSE and
        // still reject the AID it advertised.
        val extras = KNOWN_AIDS
            .filterNot { known -> fromPpse.any { it.aid.contentEquals(known) } }
            .map { App(it, null) }

        return fromPpse + extras
    }

    private fun parsePpse(response: ByteArray): List<App> {
        val fci = Tlv.find(Tlv.parse(response), 0x6F) ?: return emptyList()
        val proprietary = Tlv.find(Tlv.parse(fci.value), 0xA5) ?: return emptyList()
        val discretionary = Tlv.find(Tlv.parse(proprietary.value), 0xBF0C) ?: return emptyList()

        return Tlv.findAll(Tlv.parse(discretionary.value), 0x61).mapNotNull { entry ->
            val inner = Tlv.parse(entry.value)
            val aid = Tlv.find(inner, 0x4F)?.value ?: return@mapNotNull null
            val label = Tlv.find(inner, 0x50)?.value
                ?.let { String(it, Charsets.US_ASCII).trim() }
                ?.ifBlank { null }
            App(aid, label)
        }
    }

    // -------------------------------------------------------------- per issuer

    private fun tryReadApplication(
        raw: (ByteArray) -> ByteArray,
        app: App,
        trace: Trace
    ): Result? {
        val which = app.label ?: "app"

        val select = exchange(raw, selectAid(app.aid), trace, "SELECT ${hex(app.aid)}")
        if (!select.ok) return null

        val accumulator = Accumulator()
        extractIssuer(select.data)?.let { (label, url) -> accumulator.setIssuer(label, url) }

        val pdol = extractPdol(select.data)
        var gpoStatus = exchange(raw, gpo(buildPdolData(pdol)), trace, "GPO $which pdol=${pdol.size}B")

        if (!gpoStatus.ok) {
            // A card that rejects our terminal data will usually accept an
            // empty PDOL. Re-select first: GPO is only valid straight after.
            exchange(raw, selectAid(app.aid), trace, "re-SELECT ${hex(app.aid)}")
            gpoStatus = exchange(raw, gpo(ByteArray(0)), trace, "GPO $which no-pdol")
        }
        if (!gpoStatus.ok) return null

        extractAfl(gpoStatus.data)?.let { readAfl(raw, it, accumulator, trace) }
        if (!accumulator.isComplete()) sweep(raw, accumulator, trace)

        trace.add(
            "$which: pan=${if (accumulator.hasPan()) "yes" else "no"} " +
                "expiry=${if (accumulator.hasExpiry()) "yes" else "no"} " +
                "name=${if (accumulator.hasName()) "yes" else "no"} " +
                "issuer=${if (accumulator.hasIssuer()) "yes" else "no"}"
        )
        return accumulator.toResult(app.label, trace.text())    }

    private fun extractPdol(selectResponse: ByteArray): ByteArray {
        val fci = Tlv.find(Tlv.parse(selectResponse), 0x6F) ?: return ByteArray(0)
        val proprietary = Tlv.find(Tlv.parse(fci.value), 0xA5) ?: return ByteArray(0)
        return Tlv.find(Tlv.parse(proprietary.value), 0x9F38)?.value ?: ByteArray(0)
    }

    /** Bank-ish hints that live in the AID's FCI: 9F12 preferred name, 5F50 issuer URL. */
    private fun extractIssuer(selectResponse: ByteArray): Pair<String?, String?>? {
        val fci = Tlv.find(Tlv.parse(selectResponse), 0x6F) ?: return null
        val proprietary = Tlv.find(Tlv.parse(fci.value), 0xA5) ?: return null
        val entries = Tlv.parse(proprietary.value)
        val label = Tlv.find(entries, 0x9F12)?.value?.let { ascii(it) }
        val url = Tlv.find(entries, 0x5F50)?.value?.let { ascii(it) }
        return label to url
    }

    private fun extractAfl(gpoResponse: ByteArray): ByteArray? {
        val top = Tlv.parse(gpoResponse)
        Tlv.find(top, 0x77)?.let { template ->
            return Tlv.find(Tlv.parse(template.value), 0x94)?.value
        }
        // Format 1: AIP (2 bytes) followed by the AFL.
        Tlv.find(top, 0x80)?.let { template ->
            if (template.value.size > 2) return template.value.copyOfRange(2, template.value.size)
        }
        return null
    }

    private fun readAfl(
        raw: (ByteArray) -> ByteArray,
        afl: ByteArray,
        accumulator: Accumulator,
        trace: Trace
    ) {
        var i = 0
        while (i + 3 < afl.size) {
            val sfi = afl[i].toInt() and 0xFF
            val first = afl[i + 1].toInt() and 0xFF
            val last = afl[i + 2].toInt() and 0xFF
            if (sfi in 1..30 && first in 1..16 && last >= first) {
                var record = first
                while (record <= last && record <= 16) {
                    readOneRecord(raw, sfi, record, accumulator, trace)
                    if (accumulator.isComplete()) return
                    record++
                }
            }
            i += 4
        }
    }

    /** Cards with a broken AFL still usually answer on the low records. */
    private fun sweep(
        raw: (ByteArray) -> ByteArray,
        accumulator: Accumulator,
        trace: Trace
    ) {
        trace.add("sweeping records")
        for (sfi in 1..10) {
            for (record in 1..6) {
                readOneRecord(raw, sfi, record, accumulator, trace)
                if (accumulator.isComplete()) return
            }
        }
    }

    private fun readOneRecord(
        raw: (ByteArray) -> ByteArray,
        sfi: Int,
        record: Int,
        accumulator: Accumulator,
        trace: Trace
    ) {
        val status = exchange(raw, readRecord(sfi, record), trace, "READ $sfi/$record")
        if (!status.ok || status.data.isEmpty()) return
        accumulator.merge(Tlv.parse(status.data))
    }

    // -------------------------------------------------------------- accumulation

    internal class Accumulator {
        private var pan = ""
        private var month = 0
        private var year = 0
        private var holder: String? = null
        private var issuerLabel: String? = null
        private var issuerUrl: String? = null

        fun hasPan(): Boolean = pan.isNotEmpty()
        fun hasExpiry(): Boolean = month in 1..12 && year in 2000..2100
        fun hasName(): Boolean = !holder.isNullOrBlank()
        fun hasIssuer(): Boolean = issuerLabel != null || issuerUrl != null

        fun setIssuer(label: String?, url: String?) {
            if (issuerLabel == null) issuerLabel = label
            if (issuerUrl == null) issuerUrl = url
        }
        fun isComplete(): Boolean = hasPan() && hasExpiry()

        fun merge(entries: List<TlvEntry>) {
            for (entry in entries) {
                when (entry.tag) {
                    0x70, 0x77 -> merge(Tlv.parse(entry.value))
                    0x57 -> parseTrack2(entry.value)
                    0x5A -> if (pan.isEmpty()) {
                        val digits = bcdDigits(entry.value).trimEnd('F')
                        if (digits.length >= 12) pan = digits
                    }
                    0x5F24 -> parseExpiry(entry.value)
                    0x9F12 -> if (issuerLabel == null) issuerLabel = ascii(entry.value)
                    0x5F50 -> if (issuerUrl == null) issuerUrl = ascii(entry.value)
                    0x56 -> if (holder == null) holder = parseTrack1Name(entry.value)
                    0x5F20 -> if (holder == null) {
                        holder = String(entry.value, Charsets.US_ASCII)
                            .replace('\u0000', ' ')
                            .trim()
                            .ifBlank { null }
                    }
                }
            }
        }

        private fun parseTrack2(value: ByteArray) {
            val nibbles = nibbles(value)
            val separator = nibbles.indexOf('D')

            if (pan.isEmpty()) {
                val candidate = if (separator > 0) {
                    nibbles.substring(0, separator)
                } else {
                    nibbles.takeWhile { it.isDigit() }
                }
                if (candidate.length >= 12) pan = candidate
            }

            if (separator > 0 && separator + 5 <= nibbles.length) {
                val yy = nibbles.substring(separator + 1, separator + 3).toIntOrNull()
                val mm = nibbles.substring(separator + 3, separator + 5).toIntOrNull()
                if (yy != null) year = 2000 + yy
                if (mm != null && mm in 1..12) month = mm
            }
        }

        private fun parseExpiry(value: ByteArray) {
            if (hasExpiry()) return
            val digits = bcdDigits(value)
            if (digits.length < 4) return
            val yy = digits.substring(0, 2).toIntOrNull() ?: return
            val mm = digits.substring(2, 4).toIntOrNull() ?: return
            if (mm in 1..12) {
                year = 2000 + yy
                month = mm
            }
        }

        /** Track 1 equivalent data: "B<pan>^<name>^<extra>". */
        private fun parseTrack1Name(value: ByteArray): String? {
            val text = String(value, Charsets.US_ASCII).replace('\u0000', ' ')
            val first = text.indexOf('^')
            if (first < 0) return null
            val second = text.indexOf('^', first + 1)
            if (second < 0) return null
            return text.substring(first + 1, second).trim().ifBlank { null }
        }

        fun toResult(label: String?, trace: String): Result? {
            if (pan.isEmpty()) return null
            return Result(
                pan = pan,
                expiryMonth = if (month in 1..12) month else 0,
                expiryYear = if (year in 2000..2100) year else 0,
                holderName = holder,
                label = label,
                issuerLabel = issuerLabel,
                issuerUrl = issuerUrl,
                trace = trace
            )
        }
    }

    // -------------------------------------------------------------------- APDUs

    private fun selectPpse(): ByteArray =
        byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, PPSE.size.toByte()) + PPSE + byteArrayOf(0x00)

    private fun selectAid(aid: ByteArray): ByteArray =
        byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, aid.size.toByte()) + aid + byteArrayOf(0x00)

    private fun gpo(pdolData: ByteArray): ByteArray =
        byteArrayOf(
            0x80.toByte(), 0xA8.toByte(), 0x00, 0x00,
            (pdolData.size + 2).toByte(), 0x83.toByte(), pdolData.size.toByte()
        ) + pdolData + byteArrayOf(0x00)

    private fun readRecord(sfi: Int, record: Int): ByteArray = byteArrayOf(
        0x00, 0xB2.toByte(), record.toByte(), ((sfi shl 3) or 0x04).toByte(), 0x00
    )

    private fun exchange(
        raw: (ByteArray) -> ByteArray,
        apdu: ByteArray,
        trace: Trace,
        label: String
    ): Status {
        var response = send(raw, apdu, trace, label)
        if (response.size < 2) {
            trace.add("$label: short response (${response.size}B)")
            throw CardMovedException(trace.text())
        }

        var sw = statusOf(response)
        if (sw shr 8 == 0x61) {
            val le = (sw and 0xFF).toByte()
            response = send(
                raw,
                byteArrayOf(0x00, 0xC0.toByte(), 0x00, 0x00, le),
                trace,
                "$label (GET RESPONSE)"
            )
            if (response.size < 2) throw CardMovedException(trace.text())
            sw = statusOf(response)
        }

        val data = response.copyOfRange(0, response.size - 2)
        trace.add("$label: SW=%04X len=%d".format(sw, data.size))
        return Status(data, sw)
    }

    /**
     * Any exception out of `transceive` is a transport failure: the link is
     * gone. APDU-level rejections come back as status words, never exceptions,
     * so continuing after one of these would just fail every remaining APDU.
     */
    private fun send(
        raw: (ByteArray) -> ByteArray,
        apdu: ByteArray,
        trace: Trace,
        label: String
    ): ByteArray = try {
        raw(apdu)
    } catch (t: Exception) {
        val suffix = t.message?.let { ": $it" } ?: ""
        trace.add("$label: ${t.javaClass.simpleName}$suffix")
        throw CardMovedException(trace.text())
    }

    private fun statusOf(response: ByteArray): Int {
        if (response.size < 2) throw IOException("Short response from card")
        return ((response[response.size - 2].toInt() and 0xFF) shl 8) or
            (response[response.size - 1].toInt() and 0xFF)
    }

    // --------------------------------------------------------------------- PDOL

    private fun buildPdolData(pdol: ByteArray): ByteArray {
        if (pdol.isEmpty()) return ByteArray(0)

        val out = ByteArrayOutputStream()
        var i = 0
        while (i + 1 < pdol.size) {
            var tag = pdol[i].toInt() and 0xFF
            i++
            if (tag and 0x1F == 0x1F) {
                if (i >= pdol.size) break
                tag = (tag shl 8) or (pdol[i].toInt() and 0xFF)
                i++
            }
            if (i >= pdol.size) break
            val length = pdol[i].toInt() and 0xFF
            i++
            out.write(pdolValue(tag, length))
        }
        return out.toByteArray()
    }

    /**
     * Terminal-side PDOL values. A card that is only being read rarely inspects
     * them, but every field must be present with the exact requested length or
     * GPO fails with 6700/6985.
     */
    private fun pdolValue(tag: Int, length: Int): ByteArray {
        val raw = when (tag) {
            0x9F37 -> Random.nextBytes(length)          // unpredictable number
            0x9F02, 0x9F03 -> ByteArray(length)          // amounts
            0x9A -> {                                    // transaction date YYMMDD
                val now = Calendar.getInstance()
                byteArrayOf(
                    (now.get(Calendar.YEAR) % 100).toByte(),
                    (now.get(Calendar.MONTH) + 1).toByte(),
                    now.get(Calendar.DAY_OF_MONTH).toByte()
                )
            }
            0x9F21 -> {                                  // transaction time HHMMSS
                val now = Calendar.getInstance()
                byteArrayOf(
                    now.get(Calendar.HOUR_OF_DAY).toByte(),
                    now.get(Calendar.MINUTE).toByte(),
                    now.get(Calendar.SECOND).toByte()
                )
            }
            0x5F2A, 0x9F1A -> byteArrayOf(0x03, 0x56)    // INR currency / country
            0x9C -> byteArrayOf(0x00)                    // purchase
            0x9F35 -> byteArrayOf(0x22)                  // attended terminal
            0x9F33 -> byteArrayOf(0xE0.toByte(), 0xF8.toByte(), 0xC8.toByte())
            0x9F40 -> byteArrayOf(0xF0.toByte(), 0x00, 0xF0.toByte(), 0xA0.toByte(), 0x01)
            0x9F66 -> byteArrayOf(0x36, 0x00, 0x00, 0x00)
            0x95 -> ByteArray(5)                         // TVR
            0x9F34 -> byteArrayOf(0x3F, 0x00, 0x00)      // CVM results
            0x9F09 -> byteArrayOf(0x00, 0x03)            // app version
            else -> ByteArray(length)
        }
        return when {
            raw.size == length -> raw
            raw.size > length -> raw.copyOf(length)
            else -> raw + ByteArray(length - raw.size)
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun hex(value: ByteArray): String = buildString {        for (byte in value) {
            append(HEX[(byte.toInt() shr 4) and 0x0F])
            append(HEX[byte.toInt() and 0x0F])
        }
    }

    private fun ascii(value: ByteArray): String? =
        String(value, Charsets.US_ASCII)
            .replace('\u0000', ' ')
            .trim()
            .ifBlank { null }

    private fun nibbles(value: ByteArray): String = hex(value)

    private fun bcdDigits(value: ByteArray): String = buildString {
        for (byte in value) {
            append(((byte.toInt() shr 4) and 0x0F).toString())
            append((byte.toInt() and 0x0F).toString())
        }
    }

    private const val HEX = "0123456789ABCDEF"

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { index ->
            ((Character.digit(hex[index * 2], 16) shl 4) or
                Character.digit(hex[index * 2 + 1], 16)).toByte()
        }
}
