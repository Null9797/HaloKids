package studio.halohome.halokids

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import org.json.JSONObject
import studio.halohome.halokids.core.ReleaseRepository
import studio.halohome.halokids.core.ReleaseVersion

/** Avoid a request on every HOME tap, without treating an offline failure as a full-day success. */
internal fun withinUpdateInterval(now: Long, last: Long, failed: Boolean): Boolean {
    val delay = if (failed) 15L * 60_000 else 24L * 60 * 60_000
    return last >= 0 && now >= last && now - last < delay
}

internal class UpdateProblem(message: String) : IOException(message)

/** One version check/download at a time. State and listeners are used on the UI thread. */
internal class UpdateCenter(
    private val app: Context,
    private val releases: GitHubReleases = GitHubReleases(),
) {
    enum class Work { CHECKING, DOWNLOADING }

    private val settings = app.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val listeners = linkedSetOf<() -> Unit>()
    private val current = requireNotNull(ReleaseVersion.parse(BuildConfig.VERSION_NAME))

    val repository = requireNotNull(ReleaseRepository.parse(BuildConfig.UPDATE_REPOSITORY))

    var offer = readOffer()
        private set
    var work: Work? = null
        private set
    var message: String? = null
        private set

    var failed = false
        private set
    private val downloaded: File?
        get() = offer?.let { published ->
            // The final filename is committed only after download and signature checks succeed.
            UpdateApkProvider.file(app, published.token())
                .takeIf { it.isFile && it.length() == published.size }
        }

    val ready get() = downloaded != null

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun check(manual: Boolean) {
        val repo = repository
        if (work != null) return
        val now = System.currentTimeMillis()
        val last = settings.getLong("checked_at", Long.MIN_VALUE)
        if (!manual && settings.getString("checked_repo", null) == repo.path &&
            withinUpdateInterval(now, last, settings.getBoolean("check_failed", false)))
            return

        work = Work.CHECKING
        message = null
        failed = false
        changed()
        worker.execute {
            val result = runCatching { releases.latest(repo, current) }
            main.post {
                work = null
                failed = result.isFailure
                val cache = settings.edit().putLong("checked_at", now).putString("checked_repo", repo.path)
                cache.putBoolean("check_failed", result.isFailure)
                if (result.isSuccess) {
                    offer = result.getOrNull()
                    cache.putString("offer_repo", repo.path).putString("offer", offer?.json())
                    message = if (offer == null) "当前已是最新版本。" else null
                } else {
                    message = reason(result.exceptionOrNull(), "检查更新失败，请检查网络后重试。")
                }
                cache.apply()
                changed()
            }
        }
    }

    fun download() {
        val next = offer ?: return
        if (work != null || ready) return
        work = Work.DOWNLOADING
        message = null
        failed = false
        changed()
        worker.execute {
            val token = next.token()
            val target = UpdateApkProvider.file(app, token)
            val directory = checkNotNull(target.parentFile)
            val temporary = File(directory, "$token.part.apk")
            val result = runCatching {
                if (!directory.isDirectory && !directory.mkdirs()) throw UpdateProblem("无法创建更新缓存。")
                releases.fetch(next, temporary)
                verifyUpdateApk(app, temporary, next.version)
                if (!temporary.renameTo(target)) throw UpdateProblem("无法保存完整的更新包。")
                val oldEnough = System.currentTimeMillis() - 2 * CHECK_INTERVAL
                directory.listFiles()?.filter { it != target && it.lastModified() < oldEnough }
                    ?.forEach { it.delete() }
            }
            if (temporary.exists()) temporary.delete()
            main.post {
                work = null
                failed = result.isFailure
                if (result.isSuccess) {
                    message = "已下载并核对安装包，可以安装。"
                } else {
                    message = reason(result.exceptionOrNull(), "下载未完成，请检查网络或存储空间后重试。")
                }
                changed()
            }
        }
    }

    fun installation(): Intent? {
        val file = downloaded ?: return null
        val uri = Uri.Builder().scheme("content").authority(app.packageName + ".updates")
            .appendPath(file.name).build()
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, UpdateApkProvider.APK_TYPE)
            clipData = ClipData.newRawUri("HaloKids", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun unseenOffer(): PublishedUpdate? =
        offer?.takeIf { settings.getString("last_prompted", null) != it.releaseKey }

    fun acknowledge(next: PublishedUpdate) {
        settings.edit().putString("last_prompted", next.releaseKey).apply()
    }

    private fun readOffer(): PublishedUpdate? {
        val repo = repository
        if (settings.getString("offer_repo", null) != repo.path) return null
        val raw = settings.getString("offer", null) ?: return null
        return runCatching { PublishedUpdate.parse(repo, JSONObject(raw)) }.getOrNull()
            ?.takeIf { it.version > current }
    }

    private fun changed() = listeners.toList().forEach { it() }

    private fun reason(error: Throwable?, fallback: String) =
        (error as? UpdateProblem)?.message ?: fallback

    companion object {
        private const val CHECK_INTERVAL = 24L * 60 * 60 * 1000
    }
}

private fun PublishedUpdate.token() =
    MessageDigest.getInstance("SHA-256").digest(assetKey.toByteArray(Charsets.UTF_8)).toHex()

internal data class ApkIdentity(
    val name: String,
    val versionName: String?,
    val code: Long,
    val signers: Set<String>,
)

internal fun verifyUpdateIdentity(
    installed: ApkIdentity,
    archive: ApkIdentity?,
    version: ReleaseVersion,
) {
    if (archive == null) throw UpdateProblem("系统无法识别下载的 APK。")
    if (archive.name != installed.name || ReleaseVersion.parse(archive.versionName.orEmpty()) != version)
        throw UpdateProblem("下载包的应用身份或版本与发布记录不符。")
    if (archive.code <= installed.code)
        throw UpdateProblem("更新包的版本号必须高于当前安装版本。")
    if (installed.signers.isEmpty() || archive.signers != installed.signers)
        throw UpdateProblem("更新包与当前 HaloKids 的签名不同，无法覆盖安装。")
}

@Suppress("DEPRECATION") // Supports checking APK signatures on Android 8 and 8.1.
internal fun verifyUpdateApk(app: Context, apk: File, version: ReleaseVersion) {
    val pm = app.packageManager
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES
    fun identity(info: PackageInfo): ApkIdentity {
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val signers = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners
            else info.signatures
        return ApkIdentity(info.packageName, info.versionName, code, signers.orEmpty().map {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toHex()
        }.toSet())
    }
    val installed = pm.getPackageInfo(app.packageName, flags)
    val archive = pm.getPackageArchiveInfo(apk.path, flags)
    verifyUpdateIdentity(identity(installed), archive?.let(::identity), version)
}

/** The installer receives a read grant for one verified cache file only. */
class UpdateApkProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri): String? = APK_TYPE.takeIf { lookup(uri) != null }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = lookup(uri)
        if (file == null || mode != "r") throw FileNotFoundException()
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val file = lookup(uri) ?: return null
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns, 1).apply {
            addRow(columns.map {
                when (it) {
                    OpenableColumns.DISPLAY_NAME -> "HaloKids-update.apk"
                    OpenableColumns.SIZE -> file.length()
                    else -> null
                }
            })
        }
    }

    private fun lookup(uri: Uri): File? {
        val app = context ?: return null
        if (uri.scheme != "content" || uri.authority != app.packageName + ".updates" ||
            uri.pathSegments.size != 1)
            return null
        val name = uri.pathSegments.single()
        if (!validName.matches(name)) return null
        return file(app, name.removeSuffix(".apk")).takeIf { it.isFile }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?,
        selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    companion object {
        private val validName = Regex("[0-9a-f]{64}\\.apk")
        internal const val APK_TYPE = "application/vnd.android.package-archive"
        internal fun file(app: Context, token: String) = File(app.cacheDir, "updates/$token.apk")
    }
}
