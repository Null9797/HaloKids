package studio.halohome.halokids

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import java.util.UUID
import java.util.concurrent.Executors
import studio.halohome.halokids.core.DesktopHealth
import studio.halohome.halokids.core.RecentSwitch
import studio.halohome.halokids.core.SwitchPolicy

internal class DesktopGuard(context: Context) {
    private val app = context.applicationContext
    private val preferences = app.getSharedPreferences("desktop_return", Context.MODE_PRIVATE)
    private val boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)

    val wanted: Boolean
        get() = preferences.getBoolean(ENABLED, false)

    // Separate opt-in. An upgrade must never broaden an existing accessibility grant.
    val protectSwitches: Boolean
        get() = preferences.getBoolean(SWITCHES, false)

    fun protectSwitches(enable: Boolean) {
        preferences.edit().putBoolean(SWITCHES, enable).apply()
    }

    val armed: Boolean
        get() = DesktopHealth.armed(
            wanted, boot, preferences.getInt(ARMED_BOOT, Int.MIN_VALUE).takeUnless { it == Int.MIN_VALUE }, Household.adult,
        )

    val authorized: Boolean
        get() {
            val component = ComponentName(app, HomeReturnService::class.java)
            return app.getSystemService(AccessibilityManager::class.java)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { ComponentName.unflattenFromString(it.id) == component }
        }

    val serviceConnected: Boolean
        get() = DesktopHealth.fresh(
            SystemClock.uptimeMillis(),
            preferences.getLong(HEARTBEAT, -1),
            preferences.getString(HEARTBEAT_PROCESS, null) == processSession,
            preferences.getInt(HEARTBEAT_BOOT, Int.MIN_VALUE) == boot,
        )

    val ready: Boolean
        get() = DesktopHealth.ready(wanted, authorized, serviceConnected)

    fun heartbeat(bound: Boolean) {
        val editor = preferences.edit()
        if (bound)
            editor.putLong(HEARTBEAT, SystemClock.uptimeMillis())
                .putString(HEARTBEAT_PROCESS, processSession).putInt(HEARTBEAT_BOOT, boot)
        else editor.remove(HEARTBEAT).remove(HEARTBEAT_PROCESS).remove(HEARTBEAT_BOOT)
        editor.apply()
    }

    fun enable() = preferences.edit().putBoolean(ENABLED, true).apply()

    fun enterChildHome() {
        if (!wanted || Household.adult) return
        lastChildFocus = SystemClock.uptimeMillis()
        if (armed) return
        preferences.edit().putInt(ARMED_BOOT, boot).apply()
    }

    fun leaveChildHome() {
        // Opening settings while in adult mode must not permanently disarm the child profile.
        if (!Household.adult) preferences.edit().remove(ARMED_BOOT).apply()
    }

    fun disable() = preferences.edit().remove(ARMED_BOOT).remove(SWITCHES).putBoolean(ENABLED, false).apply()

    fun listen(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        preferences.registerOnSharedPreferenceChangeListener(listener)

    fun unlisten(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        preferences.unregisterOnSharedPreferenceChangeListener(listener)

    companion object {
        internal const val SWITCHES = "protect_switches"
        internal const val ENABLED = "enabled"
        internal const val ARMED_BOOT = "armed_boot"
        private const val HEARTBEAT = "service_heartbeat"
        private const val HEARTBEAT_PROCESS = "heartbeat_process"
        private const val HEARTBEAT_BOOT = "heartbeat_boot"
        // The service and the activity use the same application process.
        private val processSession = UUID.randomUUID().toString()
        // Shared by the two entry activities and the service. An old Recents event or
        // pending usage check must not interrupt the newly focused shelf or PIN page.
        var lastChildFocus: Long = -1L
            private set
    }
}

/** Never retrieves window contents. App-level routing requires its own guardian opt-in. */
class HomeReturnService : AccessibilityService() {
    private val guard by lazy { DesktopGuard(this) }
    private var connected = false
    private var homes = emptySet<ComponentName>()
    private var watched = emptySet<String>()
    private var lastAttempt = -2000L
    private var lastTarget: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val modeListener: () -> Unit = { subscribe() }
    private var subscribed = false
    private var armedAtSubscription = false
    private var generation = 0L
    private val worker = Executors.newSingleThreadExecutor()
    private val usage by lazy { UsageAccess(applicationContext) }
    private var checking = false
    private var since = 0L
    private var pending = false
    private val confirm = Runnable { pending = false; checkForeground() }
    private val beat = object : Runnable {
        override fun run() {
            if (!connected) return
            // A binder can reconnect with the manifest defaults (no package subscription).
            if (!subscribed || armedAtSubscription != guard.armed || !subscriptionIntact()) subscribe()
            else guard.heartbeat(true)
            checkForeground()
            handler.postDelayed(this, DesktopHealth.HEARTBEAT_INTERVAL_MS)
        }
    }
    private val settingsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                DesktopGuard.ENABLED -> if (!guard.wanted && connected) disableSelf() else subscribe()
                DesktopGuard.ARMED_BOOT, DesktopGuard.SWITCHES -> subscribe()
                else -> Unit
            }
        }
    private val packageListener =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = subscribe()
        }

    override fun onCreate() {
        super.onCreate()
        guard.listen(settingsListener)
        Household.listen(this, modeListener)
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(packageListener, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(packageListener, filter)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        handler.removeCallbacks(beat)
        subscribe(reconnected = true)
        checkForeground()
        handler.postDelayed(beat, DesktopHealth.HEARTBEAT_INTERVAL_MS)
    }

    private fun subscriptionIntact(): Boolean = runCatching {
        val info = serviceInfo ?: return@runCatching false
        val packages = homes.mapTo(mutableSetOf()) { it.packageName } + watched
        if (packages.isEmpty()) info.eventTypes == 0
        else info.eventTypes == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            info.packageNames?.toSet() == packages
    }.getOrDefault(false)

    private fun subscribe(reconnected: Boolean = false) {
        if (!connected) return
        generation++
        handler.removeCallbacks(confirm)
        pending = false
        lastTarget = null
        armedAtSubscription = guard.armed
        // A fresh opt-in starts now. A reconnect can cover the short delivery gap.
        since = System.currentTimeMillis() - if (reconnected && armedAtSubscription) 4000L else 0L
        subscribed = runCatching {
            val info = serviceInfo ?: return@runCatching false
            homes = if (armedAtSubscription) otherHomes() else emptySet()
            val launchers = homes.mapTo(mutableSetOf()) { it.packageName }
            watched = if (armedAtSubscription && guard.protectSwitches)
                switchTargets() - launchers else emptySet()
            info.packageNames = (launchers + watched).toTypedArray()
            info.eventTypes = if (homes.isEmpty() && watched.isEmpty()) 0
                else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            serviceInfo = info
            true
        }.getOrDefault(false)
        // A failed package query is not a healthy connection. Retry at the next heartbeat.
        guard.heartbeat(subscribed)
    }

    // Do not subscribe to system settings, permission dialogs, the installer, calls or keyboards.
    private fun switchTargets(): Set<String> {
        val exempt = mutableSetOf(packageName, "android", "com.android.systemui",
            "com.android.settings", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.packageinstaller", "com.google.android.packageinstaller", "com.android.phone",
            "com.android.emergency", "com.android.incallui")
        for (action in listOf(Settings.ACTION_SETTINGS, Intent.ACTION_DIAL, Intent.ACTION_CALL_BUTTON)) {
            packageManager.resolveActivity(Intent(action), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let(exempt::add)
        }
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .enabledInputMethodList.forEach { exempt.add(it.packageName) }
        return packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).mapNotNull { it.activityInfo?.packageName }.toSet() - exempt
    }

    private fun otherHomes(): Set<ComponentName> =
        packageManager
            .queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY,
            )
            .flatMap { entry ->
                val activity = entry.activityInfo
                if (activity == null || activity.packageName == packageName) emptyList()
                else
                    listOfNotNull(activity.name, activity.targetActivity).map {
                        ComponentName.createRelative(activity.packageName, it)
                    }
            }
            .toSet()

    private fun canCheck() =
        connected && subscribed && guard.armed && guard.protectSwitches && watched.isNotEmpty() &&
            Household.unlocked(this)

    private fun confirmSoon() {
        if (!pending) pending = handler.postDelayed(confirm, 400L)
    }

    // Confirm ambiguous window events, silent background-launch refusals and Recents restores
    // with no window event. Reuse the service heartbeat, never poll while locked or opted out.
    private fun checkForeground() {
        val now = System.currentTimeMillis()
        if (!canCheck() || !usage.granted) {
            since = now
            return
        }
        if (checking) return
        val focus = DesktopGuard.lastChildFocus
        val from = SwitchPolicy.lookBackStart(now, since, SystemClock.uptimeMillis(), focus)
        if (from >= now) {
            since = now
            return
        }
        val token = generation
        val packages = watched
        val started = SystemClock.elapsedRealtime()
        checking = true
        worker.execute {
            val target = runCatching {
                val events = getSystemService(UsageStatsManager::class.java).queryEvents(from, now)
                    ?: return@runCatching null
                val window = RecentSwitch(from, now)
                val e = UsageEvents.Event()
                while (events.hasNextEvent() && events.getNextEvent(e)) {
                    when (e.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED -> window.observe(e.timeStamp, e.packageName, true)
                        UsageEvents.Event.ACTIVITY_PAUSED -> window.observe(e.timeStamp, e.packageName, false)
                        UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN ->
                            window.observe(e.timeStamp, null, false)
                    }
                }
                window.target(packages)
            }.getOrNull()
            handler.post {
                checking = false
                if (token != generation || focus != DesktopGuard.lastChildFocus || !canCheck() || !usage.granted ||
                    SystemClock.elapsedRealtime() - started > 750L) return@post
                since = now
                if (target != null) consider(target, home = false, confirmed = true)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            !connected || !subscribed || !guard.armed || !Household.unlocked(this)) return
        if (event.eventTime < DesktopGuard.lastChildFocus) return
        val pkg = event.packageName?.toString() ?: return
        val name = event.className?.toString()
        val home = !name.isNullOrBlank() && ComponentName.createRelative(pkg, name) in homes
        if (!home && (pkg !in watched || !guard.protectSwitches)) return
        val now = SystemClock.uptimeMillis()
        if (!SwitchPolicy.acceptEvent(now, event.eventTime, lastAttempt, pkg == lastTarget, home) ||
            SwitchPolicy.needsConfirmation(name, event.contentChangeTypes)) {
            if (!home) confirmSoon()
            return
        }
        consider(pkg, home, confirmed = false)
    }

    private fun consider(pkg: String, home: Boolean, confirmed: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (confirmed && !SwitchPolicy.acceptEvent(now, now, lastAttempt, pkg == lastTarget, home)) return
        if (!home) {
            val family = runCatching { Family.get(this) }.getOrNull() ?: return
            if (!family.pin.onboarded || family.restAlerts.showingRest) return
            val reading = runCatching { family.data.transact() }.getOrNull() ?: return
            if (!SwitchPolicy.returnToShelf(guard.armed, guard.protectSwitches, Household.adult, pkg,
                    reading.gate, reading.book.sessionApp)) return
            if (!confirmed) confirmSoon()
        }
        lastAttempt = now
        lastTarget = pkg
        // Android and the device firmware may decline a background activity launch.
        try {
            startActivity(
                Intent(this, AppEntryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: RuntimeException) {
            // The family can always use the launcher icon or Android's default Home setting.
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        generation++
        handler.removeCallbacks(confirm)
        handler.removeCallbacks(beat)
        guard.heartbeat(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        generation++
        handler.removeCallbacks(confirm)
        handler.removeCallbacks(beat)
        guard.heartbeat(false)
        worker.shutdownNow()
        Household.unlisten(modeListener)
        guard.unlisten(settingsListener)
        unregisterReceiver(packageListener)
        super.onDestroy()
    }
}
