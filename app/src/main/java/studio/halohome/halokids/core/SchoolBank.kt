package studio.halohome.halokids.core

import java.util.Random

/**
 * A stable address is (band, subject, index). Interleave skills so neighbouring
 * addresses don't all ask the same kind of question. Keep this order for saved games.
 */
internal object SchoolBank {
    private data class Task(
        val prompt: String,
        val answer: Int,
        val reason: String,
        val choices: List<Int>? = null,
    )

    // The 25 unordered positive partitions of totals from 2 to 10.
    private val sums = buildList {
        for (sum in 2..10) for (a in 1..sum / 2) add(a to sum - a)
    }
    private val products = buildList {
        for (a in 2..9) for (b in a..9) add(a to b)
    }
    private val triples = buildList {
        for (a in 0..8) for (b in a + 1..9) for (c in b + 1..10) add(listOf(a, b, c))
    }

    fun item(band: Band, subject: Subject, index: Int): Question {
        require(band != Band.TODDLER)
        require(index in 0 until if (subject == Subject.PATTERN) 200 else 300)
        val task = when (subject) {
            Subject.NUMBER -> number(band, index % 12, index / 12)
            Subject.PATTERN -> pattern(band, index % 10, index / 10)
            Subject.EVERYDAY -> everyday(band, index % 15, index / 15)
            else -> throw IllegalArgumentException("Unsupported school subject")
        }
        val answer = task.answer
        val rng = Random(task.prompt.hashCode().toLong() * 2654435761L + index)
        val options = task.choices?.toMutableList() ?: run {
            val pool = when {
                answer >= 100 -> intArrayOf(1, 5, 10, 20, 50, 100)
                answer >= 20 -> intArrayOf(1, 2, 3, 5, 10)
                else -> intArrayOf(1, 2, 3)
            }
            val offsets = pool.flatMap { listOf(it, -it) }.filter {
                answer + it >= 0 && (band != Band.LITTLE || answer + it <= 12)
            }.toMutableList()
            mutableListOf(answer).apply {
                repeat(2) { add(answer + offsets.removeAt(rng.nextInt(offsets.size))) }
            }
        }
        for (i in 2 downTo 1) java.util.Collections.swap(options, i, rng.nextInt(i + 1))
        return Question(task.prompt, options, options.indexOf(answer), task.reason)
    }

    private fun number(band: Band, kind: Int, n: Int): Task {
        if (band == Band.LITTLE) {
            val (a, b) = sums[n]
            val s = a + b
            val first = if (n % 2 == 0) a else b
            val second = s - first
            val dots = "●".repeat(first)
            val flags = "▲".repeat(second)
            val sorted = triples[((3 * n + kind) * 37) % triples.size]
            val three = when (n % 3) {
                0 -> listOf(sorted[1], sorted[0], sorted[2])
                1 -> listOf(sorted[0], sorted[2], sorted[1])
                else -> sorted.reversed()
            }.joinToString("、")
            val order = "从小到大排，${sorted.joinToString("、")}。"
            return when (kind) {
                0 -> Task("$first + $second = ？", s, "$first 和 $second 合起来是 $s。")
                1 -> Task("$s − $first = ？", second, "从 $s 里拿走 $first，还剩 $second。")
                2 -> Task("$second + ？ = $s", first, "从 $second 数到 $s，还要数 $first 步。")
                3 -> Task("$s − ？ = $first", second, "$s 拿走 $second，就剩 $first。")
                4 -> Task("$dots$flags  有几个圆？", first, "只数圆，有 $first 个。")
                5 -> Task("$flags$dots  一共有几个图形？", s, "$second 个三角形加 $first 个圆，共 $s 个。")
                6 -> Task("$three，哪个数最大？", sorted.last(), order, sorted)
                7 -> Task("$three，哪个数最小？", sorted.first(), order, sorted)
                8 -> Task("$s 比 $second 大几？", first, "$s 减去 $second，差 $first。")
                9 -> Task("从 $second 开始，每次加 1，走 $first 步到几？", s, "往上数 $first 步，$second + $first = $s。")
                10 -> Task("从 $s 开始，每次减 1，走 $second 步到几？", first, "往下数 $second 步，$s − $second = $first。")
                else -> Task("$three，按大小排，哪个数在中间？", sorted[1], order, sorted)
            }
        }
        val (x, y) = products[(7 * n) % products.size]
        val p = x * y
        val a = 11 + n
        val b = 36 + (n * 11) % 25
        val t = a + b
        val whole = a * 4
        val d = 2 + n % 5
        val h = 1 + n / 5
        if (band == Band.MIDDLE) return when (kind) {
            0 -> Task("$a + $b = ？", t, "先加整十数，再加个位，得到 $t。")
            1 -> Task("$t − $b = ？", a, "$a + $b = $t，所以相差 $a。")
            2 -> Task("$x × $y = ？", p, "$y 个 $x 相加，积是 $p。")
            3 -> Task("$p ÷ $x = ？", y, "$x 乘 $y 得 $p，商是 $y。")
            4 -> Task("$a + ？ = $t", b, "用总数减去已知数，$t − $a = $b。")
            5 -> Task("？ − $a = $b", t, "把减去的加回来，$a + $b = $t。")
            6 -> Task("$x × ？ = $p", y, "用积除以已知数，$p ÷ $x = $y。")
            7 -> Task("$a + $x × $y = ？", a + p, "先乘得 $p，再加 $a 得 ${a + p}。")
            8 -> Task("$t − $a − $x = ？", b - x, "先减得 $b，再减 $x 得 ${b - x}。")
            9 -> Task("$h 个百和 $d 个一是几？", h * 100 + d, "十位是 0，这个数是 ${h * 100 + d}。")
            10 -> Task("比 $b 的两倍少 $x 的数是几？", 2 * b - x, "$b × 2 − $x = ${2 * b - x}。")
            else -> Task("($a + $x) × 2 = ？", (a + x) * 2, "括号里是 ${a + x}，乘 2 得 ${(a + x) * 2}。")
        }
        val f = a * d
        val k = 3 + 2 * n
        return when (kind) {
            0 -> Task("($b − $a) × $d = ？", (b - a) * d, "先减得 ${b - a}，乘 $d 得 ${(b - a) * d}。")
            1 -> Task("$t × $x − $a × $x = ？", b * x, "提出 $x，得到 $b × $x = ${b * x}。")
            2 -> Task("$whole 的 3/4 是几？", a * 3, "每份 $a，取 3 份是 ${a * 3}。")
            3 -> Task("一个数的 1/$d 是 $a，这个数是几？", f, "共 $d 份，$a × $d = $f。")
            4 -> Task("${5 * a} 的 20% 是几？", a, "20% 就是五分之一，除以 5 得 $a。")
            5 -> Task("$a、${a + d}、${a + 2 * d} 的平均数是几？", a + d, "总和 ${3 * (a + d)} 除以 3 得 ${a + d}。")
            6 -> Task("${f + h} 除以 $a，余数是几？", h, "${f + h} = $a × $d + $h，余数是 $h。")
            7 -> Task("$b × $a ÷ $a + $d = ？", b + d, "乘除抵消，$b + $d = ${b + d}。")
            8 -> Task("大于 $f 的最小的 $d 的倍数是几？", f + d, "$f 已是 $d 的倍数，再加 $d 得 ${f + d}。")
            9 -> Task("两个连续奇数中，小的是 $k，和是几？", 2 * k + 2, "另一个是 ${k + 2}，和为 ${2 * k + 2}。")
            10 -> Task("${a * d + h} − ？ × $d = $h", a, "先减去 $h，再用 $f 除以 $d 得 $a。")
            else -> Task("甲乙两数的比是 2∶3，和为 ${5 * a}，甲是几？", 2 * a, "每份是 $a，甲占 2 份，得 ${2 * a}。")
        }
    }

    private fun pattern(band: Band, kind: Int, n: Int): Task {
        fun gap(rule: String, values: List<Int>, at: Int, reason: String): Task {
            val sequence = values.mapIndexed { i, v -> if (i == at) "？" else v.toString() }
            val answer = values[at]
            return Task(rule + "，" + sequence.joinToString("，"), answer, "$reason，填 $answer。")
        }
        val x = n % 5 + 1
        val y = n / 5 + 6
        if (band == Band.LITTLE) {
            if (kind < 6) {
                val step = when (n) { in 0..9 -> 1; in 10..16 -> 2; else -> 3 }
                val start = n - when (step) { 1 -> 0; 2 -> 10; else -> 17 }
                val up = kind % 2 == 0
                val op = if (up) "加" else "减"
                val seq = List(4) { start + (if (up) it else 3 - it) * step }
                return gap("每次${op}一样多", seq, 3 - kind / 2, "每次$op $step")
            }
            val group = when (kind) {
                6 -> listOf(x, y)
                7 -> listOf(x, x, y)
                8 -> listOf(x, y, y)
                else -> listOf(x, y, 10)
            }
            val seq = List(2 * group.size + 1 + n % group.size) { group[it % group.size] }
            return gap("每${group.size}个数重复", seq, seq.lastIndex, "重复 ${group.joinToString("、")}")
        }
        val advanced = band == Band.BIG
        val a = if (advanced) n + 21 else n + 1
        val b = x + if (advanced) 9 else 3
        if (kind < 4) {
            val up = kind % 2 == 0
            val op = if (up) "加" else "减"
            val seq = List(5) { a + (if (up) it else 4 - it) * b }
            return gap("每次${op}相同的数", seq, if (kind < 2) 4 else 2, "每次$op $b")
        }
        if (kind < 6) {
            val ratio = if (advanced) 3 else 2
            val seq = (1..3).runningFold(a) { value, _ -> value * ratio }
            val up = kind == 4
            val op = if (up) "乘" else "除以"
            return gap("每次${op}同一个数", if (up) seq else seq.reversed(), 3, "每次$op $ratio")
        }
        if (!advanced || kind < 8) {
            val plus = kind % 2 == 0
            val op = if (plus) "加" else "减"
            val steps = if (advanced) listOf(b, x) else listOf(x, y)
            val seq = (0..4).runningFold(a) { value, i -> value + steps[i % 2] }
            val order = if (plus) seq else seq.reversed()
            return gap("交替${op}两个数", order, if (kind < 8) 5 else 3, "轮流$op ${steps[0]}、${steps[1]}")
        }
        if (kind == 8) {
            val jumps = List(4) { x + it * (y - 4) }
            return gap("每次加的数等量递增", jumps.runningFold(a, Int::plus), 4, "依次加 ${jumps.joinToString("、")}")
        }
        val seq = (1..3).runningFold(a) { last, _ -> last * 2 + x }
        return gap("每次翻倍再加同一个数", seq, 3, "每次乘 2 再加 $x")
    }

    private fun everyday(band: Band, kind: Int, n: Int): Task {
        val a = n % 4 + 1
        val b = n / 4 + 2
        val total = a + b
        if (band == Band.LITTLE) return when (kind) {
            0 -> Task("有 $a 颗红珠子、$b 颗蓝珠子，一共几颗？", total, "红珠和蓝珠合起来，$a + $b = $total。")
            1 -> Task("树上有 $total 只鸟，飞走 $a 只，还剩几只？", b, "飞走的要减掉，$total − $a = $b。")
            2 -> Task("要搭 $total 块积木，搭好了 $b 块，还差几块？", a, "还差 $total − $b = $a 块。")
            3 -> Task("小兔排第 $a，后面还有 $b 只兔，共几只？", total, "前 $a 只包括小兔，再加 $b 只，共 $total 只。")
            4 -> Task("有 $total 把椅子，坐了 $b 人，每人一把，空几把？", a, "有人坐的有 $b 把，空着 $a 把。")
            5 -> Task("大船有 $total 面旗，小船有 $a 面，相差几面？", b, "从 $a 数到 $total，相差 $b 面。")
            6 -> Task("盒里有 $a 支笔，又放进 $b 支，现在几支？", total, "新放的要加上，$a + $b = $total。")
            7 -> Task("两手共有 $total 枚硬币，左手 $a 枚，右手几枚？", b, "总数减左手的，右手有 $b 枚。")
            8 -> Task("小猫有 $total 条鱼，比小狗多 $a 条。小狗有几条？", b, "小狗少 $a 条，有 $total − $a = $b 条。")
            9 -> Task("小车从第 $a 格前进 $b 格，停在第几格？", total, "往前走 $b 格，停在第 $total 格。")
            10 -> Task("给 $total 人每人发一杯水，已发 $a 杯，还要几杯？", b, "要发 $total 杯，还要 $b 杯。")
            11 -> Task("桌上有 $total 个桃，吃掉 $b 个，剩几个？", a, "吃掉的要减去，$total − $b = $a。")
            12 -> Task("有 $a 朵黄花，红花比黄花多 $b 朵，红花几朵？", total, "红花要多算 $b 朵，共 $total 朵。")
            13 -> Task("第 $total 级台阶往下走 $a 级，到第几级？", b, "下楼要减去，$total − $a = $b。")
            else -> Task("拼图缺 $total 块，找到其中 $b 块，还缺几块？", a, "找到的就不缺了，还缺 $a 块。")
        }
        val x = 2 + n % 4
        val y = 5 + n / 4
        val p = x * y
        val v = n + 11
        val w = n % 7 + 2
        if (band == Band.MIDDLE) return when (kind) {
            0 -> Task("每排有 $y 盆花，摆 $x 排，共几盆？", p, "每排同样多，$y × $x = $p 盆。")
            1 -> Task("$p 块饼干平均分给 $x 人，每人几块？", y, "平均分用除法，$p ÷ $x = $y。")
            2 -> Task("有 $p 名队员，每 $y 人一组，能分几组？", x, "人数除以每组人数，得到 $x 组。")
            3 -> Task("每张票 $y 元，买 $x 张，付 50 元，找回几元？", 50 - p, "票价共 $p 元，应找 ${50 - p} 元。")
            4 -> Task("从第 $v 页读到第 ${v + w} 页，共读几页？", w + 1, "两头都读，页码差 $w，再加 1 是 ${w + 1} 页。")
            5 -> Task("从 8 点 $v 分到 8 点 45 分，相隔几分钟？", 45 - v, "同一小时内，45 − $v = ${45 - v} 分钟。")
            6 -> Task("一节课 $v 分钟，休息 $w 分钟，合计几分钟？", v + w, "上课和休息相加，共 ${v + w} 分钟。")
            7 -> Task("$x 米 $y 厘米的彩带，共几厘米？", 100 * x + y, "1 米是 100 厘米，合计 ${100 * x + y} 厘米。")
            8 -> Task("攒了 $y 周又 $x 天的星星，共攒了几天？", 7 * y + x, "一周有 7 天，$y × 7 + $x = ${7 * y + x}。")
            9 -> Task("正方形菜地每边 $v 米，围一圈要几米篱笆？", v * 4, "四边同样长，$v × 4 = ${4 * v} 米。")
            10 -> Task("一盒彩笔有 $y 支，买 $x 盒又单买 3 支，共几支？", p + 3, "盒里共 $p 支，再加 3 支得 ${p + 3} 支。")
            11 -> Task("$v 人坐船，每船限坐 $w 人，至少几条船？", (v + w - 1) / w, "不够坐满也要一条，共需 ${(v + w - 1) / w} 条。")
            12 -> Task("一本书 $v 元，比一本画册便宜 $w 元，画册几元？", v + w, "画册贵 $w 元，要付 ${v + w} 元。")
            13 -> Task("每筐 $y 个梨，$x 筐梨吃掉 4 个，还剩几个？", p - 4, "原有 $p 个，减去 4 个剩 ${p - 4} 个。")
            else -> Task("模型车跑道一圈 $v 米，跑 $w 圈是几米？", v * w, "一圈的长度乘圈数，得到 ${v * w} 米。")
        }
        val side = 2 * v
        val dist = 5 * v
        val price = 10 * v
        val length = v + w
        return when (kind) {
            0 -> Task("长方形花圃长 $v 米、宽 $w 米，面积几平方米？", v * w, "长乘宽，$v × $w = ${v * w} 平方米。")
            1 -> Task("长方形相框长 $length 厘米、宽 $w 厘米，周长几厘米？", 2 * (length + w), "长宽之和乘 2，得 ${2 * (length + w)} 厘米。")
            2 -> Task("三角旗底 $side 厘米、高 $w 厘米，面积几平方厘米？", v * w, "底乘高再除以 2，得 ${v * w} 平方厘米。")
            3 -> Task("书包原价 $price 元，打八折后卖几元？", 8 * v, "原价乘 80%，折后 ${v * 8} 元。")
            4 -> Task("年级有 $dist 人，五分之二参加合唱，有几人？", v * 2, "每份 $v 人，取两份是 ${v * 2} 人。")
            5 -> Task("骑车每小时 $v 千米，骑 $w 小时行几千米？", v * w, "速度乘时间，行程 ${v * w} 千米。")
            6 -> Task("地图上 1 厘米代表 $w 千米，$v 厘米代表几千米？", v * w, "有 $v 个 $w 千米，共 ${v * w} 千米。")
            7 -> Task("$v 米绳子剪成每段 $w 米，最多有几整段？", v / w, "只算完整的段，$v ÷ $w 取商 ${v / w}。")
            8 -> Task("每分钟读 $price 字，读完 ${price * w} 字需几分钟？", w, "总字数除以每分钟字数，得 $w 分钟。")
            9 -> Task("每天比前一天多跑 $w 米，首日 $price 米，第 5 天几米？", price + 4 * w, "第 5 天增加 4 次，共 ${price + 4 * w} 米。")
            10 -> Task("长方体长 $v、宽 $w、高 3 厘米，体积几立方厘米？", v * w * 3, "长、宽、高相乘，体积 ${v * w * 3} 立方厘米。")
            11 -> Task("买 $w 支同价笔花 ${v * w} 元，买 9 支要几元？", v * 9, "单价 $v 元，9 支要 ${v * 9} 元。")
            12 -> Task("$dist 本书借出 20%，还剩几本？", 4 * v, "剩下 80%，即 $v × 4 = ${4 * v} 本。")
            13 -> Task("路长 ${v * w} 米，一侧两端都种，每隔 $w 米种树，共几棵？", v + 1, "有 $v 个间隔，树比间隔多一棵，共 ${v + 1} 棵。")
            else -> Task("上午读 $v 页，下午读 $w 页，照这样 3 天读几页？", 3 * length, "一天读 $length 页，3 天共 ${3 * length} 页。")
        }
    }
}
