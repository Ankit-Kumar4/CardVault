package com.ankit.cardvault.data

import org.json.JSONObject
import java.util.UUID

data class Card(
    val id: String = UUID.randomUUID().toString(),
    var nickname: String = "",
    /** Issuing bank, e.g. "HDFC Bank". Empty when unknown. */
    var bank: String = "",
    var holderName: String = "",
    /** Digits only, never spaces. */
    var number: String = "",
    /** 1..12 */
    var expiryMonth: Int = 1,
    /** Full four digit year, e.g. 2029 */
    var expiryYear: Int = 2030,
    var cvv: String = ""
) {
    val brand: CardBrand get() = CardBrand.of(number)
    val last4: String get() = number.takeLast(4)
    val masked: String get() = "•••• •••• •••• $last4"
    val expiryMmYy: String get() = "%02d/%02d".format(expiryMonth, expiryYear % 100)

    fun displayName(): String = when {
        nickname.isNotBlank() -> nickname
        bank.isNotBlank() -> bank
        else -> "${brand.label} •••• $last4"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("nickname", nickname)
        put("bank", bank)
        put("holderName", holderName)
        put("number", number)
        put("expiryMonth", expiryMonth)
        put("expiryYear", expiryYear)
        put("cvv", cvv)
    }

    companion object {
        fun fromJson(o: JSONObject): Card = Card(
            id = o.optString("id", UUID.randomUUID().toString()),
            nickname = o.optString("nickname", ""),
            bank = o.optString("bank", ""),
            holderName = o.optString("holderName", ""),
            number = o.optString("number", ""),
            expiryMonth = o.optInt("expiryMonth", 1),
            expiryYear = o.optInt("expiryYear", 2030),
            cvv = o.optString("cvv", "")
        )
    }
}
