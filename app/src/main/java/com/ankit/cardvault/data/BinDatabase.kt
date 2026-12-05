package com.ankit.cardvault.data

import android.content.Context

/**
 * Offline BIN/IIN → bank lookup.
 *
 * The bundled table is the Indian subset of the open binlist dataset (CC BY 4.0,
 * see assets/NOTICE-bin-data.txt): ~9k six-digit issuer ranges across ~500
 * banks. Only public issuer prefixes are stored, never account numbers.
 *
 * It is best-effort: ranges get reassigned and new ones are issued constantly.
 * A miss simply returns null, and the bank the user picks is remembered by
 * [BankMemory], which always wins over this table.
 */
object BinDatabase {

    private const val ASSET = "bins_in.txt"

    @Volatile
    private var table: Map<String, String>? = null

    fun bankFor(context: Context, pan: String?): String? {
        val digits = pan?.filter { it.isDigit() } ?: return null
        if (digits.length < 6) return null
        return load(context)[digits.substring(0, 6)]
    }

    internal fun size(context: Context): Int = load(context).size

    @Synchronized
    private fun load(context: Context): Map<String, String> {
        table?.let { return it }

        val loaded = HashMap<String, String>(12_000)
        try {
            context.applicationContext.assets.open(ASSET).bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val tab = line.indexOf('\t')
                    if (tab in 1 until line.length - 1) {
                        loaded[line.substring(0, tab)] = line.substring(tab + 1).trim()
                    }
                }
            }
        } catch (_: Exception) {
            // A missing or unreadable asset just means no automatic bank name.
        }

        table = loaded
        return loaded
    }
}
