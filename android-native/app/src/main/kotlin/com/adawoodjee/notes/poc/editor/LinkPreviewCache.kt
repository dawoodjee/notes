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
    private const val LIMIT = 2_097_152
    // Legacy entries start with a short UTF length (at most 220 title characters).
    private const val VERSION: Byte = -1
    private const val WITH_ADDRESS: Byte = -2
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
        if (System.currentTimeMillis() - file.lastModified() > WEEK || file.length() !in 29L..LIMIT.toLong()) {
            file.delete()
            return null
        }
        val bytes = AtomicFile(file).readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(file.name.toByteArray())
        val plain = cipher.doFinal(bytes, 12, bytes.size - 12)
        val withAddress = plain.first() == WITH_ADDRESS
        val legacy = !withAddress && plain.first() != VERSION
        val data = DataInputStream(plain.inputStream())
        if (!legacy) data.readByte()
        val title = data.readUTF().ifEmpty { null }
        val address = if (withAddress) data.readUTF().ifEmpty { null } else null
        val image = if (data.available() > 0) BitmapFactory.decodeStream(data) else null
        // Claim the one automatic refresh before contacting the site. Keep the original
        // pixels on disk even if offline, and skip the fetch if we cannot persist the claim.
        val upgrade = legacy && image != null && runCatching {
            store(file, byteArrayOf(VERSION) + plain)
        }.getOrDefault(false)
        return LinkPreview(title, image, upgrade = upgrade, imageUrl = address)
    }

    @Suppress("DEPRECATION") // WEBP supports lossy colour with alpha back to API 24.
    fun write(file: File, preview: LinkPreview) {
        var image = preview.image
        while (true) {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).apply {
                writeByte(WITH_ADDRESS.toInt())
                writeUTF(preview.title.orEmpty())
                writeUTF(preview.imageUrl.orEmpty())
            }
            if (image != null && !image.compress(Bitmap.CompressFormat.WEBP, 90, bytes)) return
            if (store(file, bytes.toByteArray()) || image == null) return
            // High-entropy alpha alone can consume most of the budget.
            image = Bitmap.createScaledBitmap(image, maxOf(1, image.width * 3 / 4),
                maxOf(1, image.height * 3 / 4), true)
        }
    }

    private fun store(file: File, plain: ByteArray): Boolean {
        if (plain.size + 12 + 16 > LIMIT) return false // GCM IV and tag
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(file.name.toByteArray())
        val encrypted = cipher.doFinal(plain)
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
        return true
    }
}
