package top.yogiczy.mytv.tv.ui.utils

/** At normal live speed, playable media received = played time + change in queued media.
 * Measure on the existing player heartbeat, never by downloading a second stream. */
internal class LiveSupplyMeter {
    private var start = -1L
    private var last = 0L
    private var queuedAtStart = 0L
    private var midpointMs: Long? = null
    private var stalledMs = 0L
    private var stallStart = -1L
    private var severeShortageAt: Long? = null

    // Act only during a second real interruption. A bursty link may refill
    // between samples, so an old shortage never interrupts playing video.
    fun starvedAgain(now: Long, recentStalls: Int): Boolean =
        recentStalls >= 2 && stallStart >= 0L && now - stallStart >= 1_500L &&
            severeShortageAt?.let { now - it in 0L..12_000L } == true

    fun reset() {
        severeShortageAt = null
        start = -1L
        midpointMs = null
        stalledMs = 0L
        stallStart = -1L
    }

    fun buffering(now: Long, stalled: Boolean) {
        if (start < 0L) return
        if (stalled && stallStart < 0L) stallStart = now
        if (!stalled && stallStart >= 0L) {
            stalledMs += (now - stallStart).coerceAtLeast(0L)
            stallStart = -1L
        }
    }

    fun sample(now: Long, queuedMs: Long, stalled: Boolean): Double? {
        if (queuedMs !in 0L..120_000L || (start >= 0 && now - last !in 0L..3_500L)) {
            reset()
            return null
        }
        last = now
        if (start < 0) {
            start = now
            queuedAtStart = queuedMs
        }
        buffering(now, stalled)
        val elapsed = now - start
        if (elapsed < 12_000L) return null
        val blocked = stalledMs + if (stallStart >= 0) now - stallStart else 0L
        val received = elapsed - blocked + queuedMs - queuedAtStart
        val ratio = received.toDouble() / elapsed
        // Let normal playlist bursts catch up. A very early verdict needs
        // repeated or extended actual starvation, not a single slow segment.
        if (midpointMs == null) midpointMs = queuedMs
        val draining = midpointMs?.let { mid -> queuedAtStart - mid >= 2_000L && mid - queuedMs >= 2_000L } == true
        val starved = queuedMs < 3_000L && (blocked >= 3_000L || draining)
        if (elapsed < 24_000L && !(starved && blocked >= 6_000L && ratio < 0.6)) return null
        reset()
        start = now
        queuedAtStart = queuedMs
        buffering(now, stalled)
        if (starved && blocked >= 6_000L && ratio >= 0 && ratio < 0.6) severeShortageAt = now
        return when {
            received < 0L -> null
            starved && ratio < 0.85 -> ratio
            blocked < 500L && ratio >= 0.97 -> ratio.coerceAtMost(1.0)
            else -> null
        }
    }
}
