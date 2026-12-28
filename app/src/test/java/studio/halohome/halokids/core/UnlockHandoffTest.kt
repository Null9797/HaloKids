package studio.halohome.halokids.core

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class UnlockHandoffTest {
    private val zone = ZoneId.of("UTC")
    private val due = Instant.parse("2026-12-25T10:00:00Z").toEpochMilli()
    private val run = due - MINUTE
    private val book = Book(
        rules = Rules(session = 1),
        used = MINUTE,
        restUntil = due + 5 * MINUTE,
        sessionApp = "test/.Clock",
    )
    private fun read(at: Long = due, b: Book = book) = Reading(b, at, zone)

    @Test
    fun unlockedSameBreakNeedsPermissionAndChildMode() {
        for (b in listOf(
            book,
            book.copy(rules = Rules(daily = 1)),
            book.copy(rules = Rules(window = true, from = 0, to = 600)),
        )) {
            val waiting = requireNotNull(UnlockHandoff.claim(run, due, read(due + 5_000, b)))
            val fresh = read(due + 15_000, b)
            assertEquals(55_000L, waiting.remaining(due + 5_000))
            assertTrue(waiting.mayShow(fresh, unlocked = true, allowed = true, adult = false))
            assertFalse(waiting.mayShow(fresh, unlocked = false, allowed = true, adult = false))
            assertFalse(waiting.mayShow(fresh, unlocked = true, allowed = false, adult = false))
            assertFalse(waiting.mayShow(fresh, unlocked = true, allowed = true, adult = true))
        }
    }

    @Test
    fun delayedUnlockNeverExtendsAnExpiredOrReplacedBreak() {
        val waiting = requireNotNull(UnlockHandoff.claim(run, due, read()))
        assertFalse(waiting.mayShow(read(due + MINUTE), true, true, false))
        assertNull(UnlockHandoff.claim(run, due, read(due + MINUTE)))
        assertNull(UnlockHandoff.claim(run, due, read(due - 1)))
        assertNull(UnlockHandoff.claim(due, due, read()))
        for (other in listOf(
            book.copy(sessionApp = null),
            book.copy(sessionApp = "another/.App"),
            book.copy(restUntil = due + 90_000),
            book.copy(restUntil = 0),
            book.copy(run = Run(due, due + MINUTE)),
            book.copy(paused = PausedRun(10_000, 0, due + MINUTE)),
            book.copy(parentSession = true),
            book.copy(challenge = Challenge(2, 1, QuizRules(enabled = true))),
            book.copy(receipt = Receipt(2, 2, 3, 2, MINUTE)),
        )) assertFalse(waiting.mayShow(read(due + 1000, other), true, true, false))
        val short = book.copy(restUntil = due + 3000)
        val brief = requireNotNull(UnlockHandoff.claim(run, due, read(due + 100, short)))
        assertEquals(2900L, brief.remaining(due + 100))
        assertFalse(brief.mayShow(read(due + 3000, short), true, true, false))
    }

    @Test
    fun crossingMidnightInvalidatesEvenAnUnexpiredClaim() {
        val edge = Instant.parse("2026-12-25T23:59:55Z").toEpochMilli()
        val b = book.copy(restUntil = edge + MINUTE)
        val waiting = requireNotNull(UnlockHandoff.claim(edge - MINUTE, edge, read(edge, b)))
        assertFalse(waiting.mayShow(read(edge + 5000, b), true, true, false))
    }
}
