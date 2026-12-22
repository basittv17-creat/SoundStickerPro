package pro

import org.junit.Assert.assertThrows
import org.junit.Test

class ProcessingCancellationTest {
    @Test fun allowsActiveWorker() {
        ProcessingCancellation.ensureActive(interrupted = false)
    }

    @Test fun stopsInterruptedWorker() {
        assertThrows(InterruptedException::class.java) {
            ProcessingCancellation.ensureActive(interrupted = true)
        }
    }
}
