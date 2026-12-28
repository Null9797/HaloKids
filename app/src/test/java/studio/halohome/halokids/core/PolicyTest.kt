package studio.halohome.halokids.core

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

private class Memory : Record {
    var raw: ByteArray? = null
    var fail = false

    override fun load() = raw

    override fun save(bytes: ByteArray) {
        if (fail) throw java.io.IOException("disk")
        raw = bytes.copyOf()
    }
}

private class World(start: String = "2026-11-25T10:00:00Z", var zone: ZoneId = ZoneId.of("UTC")) :
    Clock {
    var wall = Instant.parse(start).toEpochMilli()
    var elapsed = 150_000L
    var boot = 1
    val file = Memory()
    var ledger = Ledger(this, file)

    override fun now() = Moment(wall, elapsed, boot, zone)

    fun step(ms: Long) {
        wall += ms
        elapsed += ms
    }

    fun restart() {
        ledger = Ledger(this, file)
    }

    fun reboot(downtime: Long) {
        wall += downtime
        elapsed = 300L
        boot++
        restart()
    }

    fun get() = ledger.transact()

    fun rules(edit: (Rules) -> Rules) = ledger.transact { Policy.revise(it, edit(it.book.rules)) }

    fun launch() = ledger.transact(Policy::launch)

    fun rest(
        challenge: Boolean = true,
        count: Int = 1,
        reward: Int = 3,
        daily: Int = 20,
        maxAwards: Int = 2,
    ) {
        rules {
            it.copy(
                session = 1,
                rest = 5,
                daily = daily,
                quiz =
                    QuizRules(
                        enabled = challenge,
                        count = count,
                        target = count,
                        bonus = reward,
                        perDay = maxAwards,
                    ),
            )
        }
        launch()
        step(MINUTE)
        assertEquals(Gate.REST, get().gate)
    }

    fun quiz(seed: Long = 234L) = ledger.transact { Policy.startQuiz(it, seed) }.book.challenge!!

    fun answer(q: Challenge, correct: Boolean = true): Reading {
        val choice = Questions.at(q).correctIndex
        return ledger.transact {
            Policy.answer(it, q.id, q.index, if (correct) choice else (choice + 1) % 3)
        }
    }

    fun advance(q: Challenge) = ledger.transact { Policy.advance(it, q.id, q.index) }
}

class PolicyTest {
    @Test
    fun idleAndRestDoNotSpend() {
        val w = World()
        w.get()
        w.step(9 * MINUTE)
        assertEquals(0L, w.get().used)
        w.rest(false)
        w.step(6 * MINUTE)
        assertEquals(Gate.READY, w.get().gate)
        assertEquals(MINUTE, w.get().used)
    }

    @Test
    fun secondLaunchDoesNotResetDeadline() {
        val w = World()
        val end = w.launch().book.run!!.end
        w.step(5 * MINUTE)
        assertEquals(end, w.launch().book.run!!.end)
        assertEquals(15 * MINUTE, w.get().segment)
    }

    @Test
    fun successiveDesktopPausesDoNotResetOrChargeTheAllowance() {
        val w = World()
        w.rules { it.copy(session = 1) }
        w.launch()
        w.step(18_000)
        val paused = w.ledger.transact(Policy::pause)
        assertEquals(Gate.PAUSED, paused.gate)
        assertEquals(42_000L, paused.segment)
        w.step(3 * MINUTE)
        val same = w.ledger.transact(Policy::pause)
        assertEquals(paused.segment, same.segment)
        assertEquals(paused.dailyLeft, same.dailyLeft)

        assertEquals(42_000L, w.launch().segment)
        w.step(12_000)
        assertEquals(30_000L, w.ledger.transact(Policy::pause).segment)
        w.step(3 * MINUTE)
        assertEquals(30_000L, w.launch().segment)
        w.step(30_000)
        val ended = w.ledger.transact(Policy::pause)
        assertEquals(Gate.REST, ended.gate)
        assertEquals(MINUTE, ended.used)
        assertNull(ended.book.paused)
    }

    @Test
    fun pausedBalanceSurvivesProcessAndDeviceRestart() {
        val w = World()
        w.launch()
        w.step(55_000)
        val saved = w.ledger.transact(Policy::pause)
        w.step(4 * MINUTE)
        w.restart()
        assertEquals(saved.book.paused, w.get().book.paused)
        w.reboot(3 * MINUTE)
        assertEquals(saved.segment, w.get().segment)
        assertEquals(saved.dailyLeft, w.get().dailyLeft)
        assertEquals(55_000L, w.launch().book.run!!.earlierUse)
    }

    @Test
    fun pausedBalanceExpiresWhenWindowCloses() {
        val w = World("2026-11-25T10:15:00Z")
        w.rules { it.copy(window = true, from = 600, to = 630) }
        w.launch()
        w.step(4 * MINUTE)
        assertEquals(11 * MINUTE, w.ledger.transact(Policy::pause).segment)
        w.step(8 * MINUTE)
        assertEquals(3 * MINUTE, w.get().segment)
        w.step(3 * MINUTE)
        assertEquals(Gate.CLOSED, w.launch().gate)
        assertEquals(4 * MINUTE, w.get().used)
        assertNull(w.get().book.paused)
        w.step(23 * 60 * MINUTE + 30 * MINUTE)
        assertEquals(20 * MINUTE, w.launch().segment)
        assertEquals(0L, w.get().used)
    }

    @Test
    fun reducingAllowanceAccountsForTimeAlreadyUsedBeforePause() {
        val w = World()
        w.launch()
        w.step(5 * MINUTE)
        w.ledger.transact(Policy::pause)
        w.rules { it.copy(session = 7, daily = 8) }
        assertEquals(2 * MINUTE, w.get().segment)
        val extra = w.ledger.transact { Policy.credit(it, TimeCredit.SESSION, 10) }
        assertEquals(Gate.PAUSED, extra.gate)
        assertEquals(12 * MINUTE, extra.segment)
        w.launch()
        w.step(30_000)
        val reduced = w.rules { it.copy(session = 5) }
        assertEquals(Gate.RUNNING, reduced.gate)
        assertEquals(11 * MINUTE + 30_000, reduced.segment)
        assertEquals(5 * MINUTE + 30_000, reduced.used)
    }

    @Test
    fun tighteningWhilePausedDoesNotCreateNewSession() {
        val w = World()
        w.launch()
        w.step(6 * MINUTE)
        w.ledger.transact(Policy::pause)
        val reduced = w.rules { it.copy(session = 5) }
        assertEquals(Gate.REST, reduced.gate)
        assertEquals(6 * MINUTE, reduced.used)
        assertNull(reduced.book.paused)
    }

    @Test
    fun screenOffProcessDeathAndBootUseTheSameElapsedSegment() {
        val w = World()
        w.launch()
        w.step(4 * MINUTE)
        w.restart()
        assertEquals(16 * MINUTE, w.get().segment)
        w.reboot(2 * MINUTE)
        assertEquals(14 * MINUTE, w.get().segment)
        w.step(15 * MINUTE)
        assertEquals(Gate.REST, w.get().gate)
        assertEquals(9 * MINUTE, w.get().segment)
    }

    @Test
    fun unattendedLongAbsenceChargesOnlyOneSegment() {
        val w = World()
        w.launch()
        w.step(5 * 60 * MINUTE)
        assertEquals(Gate.READY, w.get().gate)
        assertEquals(20 * MINUTE, w.get().used)
    }

    @Test
    fun wallRollbackCannotStretchLiveSegment() {
        val w = World()
        w.launch()
        w.step(9 * MINUTE)
        w.wall -= 60 * MINUTE
        assertEquals(11 * MINUTE, w.get().segment)
        w.step(11 * MINUTE)
        assertEquals(Gate.REST, w.get().gate)
    }

    @Test
    fun startInclusiveEndExclusiveAndClipped() {
        val w = World("2026-11-25T07:59:59Z")
        w.rules { it.copy(from = 480, to = 485, window = true) }
        assertEquals(Gate.CLOSED, w.launch().gate)
        w.step(1000)
        assertEquals(5 * MINUTE, w.launch().segment)
        w.step(5 * MINUTE)
        assertEquals(Gate.CLOSED, w.get().gate)
    }

    @Test
    fun overnightWindowResetsAtMidnightButKeepsBreak() {
        val w = World("2026-11-25T23:58:00Z")
        w.rules { it.copy(window = true, from = 22 * 60, to = 7 * 60, rest = 5) }
        assertEquals(2 * MINUTE, w.launch().segment)
        w.step(2 * MINUTE)
        val fresh = w.get()
        assertEquals(Gate.REST, fresh.gate)
        assertEquals(0L, fresh.used)
        w.step(5 * MINUTE)
        assertEquals(Gate.READY, w.get().gate)
    }

    @Test
    fun endAtMidnightYieldsClosedDespiteReset() {
        val w = World("2026-11-25T23:59:00Z")
        w.rules { it.copy(window = true, from = 420, to = 0) }
        w.launch()
        w.step(MINUTE)
        assertEquals(Gate.CLOSED, w.get().gate)
    }

    @Test
    fun onlyTheParentCanAuthorizeMoreTimeAtTheDailyLimit() {
        val w = World()
        w.rules { it.copy(session = 10, daily = 1) }
        assertEquals(MINUTE, w.launch().segment)
        w.step(MINUTE)
        assertEquals(Gate.DAILY, w.get().gate)
        assertNull(w.ledger.transact { Policy.startQuiz(it, 1) }.book.challenge)
        assertEquals(
            Gate.READY,
            w.ledger.transact { Policy.credit(it, TimeCredit.SESSION, 5) }.gate,
        )
    }

    @Test
    fun disabledHoursWinOverDailyCap() {
        val w = World()
        w.rules { it.copy(daily = 1, window = true, from = 600, to = 601) }
        w.launch()
        w.step(MINUTE)
        assertEquals(Gate.CLOSED, w.get().gate)
    }

    @Test
    fun tighteningDoesNotRemoveAccruedUseOrExtendDeadline() {
        val w = World()
        w.launch()
        w.step(6 * MINUTE)
        val r = w.rules { it.copy(session = 2) }
        assertEquals(6 * MINUTE, r.used)
        assertEquals(Gate.REST, r.gate)
    }

    @Test
    fun tighteningDailyImmediatelyBlocks() {
        val w = World()
        w.launch()
        w.step(6 * MINUTE)
        val r = w.rules { it.copy(daily = 3) }
        assertEquals(Gate.DAILY, r.gate)
        assertEquals(6 * MINUTE, r.used)
    }

    @Test
    fun authorizedTimeCanBeExtendedDuringRestAndUse() {
        val w = World()
        w.rest(false, daily = 4)
        assertEquals(
            5 * MINUTE,
            w.ledger.transact { Policy.credit(it, TimeCredit.SESSION, 5) }.segment,
        )
        w.launch()
        w.step(MINUTE)
        assertEquals(
            14 * MINUTE,
            w.ledger.transact { Policy.credit(it, TimeCredit.SESSION, 10) }.segment,
        )
    }

    @Test
    fun naturalRestExpiryDiscardsUnfinishedChallenge() {
        val w = World()
        w.rest()
        val q = w.quiz()
        w.answer(q)
        w.step(5 * MINUTE)
        val r = w.advance(q)
        assertNull(r.book.challenge)
        assertEquals(0, r.book.awards)
        assertEquals(Gate.READY, r.gate)
    }

    @Test
    fun duplicateTapsAndStaleButtonsDoNotAdvanceOrScoreTwice() {
        val w = World()
        w.rest(count = 2)
        val q = w.quiz()
        w.answer(q)
        w.answer(q)
        assertEquals(1, w.get().book.challenge!!.score)
        w.advance(q)
        w.advance(q)
        assertEquals(1, w.get().book.challenge!!.index)
        val current = w.get().book.challenge!!
        w.answer(q)
        assertEquals(-1, w.get().book.challenge!!.selected)
        w.answer(current)
        w.advance(current)
        assertEquals(1, w.get().book.awards)
    }

    @Test
    fun midQuestionAndFeedbackRestoreAndSingleAwardSurvivesReboot() {
        val w = World()
        w.rest()
        val q = w.quiz()
        w.restart()
        assertEquals(q, w.get().book.challenge)
        w.answer(q)
        w.reboot(1000)
        assertEquals(Questions.at(q).correctIndex, w.get().book.challenge!!.selected)
        val r = w.advance(q)
        assertEquals(3 * MINUTE, r.book.receipt!!.awarded)
        w.reboot(2000)
        w.advance(q)
        assertEquals(1, w.get().book.awards)
        assertEquals(3 * MINUTE, w.get().segment)
        w.launch()
        w.restart()
        assertEquals(0L, w.get().book.reserve)
        assertNull(w.get().book.receipt)
    }

    @Test
    fun failedChallengeHasExplanationButNoSecondTryThisBreak() {
        val w = World()
        w.rest()
        val q = w.quiz()
        w.answer(q, false)
        val r = w.advance(q)
        assertEquals(0L, r.book.receipt!!.awarded)
        assertFalse(r.canChallenge)
        assertNull(w.ledger.transact { Policy.startQuiz(it, 2) }.book.challenge)
    }

    @Test
    fun failedResultExpiresWithItsBreakEvenAfterRestart() {
        val w = World()
        w.rest()
        val q = w.quiz()
        w.answer(q, false)
        val result = w.advance(q)
        w.step(result.segment - 1)
        w.restart()
        assertEquals(result.book.receipt, w.get().book.receipt)
        w.step(1)
        w.restart()
        val after = w.get()
        assertNull(after.book.receipt)
        assertEquals(Gate.READY, after.gate)
        assertEquals(0, after.book.awards)
        assertFalse(after.book.attempted)
    }

    @Test
    fun unclaimedSuccessSurvivesTheOriginalRestDeadlineOnlyOnce() {
        val w = World()
        w.rest()
        val q = w.quiz()
        w.answer(q)
        val granted = w.advance(q)
        w.step(6 * MINUTE)
        w.restart()
        assertEquals(granted.book.receipt, w.get().book.receipt)
        assertEquals(3 * MINUTE, w.get().segment)
        w.launch()
        assertNull(w.advance(q).book.receipt)
        assertEquals(1, w.get().book.awards)
    }

    @Test
    fun rewardClipsToDailyRemainder() {
        val w = World()
        w.rest(daily = 2, reward = 10)
        val q = w.quiz()
        w.answer(q)
        assertEquals(MINUTE, w.advance(q).book.receipt!!.awarded)
        w.launch()
        w.step(MINUTE)
        assertEquals(Gate.DAILY, w.get().gate)
    }

    @Test
    fun rewardClipsToWindowAndExpiresWhenUnspent() {
        val w = World()
        w.rules { it.copy(window = true, from = 600, to = 602) }
        w.rest()
        val q = w.quiz()
        w.answer(q)
        assertEquals(MINUTE, w.advance(q).book.receipt!!.awarded)
        w.step(MINUTE)
        assertEquals(Gate.CLOSED, w.get().gate)
        assertEquals(0, w.get().book.reserve)
    }

    @Test
    fun dayAwardQuotaPersistsAndRenewsOnce() {
        val w = World()
        w.rest(maxAwards = 1)
        val q = w.quiz()
        w.answer(q)
        w.advance(q)
        w.launch()
        w.step(3 * MINUTE)
        w.restart()
        assertFalse(w.get().canChallenge)
        assertEquals(1, w.get().book.awards)
        w.step(24 * 60 * MINUTE)
        assertEquals(0, w.get().book.awards)
        assertEquals(0L, w.get().used)
    }

    @Test
    fun disablingChallengeStopsIt() {
        val w = World()
        w.rest()
        val q = w.quiz()
        w.answer(q)
        w.rules { it.copy(quiz = it.quiz.copy(enabled = false)) }
        assertNull(w.get().book.challenge)
        assertEquals(0, w.advance(q).book.awards)
    }

    @Test
    fun atomicFailureDoesNotCreditUntilSuccessfulRetry() {
        val w = World()
        w.rest()
        val q = w.quiz()
        w.answer(q)
        w.file.fail = true
        try {
            w.advance(q)
            fail()
        } catch (_: java.io.IOException) {}
        w.restart()
        assertEquals(0, w.get().book.awards)
        w.file.fail = false
        assertEquals(1, w.advance(q).book.awards)
        assertEquals(1, w.advance(q).book.awards)
    }

    @Test
    fun timeZoneChangesDoNotMintQuotaWithinSameBoot() {
        val w = World("2026-11-25T23:30:00Z")
        w.rest(maxAwards = 1)
        val q = w.quiz()
        w.answer(q)
        w.advance(q)
        val before = w.get()
        w.zone = ZoneId.of("Pacific/Auckland")
        w.restart()
        assertEquals(before.book.day, w.get().book.day)
        assertEquals(before.dailyLeft, w.get().dailyLeft)
        assertEquals(1, w.get().book.awards)
        w.zone = ZoneId.of("Pacific/Honolulu")
        w.step(30 * MINUTE)
        assertEquals(java.time.LocalDate.parse("2026-11-26").toEpochDay(), w.get().book.day)
        assertEquals(0, w.get().book.awards)
    }

    @Test
    fun jumpingWallClockForwardKeepsRestAndQuotaUntilElapsedTimePasses() {
        val w = World("2026-11-25T23:50:00Z")
        w.rest()
        val before = w.get()
        w.wall += 3 * 24 * 60 * MINUTE
        w.restart()
        assertEquals(before.book.day, w.get().book.day)
        assertEquals(before.dailyLeft, w.get().dailyLeft)
        assertEquals(Gate.REST, w.get().gate)
        assertEquals(before.segment, w.get().segment)
        w.step(5 * MINUTE)
        assertEquals(Gate.READY, w.get().gate)
        assertEquals(before.book.day, w.get().book.day)
    }

    @Test
    fun remainingChallengeAcrossMidnightCanBeTriedOnlyIfUnused() {
        val unused = World("2026-11-25T23:58:00Z")
        val started = World("2026-11-25T23:58:00Z")
        unused.rest()
        started.rest()
        started.quiz()
        unused.step(MINUTE)
        started.step(MINUTE)
        assertTrue(unused.get().canChallenge)
        assertFalse(started.get().canChallenge)
        assertNull(started.get().book.challenge)
    }

    @Test
    fun springAndAutumnClockChangesRespectClosedLocalTime() {
        val spring = World("2026-03-08T06:55:00Z", ZoneId.of("America/New_York"))
        spring.rules { it.copy(window = true, from = 0, to = 150) }
        assertEquals(5 * MINUTE, spring.launch().segment)
        spring.step(5 * MINUTE)
        assertEquals(Gate.CLOSED, spring.get().gate)
        val fall = World("2026-11-01T06:25:00Z", ZoneId.of("America/New_York"))
        fall.rules { it.copy(window = true, from = 0, to = 90) }
        assertEquals(5 * MINUTE, fall.launch().segment)
    }

    @Test
    fun invalidConfigAndCorruptDataFailClosed() {
        assertThrows(IllegalArgumentException::class.java) {
            Rules(window = true, from = 0, to = 0)
        }
        assertThrows(IllegalArgumentException::class.java) { QuizRules(count = 1, target = 2) }
        val w = World()
        w.file.raw = byteArrayOf(0, 0, 0, 10)
        assertThrows(IllegalArgumentException::class.java) { w.restart() }
    }

    @Test
    fun legacyToddlerSaveUsesTheFirstSupportedBandForEverySubject() {
        for (subject in Subject.entries) for (seed in 1L..12) for (index in 0..2) {
            val quiz = QuizRules(band = Band.TODDLER, subject = subject)
            val old = Challenge(1L, seed, quiz, index = index, questionVersion = 1)
            assertEquals(Questions.at(old.copy(settings = quiz.copy(band = Band.LITTLE))), Questions.at(old))
        }
    }

    @Test
    fun legacyQuestionsAreDeterministicBoundedAndIndependentlySolvable() {
        // Version-one challenges must still generate the same saved question and grading rule.
        val bands = listOf(Band.LITTLE, Band.MIDDLE, Band.BIG)
        val subjects = listOf(Subject.NUMBER, Subject.PATTERN, Subject.MIXED)
        for (band in bands) for (sub in subjects) for (seed in 1L..120) for (index in 0..2) {
            val q =
                Challenge(
                    1,
                    seed,
                    QuizRules(band = band, subject = sub),
                    index = index,
                    questionVersion = 1,
                )
            val a = Questions.at(q)
            assertEquals(a, Questions.at(q))
            assertEquals(3, a.options.distinct().size)
            assertTrue(a.options.all { it >= 0 })
            val nums = Regex("[0-9]+").findAll(a.prompt).map { it.value.toInt() }.toList()
            val expected =
                when {
                    a.prompt.contains("，") -> nums[2] + nums[2] - nums[1]
                    a.prompt.contains("+") -> nums[0] + nums[1]
                    a.prompt.contains("−") -> nums[0] - nums[1]
                    else -> nums[0] * nums[1]
                }
            assertEquals(expected, a.answer)
            assertTrue(a.explanation.contains(a.answer.toString()))
            if (band == Band.LITTLE && !a.prompt.contains("，")) assertTrue(a.answer in 0..10)
        }
    }
}
