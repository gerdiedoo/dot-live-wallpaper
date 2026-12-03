package com.dot.wallpaper

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.os.SystemClock

class DotNotificationListener : NotificationListenerService() {
    companion object {
        @Volatile var counts: Map<String, Int> = emptyMap()
            private set
        @Volatile var pulses: Map<String, Long> = emptyMap()
            private set
    }

    private val known = mutableMapOf<String, Pair<Long, Int>>()

    private fun refresh() {
        val active = activeNotifications.orEmpty().filter {
            !it.isOngoing && (it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) == 0
        }
        counts = active.groupingBy { it.packageName }.eachCount()
        known.keys.retainAll(active.map { it.key }.toSet())
    }

    override fun onListenerConnected() {
        refresh()
        activeNotifications.orEmpty().forEach { known[it.key] = it.postTime to it.notification.number }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!sbn.isOngoing && (sbn.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) == 0 ) {
            val signature = sbn.postTime to sbn.notification.number
            val previous = known.put(sbn.key, signature)
            if (previous != signature) {
            pulses = pulses.filterValues { SystemClock.elapsedRealtime() - it < 10000L } +
                (sbn.packageName to SystemClock.elapsedRealtime())
            }
        }
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        known.remove(sbn.key)
        refresh()
    }

    override fun onListenerDisconnected() {
        counts = emptyMap()
        pulses = emptyMap()
        known.clear()
    }
}
