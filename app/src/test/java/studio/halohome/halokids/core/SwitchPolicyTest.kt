package studio.halohome.halokids.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchPolicyTest {
    private val key = "com.example.child/.Player|42|signature"
    private fun blocks(pkg: String, gate: Gate, session: String? = key) =
        SwitchPolicy.returnToShelf(true, true, false, pkg, gate, session)

    @Test fun cooldownNeverDropsADifferentRecentAppOrReplaysStaleEvents() {
        assertTrue(SwitchPolicy.acceptEvent(5100, 5080, 5000, false, false))
        assertFalse(SwitchPolicy.acceptEvent(5100, 5080, 5000, true, false))
        assertTrue(SwitchPolicy.acceptEvent(5200, 5190, 5000, true, false))
        assertFalse(SwitchPolicy.acceptEvent(5200, 5190, 5000, true, true))
        assertFalse(SwitchPolicy.acceptEvent(5200, 200, 5000, false, false))
    }

    @Test fun onlyCurrentTimedPackageCanContinue() {
        assertFalse(blocks("com.example.child", Gate.RUNNING))
        assertTrue(blocks("com.example.child.clone", Gate.RUNNING))
        assertTrue(blocks("com.example.child", Gate.RUNNING, null))
        assertTrue(blocks("com.example.child", Gate.RUNNING, "com.example.child"))
    }

    @Test fun pauseAndAllOtherGatesInvalidateRecents() {
        for (g in Gate.entries.filter { it != Gate.RUNNING })
            assertTrue(blocks("com.example.child", g))
    }

    @Test fun neitherUpgradeNorAdultUseExpandsScope() {
        assertFalse(SwitchPolicy.returnToShelf(true, false, false, "game", Gate.READY, null))
        assertFalse(SwitchPolicy.returnToShelf(false, true, false, "game", Gate.DAILY, null))
        assertFalse(SwitchPolicy.returnToShelf(true, true, true, "game", Gate.REST, key))
        assertFalse(blocks("", Gate.RUNNING))
    }

    @Test fun incompleteWindowHintsRequireIndependentForegroundConfirmation() {
        assertTrue(SwitchPolicy.needsConfirmation(null, 0))
        assertTrue(SwitchPolicy.needsConfirmation(" ", 0))
        assertTrue(SwitchPolicy.needsConfirmation("android.view.View", 0))
        assertTrue(SwitchPolicy.needsConfirmation("android.widget.FrameLayout", 0))
        assertTrue(SwitchPolicy.needsConfirmation("android.app.AlertDialog", 0))
        assertTrue(SwitchPolicy.needsConfirmation("com.game.MainActivity", 16))
        assertFalse(SwitchPolicy.needsConfirmation("com.game.MainActivity", 0))
    }

    @Test fun missingWindowEventCanBeRecoveredButOnlyForTheLastResumedWatchedApp() {
        val watched = setOf("com.example.child", "game")
        val window = RecentSwitch(100L, 200L)
        window.observe(99, "game", true)
        assertNull(window.target(watched))
        window.observe(100, "com.example.child", true)
        assertFalse(blocks(window.target(watched)!!, Gate.RUNNING))
        assertTrue(blocks(window.target(watched)!!, Gate.PAUSED))
        window.observe(140, "game", true)
        window.observe(150, "com.example.child", false)
        assertEquals("game", window.target(watched))
        assertTrue(blocks(window.target(watched)!!, Gate.RUNNING))
        window.observe(160, "game", false)
        assertNull(window.target(watched))
        window.observe(201, "game", true)
        assertNull(window.target(watched))
    }

    @Test fun aNewerSystemWindowOrReturnToHaloKidsAlwaysWinsOverAnOldSwitch() {
        val watched = setOf("game")
        for (latest in listOf("com.android.settings", "studio.halohome.halokids", "phone", null)) {
            val window = RecentSwitch(1L, 500L)
            window.observe(100, "game", true)
            window.observe(180, latest, true)
            window.observe(120, "game", true) // A delayed old event cannot steal the result.
            assertNull(window.target(watched))
        }
    }

    @Test fun disablingOrRevokingWhileACheckIsInFlightStopsTheReturn() {
        val window = RecentSwitch(0L, 200L)
        window.observe(100, "game", true)
        val pkg = window.target(setOf("game"))!!
        assertNull(window.target(emptySet()))
        assertFalse(SwitchPolicy.returnToShelf(true, false, false, pkg, Gate.PAUSED, null))
        assertFalse(SwitchPolicy.returnToShelf(false, true, false, pkg, Gate.PAUSED, null))
        assertFalse(SwitchPolicy.returnToShelf(true, true, true, pkg, Gate.PAUSED, null))
    }

    @Test fun aVisibleReturnAndPermissionBoundaryLimitRecentsLookback() {
        assertEquals(2_000L, SwitchPolicy.lookBackStart(11_000, 500, 300, -1))
        assertEquals(10_950L, SwitchPolicy.lookBackStart(11_000, 500, 300, 250))
        assertEquals(10_975L, SwitchPolicy.lookBackStart(11_000, 10_975, 300, 250))
        assertEquals(11_000L, SwitchPolicy.lookBackStart(11_000, 500, 300, 300))
    }
}
