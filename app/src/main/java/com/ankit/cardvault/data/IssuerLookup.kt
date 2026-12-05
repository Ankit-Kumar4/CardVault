package com.ankit.cardvault.data

/**
 * Best-effort issuer (bank) name.
 *
 * EMV has no standard "bank name" tag, so the sources are, strongest first:
 *  1. what the user told us for this BIN ([BankMemory]),
 *  2. `5F50` Issuer URL      (ASCII, e.g. "www.hdfcbank.com"),
 *  3. `9F12` Application Preferred Name,
 *  4. the bundled BIN table  ([BinDatabase]).
 *
 * Product-only labels such as "VISA CREDIT" are rejected rather than returned
 * as a bank.
 */
object IssuerLookup {

    /** Longest first so "au small finance" wins over a shorter accidental hit. */
    private val KEYWORDS: List<Pair<String, String>> = listOf(
        "au small finance" to "AU Small Finance Bank",
        "standard chartered" to "Standard Chartered",
        "bank of baroda" to "Bank of Baroda",
        "punjab national" to "Punjab National Bank",
        "union bank" to "Union Bank of India",
        "american express" to "American Express",
        "indusind" to "IndusInd Bank",
        "federal bank" to "Federal Bank",
        "idfc" to "IDFC FIRST Bank",
        "state bank" to "State Bank of India",
        "canara" to "Canara Bank",
        "yes bank" to "Yes Bank",
        "kotak" to "Kotak Mahindra Bank",
        "hdfc" to "HDFC Bank",
        "icici" to "ICICI Bank",
        "axis" to "Axis Bank",
        "rbl" to "RBL Bank",
        "hsbc" to "HSBC",
        "citibank" to "Citibank",
        "sbi" to "State Bank of India",
        "amex" to "American Express"
    )

    /** Words that describe the product, not the bank. */
    private val GENERIC = setOf(
        "visa", "mastercard", "maestro", "rupay", "amex", "credit", "debit",
        "electron", "platinum", "signature", "infinite", "world", "classic",
        "gold", "card", "bank", "the", "and"
    )

    fun fromUrl(url: String?): String? {
        val text = url?.lowercase() ?: return null
        if (text.isBlank()) return null
        return KEYWORDS.firstOrNull { text.contains(it.first) }?.second
    }

    fun fromPreferredName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val name = raw.trim().replace(Regex("\\s+"), " ")
        val lower = name.lowercase()

        KEYWORDS.firstOrNull { lower.contains(it.first) }?.let { return it.second }

        // "VISA CREDIT", "MASTERCARD", "PLATINUM DEBIT" are not a bank.
        val words = lower.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return null
        if (words.all { word -> GENERIC.any { it == word } }) return null

        return name
    }

    /**
     * What to prefill as the bank after an NFC scan.
     *
     * @param binBank result of [BinDatabase.bankFor]
     * @param learned result of [BankMemory.recall] — the user's own correction
     */
    fun suggest(
        issuerUrl: String?,
        preferredName: String?,
        binBank: String?,
        learned: String?
    ): String? {
        if (!learned.isNullOrBlank()) return learned
        return fromUrl(issuerUrl)
            ?: fromPreferredName(preferredName)
            ?: binBank?.takeIf { it.isNotBlank() }
    }
}
