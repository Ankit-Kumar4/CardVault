package com.ankit.cardvault.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the card vault with an AES-256-GCM key held in the Android Keystore.
 *
 * The key material never leaves the keystore (hardware-backed where the device
 * supports it), so a copy of [filesDir]/cards.enc on another device is useless.
 *
 * Note: the key does not require user authentication, because the autofill
 * service must be able to decrypt while another app is in the foreground.
 * The vault is therefore only as protected as the unlocked device.
 */
object SecureStore {

    private const val ALIAS = "cardvault_master_key_v1"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val VERSION: Byte = 1

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Synchronized
    private fun key(): SecretKey {
        val ks = keyStore()
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(plain: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plain)

        val out = ByteArray(1 + IV_LEN + cipherText.size)
        out[0] = VERSION
        System.arraycopy(iv, 0, out, 1, IV_LEN)
        System.arraycopy(cipherText, 0, out, 1 + IV_LEN, cipherText.size)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): ByteArray {
        val all = Base64.decode(encoded, Base64.NO_WRAP)
        require(all.size > 1 + IV_LEN + 16) { "ciphertext too short" }
        val iv = all.copyOfRange(1, 1 + IV_LEN)
        val cipherText = all.copyOfRange(1 + IV_LEN, all.size)

        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }
}
