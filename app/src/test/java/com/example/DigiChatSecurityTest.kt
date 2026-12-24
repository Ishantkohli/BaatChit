package com.example

import com.example.security.CryptoEngine
import com.example.security.PayloadValidator
import com.example.security.ReplayGuard
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class DigiChatSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun userId_generation_matchesStrictFormat() {
        val id1 = CryptoEngine.generateUserId()
        val id2 = CryptoEngine.generateUserId()
        assertTrue(PayloadValidator.isValidUserId(id1))
        assertTrue(PayloadValidator.isValidUserId(id2))
        assertFalse(id1 == id2)
    }

    @Test
    fun ecdh_and_aesGcm_roundtrip_and_tamperDetection() {
        val alice = CryptoEngine.generateIdentityKeyPair()
        val bob = CryptoEngine.generateIdentityKeyPair()

        val aliceShared = CryptoEngine.deriveSharedKey(alice.private, bob.public, "session-1")
        val bobShared = CryptoEngine.deriveSharedKey(bob.private, alice.public, "session-1")
        assertArrayEquals(aliceShared, bobShared)

        // Preserve SQL injection test strings verbatim as ordinary plaintext
        val sqlPayload = "Robert'); DROP TABLE messages; -- \"quotes\" 'single'"
        val aad = "digichat-test".toByteArray()
        val encrypted = CryptoEngine.encryptAesGcm(aliceShared, sqlPayload.toByteArray(), aad)
        val decrypted = CryptoEngine.decryptAesGcm(bobShared, encrypted, aad)
        assertEquals(sqlPayload, String(decrypted))

        // Flip one byte in ciphertext -> must fail GCM authentication tag check
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0xFF).toByte()
        var threw = false
        try {
            CryptoEngine.decryptAesGcm(bobShared, tampered, aad)
        } catch (_: Exception) {
            threw = true
        }
        assertTrue("Tampered ciphertext must fail authentication", threw)
    }

    @Test
    fun safetyNumber_isSymmetric_andDeterministic() {
        val alice = CryptoEngine.encodePublicKey(CryptoEngine.generateIdentityKeyPair().public)
        val bob = CryptoEngine.encodePublicKey(CryptoEngine.generateIdentityKeyPair().public)
        assertEquals(
            CryptoEngine.computeSafetyNumber(alice, bob),
            CryptoEngine.computeSafetyNumber(bob, alice)
        )
    }

    @Test
    fun pinHashing_verifiesCorrectPin_andRejectsWrongPin() {
        val salt = CryptoEngine.generateRandomBytes(16)
        val hash = CryptoEngine.hashPin("7492", salt, 10_000)
        assertTrue(CryptoEngine.verifyPin("7492", salt, hash, 10_000))
        assertFalse(CryptoEngine.verifyPin("7493", salt, hash, 10_000))
    }

    @Test
    fun replayGuard_blocksDuplicateIds_andReusedNonces_andFutureTimestamps() {
        val guard = ReplayGuard()
        val id = UUID.randomUUID().toString()
        val now = 1_700_000_000_000L

        assertFalse(guard.isDuplicateOrReplay(id, "DG-AAAA-BBBB-CCCC-DDDD", "n1", 1, now, now))
        // Same UUID -> blocked
        assertTrue(guard.isDuplicateOrReplay(id, "DG-AAAA-BBBB-CCCC-DDDD", "n2", 2, now, now))
        // New UUID, reused nonce -> blocked
        assertTrue(guard.isDuplicateOrReplay(UUID.randomUUID().toString(), "DG-AAAA-BBBB-CCCC-DDDD", "n1", 3, now, now))
        // Future timestamp beyond skew -> blocked
        assertTrue(guard.isDuplicateOrReplay(UUID.randomUUID().toString(), "DG-AAAA-BBBB-CCCC-DDDD", "n3", 4, now + 60 * 60_000L, now))
    }

    @Test
    fun payloadValidator_blocksPathTraversal_andInvalidUrls() {
        assertEquals("passwd", PayloadValidator.sanitizeFileName("../../etc/passwd"))
        assertEquals("doc.pdf", PayloadValidator.sanitizeFileName("..\\..\\secret\\doc.pdf"))

        val baseDir = tempFolder.newFolder("vault")
        var blocked = false
        try {
            PayloadValidator.resolveConfinedFile(baseDir, "../escape.enc")
        } catch (_: Exception) {
            blocked = true
        }
        assertTrue("Path traversal must be rejected", blocked)
        val valid = PayloadValidator.resolveConfinedFile(baseDir, "safe.enc")
        assertTrue(valid.canonicalPath.startsWith(baseDir.canonicalPath + File.separator))

        assertTrue(PayloadValidator.isValidSignalingUrl("wss://signal.example.com/v1/signal"))
        assertFalse(PayloadValidator.isValidSignalingUrl("ws://public.example.com/v1/signal", allowInsecureLocal = false))
        assertFalse(PayloadValidator.isValidSignalingUrl("ws://public.example.com/v1/signal", allowInsecureLocal = true))
        assertTrue(PayloadValidator.isValidSignalingUrl("ws://192.168.1.50:8443/v1/signal", allowInsecureLocal = true))
    }

    @Test
    fun inviteLink_roundtrip_andRejectionOfInvalidKeys() {
        val kp = CryptoEngine.generateIdentityKeyPair()
        val pub = CryptoEngine.encodePublicKey(kp.public)
        val id = CryptoEngine.generateUserId()
        val link = PayloadValidator.buildInviteLink(id, pub, "Alice")
        val parsed = PayloadValidator.parseInviteLink(link)
        assertNotNull(parsed)
        assertEquals(id, parsed!!.userId)
        assertEquals("Alice", parsed.displayName)
        assertEquals(pub, parsed.publicKeySpki)

        assertNull(PayloadValidator.parseInviteLink("https://evil.example/invite?id=$id&pk=bad"))
    }
}
