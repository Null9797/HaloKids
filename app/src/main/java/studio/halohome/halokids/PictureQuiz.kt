package studio.halohome.halokids

import android.view.Gravity
import android.view.View
import studio.halohome.halokids.core.Band
import studio.halohome.halokids.core.Challenge
import studio.halohome.halokids.core.Picture
import studio.halohome.halokids.core.PictureQuestion
import studio.halohome.halokids.core.Policy
import studio.halohome.halokids.core.Question

internal fun ChallengeSurface.pictureQuizPage(
    c: Challenge,
    question: Question,
    cue: PictureQuestion,
) {
    val toddler = c.settings.band == Band.TODDLER
    val readingOn = toddler && voice.enabled(VoiceEvent.QUIZ)
    val spoken = c.id to c.index
    if (readingOn && c.selected < 0 && voice.spokenQuestion != spoken) {
        voice.spokenQuestion = spoken
        voice.speak(VoiceEvent.QUIZ, listOf(cue.sayPrompt))
    }

    quizHeading(c.index, c.settings.count, if (toddler) "亲子一起听和找" else null)
    val scene =
        panel(peach, 26, if (wide) 21 else 17).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(if (wide) 270 else 224)
            put(label(question.prompt, if (wide) 34 else 26, ink, true).centerText().heading())
            gap(16)
            if (cue.scene.isNotEmpty()) {
                val available = (if (wide) contentDp / 2 else contentDp) - 68
                val side = (available / cue.scene.size).coerceIn(34, 72)
                put(row().apply {
                    gravity = Gravity.CENTER
                    cue.scene.forEach { p ->
                        put(label(p.glyph, side * 2 / 3, pictureColor(p), true).centerText().apply {
                            contentDescription = p.word
                        }, side, side)
                    }
                })
                gap(8)
            }
            if (cue.stars > 0) {
                val side =
                    minOf(
                        if (wide) 72 else 56,
                        maxOf(25, (if (wide) contentDp / 2 - 55 else contentDp - 45) / cue.stars),
                    )
                put(
                    row().apply {
                        gravity = Gravity.CENTER
                        repeat(cue.stars) { put(star(), side, side) }
                    }
                )
                gap(9)
            }
            if (readingOn) {
                put(
                    button("再听一遍", white, Mark.SPEAKER) {
                        voice.speak(VoiceEvent.QUIZ, listOf(cue.sayPrompt))
                    },
                    WRAP,
                )
            }
        }
    val answerBox =
        panel(white, 29, 20).apply {
            put(label("选一个答案", 21, ink, true))
            gap(9)
            val options = row().apply { gravity = Gravity.TOP }
            question.options.forEachIndexed { index, number ->
                if (index != 0) options.gap(8)
                val picture = cue.pictures.getOrNull(index)
                val name = picture?.word ?: number.toString()
                val showCorrect = c.selected >= 0 && index == question.correctIndex
                val wrong = c.selected == index && !showCorrect
                val tile =
                    col().apply {
                        gravity = Gravity.CENTER
                        pad(4, 7)
                        minimumHeight = dp(if (wide) 132 else 141)
                        background =
                            tapShape(
                                if (showCorrect) mint else if (wrong) warningFill else white,
                                19,
                                if (showCorrect) shade("B9DECC") else line,
                            )
                        contentDescription = name
                        isFocusable = c.selected < 0 || readingOn
                        val paint = picture?.let(::pictureColor) ?: deep
                        put(
                            label(picture?.glyph ?: name, if (wide) 47 else 40, paint, true)
                                .centerText()
                                .apply {
                                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                }
                        )
                        if (picture != null) {
                            gap(4)
                            put(
                                label(name, 15, ink).centerText().apply {
                                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                }
                            )
                        }
                        if (isFocusable)
                            setOnClickListener {
                                if (c.selected < 0) {
                                    command { Policy.answer(it, c.id, c.index, index) }
                                    if (
                                        this@pictureQuizPage.reading.book.challenge?.selected ==
                                            index && readingOn
                                    ) {
                                        val response = mutableListOf(cue.answerVoice(index, number))
                                        if (index == question.correctIndex)
                                            response.add("quiz-correct")
                                        else {
                                            response.add("quiz-try")
                                            response.add(
                                                cue.answerVoice(
                                                    question.correctIndex,
                                                    question.answer,
                                                )
                                            )
                                        }
                                        voice.speak(VoiceEvent.QUIZ, response)
                                    }
                                } else if (readingOn)
                                    voice.speak(
                                        VoiceEvent.QUIZ,
                                        listOf(cue.answerVoice(index, number)),
                                    )
                            }
                    }
                options.put(tile, 0, WRAP, 1f)
            }
            put(options)
            if (c.selected >= 0) {
                gap(12)
                val correct = c.selected == question.correctIndex
                put(
                    label(
                        if (correct) "答对啦！" else "再来认识一下",
                        21,
                        if (correct) green else warningInk,
                        true,
                    )
                )
                gap(5)
                put(label(question.explanation, 16, muted))
                gap(10)
                put(
                    button(
                        if (c.index + 1 == c.settings.count) "查看结果" else "下一题",
                        purple,
                        Mark.ARROW,
                    ) {
                        command { Policy.advance(it, c.id, c.index) }
                    },
                    WRAP,
                )
            }
        }
    columns(scene, answerBox, 18)
}

private fun pictureColor(picture: Picture) =
    when (picture) {
        Picture.RED -> shade("D64F51")
        Picture.YELLOW -> shade("E6A222")
        Picture.BLUE -> shade("327DCC")
        Picture.GREEN -> shade("438862")
        Picture.PURPLE -> shade("8A53BE")
        else -> deep
    }
