package studio.halohome.halokids.core

/** Never serialized. Android screen-off, process recreation and reboot all revoke the session. */
internal class FamilyMode {
    @Volatile
    var active = false
        private set

    var generation = 0L
        private set

    fun enter(grant: Boolean, unlocked: Boolean, configured: Boolean): Boolean {
        if (!grant || !unlocked || !configured || active) return false
        generation++
        active = true
        return true
    }

    fun end(): Boolean {
        if (!active) return false
        active = false
        generation++
        return true
    }
}

internal fun Rules.withSkySetting(key: String, input: String): Rules {
    fun flag(): Boolean = input.toBooleanStrict()
    fun minute(): Int {
        require(input.matches(Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")))
        return input.take(2).toInt() * 60 + input.takeLast(2).toInt()
    }
    val q = quiz
    return when (key) {
        "session" -> copy(session = input.toInt())
        "restMinutes" -> copy(rest = input.toInt())
        "daily" -> copy(daily = input.toInt())
        "window" -> copy(window = flag())
        "from" -> copy(from = minute())
        "to" -> copy(to = minute())
        "quizEnabled" -> copy(quiz = q.copy(enabled = flag()))
        "age" -> {
            val age = Band.entries.first { it.title == input }
            val subject =
                if (age == Band.TODDLER && q.subject == Subject.EVERYDAY) Subject.RECOGNITION
                else q.subject
            copy(quiz = q.copy(band = age, subject = subject))
        }
        "subject" -> {
            val subject = Subject.entries.first { it.title == input }
            require(q.band != Band.TODDLER || subject != Subject.EVERYDAY)
            copy(quiz = q.copy(subject = subject))
        }
        "count" ->
            copy(quiz = q.copy(count = input.toInt(), target = minOf(input.toInt(), q.target)))
        "target" -> copy(quiz = q.copy(target = input.toInt()))
        "awards" -> copy(quiz = q.copy(perDay = input.toInt()))
        "bonus" -> copy(quiz = q.copy(bonus = input.toInt()))
        else -> throw IllegalArgumentException("Unknown setting")
    }
}
