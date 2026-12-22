package pro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateReminderPolicyTest {
    @Test fun firstRunIsImmediatelyEligible() {
        assertTrue(UpdateReminderPolicy.isDue(1_000L, 0L))
    }

    @Test fun reminderWaitsExactlyFiveDays() {
        val shown = 10_000L
        assertFalse(UpdateReminderPolicy.isDue(shown + UpdateReminderPolicy.INTERVAL_MS - 1L, shown))
        assertTrue(UpdateReminderPolicy.isDue(shown + UpdateReminderPolicy.INTERVAL_MS, shown))
    }

    @Test fun clockMovingBackwardsDoesNotRepeatPrompt() {
        assertFalse(UpdateReminderPolicy.isDue(4_000L, 5_000L))
    }
}
