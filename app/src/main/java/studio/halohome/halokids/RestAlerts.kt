package studio.halohome.halokids

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import studio.halohome.halokids.core.Gate
import studio.halohome.halokids.core.MINUTE
import studio.halohome.halokids.core.Reading
import studio.halohome.halokids.core.VoiceLines

internal const val REST_PERMISSION_REQUEST = 71

internal class RestAlerts(private val context: Context, private val usageAccess: UsageAccess) {
    private val prefs = context.getSharedPreferences("rest_alerts", Context.MODE_PRIVATE)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val voice = TimeVoice(context)
    private val playback = RestPlayback(context)
    private val panel =
        RestPanel(context) {
            voice.stop()
            playback.release()
        }
    private val main = Handler(Looper.getMainLooper())
    private var retryRun: Long? = null
    private var unrelatedBreak: Pair<String, Long>? = null
    private var pauseRequested: Pair<String, Long>? = null
    private var invitedRestUntil: Long? = null
    val automaticPage: Boolean
        get() = overlayAllowed ||
            (prefs.getBoolean("panel", false) && prefs.getBoolean("auto_open", false))

    val overlayAllowed: Boolean
        get() = Settings.canDrawOverlays(context)

    private var confirmedAt: Long? = null
    val permissionStatus: String
        get() =
            when {
                overlayAllowed -> "系统已允许"
                confirmedAt?.let { SystemClock.elapsedRealtime() - it < 60_000L } == true ->
                    "预览可见 · 系统未确认"
                else -> "系统未报告授权"
            }

    val panelStatus: String
        get() =
            when {
                overlayAllowed -> "自动进入休息页"
                enabled && canShow() -> "通知提示"
                else -> "回到 HaloKids 后显示"
            }

    fun previewPage(): Boolean {
        return runCatching {
                panel.show(
                    restPreviewReading(),
                    preview = true,
                ) {
                    confirmedAt = SystemClock.elapsedRealtime()
                }
            }
            .getOrDefault(false)
    }

    fun enableAutomaticPage() {
        if (!prefs.getBoolean("panel", false) || !prefs.getBoolean("auto_open", false))
            prefs.edit().putBoolean("panel", true).putBoolean("auto_open", true).apply()
        if (!prefs.contains("enabled") && canShow()) setEnabled(true)
    }

    val enabled: Boolean
        get() = prefs.getBoolean("enabled", false)

    fun canShow() =
        (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED) &&
            notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance !=
                NotificationManager.IMPORTANCE_NONE

    fun setEnabled(value: Boolean) {
        if (value) createChannel()
        prefs.edit().putBoolean("enabled", value).apply()
        if (!value) {
            notifications.cancel(ID)
            if (!automaticPage) cancel()
        }
    }

    private fun createChannel() {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "HaloKids 休息提醒", NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = "使用时间结束时显示提醒，点按打开儿童休息页。"
                    setShowBadge(false)
                }
        )
    }

    private fun callback() =
        PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, RestAlarmReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    val pendingRun: Long?
        get() = prefs.getLong("run", -1L).takeIf { it >= 0 }

    val pendingDeadline: Long
        get() = prefs.getLong("due", 0L)

    var stopLiveTimer: (() -> Unit)? = null
        internal set

    fun schedule(reading: Reading) {
        pauseRequested = null
        retryRun = null
        val session = reading.book.run ?: return
        val visualAlert =
            automaticPage || (enabled && runCatching { canShow() }.getOrDefault(false))
        if ((!visualAlert && !voice.enabled(VoiceEvent.REST)) || reading.segment <= 0) return
        prefs
            .edit()
            .putLong("run", session.start)
            .putLong("due", reading.at + reading.segment)
            .putLong("launch_wall", System.currentTimeMillis())
            .apply()
        if (visualAlert) {
            try {
                context.startForegroundService(Intent(context, RestTimerService::class.java))
            } catch (e: RuntimeException) {
                Log.w("HaloKidsRest", "Session service request declined: " + e.javaClass.simpleName)
            }
        }
        val trigger = SystemClock.elapsedRealtime() + reading.segment + 100
        // The foreground timer owns the deadline. This ordinary, non-wakeup alarm is a fallback.
        try {
            alarms.set(AlarmManager.ELAPSED_REALTIME, trigger, callback())
        } catch (e: RuntimeException) {
            Log.w("HaloKidsRest", "Recovery alarm unavailable: " + e.javaClass.simpleName)
        }
    }

    fun cancel(dismissPanel: Boolean = true) {
        if (dismissPanel) panel.dismiss()
        discardDeadline()
        stopLiveTimer?.invoke()
        notifications.cancel(ID)
    }

    private fun discardDeadline() {
        retryRun = null
        if (prefs.contains("run")) {
            prefs.edit().remove("run").remove("due").remove("launch_wall").apply()
            alarms.cancel(callback())
        }
    }

    fun stopVoice() = voice.stop()

    fun pausePlayback(reading: Reading) {
        val app = reading.book.sessionApp ?: return
        if (
            reading.gate in setOf(Gate.REST, Gate.DAILY, Gate.CLOSED) &&
                unrelatedBreak != (app to reading.book.restUntil) &&
                panel.displayUnlocked()
        )
        {
            val key = app to reading.book.restUntil
            val target = app.substringBefore('/').takeIf { key != pauseRequested }
            pauseRequested = key
            playback.pause(target)
        }
    }

    fun releasePlayback() = playback.release()

    fun releasePlaybackAfterRotation() = playback.releaseAfterRotation()

    fun guardianVisible() = panel.guardianVisible()

    fun guardianLeft() = panel.guardianLeft()

    fun guardianVerified() = panel.guardianVerified()

    /** Share playback across the full reminder and the launcher it opens. */
    fun announceRestPage(reading: Reading, includeBalances: Boolean): Boolean {
        if (!reading.canChallenge || invitedRestUntil == reading.book.restUntil)
            return voice.isSpeaking
        val speakReturn = includeBalances && voice.enabled(VoiceEvent.RETURN)
        val event =
            when {
                voice.enabled(VoiceEvent.REST) -> VoiceEvent.REST
                speakReturn -> VoiceEvent.RETURN
                else -> return false
            }
        val balances = if (speakReturn) VoiceLines.restBalances(reading) else emptyList()
        invitedRestUntil = reading.book.restUntil
        voice.speak(event, VoiceLines.restPrompt(reading) + balances)
        return true
    }

    fun prompt(reading: Reading, retry: Boolean = false) {
        val time = prefs.getLong("due", Long.MAX_VALUE)
        if (
            !prefs.contains("run") ||
                reading.at < time ||
                reading.book.run != null ||
                (reading.gate != Gate.REST &&
                    reading.gate != Gate.CLOSED &&
                    reading.gate != Gate.DAILY)
        )
            return
        val launchedAt = pendingRun ?: return
        if (!retry && retryRun == launchedAt) return
        val app = reading.book.sessionApp
        if (app != null && !retry) {
            val target = app.substringBefore('/')
            val latest = usageAccess.latestForeground(prefs.getLong("launch_wall", launchedAt))
            unrelatedBreak =
                if (latest != null && latest != target && latest != context.packageName)
                    app to reading.book.restUntil
                else null
        }
        val wantsPanel = automaticPage
        val shown =
            wantsPanel &&
                runCatching {
                        panel.show(
                            reading,
                            onFullRestVisible = {
                                val visible =
                                    runCatching { Family.get(context).data.transact() }.getOrNull()
                                if (
                                    visible != null &&
                                        visible.book.restUntil == reading.book.restUntil
                                )
                                    announceRestPage(visible, includeBalances = false)
                            },
                        )
                    }
                    .getOrDefault(false)
        // At a real deadline the timer service may still be foreground, including on Android 15.
        if (shown) pausePlayback(reading)
        if (!retry && (!shown || !reading.canChallenge) && panel.displayUnlocked())
            voice.speak(VoiceEvent.REST, VoiceLines.cutoff(reading))
        if (!shown && !retry && wantsPanel && panel.displayUnlocked()) {
            retryRun = launchedAt
            main.postDelayed({
                if (retryRun == launchedAt && pendingRun == launchedAt) {
                    retryRun = null
                    val current = runCatching { Family.get(context).data.transact() }.getOrNull()
                    if (current == null || current.gate !in setOf(Gate.REST, Gate.CLOSED, Gate.DAILY))
                        discardDeadline()
                    else prompt(current, retry = true)
                }
            }, 750L)
        } else discardDeadline()
        // Keep the fallback notice if firmware hides an accepted overlay.
        if (retry || !enabled || !canShow()) return
        val caption =
            when (reading.gate) {
                Gate.DAILY -> "今天的时间用完啦。"
                Gate.CLOSED -> "现在是休息时间。"
                else -> "这一段时间用完啦，歇一歇眼睛。"
            }
        val action =
            PendingIntent.getActivity(
                context,
                2,
                Intent(context, AppEntryActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        createChannel()
        val notice =
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_rest_notification)
                .setContentTitle("时间到啦，休息一下")
                .setContentText(caption)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setTimeoutAfter(10 * 60_000L)
                .setContentIntent(action)
                .addAction(Notification.Action.Builder(null, "打开休息页", action).build())
        notifications.notify(ID, notice.build())
    }

    companion object {
        const val CHANNEL = "child_rest_alerts"
        private const val ID = 340
    }
}

class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching {
            val family = Family.get(context)
            family.restAlerts.prompt(family.data.transact())
        }
    }
}
