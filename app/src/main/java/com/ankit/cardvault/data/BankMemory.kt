package com.ankit.cardvault.data

import android.content.Context

/**
 * Remembers which bank a BIN belongs to.
 *
 * Only the first six digits of the PAN are stored — that is the public issuer
 * identifier, not the account number — so this cannot be used to identify a
 * card, but it means you type "HDFC Bank" once and every later HDFC card is
 * recognised automatically.
 */
object BankMemory {

    private const val PREFS = "cardvault_bin_banks"
    private const val MIN_PREFIX = 6

    private fun iin(pan: String): String? {
        val digits = pan.filter { it.isDigit() }
        return if (digits.length >= MIN_PREFIX) digits.substring(0, MIN_PREFIX) else null
    }

    fun remember(context: Context, pan: String, bank: String) {
        val key = iin(pan) ?: return
        if (bank.isBlank()) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(key, bank.trim())
            .apply()
    }

    fun recall(context: Context, pan: String): String? {
        val key = iin(pan) ?: return null
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key, null)
            ?.takeIf { it.isNotBlank() }
    }
}
