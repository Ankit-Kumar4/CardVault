package com.ankit.cardvault.nfc

/** A single BER-TLV element: a numeric tag and its raw value. */
data class TlvEntry(val tag: Int, val value: ByteArray)

/**
 * Minimal BER-TLV parser, which is all EMV needs. Tags may be one or two bytes
 * (an `F` in the low five bits of the first byte signals a second tag byte) and
 * lengths may be short form or `0x81`/`0x82` long form.
 */
object Tlv {

    fun parse(data: ByteArray): List<TlvEntry> {
        val out = ArrayList<TlvEntry>()
        var i = 0
        while (i < data.size) {
            var tag = data[i].toInt() and 0xFF
            i++
            if (tag and 0x1F == 0x1F) {
                if (i >= data.size) break
                tag = (tag shl 8) or (data[i].toInt() and 0xFF)
                i++
            }
            if (i >= data.size) break

            var length = data[i].toInt() and 0xFF
            i++
            if (length and 0x80 != 0) {
                val count = length and 0x7F
                length = 0
                var k = 0
                while (k < count && i < data.size) {
                    length = (length shl 8) or (data[i].toInt() and 0xFF)
                    i++
                    k++
                }
            }

            if (i > data.size) break
            val end = minOf(i + length, data.size)
            out.add(TlvEntry(tag, data.copyOfRange(i, end)))
            i = end
        }
        return out
    }

    fun find(entries: List<TlvEntry>, tag: Int): TlvEntry? = entries.firstOrNull { it.tag == tag }

    fun findAll(entries: List<TlvEntry>, tag: Int): List<TlvEntry> = entries.filter { it.tag == tag }
}
