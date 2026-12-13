package com.neodesk.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TinkCrypto @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val aead: Aead
    private val streaming: StreamingAead

    init {
        AeadConfig.register()
        StreamingAeadConfig.register()
        val master = AndroidKeystoreKmsClient.PREFIX + MASTER_KEY
        aead = AndroidKeysetManager.Builder()
            .withSharedPref(context, "neodesk_aead_keyset", "neodesk_tink")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(master)
            .build()
            .keysetHandle
            .getPrimitive(Aead::class.java)
        streaming = AndroidKeysetManager.Builder()
            .withSharedPref(context, "neodesk_stream_keyset", "neodesk_tink")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM_HKDF_4KB"))
            .withMasterKeyUri(master)
            .build()
            .keysetHandle
            .getPrimitive(StreamingAead::class.java)
    }

    fun encrypt(plain: ByteArray, aad: ByteArray): ByteArray = aead.encrypt(plain, aad)

    fun decrypt(cipher: ByteArray, aad: ByteArray): ByteArray = aead.decrypt(cipher, aad)

    fun encryptingStream(output: OutputStream, aad: ByteArray): OutputStream =
        streaming.newEncryptingStream(output, aad)

    fun decryptingStream(input: InputStream, aad: ByteArray): InputStream =
        streaming.newDecryptingStream(input, aad)

    fun destroy() {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(MASTER_KEY)) keyStore.deleteEntry(MASTER_KEY)
    }

    companion object {
        private const val MASTER_KEY = "neodesk_master_key"
    }
}

@Singleton
class DatabasePassphrase @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun get(): ByteArray {
        val file = java.io.File(context.noBackupFilesDir, "db.passphrase")
        val key = secretKey()
        if (file.exists()) {
            val blob = file.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = blob.copyOfRange(0, 12)
            val data = blob.copyOfRange(12, blob.size)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            return cipher.doFinal(data)
        }
        val passphrase = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(passphrase)
        file.writeBytes(cipher.iv + encrypted)
        return passphrase
    }

    fun destroy() {
        java.io.File(context.noBackupFilesDir, "db.passphrase").delete()
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(DB_KEY)) keyStore.deleteEntry(DB_KEY)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(DB_KEY, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(DB_KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val DB_KEY = "neodesk_db_key"
    }
}
