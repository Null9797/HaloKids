package studio.halohome.halokids

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject
import studio.halohome.halokids.core.ReleaseRepository
import studio.halohome.halokids.core.ReleaseVersion
import studio.halohome.halokids.core.UPDATE_MAX_BYTES

internal data class PublishedUpdate(
    val repository: ReleaseRepository,
    val tag: String,
    val name: String,
    val size: Long,
    val digest: String?,
    val notes: String,
) {
    val version: ReleaseVersion = requireNotNull(ReleaseVersion.parse(tag))
    val releaseKey get() = repository.path + ":" + version
    val assetKey get() = releaseKey + ":" + name + ":" + size + ":" + (digest ?: "")
    val url get() = "https://github.com/" + repository.path + "/releases/download/" + tag + "/" + name

    fun json() = JSONObject()
        .put("tag", tag)
        .put("name", name)
        .put("size", size)
        .put("digest", digest ?: "")
        .put("notes", notes)
        .toString()

    companion object {
        private val sha256 = Regex("[0-9a-f]{64}")

        fun parse(repository: ReleaseRepository, data: JSONObject): PublishedUpdate? {
            val tag = data.optString("tag").trim()
            val version = ReleaseVersion.parse(tag) ?: return null
            val name = data.optString("name")
            val size = data.optLong("size")
            if (version.assetPreference(name) == Int.MAX_VALUE || size !in 1..UPDATE_MAX_BYTES)
                return null
            val digest = data.optString("digest").lowercase().takeIf { it.isNotBlank() }
            if (digest != null && !sha256.matches(digest)) return null
            return PublishedUpdate(repository, tag, name, size, digest, data.optString("notes").take(6000))
        }
    }
}

internal class GitHubReleases(
    private val connection: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    fun latest(repository: ReleaseRepository, current: ReleaseVersion): PublishedUpdate? =
        request(
            "https://api.github.com/repos/" + repository.path + "/releases/latest",
            "application/vnd.github+json",
            setOf("api.github.com"),
        ) { conn ->
            val json = JSONObject(conn.inputStream.use { it.readMetadata() }.toString(Charsets.UTF_8))
            if (json.optBoolean("draft") || json.optBoolean("prerelease")) return@request null
            val tag = json.optString("tag_name")
            val version = ReleaseVersion.parse(tag) ?: throw UpdateProblem("发布标签需要使用 v主.次.修订格式。")
            if (version <= current) return@request null
            val assets = json.optJSONArray("assets")
            val candidates = (0 until (assets?.length() ?: 0)).mapNotNull { assets?.optJSONObject(it) }
                .filter { it.optString("state") == "uploaded" }
            val asset = candidates.minByOrNull { version.assetPreference(it.optString("name")) }
                ?: throw UpdateProblem("新版尚未上传可安装的 APK。")
            // GitHub may omit the digest on old releases. A present value must be complete.
            val digest = if (asset.isNull("digest")) "" else {
                val raw = asset.optString("digest")
                if (!Regex("sha256:[0-9a-f]{64}", RegexOption.IGNORE_CASE).matches(raw))
                    throw UpdateProblem("该安装包的发布校验值无法识别。")
                raw.substringAfter(':')
            }
            PublishedUpdate.parse(repository, JSONObject()
                .put("tag", tag)
                .put("name", asset.optString("name"))
                .put("size", asset.optLong("size"))
                .put("digest", digest)
                .put("notes", json.optString("body")))
                ?: throw UpdateProblem("新版附件需要包含 HaloKids-$version.apk。")
        }

    fun fetch(offer: PublishedUpdate, destination: File) {
        request(
            offer.url,
            "application/octet-stream",
            setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
                "github-releases.githubusercontent.com"),
        ) { conn ->
            val headerSize = conn.contentLengthLong
            if (headerSize >= 0 && headerSize != offer.size)
                throw UpdateProblem("下载大小与发布记录不一致。")
            val checksum = MessageDigest.getInstance("SHA-256")
            var count = 0L
            conn.inputStream.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        count += read
                        if (count > offer.size) throw UpdateProblem("安装包超过发布记录大小。")
                        output.write(buffer, 0, read)
                        checksum.update(buffer, 0, read)
                    }
                }
            }
            if (count != offer.size) throw UpdateProblem("安装包下载不完整，请重试。")
            if (offer.digest != null && checksum.digest().toHex() != offer.digest)
                throw UpdateProblem("安装包 SHA-256 与发布记录不一致。")
        }
    }

    private fun <T> request(url: String, accept: String, hosts: Set<String>, consume: (HttpURLConnection) -> T): T {
        var target = URL(url)
        repeat(6) {
            if (target.protocol != "https" || target.host.lowercase() !in hosts ||
                target.userInfo != null || target.port !in setOf(-1, 443))
                throw UpdateProblem("更新服务返回了不受支持的地址。")
            val conn = connection(target)
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 12_000
                conn.readTimeout = 25_000
                conn.setRequestProperty("Accept", accept)
                conn.setRequestProperty("Accept-Encoding", "identity")
                conn.setRequestProperty("User-Agent", "HaloKids/" + BuildConfig.VERSION_NAME)
                val status = conn.responseCode
                when (status) {
                    200 -> return consume(conn)
                    301, 302, 303, 307, 308 -> {
                        val location = conn.getHeaderField("Location") ?: throw UpdateProblem("更新地址无效。")
                        target = URL(target, location)
                    }
                    404 -> throw UpdateProblem("找不到公开发布，请检查仓库和 GitHub Releases。")
                    403, 429 -> throw UpdateProblem("GitHub 暂时限制了检查次数，请稍后再试。")
                    else -> throw UpdateProblem("更新服务返回了 HTTP $status。")
                }
            } finally {
                conn.disconnect()
            }
        }
        throw UpdateProblem("更新服务重定向次数过多。")
    }

    private fun InputStream.readMetadata(): ByteArray {
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) return data.toByteArray()
            if (data.size() + count > 1024 * 1024) throw UpdateProblem("发布信息过大。")
            data.write(buffer, 0, count)
        }
    }
}

internal fun ByteArray.toHex() = joinToString("") { "%02x".format(it.toInt() and 255) }
