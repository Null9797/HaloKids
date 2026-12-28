package studio.halohome.halokids.core

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class VoiceAssetsTest {
    @Test
    fun installedVoicePackMatchesEveryPictureAndTimeKey() {
        val expected = buildSet {
            addAll(listOf(
                "closed", "daily", "preview", "soon", "rest", VoiceLines.CHALLENGE_INVITE,
                "quiz-correct", "quiz-try", "find-stars", "lead-day", "lead-wait",
            ))
            for (p in Picture.entries) {
                add("find-" + p.id)
                add("pick-" + p.id)
            }
            for (n in 1..5) add("pick-number-$n")
            // Include only assets used by a real prompt, a selectable answer or an old session.
            repeat(PracticeBank.SIZE) { slot ->
                val q = PracticeBank.item(Band.TODDLER, Subject.MIXED, slot)
                val cue = requireNotNull(q.pictures)
                add(cue.sayPrompt)
                q.options.forEachIndexed { i, value -> add(cue.answerVoice(i, value)) }
            }
            for (minutes in 0..720) addAll(VoiceLines.launch(minutes * MINUTE))
            addAll(VoiceLines.launch(1))
        }
        val audio = File("src/main/assets/voice-d").listFiles().orEmpty().filter { it.extension == "m4a" }
        assertEquals(expected, audio.map { it.nameWithoutExtension }.toSet())
        assertTrue(audio.all { it.length() > 0 })
    }
}
