package studio.halohome.halokids.core

/**
 * An in-memory claim on one already-expired launch. The original alarm is retired immediately.
 * Every new session, return home, or cancellation drops this claim. A process restart drops it too.
 */
internal class UnlockHandoff private constructor(
    val run: Long,
    val due: Long,
    private val app: String,
    private val day: Long,
    private val restUntil: Long,
) {
    fun remaining(at: Long): Long {
        if (at < due) return 0
        return minOf(GRACE_MS - (at - due), restUntil - at).coerceAtLeast(0L)
    }

    fun mayShow(now: Reading, unlocked: Boolean, allowed: Boolean, adult: Boolean): Boolean =
        unlocked && allowed && !adult && remaining(now.at) > 0 &&
            now.day == day && now.book.sessionApp == app && now.book.restUntil == restUntil &&
            blocked(now)

    companion object {
        private const val GRACE_MS = 60_000L

        private fun blocked(r: Reading) =
            r.book.run == null && r.book.paused == null && r.book.receipt == null &&
                r.book.challenge == null && !r.book.parentSession &&
                (r.gate == Gate.REST || r.gate == Gate.DAILY || r.gate == Gate.CLOSED)

        fun claim(run: Long, due: Long, r: Reading): UnlockHandoff? {
            val app = r.book.sessionApp ?: return null
            if (run < 0L || run >= due || !blocked(r)) return null
            return UnlockHandoff(run, due, app, r.day, r.book.restUntil)
                .takeIf { it.remaining(r.at) > 0L }
        }
    }
}
