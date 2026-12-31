package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.EventListener
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Pipe
import okio.buffer
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

// Bound read-ahead per active player. A 4K segment may be much larger.
private const val LIVE_PREFETCH_LIMIT = 2L * 1024 * 1024

/**
 * One unclaimed GET per player. Overlap the next segment's handshake and transfer
 * with the current body, but let Media3 consume both in its own order. No disk cache.
 */
internal class LiveSegmentPrefetch(client: OkHttpClient) : EventListener(), Interceptor {
    data class Segment(val sequence: Long, val url: HttpUrl)

    // Same transport and network header policy. Never follow a speculative redirect.
    private val playbackCookies = client.cookieJar
    private val fetcher = client.newBuilder()
        .followRedirects(false)
        .cookieJar(CookieJar.NO_COOKIES)
        .build()
    private var window = emptyMap<HttpUrl, Segment>()
    private var pending: Pending? = null

    @Synchronized
    fun update(segments: List<Segment>, allowNext: Boolean = true) {
        val indexed = segments.associateBy { it.url }
        val valid = if (indexed.size == segments.size) indexed else emptyMap()
        // A full playback buffer stops new requests, but the player may
        // already be about to consume our last valid response.
        window = if (allowNext) valid else emptyMap()
        pending?.let {
            if (valid[it.segment.url] != it.segment || it.expired()) {
                pending = null
                it.discard()
            }
        }
    }

    // The player request gets the first connection. If the successor is already
    // published, overlap server latency as well as the response bodies.
    override fun requestHeadersEnd(call: Call, request: Request) {
        val original = call.request()
        if (request.url == original.url && original.method == "GET" &&
            request.header("Range") == null && request.header("Cookie") == null && !call.isCanceled()
        ) startNext(original)
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "GET" || request.header("Range") != null) return chain.proceed(request)
        val slot = synchronized(this) {
            pending?.takeIf { it.segment.url == request.url }
        }
        if (slot != null && playbackCookies.loadForRequest(request.url).isNotEmpty()) slot.discard()
        val hit = try {
            slot?.claim(request, chain.call(), chain.readTimeoutMillis())
        } finally {
            if (slot != null) synchronized(this) { if (pending === slot) pending = null }
        }
        if (chain.call().isCanceled()) {
            hit?.close()
            throw IOException("Canceled")
        }
        val response = hit ?: chain.proceed(request)
        if (response.code == 200 && response.request.url == request.url &&
            response.header("Set-Cookie") == null && !chain.call().isCanceled()
        ) startNext(request)
        return response
    }

    @Synchronized
    private fun startNext(request: Request) {
        if (pending != null || request.header("Cookie") != null) return
        val current = window[request.url] ?: return
        val next = window.values.firstOrNull { it.sequence == current.sequence + 1 } ?: return
        val url = next.url
        if (url.scheme != request.url.scheme || url.host != request.url.host ||
            url.port != request.url.port || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            playbackCookies.loadForRequest(request.url).isNotEmpty() || playbackCookies.loadForRequest(url).isNotEmpty()
        ) return
        val call = fetcher.newCall(request.newBuilder().url(url).build())
        val slot = Pending(next, call, fetcher.dispatcher.executorService)
        pending = slot
        call.enqueue(slot)
    }

    private class Pending(
        val segment: Segment,
        val call: Call,
        private val cleanup: Executor,
    ) : Callback {
        @Volatile private var discarded = false
        @Volatile private var requested = false
        private val started = System.nanoTime()
        private val ready = CountDownLatch(1)
        private var response: Response? = null
        private var claimed = false

        // The short expiry only applies to speculative work. Once the
        // player needs this exact GET, it uses the normal read deadline.
        fun expired() = !requested && System.nanoTime() - started > TimeUnit.SECONDS.toNanos(6)

        override fun onFailure(call: Call, e: IOException) = ready.countDown()

        override fun onResponse(call: Call, response: Response) {
            val body = response.body
            if (response.code != 200 || response.header("Set-Cookie") != null || body == null) {
                ready.countDown()
                response.close()
                return
            }
            val source = ReadAhead(body.source())
            val offered = synchronized(this) {
                if (discarded || call.isCanceled() || expired()) false else {
                    // Publish headers immediately. A slow body must not make the
                    // player time out waiting for headers and start another GET.
                    this.response = response.newBuilder()
                        .body(source.buffer().asResponseBody(body.contentType(), body.contentLength()))
                        .build()
                    true
                }
            }
            ready.countDown()
            if (!offered) {
                response.close()
                return
            }
            try {
                source.fill()
                if (expired()) discard()
            } catch (_: IOException) {
                // If unclaimed, allow a regular GET. Otherwise let Media3 retry.
                discard()
            }
        }

        private inner class ReadAhead(source: BufferedSource) : ForwardingSource(source) {
            // The player can drain buffered bytes even while one socket read
            // is blocked. A closed sink hands the remaining stream to that reader.
            private val prefix = Pipe(LIVE_PREFETCH_LIMIT)
            @Volatile private var filling = true

            @Synchronized
            fun fill() {
                try {
                    val chunk = Buffer()
                    var remaining = LIVE_PREFETCH_LIMIT
                    while (remaining > 0 && !requested && !discarded && !expired()) {
                        val count = super.read(chunk, minOf(8192L, remaining))
                        if (count == -1L) break
                        prefix.sink.write(chunk, count)
                        remaining -= count
                    }
                    prefix.sink.close()
                } catch (e: IOException) {
                    prefix.cancel()
                    throw e
                } finally {
                    filling = false
                }
            }

            override fun read(sink: Buffer, byteCount: Long): Long {
                val count = prefix.source.read(sink, byteCount)
                return if (count == -1L) super.read(sink, byteCount) else count
            }

            override fun close() {
                if (filling) call.cancel()
                synchronized(this) {
                    prefix.source.close()
                    super.close()
                }
            }
        }

        fun discard() {
            // pause, seek and channel changes can all invalidate a slot on the UI thread.
            // Detach immediately. OkHttp may drain an HTTP/1 body even after cancel().
            val abandoned = synchronized(this) {
                if (discarded || claimed) return
                discarded = true
                ready.countDown()
                response.also { response = null }
            }
            cleanup.execute {
                call.cancel()
                abandoned?.close()
            }
        }

        fun claim(request: Request, playback: Call, timeoutMs: Int): Response? {
            synchronized(this) {
                if (discarded || claimed || requested) return null
                if (expired() || request.headers != call.request().headers) {
                    discard()
                    return null
                }
                requested = true
            }
            // Slow response headers used to trigger a second GET after 1.5 s.
            // Count time already spent on this request, including dispatcher
            // queueing. The outer call can be cancelled on pause or channel change.
            val budget = TimeUnit.MILLISECONDS.toNanos(
                (if (timeoutMs > 0) minOf(timeoutMs, 15_000) else 15_000).toLong(),
            )
            try {
                val poll = TimeUnit.MILLISECONDS.toNanos(100)
                while (ready.count != 0L) {
                    if (playback.isCanceled()) {
                        discard()
                        return null
                    }
                    val remaining = budget - (System.nanoTime() - started)
                    if (remaining <= 0) {
                        discard()
                        throw SocketTimeoutException("Live segment headers timed out")
                    }
                    if (ready.await(minOf(remaining, poll), TimeUnit.NANOSECONDS)) break
                }
                return synchronized(this) {
                    response?.also {
                        claimed = true
                        response = null
                    }
                }
            } catch (_: InterruptedException) {
                discard()
                Thread.currentThread().interrupt()
                throw InterruptedIOException()
            }
        }
    }
}
