package top.yogiczy.mytv.tv.account

import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AulamaRelayTransportTest {
    @Test
    fun planAndRelayShareTransportButOnlyRelayFollowsHttpsRedirects() {
        val account = StrictAulamaHttpClient.create()
        val relay = StrictAulamaHttpClient.relayBuilder().build()
        assertSame(account.connectionPool, relay.connectionPool)
        assertSame(account.sslSocketFactory, relay.sslSocketFactory)
        assertSame(account.dns, relay.dns)
        assertFalse(account.followRedirects)
        assertTrue(relay.followRedirects)
        assertFalse(relay.followSslRedirects)
    }

    @Test
    fun bearerIsRestrictedToTheTrustedOrigin() {
        fun request(url: String) = Request.Builder()
            .url(url).header("Authorization", "Bearer fixture").build()

        val segment = request("https://aulama.org/hermes-api/iptv/proxy?sig=a%2Fb")
        assertSame(segment, StrictAulamaHttpClient.relayRequest(segment))
        listOf(
            "http://aulama.org/video",
            "https://aulama.org:444/video",
            "https://aulama.org.example/video",
            "https://user@aulama.org/video",
        ).forEach { url ->
            assertNull(StrictAulamaHttpClient.relayRequest(request(url)).header("Authorization"))
        }
    }

    @Test
    fun externalPlaylistChildAndItsRedirectKeepSignatureWithoutBearer() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/part?sig=a%2Fb%3D"))
            server.enqueue(MockResponse().setBody("part"))
            val request = Request.Builder().url(server.url("/start"))
                .header("Authorization", "Bearer fixture").build()
            val relay = StrictAulamaHttpClient.relayBuilder().build()
            relay.newCall(request).execute().use { assertEquals("part", it.body?.string()) }
            assertNull(server.takeRequest().getHeader("Authorization"))
            val part = server.takeRequest()
            assertEquals("/part?sig=a%2Fb%3D", part.path)
            assertNull(part.getHeader("Authorization"))
        }
    }
}
