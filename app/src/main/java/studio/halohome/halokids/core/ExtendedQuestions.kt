package studio.halohome.halokids.core

import kotlin.random.Random

internal object ExtendedQuestions {
    fun at(q: Challenge): Question {
        val rng = Random(q.seed xor ((q.index + 1L) * -7046029254386353131L))
        val subject =
            if (q.settings.subject == Subject.MIXED) {
                val menu =
                    if (q.settings.band == Band.LITTLE)
                        listOf(Subject.NUMBER, Subject.PATTERN, Subject.RECOGNITION)
                    else listOf(Subject.NUMBER, Subject.PATTERN, Subject.EVERYDAY)
                menu[((q.seed and 0x7fff).toInt() + q.index) % menu.size]
            } else q.settings.subject

        if (q.settings.band == Band.TODDLER || subject == Subject.RECOGNITION)
            return PictureBank.at(q)
        val level = q.settings.band.ordinal
        val (prompt, answer, explanation) =
            when (subject) {
                Subject.PATTERN -> pattern(level, rng)
                Subject.EVERYDAY -> everyday(level, rng)
                else -> numbers(level, rng)
            }
        val offsets = (1..9).flatMap { listOf(-it, it) }.shuffled(rng)
        val choices =
            offsets.map { answer + it }.filter { it >= 0 }.take(2).plus(answer).shuffled(rng)
        return Question(prompt, choices, choices.indexOf(answer), explanation)
    }

    private fun numbers(level: Int, rng: Random): Triple<String, Int, String> {
        val a = rng.nextInt(1, listOf(10, 50, 150)[level])
        val b = rng.nextInt(1, listOf(10, 50, 120)[level])
        val factor = rng.nextInt(2, 10)
        val multiplier = rng.nextInt(2, 10)
        return when (rng.nextInt(listOf(3, 5, 8)[level])) {
            0 -> Triple("$a + $b = ？", a + b, "把 $a 和 $b 合起来，得到 ${a + b}。")
            1 -> Triple("${a + b} − $a = ？", b, "从 ${a + b} 里面拿走 $a，还剩 $b。")
            2 -> Triple("$a + ？ = ${a + b}", b, "用 ${a + b} 减去 $a，就得到缺少的 $b。")
            3 ->
                Triple(
                    "$factor × $multiplier = ？",
                    factor * multiplier,
                    "$multiplier 组 $factor 相加是 ${factor * multiplier}。",
                )
            4 ->
                Triple(
                    "${factor * multiplier} ÷ $factor = ？",
                    multiplier,
                    "每组有 $factor 个，一共能分成 $multiplier 组。",
                )
            5 ->
                Triple(
                    "$a + $factor × $multiplier = ？",
                    a + factor * multiplier,
                    "先算乘法得到 ${factor * multiplier}，再加 $a。",
                )
            6 -> Triple("($a + $b) × $factor = ？", (a + b) * factor, "先算括号里的 ${a + b}，再乘 $factor。")
            else ->
                Triple(
                    "${factor * multiplier} 的 1/$factor 是多少？",
                    multiplier,
                    "平均分成 $factor 份，其中一份就是 $multiplier。",
                )
        }
    }

    private fun pattern(level: Int, rng: Random): Triple<String, Int, String> {
        val first = rng.nextInt(1, 9 + 5 * level)
        val step = rng.nextInt(1, 4 + 3 * level)
        return when (rng.nextInt(level + 2)) {
            0 ->
                Triple(
                    "$first，${first + step}，${first + 2 * step}，？",
                    first + 3 * step,
                    "每次加 $step，下一个是 ${first + 3 * step}。",
                )
            1 ->
                Triple(
                    "${first + step * 3}，${first + step * 2}，${first + step}，？",
                    first,
                    "每次减 $step，下一个是 $first。",
                )
            2 -> Triple("$first，${first * 2}，${first * 4}，？", first * 8, "每一个数是前一个的两倍。")
            else ->
                Triple(
                    "$first，${first + step}，${first + step * 3}，${first + step * 6}，？",
                    first + step * 10,
                    "依次加 $step、${step * 2}、${step * 3}，接着加 ${step * 4}。",
                )
        }
    }

    private fun everyday(level: Int, rng: Random): Triple<String, Int, String> {
        val a = rng.nextInt(2, 10)
        val b = rng.nextInt(1, 10)
        return when (rng.nextInt(listOf(2, 5, 8)[level])) {
            0 -> Triple("有 $a 个苹果，又拿来 $b 个。一共有几个？", a + b, "把两次数量加起来是 ${a + b}。")
            1 -> Triple("有 ${a + b} 本书，借走 $a 本。还剩几本？", b, "总数减去借走的，剩 $b 本。")
            2 -> Triple("每盒 $a 支笔，有 $b 盒。一共几支？", a * b, "$b 组 $a 支，一共 ${a * b} 支。")
            3 -> Triple("$a 小时等于多少分钟？", a * 60, "每小时 60 分钟，$a 小时是 ${a * 60} 分钟。")
            4 -> Triple("$a 米等于多少厘米？", a * 100, "一米有 100 厘米。")
            5 -> Triple("$a 千克和 $b 百克合起来是多少克？", a * 1000 + b * 100, "千克乘 1000，百克乘 100，再相加。")
            6 -> Triple("正方形一边长 $a 厘米，周长是多少厘米？", a * 4, "四条边都长 $a 厘米，周长是 ${a * 4}。")
            else -> Triple("长方形长 $a 米、宽 $b 米，面积是多少平方米？", a * b, "面积等于长乘宽。")
        }
    }
}
