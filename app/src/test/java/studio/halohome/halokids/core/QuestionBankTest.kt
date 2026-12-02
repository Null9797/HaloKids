package studio.halohome.halokids.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionBankTest {
    @Test
    fun questionBankHasManyDistinctValidQuestionsForEveryAge() {
        val distinct = Band.entries.associateWith { mutableSetOf<String>() }
        Band.entries.forEach { band ->
            Subject.entries.forEach { subject ->
                repeat(92) { seed ->
                    repeat(8) { index ->
                        val c =
                            Challenge(
                                1,
                                seed.toLong(),
                                QuizRules(band = band, subject = subject, count = 8),
                                index = index,
                            )
                        val one = Questions.at(c)
                        assertEquals(one, Questions.at(c))
                        assertEquals(3, one.options.toSet().size)
                        assertTrue(one.correctIndex in 0..2)
                        assertTrue(one.explanation.isNotBlank())
                        distinct.getValue(band).add(one.prompt)
                        if (band == Band.TODDLER) assertNotNull(one.pictures)
                    }
                }
            }
        }
        assertTrue(distinct.getValue(Band.TODDLER).size >= 45)
        Band.entries
            .filterNot { it == Band.TODDLER }
            .forEach { assertTrue(distinct.getValue(it).size >= 200) }
    }

    @Test
    fun oldChallengeGenerationRemainsStableWhenStoredWithNewCodec() {
        val old =
            Challenge(
                7L,
                21L,
                QuizRules(count = 4, subject = Subject.NUMBER),
                index = 1,
                questionVersion = 1,
            )
        val saved = Book(challenge = old)
        val after = BookCodec.decode(BookCodec.encode(saved)).challenge!!
        assertEquals(1, after.questionVersion)
        assertEquals(Questions.at(old), Questions.at(after))
    }
}
