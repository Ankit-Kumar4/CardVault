package com.ankit.cardvault.data

/**
 * Cardholder name as stored on the chip (EMV tag 5F20).
 *
 * The encoding is ISO/IEC 7813: uppercase letters, a `0x2F` ('/') separator
 * between name fields, surname first — e.g. `DOE/JOHN` or `O'BRIEN/MARY-JANE`.
 * The tag is optional, so plenty of contactless cards simply do not carry it.
 */
object CardHolderName {

    fun normalizeEmv(raw: String): String {
        val cleaned = raw
            .replace('\u0000', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return ""

        val parts = cleaned.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""

        val ordered = if (parts.size >= 2) parts.reversed().joinToString(" ") else parts[0]

        return ordered.split(' ')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { titleCase(it) }
    }

    private fun titleCase(word: String): String = buildString {
        var atWordStart = true
        for (ch in word.lowercase()) {
            when {
                atWordStart && ch.isLetter() -> {
                    append(ch.uppercaseChar())
                    atWordStart = false
                }
                else -> {
                    append(ch)
                    if (ch == '\'' || ch == '-') atWordStart = true
                }
            }
        }
    }
}
