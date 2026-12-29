package top.yogiczy.mytv.tv.account

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AulamaAccountManagerTokenTest {
    @Test
    fun `authorized operation refreshes rotated token and reuses valid access token`() = runBlocking {
        var now = 10_000L
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(
            gateway = gateway,
            refreshTokenStore = store,
            deviceName = "Test TV",
            appVersion = "test",
            nowMs = { now },
        )

        assertEquals("access-1", manager.withAccessToken { it })
        assertEquals("access-1", manager.withAccessToken { it })
        assertEquals(1, gateway.refreshCount)
        assertEquals("refresh-1", (store.load() as RefreshTokenLoadResult.Available).token)
        assertTrue(manager.state.value is AulamaAccountState.SignedIn)

        now += 10 * 60 * 1_000L
        assertEquals("access-2", manager.withAccessToken { it })
        assertEquals(2, gateway.refreshCount)
        assertEquals("refresh-2", (store.load() as RefreshTokenLoadResult.Available).token)
    }

    @Test
    fun relayRenewalStartsWhenTheStandbyWindowWouldClose() = runBlocking {
        var now = 0L
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { now }
        manager.accessToken()
        val url = "https://source.example/live"
        assertEquals(45_000L, manager.refreshDelayMs(90L)) // Retry after a network error.
        now = 1_700L // Time spent waiting for a profile after receiving the token.
        now += manager.refreshDelayMs(300L)
        assertEquals(220_000L, now)
        now--
        checkNotNull(manager.prepareRelayPlan(url, null, null))
        now++
        assertNull(manager.prepareRelayPlan(url, null, null))
        assertEquals(1, gateway.refreshCount)

        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        gateway.onRefresh = { started.complete(Unit); finish.await() }
        val renewal = async { manager.accessToken(forceRefresh = true) }
        withTimeout(2_000) { started.await() }
        val standby = async(start = CoroutineStart.UNDISPATCHED) { manager.prepareRelayPlan(url, null, null) }
        finish.complete(Unit)
        withTimeout(2_000) {
            renewal.await()
            checkNotNull(standby.await())
        }
        assertEquals(2, gateway.refreshCount)
        assertEquals(2, gateway.planCount)
        manager.logout()
    }

    @Test
    fun directOnlyAndShortSessionsKeepTheirRenewalSchedule() = runBlocking {
        val gateway = FakeGateway().apply { admin = false }
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
        manager.accessToken()
        assertEquals(240_000L, manager.refreshDelayMs(300L))
        assertEquals(45_000L, manager.refreshDelayMs(90L))
        assertEquals(5_000L, manager.refreshDelayMs(8L))
        assertNull(manager.prepareRelayPlan("https://source.example/live", null, null))
        manager.logout()
    }

    @Test
    fun `neighbour planning never refreshes or authorizes and reuse requires a fresh exact match`() = runBlocking {
        var now = 0L
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { now }
        val url = "https://source.example/live"
        assertEquals(null, manager.prepareRelayPlan(url, null, null))
        assertEquals(0, gateway.refreshCount)
        manager.withAccessToken { it }
        AulamaPlaybackAuthorization.clear()
        val plan = checkNotNull(manager.prepareRelayPlan(url, null, null))
        val relay = plan.candidates.single().url
        assertTrue(AulamaPlaybackAuthorization.headersFor(relay).isEmpty())
        assertEquals("jp_relay", manager.playbackCandidates(url, null, null, plan).first().id)
        assertEquals(1, gateway.planCount)
        assertTrue(AulamaPlaybackAuthorization.headersFor(relay).isNotEmpty())
        manager.playbackCandidates(url, null, "other", plan)
        manager.playbackCandidates(url + "2", null, null, plan)
        manager.playbackCandidates(url, "different", null, plan)
        assertEquals(4, gateway.planCount)
        now = 20_001L
        manager.playbackCandidates(url, null, null, plan)
        assertEquals(5, gateway.planCount)
        manager.logout()
        assertEquals("direct", manager.playbackCandidates(url, null, null, plan).single().id)
        assertTrue(AulamaPlaybackAuthorization.headersFor(relay).isEmpty())
        assertEquals(5, gateway.planCount)
    }

    @Test
    fun `only a slow plan GET gets a backup and first responder cancels the other`() = runBlocking {
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
        val token = checkNotNull(manager.withAccessToken { it })
        val session = manager.state.value as AulamaAccountState.SignedIn
        var calls = 0
        var cancelled = 0
        val result = manager.resolveSlowPlan(session, 40L) {
            if (++calls == 1) {
                try { awaitCancellation() } finally { cancelled++ }
            }
            gateway.resolveRelayPlan(token, "https://source.example/live", null, null)
        }
        assertEquals("jp_relay", result.single().id)
        assertEquals(2, calls)
        assertEquals(1, cancelled)
        assertEquals(1, gateway.refreshCount)
        assertTrue(manager.resolveSlowPlan(session, 80L) { calls++; emptyList() }.isEmpty())
        assertEquals(3, calls)
        val timeout = withTimeoutOrNull(200L) {
            manager.resolveSlowPlan(session, 20L) {
                calls++
                try { awaitCancellation() } finally { cancelled++ }
            }
        }
        assertEquals(null, timeout)
        assertEquals(5, calls)
        assertEquals(3, cancelled)
        assertTrue(manager.resolveSlowPlan(session, 20L) {
            calls++
            manager.logout()
            awaitCancellation()
        }.isEmpty())
        assertEquals(6, calls)
    }

    @Test
    fun overlappingPlanDoesNotLoseAValidReplyWhenOneConnectionFails() = runBlocking {
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
        val token = checkNotNull(manager.withAccessToken { it })
        val session = manager.state.value as AulamaAccountState.SignedIn
        for (failedBackup in listOf(false, true)) {
            val calls = mutableListOf<Boolean>()
            val backupStarted = CompletableDeferred<Unit>()
            val result = withTimeout(2_000L) {
                manager.resolveSlowPlan(session, 20L) { backup ->
                    calls += backup
                    if (backup) backupStarted.complete(Unit)
                    backupStarted.await()
                    if (backup == failedBackup) {
                        if (backup) throw AulamaAccountApiException.HttpFailure(502)
                        throw IOException("connection reset")
                    }
                    delay(20)
                    gateway.resolveRelayPlan(token, "https://source.example/live", null, null)
                }
            }
            assertEquals(listOf(false, true), calls)
            assertEquals("jp_relay", result.single().id)
        }
        assertEquals(1, gateway.refreshCount)
    }

    @Test
    fun twoUnavailablePlanConnectionsEndWithoutAThirdAttempt() = runBlocking {
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
        manager.withAccessToken { it }
        val session = manager.state.value as AulamaAccountState.SignedIn
        val attempts = mutableListOf<Boolean>()
        val plan = withTimeout(1_000L) {
            manager.resolveSlowPlan(session, 20L) { alternate ->
                attempts += alternate
                throw AulamaAccountApiException.HttpFailure(504)
            }
        }
        assertTrue(plan.isEmpty())
        assertEquals(listOf(false, true), attempts)
    }

    @Test
    fun anAuthorizationFailureDoesNotStartASecondPlanRequest() = runBlocking {
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
        manager.withAccessToken { it }
        val session = manager.state.value as AulamaAccountState.SignedIn
        val calls = mutableListOf<Boolean>()
        val failure = runCatching {
            manager.resolveSlowPlan(session, 20L) { backup ->
                calls += backup
                throw AulamaAccountApiException.Unauthorized()
            }
        }.exceptionOrNull()
        assertTrue(failure is AulamaAccountApiException.Unauthorized)
        assertEquals(listOf(false), calls)
    }

    @Test
    fun activeRelayUpdatesChildRequestsAcrossRenewalsWithoutRetuning() = runBlocking {
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
        manager.accessToken()
        val relay = manager.playbackCandidates("https://source.example/live", null, null).first().url
        val session = checkNotNull(AulamaPlaybackAuthorization.sessionFor(relay))
        val segment = Request.Builder().url("https://aulama.org/hermes-api/iptv/proxy?sig=sample")
            .header("Authorization", "Bearer access-1").build()
        assertSame(segment, session.forRequest(segment))
        for (i in 2..3) {
            manager.accessToken(forceRefresh = true)
            val signed = session.forRequest(segment)
            assertEquals("Bearer access-$i", signed.header("Authorization"))
            assertEquals(segment.url, signed.url)
            assertEquals("Bearer access-$i", AulamaPlaybackAuthorization.headersFor(relay)["Authorization"])
        }
        assertEquals(1, gateway.planCount)
        val unsigned = segment.newBuilder().removeHeader("Authorization").build()
        assertSame(unsigned, session.forRequest(unsigned))
        val external = segment.newBuilder().url("https://example.org/part").build()
        assertNull(session.forRequest(external).header("Authorization"))
        manager.logout()
        assertNull(session.forRequest(segment).header("Authorization"))
        store.save("new-login")
        manager.accessToken()
        manager.playbackCandidates("https://source.example/live", null, null)
        assertNull(session.forRequest(segment).header("Authorization"))
        assertEquals("Bearer access-4", AulamaPlaybackAuthorization.headersFor(relay)["Authorization"])
        manager.logout()
    }

    @Test
    fun roleOrAccountChangesRevokeAnExistingRelay() = runBlocking {
        for (changedOwner in listOf(false, true)) {
            val gateway = FakeGateway()
            val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
            val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
            manager.accessToken()
            val relay = manager.playbackCandidates("https://source.example/live", null, null).first().url
            val session = checkNotNull(AulamaPlaybackAuthorization.sessionFor(relay))
            if (changedOwner) gateway.owner = "owner-2" else gateway.admin = false
            manager.accessToken(forceRefresh = true)
            assertTrue(session.headers().isEmpty())
            assertTrue(AulamaPlaybackAuthorization.headersFor(relay).isEmpty())
            manager.logout()
        }
    }

    @Test
    fun cancelledTuneDoesNotDiscardARotationOrStartAnotherRefresh() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        var now = 0L
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { now }
        assertEquals("access-1", manager.accessToken())
        now += 260_000L
        gateway.onRefresh = { started.complete(Unit); finish.await() }
        val tune = async { manager.playbackCandidates("https://example.test/stream", null, null) }
        withTimeout(2_000) { started.await() }
        tune.cancelAndJoin()
        val next = async { manager.accessToken() }
        finish.complete(Unit)
        assertEquals("access-2", withTimeout(2_000) { next.await() })
        assertEquals(2, gateway.refreshCount)
        assertEquals("refresh-2", (store.load() as RefreshTokenLoadResult.Available).token)
        assertEquals(0, gateway.planCount)
        manager.logout()
    }

    @Test
    fun overlappingScheduledAndForegroundRenewalsShareOneRotation() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
        manager.accessToken()
        gateway.onRefresh = { started.complete(Unit); finish.await() }
        val scheduled = async { manager.accessToken(forceRefresh = true) }
        withTimeout(2_000) { started.await() }
        val foreground = async(start = CoroutineStart.UNDISPATCHED) { manager.accessToken(forceRefresh = true) }
        finish.complete(Unit)
        assertEquals("access-2", withTimeout(2_000) { scheduled.await() })
        assertEquals("access-2", withTimeout(2_000) { foreground.await() })
        assertEquals(2, gateway.refreshCount)
        manager.logout()
    }

    @Test
    fun logoutDuringRenewalCannotRestoreThePreviousSession() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val gateway = FakeGateway()
        val store = MemoryRefreshTokenStore().apply { save("refresh-0") }
        val manager = AulamaAccountManager(gateway, store, "TV", "test") { 0L }
        manager.accessToken()
        gateway.onRefresh = { started.complete(Unit); finish.await() }
        val renewal = async { manager.accessToken(forceRefresh = true) }
        withTimeout(2_000) { started.await() }
        manager.logout()
        finish.complete(Unit)
        assertNull(withTimeout(2_000) { renewal.await() })
        assertTrue(manager.state.value is AulamaAccountState.Guest)
        assertSame(RefreshTokenLoadResult.Missing, store.load())
    }

    private class FakeGateway : AulamaAccountGateway {
        var owner = "owner-1"
        var admin = true
        var planCount = 0
        var refreshCount = 0
        var onRefresh: suspend () -> Unit = {}

        override suspend fun startDevicePairing(
            deviceName: String,
            appVersion: String,
        ): DeviceStartResponse = error("Not used")

        override suspend fun pollDeviceToken(deviceCode: String): DeviceTokenPollResult =
            error("Not used")

        override suspend fun refresh(refreshToken: String): AulamaSessionTokens {
            refreshCount += 1
            onRefresh()
            return AulamaSessionTokens(
                accessToken = "access-$refreshCount",
                refreshToken = "refresh-$refreshCount",
                expiresInSeconds = 5 * 60L,
            )
        }

        override suspend fun getProfile(accessToken: String): AulamaAccountProfile =
            AulamaAccountProfile(
                id = owner,
                email = "owner@example.com",
                displayName = "Owner",
                role = if (admin) "super_admin" else "user",
                isSuperAdmin = admin,
            )

        override suspend fun getSync(accessToken: String): AulamaSyncDocument = error("Not used")

        override suspend fun putSync(
            accessToken: String,
            expectedRevision: Long,
            payload: AulamaSyncPayload,
        ): AulamaSyncDocument = error("Not used")

        override suspend fun resolveRelayPlan(
            accessToken: String,
            url: String,
            referrer: String?,
            userAgent: String?,
            alternateConnection: Boolean,
        ): List<AulamaPlanCandidate> {
            planCount++
            return listOf(AulamaPlanCandidate(
                "jp_relay", "JP", "https://aulama.org/hermes-api/iptv/hls?relay=jp",
                AulamaCandidateAuthorization.BEARER, AulamaPlaybackTransport.RELAY,
            ))
        }
    }
}
