package com.example.hisaabkitaab.core.security

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { NOT_A_BACKUP, UNSUPPORTED_VERSION, WRONG_PASSPHRASE_OR_DAMAGED, TOO_LARGE, WEAK_PASSPHRASE }
}

/**
 * Backup envelope v1: magic(4) version(1) iterations(4) salt(16) nonce(12) AES-256-GCM ciphertext+tag.
 * The whole header is authenticated. The key comes only from the passphrase (PBKDF2-HMAC-SHA256), so
 * a backup can be restored on another device. A wrong passphrase and damage are indistinguishable.
 */
object BackupCrypto {
    const val MIN_PASSPHRASE = 10
    const val MAX_SIZE = 200_000_000
    private const val ITERATIONS = 600_000
    private val MAGIC = byteArrayOf('H'.code.toByte(), 'K'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    private const val VERSION: Byte = 1
    private const val HEADER = 4 + 1 + 4 + 16 + 12

    fun encrypt(plain: ByteArray, passphrase: CharArray): ByteArray {
        if (passphrase.size < MIN_PASSPHRASE) throw BackupException(BackupException.Reason.WEAK_PASSPHRASE)
        if (plain.size > MAX_SIZE) throw BackupException(BackupException.Reason.TOO_LARGE)
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER).put(MAGIC).put(VERSION).putInt(ITERATIONS).put(salt).put(nonce).array()
        return header + cipher(Cipher.ENCRYPT_MODE, passphrase, salt, ITERATIONS, nonce, header).doFinal(plain)
    }

    fun decrypt(data: ByteArray, passphrase: CharArray): ByteArray {
        if (data.size > MAX_SIZE + HEADER + 16) throw BackupException(BackupException.Reason.TOO_LARGE)
        if (data.size < HEADER + 16 || !data.copyOf(4).contentEquals(MAGIC)) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        val buffer = ByteBuffer.wrap(data, 4, HEADER - 4)
        if (buffer.get() != VERSION) throw BackupException(BackupException.Reason.UNSUPPORTED_VERSION)
        val iterations = buffer.int
        // Bounded so a hostile file cannot stall the device or downgrade the key derivation.
        if (iterations !in 100_000..5_000_000) throw BackupException(BackupException.Reason.UNSUPPORTED_VERSION)
        val salt = ByteArray(16).also { buffer.get(it) }
        val nonce = ByteArray(12).also { buffer.get(it) }
        return try {
            cipher(Cipher.DECRYPT_MODE, passphrase, salt, iterations, nonce, data.copyOf(HEADER)).doFinal(data, HEADER, data.size - HEADER)
        } catch (e: GeneralSecurityException) {
            throw BackupException(BackupException.Reason.WRONG_PASSPHRASE_OR_DAMAGED)
        }
    }

    private fun cipher(mode: Int, pass: CharArray, salt: ByteArray, iterations: Int, nonce: ByteArray, header: ByteArray): Cipher {
        val spec = PBEKeySpec(pass, salt, iterations, 256)
        val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce)); updateAAD(header)
        }
    }
}
