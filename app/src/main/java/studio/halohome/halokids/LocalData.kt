package studio.halohome.halokids

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import java.io.File
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.time.ZoneId
import studio.halohome.halokids.core.*

private const val CLOCK_PREFS = "clock_observation"
private const val CLOCK_REVISION = "wall_revision"

class ClockChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIME_CHANGED &&
            intent.action != Intent.ACTION_TIMEZONE_CHANGED
        ) return
        val prefs = context.getSharedPreferences(CLOCK_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putLong(CLOCK_REVISION, prefs.getLong(CLOCK_REVISION, 0) + 1).commit()
    }
}

class DeviceClock(context: Context) : Clock {
    private val prefs = context.getSharedPreferences(CLOCK_PREFS, Context.MODE_PRIVATE)
    private val boot =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    private var lastNetworkCheck: Long? = null
    private var networkWall: Long? = null

    @Synchronized
    override fun now(): Moment {
        val elapsed = SystemClock.elapsedRealtime()
        val lastCheck = lastNetworkCheck
        if (Build.VERSION.SDK_INT >= 33 && (lastCheck == null || elapsed - lastCheck >= 30_000)) {
            networkWall = runCatching { SystemClock.currentNetworkTimeClock().millis() }.getOrNull()
            lastNetworkCheck = elapsed
        }
        return Moment(
            System.currentTimeMillis(),
            elapsed,
            boot,
            ZoneId.systemDefault(),
            networkWall?.plus(elapsed - (lastNetworkCheck ?: elapsed)),
            prefs.getLong(CLOCK_REVISION, 0),
        )
    }
}

internal fun readCommittedRecord(path: File, validate: (ByteArray) -> Unit): ByteArray? {
    fun read(file: File): ByteArray = Files.readAllBytes(file.toPath()).also(validate)
    val primary = try {
        return read(path)
    } catch (failure: Exception) {
        failure
    }
    try {
        return read(File(path.path + ".bak"))
    } catch (backup: Exception) {
        if (primary is NoSuchFileException && backup is NoSuchFileException) return null
        if (primary is NoSuchFileException) throw backup
        primary.addSuppressed(backup)
        throw primary
    }
}

class LocalRecord(context: Context) : Record {
    private val path = File(context.noBackupFilesDir, "family-rules.v1")
    private val atomic = AtomicFile(path)

    @Synchronized
    override fun load(): ByteArray? = readCommittedRecord(path) { BookCodec.decode(it) }

    @Synchronized
    override fun save(bytes: ByteArray) {
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (e: Exception) {
            atomic.failWrite(stream)
            throw e
        }
    }
}
