package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ExecutionException
import javax.net.ssl.SSLHandshakeException

class StartupHlsPolicyTest {
    private val closed = IOException(ExecutionException(SSLHandshakeException("Connection closed")))

    @Test fun retryOnceBeforeReturningToRouteSelection() {
        assertEquals(200L, startupHandshakeDelayMs(closed, 1, false))
        assertEquals(C.TIME_UNSET, startupHandshakeDelayMs(closed, 2, false))
    }

    @Test fun preserveNormalRetriesOncePlaybackHasStarted() {
        assertNull(startupHandshakeDelayMs(closed, 2, true))
    }

    @Test fun leaveSlowOrUnrelatedFailuresAlone() {
        assertNull(startupHandshakeDelayMs(SocketTimeoutException(), 2, false))
        assertNull(startupHandshakeDelayMs(IOException("SSLHandshakeException"), 2, false))
    }
}
