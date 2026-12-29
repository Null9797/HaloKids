package studio.halohome.halokids.core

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
}
