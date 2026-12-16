package top.yogiczy.mytv.tv.ui.screens.videoplayer.player

/** Observes the existing live window. Never schedules a switch or a seek. */
internal class RelayDrainMonitor {
    enum class Action { WARM, CANCEL }

    private var edge: Long? = null
    private var changedAt = 0L
    private var sampledAt = 0L
    private var previousBuffer = 0L
    private var active = false
    private var nextProbe = 0L

    fun reset(): Action? {
        edge = null
        previousBuffer = 0L
        if (!active) return null
        active = false
        return Action.CANCEL
    }

    fun sample(now: Long, sequence: Long, count: Int, targetMs: Long, bufferedMs: Long): Action? {
        if (targetMs !in 1L..4_000L || sequence < 0 || count <= 0 || sequence > Long.MAX_VALUE - count) {
            return reset()
        }
        val tail = sequence + count
        val spent = previousBuffer - bufferedMs
        val elapsed = now - sampledAt
        sampledAt = now
        val falling = spent >= 500L
        // Discontinuous jumps (seeks or a resumed clock) are not starvation.
        val discontinuity = elapsed <= 0 || spent > elapsed + 1_000L
        val refilled = bufferedMs > previousBuffer + 1_000L
        previousBuffer = bufferedMs
        // A server restart can move the sequence backwards. Start a new
        // observation period instead of joining two different timelines.
        if (tail != edge || refilled || discontinuity) {
            edge = tail
            changedAt = now
            if (!active) return null
            active = false
            return Action.CANCEL
        }
        if (active || !falling || now < nextProbe || bufferedMs !in 1_000L..9_000L ||
            now - changedAt < maxOf(6_000L, targetMs * 3)
        ) return null
        active = true
        nextProbe = now + 45_000L
        return Action.WARM
    }
}
