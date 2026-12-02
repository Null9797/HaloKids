package studio.halohome.halokids.core

import java.nio.ByteBuffer
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import org.junit.Assert.*
import org.junit.Test

class GuardianAndCreditTest {
    private val utc = ZoneId.of("UTC")
    private val moment =
        Moment(Instant.parse("2026-03-20T10:00:00Z").toEpochMilli(), 50_000, 6, utc)

    @Test
    fun cooldownEscalatesAndCaps() {
        assertEquals(0L, RetryWindow.delay(4))
        assertEquals(30_000L, RetryWindow.delay(5))
        assertEquals(60_000L, RetryWindow.delay(6))
        assertEquals(900_000L, RetryWindow.delay(14))
    }

    @Test
    fun cooldownUsesElapsedTimeThenRestoresAcrossBoot() {
        val wall = moment.wall
        val end = moment.elapsed + 30_000
        assertEquals(
            20_000,
            RetryWindow.remaining(
                moment.copy(wall = wall - 86_400_000, elapsed = 60_000),
                6,
                end,
                30_000,
            ),
        )
        assertEquals(
            28_000,
            RetryWindow.remaining(
                moment.copy(wall = wall + 20_000, boot = 7, elapsed = 2000),
                6,
                end,
                30_000,
            ),
        )
        assertEquals(
            0L,
            RetryWindow.remaining(
                moment.copy(wall = wall + 40_000, boot = 7),
                6,
                end,
                30_000,
            ),
        )
    }

    @Test
    fun tighteningPolicyUpdatesAnAlreadyDisplayedReceipt() {
        val day = Policy.read(Book(), moment).day
        val b =
            Book(
                day = day,
                used = MINUTE,
                reserve = 5 * MINUTE,
                reserveUntil = moment.wall + 20 * MINUTE,
                awards = 1,
                receipt = Receipt(1, 1, 1, 1, 5 * MINUTE),
            )
        val less = Policy.revise(Policy.read(b, moment), b.rules.copy(daily = 3))
        assertEquals(2 * MINUTE, less.reserve)
        assertEquals(2 * MINUTE, less.receipt!!.awarded)
        val none = Policy.revise(Policy.read(less, moment), b.rules.copy(daily = 1))
        assertEquals(0L, none.reserve)
        assertNull(none.receipt)
        assertEquals(1, none.awards)
    }

    @Test
    fun todaysCreditPersistsAndExpiresAtLocalMidnight() {
        val zone = ZoneId.of("Asia/Shanghai")
        val evening =
            moment.copy(wall = Instant.parse("2026-03-20T15:55:00Z").toEpochMilli(), zone = zone)
        var saved = BookCodec.encode(Policy.settle(Book(rules = Rules(daily = 25)), evening))
        var now = evening
        val record =
            object : Record {
                override fun load() = saved

                override fun save(bytes: ByteArray) {
                    saved = bytes
                }
            }
        val clock = Clock { now }
        val granted = Ledger(clock, record).transact { Policy.credit(it, TimeCredit.DAY, 10) }
        assertEquals(10, granted.book.todayExtraMinutes)
        assertEquals(35 * MINUTE, Ledger(clock, record).transact().dailyLeft)

        now = evening.copy(wall = evening.wall + 5 * MINUTE, elapsed = evening.elapsed + 5 * MINUTE)
        val morning = Ledger(clock, record).transact()
        assertEquals(0, morning.book.todayExtraMinutes)
        assertEquals(25 * MINUTE, morning.dailyLeft)
        assertEquals(25, morning.book.rules.daily)
    }

    @Test
    fun dailyCreditDoesNotSkipRestOrOpenAClosedWindow() {
        val day = Policy.read(Book(), moment).day
        val base =
            Book(
                rules = Rules(session = 3, daily = 8),
                day = day,
                used = 8 * MINUTE,
                restUntil = moment.wall + 2 * MINUTE,
            )
        val before = Policy.read(base, moment)
        assertEquals(Gate.DAILY, before.gate)
        val added = Policy.credit(before, TimeCredit.DAY, 15)
        assertEquals(base.restUntil, added.restUntil)
        assertEquals(Gate.REST, Policy.read(added, moment).gate)
        val time = moment.copy(wall = base.restUntil)
        assertEquals(3 * MINUTE, Policy.read(Policy.settle(added, time), time).segment)
        val closed = base.copy(rules = base.rules.copy(window = true, from = 800, to = 950))
        val outside =
            Policy.read(Policy.credit(Policy.read(closed, moment), TimeCredit.DAY, 5), moment)
        assertEquals(Gate.CLOSED, outside.gate)
        assertEquals(13L, outside.dailyLimitMinutes)
    }

    @Test
    fun oldLedgersKeepTheirRulesAndParentCreditsCanExceedDailyPreset() {
        val day = Policy.read(Book(), moment).day
        val old =
            Book(
                rules = Rules(daily = MAX_DAILY_MINUTES - 2),
                day = day,
                used = MINUTE,
                paused = PausedRun(MINUTE, MINUTE, moment.wall + 30 * MINUTE),
            )
        val encoded = BookCodec.encode(old)
        val v6 = encoded.copyOf(encoded.size - 2)
        ByteBuffer.wrap(v6).putInt(6)
        assertEquals(old, BookCodec.decode(v6))
        val v5 = v6.copyOf(v6.size - 1)
        ByteBuffer.wrap(v5).putInt(5)
        assertEquals(old, BookCodec.decode(v5))
        val v4 =
            BookCodec.encode(old.copy(todayExtraMinutes = 2)).copyOf(v6.size - 1 - Int.SIZE_BYTES)
        ByteBuffer.wrap(v4).putInt(4)
        assertEquals(old.copy(todayExtraMinutes = 2), BookCodec.decode(v4))
        val v3 = v6.copyOf(v6.size - 1 - 2 * Int.SIZE_BYTES)
        ByteBuffer.wrap(v3).putInt(3)
        assertEquals(old, BookCodec.decode(v3))
        val granted = Policy.credit(Policy.read(BookCodec.decode(v3), moment), TimeCredit.DAY, 30)
        assertEquals(30, granted.todayExtraMinutes)
        assertEquals(old.paused, granted.paused)
        assertEquals(MAX_DAILY_MINUTES + 28L, Policy.read(granted, moment).dailyLimitMinutes)
        assertEquals(
            935,
            Policy.credit(Policy.read(granted, moment), TimeCredit.DAY, 905).todayExtraMinutes,
        )
    }

    @Test
    fun nextBreakCreditSurvivesRestartAndAppliesExactlyOnce() {
        val base = Policy.settle(Book(rules = Rules(session = 1, rest = 4)), moment)
        val saved =
            BookCodec.decode(
                BookCodec.encode(Policy.credit(Policy.read(base, moment), TimeCredit.REST, 5))
            )
        assertEquals(base.rules, saved.rules)
        val run = Policy.launch(Policy.read(saved, moment))
        val due = moment.copy(wall = moment.wall + MINUTE)
        val ended = Policy.settle(run, due)
        assertEquals(due.wall + 9 * MINUTE, ended.restUntil)
        assertEquals(0, ended.nextRestExtraMinutes)
        val current = Policy.read(ended, due)
        assertEquals(10 * MINUTE, Policy.credit(current, TimeCredit.SESSION, 10).reserve)
        val longer = Policy.credit(current, TimeCredit.REST, 5)
        assertEquals(ended.restUntil + 5 * MINUTE, longer.restUntil)
        assertEquals(0, longer.nextRestExtraMinutes)
        assertEquals(
            0,
            Policy.settle(saved, moment.copy(wall = moment.wall + 86400000)).nextRestExtraMinutes,
        )
    }

    @Test
    fun pendingRestExpiresWhenNextBreakStartsAtMidnight() {
        val evening = moment.copy(wall = Instant.parse("2026-03-20T23:59:00Z").toEpochMilli())
        val base = Policy.settle(Book(rules = Rules(session = 2, rest = 6)), evening)
        val reserved = Policy.credit(Policy.read(base, evening), TimeCredit.REST, 10)
        val run = Policy.launch(Policy.read(reserved, evening))
        val midnight = evening.copy(wall = evening.wall + MINUTE)
        val stopped = Policy.settle(run, midnight)
        assertEquals(midnight.wall + 6 * MINUTE, stopped.restUntil)
        assertEquals(0, stopped.nextRestExtraMinutes)
    }

    @Test
    fun parentSessionWorksWhenBothDailyAndWindowAreClosedAndRevertsAfterUse() {
        val rules = Rules(session = 1, daily = 4, window = true, from = 650, to = 800)
        val base = Policy.settle(Book(rules = rules), moment).copy(used = 4 * MINUTE)
        val r = Policy.read(base, moment)
        assertEquals(Gate.CLOSED, r.gate)
        val granted = BookCodec.decode(BookCodec.encode(Policy.credit(r, TimeCredit.SESSION, 47)))
        assertEquals(47 * MINUTE, Policy.read(granted, moment).segment)
        assertEquals(47, granted.todayExtraMinutes)
        val run = Policy.launch(Policy.read(granted, moment))
        val pause = moment.copy(wall = moment.wall + 3 * MINUTE)
        val paused = Policy.pause(Policy.read(run, pause))
        val resumeAt = moment.copy(wall = pause.wall + MINUTE)
        val resume =
            Policy.launch(Policy.read(BookCodec.decode(BookCodec.encode(paused)), resumeAt))
        assertEquals(44 * MINUTE, Policy.read(resume, resumeAt).segment)
        val end = moment.copy(wall = resume.run!!.end)
        val done = Policy.settle(resume, end)
        assertFalse(done.parentSession)
        assertEquals(Gate.CLOSED, Policy.read(done, end).gate)
        assertEquals(0L, Policy.read(done, end).dailyLeft)
        assertEquals(rules, done.rules)
    }

    @Test
    fun customRestAndMidnightExpiry() {
        val evening = moment.copy(wall = Instant.parse("2026-03-20T23:55:00Z").toEpochMilli())
        val base = Policy.settle(Book(rules = Rules(rest = 119)), evening)
        val later = Policy.credit(Policy.read(base, evening), TimeCredit.REST, 183)
        assertEquals(183, later.nextRestExtraMinutes)
        val grant = Policy.credit(Policy.read(later, evening), TimeCredit.SESSION, 91)
        assertEquals(5 * MINUTE, Policy.read(grant, evening).segment)
        val morning = Policy.settle(grant, evening.copy(wall = evening.wall + 5 * MINUTE))
        assertFalse(morning.parentSession)
        assertEquals(0, morning.todayExtraMinutes)
        assertEquals(0, morning.nextRestExtraMinutes)
    }

    @Test
    fun creditsStillProvideUsableMinutesWhenPriorUseExceedsTheNewDailyLimit() {
        val base =
            Policy.settle(Book(rules = Rules(daily = 20)), moment).copy(used = 50 * MINUTE + 2000)
        val r = Policy.read(base, moment)
        val session = Policy.credit(r, TimeCredit.SESSION, 37)
        assertEquals(37 * MINUTE, Policy.read(session, moment).segment)
        val revised = Policy.revise(Policy.read(session, moment), base.rules.copy(daily = 5))
        assertEquals(37 * MINUTE, Policy.read(revised, moment).segment)
        val extraDay = Policy.read(Policy.credit(r, TimeCredit.DAY, 33), moment)
        assertTrue(extraDay.dailyLeft in 33 * MINUTE until 34 * MINUTE)
    }

    @Test
    fun successfulQuizReturnsOnlyToTheRecordedAppAndStartsTheEarnedMinutesOnce() {
        val target = "demo.video/.Home|identity"
        val rules =
            Rules(session = 1, quiz = QuizRules(enabled = true, count = 1, target = 1, bonus = 2))
        val base = Policy.read(Policy.settle(Book(rules = rules), moment), moment)
        val run = Policy.launch(base, target)
        val due = moment.copy(wall = moment.wall + MINUTE, elapsed = moment.elapsed + MINUTE)
        val settled = Policy.settle(run, due)
        assertEquals(target, settled.sessionApp)
        val inQuiz = Policy.startQuiz(Policy.read(settled, due), 42)
        val challenge = inQuiz.challenge!!
        val answered =
            Policy.answer(
                Policy.read(inQuiz, due),
                challenge.id,
                0,
                Questions.at(challenge).correctIndex,
            )
        val result =
            BookCodec.decode(
                BookCodec.encode(Policy.advance(Policy.read(answered, due), challenge.id, 0))
            )
        val ready = Policy.read(result, due)
        assertEquals(target, ready.rewardApp)
        assertEquals(result, Policy.resumeReward(ready, challenge.id, "different.app"))
        assertEquals(result, Policy.resumeReward(ready, challenge.id + 1, target))
        assertNull(Policy.read(result.copy(receipt = null), due).rewardApp)
        val returned = Policy.resumeReward(ready, challenge.id, target)
        assertEquals(2 * MINUTE, returned.run!!.end - due.wall)
        assertEquals(0L, returned.reserve)
        assertNull(returned.receipt)
        assertEquals(
            returned,
            Policy.resumeReward(Policy.read(returned, due), challenge.id, target),
        )
    }

    @Test
    fun concurrentFinalSubmissionCreditsOneAward() {
        val quiz = QuizRules(enabled = true, count = 1, target = 1)
        val q = Challenge(1, 11, quiz, index = 0, score = 1, selected = 1)
        val day = Policy.read(Book(), moment).day
        val initial =
            Book(
                rules = Rules(quiz = quiz),
                day = day,
                restUntil = moment.wall + 5 * MINUTE,
                attempted = true,
                serial = 1,
                challenge = q,
            )
        var savedBytes = BookCodec.encode(initial)
        val record =
            object : Record {
                override fun load() = savedBytes

                override fun save(bytes: ByteArray) {
                    savedBytes = bytes
                }
            }
        val ledger = Ledger(Clock { moment }, record)
        val workers = Executors.newFixedThreadPool(4)
        try {
            val start = CountDownLatch(1)
            val outcomes =
                (1..12).map {
                    workers.submit<Int> {
                        start.await()
                        ledger.transact { Policy.advance(it, 1, 0) }.book.awards
                    }
                }
            start.countDown()
            outcomes.forEach { assertEquals(1, it.get()) }
            val fresh = Ledger(Clock { moment }, record).transact().book
            assertEquals(1, fresh.awards)
            assertEquals(3 * MINUTE, fresh.reserve)
            assertNull(fresh.challenge)
        } finally {
            workers.shutdownNow()
        }
    }
}
