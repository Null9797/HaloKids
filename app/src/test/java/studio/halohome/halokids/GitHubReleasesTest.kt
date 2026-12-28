package studio.halohome.halokids

import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.halohome.halokids.core.ReleaseRepository
import studio.halohome.halokids.core.ReleaseVersion

class GitHubReleasesTest {
    @get:Rule val files = TemporaryFolder()
    private val repository = requireNotNull(ReleaseRepository.parse("owner/halokids"))
    private val current = ReleaseVersion(0, 11, 1)
    private val data = "update-test-contents".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(data).toHex()
    private val offer = PublishedUpdate(repository, "v0.11.2", "HaloKids-0.11.2.apk", data.size.toLong(), digest, "")

    private class Reply(
        url: URL,
        private val status: Int = 200,
        private val content: ByteArray = byteArrayOf(),
        private val redirect: String? = null,
    ) : HttpURLConnection(url) {
        var closed = false
        override fun connect() = Unit
        override fun usingProxy() = false
        override fun disconnect() { closed = true }
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?) = if (name == "Location") redirect else null
        override fun getContentLengthLong() = content.size.toLong()
        override fun getInputStream() = ByteArrayInputStream(content)
    }

    @Test
    fun stableReleaseSelectsPreferredUploadedApkAndParsesDigestAndNotes() {
        val body = """
            {"tag_name":"v0.11.2","body":"测试备注","assets":[
              {"name":"HaloKids-0.11.2-debug.apk","size":17,"state":"uploaded"},
              {"name":"HaloKids-0.11.2.apk","size":22,"state":"uploaded","digest":"sha256:$digest"},
              {"name":"HaloKids-0.11.2.apk","size":10,"state":"new"}]}
        """.trimIndent()
        lateinit var reply: Reply
        val client = GitHubReleases { url ->
            assertEquals("https", url.protocol)
            assertEquals("api.github.com", url.host)
            Reply(url, content = body.toByteArray()).also { reply = it }
        }
        val parsed = requireNotNull(client.latest(repository, current))
        assertEquals(ReleaseVersion(0, 11, 2), parsed.version)
        assertEquals(offer.name, parsed.name)
        assertEquals(digest, parsed.digest)
        assertEquals("测试备注", parsed.notes)
        assertFalse(reply.instanceFollowRedirects)
        assertTrue(reply.closed)
        assertNull(client.latest(repository, parsed.version))
    }

    @Test
    fun ignoresDraftAndPrereleaseAndRejectsUnknownDigestFormat() {
        for (flag in listOf("draft", "prerelease")) {
            val client = GitHubReleases {
                Reply(it, content = """{"tag_name":"v0.11.2","$flag":true}""".toByteArray())
            }
            assertNull(client.latest(repository, current))
        }
        val json = """{"tag_name":"v0.11.2","assets":[
            {"name":"HaloKids-0.11.2.apk","size":12,"state":"uploaded","digest":"sha1:invalid"}]}"""
        val rejected = GitHubReleases { Reply(it, content = json.toByteArray()) }
        assertThrows(UpdateProblem::class.java) { rejected.latest(repository, current) }
    }

    @Test
    fun malformedSha256IsNotTreatedAsMissing() {
        for (bad in listOf("sha256:", "sha256:  ", "sha256:ffff", "sha256:" + "g".repeat(64), "")) {
            val json = """{"tag_name":"v0.11.2","assets":[
                {"name":"HaloKids-0.11.2.apk","size":12,"state":"uploaded","digest":"$bad"}]}"""
            val rejected = GitHubReleases { Reply(it, content = json.toByteArray()) }
            assertThrows(UpdateProblem::class.java) { rejected.latest(repository, current) }
        }
    }

    @Test
    fun checksEachRedirectBeforeOpeningTheNextSocket() {
        for (untrusted in listOf(
            "https://example.invalid/file.apk",
            "http://objects.githubusercontent.com/file.apk",
            "https://user@objects.githubusercontent.com/file.apk",
            "https://objects.githubusercontent.com:8443/file.apk",
        )) {
            val visited = mutableListOf<Reply>()
            val client = GitHubReleases { url ->
                val target = if (visited.isEmpty()) "https://release-assets.githubusercontent.com/file.apk"
                    else untrusted
                Reply(url, 302, redirect = target).also { visited += it }
            }
            assertThrows(UpdateProblem::class.java) { client.fetch(offer, files.newFile()) }
            assertEquals(2, visited.size)
            assertTrue(visited.all { it.closed && !it.instanceFollowRedirects })
        }
    }

    @Test
    fun downloadsOlderReleaseWithoutOptionalPublishedDigestDuringTransition() {
        val body = """{"tag_name":"v0.11.2","assets":[
            {"name":"HaloKids-0.11.2.apk","size":${data.size},"state":"uploaded"}]}"""
        val client = GitHubReleases { url ->
            Reply(url, content = if (url.host == "api.github.com") body.toByteArray() else data)
        }
        val release = requireNotNull(client.latest(repository, current))
        assertNull(release.digest)
        val file = files.newFile()
        client.fetch(release, file)
        assertArrayEquals(data, file.readBytes())
    }

    @Test
    fun validRedirectDownloadVerifiesBytesAndRejectsIncorrectDigestOrLoop() {
        val file = files.newFile()
        val client = GitHubReleases { url ->
            if (url.host == "github.com") Reply(url, 302, redirect = "https://objects.githubusercontent.com/file.apk")
            else Reply(url, content = data)
        }
        client.fetch(offer, file)
        assertArrayEquals(data, file.readBytes())
        assertThrows(UpdateProblem::class.java) { client.fetch(offer.copy(digest = "0".repeat(64)), file) }
        var hops = 0
        val looping = GitHubReleases { url -> hops++; Reply(url, 302, redirect = url.toString()) }
        assertThrows(UpdateProblem::class.java) { looping.fetch(offer, file) }
        assertEquals(6, hops)
    }
}
