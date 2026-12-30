package studio.halohome.halokids.core

/** Short focus changes in Recents are not proof that the child returned to the shelf. */
internal class FocusedReturn private constructor(
    private val run: Run,
    private val app: String?,
    private val at: Long,
) {
    // Bill only to first focus. Never rewind an expired run, a changed rule or another launch.
    fun pause(now: Reading): Book {
        if (now.book.run != run || now.book.sessionApp != app) return now.book
        val firstFocus = if (now.at - at in 0..MAX_BACKDATE_MS) at else now.at
        return Policy.pause(Reading(now.book, firstFocus, now.zone))
    }

    companion object {
        const val SETTLE_MS = 320L
        private const val MAX_BACKDATE_MS = 1_000L

        fun capture(reading: Reading): FocusedReturn? =
            reading.book.run?.takeIf { reading.gate == Gate.RUNNING && reading.segment > MAX_BACKDATE_MS }
                ?.let { FocusedReturn(it, reading.book.sessionApp, reading.at) }
    }
}
