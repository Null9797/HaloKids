package studio.halohome.halokids.core

import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class FamilyModeTest {
    @Test
    fun entryNeedsVerificationSetupAndUnlockedDisplay() {
        val flags = listOf(false, true)
        for (g in flags) for (u in flags) for (c in flags) {
            val mode = FamilyMode()
            assertEquals(g && u && c, mode.enter(g, u, c))
            assertEquals(g && u && c, mode.active)
        }
    }

    @Test
    fun revokeIsIdempotentAndRestartNeverRestoresAnAdultSession() {
        val mode = FamilyMode()
        assertTrue(mode.enter(true, true, true))
        assertFalse(mode.enter(true, true, true))
        assertFalse(FamilyMode().active)
        assertTrue(mode.end())
        assertFalse(mode.active)
        assertFalse(mode.end())
        assertFalse(mode.enter(false, true, true))
    }

    @Test
    fun pausedAllowanceIsIndependentOfParentTime() {
        val start = 8 * 60 * MINUTE
        val session = Book(run = Run(start, start + 20 * MINUTE), sessionApp = "clock", awards = 1)
        val paused = Policy.pause(Reading(session, start + 5 * MINUTE, ZoneOffset.UTC))
        val mode = FamilyMode()
        assertTrue(mode.enter(true, true, true))
        val after =
            Reading(BookCodec.decode(BookCodec.encode(paused)), start + 75 * MINUTE, ZoneOffset.UTC)
        assertTrue(mode.end())
        assertEquals(Gate.PAUSED, after.gate)
        assertEquals(15 * MINUTE, after.segment)
        assertEquals(85 * MINUTE, after.dailyLeft)
        assertEquals(1, after.book.awards)
    }

    @Test
    fun editingOneFieldPreservesOthers() {
        val base = Rules(session = 8, rest = 12, daily = 93, window = true)
        val changed = base.withSkySetting("count", "1").withSkySetting("age", Band.TODDLER.title)
        assertEquals(1, changed.quiz.target)
        assertEquals(base, changed.copy(quiz = base.quiz))
        assertEquals(555, changed.withSkySetting("from", "09:15").from)
        assertEquals(0, changed.withSkySetting("to", "00:00").to)
        assertTrue(changed.withSkySetting("session", "1").window)
        assertEquals(23, changed.withSkySetting("bonus", "23").quiz.bonus)
    }

    @Test
    fun invalidInputsRejectedByNativeRules() {
        val base = Rules(window = true)
        for ((key, value) in
            listOf(
                "from" to "24:00",
                "from" to "20:30",
                "to" to "07:00",
                "to" to "13:66",
                "window" to "yes",
                "session" to "181",
                "daily" to "0",
                "count" to "9",
                "target" to "5",
                "admin" to "true",
                "bonus" to "-1",
                "restMinutes" to "999999999999",
            )) assertTrue(key, runCatching { base.withSkySetting(key, value) }.isFailure)
    }

    @Test
    fun toddlerModeHasOnlySupportedSubjects() {
        val rules =
            Rules(quiz = QuizRules(subject = Subject.EVERYDAY))
                .withSkySetting("age", Band.TODDLER.title)
        assertEquals(Subject.RECOGNITION, rules.quiz.subject)
        assertTrue(
            runCatching { rules.withSkySetting("subject", Subject.EVERYDAY.title) }.isFailure
        )
        assertEquals(
            Subject.PATTERN,
            rules.withSkySetting("subject", Subject.PATTERN.title).quiz.subject,
        )
    }
}
