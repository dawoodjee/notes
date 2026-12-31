package com.adawoodjee.notes.poc.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Disposable, device-local previews. A miss never requires a network request to open a note. */
internal object LinkPreviewCache {
    private const val ALIAS = "notes_link_previews_v1"
    private const val WEEK = 7L * 24 * 60 * 60 * 1000
    private val key by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(ALIAS, null) as? SecretKey ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        ).apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    fun file(cache: File, url: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        return File(File(cache, "link-previews"), android.util.Base64.encodeToString(digest,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP))
    }

    fun read(file: File): LinkPreview? {
        if (!file.exists()) return null
        if (System.currentTimeMillis() - file.lastModified() > WEEK || file.length() !in 29..2_097_152L) {
            file.delete()
            return null
        }
        val bytes = AtomicFile(file).readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(file.name.toByteArray())
        val data = DataInputStream(cipher.doFinal(bytes, 12, bytes.size - 12).inputStream())
        val title = data.readUTF().ifEmpty { null }
        return LinkPreview(title, if (data.available() > 0) BitmapFactory.decodeStream(data) else null)
    }

    fun write(file: File, preview: LinkPreview) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).writeUTF(preview.title.orEmpty())
        preview.image?.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(file.name.toByteArray())
        val encrypted = cipher.doFinal(bytes.toByteArray())
        val dir = requireNotNull(file.parentFile)
        dir.mkdirs()
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(cipher.iv)
            stream.write(encrypted)
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
        dir.listFiles()?.filterNot { it.name.endsWith(".new") }
            ?.sortedByDescending { it.lastModified() }?.drop(36)?.forEach { it.delete() }
    }
}
