package com.example.security

import android.content.Context
import android.net.Uri
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optional, user-initiated encrypted manual backup export/import.
 * Uses a user-provided passphrase derived with PBKDF2-HMAC-SHA256 (120k iterations)
 * and authenticated AES-256-GCM encryption. Never uploaded to any server.
 */
@Singleton
class EncryptedBackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    @Serializable
    data class BackupEnvelope(
        val format: String = "digichat-backup-v1",
        val saltBase64: String,
        val iterations: Int,
        val payloadBase64: String
    )

    @Serializable
    data class BackupPayload(
        val userId: String,
        val displayName: String,
        val publicKeySpki: String,
        val contactsCount: Int,
        val messagesCount: Int,
        val exportedAtMs: Long,
        val contactsJson: String,
        val messagesJson: String
    )

    suspend fun exportEncryptedBackup(
        passphrase: String,
        payload: BackupPayload
    ): File = withContext(Dispatchers.IO) {
        require(passphrase.length >= 8) { "Backup passphrase must be at least 8 characters" }
        val salt = CryptoEngine.generateRandomBytes(16)
        val key = CryptoEngine.hashPin(passphrase, salt, CryptoEngine.DEFAULT_PBKDF2_ITERATIONS)
        try {
            val rawJson = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
            val encrypted = CryptoEngine.encryptAesGcm(key, rawJson, "digichat-backup-v1".toByteArray())
            val envelope = BackupEnvelope(
                saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
                iterations = CryptoEngine.DEFAULT_PBKDF2_ITERATIONS,
                payloadBase64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            )
            val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val outFile = PayloadValidator.resolveConfinedFile(
                exportDir,
                "digichat_backup_${System.currentTimeMillis()}.dcenc"
            )
            outFile.writeText(json.encodeToString(envelope), Charsets.UTF_8)
            outFile
        } finally {
            key.fill(0)
        }
    }

    suspend fun verifyAndDecryptBackup(
        uri: Uri,
        passphrase: String
    ): BackupPayload = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.readBytes().toString(Charsets.UTF_8)
        } ?: throw IllegalArgumentException("Unable to read backup file")
        val envelope = json.decodeFromString<BackupEnvelope>(raw)
        require(envelope.format == "digichat-backup-v1") { "Unsupported backup format" }
        val salt = Base64.decode(envelope.saltBase64, Base64.NO_WRAP)
        val encrypted = Base64.decode(envelope.payloadBase64, Base64.NO_WRAP)
        val key = CryptoEngine.hashPin(passphrase, salt, envelope.iterations)
        try {
            val decrypted = CryptoEngine.decryptAesGcm(key, encrypted, "digichat-backup-v1".toByteArray())
            json.decodeFromString<BackupPayload>(decrypted.toString(Charsets.UTF_8))
        } finally {
            key.fill(0)
        }
    }
}
