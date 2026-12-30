package studio.halohome.halokids

import java.security.SecureRandom
import org.json.JSONArray
import org.json.JSONObject
import studio.halohome.halokids.core.*

internal fun Reading.skyStage() =
    when {
        gate == Gate.CLOSED -> "restClosed"
        gate == Gate.DAILY -> "restDaily"
        book.receipt != null -> if (book.receipt.awarded > 0) "result" else "resultRetry"
        book.challenge != null -> "quiz"
        gate == Gate.REST -> if (canChallenge) "rest" else "restOff"
        gate == Gate.PAUSED -> "paused"
        else -> "home"
    }

internal fun JSONObject.skyTime(r: Reading) {
    val seconds = (r.segment + 999) / 1000
    val b = r.book
    val rules = b.rules
    val total =
        when (r.gate) {
            Gate.REST -> rules.rest * MINUTE
            Gate.PAUSED -> r.segment + (b.paused?.used ?: 0)
            else -> if (b.reserve > 0L) b.reserve else rules.session * MINUTE
        }
    put("dailySeconds", (r.dailyLeft + 999) / 1000)
    put("remaining", (r.dailyLeft + MINUTE - 1) / MINUTE)
    put("seconds", seconds)
    put("fraction", (r.segment.toDouble() / total.coerceAtLeast(1)).coerceIn(0.0, 1.0))
    put("dayFraction", r.dailyLeft.toDouble() / (r.dailyLimitMinutes.coerceAtLeast(1) * MINUTE))
    put("quizWon", b.reserve > 0 && !b.parentSession)
    put("daily", rules.daily).put("dailyExtra", b.todayExtraMinutes)
    put("from", hhmm(rules.from)).put("to", hhmm(rules.to))
    put(
        "restReason",
        when {
            b.attempted -> "这次挑战已结束，休息后再继续。"
            !rules.quiz.enabled -> "家长已关闭答题加时"
            b.awards >= rules.quiz.perDay -> "今天的奖励已经领完啦"
            else -> "看看远处，伸个小懒腰。"
        },
    )
    put("restEnd", b.restUntil.toString())
}

internal fun JSONObject.skyChallenge(r: Reading, voice: TimeVoice, returning: Boolean) {
    val receipt = r.book.receipt
    if (receipt != null) {
        put("returning", returning)
        put("score", receipt.score).put("count", receipt.count)
        put("award", lengthText(receipt.awarded))
        put("receipt", receipt.id.toString())
        return
    }
    val c = r.book.challenge ?: return
    val question = Questions.at(c)
    val cue = question.pictures
    val read = cue != null && c.settings.band == Band.TODDLER && voice.enabled(VoiceEvent.QUIZ)
    val key = c.id to c.index
    if (read && voice.spokenQuestion != key && c.selected < 0) {
        voice.spokenQuestion = key
        voice.speak(VoiceEvent.QUIZ, listOf(cue.sayPrompt))
    }
    presentQuestion(c, question, read)
}

// Preview and both challenge surfaces share the same accessible picture labels.
internal fun JSONObject.presentQuestion(c: Challenge, question: Question, read: Boolean) {
    val cue = question.pictures
    val scene = JSONArray()
    cue?.scene?.forEach { p -> scene.put(JSONArray().put(p.glyph).put(p.word).put(p.id)) }
    val answers = JSONArray()
    question.options.forEachIndexed { i, n ->
        val pic = cue?.pictures?.getOrNull(i)
        answers.put(
            JSONArray()
                .put(pic?.glyph ?: n.toString())
                .put(pic?.word ?: n.toString())
                .put(pic?.id ?: "")
        )
    }
    put("textualQuiz", cue?.pictures.isNullOrEmpty()).put("voiceOn", read)
    put("quizIndex", c.index).put("challenge", c.id.toString()).put("count", c.settings.count)
    put("quizPicked", if (c.selected >= 0) c.selected else JSONObject.NULL)
    put(
        "question",
        JSONObject()
            .put("prompt", question.prompt)
            .put("answers", answers)
            .put("scene", scene)
            .put("stars", cue?.stars ?: 0)
            .put("correct", if (c.selected < 0) -1 else question.correctIndex)
            .put("explain", if (c.selected < 0) "" else question.explanation),
    )
}

/** Both the foreground and overlay use exactly the same command and receipt checks. */
internal fun handleChallenge(
    event: JSONObject,
    shown: Reading,
    voice: TimeVoice,
    onBegin: () -> Unit,
    commit: ((Reading) -> Book) -> Unit,
) {
    val op = event.optString("op")
    if (op == "startQuiz") {
        if (!shown.canChallenge || event.optString("value") != shown.book.restUntil.toString())
            return
        onBegin()
        commit {
            if (it.canChallenge && it.book.restUntil == shown.book.restUntil)
                Policy.startQuiz(it, SecureRandom().nextLong())
            else it.book
        }
        return
    }
    if (op == "finishResult") {
        val id = shown.book.receipt?.id ?: return
        if (event.optString("value") == id.toString())
            commit { if (it.book.receipt?.id == id) it.book.copy(receipt = null) else it.book }
        return
    }
    val c = shown.book.challenge ?: return
    if (c.id.toString() != event.optString("challenge") || c.index != event.optInt("index", -1))
        return
    val q = Questions.at(c)
    val cue =
        q.pictures?.takeIf { c.settings.band == Band.TODDLER && voice.enabled(VoiceEvent.QUIZ) }
    when (op) {
        "quit" -> commit { if (it.book.challenge == c) it.book.copy(challenge = null) else it.book }
        "read" -> if (cue != null) voice.speak(VoiceEvent.QUIZ, listOf(cue.sayPrompt))
        "next" ->
            commit {
                if (it.book.challenge == c && c.selected >= 0) Policy.advance(it, c.id, c.index)
                else it.book
            }
        "answer" -> {
            val i = event.optInt("value", -1)
            if (i !in q.options.indices) return
            if (c.selected < 0)
                commit {
                    if (it.book.challenge == c) Policy.answer(it, c.id, c.index, i) else it.book
                }
            if (cue != null) {
                val sound = mutableListOf(cue.answerVoice(i, q.options[i]))
                if (c.selected < 0) {
                    if (i == q.correctIndex) sound.add("quiz-correct")
                    else {
                        sound.add("quiz-try")
                        sound.add(cue.answerVoice(q.correctIndex, q.answer))
                    }
                }
                voice.speak(VoiceEvent.QUIZ, sound)
            }
        }
    }
}
