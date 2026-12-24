package com.example.hisaabkitaab.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The key cannot be recovered. Callers must offer restore or an explicit wipe, never a silent reset. */
class DatabaseKeyUnavailable(cause: Throwable? = null) : Exception("Database key unavailable", cause)

/**
 * Holds a random database key, wrapped with a non-exportable Android Keystore key (AES-GCM).
 * The wrapping key needs no user authentication so capture can store encrypted drafts in the
 * background; the app lock guards the UI separately.
 */
class DatabaseKeyStore(
    private val context: Context,
    private val alias: String = "hisaab_db_wrap_v1",
    private val databaseName: String = "ledger.db",
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "$alias.bin"))

    @Synchronized
    fun getOrCreate(): ByteArray {
        if (file.baseFile.exists()) return unwrap(file.readFully())
        // Existing data without its key means key loss, not a first run.
        if (context.getDatabasePath(databaseName).exists()) throw DatabaseKeyUnavailable()
        val key = ByteArray(32).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, createWrappingKey()) }
        val blob = byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + cipher.doFinal(key)
        val out = file.startWrite()
        try { out.write(blob); file.finishWrite(out) } catch (e: java.io.IOException) { file.failWrite(out); throw e }
        return key
    }

    /** Explicit "delete all data" only. The database must already be closed and deleted. */
    @Synchronized
    fun destroy() { file.delete(); keyStore().deleteEntry(alias) }

    private fun unwrap(blob: ByteArray): ByteArray = try {
        val ivSize = blob[0].toInt()
        val wrapping = keyStore().getKey(alias, null) as? SecretKey ?: throw DatabaseKeyUnavailable()
        Cipher.getInstance(TRANSFORM).run {
            init(Cipher.DECRYPT_MODE, wrapping, GCMParameterSpec(128, blob, 1, ivSize))
            doFinal(blob, 1 + ivSize, blob.size - 1 - ivSize)
        }
    } catch (e: GeneralSecurityException) {
        throw DatabaseKeyUnavailable(e)
    } catch (e: RuntimeException) {
        throw DatabaseKeyUnavailable(e)
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun createWrappingKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        generateKey()
    }

    private companion object { const val TRANSFORM = "AES/GCM/NoPadding" }
}
