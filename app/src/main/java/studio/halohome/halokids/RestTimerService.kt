package studio.halohome.halokids

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import studio.halohome.halokids.core.Gate

/** Keeps the child's visible countdown independent of the launcher Activity's lifetime. */
class RestTimerService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val check = Runnable { checkDeadline() }
    private val family by lazy { Family.get(this) }
    private val stopTimer: () -> Unit = { finishTimer() }
    private val wake =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                checkDeadline()
            }
        }
    private var listening = false
    private var latestStart = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStart = startId
        try {
            val policyDeadline = family.restAlerts.pendingDeadline
            val deviceDeadline = if (policyDeadline > 0L)
                System.currentTimeMillis() + (policyDeadline - family.data.transact().at).coerceAtLeast(0L)
                else 0L
            val note = countdown(deviceDeadline)
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(ID, note)
        } catch (e: Exception) {
            Log.w("HaloKidsRest", "Countdown unavailable: " + e.javaClass.simpleName)
            finishTimer()
            return START_NOT_STICKY
        }
        if (!listening) {
            // Either event can be the first delivered after Doze. RestAlerts takes over
            // any short, still-locked handoff and the foreground timer stops on schedule.
            val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply {
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT >= 33)
                registerReceiver(wake, filter, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(wake, filter)
            listening = true
        }
        family.restAlerts.stopLiveTimer = stopTimer
        return if (checkDeadline()) START_STICKY else START_NOT_STICKY
    }

    private fun countdown(due: Long): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "使用中倒计时", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                description = "打开允许的应用后显示剩余时间，回到儿童桌面即停止。"
            }
        )
        val home =
            PendingIntent.getActivity(
                this,
                3,
                Intent(this, AppEntryActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_rest_notification)
            .setContentTitle("HaloKids · 本段剩余时间")
            .setContentText("点按回到儿童桌面并暂停计时")
            .setWhen(due)
            .setShowWhen(true)
            .setUsesChronometer(due > 0)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(home)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .apply {
                if (Build.VERSION.SDK_INT >= 31)
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            .build()
    }

    private fun checkDeadline(): Boolean {
        main.removeCallbacks(check)
        val alerts = family.restAlerts
        val token = alerts.pendingRun
        if (token != null) {
            val now = try {
                family.data.transact()
            } catch (e: Exception) {
                // Keep the alarm and persisted session intact for the next reconciliation.
                Log.w("HaloKidsRest", "Session check failed: " + e.javaClass.simpleName)
                finishTimer()
                return false
            }
            if (now.gate == Gate.RUNNING && now.book.run?.start == token && now.segment > 0) {
                main.postDelayed(check, minOf(now.segment + 80L, 30_000L))
                return true
            }
            alerts.prompt(now)
        }
        finishTimer()
        return false
    }

    private fun finishTimer() {
        main.removeCallbacks(check)
        if (stopSelfResult(latestStart)) stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        main.removeCallbacks(check)
        if (listening) unregisterReceiver(wake)
        if (family.restAlerts.stopLiveTimer === stopTimer) family.restAlerts.stopLiveTimer = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "child_active_timer"
        private const val ID = 341
    }
}
