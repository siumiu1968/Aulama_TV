package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import okhttp3.Call
import okhttp3.Callback
import okhttp3.EventListener
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * One unclaimed GET per player. Overlap the next segment's handshake and transfer
 * with the current body, but let Media3 consume both in its own order. No disk cache.
 */
internal class LiveSegmentPrefetch(client: OkHttpClient) : EventListener(), Interceptor {
    data class Segment(val sequence: Long, val url: HttpUrl)

    // Same transport and network header policy. Never follow a speculative redirect.
    private val fetcher = client.newBuilder().followRedirects(false).build()
    private var window = emptyMap<HttpUrl, Segment>()
    private var pending: Pending? = null

    @Synchronized
    fun update(segments: List<Segment>) {
        val indexed = segments.associateBy { it.url }
        window = if (indexed.size == segments.size) indexed else emptyMap()
        pending?.let {
            if (window[it.segment.url] != it.segment || it.expired()) {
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
        val hit = slot?.claim(request)
        if (slot != null) synchronized(this) { if (pending === slot) pending = null }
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
        if (pending != null) return
        val current = window[request.url] ?: return
        val next = window.values.firstOrNull { it.sequence == current.sequence + 1 } ?: return
        val url = next.url
        if (url.scheme != request.url.scheme || url.host != request.url.host ||
            url.port != request.url.port || url.username.isNotEmpty() || url.password.isNotEmpty()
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
        private var discarded = false
        private val started = System.nanoTime()
        private val ready = CountDownLatch(1)
        private var response: Response? = null

        fun expired() = System.nanoTime() - started > TimeUnit.SECONDS.toNanos(6)

        override fun onFailure(call: Call, e: IOException) = ready.countDown()

        override fun onResponse(call: Call, response: Response) {
            synchronized(this) {
                if (!discarded && !call.isCanceled() && response.code == 200 && !expired()) {
                    this.response = response
                    ready.countDown()
                    return
                }
                ready.countDown()
            }
            response.close()
        }

        fun discard() {
            // pause, seek and channel changes can all invalidate a slot on the UI thread.
            // Detach immediately. OkHttp may drain an HTTP/1 body even after cancel().
            val abandoned = synchronized(this) {
                if (discarded) return
                discarded = true
                ready.countDown()
                response.also { response = null }
            }
            cleanup.execute {
                call.cancel()
                abandoned?.close()
            }
        }

        fun claim(request: Request): Response? {
            try {
                if (request.headers == call.request().headers && !expired() &&
                    ready.await(1_500, TimeUnit.MILLISECONDS) && !expired()
                ) return synchronized(this) { response.also { response = null } }
            } catch (_: InterruptedException) {
                discard()
                Thread.currentThread().interrupt()
                throw InterruptedIOException()
            }
            discard()
            return null
        }
    }
}
