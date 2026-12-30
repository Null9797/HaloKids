package studio.halohome.halokids

import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test
import studio.halohome.halokids.core.*

class CatalogLaunchTest {
    private val alias = "example.kids/example.kids.PuzzleAlias"
    private val key = "$alias|17001|signature"
    private val day = 140L
    private val at = day * 86_400_000L + 10 * MINUTE
    private val zone = ZoneOffset.UTC

    @Test fun onlyTheCurrentExportedLauncherAliasIsAccepted() {
        assertNull(CatalogLaunch.verify(key, key, alias, false))
        for (entry in listOf(null, "example.kids/example.kids.Primary", "other/example.kids.PuzzleAlias")) {
            assertEquals(LaunchIssue.ENTRY, CatalogLaunch.verify(key, key, entry, false))
        }
        for (replacement in listOf("$alias|17002|signature", "$alias|17001|different")) {
            assertEquals(LaunchIssue.ENTRY, CatalogLaunch.verify(key, replacement, alias, false))
        }
        assertEquals(LaunchIssue.BLOCKED, CatalogLaunch.verify(key, key, alias, true))
    }

    @Test fun launcherFallbackRunsOnlyAfterARejectedStart() {
        val calls = mutableListOf<String>()
        assertNull(CatalogLaunch.start({ calls.add("direct") }, { calls.add("launcher") }))
        assertEquals(listOf("direct"), calls)
        calls.clear()
        assertNull(CatalogLaunch.start({
            calls.add("direct")
            throw IllegalArgumentException("vendor resolver failed")
        }, { calls.add("launcher") }))
        assertEquals(listOf("direct", "launcher"), calls)
    }

    @Test fun systemAndTemporaryFailuresAreNotReportedAsAnUninstall() {
        assertEquals(LaunchIssue.BLOCKED,
            CatalogLaunch.start({ throw SecurityException() }, { throw SecurityException() }))
        assertEquals(LaunchIssue.FAILED,
            CatalogLaunch.start({ error("activity unavailable") }, { error("launcher unavailable") }))
    }

    @Test fun ruleFailuresDoNotReportRemovalOrTriggerRescans() {
        val issues = mapOf(
            Gate.CLOSED to LaunchIssue.CLOSED, Gate.DAILY to LaunchIssue.DAILY,
            Gate.RUNNING to LaunchIssue.ACTIVE, Gate.REST to LaunchIssue.REST,
            Gate.READY to LaunchIssue.EXPIRED, Gate.PAUSED to LaunchIssue.EXPIRED,
        )
        Gate.entries.forEach {
            val issue = CatalogLaunch.rejected(it)
            assertEquals(issues[it], issue)
            assertFalse(issue.refreshCatalog)
        }
    }

    @Test fun failedRewardReturnPreservesTheOriginalClaimAndRemainingTime() {
        val before = Book(
            day = day, used = 5 * MINUTE, sessionApp = key, awards = 1,
            receipt = Receipt(4, 3, 3, 2, MINUTE), reserve = MINUTE, reserveUntil = at + 3 * MINUTE,
        )
        val started = Policy.resumeReward(Reading(before, at, zone), 4, key)
        assertNotNull(started.run)
        assertNull(started.receipt)
        val now = Anchor(at + 10, 210, 1, zone)
        assertEquals(before.copy(anchor = now),
            CatalogLaunch.rollback(before, started, started.copy(anchor = now)))
    }

    @Test fun failedLaunchRestoresPausedSessionWithoutAffectingOtherAppsOrResets() {
        val before = Book(
            day = day, used = 2 * MINUTE, paused = PausedRun(3 * MINUTE, 2 * MINUTE, at + 4 * MINUTE),
        )
        val started = Policy.launch(Reading(before, at, zone), key)
        assertNotNull(started.run)
        assertEquals(before, CatalogLaunch.rollback(before, started, started))
        assertEquals(before.copy(todayExtraMinutes = 8),
            CatalogLaunch.rollback(before, started, started.copy(todayExtraMinutes = 8)))
        for (newer in listOf(started.copy(sessionApp = "different"), started.copy(run = null),
            started.copy(day = day + 1), started.copy(run = Run(at + 1, at + 2 * MINUTE)))) {
            assertEquals(newer, CatalogLaunch.rollback(before, started, newer))
        }
    }
}
