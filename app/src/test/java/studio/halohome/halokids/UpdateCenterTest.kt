package studio.halohome.halokids

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.halohome.halokids.core.ReleaseVersion

class UpdateCenterTest {
    private val expected = ReleaseVersion(0, 11, 2)
    private val installed = ApkIdentity("studio.halohome.halokids", "0.11.1", 19, setOf("local signer"))
    private val candidate = installed.copy(versionName = "0.11.2", code = 20)

    @Test
    fun automaticChecksBackOffBrieflyAfterFailureAndDailyAfterSuccess() {
        val last = 86_400_000L
        assertTrue(withinUpdateInterval(last + 899_999, last, true))
        assertFalse(withinUpdateInterval(last + 900_000, last, true))
        assertTrue(withinUpdateInterval(last + 86_399_999, last, false))
        assertFalse(withinUpdateInterval(last + 86_400_000, last, false))
        assertFalse(withinUpdateInterval(last - 1, last, false))
        assertFalse(withinUpdateInterval(last, Long.MIN_VALUE, true))
    }

    @Test
    fun acceptsOnlyMatchingPackagePublishedVersionAndIncreasingVersionCode() {
        verifyUpdateIdentity(installed, candidate, expected)
        for (wrong in listOf(
            candidate.copy(name = "studio.halohome.other"),
            candidate.copy(versionName = "0.11.3"),
            candidate.copy(versionName = null),
            candidate.copy(code = 19),
            candidate.copy(code = 18),
            null,
        )) {
            assertThrows(UpdateProblem::class.java) {
                verifyUpdateIdentity(installed, wrong, expected)
            }
        }
    }

    @Test
    fun requiredSigningCertificateSetMustMatchExactlyAndCannotBeEmpty() {
        for (wrong in listOf(emptySet(), setOf("wrong"), setOf("local signer", "other"))) {
            assertThrows(UpdateProblem::class.java) {
                verifyUpdateIdentity(installed, candidate.copy(signers = wrong), expected)
            }
        }
        assertThrows(UpdateProblem::class.java) {
            verifyUpdateIdentity(installed.copy(signers = emptySet()),
                candidate.copy(signers = emptySet()), expected)
        }
    }
}
