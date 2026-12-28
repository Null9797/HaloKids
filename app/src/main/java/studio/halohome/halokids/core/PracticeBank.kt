package studio.halohome.halokids.core

/**
 * Version 3. Stable catalog slots, independent of option order. Decode one item on demand.
 * Never change an existing slot while a saved challenge may reference this version.
 */
internal object PracticeBank {
    const val VERSION = 3
    const val SIZE = 1000

    private val preschool = listOf(
        Subject.RECOGNITION to 381, Subject.NUMBER to 459, Subject.PATTERN to 160
    )
    private val school = listOf(
        Subject.RECOGNITION to 200, Subject.NUMBER to 300,
        Subject.PATTERN to 200, Subject.EVERYDAY to 300
    )

    private fun sections(band: Band) = if (band == Band.TODDLER) preschool else school

    fun size(band: Band, subject: Subject): Int =
        sections(band).firstOrNull { it.first == subject }?.second ?: SIZE

    fun stride(band: Band, subject: Subject) = if (size(band, subject) == SIZE) 313 else 137

    fun at(c: Challenge): Question {
        val band = c.settings.band
        val subject = c.settings.subject
        val n = size(band, subject)
        // 137 and 313 are coprime to all section lengths. Every round walks distinct slots.
        val step = stride(band, subject)
        val slot = (Math.floorMod(c.seed, n.toLong()).toInt() + step * c.index) % n
        return item(band, subject, slot)
    }

    fun item(band: Band, subject: Subject, slot: Int): Question {
        require(slot in 0 until size(band, subject))
        var offset = slot
        val all = size(band, subject) == SIZE
        for ((kind, length) in sections(band)) {
            if (kind == subject || all) {
                if (offset < length) return when {
                    band == Band.TODDLER -> ListeningBank.item(kind, offset)
                    kind == Subject.RECOGNITION -> ListeningBank.order(band, offset)
                    else -> SchoolBank.item(band, kind, offset)
                }
                offset -= length
            }
        }
        error("Unreachable question slot")
    }
}

/** The first 49 pictures and these IDs form part of the saved challenge format. */
private object ListeningBank {
    private val pictures = Picture.entries.take(49)
    private val objects = pictures.take(39)
    private val ordered = pictures.take(40)
    private val patterns = pictures.takeLast(10)
    private val families = pictures.groupBy { it.family }
    private fun List<Picture>.offset(p: Picture, distance: Int) =
        get((indexOf(p) + distance) % size)

    private fun card(
        key: String, prompt: String, target: Picture, seed: Int,
        scene: List<Picture> = emptyList(), explanation: String = "答案是${target.word}。",
        choices: List<Picture> = families.getValue(target.family)
    ): Question {
        val random = java.util.Random(seed.toLong() * 104729 + target.ordinal)
        val others = (choices - target).toMutableList()
        java.util.Collections.shuffle(others, random)
        val options = others.take(2).toMutableList()
        options.add(random.nextInt(3), target)
        return Question(prompt, options.map { it.ordinal }, options.indexOf(target), explanation,
            PictureQuestion(key, options, scene = scene))
    }

    fun item(kind: Subject, slot: Int): Question = when (kind) {
        Subject.NUMBER -> count(slot)
        Subject.RECOGNITION -> recognize(slot)
        Subject.PATTERN -> pattern(slot)
        else -> error("Invalid listening subject")
    }

    private fun recognize(i: Int): Question {
        if (i < 147) {
            val t = pictures[i % 49]
            return when (i / 49) {
                0 -> card("find-" + t.id, "请找出${t.word}。", t, i)
                1 -> card("clue-" + t.id, pictureClues.getValue(t), t, i)
                else -> card("same", "找出和上面一样的图案", t, i, listOf(t))
            }
        }
        val t = objects[(i - 147) % 39]
        val variant = (i - 147) / 39
        val family = families.getValue(t.family)
        val a = family.offset(t, 1 + variant % 3)
        val b = family.offset(t, 1 + (variant + 1) % 3)
        val scene = if (variant < 3) mutableListOf(a, a, t) else mutableListOf(t, a, t, b)
        java.util.Collections.shuffle(scene, java.util.Random(i * 9137L))
        return if (variant < 3)
            card("different", "哪个和另外两个不一样？", t, i, scene,
                "有两个${a.word}，只有一个${t.word}。", listOf(t, a, b))
        else card("double", "哪个图案有两个？", t, i, scene,
            "图里有两个${t.word}。", listOf(t, a, b))
    }

    private fun count(i: Int): Question {
        val t = if (i < 429) objects[i % 39] else patterns[(i - 429) % 10]
        val variant = if (i < 429) i / 39 else (i - 429) / 10
        val n = if (variant < 5) variant + 1 else (variant - 5) % 3 + 1
        val random = java.util.Random(15485863L * i)
        val scene = MutableList(n) { t }
        if (variant >= 5) {
            val distractor = families.getValue(t.family).offset(t, 1)
            repeat(1 + (variant - 5) / 3) { scene.add(distractor) }
            java.util.Collections.shuffle(scene, random)
        }
        val options = (1..5).filter { it != n }.toMutableList()
        java.util.Collections.shuffle(options, random)
        val answers = options.take(2).toMutableList()
        answers.add(random.nextInt(3), n)
        val prompt = if (t == Picture.BOOK) "看看这里，有几本书？" else "数一数，${t.word}有多少？"
        return Question(prompt, answers, answers.indexOf(n),
            "只数${t.word}，一共是 $n。", PictureQuestion("count-" + t.id, scene = scene))
    }

    private fun pattern(i: Int): Question {
        val t = patterns[i % 10]
        val family = families.getValue(t.family)
        val other = family.offset(t, 1 + i / 10 % 4)
        val third = family.offset(other, if (family.offset(other, 1) == t) 2 else 1)
        val choices = listOf(t, other, third)
        return when (i / 40) {
            0 -> card("next", "看规律，接下来是哪一个？", t, i,
                listOf(t, other, t, other), "轮流出现，又轮到${t.word}了。", choices)
            1 -> card("left", "哪一个在最左边？", t, i, choices, choices = choices)
            2 -> card("middle", "哪一个在中间？", t, i, listOf(other, t, third), choices = choices)
            else -> card("right", "哪一个在最右边？", t, i, listOf(third, other, t), choices = choices)
        }
    }

    // Forty different rows per task. The exercise changes from observation to mental moves.
    fun order(band: Band, i: Int): Question {
        val source = ordered
        val task = i / 40
        val row = List(5) { source[(i + it * 7 + task * 3) % 40] }
        val (a, b, c, d, e) = row
        val (prompt, answer, why) = when (band) {
            Band.LITTLE -> when (task) {
                0 -> Triple("哪一个排在第一？", a, "从左边开始，第一个是${a.word}。")
                1 -> Triple("哪一张在正中间？", c, "两边各有两张，中间是${c.word}。")
                2 -> Triple("哪一个排在最后？", e, "看最右边，是${e.word}。")
                3 -> Triple("紧挨着${b.word}右边的是什么？", c, "往右数一格，是${c.word}。")
                else -> Triple("哪一张在${c.word}和${e.word}之间？", d, "第四张是${d.word}。")
            }
            Band.MIDDLE -> when (task) {
                0 -> Triple("从右往左数，第二张是什么？", d, "倒数第二张就是左起第四张。")
                1 -> Triple("从${b.word}往右走两格，到哪一张？", d, "第二格再走两格，到第四格。")
                2 -> Triple("拿走第二张，新的第三张是什么？", d, "原来的第四张向前移了一格。")
                3 -> Triple("交换首尾两张后，最后一张是什么？", a, "原来最左边的图移到了最右边。")
                else -> Triple("按这个顺序循环，第十二张是什么？", b, "每五张一组，十二张是两组再加两张。")
            }
            Band.BIG -> when (task) {
                0 -> Triple("整排倒序，再把首张移到末尾，第三张是什么？", b, "倒序后左移一格，原来的第二张到了第三位。")
                1 -> Triple("将末尾两张保持顺序移到最前，第四张是什么？", b, "顺序变成 4、5、1、2、3，第四位是原第二张。")
                2 -> Triple("循环排列，第一百零三张是什么？", c, "103 除以 5 余 3，取第三张。")
                3 -> Triple("先交换第二与第四张，再倒序，第二张是什么？", b, "倒序取刚换到第四位的图。")
                else -> Triple("从首张出发，每次向右跳两格并循环。跳七次后在哪？", e,
                    "共走 14 格，绕两圈还走 4 格，停在第五张。")
            }
            else -> error("Invalid age")
        }
        return card("", prompt, answer, i, row, why, row)
    }
}
