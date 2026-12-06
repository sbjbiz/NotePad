package com.sbjbiz.notepad

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM, stored as base64(iv + ciphertext + tag). */
object Aes {
    private val random = SecureRandom()

    fun seal(key: SecretKey, plain: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        if (key is SecretKeySpec) {
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, ByteArray(12).also { random.nextBytes(it) }))
        } else {
            c.init(Cipher.ENCRYPT_MODE, key) // Keystore keys insist on choosing their own IV
        }
        return Base64.getEncoder().encodeToString(c.iv + c.doFinal(plain))
    }

    fun open(key: SecretKey, sealed: String): ByteArray {
        val b = Base64.getDecoder().decode(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, b, 0, 12))
        return c.doFinal(b, 12, b.size - 12)
    }
}

/** Backup files: the notes are sealed with a key derived from the user's password (PBKDF2-SHA256). */
object BackupCrypto {
    private const val ITERATIONS = 310_000

    fun key(password: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(raw, "AES")
    }

    /** Returns (salt, sealed data), both base64. */
    fun lock(plain: String, password: CharArray): Pair<String, String> {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return Base64.getEncoder().encodeToString(salt) to Aes.seal(key(password, salt), plain.toByteArray(Charsets.UTF_8))
    }

    /** Throws javax.crypto.AEADBadTagException on a wrong password or a tampered file. */
    fun unlock(salt: String, data: String, password: CharArray): String =
        String(Aes.open(key(password, Base64.getDecoder().decode(salt)), data), Charsets.UTF_8)
}

/**
 * The key that seals every note. A random AES-256 data key, kept on disk only in wrapped form:
 * encrypted by a hardware-backed Android Keystore key that can never be exported from the phone.
 * Unwrapped once per launch, so opening notes stays fast.
 */
object Vault {
    private const val ALIAS = "notepad-master"
    @Volatile private var dataKey: SecretKey? = null

    fun key(ctx: Context): SecretKey = dataKey ?: synchronized(this) { dataKey ?: load(ctx).also { dataKey = it } }

    /** Forgets both keys. Notes sealed with them become unreadable for good, so callers wipe them too. */
    fun reset(ctx: Context) = synchronized(this) {
        dataKey = null
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
        check(ctx.getSharedPreferences("vault", Context.MODE_PRIVATE).edit().clear().commit()) { "Couldn't reset the note key" }
    }

    private fun master(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as SecretKey?)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun load(ctx: Context): SecretKey {
        val prefs = ctx.getSharedPreferences("vault", Context.MODE_PRIVATE)
        val master = master()
        prefs.getString("wrapped", null)?.let { return SecretKeySpec(Aes.open(master, it), "AES") }
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        // commit, not apply: losing this write would make every saved note unreadable.
        check(prefs.edit().putString("wrapped", Aes.seal(master, raw)).commit()) { "Couldn't store the note key" }
        return SecretKeySpec(raw, "AES")
    }
}
