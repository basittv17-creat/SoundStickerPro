package pro

object Reminders {
    const val INTERVAL = UpdateReminderPolicy.INTERVAL_MS
    fun due(last: Long, now: Long) = UpdateReminderPolicy.isDue(now,last)
    fun offerTour(completed: Boolean, savedStep: Int?) = !completed && savedStep == null
}
