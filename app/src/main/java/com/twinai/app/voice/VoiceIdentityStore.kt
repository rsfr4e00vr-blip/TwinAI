package com.twinai.app.voice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores the enrolled speaker embedding encrypted with an Android Keystore AES-GCM key. */
class VoiceIdentityStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "owner-voice.identity")
    private val alias = "twinai.owner.voice.v1"

    fun hasOwner(): Boolean = file.isFile && file.length() > 32L

    @Synchronized
    fun save(embedding: FloatArray) {
        require(embedding.isNotEmpty() && embedding.size <= 4096)
        val payload = ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(embedding.size)
                embedding.forEach(out::writeFloat)
            }
            bytes.toByteArray()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(payload)
        val temporary = File(file.parentFile, file.name + ".tmp")
        temporary.outputStream().use { output ->
            DataOutputStream(output).use { out ->
                val iv = cipher.iv
                out.writeInt(iv.size)
                out.write(iv)
                out.writeInt(encrypted.size)
                out.write(encrypted)
                out.flush()
            }
        }
        if (!temporary.renameTo(file)) {
            temporary.copyTo(file, overwrite = true)
            temporary.delete()
        }
    }

    @Synchronized
    fun load(): FloatArray? {
        if (!hasOwner()) return null
        return runCatching {
            val (iv, encrypted) = DataInputStream(file.inputStream()).use { input ->
                val ivSize = input.readInt()
                require(ivSize in 12..32)
                val iv = ByteArray(ivSize).also(input::readFully)
                val size = input.readInt()
                require(size in 16..64_000)
                val data = ByteArray(size).also(input::readFully)
                iv to data
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(encrypted)
            DataInputStream(ByteArrayInputStream(plain)).use { input ->
                val size = input.readInt()
                require(size in 1..4096)
                FloatArray(size) { input.readFloat() }
            }
        }.getOrNull()
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}