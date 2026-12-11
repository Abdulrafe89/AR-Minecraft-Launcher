package com.abdulrafe89.launcher.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts launcher tokens with an AES-GCM key held by Android Keystore. */
class SecureTokenStore(context: Context) {
    private val preferences = context.getSharedPreferences("secure-session", Context.MODE_PRIVATE)

    fun save(tokens: MicrosoftTokens, account: MinecraftAccount) {
        val plain = JSONObject()
            .put("microsoft_access", tokens.accessToken)
            .put("microsoft_refresh", tokens.refreshToken)
            .put("account_name", account.username)
            .put("account_uuid", account.uuid)
            .put("minecraft_access", account.accessToken)
            .put("expires_at", account.expiresAtEpochSeconds)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plain)
        val packed = cipher.iv + encrypted
        preferences.edit().putString(KEY, Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    fun accountName(): String? = runCatching {
        val packed = Base64.decode(preferences.getString(KEY, null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
        JSONObject(String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8)).getString("account_name")
    }.getOrNull()

    fun clear() { preferences.edit().remove(KEY).apply() }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }

    companion object { private const val ALIAS = "ar.launcher.account.tokens"; private const val KEY = "encrypted" }
}
