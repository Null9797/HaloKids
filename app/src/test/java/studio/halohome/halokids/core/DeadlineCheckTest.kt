package studio.halohome.halokids.core

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class DeadlineCheckTest {
    private val start = 1_800_000_000_000L
    private val due = start + MINUTE
    private val zone = ZoneOffset.UTC
    private val running = Book(
        rules = Rules(session = 1, rest = 1, quiz = QuizRules(true)),
        day = Reading(Book(), start, zone).day,
        run = Run(start, due), sessionApp = "demo/app|1|signer",
    )

    private fun settle(at: Long, book: Book = running): Reading {
        val moment = Moment(at, at - start + 1, 10, zone)
        return Policy.read(Policy.settle(book, moment), moment)
    }

    @Test fun earlyAlarmRearmsAndReloadedRecordShowsAtExactDeadline() {
        val disk = BookCodec.decode(BookCodec.encode(running))
        assertEquals(DeadlineCheck.REARM, DeadlineCheck.resolve(start, due, settle(due - 1, disk)))
        assertEquals(DeadlineCheck.SHOW, DeadlineCheck.resolve(start, due, settle(due, disk)))
        assertEquals(DeadlineCheck.SHOW, DeadlineCheck.resolve(start, due, settle(due + 3500, disk)))
    }

    @Test fun pausedReplacedAndFinishedSessionsCannotFire() {
        val before = settle(start + 1000)
        val paused = Policy.pause(before)
        val next = Policy.launch(settle(start + 2000, paused), "another/app")
        for (r in listOf(settle(due, paused), settle(due, next), settle(due + MINUTE)))
            assertEquals(DeadlineCheck.STALE, DeadlineCheck.resolve(start, due, r))
    }

    @Test fun duplicateAlarmDoesNotInterruptQuizOrResult() {
        val rest = settle(due)
        val quiz = Policy.startQuiz(rest, 50L)
        val result = quiz.copy(challenge = null, receipt = Receipt(1L, 0, 3, 2, 0L))
        for (b in listOf(quiz, result))
            assertEquals(DeadlineCheck.STALE, DeadlineCheck.resolve(start, due, settle(due + 100, b)))
    }

    @Test fun dailyLimitAndClosedHoursStillGetTheirRestPage() {
        val daily = settle(due, running.copy(rules = running.rules.copy(daily = 1)))
        assertEquals(Gate.DAILY, daily.gate)
        assertEquals(DeadlineCheck.SHOW, DeadlineCheck.resolve(start, due, daily))
        val end = Reading(running, due, zone).minute
        val closed = settle(due, running.copy(rules = running.rules.copy(window = true, from = 0, to = end)))
        assertEquals(Gate.CLOSED, closed.gate)
        assertEquals(DeadlineCheck.SHOW, DeadlineCheck.resolve(start, due, closed))
    }
}
