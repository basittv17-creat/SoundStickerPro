package pro

object Reminders {
    const val INTERVAL = UpdateReminderPolicy.INTERVAL_MS
    fun due(last: Long, now: Long) = UpdateReminderPolicy.isDue(now,last)
    // A user may explicitly finish a downloaded update even during the reminder interval.
    fun prompt(due: Boolean, downloaded: Boolean, manual: Boolean) = due || (downloaded && manual)
    fun offerTour(completed: Boolean, savedStep: Int?) = !completed && savedStep == null
}
