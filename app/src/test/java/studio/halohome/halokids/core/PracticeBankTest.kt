package studio.halohome.halokids.core

import org.junit.Assert.*
import org.junit.Test

class PracticeBankTest {
    // Ignore the order of the three choices. In counting and odd-one-out tasks even a
    // permutation of the objects in the scene does not make a new question.
    private fun identity(q: Question): String {
        val p = q.pictures ?: return q.prompt
        val scene = p.scene.map { it.id }
        return q.prompt + "/" +
            if (p.sayPrompt == "double" || p.sayPrompt == "different" || p.sayPrompt.startsWith("count-"))
                scene.sorted() else scene
    }

    @Test fun everyAgeHasAThousandDistinctReachableItemsAndDisjointSubjects() {
        Band.entries.forEach { band ->
            val all = (0 until 1000).map { PracticeBank.item(band, Subject.MIXED, it) }
            assertEquals(band.title, 1000, all.map(::identity).toSet().size)
            val specific = Subject.entries.filter { it != Subject.MIXED &&
                (band != Band.TODDLER || it != Subject.EVERYDAY) }.flatMap { subject ->
                (0 until PracticeBank.size(band, subject)).map { PracticeBank.item(band, subject, it) }
            }
            assertEquals(1000, specific.size)
            assertEquals(all.toSet(), specific.toSet())
            for ((index, q) in all.withIndex()) {
                assertEquals(q, Questions.at(Challenge(4, index.toLong(), QuizRules(band = band))))
                assertTrue(q.prompt, q.explanation.isNotBlank() && q.correctIndex in 0..2)
                assertEquals(3, q.options.size)
                assertEquals(3, q.options.toSet().size)
                assertTrue(q.options.all { it >= 0 })
                q.pictures?.let { cue ->
                    assertTrue(cue.scene.size <= 5)
                    if (cue.pictures.isNotEmpty()) {
                        assertEquals(q.options, cue.pictures.map { it.ordinal })
                        assertEquals(3, cue.pictures.map { it.word }.distinct().size)
                        assertEquals(3, cue.pictures.map { if (it.family == "colors") it.id else it.glyph }.distinct().size)
                    }
                }
            }
        }
    }

    @Test fun listeningItemsHaveUniqueMeaningAndSpeakTheCorrectOption() {
        repeat(1000) { i ->
            val q = PracticeBank.item(Band.TODDLER, Subject.MIXED, i)
            val p = requireNotNull(q.pictures)
            val scene = p.scene
            when {
                p.sayPrompt.startsWith("count-") -> {
                    val target = p.sayPrompt.removePrefix("count-")
                    assertEquals(scene.count { it.id == target }, q.answer)
                    assertTrue(q.options.all { it in 1..5 })
                    q.options.forEachIndexed { j, n -> assertEquals("number-$n", p.answerVoice(j, n)) }
                }
                else -> {
                    val correct = p.pictures[q.correctIndex]
                    val expected = when (p.sayPrompt) {
                        "same" -> scene.single()
                        "different" -> scene.single { pic -> scene.count { it == pic } == 1 }
                        "double" -> scene.groupingBy { it }.eachCount().filterValues { it == 2 }.keys.single()
                        "next" -> {
                            assertEquals(scene.take(2), scene.takeLast(2))
                            assertNotEquals(scene.first(), scene[1])
                            scene.first()
                        }
                        "left" -> scene.first()
                        "middle" -> scene[1]
                        "right" -> scene.last()
                        else -> Picture.entries.single { it.id == p.sayPrompt.substringAfter('-') }
                    }
                    assertEquals(expected, correct)
                    if (p.sayPrompt.startsWith("clue-")) assertEquals(pictureClues.getValue(correct), q.prompt)
                    p.pictures.forEachIndexed { j, pic ->
                        assertEquals("pick-" + pic.id, p.answerVoice(j, pic.ordinal))
                    }
                }
            }
        }
    }

    @Test fun schoolPictureMovesCanBeVerifiedByMovingCards() {
        for (band in listOf(Band.LITTLE, Band.MIDDLE, Band.BIG)) repeat(200) { i ->
            val q = PracticeBank.item(band, Subject.RECOGNITION, i)
            val row = q.pictures!!.scene.toMutableList()
            val expected = when (band) {
                Band.LITTLE -> row[listOf(0,2,4,2,3)[i/40]]
                Band.MIDDLE -> when(i/40) {
                    0 -> row.reversed()[1]
                    1 -> row[1+2]
                    2 -> {row.removeAt(1);row[2]}
                    3 -> {java.util.Collections.swap(row,0,4);row.last()}
                    else -> row[(12-1)%5]
                }
                else -> when(i/40) {
                    0 -> {row.reverse();row.add(row.removeAt(0));row[2]}
                    1 -> {java.util.Collections.rotate(row,2);row[3]}
                    2 -> row[(103-1)%5]
                    3 -> {java.util.Collections.swap(row,1,3);row.reverse();row[1]}
                    else -> row[(7*2)%5]
                }
            }
            assertEquals(expected.ordinal, q.answer)
        }
    }

    @Test fun eightQuestionRoundNeverRepeatsAndPreviouslyStartedVersionsKeepAnswers() {
        for (band in Band.entries) for (subject in Subject.entries) {
            val quiz = QuizRules(band=band, subject=subject, count=8)
            for (seed in listOf(Long.MIN_VALUE, -1L, 0L, 607L, Long.MAX_VALUE)) {
                val c = Challenge(3,seed,quiz)
                assertEquals(8,(0..7).map { identity(Questions.at(c.copy(index=it))) }.distinct().size)
                for (version in 2..PracticeBank.VERSION) {
                    val saved = c.copy(index=6,selected=1,questionVersion=version)
                    val restored = BookCodec.decode(BookCodec.encode(Book(challenge=saved))).challenge!!
                    assertEquals(saved,restored)
                    val expected = if(version==2) ExtendedQuestions.at(saved) else PracticeBank.at(saved)
                    assertEquals(expected,Questions.at(restored))
                }
            }
        }
    }
}
