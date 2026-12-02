package studio.halohome.halokids.core

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ClockAuditTest {
    private val zone = ZoneId.of("UTC")

    private fun instant(value: String) = Instant.parse(value).toEpochMilli()

    private class FileMemory(book: Book) : Record {
        private var raw = BookCodec.encode(book)
        override fun load() = raw
        override fun save(bytes: ByteArray) {
            raw = bytes.copyOf()
        }
    }

    private fun eveningRecord(whenAt: Long): FileMemory {
        val day = Instant.ofEpochMilli(whenAt).atZone(zone).toLocalDate().toEpochDay()
        return FileMemory(
            Book(day = day, used = 6 * MINUTE, restUntil = whenAt + 10 * MINUTE,
                awards = 1, todayExtraMinutes = 11, nextRestExtraMinutes = 3,
                anchor = Anchor(whenAt, 90_000, 17, zone))
        )
    }

    @Test
    fun recordedClockEditAndRebootKeepRestAndAllDayState() {
        val evening = instant("2026-11-25T22:00:00Z")
        val tomorrow = instant("2026-11-26T07:00:00Z")
        val record = eveningRecord(evening)
        var now = Moment(tomorrow, 1000, 18, zone, wallRevision = 1)
        fun launch() = Ledger(Clock { now }, record).transact()
        val original = launch()
        assertEquals(Gate.REST, original.gate)
        assertEquals(10 * MINUTE - 1000, original.segment)
        assertEquals(6 * MINUTE, original.used)
        assertEquals(1, original.book.awards)
        assertEquals(11, original.book.todayExtraMinutes)
        assertEquals(3, original.book.nextRestExtraMinutes)
        assertTrue(original.book.anchor!!.disputed)

        // Repeating a restart with an unchanged fake wall reading can't clear the dispute.
        now = now.copy(boot = 19, elapsed = 1000L)
        val again = launch()
        assertEquals(original.day, again.day)
        assertEquals(Gate.REST, again.gate)
        assertEquals(1, again.book.awards)

        now = now.copy(wall = evening + 10 * MINUTE, elapsed = 10 * MINUTE, wallRevision = 2)
        assertEquals(Gate.READY, launch().gate)
        assertEquals(original.day, launch().day)
    }

    @Test
    fun unobservedMultiDayJumpAndSmallMidnightJumpKeepOriginalDay() {
        val evening = instant("2026-11-25T23:50:00Z")
        for (wall in listOf(evening + 20 * MINUTE, evening + 3 * 24 * 60 * MINUTE)) {
            val file = eveningRecord(evening)
            val read = Ledger(Clock { Moment(wall, 2_000, 18, zone) }, file).transact()
            assertEquals(Gate.REST, read.gate)
            assertEquals(1, read.book.awards)
            assertEquals(11, read.book.todayExtraMinutes)
        }
    }

    @Test
    fun ordinaryOfflineOvernightRenewsAllowanceOnce() {
        val evening = instant("2026-11-25T22:00:00Z")
        val morning = instant("2026-11-26T07:00:00Z")
        val record = eveningRecord(evening)
        val clock = Clock { Moment(morning, 45_000, 18, zone) }
        val read = Ledger(clock, record).transact()
        assertEquals(morning, read.at)
        assertEquals(Gate.READY, read.gate)
        assertEquals(90 * MINUTE, read.dailyLeft)
        assertEquals(0, read.book.awards)
        assertEquals(0, read.book.todayExtraMinutes)
        assertEquals(0, read.book.nextRestExtraMinutes)
        Ledger(clock, record).transact { Policy.credit(it, TimeCredit.DAY, 7) }
        assertEquals(7, Ledger(clock, record).transact().book.todayExtraMinutes)
    }

    @Test
    fun independentlyReportedTimeOverridesFakeWallButChangingZoneDoesNotMintADay() {
        val evening = instant("2026-11-25T23:30:00Z")
        val later = evening + MINUTE
        val reading = Ledger(Clock {
            Moment(evening + 24 * 60 * MINUTE, 30_000, 18, ZoneId.of("Pacific/Auckland"),
                networkWall = later, wallRevision = 1)
        }, eveningRecord(evening)).transact()
        assertEquals(later, reading.at)
        assertEquals(zone, reading.zone)
        assertEquals(1, reading.book.awards)
        assertEquals(Gate.REST, reading.gate)
    }

    @Test
    fun sameDayUnverifiedRebootDoesNotImmediatelySkipPendingRest() {
        val evening = instant("2026-11-25T12:00:00Z")
        val reading = Ledger(Clock { Moment(evening + 14 * MINUTE, 2000, 18, zone) },
            eveningRecord(evening)).transact()
        assertEquals(10 * MINUTE - 2000, reading.segment)
        assertEquals(Gate.REST, reading.gate)
    }

    @Test
    fun progressIsFiniteForZeroAndCreditsHaveAPerActionLimit() {
        assertEquals(.5f, minuteProgress(MINUTE / 2, 0), .001f)
        assertEquals(.5f, minuteProgress(MINUTE / 2, -1), .001f)
        assertEquals(.25f, minuteProgress(MINUTE, 4), .001f)
        val reading = Policy.read(Book(), Moment(instant("2026-11-25T10:00:00Z"), 1000, 17, zone))
        for (kind in TimeCredit.entries) {
            Policy.credit(reading, kind, MAX_CREDIT_MINUTES)
            assertThrows(IllegalArgumentException::class.java) {
                Policy.credit(reading, kind, MAX_CREDIT_MINUTES + 1)
            }
        }
    }
}
