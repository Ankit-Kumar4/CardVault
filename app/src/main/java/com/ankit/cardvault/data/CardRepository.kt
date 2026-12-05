package com.ankit.cardvault.data

import android.content.Context
import android.util.Log
import org.json.JSONArray
import java.io.File

/**
 * Single source of truth for stored cards. The whole vault is one encrypted
 * blob so that a partially written file can never leak plaintext.
 */
class CardRepository private constructor(context: Context) {

    private val file = File(context.applicationContext.filesDir, "cards.enc")
    private val lock = Any()
    private var cache: MutableList<Card>? = null

    /** Set when the on-disk vault exists but cannot be decrypted. */
    @Volatile
    var loadError: String? = null
        private set

    fun all(): List<Card> = synchronized(lock) { load().sortedBy { it.nickname.lowercase() } }

    fun find(id: String): Card? = synchronized(lock) { load().firstOrNull { it.id == id } }

    fun add(card: Card) = synchronized(lock) {
        val list = load().toMutableList()
        list.add(card)
        persist(list)
    }

    fun update(card: Card) = synchronized(lock) {
        val list = load().toMutableList()
        val index = list.indexOfFirst { it.id == card.id }
        if (index >= 0) {
            list[index] = card
            persist(list)
        } else {
            list.add(card)
            persist(list)
        }
    }

    fun delete(id: String) = synchronized(lock) {
        val list = load().toMutableList()
        if (list.removeAll { it.id == id }) persist(list)
    }

    private fun load(): MutableList<Card> {
        cache?.let { return it }

        val list = mutableListOf<Card>()
        if (file.exists()) {
            try {
                val json = String(SecureStore.decrypt(file.readText()), Charsets.UTF_8)
                val array = JSONArray(json)
                for (i in 0 until array.length()) {
                    list.add(Card.fromJson(array.getJSONObject(i)))
                }
            } catch (t: Throwable) {
                loadError = t.message ?: t.javaClass.simpleName
                Log.e("CardRepository", "Unable to decrypt card vault", t)
            }
        }
        cache = list
        return list
    }

    private fun persist(list: List<Card>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }

        val encrypted = SecureStore.encrypt(array.toString().toByteArray(Charsets.UTF_8))
        val tmp = File(file.parentFile, "cards.enc.tmp")
        tmp.writeText(encrypted)
        if (!tmp.renameTo(file)) {
            file.writeText(encrypted)
            tmp.delete()
        }
        cache = list.toMutableList()
        loadError = null
    }

    companion object {
        @Volatile
        private var INSTANCE: CardRepository? = null

        fun get(context: Context): CardRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: CardRepository(context).also { INSTANCE = it }
            }
    }
}
