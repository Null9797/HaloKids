package studio.halohome.halokids.core

import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class VoiceLinesTest {
    @Test
    fun minutePrecisionAndBoundaries() {
        assertEquals(listOf("lead-use", "span-zero"), VoiceLines.launch(0))
        assertEquals(listOf("lead-use", "span-short"), VoiceLines.launch(59_999))
        assertEquals(listOf("lead-use", "minutes-1"), VoiceLines.launch(60_000))
        assertEquals(listOf("lead-use", "hour-1"), VoiceLines.launch(59 * MINUTE + 59_000))
        assertEquals(listOf("lead-use", "hour-1", "minutes-30"), VoiceLines.launch(90 * MINUTE))
        assertEquals(listOf("lead-use", "hour-2"), VoiceLines.launch(120 * MINUTE))
        assertEquals(listOf("lead-use", "hour-2", "minutes-1"), VoiceLines.launch(121 * MINUTE))
        assertEquals(listOf("lead-use", "hour-12"), VoiceLines.launch(720 * MINUTE))
    }

    @Test
    fun allMinuteAmountsUsePackagedDurationKeys() {
        val vocabulary = ((1..59).map { "minutes-" + it } + (1..12).map { "hour-" + it }).toSet()
        for (value in 1..720) {
            val parts = VoiceLines.launch(value * MINUTE)
            assertEquals("lead-use", parts.first())
            val duration = parts.drop(1)
            assertTrue(duration.all { it in vocabulary })
            val total =
                duration.sumOf { part ->
                    val n = part.substringAfter('-').toInt()
                    if (part.startsWith("hour-")) 60 * n else n
                }
            assertEquals(value, total)
        }
        assertEquals(listOf("lead-use", "hour-12", "minutes-37"), VoiceLines.launch(757 * MINUTE))
        assertTrue(VoiceLines.launch(Long.MAX_VALUE).isEmpty())
    }

    @Test
    fun availableTimeIncludesSessionAndDailyBudget() {
        val r = Reading(Book(), 0, ZoneId.of("UTC"))
        assertEquals(
            listOf("lead-use", "minutes-20", "lead-day", "hour-1", "minutes-30"),
            VoiceLines.home(r),
        )
    }

    @Test
    fun restOpensWithAnIndependentReminder() {
        val r = Reading(Book(restUntil = 2 * MINUTE), 0, ZoneId.of("UTC"))
        assertEquals(
            listOf("rest", "lead-wait", "minutes-2", "lead-day", "hour-1", "minutes-30"),
            VoiceLines.home(r),
        )
    }

    @Test
    fun restInvitationOnlyPlaysWhenTheChallengeButtonIsAvailable() {
        val book = Book(rules = Rules(quiz = QuizRules(enabled = true)), restUntil = 2 * MINUTE)
        fun prompt(state: Book, time: Long = 0) =
            VoiceLines.restPrompt(Reading(state, time, ZoneId.of("UTC")))
        assertEquals(listOf("rest", VoiceLines.CHALLENGE_INVITE), prompt(book))
        assertEquals(listOf("rest"), prompt(book.copy(attempted = true)))
        assertEquals(listOf("rest"), prompt(book.copy(awards = book.rules.quiz.perDay)))
        assertEquals(listOf("rest"), prompt(book.copy(rules = Rules())))
        assertEquals(listOf("daily"), prompt(book.copy(used = book.rules.daily * MINUTE)))
        assertEquals(listOf("closed"), prompt(book.copy(rules = book.rules.copy(window = true))))
        assertTrue(prompt(book, book.restUntil).isEmpty())
    }

    @Test
    fun blockedEntrySpeaksReason() {
        val r = Reading(Book(used = 90 * MINUTE), 0, ZoneId.of("UTC"))
        assertEquals(listOf("daily"), VoiceLines.home(r))
        val night = r.book.copy(rules = Rules(window = true))
        assertEquals(listOf("closed"), VoiceLines.home(Reading(night, 0, ZoneId.of("UTC"))))
    }
}
