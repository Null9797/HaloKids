package studio.halohome.halokids.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

const val MINUTE = 60_000L

internal fun minuteProgress(remaining: Long, minutes: Long): Float =
    remaining.toFloat() / (minutes.coerceAtLeast(1L) * MINUTE)

enum class Band(val title: String) {
    LITTLE("4–6 岁"),
    MIDDLE("7–9 岁"),
    BIG("10 岁以上"),
    TODDLER("1–3 岁"),
}

enum class Subject(val title: String) {
    MIXED("混合"),
    NUMBER("数与运算"),
    PATTERN("找规律"),
    RECOGNITION("认识图卡"),
    EVERYDAY("生活应用"),
}

enum class Group(val title: String) {
    LEARN("学习"),
    STORY("故事"),
    PLAY("玩一会儿"),
}

data class QuizRules(
    val enabled: Boolean = false,
    val band: Band = Band.MIDDLE,
    val subject: Subject = Subject.MIXED,
    val count: Int = 3,
    val target: Int = 2,
    val bonus: Int = 3,
    val perDay: Int = 2,
) {
    init {
        require(count in 1..8 && target in 1..count && bonus in 1..30 && perDay in 1..8)
    }
}

data class Rules(
    val session: Int = 20,
    val rest: Int = 10,
    val daily: Int = 90,
    val window: Boolean = false,
    val from: Int = 7 * 60,
    val to: Int = 20 * 60 + 30,
    val quiz: QuizRules = QuizRules(),
) {
    init {
        require(session in 1..180 && rest in 1..120 && daily in 1..MAX_DAILY_MINUTES)
        require(from in 0..1439 && to in 0..1439 && (!window || from != to))
    }

    fun open(minute: Int): Boolean =
        !window || if (from < to) minute in from until to else minute >= from || minute < to
}

data class Moment(
    val wall: Long,
    val elapsed: Long,
    val boot: Int,
    val zone: ZoneId,
    val networkWall: Long? = null,
    val wallRevision: Long = 0,
)

fun interface Clock {
    fun now(): Moment
}

data class Anchor(
    val wall: Long,
    val elapsed: Long,
    val boot: Int,
    val zone: ZoneId? = null,
    val reportedWall: Long = wall,
    val wallRevision: Long = 0,
    val disputed: Boolean = false,
) {
    fun sameBoot(m: Moment): Boolean = boot == m.boot && m.elapsed >= elapsed

    internal fun advance(m: Moment, pendingRestUntil: Long, running: Boolean): Anchor {
        val zone = zone ?: m.zone
        val changed = m.wallRevision != wallRevision
        fun snapshot(at: Long, zone: ZoneId, disputed: Boolean) =
            Anchor(at, m.elapsed, m.boot, zone, m.wall, m.wallRevision, disputed)

        if (sameBoot(m)) {
            val passed = m.elapsed - elapsed
            val at = wall + passed
            val diverged = m.wall !in at - CLOCK_DRIFT..at + CLOCK_DRIFT
            val moved = m.wall !in reportedWall + passed - CLOCK_DRIFT..reportedWall + passed + CLOCK_DRIFT
            return snapshot(at, zone, diverged && (disputed || changed || moved))
        }

        // Uptime on the new boot is evidence of real elapsed time. The powered-off gap is unknown.
        val floor = wall + m.elapsed.coerceAtLeast(0)
        val network = m.networkWall?.takeIf { it >= floor - CLOCK_DRIFT }
        if (network != null) {
            val at = maxOf(floor, network)
            val instant = Instant.ofEpochMilli(at)
            // A user-selected zone cannot by itself turn a verified instant into a new budget day.
            val verifiedZone =
                if (instant.atZone(zone).toLocalDate() == instant.atZone(m.zone).toLocalDate()) m.zone
                else zone
            return snapshot(at, verifiedZone, false)
        }
        val gap = m.wall - floor
        val localDay = Instant.ofEpochMilli(floor).atZone(zone).toLocalDate()
        val reportedDay = Instant.ofEpochMilli(m.wall).atZone(zone).toLocalDate()
        val sameDay = reportedDay == localDay
        val overnight = reportedDay == localDay.plusDays(1) && gap >= MIN_OFFLINE_OVERNIGHT
        val suspect = disputed || changed || zone != m.zone ||
            gap !in -CLOCK_DRIFT..MAX_OFFLINE_GAP || (!sameDay && !overnight)
        val shortGap = gap <= SHORT_REBOOT_GAP
        val keepsRest = pendingRestUntil <= floor || m.wall < pendingRestUntil
        val plausible = !suspect && (overnight || sameDay && keepsRest && (shortGap || !running && pendingRestUntil <= floor))
        val at = if (plausible) maxOf(floor, m.wall) else floor
        return snapshot(at, zone, suspect && gap !in -CLOCK_DRIFT..CLOCK_DRIFT)
    }

    companion object {
        private const val CLOCK_DRIFT = 2 * MINUTE
        private const val SHORT_REBOOT_GAP = 5 * MINUTE
        private const val MIN_OFFLINE_OVERNIGHT = 3 * 60 * MINUTE
        private const val MAX_OFFLINE_GAP = 26 * 60 * MINUTE
    }
}

data class Run(val start: Long, val end: Long, val earlierUse: Long = 0)

data class PausedRun(val remaining: Long, val used: Long, val until: Long)

data class Challenge(
    val id: Long,
    val seed: Long,
    val settings: QuizRules,
    val index: Int = 0,
    val score: Int = 0,
    val selected: Int = -1,
    val questionVersion: Int = PracticeBank.VERSION,
)

data class Receipt(
    val id: Long,
    val score: Int,
    val count: Int,
    val target: Int,
    val awarded: Long,
)

data class Book(
    val rules: Rules = Rules(),
    val day: Long = Long.MIN_VALUE,
    val used: Long = 0,
    val run: Run? = null,
    val restUntil: Long = 0,
    val attempted: Boolean = false,
    val reserve: Long = 0,
    val reserveUntil: Long = 0,
    val awards: Int = 0,
    val serial: Long = 0,
    val challenge: Challenge? = null,
    val receipt: Receipt? = null,
    val anchor: Anchor? = null,
    val paused: PausedRun? = null,
    val todayExtraMinutes: Int = 0,
    val nextRestExtraMinutes: Int = 0,
    val parentSession: Boolean = false,
    val sessionApp: String? = null,
)

enum class TimeCredit(val title: String) {
    DAY("今日总时间"),
    SESSION("单次时间"),
    REST("休息时间"),
}

enum class Gate {
    CLOSED,
    DAILY,
    REST,
    READY,
    RUNNING,
    PAUSED,
}

class Reading(val book: Book, val at: Long, val zone: ZoneId) {
    val local = Instant.ofEpochMilli(at).atZone(zone)
    val day = local.toLocalDate().toEpochDay()
    val minute = local.hour * 60 + local.minute
    val used = book.used + (book.run?.let { (at - it.start).coerceIn(0L, it.end - it.start) } ?: 0L)
    val dailyLimitMinutes = book.rules.daily.toLong() + book.todayExtraMinutes
    val dailyLeft = (dailyLimitMinutes * MINUTE - used).coerceAtLeast(0L)
    val gate: Gate =
        when {
            !book.parentSession && !book.rules.open(minute) -> Gate.CLOSED
            dailyLeft == 0L -> Gate.DAILY
            book.restUntil > at -> Gate.REST
            book.run != null -> Gate.RUNNING
            book.paused != null -> Gate.PAUSED
            else -> Gate.READY
        }

    // Each grant ends at the first closed minute or local midnight, including on DST transition
    // days.
    fun boundary(): Long {
        val midnight = midnight()
        if (book.parentSession || !book.rules.window) return midnight
        if (!book.rules.open(minute)) return at
        val endMinute = book.rules.to
        val dates = listOf(local.toLocalDate(), local.toLocalDate().plusDays(1))
        val ends = dates.flatMap { date -> occurrences(date, endMinute) }.filter { it > at }
        val transition = zone.rules.nextTransition(local.toInstant())
        val jump =
            transition?.instant?.toEpochMilli()?.takeIf {
                val after = transition.dateTimeAfter.toLocalTime()
                !book.rules.open(after.hour * 60 + after.minute)
            } ?: Long.MAX_VALUE
        return minOf(midnight, ends.minOrNull() ?: midnight, jump)
    }

    fun midnight(): Long =
        local.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun occurrences(date: LocalDate, minute: Int): List<Long> {
        val time = date.atTime(LocalTime.of(minute / 60, minute % 60))
        val offsets = zone.rules.getValidOffsets(time)
        return if (offsets.isEmpty()) listOf(time.atZone(zone).toInstant().toEpochMilli())
        else offsets.map { time.toInstant(it).toEpochMilli() }
    }

    val room: Long
        get() = minOf(dailyLeft, (boundary() - at).coerceAtLeast(0))

    val segment: Long
        get() =
            when (gate) {
                Gate.READY ->
                    minOf(room, if (book.reserve > 0) book.reserve else book.rules.session * MINUTE)
                Gate.RUNNING -> minOf(room, book.run!!.end - at)
                Gate.PAUSED -> minOf(room, book.paused!!.remaining)
                Gate.REST -> book.restUntil - at
                else -> 0L
            }

    val rewardApp: String?
        get() =
            book.sessionApp?.takeIf {
                gate == Gate.READY &&
                    book.receipt?.awarded?.let { it > 0 } == true &&
                    book.reserve > 0 &&
                    book.reserveUntil > at &&
                    segment > 0
            }

    val canChallenge: Boolean
        get() =
            gate == Gate.REST &&
                book.rules.quiz.enabled &&
                book.awards < book.rules.quiz.perDay &&
                !book.attempted &&
                room > 0
}

const val MAX_DAILY_MINUTES = 720
const val MAX_CREDIT_MINUTES = 24 * 60

object Policy {
    internal fun clockAnchor(book: Book, m: Moment): Anchor =
        book.anchor?.advance(m, book.restUntil, book.run != null)
            ?: Anchor(m.networkWall ?: m.wall, m.elapsed, m.boot, m.zone, m.wall, m.wallRevision)

    fun read(book: Book, m: Moment): Reading {
        val anchor = clockAnchor(book, m)
        return Reading(book, anchor.wall, anchor.zone ?: m.zone)
    }

    fun settle(original: Book, m: Moment): Book {
        var b = original
        val r = read(b, m)
        val t = r.at
        val run = b.run
        if (run != null) {
            // Recheck the window when a parent tightens the rule or a new boot changes the local zone.
            val end = minOf(run.end, r.boundary(), t + r.dailyLeft)
            if (t >= end || r.day > b.day) {
                val stopped = minOf(t, end).coerceAtLeast(run.start)
                val breakDay =
                    Instant.ofEpochMilli(stopped).atZone(r.zone).toLocalDate().toEpochDay()
                val bonus = if (breakDay == b.day) b.nextRestExtraMinutes else 0
                b =
                    b.copy(
                        used = b.used + stopped - run.start,
                        run = null,
                        restUntil = stopped + (b.rules.rest.toLong() + bonus) * MINUTE,
                        nextRestExtraMinutes = 0,
                        parentSession = false,
                        attempted = false,
                        challenge = null,
                    )
            } else if (end != run.end) b = b.copy(run = run.copy(end = end))
        }
        if (r.day > b.day) {
            b =
                b.copy(
                    day = r.day,
                    used = 0,
                    paused = null,
                    reserve = 0,
                    reserveUntil = 0,
                    awards = 0,
                    todayExtraMinutes = 0,
                    parentSession = false,
                    sessionApp = null,
                    nextRestExtraMinutes = 0,
                    attempted = b.restUntil > t && b.attempted,
                    challenge = null,
                    receipt = null,
                )
        }
        if (b.restUntil in 1..t) b = b.copy(restUntil = 0, attempted = false, challenge = null)
        // A failed result belongs only to its break. A positive receipt instead follows reserve.
        if (b.restUntil == 0L && b.receipt?.awarded == 0L) b = b.copy(receipt = null)
        val paused = b.paused
        if (
            paused != null && (paused.until <= t || (!b.parentSession && !b.rules.open(r.minute)))
        ) {
            b = b.copy(paused = null)
        }
        if (
            b.reserve > 0 && (b.reserveUntil <= t || (!b.parentSession && !b.rules.open(r.minute)))
        ) {
            b = b.copy(reserve = 0, reserveUntil = 0, receipt = null)
        }
        if (b.parentSession && b.run == null && b.paused == null && b.reserve == 0L)
            b = b.copy(parentSession = false)
        if (b.challenge != null && read(b, m).gate != Gate.REST) b = b.copy(challenge = null)
        if (
            b.sessionApp != null &&
                b.run == null &&
                b.restUntil == 0L &&
                (b.receipt?.awarded ?: 0L) <= 0L
        )
            b = b.copy(sessionApp = null)
        return b
    }

    fun resumeReward(r: Reading, receiptId: Long, app: String): Book =
        if (r.book.receipt?.id == receiptId && r.rewardApp == app) launch(r, app) else r.book

    fun launch(r: Reading, app: String? = null): Book {
        if (r.gate != Gate.READY && r.gate != Gate.PAUSED) return r.book
        val remaining = r.segment
        if (remaining <= 0) return r.book
        return r.book.copy(
            run = Run(r.at, r.at + remaining, r.book.paused?.used ?: 0),
            paused = null,
            reserve = 0,
            reserveUntil = 0,
            receipt = null,
            sessionApp = app,
        )
    }

    fun pause(r: Reading): Book {
        val run = r.book.run ?: return r.book
        val elapsed = (r.at - run.start).coerceIn(0L, run.end - run.start)
        val remaining = r.segment
        if (remaining <= 0) return r.book
        return r.book.copy(
            used = r.book.used + elapsed,
            run = null,
            paused = PausedRun(remaining, run.earlierUse + elapsed, r.boundary()),
            sessionApp = null,
        )
    }

    private fun extraForBalance(r: Reading, baseMinutes: Int, remaining: Long): Int {
        val needed = (r.used + remaining - baseMinutes * MINUTE).coerceAtLeast(0L)
        return maxOf(r.book.todayExtraMinutes, Math.toIntExact((needed + MINUTE - 1) / MINUTE))
    }

    fun credit(r: Reading, kind: TimeCredit, minutes: Int): Book {
        require(minutes in 1..MAX_CREDIT_MINUTES)
        val b = r.book
        val duration = minutes * MINUTE
        return when (kind) {
            TimeCredit.DAY ->
                b.copy(
                    todayExtraMinutes = extraForBalance(r, b.rules.daily, r.dailyLeft + duration)
                )
            TimeCredit.REST ->
                if (b.restUntil > r.at) b.copy(restUntil = Math.addExact(b.restUntil, duration))
                else b.copy(nextRestExtraMinutes = Math.addExact(b.nextRestExtraMinutes, minutes))
            TimeCredit.SESSION -> {
                val available =
                    if (r.gate == Gate.READY || r.gate == Gate.PAUSED || r.gate == Gate.RUNNING)
                        r.segment
                    else 0
                val balance = available + duration
                val until = r.midnight()
                val allowed =
                    b.copy(
                        parentSession = true,
                        restUntil = 0,
                        attempted = false,
                        receipt = null,
                        challenge = null,
                        todayExtraMinutes = extraForBalance(r, b.rules.daily, balance),
                    )
                when {
                    b.run != null ->
                        allowed.copy(run = b.run.copy(end = minOf(r.at + balance, until)))
                    b.paused != null ->
                        allowed.copy(paused = b.paused.copy(remaining = balance, until = until))
                    else -> allowed.copy(reserve = balance, reserveUntil = until)
                }
            }
        }
    }

    fun revise(r: Reading, new: Rules): Book {
        val old = r.book.rules
        var b = r.book.copy(rules = new)
        if (b.parentSession && new.daily < old.daily)
            b = b.copy(todayExtraMinutes = extraForBalance(r, new.daily, r.segment))
        if (!b.parentSession && b.run != null && new.session < old.session) {
            val run = b.run!!
            // Previously consumed time remains charged when the new limit is already exceeded.
            b =
                b.copy(
                    run =
                        run.copy(
                            end =
                                minOf(
                                    run.end,
                                    maxOf(r.at, run.start + new.session * MINUTE - run.earlierUse),
                                )
                        )
                )
        }
        if (b.restUntil > 0 && old.rest != new.rest)
            b = b.copy(restUntil = b.restUntil + (new.rest - old.rest) * MINUTE)
        if (!new.quiz.enabled || b.awards >= new.quiz.perDay) b = b.copy(challenge = null)
        val updated = Reading(b, r.at, r.zone)
        val paused = b.paused
        if (!b.parentSession && paused != null && new.open(updated.minute)) {
            val segmentLimit =
                if (new.session < old.session) new.session * MINUTE - paused.used
                else paused.remaining
            val remaining = minOf(paused.remaining, segmentLimit, updated.dailyLeft)
            b =
                if (remaining > 0) {
                    b.copy(
                        paused =
                            paused.copy(
                                remaining = remaining,
                                until = minOf(paused.until, updated.boundary()),
                            )
                    )
                } else {
                    b.copy(
                        paused = null,
                        restUntil = r.at + (new.rest.toLong() + b.nextRestExtraMinutes) * MINUTE,
                        nextRestExtraMinutes = 0,
                        parentSession = false,
                        attempted = false,
                    )
                }
        }
        if (b.reserve > 0 && !b.parentSession) {
            val credit = minOf(b.reserve, updated.room)
            val receipt = b.receipt?.let { if (credit > 0) it.copy(awarded = credit) else null }
            b =
                b.copy(
                    reserve = credit,
                    reserveUntil = minOf(b.reserveUntil, updated.boundary()),
                    receipt = receipt,
                )
        }
        return b
    }

    fun startQuiz(r: Reading, seed: Long): Book {
        if (!r.canChallenge) return r.book
        val id = r.book.serial + 1
        return r.book.copy(
            serial = id,
            attempted = true,
            receipt = null,
            challenge = Challenge(id, seed, r.book.rules.quiz),
        )
    }

    fun answer(r: Reading, id: Long, index: Int, option: Int): Book {
        val q = r.book.challenge ?: return r.book
        if (
            r.gate != Gate.REST ||
                q.id != id ||
                q.index != index ||
                q.selected >= 0 ||
                option !in 0..2
        )
            return r.book
        val correct = Questions.at(q).correctIndex == option
        return r.book.copy(
            challenge = q.copy(selected = option, score = q.score + if (correct) 1 else 0)
        )
    }

    fun advance(r: Reading, id: Long, index: Int): Book {
        val b = r.book
        val q = b.challenge ?: return b
        if (r.gate != Gate.REST || q.id != id || q.index != index || q.selected < 0) return b
        if (index + 1 < q.settings.count)
            return b.copy(challenge = q.copy(index = index + 1, selected = -1))
        val reward =
            if (
                q.score >= q.settings.target &&
                    b.rules.quiz.enabled &&
                    b.awards < b.rules.quiz.perDay
            )
                minOf(r.room, q.settings.bonus * MINUTE)
            else 0L
        val result = Receipt(id, q.score, q.settings.count, q.settings.target, reward)
        return if (reward > 0)
            b.copy(
                challenge = null,
                receipt = result,
                awards = b.awards + 1,
                reserve = reward,
                reserveUntil = r.boundary(),
                restUntil = 0,
            )
        else b.copy(challenge = null, receipt = result)
    }
}
