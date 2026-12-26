package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ExecutionException
import java.security.cert.CertificateExpiredException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

class StartupHlsPolicyTest {
    private val closed = IOException(ExecutionException(SSLHandshakeException("Connection closed")))

    @Test fun retryOnceBeforeReturningToRouteSelection() {
        assertEquals(200L, startupHandshakeDelayMs(closed, 1, false))
        assertEquals(C.TIME_UNSET, startupHandshakeDelayMs(closed, 2, false))
    }

    @Test fun expiredCertificateBeforeFirstFrameSkipsRetriesAcrossWrappedErrors() {
        val expired = IOException(ExecutionException(
            SSLHandshakeException("Chain validation failed").apply { initCause(CertificateExpiredException()) },
        ))
        assertEquals(C.TIME_UNSET, startupHandshakeDelayMs(expired, 1, false, relay = true))
        assertEquals(C.TIME_UNSET, startupHandshakeDelayMs(expired, 1, false))
        assertNull(startupHandshakeDelayMs(expired, 1, true, relay = true))
    }

    @Test fun relayKeepsTransientRetriesButDoesNotRetryAnUnverifiedHost() {
        assertNull(startupHandshakeDelayMs(closed, 1, false, relay = true))
        assertNull(startupHandshakeDelayMs(SocketTimeoutException(), 3, false, relay = true))
        assertNull(startupHandshakeDelayMs(IOException("CertificateExpiredException"), 1, false, relay = true))
        val invalidHost = SSLPeerUnverifiedException("Host not verified")
        assertEquals(C.TIME_UNSET, startupHandshakeDelayMs(invalidHost, 1, false, relay = true))
    }

    @Test fun preserveNormalRetriesOncePlaybackHasStarted() {
        assertNull(startupHandshakeDelayMs(closed, 2, true))
    }

    @Test fun leaveSlowOrUnrelatedFailuresAlone() {
        assertNull(startupHandshakeDelayMs(SocketTimeoutException(), 2, false))
        assertNull(startupHandshakeDelayMs(IOException("SSLHandshakeException"), 2, false))
    }
}
