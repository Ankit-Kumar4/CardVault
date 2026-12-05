package com.ankit.cardvault.autofill

import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * A small ring buffer of what the autofill service actually did, shown from the
 * “Autofill diagnostics” menu item. Without this, “no suggestion appeared” is
 * impossible to tell apart from “the service is not enabled”.
 */
object AutofillDiagnostics {

    private const val MAX_ENTRIES = 40
    private val lines = ArrayDeque<String>()
    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized
    fun record(line: String) {
        lines.addLast("${stamp.format(Date())}  $line")
        while (lines.size > MAX_ENTRIES) lines.removeFirst()
    }

    @Synchronized
    fun dump(): String = lines.joinToString("\n").ifBlank {
        "No fill requests recorded yet.\n\nOpen a card form in another app, then come back here."
    }

    @Synchronized
    fun clear() = lines.clear()
}
