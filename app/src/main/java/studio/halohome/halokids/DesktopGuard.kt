package studio.halohome.halokids

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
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
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import java.util.UUID
import studio.halohome.halokids.core.DesktopHealth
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
        get() = !Household.adult && DesktopHealth.armed(
            wanted, boot, preferences.getInt(ARMED_BOOT, Int.MIN_VALUE).takeUnless { it == Int.MIN_VALUE },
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
        if (!wanted || armed) return
        preferences.edit().putInt(ARMED_BOOT, boot).apply()
    }

    fun leaveChildHome() = preferences.edit().remove(ARMED_BOOT).apply()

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
    private val beat = object : Runnable {
        override fun run() {
            if (!connected) return
            guard.heartbeat(serviceInfo != null)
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
        subscribe()
        handler.removeCallbacks(beat)
        beat.run()
    }

    private fun subscribe() {
        if (!connected) return
        homes = if (guard.armed) otherHomes() else emptySet()
        val info = serviceInfo ?: return
        val launchers = homes.mapTo(mutableSetOf()) { it.packageName }
        watched = if (guard.armed && guard.protectSwitches) {
            runCatching { switchTargets() - launchers }.getOrDefault(emptySet())
        } else emptySet()
        info.packageNames = (launchers + watched).toTypedArray()
        info.eventTypes = if (homes.isEmpty() && watched.isEmpty()) 0 else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        serviceInfo = info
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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (
            event == null ||
                event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.contentChangeTypes != 0 ||
                !guard.armed
        )
            return
        val pkg = event.packageName?.toString() ?: return
        val name = event.className?.toString() ?: return
        if (name.isBlank()) return
        val home = ComponentName.createRelative(pkg, name) in homes
        if (!home && (pkg !in watched || !guard.protectSwitches ||
                name.startsWith("android.widget.") || name.startsWith("android.view."))) return
        val now = SystemClock.uptimeMillis()
        if (!SwitchPolicy.acceptEvent(now, event.eventTime, lastAttempt, pkg == lastTarget, home)) return
        if (
            !getSystemService(PowerManager::class.java).isInteractive ||
                getSystemService(KeyguardManager::class.java).isKeyguardLocked
        )
            return

        if (!home) {
            val family = Family.get(this)
            if (!family.pin.onboarded) return
            val reading = runCatching { family.data.transact() }.getOrNull() ?: return
            if (!SwitchPolicy.returnToShelf(guard.armed, guard.protectSwitches, Household.adult, pkg,
                    reading.gate, reading.book.sessionApp)) return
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
        handler.removeCallbacks(beat)
        guard.heartbeat(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        handler.removeCallbacks(beat)
        guard.heartbeat(false)
        guard.unlisten(settingsListener)
        unregisterReceiver(packageListener)
        super.onDestroy()
    }
}
