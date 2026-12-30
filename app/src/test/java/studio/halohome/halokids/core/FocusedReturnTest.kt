package studio.halohome.halokids.core

import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class FocusedReturnTest {
    private val start = 1_800_000_000_000L
    private val zone = ZoneOffset.UTC
    private fun at(ms: Long) = Moment(start + ms, 5000L + ms, 17, zone)
    private val initial = Policy.settle(Book(rules = Rules(session = 1, quiz = QuizRules(true))), at(0))
    private val launched = Policy.launch(Policy.read(initial, at(0)), "test/a|1|sig")

    @Test fun confirmedReturnBillsOnlyUntilFirstFocusAndResumesExactly() {
        val first = Policy.read(launched, at(4520))
        val focus = FocusedReturn.capture(first)!!
        val paused = focus.pause(Policy.read(launched, at(4520 + FocusedReturn.SETTLE_MS)))
        val restored = Policy.read(BookCodec.decode(BookCodec.encode(paused)), at(15000))
        assertEquals(Gate.PAUSED, restored.gate)
        assertEquals(4520L, restored.used)
        assertEquals(55480L, restored.segment)
        val next = Policy.launch(restored, "test/b|2|sig")
        assertEquals(70480L, next.run!!.end - start)
        val limited = Policy.read(Policy.settle(next, at(70480)), at(70480))
        assertEquals(Gate.REST, limited.gate)
        assertTrue(limited.canChallenge)
        assertEquals(MINUTE, limited.used)
    }

    @Test fun aMomentaryReturnOrStaleCallbackCannotCancelAnotherLaunch() {
        val first = Policy.read(launched, at(4520))
        val focus = FocusedReturn.capture(first)!!
        assertEquals(Gate.RUNNING, Policy.read(launched, at(5045)).gate)
        val replacement = Policy.launch(Policy.read(Policy.pause(first), at(4600)), "test/b|2|sig")
        assertEquals(replacement, focus.pause(Policy.read(replacement, at(4700))))
        assertEquals(Policy.pause(first), focus.pause(Policy.read(Policy.pause(first), at(4900))))
    }

    @Test fun delayedConfirmationDoesNotUndoDeadlineOrChargeAnArbitraryOldTime() {
        val focus = FocusedReturn.capture(Policy.read(launched, at(1000)))!!
        val expired = Policy.settle(launched, at(MINUTE))
        assertEquals(expired, focus.pause(Policy.read(expired, at(MINUTE))))
        assertNull(FocusedReturn.capture(Policy.read(launched, at(MINUTE - 50))))
        assertEquals(5000L, focus.pause(Policy.read(launched, at(5000))).used)
    }

    @Test fun repeatedShortReturnsNeverResetASegment() {
        var book = launched
        for (i in 0 until 10) {
            val time = i * 5000L + 1700L
            val focus = FocusedReturn.capture(Policy.read(book, at(time)))!!
            val paused = focus.pause(Policy.read(book, at(time + 325)))
            book = Policy.launch(Policy.read(paused, at(time + 3300L)), "test/a|1|sig")
        }
        assertEquals(17000L, book.used)
        assertEquals(43000L, Policy.read(book, at(50000)).segment)
    }
}
