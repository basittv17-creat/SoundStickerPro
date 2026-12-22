package pro

/** Cooperative cancellation checks used by long-running media operations. */
object ProcessingCancellation {
    fun ensureActive(interrupted: Boolean = Thread.currentThread().isInterrupted) {
        if (interrupted) throw InterruptedException("Media processing cancelled")
    }
}
