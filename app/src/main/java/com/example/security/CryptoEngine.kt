package com.example.security

import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Standard JCA cryptographic operations for DigiChat.
 * Uses only established algorithms (EC P-256, ECDSA, ECDH, HKDF-SHA256, AES-256-GCM,
 * PBKDF2-HMAC-SHA256, SHA-256, CSPRNG) — zero custom encryption algorithms.
 */
@OptIn(ExperimentalEncodingApi::class)
object CryptoEngine {
    private val secureRandom = SecureRandom()
    private const val BASE32_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val AES_GCM = "AES/GCM/NoPadding"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val EC_CURVE = "secp256r1"
    private const val ECDSA_ALGO = "SHA256withECDSA"
    const val DEFAULT_PBKDF2_ITERATIONS = 120_000

    /**
     * Generates a cryptographically random, human-readable DigiChat ID (80+ bits entropy).
     * Format: DG-XXXX-XXXX-XXXX-XXXX
     */
    fun generateUserId(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        val chars = StringBuilder("DG")
        var idx = 0
        repeat(4) {
            chars.append('-')
            repeat(4) {
                val value = bytes[idx].toInt() and 0x1F
                chars.append(BASE32_ALPHABET[value])
                idx++
            }
        }
        return chars.toString()
    }

    fun generateRandomBytes(length: Int): ByteArray = ByteArray(length).also { secureRandom.nextBytes(it) }

    fun generateRandomHex(byteLength: Int): String = toHex(generateRandomBytes(byteLength))

    /** Generates an EC P-256 key pair used for identity signing & ECDH agreement. */
    fun generateIdentityKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(EC_CURVE), secureRandom)
        return generator.generateKeyPair()
    }

    fun encodePublicKey(publicKey: PublicKey): String = Base64.encode(publicKey.encoded)

    fun decodePublicKey(base64Spki: String): PublicKey {
        val bytes = Base64.decode(base64Spki)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    fun encodePrivateKey(privateKey: PrivateKey): ByteArray = privateKey.encoded

    fun decodePrivateKey(pkcs8Bytes: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes))

    fun signData(privateKey: PrivateKey, data: ByteArray): String {
        val signature = Signature.getInstance(ECDSA_ALGO)
        signature.initSign(privateKey, secureRandom)
        signature.update(data)
        return Base64.encode(signature.sign())
    }

    fun verifySignature(publicKey: PublicKey, data: ByteArray, signatureBase64: String): Boolean {
        return try {
            val sigBytes = Base64.decode(signatureBase64)
            val signature = Signature.getInstance(ECDSA_ALGO)
            signature.initVerify(publicKey)
            signature.update(data)
            signature.verify(sigBytes)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Derives a 256-bit symmetric session key from ECDH P-256 shared secret via HKDF-SHA256.
     */
    fun deriveSharedKey(
        localPrivateKey: PrivateKey,
        peerPublicKey: PublicKey,
        contextInfo: String
    ): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localPrivateKey)
        agreement.doPhase(peerPublicKey, true)
        val sharedSecret = agreement.generateSecret()
        return hkdfSha256(
            ikm = sharedSecret,
            salt = "DigiChat-E2EE-v1".toByteArray(StandardCharsets.UTF_8),
            info = contextInfo.toByteArray(StandardCharsets.UTF_8),
            outputLength = 32
        )
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, outputLength: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info)
        mac.update(1.toByte())
        val okm = mac.doFinal()
        return okm.copyOf(outputLength)
    }

    /** Encrypts arbitrary bytes with AES-256-GCM, returning IV (12B) + Ciphertext+Tag. */
    fun encryptAesGcm(key: ByteArray, plaintext: ByteArray, aad: ByteArray? = null): ByteArray {
        require(key.size == 32) { "AES-256 key must be 32 bytes" }
        val iv = generateRandomBytes(GCM_IV_BYTES)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null && aad.isNotEmpty()) cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)
        return iv + ciphertext
    }

    /** Decrypts IV (12B) + Ciphertext+Tag produced by [encryptAesGcm]. */
    fun decryptAesGcm(key: ByteArray, combined: ByteArray, aad: ByteArray? = null): ByteArray {
        require(key.size == 32) { "AES-256 key must be 32 bytes" }
        require(combined.size > GCM_IV_BYTES + 16) { "Encrypted payload truncated" }
        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = combined.copyOfRange(GCM_IV_BYTES, combined.size)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null && aad.isNotEmpty()) cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    /** Deterministic 60-digit safety number comparing two identity public keys. */
    fun computeSafetyNumber(localPubKeySpki: String, remotePubKeySpki: String): String {
        val sorted = listOf(localPubKeySpki, remotePubKeySpki).sorted()
        val digest = sha256((sorted[0] + "|" + sorted[1]).toByteArray(StandardCharsets.UTF_8))
        val blocks = mutableListOf<String>()
        for (i in 0 until 12) {
            val offset = (i * 2) % (digest.size - 1)
            val num = (((digest[offset].toInt() and 0xFF) shl 8) or
                (digest[offset + 1].toInt() and 0xFF)) % 100000
            blocks.add(num.toString().padStart(5, '0'))
        }
        return blocks.chunked(3).joinToString("\n") { it.joinToString(" ") }
    }

    /** Short fingerprint for a single public key (shown in badges and QR comparisons). */
    fun computeKeyFingerprint(publicKeySpki: String): String {
        val hash = sha256(publicKeySpki.toByteArray(StandardCharsets.UTF_8))
        return toHex(hash).take(32).uppercase().chunked(4).joinToString(" ")
    }

    /** Salted PBKDF2-HMAC-SHA256 PIN hashing with constant-time verification support. */
    fun hashPin(pin: String, salt: ByteArray, iterations: Int = DEFAULT_PBKDF2_ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun verifyPin(pin: String, salt: ByteArray, expectedHash: ByteArray, iterations: Int): Boolean {
        val actual = hashPin(pin, salt, iterations)
        return try {
            MessageDigest.isEqual(actual, expectedHash)
        } finally {
            actual.fill(0)
        }
    }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun sha256Hex(data: ByteArray): String = toHex(sha256(data))

    fun toHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            append(((b.toInt() ushr 4) and 0xF).toString(16))
            append((b.toInt() and 0xF).toString(16))
        }
    }
}
