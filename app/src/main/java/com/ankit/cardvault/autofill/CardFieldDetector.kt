package com.ankit.cardvault.autofill

import android.app.assist.AssistStructure
import android.view.View
import android.view.autofill.AutofillId

/**
 * The set of fields on screen that we were able to recognise as a card form.
 * Any slot may be null when the form does not have that field.
 */
class CardFields {
    var number: AutofillId? = null
    var expiryMonth: AutofillId? = null
    var expiryYear: AutofillId? = null
    var expiryDate: AutofillId? = null
    var expiryDay: AutofillId? = null
    var securityCode: AutofillId? = null
    var holderName: AutofillId? = null

    val hasAny: Boolean
        get() = number != null || expiryMonth != null || expiryYear != null ||
            expiryDate != null || expiryDay != null || securityCode != null ||
            holderName != null

    /** We only offer a fill when we saw at least a number or an expiry field. */
    val worthFilling: Boolean
        get() = number != null || expiryDate != null ||
            (expiryMonth != null && expiryYear != null)

    /** Short description used by the diagnostics screen. */
    fun describe(): String = buildString {
        if (number != null) append("number ")
        if (expiryDate != null) append("expiry ")
        if (expiryMonth != null && expiryYear != null) append("month+year ")
        if (securityCode != null) append("cvv ")
        if (holderName != null) append("name ")
    }.trim().ifBlank { "none" }

    internal fun assign(kind: Kind, id: AutofillId) {
        when (kind) {
            Kind.NUMBER -> if (number == null) number = id
            Kind.EXP_MONTH -> if (expiryMonth == null) expiryMonth = id
            Kind.EXP_YEAR -> if (expiryYear == null) expiryYear = id
            Kind.EXP_DATE -> if (expiryDate == null) expiryDate = id
            Kind.EXP_DAY -> if (expiryDay == null) expiryDay = id
            Kind.CVV -> if (securityCode == null) securityCode = id
            Kind.NAME -> if (holderName == null) holderName = id
        }
    }

    enum class Kind { NUMBER, EXP_MONTH, EXP_YEAR, EXP_DATE, EXP_DAY, CVV, NAME }
}

/**
 * Heuristics that turn an [AssistStructure] into a [CardFields].
 *
 * The strongest signal is the standard autofill hint. When that is missing we
 * look at the view id / hint / content description / WebView attributes.
 *
 * Text is normalised first: lowercase, and every run of non-alphanumeric
 * characters collapsed to a space. That matters because Android view ids are
 * usually snake_case (`card_number`, `security_code`, `exp_month`), while
 * camelCase ids (`cardNumber`) and hyphenated HTML names (`cc-number`) are just
 * as common. Matching the raw string missed all of the snake_case ones.
 */
object CardFieldDetector {

    private val SEPARATORS = Regex("[^a-z0-9]+")

    private val NUMBER = Regex(
        """(card\s*num(ber)?|card\s*no\b|cc\s*num(ber)?|cc\s*no\b|credit\s*card|cardnumber|ccnumber|\bpan\b)"""
    )
    private val CVV = Regex(
        """(\bcvv\b|\bcvc\b|\bcsc\b|\bcvn\b|\bcid\b|cvv\s*2|cvc\s*2|security\s*code|card\s*verification|verification\s*(code|value))"""
    )
    private val EXP_MONTH = Regex(
        """(exp\w*\s*month|month\s*(of\s*)?exp\w*|cc\s*exp\s*month)"""
    )
    private val EXP_YEAR = Regex(
        """(exp\w*\s*year|year\s*(of\s*)?exp\w*|cc\s*exp\s*year)"""
    )
    private val EXP_DATE = Regex(
        """(exp\w*|valid\s*(thru|until|through)|mm\s*(yy|yyyy)|cc\s*exp)"""
    )
    private val NAME = Regex(
        """(card\s*holder|cardholder|name\s*on\s*(the\s*)?card|cc\s*name|holder\s*name)"""
    )

    fun detect(structure: AssistStructure): CardFields {
        val fields = CardFields()
        for (i in 0 until structure.windowNodeCount) {
            val root = structure.getWindowNodeAt(i).rootViewNode ?: continue
            walk(root, fields)
        }
        return fields
    }

    private fun walk(node: AssistStructure.ViewNode, fields: CardFields) {
        val id = node.autofillId
        if (id != null && node.visibility == View.VISIBLE) {
            val kind = classify(node)
            if (kind != null) fields.assign(kind, id)
        }
        for (i in 0 until node.childCount) {
            walk(node.getChildAt(i), fields)
        }
    }

    private fun classify(node: AssistStructure.ViewNode): CardFields.Kind? {
        node.autofillHints?.forEach { hint ->
            when (hint) {
                View.AUTOFILL_HINT_CREDIT_CARD_NUMBER -> return CardFields.Kind.NUMBER
                View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_DATE -> return CardFields.Kind.EXP_DATE
                View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_MONTH -> return CardFields.Kind.EXP_MONTH
                View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_YEAR -> return CardFields.Kind.EXP_YEAR
                View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_DAY -> return CardFields.Kind.EXP_DAY
                View.AUTOFILL_HINT_CREDIT_CARD_SECURITY_CODE -> return CardFields.Kind.CVV
            }
        }

        val raw = buildString {
            node.idEntry?.let { append(it).append(' ') }
            node.hint?.let { append(it).append(' ') }
            node.contentDescription?.let { append(it).append(' ') }
            node.htmlInfo?.let { html ->
                append(html.tag).append(' ')
                html.attributes?.forEach { pair ->
                    append(pair.first).append('=').append(pair.second).append(' ')
                }
            }
        }

        return kindFor(raw)
    }

    /** Pure-text classification, kept separate so it can be unit tested. */
    internal fun kindFor(raw: String): CardFields.Kind? {
        val text = normalize(raw)
        if (text.isEmpty()) return null

        // Order matters: "security code" must win over the generic "card"
        // match, and "exp month" over the plain "exp" match.
        return when {
            CVV.containsMatchIn(text) -> CardFields.Kind.CVV
            EXP_MONTH.containsMatchIn(text) -> CardFields.Kind.EXP_MONTH
            EXP_YEAR.containsMatchIn(text) -> CardFields.Kind.EXP_YEAR
            NUMBER.containsMatchIn(text) -> CardFields.Kind.NUMBER
            EXP_DATE.containsMatchIn(text) -> CardFields.Kind.EXP_DATE
            NAME.containsMatchIn(text) -> CardFields.Kind.NAME
            else -> null
        }
    }

    internal fun normalize(raw: String): String =
        raw.lowercase().replace(SEPARATORS, " ").trim()
}
