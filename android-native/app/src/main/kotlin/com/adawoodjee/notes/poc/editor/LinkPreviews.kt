package com.adawoodjee.notes.poc.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.*
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

internal data class LinkPreview(
    val title: String?,
    val image: Bitmap?,
    val upgrade: Boolean = false,
    val thumbnail: Bitmap? = null,
    val imageUrl: String? = null,
) {
    // Reduce in stages so bilinear filtering sees more than a few isolated source pixels.
    fun forDisplay(side: Int): LinkPreview {
        val source = image ?: return this
        val size = minOf(source.width, source.height)
        if (size <= side) return this
        var square = Bitmap.createBitmap(source, (source.width-size)/2, (source.height-size)/2, size, size)
        while (square.width > side) {
            val next = maxOf(side, square.width / 2)
            square = Bitmap.createScaledBitmap(square, next, next, true)
        }
        return copy(thumbnail = square)
    }
}

/** Only explicit local actions or a verified legacy cache hit can contact a site. Never crawl a synced note. */
internal object LinkPreviews {
    private val cached = object : LruCache<String, LinkPreview>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: LinkPreview) = 4096 +
            (value.image?.allocationByteCount ?: 0) + (value.thumbnail?.allocationByteCount ?: 0)
    }
    private val failed = LruCache<String, Boolean>(64)
    // One callback per editor refreshes all current occurrences, even if their spans changed.
    private class Pending(var fetchAllowed: Boolean, var retry: Boolean, val callbacks: MutableMap<Any, () -> Unit>)
    private val pending = mutableMapOf<String, Pending>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dispatcher = Dispatchers.IO.limitedParallelism(2)

    private fun publicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress) return false
        val bytes = address.address
        val first = bytes[0].toInt() and 255
        val second = bytes[1].toInt() and 255
        if (bytes.size == 16) return first in 32..63
        return first in 1..223 && !(first == 100 && second in 64..127) &&
            !(first == 198 && second in 18..19)
    }

    private val client by lazy {
        OkHttpClient.Builder().dns(object : Dns {
            override fun lookup(hostname: String) = Dns.SYSTEM.lookup(hostname)
                .filter(::publicAddress).ifEmpty { throw UnknownHostException() }
        }).followRedirects(false).callTimeout(6, TimeUnit.SECONDS).build()
    }

    fun cached(url: String): LinkPreview? = cached.get(url)

    /** A fetch was explicitly allowed and failed; distinct from never-fetched/offline. */
    fun broken(url: String): Boolean = failed.get(url) == true

    fun pending(url: String): Boolean = pending.containsKey(url)

    /** Test hook: present a preview without any network or disk access. */
    internal fun seed(url: String, preview: LinkPreview) {
        failed.remove(url)
        cached.put(url, preview)
    }

    /** Test hook: drop a URL so cases stay independent in one process. */
    internal fun evict(url: String) {
        cached.remove(url)
        failed.remove(url)
    }

    /** Test hook: present a fetch which was allowed and failed. */
    internal fun fail(url: String) {
        cached.remove(url)
        failed.put(url, true)
    }

    fun retry(context: android.content.Context, url: String, owner: Any = Any(), result: () -> Unit) {
        failed.remove(url)
        request(context, url, allowFetch = true, owner = owner, retry = true, result = result)
    }

    fun request(context: android.content.Context, url: String, allowFetch: Boolean,
                owner: Any = Any(), retry: Boolean = false, result: () -> Unit) {
        if (!retry && cached(url) != null) { result(); return }
        pending[url]?.let {
            it.fetchAllowed = it.fetchAllowed || allowFetch
            it.retry = it.retry || retry
            it.callbacks[owner] = result
            return
        }
        if (pending.size >= 36 && !allowFetch) return
        val work = Pending(allowFetch, retry, mutableMapOf(owner to result))
        pending[url] = work
        val app = context.applicationContext
        val metrics = context.resources.displayMetrics
        val width = minOf(metrics.widthPixels, (480 * metrics.density).roundToInt(), 1280).coerceAtLeast(1)
        val side = (44 * metrics.density).roundToInt().coerceIn(1, 256)
        scope.launch {
            try {
                val (file, disk) = withContext(dispatcher) {
                    val file = LinkPreviewCache.file(app.cacheDir, url)
                    file to runCatching { LinkPreviewCache.read(file)?.forDisplay(side) }.getOrNull()
                }
                fun publish(preview: LinkPreview) {
                    failed.remove(url)
                    cached.put(url, preview)
                    work.callbacks.values.toList().forEach { it() }
                }
                val upgrade = disk?.upgrade == true
                if (upgrade) publish(disk)
                val fetchNeeded = upgrade || (work.fetchAllowed && (disk == null || work.retry && disk.image == null))
                val preview = if (fetchNeeded) withContext(dispatcher) {
                    runCatching { fetch(url, width)?.forDisplay(side) }.getOrNull()
                        ?.takeIf { !upgrade || it.image != null }
                        ?.also { runCatching { LinkPreviewCache.write(file, it) } }
                } else disk
                pending.remove(url)
                if (preview != null) {
                    publish(preview)
                } else if (!upgrade && work.fetchAllowed) {
                    failed.put(url, true)
                    work.callbacks.values.forEach { it() }
                }
            } finally {
                if (pending[url] === work) pending.remove(url)
            }
        }
    }

    private fun fetch(url: String, width: Int): LinkPreview? {
        val (base, html) = read(url.toHttpUrlOrNull() ?: return null, false) ?: return null
        val doc = Jsoup.parse(html.inputStream(), null, base.toString())
        val title = (doc.selectFirst("meta[property=og:title]")?.attr("content")?.takeIf { it.isNotBlank() }
            ?: doc.title()).replace(Regex("\\s+"), " ").trim().take(220).ifEmpty { null }
        var imageUrl: String? = null
        val image = runCatching {
            val address = doc.selectFirst("meta[property=og:image],meta[name=twitter:image]")
                ?.absUrl("content")?.toHttpUrlOrNull() ?: return@runCatching null
            val (checked, bytes) = read(address, true) ?: return@runCatching null
            imageUrl = checked.toString()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..16384 || bounds.outHeight !in 1..16384) return@runCatching null
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            val scale = maxOf(width.toFloat() / bounds.outWidth, width * 9f / 16 / bounds.outHeight)
                .coerceAtMost(minOf(1f, 1280f / longest))
            val target = (longest * scale).roundToInt()
            val options = BitmapFactory.Options().apply { inSampleSize = 1 }
            while (longest / (options.inSampleSize * 2) >= target) options.inSampleSize *= 2
            val sampled = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@runCatching null
            Bitmap.createScaledBitmap(sampled, (bounds.outWidth * scale).roundToInt().coerceIn(1, sampled.width),
                (bounds.outHeight * scale).roundToInt().coerceIn(1, sampled.height), true)
        }.getOrNull()
        return if (title == null && image == null) null else LinkPreview(title, image, imageUrl = imageUrl.takeIf { image != null })
    }

    private fun read(initial: HttpUrl, image: Boolean): Pair<HttpUrl, ByteArray>? {
        var url = initial
        val limit = if (image) 6L * 1024 * 1024 else 262_144L
        repeat(4) {
            if (!url.isHttps || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty() ||
                '.' !in url.host || url.host.endsWith(".local")) return null
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (response.isRedirect) {
                    url = url.resolve(response.header("Location") ?: return null) ?: return null
                } else {
                    val type = response.body?.contentType() ?: return null
                    if (!response.isSuccessful || (if (image) type.type != "image" else type.subtype != "html")) return null
                    val body = response.peekBody(if (image) limit + 1 else limit).bytes()
                    if (body.size > limit) return null
                    return url to body
                }
            }
        }
        return null
    }
}
