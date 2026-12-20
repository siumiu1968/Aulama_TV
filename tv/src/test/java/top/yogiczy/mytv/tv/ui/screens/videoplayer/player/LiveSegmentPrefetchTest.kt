package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
}
