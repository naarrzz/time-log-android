package com.narzalcaide.timelog

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The token that can only save taps (see TapSender). Kept encrypted with a key that never leaves Android's Keystore, and
 * left out of backups (backup_rules.xml), since no other phone could read it. Gone on sign out.
 */
object PhoneToken {
    const val PREFS = "phone"
    private const val KEY = "token"
    private const val ALIAS = "phone-token"
    private const val CIPHER = "AES/GCM/NoPadding"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized fun load(c: Context): String? {
        val saved = prefs(c).getString(KEY, null) ?: return null
        return try {
            val (iv, text) = saved.split('.').map { Base64.decode(it, Base64.NO_WRAP) }
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(text))
        } catch (_: GeneralSecurityException) {
            delete(c); null   // the key is gone or changed: the page gives a new token
        } catch (_: IllegalArgumentException) {
            delete(c); null
        }
    }

    @Synchronized fun save(c: Context, token: String) {
        try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val text = cipher.doFinal(token.toByteArray())
            prefs(c).edit().putString(KEY, encode(cipher.iv) + "." + encode(text)).commit()
        } catch (_: GeneralSecurityException) {
            delete(c)   // no working Keystore: taps wait for the page instead of the token being kept in the open
        }
    }

    @Synchronized fun delete(c: Context) { prefs(c).edit().remove(KEY).commit() }
    @Synchronized fun delete(c: Context, ifStill: String) { if (load(c) == ifStill) delete(c) }

    private fun encode(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }
}
