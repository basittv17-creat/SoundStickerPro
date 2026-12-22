package pro

/** Pure five-day Google Play update reminder policy, independent of Activity/UI state. */
object UpdateReminderPolicy {
    const val INTERVAL_MS = 5L * 24L * 60L * 60L * 1000L

    fun isDue(nowMillis: Long, lastShownMillis: Long): Boolean {
        if (lastShownMillis <= 0L) return true
        if (nowMillis < lastShownMillis) return false
        return nowMillis - lastShownMillis >= INTERVAL_MS
    }
}
