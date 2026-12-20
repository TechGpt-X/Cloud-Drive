package com.cloudgallery.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CryptoProvider {
    fun encryptBytes(plain: ByteArray): ByteArray
    fun decryptBytes(cipherData: ByteArray): ByteArray
    fun encryptToStream(plainStream: InputStream, outputStream: OutputStream)
    fun openDecryptStream(inputStream: InputStream): InputStream
}

class KeystoreCryptoManager(
    private val keyAlias: String = "cloud_gallery_aes_master_v1"
) : CryptoProvider {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain)
        return byteArrayOf(iv.size.toByte()) + iv + encrypted
    }

    override fun decryptBytes(cipherData: ByteArray): ByteArray {
        require(cipherData.size > 2) { "Corrupted encrypted payload" }
        val ivSize = cipherData[0].toInt() and 0xFF
        require(ivSize in 12..16 && cipherData.size > 1 + ivSize) { "Invalid IV header" }
        val iv = cipherData.copyOfRange(1, 1 + ivSize)
        val payload = cipherData.copyOfRange(1 + ivSize, cipherData.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(payload)
    }

    override fun encryptToStream(plainStream: InputStream, outputStream: OutputStream) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        outputStream.write(iv.size)
        outputStream.write(iv)
        CipherOutputStream(outputStream, cipher).use { cos ->
            plainStream.copyTo(cos, bufferSize = 16 * 1024)
        }
    }

    override fun openDecryptStream(inputStream: InputStream): InputStream {
        val ivSize = inputStream.read()
        require(ivSize in 12..16) { "Invalid encrypted file header" }
        val iv = ByteArray(ivSize)
        var read = 0
        while (read < ivSize) {
            val n = inputStream.read(iv, read, ivSize - read)
            if (n < 0) throw IllegalStateException("Truncated IV")
            read += n
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return CipherInputStream(inputStream, cipher)
    }
}
