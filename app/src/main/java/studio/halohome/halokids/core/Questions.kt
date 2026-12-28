package studio.halohome.halokids.core

import java.util.Random

data class Question(
    val prompt: String,
    val options: List<Int>,
    val correctIndex: Int,
    val explanation: String,
    val pictures: PictureQuestion? = null,
) {
    val answer
        get() = options[correctIndex]
}

object Questions {
    fun at(q: Challenge): Question =
        when (q.questionVersion) {
            1 -> legacy(q)
            2 -> ExtendedQuestions.at(q)
            PracticeBank.VERSION -> PracticeBank.at(q)
            else -> error("Unknown question bank")
        }

    private fun legacy(q: Challenge): Question {
        val rng = Random(q.seed xor (q.index + 1L) * -7046029254386353131L)
        val level = if (q.settings.band == Band.TODDLER) Band.LITTLE.ordinal else q.settings.band.ordinal
        val subject =
            if (q.settings.subject == Subject.MIXED)
                if ((q.seed + q.index) and 1L == 0L) Subject.NUMBER else Subject.PATTERN
            else q.settings.subject
        val values =
            when {
                subject == Subject.PATTERN -> {
                    val step = 1 + rng.nextInt(listOf(2, 5, 12)[level])
                    val first = 1 + rng.nextInt(listOf(4, 15, 30)[level])
                    val descending = level > 0 && rng.nextBoolean()
                    val seq = (0..3).map { first + (if (descending) 3 - it else it) * step }
                    val verb = if (descending) "减去" else "加上"
                    Triple(
                        seq.take(3).joinToString("，") + "，？",
                        seq.last(),
                        "每次" + verb + " " + step + "，所以接下来是 " + seq.last() + "。",
                    )
                }
                level == 2 && rng.nextBoolean() -> {
                    val a = rng.nextInt(10) + 2
                    val b = rng.nextInt(8) + 2
                    Triple("$a × $b = ？", a * b, "$b 组 $a 合起来是 ${a * b}。")
                }
                else -> {
                    val max = listOf(10, 40, 100)[level]
                    val total = 2 + rng.nextInt(max - 1)
                    val part = 1 + rng.nextInt(total - 1)
                    val other = total - part
                    if (rng.nextBoolean())
                        Triple("$part + $other = ？", total, "$part 加上 $other，一共是 $total。")
                    else
                        Triple(
                            "$total − $part = ？",
                            other,
                            "$other 加回 $part 等于 $total，所以还剩 $other。",
                        )
                }
            }
        val (prompt, answer, explanation) = values
        val options = linkedSetOf(answer)
        while (options.size < 3) {
            val candidate = answer + rng.nextInt(9) - 4
            if (candidate >= 0) options.add(candidate)
        }
        val shuffled = options.toMutableList()
        java.util.Collections.shuffle(shuffled, rng)
        return Question(prompt, shuffled, shuffled.indexOf(answer), explanation)
    }
}
