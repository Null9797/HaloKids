package studio.halohome.halokids

import android.content.Context
import android.content.ContextWrapper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import studio.halohome.halokids.core.Book
import studio.halohome.halokids.core.Gate
import studio.halohome.halokids.core.MINUTE
import studio.halohome.halokids.core.Policy
import studio.halohome.halokids.core.Questions
import studio.halohome.halokids.core.Reading
import studio.halohome.halokids.core.minuteProgress

internal fun HomeActivity.restPage() {
    val page = restContent(reading, contentDp, viewportDp, wide) { startQuiz() }
    sheet.put(page.view)
    dynamic = page.update
}

internal class RestContent(val view: View, val update: (Reading) -> Unit)

internal fun Context.restContent(
    current: Reading,
    contentDp: Int,
    viewportDp: Int,
    wide: Boolean,
    onChallenge: () -> Unit,
): RestContent {
    val rest = current.gate == Gate.REST
    val split = wide && contentDp >= 585
    val short = viewportDp < 535
    val title = when (current.gate) {
        Gate.CLOSED -> "现在是休息时段"
        Gate.DAILY -> "今天先到这里"
        else -> "休息一下"
    }
    val caption = when (current.gate) {
        Gate.CLOSED -> "到了可用时段，可以再打开应用。"
        Gate.DAILY -> "今天的使用时间已经用完。"
        else -> "离下次使用还有"
    }
    val remaining = label("", if (!rest) 27 else if (short) 57 else 80, shade("3C3178"), true)
        .numerals().apply { if (!split) centerText() }
    val bar = BalanceBar(this)
    val copy = col().apply {
        if (!split) gravity = Gravity.CENTER_HORIZONTAL
        put(label(title, if (short) 34 else 53, ink, true).heading().apply { if (!split) centerText() })
        gap(if (short) 6 else 11)
        put(label(caption, 17, muted).apply { if (!split) centerText() })
        gap(7)
        put(remaining)
        if (rest) {
            gap(if (short) 9 else 15)
            put(bar, minOf(309, if (split) contentDp / 3 else contentDp - 85).coerceAtLeast(112), 6)
        }
        gap(if (short) 9 else 13)
        put(label("看看远处，伸个小懒腰。", 17, muted).apply { if (!split) centerText() })
    }
    val artSize = when {
        short -> if (viewportDp < 400) 89 else 126
        split -> minOf(221, contentDp / 4)
        else -> minOf(223, contentDp / 2)
    }
    val activity = col().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        put(star(sleeping = true), artSize, artSize)
        if (current.canChallenge) {
            gap(if (short) 8 else 15)
            put(featureAction(
                "答题挑战获得观看时间",
                challengeBlue,
                Mark.SPARK,
                if (short || contentDp < 365) 16 else 19,
                onChallenge,
            ))
        } else if (rest) {
            val reason = when {
                !current.book.rules.quiz.enabled -> "家长已关闭答题加时"
                current.book.awards >= current.book.rules.quiz.perDay -> "今天的答题奖励已领完"
                else -> "这次挑战已完成，休息结束后再继续"
            }
            gap(8)
            put(label(reason, 14, muted).centerText())
        }
    }
    val card = panel(sky, 31, if (short) 18 else 35).apply {
        if (split) {
            put(row().apply {
                put(copy, 0, WRAP, 1f)
                gap(if (short) 18 else 32)
                put(activity, 0, WRAP, 1f)
            })
        } else {
            put(copy)
            gap(if (short) 8 else 16)
            put(activity)
        }
    }
    val update: (Reading) -> Unit = { now ->
        val value = when (now.gate) {
            Gate.CLOSED -> hhmm(now.book.rules.from) + " – " + hhmm(now.book.rules.to)
            Gate.DAILY -> "明天再见"
            else -> clockText(now.segment)
        }
        if (remaining.text != value) remaining.text = value
        if (rest) {
            val description = "还要休息 " + lengthText(now.segment)
            if (remaining.contentDescription != description) remaining.contentDescription = description
            bar.update(minuteProgress(now.segment, now.book.rules.rest.toLong()))
        }
    }
    update(current)
    return RestContent(centeredBox(card, minOf(contentDp, if (split) 980 else 615)), update)
}

private val earlyAddition = Regex("""([1-3]) \+ ([1-3]) = ？""")

internal class ChallengeSurface(
    context: Context,
    val sheet: LinearLayout,
    val wide: Boolean,
    val contentDp: Int,
    val state: () -> Reading,
    val voice: TimeVoice,
    val command: ((Reading) -> Book) -> Unit,
    val returningAfterQuiz: Boolean = false,
) : ContextWrapper(context) {
    val reading
        get() = state()

    fun columns(left: View, right: View, gap: Int) {
        if (wide && contentDp >= 610) sheet.putAlignedCards(left, right, gap)
        else sheet.putColumns(left, right, .5f, gap, false, 20)
    }
}

internal fun HomeActivity.challengeSurface() =
    ChallengeSurface(
        this,
        sheet,
        wide,
        contentDp,
        { reading },
        voice,
        ::command,
        returningAfterQuiz,
    )

internal fun ChallengeSurface.quizHeading(index: Int, count: Int, guide: String? = null) {
    sheet.put(row().apply {
        put(label("小挑战", if (wide) 45 else 39, ink, true).heading(), 0, WRAP, 1f)
        gap(10)
        put(col().apply {
            gravity = Gravity.END
            put(label("第 " + (index + 1) + " / " + count + " 题", 16, deep, true), WRAP)
            gap(7)
            put(row().apply {
                gravity = Gravity.END
                repeat(count) {
                    if (it > 0) gap(5)
                    put(View(context).apply {
                        background = shape(if (it <= index) purple else shade("DBD3F2"), 8)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, 17, 5)
                }
            }, WRAP)
        }, WRAP)
    })
    if (guide != null) {
        sheet.gap(5)
        sheet.put(label(guide, 14, muted))
    }
    sheet.gap(17)
}

internal fun ChallengeSurface.quizPage() {
    val challenge = reading.book.challenge ?: return
    val problem = Questions.at(challenge)
    problem.pictures?.let { cue ->
        pictureQuizPage(challenge, problem, cue)
        return
    }
    quizHeading(challenge.index, challenge.settings.count)
    val terms = earlyAddition.matchEntire(problem.prompt)?.groupValues
    val question =
        col().apply {
            background = glass(peach, 29)
            pad(if (wide) 32 else 20)
            minimumHeight = dp(if (wide) 339 else 238)
            gravity = Gravity.CENTER_VERTICAL
            put(
                label(
                    if (terms != null) "一共有几颗星？"
                    else if (problem.prompt.contains("，")) "下一个数是多少？" else if (problem.prompt.contains(" = ")) "算一算" else "看一看这道题",
                    if (wide) 30 else 22,
                    ink,
                    true,
                )
            )
            gap(if (wide) 17 else 9)
            if (terms != null) {
                val size = if (wide) 64 else 43
                put(
                    row().apply {
                        gravity = Gravity.CENTER
                        repeat(terms[1].toInt()) { put(star(), size, size) }
                        put(label("+", 28, muted).centerText(), if (wide) 40 else 27)
                        repeat(terms[2].toInt()) { put(star(), size, size) }
                    }
                )
            } else {
                val size = if (wide) 93 else 69
                put(centeredBox(star(), size), FILL, size)
            }
            gap(if (wide) 14 else 8)
            put(label(problem.prompt, if (wide && problem.prompt.length < 25) 61 else if (problem.prompt.length < 25) 42 else 25, ink, true).numerals().centerText())
        }
    val choices =
        panel(white, 29, if (wide) 22 else 19).apply {
            put(label("选一个答案", 22, ink, true))
            gap(16)
            problem.options.forEachIndexed { index, number ->
                val answered = challenge.selected >= 0
                val correct = answered && index == problem.correctIndex
                val wrong = answered && challenge.selected == index && !correct
                val tint =
                    when {
                        correct -> mint
                        wrong -> warningFill
                        else -> white
                    }
                put(
                    row().apply {
                        minimumHeight = dp(if (wide) 70 else 60)
                        pad(20, 10)
                        background = tapShape(tint, 18, if (correct) shade("B9DECC") else line)
                        put(
                            label(
                                    number.toString(),
                                    if (wide) 35 else 29,
                                    if (correct) green else ink,
                                    true,
                                )
                                .numerals(),
                            0,
                            WRAP,
                            1f,
                        )
                        if (correct) put(pictureMark(Mark.CHECK, 24, green), 26, 26)
                        if (!answered) {
                            isFocusable = true
                            contentDescription = number.toString()
                            setOnClickListener {
                                command { Policy.answer(it, challenge.id, challenge.index, index) }
                            }
                        }
                    }
                )
                gap(8)
            }
            if (challenge.selected >= 0) {
                val correct = challenge.selected == problem.correctIndex
                put(
                    label(
                        if (correct) "答对了" else "一起看看答案",
                        22,
                        if (correct) green else warningInk,
                        true,
                    )
                )
                gap(8)
                put(label(problem.explanation, 17, muted))
                gap(15)
                put(row().apply {
                    gravity = Gravity.END
                    put(button(
                        if (challenge.index + 1 == challenge.settings.count) "查看结果" else "下一题",
                        purple, Mark.ARROW,
                    ) { command { Policy.advance(it, challenge.id, challenge.index) } }, WRAP)
                })
            } else {
                put(label("答对 ${challenge.settings.target} 道就达标。", 15, muted))
            }
        }
    columns(question, choices, 20)
}

internal fun ChallengeSurface.resultPage() {
    val receipt = reading.book.receipt ?: return
    val rewarded = receipt.awarded > 0
    val split = wide && contentDp >= 585
    val copy = col().apply {
        if (!split) gravity = Gravity.CENTER_HORIZONTAL
        put(label(if (rewarded) "挑战完成！" else "这次练习完成了", if (split) 47 else 39, ink, true)
            .heading().apply { if (!split) centerText() })
        gap(10)
        put(label("答对 " + receipt.score + " / " + receipt.count + " 道。", 18, muted)
            .apply { if (!split) centerText() })
        if (rewarded) {
            gap(10)
            put(label("+" + lengthText(receipt.awarded), if (split) 56 else 48, deep, true)
                .numerals().apply { if (!split) centerText() })
        }
        gap(8)
        val status = when {
            rewarded && returningAfterQuiz -> "即将回到原应用，开始使用奖励时间。"
            rewarded -> "奖励在下次打开应用时使用。"
            else -> "先休息一会儿吧。"
        }
        put(label(status, 16, muted).apply { if (!split) centerText() })
    }
    val follow = col().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        val size = minOf(if (split) 216 else 196, contentDp / 2)
        put(star(sleeping = !rewarded), size, size)
        gap(15)
        put(featureAction(if (rewarded) "回到首页" else "继续休息", purple, if (rewarded) Mark.HOME else Mark.CUP, 19) {
            command { it.book.copy(receipt = null) }
        })
    }
    val result = panel(if (rewarded) peach else sky, 31, if (split) 29 else 22).apply {
        if (split) put(row().apply {
            put(copy, 0, WRAP, 1f)
            gap(22)
            put(follow, 0, WRAP, 1f)
        }) else {
            put(copy)
            gap(18)
            put(follow)
        }
    }
    sheet.put(centeredBox(result, minOf(contentDp, if (split) 980 else 615)))
}
