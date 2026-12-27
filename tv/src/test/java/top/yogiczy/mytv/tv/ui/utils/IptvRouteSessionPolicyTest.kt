package top.yogiczy.mytv.tv.ui.utils

import org.junit.Assert.*
import org.junit.Test
import top.yogiczy.mytv.core.data.entities.channel.ChannelRoute

class IptvRouteSessionPolicyTest {
    @Test
    fun shortPressStepsBothWaysInListOrderWithoutChangingThePin() {
        val policy = IptvRouteSessionPolicy()
        policy.selectManual(3)
        assertEquals(4, policy.adjacentIndex(0, 5, forward = false))
        assertEquals(0, policy.adjacentIndex(4, 5, forward = true))
        assertEquals(2, policy.adjacentIndex(3, 5, forward = false))
        assertEquals(4, policy.adjacentIndex(3, 5, forward = true))
        assertEquals(3, policy.manualRouteIndex)
    }

    @Test
    fun shortPressCannotRetuneSingleSourceOrStaleChannels() {
        val policy = IptvRouteSessionPolicy()
        for (forward in listOf(false, true)) {
            assertNull(policy.adjacentIndex(0, 0, forward))
            assertNull(policy.adjacentIndex(0, 1, forward))
            assertNull(policy.adjacentIndex(-1, 3, forward))
            assertNull(policy.adjacentIndex(3, 3, forward))
        }
    }

    @Test
    fun switchingBackToAutomaticReranksSourcesUnlessManuallyPinned() {
        val policy = IptvRouteSessionPolicy()
        assertEquals(2, policy.sourceOnTransportChange(2, automatic = false))
        assertNull(policy.sourceOnTransportChange(2, automatic = true))
        policy.selectManual(1)
        assertEquals(1, policy.sourceOnTransportChange(2, automatic = true))
        policy.beginSession(null)
        assertNull(policy.sourceOnTransportChange(0, automatic = true))
    }

    @Test
    fun manualFirstRouteSurvivesLearnedThirdRouteAndBackgroundProbes() {
        val policy = IptvRouteSessionPolicy()
        policy.beginSession(0)
        val routes = listOf(ChannelRoute("first"), ChannelRoute("second"), ChannelRoute("third"))
        val order = mergeRouteAttemptOrder(routes, listOf("third"), listOf(2, 1, 0), 0)
        val measured = reorderUnattemptedRoutesByProbe(
            routes, order, 0,
            listOf(IptvRouteProbeResult(2, IptvRouteProbeStatus.AVAILABLE, 10)),
            mapOf(0 to 40.0, 2 to 95.0),
        )
        assertEquals(0, measured.first())
        assertFalse(policy.allowsSoftSwitch(0))
        assertTrue(policy.allowsSoftSwitch(2))
    }

    @Test
    fun selectingActiveRouteStillEstablishesManualIntent() {
        val policy = IptvRouteSessionPolicy()
        policy.beginSession(null)
        assertTrue(policy.allowsSoftSwitch(2))
        policy.selectManual(2)
        assertFalse(policy.allowsSoftSwitch(2))
        policy.beginSession(null)
        assertTrue(policy.allowsSoftSwitch(2))
    }

}
