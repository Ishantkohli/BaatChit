package com.example.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android Keystore-backed AES-256-GCM wrapper protecting the SQLCipher database passphrase,
 * encrypted media vault key, and local identity key blob. Attempts StrongBox hardware backing
 * on Android 9+ where available and transparently falls back to TEE/software Keystore.
 */
@Singleton
class KeystoreManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    private val secureRandom = SecureRandom()
    private val prefs = context.getSharedPreferences(KEY_PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun getOrCreateDatabasePassphrase(): ByteArray {
        val existing = unwrapSecret(PREF_DB_KEY)
        if (existing != null && existing.size == SECRET_KEY_BYTES) {
            return existing
        }
        val fresh = ByteArray(SECRET_KEY_BYTES).also { secureRandom.nextBytes(it) }
        wrapAndStoreSecret(PREF_DB_KEY, fresh)
        return fresh
    }

    @Synchronized
    fun getOrCreateVaultMasterKey(): ByteArray {
        val existing = unwrapSecret(PREF_VAULT_KEY)
        if (existing != null && existing.size == SECRET_KEY_BYTES) {
            return existing
        }
        val fresh = ByteArray(SECRET_KEY_BYTES).also { secureRandom.nextBytes(it) }
        wrapAndStoreSecret(PREF_VAULT_KEY, fresh)
        return fresh
    }

    @Synchronized
    fun storeWrappedPrivateKey(pkcs8Bytes: ByteArray) {
        wrapAndStoreSecret(PREF_IDENTITY_PRIV_KEY, pkcs8Bytes)
    }

    @Synchronized
    fun loadWrappedPrivateKey(): ByteArray? = unwrapSecret(PREF_IDENTITY_PRIV_KEY)

    @Synchronized
    fun hasHardwareBackedKeystore(): Boolean {
        return try {
            val key = getOrCreateMasterKey()
            val factory = javax.crypto.SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
            val info = factory.getKeySpec(
                key,
                android.security.keystore.KeyInfo::class.java
            ) as? android.security.keystore.KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                info?.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                    info?.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX
            } else {
                @Suppress("DEPRECATION")
                info?.isInsideSecureHardware == true
            }
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun hasStrongBoxSupport(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    }

    @Synchronized
    fun destroyAllKeys() {
        prefs.edit().clear().commit()
        if (keyStore.containsAlias(MASTER_KEY_ALIAS)) {
            keyStore.deleteEntry(MASTER_KEY_ALIAS)
        }
    }

    private fun wrapAndStoreSecret(prefKey: String, plaintext: ByteArray) {
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        val payload = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        prefs.edit().putString(prefKey, payload).commit()
    }

    private fun unwrapSecret(prefKey: String): ByteArray? {
        val stored = prefs.getString(prefKey, null) ?: return null
        val parts = stored.split(":")
        if (parts.size != 2) return null
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val key = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val useStrongBox = hasStrongBoxSupport()
        return try {
            generateMasterKey(useStrongBox)
        } catch (_: Exception) {
            generateMasterKey(false)
        }
    }

    private fun generateMasterKey(strongBox: Boolean): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && strongBox) {
            builder.setIsStrongBoxBacked(true)
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(builder.build())
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "digichat_master_aes_gcm_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val SECRET_KEY_BYTES = 32
        private const val KEY_PREFS_NAME = "digichat_wrapped_keys_private"
        private const val PREF_DB_KEY = "wrapped_db_passphrase"
        private const val PREF_VAULT_KEY = "wrapped_vault_key"
        private const val PREF_IDENTITY_PRIV_KEY = "wrapped_identity_priv"
    }
}
