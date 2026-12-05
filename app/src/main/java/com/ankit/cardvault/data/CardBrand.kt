package com.ankit.cardvault.data

/**
 * Brand detection + display formatting for card numbers.
 */
enum class CardBrand(val label: String) {
    VISA("Visa"),
    MASTERCARD("Mastercard"),
    AMEX("American Express"),
    DISCOVER("Discover"),
    DINERS("Diners Club"),
    JCB("JCB"),
    UNIONPAY("UnionPay"),
    RUPAY("RuPay"),
    UNKNOWN("Card");

    /** Short form used on the card face. */
    val shortLabel: String
        get() = when (this) {
            AMEX -> "AMEX"
            UNKNOWN -> "CARD"
            else -> label.uppercase()
        }

    companion object {
        fun of(number: String): CardBrand {
            val n = number.filter { it.isDigit() }
            if (n.isEmpty()) return UNKNOWN

            if (n.startsWith("4")) return VISA
            if (n.startsWith("34") || n.startsWith("37")) return AMEX

            if (n.length >= 4) {
                val four = n.substring(0, 4).toIntOrNull()
                if (four != null && four in 2221..2720) return MASTERCARD
            }
            if (n.length >= 2) {
                val two = n.substring(0, 2).toIntOrNull()
                if (two != null && two in 51..55) return MASTERCARD
            }

            // RuPay's 6521/6522 must be checked before Discover's broad "65".
            if (n.startsWith("6011")) return DISCOVER
            if (n.startsWith("6521") || n.startsWith("6522")) return RUPAY
            if (n.startsWith("65")) return DISCOVER
            if (n.startsWith("62")) return UNIONPAY
            if (n.startsWith("60") || n.startsWith("508")) return RUPAY

            if (n.length >= 3) {
                val three = n.substring(0, 3).toIntOrNull()
                if (three != null && three in 644..649) return DISCOVER
                if (three != null && three in 300..305) return DINERS
            }
            if (n.startsWith("36") || n.startsWith("38")) return DINERS

            if (n.length >= 4) {
                val four = n.substring(0, 4).toIntOrNull()
                if (four != null && four in 3528..3589) return JCB
            }
            return UNKNOWN
        }

        /** Groups digits the way the brand is normally printed. */
        fun format(number: String, brand: CardBrand): String {
            val n = number.filter { it.isDigit() }
            val groups = when (brand) {
                AMEX -> intArrayOf(4, 6, 5)
                DINERS -> intArrayOf(4, 6, 4)
                else -> intArrayOf(4, 4, 4, 4, 3)
            }
            val sb = StringBuilder()
            var idx = 0
            for ((gi, size) in groups.withIndex()) {
                if (idx >= n.length) break
                if (gi > 0) sb.append(' ')
                val end = minOf(idx + size, n.length)
                sb.append(n, idx, end)
                idx = end
            }
            if (idx < n.length) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(n, idx, n.length)
            }
            return sb.toString()
        }
    }
}

/** Standard Luhn checksum used to catch typos before saving. */
object Luhn {
    fun isValid(number: String): Boolean {
        val digits = number.filter { it.isDigit() }
        if (digits.length < 12 || digits.length > 19) return false
        var sum = 0
        var double = false
        for (i in digits.length - 1 downTo 0) {
            var d = digits[i] - '0'
            if (double) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            double = !double
        }
        return sum % 10 == 0
    }
}
