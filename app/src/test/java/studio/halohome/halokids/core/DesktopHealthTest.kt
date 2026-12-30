package studio.halohome.halokids.core

import org.junit.Assert.*
import org.junit.Test

class DesktopHealthTest {
    @Test
    fun homeRoleWithoutResolvedHomeIsNotAnEffectiveGrant() {
        assertEquals(HomeChoice.INCONSISTENT, HomeChoice.resolve(true, false))
        assertEquals(HomeChoice.UNVERIFIED, HomeChoice.resolve(true, null))
        assertEquals(HomeChoice.ACTIVE, HomeChoice.resolve(true, true))
        assertEquals(HomeChoice.NOT_SET, HomeChoice.resolve(false, true))
        assertEquals(HomeChoice.NOT_SET, HomeChoice.resolve(false, false))
        assertEquals(HomeChoice.NOT_SET, HomeChoice.resolve(false, null))
    }

    @Test
    fun unavailableHomeRoleFallsBackToTheSystemResolver() {
        assertEquals(HomeChoice.ACTIVE, HomeChoice.resolve(null, true))
        assertEquals(HomeChoice.NOT_SET, HomeChoice.resolve(null, false))
        assertEquals(HomeChoice.NOT_SET, HomeChoice.resolve(null, null))
    }

    @Test
    fun unknownBootCanRestorePersistedArmingButMustHaveExplicitRecord() {
        assertFalse(DesktopHealth.armed(true, -1, null))
        assertTrue(DesktopHealth.armed(true, -1, -1))
        assertFalse(DesktopHealth.armed(false, -1, -1))
        assertFalse(DesktopHealth.armed(true, 5, 4))
        assertTrue(DesktopHealth.armed(true, 5, 5))
    }

    @Test
    fun authorizationWithoutAFreshConnectionDoesNotCompleteGuide() {
        assertFalse(DesktopHealth.ready(true, true, false))
        assertFalse(DesktopHealth.ready(true, false, true))
        assertTrue(DesktopHealth.ready(true, true, true))
        assertTrue(DesktopHealth.fresh(30_000, 15_000, true, true))
        assertFalse(DesktopHealth.fresh(30_000, 4_999, true, true))
        assertFalse(DesktopHealth.fresh(30_000, 29_999, false, true))
        assertFalse(DesktopHealth.fresh(30_000, 29_999, true, false))
        assertFalse(DesktopHealth.fresh(30_000, 31_000, true, true))
    }

    @Test
    fun delayedLauncherEventIsAcceptedWithinWindowAndRepeatedReturnIsThrottled() {
        assertTrue(DesktopHealth.shouldReturn(10_000, 7_400, 5_000))
        assertFalse(DesktopHealth.shouldReturn(10_000, 5_999, 5000))
        assertFalse(DesktopHealth.shouldReturn(10_000, 7_400, 9_200))
        assertFalse(DesktopHealth.shouldReturn(10_000, 10_001, 5_000))
    }

    @Test
    fun parentModeSuspendsButDoesNotEraseThePreviouslyArmedChildProfile() {
        val previousArm = 21
        val mode = FamilyMode()
        assertTrue(DesktopHealth.armed(true, 21, previousArm, mode.active))
        assertTrue(mode.enter(true, true, true))
        assertFalse(DesktopHealth.armed(true, 21, previousArm, mode.active))
        // A newly created process is no longer in parent mode.
        assertTrue(DesktopHealth.armed(true, 21, previousArm, FamilyMode().active))
        assertFalse(DesktopHealth.armed(false, 21, previousArm, FamilyMode().active))
        assertFalse(DesktopHealth.armed(true, 22, previousArm, FamilyMode().active))
    }
}
