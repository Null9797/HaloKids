package studio.halohome.halokids.core

object VoiceLines {
    const val CHALLENGE_INVITE = "rest-challenge-invite"

    fun launch(ms: Long) = timed("use", ms)

    private fun timed(context: String, ms: Long): List<String> = buildList {
        // The offline pack has hour recordings up to twelve. Never announce a shorter balance.
        if (ms >= (13 * 60) * MINUTE - MINUTE / 2) return@buildList
        add("lead-" + context)
        when {
            ms <= 0 -> add("span-zero")
            ms < MINUTE -> add("span-short")
            else -> {
                val minutes = ((ms + MINUTE / 2) / MINUTE).toInt()
                val hours = minutes / 60
                val remainder = minutes % 60
                if (hours > 0) add("hour-" + hours)
                if (remainder > 0) add("minutes-" + remainder)
            }
        }
    }

    fun cutoff(r: Reading): List<String> =
        when (r.gate) {
            Gate.CLOSED -> listOf("closed")
            Gate.DAILY -> listOf("daily")
            Gate.REST -> listOf("rest")
            else -> emptyList()
        }

    fun restPrompt(r: Reading): List<String> =
        cutoff(r) + if (r.canChallenge) listOf(CHALLENGE_INVITE) else emptyList()

    fun restBalances(r: Reading) = timed("wait", r.segment) + timed("day", r.dailyLeft)

    fun home(r: Reading): List<String> =
        when (r.gate) {
            Gate.CLOSED,
            Gate.DAILY -> cutoff(r)
            Gate.REST -> cutoff(r) + restBalances(r)
            else -> timed("use", r.segment) + timed("day", r.dailyLeft)
        }
}
