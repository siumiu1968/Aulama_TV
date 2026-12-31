package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import okhttp3.Call
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class LiveSegmentPrefetchTest {
    private val server = MockWebServer()
    private val transport = OkHttpClient()
    private val queue = LiveSegmentPrefetch(transport)
    private val player = transport.newBuilder().addInterceptor(queue).build()

    private fun segment(seq: Long, path: String) = LiveSegmentPrefetch.Segment(seq, server.url(path))

    private fun get(path: String, label: String = "first", range: Boolean = false): String {
        val request = Request.Builder().url(server.url(path)).header("X-Session", label)
        if (range) request.header("Range", "bytes=3-")
        return player.newCall(request.build()).execute().use { it.body!!.string() }
    }

    private fun takePath() = server.takeRequest(2, TimeUnit.SECONDS)?.path

    @After fun close() {
        queue.update(emptyList())
        server.shutdown()
    }

    @Test fun nextSegmentStartsBeforeDemandAndIsConsumedOnce() {
        queue.update(listOf(segment(5, "/a"), segment(6, "/b"), segment(7, "/c")))
        for (body in listOf("a", "b", "c", "retry")) server.enqueue(MockResponse().setBody(body))
        assertEquals("a", get("/a"))
        assertEquals("/a", takePath())
        assertEquals("/b", takePath())
        assertEquals(2, server.requestCount)
        assertEquals("b", get("/b"))
        assertEquals("/c", takePath())
        assertEquals("c", get("/c"))
        assertEquals("retry", get("/c"))
        assertEquals(4, server.requestCount)
    }

    @Test fun downloadsTheNextBodyWhileThePlayerIsStillReadingTheCurrentSegment() {
        val received = CountDownLatch(1)
        val body = "b".repeat(512 * 1024)
        val monitored = transport.newBuilder().eventListener(object : EventListener() {
            override fun responseBodyEnd(call: Call, byteCount: Long) {
                if (call.request().url.encodedPath == "/b" && byteCount == body.length.toLong()) {
                    received.countDown()
                }
            }
        }).build()
        val pending = LiveSegmentPrefetch(monitored)
        val live = monitored.newBuilder().addInterceptor(pending).build()
        pending.update(listOf(segment(10, "/a"), segment(11, "/b")))
        server.enqueue(MockResponse().setBody("first"))
        server.enqueue(MockResponse().setBody(body))
        fun response(path: String) = live.newCall(Request.Builder().url(server.url(path)).build()).execute()
        try {
            response("/a").use { first ->
                assertTrue(received.await(2, TimeUnit.SECONDS))
                assertEquals("first", first.body!!.string())
            }
            response("/b").use { assertEquals(body, it.body!!.string()) }
            assertEquals(2, server.requestCount)
        } finally {
            pending.update(emptyList())
        }
    }

    @Test fun aSlowTailDoesNotHideTheReadyPrefixOrTriggerASecondDownload() {
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val timedOut = AtomicBoolean()
        val network = transport.newBuilder().addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            if (chain.request().url.encodedPath != "/b") return@addNetworkInterceptor response
            val original = response.body!!
            val source = object : ForwardingSource(original.source()) {
                private var first = true
                override fun read(sink: Buffer, byteCount: Long): Long {
                    if (first) {
                        first = false
                        return super.read(sink, 1)
                    }
                    started.countDown()
                    if (!resume.await(3, TimeUnit.SECONDS)) timedOut.set(true)
                    return super.read(sink, byteCount)
                }
            }
            response.newBuilder().body(source.buffer().asResponseBody(null, original.contentLength())).build()
        }.build()
        val pending = LiveSegmentPrefetch(network)
        val live = network.newBuilder().addInterceptor(pending).build()
        pending.update(listOf(segment(10, "/a"), segment(11, "/b")))
        for (body in listOf("a", "next", "duplicate")) server.enqueue(MockResponse().setBody(body))
        fun request(path: String) = live.newCall(Request.Builder().url(server.url(path)).build())
        try {
            request("/a").execute().close()
            assertTrue(started.await(2, TimeUnit.SECONDS))
            request("/b").execute().use {
                // Once handed off, an update must not cancel the player's body.
                pending.update(emptyList())
                val source = it.body!!.source()
                assertEquals("n", source.readUtf8(1))
                resume.countDown()
                assertEquals("ext", source.readUtf8())
                assertEquals(false, timedOut.get())
            }
            assertEquals(2, server.requestCount)
        } finally {
            resume.countDown()
            pending.update(emptyList())
        }
    }

    @Test fun preservesTheUnreadTailOfAnOversizedChunkedSegment() {
        val data = "0123456789abcd".repeat(210_000)
        queue.update(listOf(segment(5, "/a"), segment(6, "/b")))
        server.enqueue(MockResponse().setBody("first"))
        server.enqueue(MockResponse().setChunkedBody(data, 8191))
        assertEquals("first", get("/a"))
        assertEquals("/a", takePath())
        assertEquals("/b", takePath())
        assertEquals(data, get("/b"))
        assertEquals(2, server.requestCount)
    }

    @Test fun neverReusesAChangedSessionOrAnOldSequence() {
        for (changedSession in listOf(false, true)) {
            queue.update(listOf(segment(5, "/a"), segment(6, "/b")))
            for (body in listOf("a", "stale", "fresh")) server.enqueue(MockResponse().setBody(body))
            get("/a")
            assertEquals("/a", takePath())
            assertEquals("/b", takePath())
            if (!changedSession) queue.update(listOf(segment(8, "/b")))
            assertEquals("fresh", get("/b", if (changedSession) "second" else "first"))
            assertEquals("/b", takePath())
        }
    }

    @Test fun canOverlapLatencyButNeverReadsTheNextBodyOutOfOrder() {
        val waiting = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/b") {
                    waiting.countDown()
                    return MockResponse().setBody("next")
                }
                val overlapped = waiting.await(2, TimeUnit.SECONDS)
                return MockResponse().setBody(if (overlapped) "first" else "timeout")
            }
        }
        queue.update(listOf(segment(10, "/a"), segment(11, "/b")))
        val live = player.newBuilder().eventListener(queue).build()
        fun read(path: String) = live.newCall(Request.Builder().url(server.url(path)).build())
            .execute().use { it.body!!.string() }
        assertEquals("first", read("/a"))
        assertEquals("next", read("/b"))
        assertEquals(2, server.requestCount)
    }

    @Test fun invalidationCancelsAndClosesOnTheNetworkExecutor() {
        val caller = Thread.currentThread()
        val cancelThread = AtomicReference<Thread>()
        val cancelled = CountDownLatch(1)
        val received = CountDownLatch(1)
        val network = transport.newBuilder().eventListener(object : EventListener() {
            override fun canceled(call: Call) {
                cancelThread.set(Thread.currentThread())
                cancelled.countDown()
            }
            override fun responseHeadersEnd(call: Call, response: okhttp3.Response) {
                if (call.request().url.encodedPath == "/b") received.countDown()
            }
        }).build()
        val pending = LiveSegmentPrefetch(network)
        val live = network.newBuilder().addInterceptor(pending).build()
        pending.update(listOf(segment(10, "/a"), segment(11, "/b")))
        server.enqueue(MockResponse().setBody("a"))
        server.enqueue(MockResponse().setBody("next").setBodyDelay(400, TimeUnit.MILLISECONDS))
        live.newCall(Request.Builder().url(server.url("/a")).build()).execute().use {
            assertEquals("a", it.body!!.string())
        }
        assertEquals(true, received.await(2, TimeUnit.SECONDS))
        pending.update(emptyList())
        assertEquals(true, cancelled.await(2, TimeUnit.SECONDS))
        assertEquals(false, cancelThread.get() === caller)
    }

    @Test fun clearingTheWindowDiscardsTheOldChannelResponse() {
        queue.update(listOf(segment(5, "/a"), segment(6, "/b")))
        for (body in listOf("a", "old", "fresh")) server.enqueue(MockResponse().setBody(body))
        get("/a")
        assertEquals("/a", takePath())
        assertEquals("/b", takePath())
        queue.update(emptyList())
        assertEquals("fresh", get("/b"))
        assertEquals(3, server.requestCount)
    }

    @Test fun failedSpeculationLeavesRegularLoadingIntact() {
        queue.update(listOf(segment(5, "/a"), segment(6, "/b")))
        server.enqueue(MockResponse().setBody("a"))
        server.enqueue(MockResponse().setResponseCode(502))
        server.enqueue(MockResponse().setBody("recovered"))
        get("/a")
        assertEquals("recovered", get("/b"))
        assertEquals(3, server.requestCount)
    }

    @Test fun speculationNeverReadsOrAltersPlaybackCookies() {
        var cookies = emptyList<Cookie>()
        val client = transport.newBuilder().cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                error("speculative cookie leaked into playback")
            }

            override fun loadForRequest(url: HttpUrl) = cookies
        }).build()
        val pending = LiveSegmentPrefetch(client)
        val live = client.newBuilder().addInterceptor(pending).eventListener(pending).build()
        fun read(path: String) = live.newCall(Request.Builder().url(server.url(path)).build())
            .execute().use { it.body!!.string() }
        pending.update(listOf(segment(1, "/a"), segment(2, "/b")))
        // The two sockets may reach the server in either order.
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when {
                request.path == "/a" -> MockResponse().setBody("a")
                request.path != "/b" -> MockResponse().setResponseCode(404)
                request.getHeader("Cookie") == null ->
                    MockResponse().setBody("stale").addHeader("Set-Cookie: private=1; Path=/")
                else -> MockResponse().setBody("fresh")
            }
        }
        try {
            assertEquals("a", read("/a"))
            val pair = List(2) { checkNotNull(server.takeRequest(2, TimeUnit.SECONDS)) }
            assertEquals(setOf("/a", "/b"), pair.map { it.path }.toSet())
            assertTrue(pair.all { it.getHeader("Cookie") == null })
            cookies = listOf(Cookie.parse(server.url("/"), "viewer=2; Path=/")!!)
            assertEquals("fresh", read("/b"))
            assertEquals("viewer=2", server.takeRequest(2, TimeUnit.SECONDS)?.getHeader("Cookie"))
            assertEquals("a", read("/a"))
            assertEquals("/a", takePath())
            assertNull(server.takeRequest(120, TimeUnit.MILLISECONDS))
        } finally {
            pending.update(emptyList())
        }
    }

    @Test fun noPredictionAcrossRangesGapsOriginsOrRepeatedUris() {
        val a = segment(1, "/a")
        val b = segment(2, "/b")
        for (window in listOf(
            listOf(a, b.copy(sequence = 3)),
            listOf(a, b.copy(url = b.url.newBuilder().port(1).build())),
            listOf(a, b, a.copy(sequence = 3)),
            listOf(a, b),
        )) {
            queue.update(window)
            server.enqueue(MockResponse().setBody("a"))
            assertEquals("a", get("/a", range = window.size == 2 && window[1] == b))
            assertEquals("/a", takePath())
            assertNull(server.takeRequest(80, TimeUnit.MILLISECONDS))
        }
    }

    @Test fun fullBufferFinishesTheCurrentPrefetchWithoutStartingAnother() {
        val live = listOf(segment(1, "/a"), segment(2, "/b"), segment(3, "/c"))
        queue.update(live)
        for (value in listOf("a", "b", "duplicate")) server.enqueue(MockResponse().setBody(value))
        assertEquals("a", get("/a"))
        assertEquals("/a", takePath())
        assertEquals("/b", takePath())

        queue.update(live, allowNext = false)
        assertEquals("b", get("/b"))
        assertNull(server.takeRequest(150, TimeUnit.MILLISECONDS))
    }

    @Test fun staleSlotIsStillDroppedWhenTheBufferFills() {
        val a = segment(1, "/a")
        val b = segment(2, "/b")
        queue.update(listOf(a, b))
        for (value in listOf("a", "old", "latest")) server.enqueue(MockResponse().setBody(value))
        assertEquals("a", get("/a"))
        assertEquals("/a", takePath())
        assertEquals("/b", takePath())

        queue.update(listOf(a, b.copy(sequence = 12)), allowNext = false)
        assertEquals("latest", get("/b"))
        assertEquals("/b", takePath())
    }

    @Test fun slowHeadersOnTheRequestedSegmentDoNotRestartTheSameGet() {
        queue.update(listOf(segment(5, "/a"), segment(6, "/b")))
        server.enqueue(MockResponse().setBody("a"))
        server.enqueue(MockResponse().setBody("original").setHeadersDelay(2200, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setBody("duplicate"))
        assertEquals("a", get("/a"))
        assertEquals("/a", takePath())
        assertEquals("/b", takePath())
        assertEquals("original", get("/b"))
        assertEquals(2, server.requestCount)
    }

    @Test fun cancelledDemandDoesNotWaitForSlowHeadersOrRetryTheSegment() {
        queue.update(listOf(segment(5, "/a"), segment(6, "/b")))
        server.enqueue(MockResponse().setBody("a"))
        server.enqueue(MockResponse().setBody("too late").setHeadersDelay(2400, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setBody("duplicate"))
        get("/a")
        assertEquals("/a", takePath())
        assertEquals("/b", takePath())
        val started = CountDownLatch(1)
        val done = CountDownLatch(1)
        val caught = AtomicReference<Throwable>()
        val client = transport.newBuilder().addInterceptor {
            started.countDown()
            it.proceed(it.request())
        }.addInterceptor(queue).build()
        val call = client.newCall(Request.Builder().url(server.url("/b")).header("X-Session", "first").build())
        val reader = kotlin.concurrent.thread {
            try {
                call.execute().use { it.body!!.string() }
            } catch (error: Throwable) {
                caught.set(error)
            } finally {
                done.countDown()
            }
        }
        try {
            assertTrue(started.await(1, TimeUnit.SECONDS))
            call.cancel()
            assertTrue(done.await(900, TimeUnit.MILLISECONDS))
            assertTrue(caught.get() is java.io.IOException)
            assertEquals(2, server.requestCount)
        } finally {
            call.cancel()
            reader.join(3_000)
        }
    }

    @Test fun pendingHeaderWaitHonoursAShorterPlayerDeadline() {
        queue.update(listOf(segment(5, "/a"), segment(6, "/b"), segment(7, "/c"), segment(8, "/d")))
        server.enqueue(MockResponse().setBody("a"))
        server.enqueue(MockResponse().setBody("late").setHeadersDelay(800, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setBody("c"))
        server.enqueue(MockResponse().setBody("d"))
        get("/a")
        assertEquals("/a", takePath())
        assertEquals("/b", takePath())
        val shortTimeout = player.newBuilder().readTimeout(250, TimeUnit.MILLISECONDS).build()
        val request = Request.Builder().url(server.url("/b")).header("X-Session", "first").build()
        assertThrows(java.net.SocketTimeoutException::class.java) {
            shortTimeout.newCall(request).execute().use { it.body!!.string() }
        }
        assertEquals(2, server.requestCount)
        // A timed-out claim must not block the next live segment.
        assertEquals("c", get("/c"))
        assertEquals("/c", takePath())
        assertEquals("/d", takePath())
        assertEquals("d", get("/d"))
    }
}
