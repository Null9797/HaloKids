package studio.halohome.halokids.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test fun comparesReleasePartsNumerically() {
        assertTrue(version("v0.11.0") > version("0.10.12"))
        assertTrue(version("1.0.0") > version("0.99.99"))
        assertTrue(version("0.11.10") > version("0.11.9"))
        assertEquals(version("v0.11.0"), version("0.11.0"))
    }

    @Test fun rejectsTagsThatCannotSelectAStableRelease() {
        listOf("latest", "v0.11.0-rc.1", "v0.011.0", "0.11", "v0.11.0/next", "9999999.0.1")
            .forEach { assertNull(it, ReleaseVersion.parse(it)) }
    }

    @Test fun acceptsOnlyTheCurrentReleaseAssetNames() {
        val release = version("v0.11.1")
        assertEquals(0, release.assetPreference("HaloKids-0.11.1.apk"))
        assertEquals(1, release.assetPreference("HaloKids-0.11.1-release.apk"))
        assertEquals(2, release.assetPreference("HaloKids-0.11.1-debug.apk"))
        listOf("HaloKids-0.11.0.apk", "HaloKids-0.11.1.apk.zip", "../HaloKids-0.11.1.apk")
            .forEach { assertEquals(it, Int.MAX_VALUE, release.assetPreference(it)) }
    }

    @Test fun acceptsOnlyGitHubRepositoryCoordinates() {
        assertEquals("owner/halokids", ReleaseRepository.parse("Owner/HaloKids")?.path)
        assertEquals("owner/halokids", ReleaseRepository.parse("https://github.com/Owner/HaloKids.git/")?.path)
        listOf(
            "http://github.com/owner/halokids", "github.com.evil/owner/halokids",
            "https://github.com/owner/halokids/releases", "owner/..", "owner/halo?path=/", "",
        ).forEach { assertNull(it, ReleaseRepository.parse(it)) }
    }

    private fun version(value: String) = requireNotNull(ReleaseVersion.parse(value))
}
