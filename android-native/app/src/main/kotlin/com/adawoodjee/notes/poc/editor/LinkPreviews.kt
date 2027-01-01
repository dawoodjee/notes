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

internal data class LinkPreview(val title: String?, val image: Bitmap?)

/** Only a local insertion or an explicit style change can contact a site. Never crawl a synced note. */
internal object LinkPreviews {
    private val cached = LruCache<String, LinkPreview>(36)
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
        scope.launch {
            try {
                val disk = withContext(dispatcher) {
                    runCatching { LinkPreviewCache.read(LinkPreviewCache.file(app.cacheDir, url)) }.getOrNull()
                }
                val preview = disk?.takeUnless { work.retry && it.image == null } ?: if (work.fetchAllowed) withContext(dispatcher) {
                    runCatching { fetch(url) }.getOrNull()?.also {
                        runCatching { LinkPreviewCache.write(LinkPreviewCache.file(app.cacheDir, url), it) }
                    }
                } else null
                // Callbacks may ask for this URL again, so it must not look pending.
                pending.remove(url)
                if (preview != null) {
                    failed.remove(url)
                    cached.put(url, preview)
                } else if (work.fetchAllowed) {
                    failed.put(url, true)
                }
                if (preview != null || work.fetchAllowed) work.callbacks.values.forEach { it() }
            } finally {
                if (pending[url] === work) pending.remove(url)
            }
        }
    }

    private fun fetch(url: String): LinkPreview? {
        val (base, html) = read(url.toHttpUrlOrNull() ?: return null, false) ?: return null
        val doc = Jsoup.parse(html.inputStream(), null, base.toString())
        val title = (doc.selectFirst("meta[property=og:title]")?.attr("content")?.takeIf { it.isNotBlank() }
            ?: doc.title()).replace(Regex("\\s+"), " ").trim().take(220).ifEmpty { null }
        val image = runCatching {
            val address = doc.selectFirst("meta[property=og:image],meta[name=twitter:image]")
                ?.absUrl("content")?.toHttpUrlOrNull() ?: return@runCatching null
            val bytes = read(address, true)?.second ?: return@runCatching null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..16384 || bounds.outHeight !in 1..16384) return@runCatching null
            val options = BitmapFactory.Options().apply { inSampleSize = 1 }
            while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 448) options.inSampleSize *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }.getOrNull()
        return if (title == null && image == null) null else LinkPreview(title, image)
    }

    private fun read(initial: HttpUrl, image: Boolean): Pair<HttpUrl, ByteArray>? {
        var url = initial
        val limit = if (image) 2_097_152L else 262_144L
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
                    return url to response.peekBody(limit).bytes()
                }
            }
        }
        return null
    }
}
