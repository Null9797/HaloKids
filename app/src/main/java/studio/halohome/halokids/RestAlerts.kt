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
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import studio.halohome.halokids.core.DeadlineCheck
import studio.halohome.halokids.core.Gate
import studio.halohome.halokids.core.MINUTE
import studio.halohome.halokids.core.Reading
import studio.halohome.halokids.core.UnlockHandoff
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
    val showingRest: Boolean get() = panel.showingRest
    private val main = Handler(Looper.getMainLooper())
    // The process can outlive both the launching Activity and the timer Service.
    private val deadlineCheck = Runnable { reconcile() }
    private var retryRun: Long? = null
    private var afterUnlock: UnlockHandoff? = null
    private var unlockExpiry = 0L
    private var unlockSince = 0L
    private val expireUnlock = Runnable { clearUnlock() }
    private val checkUnlock = Runnable { deliverAfterUnlock() }
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (afterUnlock == null) return
            main.removeCallbacks(checkUnlock)
            // Let the system complete the unlock transition and resume the actual foreground app.
            main.postDelayed(checkUnlock, 250L)
        }
    }
    private var unrelatedBreak: Pair<String, Long>? = null
    private var pauseRequested: Pair<String, Long>? = null
    private var invitedRestUntil: Long? = null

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

    fun defaultNotificationsIfUnset() {
        if (!prefs.contains("enabled") && runCatching { canShow() }.getOrDefault(false))
            runCatching { setEnabled(true) }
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
            if (!overlayAllowed) cancel()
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
        if (Household.adult) return
        clearUnlock()
        pauseRequested = null
        retryRun = null
        val session = reading.book.run ?: return
        val visualAlert =
            overlayAllowed || (enabled && runCatching { canShow() }.getOrDefault(false))
        if ((!visualAlert && !voice.enabled(VoiceEvent.REST)) || reading.segment <= 0) {
            discardDeadline()
            return
        }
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
        armDeadline(reading.segment)
    }

    private fun armDeadline(remaining: Long) {
        main.removeCallbacks(deadlineCheck)
        main.postDelayed(deadlineCheck, remaining + 140L)
        val trigger = SystemClock.elapsedRealtime() + remaining + 100
        // The foreground timer owns the deadline. This ordinary, non-wakeup alarm is a fallback.
        try {
            alarms.set(AlarmManager.ELAPSED_REALTIME, trigger, callback())
        } catch (e: RuntimeException) {
            Log.w("HaloKidsRest", "Recovery alarm unavailable: " + e.javaClass.simpleName)
        }
    }

    fun reconcile() {
        val token = pendingRun ?: return
        if (Household.adult) return
        val reading = runCatching { Family.get(context).data.transact() }.getOrElse {
            Log.w("HaloKidsRest", "Cannot reconcile deadline: " + it.javaClass.simpleName)
            return
        }
        when (DeadlineCheck.resolve(token, pendingDeadline, reading)) {
            DeadlineCheck.REARM -> {
                // Early delivery must not consume the one-shot alarm for a live segment.
                val actualEnd = reading.at + reading.segment
                if (pendingDeadline != actualEnd) prefs.edit().putLong("due", actualEnd).apply()
                armDeadline(reading.segment)
            }
            DeadlineCheck.SHOW -> prompt(reading)
            DeadlineCheck.STALE -> discardDeadline()
        }
    }

    fun cancel(dismissPanel: Boolean = true) {
        if (dismissPanel) panel.dismiss()
        discardDeadline()
        stopLiveTimer?.invoke()
        runCatching { notifications.cancel(ID) }
    }

    private fun discardDeadline() {
        main.removeCallbacks(deadlineCheck)
        clearUnlock()
        retryRun = null
        if (prefs.contains("run")) {
            prefs.edit().remove("run").remove("due").remove("launch_wall").apply()
            runCatching { alarms.cancel(callback()) }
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

    fun guardianVisible() {
        clearUnlock()
        panel.guardianVisible()
    }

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

    private fun clearUnlock() {
        if (afterUnlock == null) return
        afterUnlock = null
        main.removeCallbacks(expireUnlock)
        main.removeCallbacks(checkUnlock)
        runCatching { context.unregisterReceiver(unlockReceiver) }
    }

    // Do not keep the foreground service or the alarm running past the original deadline.
    // This one-shot, process-local receiver is best effort and never wakes the display.
    private fun waitForUnlock(claim: UnlockHandoff, at: Long, since: Long) {
        val remaining = claim.remaining(at)
        if (remaining <= 0L) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_USER_PRESENT) }
        try {
            if (Build.VERSION.SDK_INT >= 33)
                context.registerReceiver(unlockReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else context.registerReceiver(unlockReceiver, filter)
        } catch (_: RuntimeException) {
            return
        }
        afterUnlock = claim
        unlockSince = since
        unlockExpiry = SystemClock.elapsedRealtime() + remaining
        main.postDelayed(expireUnlock, remaining)
        // Cover an unlock just before registration, without polling the keyguard.
        main.postDelayed(checkUnlock, 250L)
    }

    private fun deliverAfterUnlock() {
        val claim = afterUnlock ?: return
        if (Household.adult || pendingRun != null || !overlayAllowed ||
            SystemClock.elapsedRealtime() >= unlockExpiry
        ) {
            clearUnlock()
            return
        }
        if (!panel.displayUnlocked()) return
        clearUnlock() // Consume before any side effects, including duplicate system broadcasts.
        val fresh = runCatching { Family.get(context).data.transact() }.getOrNull() ?: return
        if (!claim.mayShow(fresh, panel.displayUnlocked(), overlayAllowed, Household.adult)) return
        val target = fresh.book.sessionApp?.substringBefore('/') ?: return
        val foreground = usageAccess.latestForeground(unlockSince)
        if (foreground != null && foreground != target) return
        unrelatedBreak = null
        if (showRestPanel(fresh)) {
            pausePlayback(fresh)
            if (!fresh.canChallenge && panel.displayUnlocked())
                voice.speak(VoiceEvent.REST, VoiceLines.cutoff(fresh))
        }
    }

    private fun showRestPanel(reading: Reading, onLocked: () -> Unit = {}) =
        runCatching {
                panel.show(
                    reading,
                    onLocked = onLocked,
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

    fun prompt(reading: Reading, retry: Boolean = false) {
        if (Household.adult) return
        val launchedAt = pendingRun ?: return
        val time = pendingDeadline
        if (DeadlineCheck.resolve(launchedAt, time, reading) != DeadlineCheck.SHOW) return
        if (!retry && retryRun == launchedAt) return
        val wantsPanel = overlayAllowed
        if (wantsPanel && !panel.displayUnlocked()) {
            val claim = UnlockHandoff.claim(launchedAt, time, reading)
            val since = prefs.getLong("launch_wall", launchedAt)
            discardDeadline()
            if (claim != null) waitForUnlock(claim, reading.at, since)
            if (!retry) postNotice(reading)
            return
        }
        val app = reading.book.sessionApp
        if (app != null && !retry) {
            val target = app.substringBefore('/')
            val latest = usageAccess.latestForeground(prefs.getLong("launch_wall", launchedAt))
            unrelatedBreak =
                if (latest != null && latest != target && latest != context.packageName)
                    app to reading.book.restUntil
                else null
        }
        val claim = UnlockHandoff.claim(launchedAt, time, reading)
        val since = prefs.getLong("launch_wall", launchedAt)
        val shown = wantsPanel && showRestPanel(reading) {
            // The device may lock just after the overlay was added, before the Activity appears.
            if (claim != null && pendingRun == null && !Household.adult) {
                val now = runCatching { Family.get(context).data.transact() }.getOrNull()
                if (now != null && now.book.restUntil == reading.book.restUntil && now.book.challenge == null)
                    waitForUnlock(claim, now.at, since)
            }
        }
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
        if (!retry) postNotice(reading)
    }

    private fun postNotice(reading: Reading) {
        runCatching { notifyRest(reading) }.onFailure {
            Log.w("HaloKidsRest", "Notification unavailable: " + it.javaClass.simpleName)
        }
    }

    private fun notifyRest(reading: Reading) {
        if (!enabled || !canShow()) return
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
            Family.get(context).restAlerts.reconcile()
        }
    }
}
