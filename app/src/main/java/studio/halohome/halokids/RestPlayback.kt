package studio.halohome.halokids

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.media.MediaBrowserService

internal class UsageAccess(private val context: Context) {
    val granted: Boolean
        get() = runCatching { allowedUsage() }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun allowedUsage(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val operation = AppOpsManager.OPSTR_GET_USAGE_STATS
        val uid = context.applicationInfo.uid
        val mode =
            if (Build.VERSION.SDK_INT >= 29)
                ops.unsafeCheckOpNoThrow(operation, uid, context.packageName)
            else ops.checkOpNoThrow(operation, uid, context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Used at a deadline or unlock. Keep just the latest foreground package in memory. */
    fun latestForeground(since: Long): String? {
        if (!granted) return null
        return runCatching {
                val now = System.currentTimeMillis()
                if (since >= now) return null
                val events =
                    context
                        .getSystemService(UsageStatsManager::class.java)
                        .queryEvents(maxOf(since, now - 86_400_000L), now) ?: return null
                val event = UsageEvents.Event()
                var latest: String? = null
                while (events.hasNextEvent()) {
                    if (
                        events.getNextEvent(event) &&
                            event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
                    )
                        latest = event.packageName
                }
                latest
            }
            .getOrNull()
    }
}

internal class RestPlayback(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var held = false
    private var browser: MediaBrowser? = null
    private val releaseAfterHandoff = Runnable(::release)
    private val closeConnection = Runnable(::disconnect)
    private val request =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS) abandonFocus()
            }
            .build()

    fun pause(target: String? = null) {
        main.removeCallbacks(releaseAfterHandoff)
        if (!held) {
            held = runCatching {
                audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }.getOrDefault(false)
        }
        // A scoped media session can pause players that continue on transient focus loss.
        if (target != null) pauseMediaSession(target)
    }

    private fun pauseMediaSession(target: String) {
        disconnect()
        runCatching {
            val intent = Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(target)
            val service = context.packageManager.queryIntentServices(intent, 0)
                .firstOrNull { it.serviceInfo?.exported == true }?.serviceInfo ?: return
            val component = ComponentName(service.packageName, service.name)
            lateinit var client: MediaBrowser
            val connection = object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    if (browser !== client) return
                    val connected = client
                    try {
                        val controller = MediaController(context, connected.sessionToken)
                        val state = controller.playbackState
                        if (controller.packageName == target && state != null &&
                            state.state in setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING) &&
                            state.actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE) != 0L
                        ) controller.transportControls.pause()
                    } catch (_: RuntimeException) {
                        // The player can close its session at the same time as the activity switch.
                    } finally {
                        disconnect()
                    }
                }

                override fun onConnectionFailed() {
                    if (browser === client) disconnect()
                }

                override fun onConnectionSuspended() {
                    if (browser === client) disconnect()
                }
            }
            client = MediaBrowser(context, component, connection, null)
            browser = client
            client.connect()
            main.postDelayed(closeConnection, 1600L)
        }.onFailure { disconnect() }
    }

    private fun disconnect() {
        main.removeCallbacks(closeConnection)
        val old = browser
        browser = null
        runCatching { old?.disconnect() }
    }

    fun releaseAfterRotation() {
        main.removeCallbacks(releaseAfterHandoff)
        main.postDelayed(releaseAfterHandoff, 1400L)
    }

    fun release() {
        main.removeCallbacks(releaseAfterHandoff)
        disconnect()
        abandonFocus()
    }

    private fun abandonFocus() {
        if (!held) return
        held = false
        runCatching { audio.abandonAudioFocusRequest(request) }
    }
}
