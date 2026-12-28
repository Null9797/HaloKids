package studio.halohome.halokids.core

import org.junit.Assert.*
import org.junit.Test

class SchoolBankTest {
    private val digits = Regex("[0-9]+")

    // Work from the rendered prompt, not the generator's operands or explanation.
    private fun solveNumber(band: Band, kind: Int, text: String, v: List<Int>): Int {
        if (band == Band.LITTLE) return when (kind) {
            0 -> v.sum()
            1, 3, 8 -> v[0] - v[1]
            2 -> v[1] - v[0]
            4 -> text.count { it == '●' }
            5 -> text.count { it == '●' || it == '▲' }
            6 -> v.max()
            7 -> v.min()
            9 -> v[0] + v[1] * v[2]
            10 -> v[0] - v[1] * v[2]
            else -> v.sorted()[1]
        }
        if (band == Band.MIDDLE) return when (kind) {
            0, 5 -> v.sum()
            1 -> v[0] - v[1]
            2 -> v[0] * v[1]
            3 -> v[0] / v[1]
            4 -> v[1] - v[0]
            6 -> v[1] / v[0]
            7 -> v[0] + v[1] * v[2]
            8 -> v[0] - v[1] - v[2]
            9 -> 100 * v[0] + v[1]
            10 -> v[0] * 2 - v[1]
            else -> (v[0] + v[1]) * v[2]
        }
        return when (kind) {
            0 -> (v[0] - v[1]) * v[2]
            1 -> v[0] * v[1] - v[2] * v[3]
            2 -> v[0] * v[1] / v[2]
            3 -> v[2] * v[1] / v[0]
            4 -> v[0] * v[1] / 100
            5 -> v.sum() / v.size
            6 -> v[0] % v[1]
            7 -> v[0] * v[1] / v[2] + v[3]
            8 -> (v[0] + 1..v[0] + v[1]).first { it % v[1] == 0 }
            9 -> v[0] + (v[0] + 2)
            10 -> (v[0] - v[2]) / v[1]
            else -> v[2] * v[0] / (v[0] + v[1])
        }
    }

    private fun solveEveryday(band: Band, kind: Int, v: List<Int>): Int {
        if (band == Band.LITTLE) return when (kind) {
            0, 3, 6, 9, 12 -> v[0] + v[1]
            else -> v[0] - v[1]
        }
        if (band == Band.MIDDLE) return when (kind) {
            0, 14 -> v[0] * v[1]
            1, 2 -> v[0] / v[1]
            3 -> v[2] - v[0] * v[1]
            4 -> (v[0]..v[1]).count()
            5 -> 60 * (v[2] - v[0]) + v[3] - v[1]
            6, 12 -> v.sum()
            7 -> 100 * v[0] + v[1]
            8 -> v[0] * 7 + v[1]
            9 -> v[0] * 4
            10 -> v[0] * v[1] + v[2]
            11 -> (1..v[0]).first { it * v[1] >= v[0] }
            else -> v[0] * v[1] - v[2]
        }
        return when (kind) {
            0, 5 -> v[0] * v[1]
            1 -> v.sum() * 2
            2 -> v[0] * v[1] / 2
            3 -> v[0] * 8 / 10
            4 -> v[0] * 2 / 5
            6 -> v[2] * v[1] / v[0]
            7 -> v[0] / v[1]
            8 -> v[1] / v[0]
            9 -> v[1] + (v[2] - 1) * v[0]
            10 -> v[0] * v[1] * v[2]
            11 -> v[1] / v[0] * v[2]
            12 -> v[0] * (100 - v[1]) / 100
            13 -> (0..v[0] step v[1]).count()
            else -> (v[0] + v[1]) * v[2]
        }
    }

    private fun solvesPattern(prompt: String, answer: Int): Boolean {
        val rule = prompt.substringBefore("，")
        val terms = prompt.substringAfter("，").split("，").map { if (it == "？") answer else it.toInt() }
        val deltas = terms.zipWithNext { a, b -> b - a }
        return when {
            "重复" in rule -> {
                val period = digits.find(rule)!!.value.toInt()
                terms.drop(period) == terms.dropLast(period)
            }
            "交替" in rule -> deltas.drop(2) == deltas.dropLast(2) &&
                deltas.all { if ("加" in rule) it > 0 else it < 0 }
            "翻倍" in rule -> terms.zipWithNext { a, b -> b - 2 * a }.distinct().size == 1
            "等量递增" in rule -> deltas.zipWithNext { a, b -> b - a }.toSet().singleOrNull()?.let { it > 0 } == true
            "乘" in rule || "除" in rule -> terms.windowed(3).all { (a, b, c) -> b * b == a * c }
            else -> deltas.distinct().size == 1 && if ("加" in rule) deltas.first() > 0 else deltas.first() < 0
        }
    }

    @Test
    fun everyAddressIsDistinctStableAndSolvable() {
        val counts = mapOf(Subject.NUMBER to 300, Subject.PATTERN to 200, Subject.EVERYDAY to 300)
        for (band in listOf(Band.LITTLE, Band.MIDDLE, Band.BIG)) {
            val prompts = mutableSetOf<String>()
            for ((subject, size) in counts) {
                val positions = IntArray(3)
                repeat(size) { index ->
                    val q = SchoolBank.item(band, subject, index)
                    val prompt = q.prompt
                    assertTrue(prompt, prompts.add(prompt))
                    assertEquals(q, SchoolBank.item(band, subject, index))
                    assertEquals(prompt, 3, q.options.size)
                    assertEquals(prompt, 3, q.options.distinct().size)
                    assertTrue(prompt, q.options.all { it >= 0 })
                    assertTrue(prompt, q.correctIndex in 0..2)
                    assertTrue(prompt, q.explanation.contains(q.answer.toString()))
                    assertTrue(q.explanation, q.explanation.length <= 32)
                    assertTrue(prompt, prompt.length <= 32)
                    if (band == Band.LITTLE) assertTrue(prompt, q.options.all { it <= 12 })
                    positions[q.correctIndex]++
                    val v = digits.findAll(prompt).map { it.value.toInt() }.toList()
                    when (subject) {
                        Subject.PATTERN -> assertEquals(prompt, listOf(q.answer), q.options.filter { solvesPattern(prompt, it) })
                        Subject.NUMBER -> assertEquals(prompt, solveNumber(band, index % 12, prompt, v), q.answer)
                        Subject.EVERYDAY -> assertEquals(prompt, solveEveryday(band, index % 15, v), q.answer)
                        else -> error("Unexpected subject")
                    }
                }
                assertTrue("$band $subject ${positions.toList()}", positions.all { it in size / 5..size / 2 })
            }
            assertEquals(800, prompts.size)
        }
    }

    @Test
    fun invalidAddressesDoNotSilentlyWrap() {
        fun rejected(band: Band, subject: Subject, index: Int) =
            assertThrows(IllegalArgumentException::class.java) { SchoolBank.item(band, subject, index) }
        rejected(Band.TODDLER, Subject.NUMBER, 0)
        rejected(Band.BIG, Subject.RECOGNITION, 0)
        rejected(Band.MIDDLE, Subject.MIXED, 0)
        rejected(Band.LITTLE, Subject.NUMBER, -1)
        rejected(Band.LITTLE, Subject.NUMBER, 300)
        rejected(Band.LITTLE, Subject.PATTERN, 200)
        rejected(Band.LITTLE, Subject.EVERYDAY, 300)
    }
}
