package com.adawoodjee.notes.poc.editor

import android.app.Application
import android.graphics.Bitmap
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class LinkPreviewQualityTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val url = "https://preview.example.org"
    private val file get() = LinkPreviewCache.file(app.cacheDir, url)
    private val key = SecretKeySpec(ByteArray(16), "AES")
    private var requests = 0
    private var image = ByteArray(0)

    // Supply local HTTP responses and a JVM key in place of AndroidKeyStore.
    private val restore = mutableListOf<() -> Unit>()

    @After fun tearDown() {
        restore.forEach { it() }
        LinkPreviews.evict(url)
        file.delete()
    }

    private fun replaceLazy(owner: Any, name: String, value: Any) {
        val lazy = owner.javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }.get(owner)
        val field = lazy.javaClass.getDeclaredField("_value").apply { isAccessible = true }
        val original = field.get(lazy)
        restore.add { field.set(lazy, original) }
        field.set(lazy, value)
    }

    @Before fun setup() {
        replaceLazy(LinkPreviewCache, "key", key)
        replaceLazy(LinkPreviews, "client", OkHttpClient.Builder().addInterceptor {
            requests++
            val body = if (it.request().url.encodedPath == "/image") image.toResponseBody("image/png".toMediaType())
                else """<title>New</title><meta property="og:image" content="/image">""".toResponseBody("text/html".toMediaType())
            Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()
        }.build())
        file.delete()
        LinkPreviews.evict(url)
    }

    private fun png(width: Int) = ByteArrayOutputStream().apply {
        Bitmap.createBitmap(width, width*9/16, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, this)
    }.toByteArray()

    private fun load(fetch: Boolean = false): List<Int?> {
        LinkPreviews.evict(url)
        val widths = mutableListOf<Int?>()
        LinkPreviews.request(app, url, fetch) { widths.add(LinkPreviews.cached(url)?.image?.width) }
        val deadline = System.currentTimeMillis() + 5000
        while (LinkPreviews.pending(url) && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        assertFalse(LinkPreviews.pending(url))
        assertFalse(LinkPreviews.broken(url))
        return widths
    }

    private fun legacy() {
        val data = ByteArrayOutputStream()
        DataOutputStream(data).writeUTF("Old")
        data.write(png(300))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(file.name.toByteArray())
        file.parentFile!!.mkdirs()
        file.writeBytes(cipher.iv + cipher.doFinal(data.toByteArray()))
    }

    @Test fun cardResolutionSurvivesDisk() {
        image = png(1200)
        val width = load(true).single()!!
        assertTrue("width=$width", width in 915..1200)
        assertEquals(132, LinkPreviews.cached(url)?.thumbnail?.width)
        assertEquals(listOf(width), load())
        assertEquals(132, LinkPreviews.cached(url)?.thumbnail?.height)
        assertEquals("$url/image", LinkPreviews.cached(url)?.imageUrl)
        assertEquals(2, requests)
    }

    @Test fun upgradeOnceEvenWhenSourceIsSmall() {
        assertTrue(load().isEmpty())
        assertEquals(0, requests)
        legacy()
        image = png(320)
        assertEquals(listOf(300, 320), load())
        assertEquals(listOf(320), load())
        assertEquals(2, requests)
    }

    @Test fun failedUpgradeKeepsOldImageAndDoesNotRetry() {
        legacy()
        assertEquals(listOf(300), load())
        assertEquals(listOf(300), load())
        assertEquals(2, requests)
    }

    @Test fun oversizedResponseIsRejectedEvenWithDecodablePrefix() {
        image = png(320).copyOf(6*1024*1024 + 1)
        assertEquals(listOf<Int?>(null), load(true))
    }

    @Test fun noisyPhotoFitsEncryptedCache() {
        val random = java.util.Random(42)
        val photo = Bitmap.createBitmap(IntArray(1280*1280) { random.nextInt() or android.graphics.Color.BLACK }, 1280, 1280, Bitmap.Config.ARGB_8888)
        LinkPreviewCache.write(file, LinkPreview(null, photo))
        assertTrue("bytes=${file.length()}", file.length() in 29..2_097_152L)
        assertEquals(1280, LinkPreviewCache.read(file)?.image?.width)
    }

    @Test fun randomAlphaSurvivesDiskWithinBudget() {
        val random = java.util.Random(42)
        val image = Bitmap.createBitmap(IntArray(1280*1280) { random.nextInt() }, 1280, 1280, Bitmap.Config.ARGB_8888)
        LinkPreviewCache.write(file, LinkPreview(null, image))
        assertTrue(file.length() in 29..2_097_152L)
        val restored = requireNotNull(LinkPreviewCache.read(file)?.image)
        assertTrue(restored.hasAlpha())
        assertTrue(restored.width in 920..1280)
    }

    @Test fun largeImagesEvictByBytes() {
        repeat(8) { LinkPreviews.seed("$url/$it", LinkPreview(null, Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888))) }
        assertNull(LinkPreviews.cached("$url/0"))
        assertNotNull(LinkPreviews.cached("$url/7"))
        repeat(8) { LinkPreviews.evict("$url/$it") }
    }
}
