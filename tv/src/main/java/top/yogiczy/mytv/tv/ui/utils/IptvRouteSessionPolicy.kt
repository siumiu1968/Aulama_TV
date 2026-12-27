package top.yogiczy.mytv.tv.ui.utils

internal class IptvRouteSessionPolicy {
    var manualRouteIndex: Int? = null
        private set

    fun adjacentIndex(current: Int, count: Int, forward: Boolean): Int? {
        if (count < 2 || current !in 0 until count) return null
        return if (forward) (current + 1) % count else if (current == 0) count - 1 else current - 1
    }

    fun beginSession(requestedIndex: Int?) {
        manualRouteIndex = requestedIndex
    }

    fun selectManual(index: Int) {
        manualRouteIndex = index
    }

    fun sourceOnTransportChange(currentIndex: Int, automatic: Boolean): Int? =
        if (automatic) manualRouteIndex else currentIndex

    fun allowsSoftSwitch(currentIndex: Int): Boolean = currentIndex != manualRouteIndex

}
