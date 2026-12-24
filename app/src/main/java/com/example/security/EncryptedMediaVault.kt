package com.example.security

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypts all locally stored images, videos, voice notes, documents, and avatars
 * with AES-256-GCM inside a private, backup-excluded directory using random UUID filenames.
 * Includes strict canonical path boundary enforcement to prevent path traversal.
 */
@Singleton
class EncryptedMediaVault @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keystoreManager: KeystoreManager
) {
    private val vaultDir: File by lazy {
        File(context.filesDir, "vault").apply { if (!exists()) mkdirs() }
    }

    data class StoredBlob(
        val encryptedFileName: String,
        val byteSize: Long,
        val sha256Digest: String
    )

    suspend fun storeEncryptedBytes(plaintext: ByteArray): StoredBlob = withContext(Dispatchers.IO) {
        require(plaintext.size <= PayloadValidator.MAX_FILE_TRANSFER_BYTES) {
            "File exceeds maximum allowed transfer size"
        }
        val key = keystoreManager.getOrCreateVaultMasterKey()
        val digest = CryptoEngine.sha256Hex(plaintext)
        val encrypted = CryptoEngine.encryptAesGcm(key, plaintext)
        val fileName = "${UUID.randomUUID()}.enc"
        val file = PayloadValidator.resolveConfinedFile(vaultDir, fileName)
        file.writeBytes(encrypted)
        key.fill(0)
        StoredBlob(
            encryptedFileName = fileName,
            byteSize = encrypted.size.toLong(),
            sha256Digest = digest
        )
    }

    suspend fun storeEncryptedFromUri(
        uri: Uri,
        compressImage: Boolean = false
    ): StoredBlob = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > PayloadValidator.MAX_FILE_TRANSFER_BYTES) {
                    throw IllegalArgumentException("Selected file exceeds 50 MB limit")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        } ?: throw IllegalStateException("Unable to read selected file")

        val finalBytes = if (compressImage) compressImageIfPossible(raw) else raw
        storeEncryptedBytes(finalBytes)
    }

    suspend fun readDecryptedBytes(encryptedFileName: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val file = PayloadValidator.resolveConfinedFile(vaultDir, encryptedFileName)
            if (!file.exists()) return@withContext null
            val key = keystoreManager.getOrCreateVaultMasterKey()
            try {
                CryptoEngine.decryptAesGcm(key, file.readBytes())
            } finally {
                key.fill(0)
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun deleteBlob(encryptedFileName: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val file = PayloadValidator.resolveConfinedFile(vaultDir, encryptedFileName)
            if (!file.exists()) return@withContext true
            // Best-effort overwrite before unlink
            val size = file.length().toInt().coerceAtMost(64 * 1024)
            if (size > 0) {
                file.writeBytes(ByteArray(size))
            }
            file.delete()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun calculateVaultSizeBytes(): Long = withContext(Dispatchers.IO) {
        vaultDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    suspend fun countFiles(): Int = withContext(Dispatchers.IO) {
        vaultDir.listFiles()?.size ?: 0
    }

    suspend fun wipeAll(): Unit = withContext(Dispatchers.IO) {
        vaultDir.listFiles()?.forEach { file ->
            try {
                file.delete()
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    private fun compressImageIfPossible(raw: ByteArray): ByteArray {
        return try {
            val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return raw
            val maxDim = 1280
            val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            val compressed = out.toByteArray()
            if (compressed.size < raw.size) compressed else raw
        } catch (_: Exception) {
            raw
        }
    }
}
