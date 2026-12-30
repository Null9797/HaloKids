package studio.halohome.halokids

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import studio.halohome.halokids.core.HomeChoice

internal enum class SetupAccess(val title: String, val explanation: String, val mark: Mark) {
    NOTIFICATIONS("通知权限", "在其他应用里显示到点提醒，也可以从通知回到休息页。", Mark.INFO),
    HOME("默认桌面", "按系统 Home 键可直接回到 HaloKids。由平板系统提供可选择的桌面。", Mark.HOME),
    ACCESSIBILITY("无障碍自动返回", "孩子误入系统桌面时尝试返回 HaloKids。防跳过需另行开启，仅在本机核对应用标识，不读取屏幕内容。", Mark.SHIELD),
    USAGE("使用情况访问权", "到点时核对前台应用。另开防跳过后，还会在本机复核最近任务切换，不保存使用记录。", Mark.CLOCK),
    OVERLAY("上层显示权限", "允许后，到点可在当前应用上显示休息页和答题入口。是否能跨应用显示由平板系统决定。", Mark.GRID),
}

internal class HaloPermissions(
    private val context: Context,
    private val desktop: DesktopGuard,
    private val rest: RestAlerts,
    private val usage: UsageAccess,
) {
    private val prefs = context.getSharedPreferences("permission_guide", Context.MODE_PRIVATE)

    val firstGuideFinished: Boolean
        get() = prefs.getBoolean("first_pass", false)

    val guideStep: Int
        get() = prefs.getInt("step", 0)

    val finishingHomeChange: Boolean
        get() = prefs.getBoolean("home_change", false)

    fun saveStep(step: Int) {
        prefs.edit().putInt("step", step).remove("home_change").apply()
    }

    fun awaitingHomeChoice(value: Boolean) {
        prefs.edit().putBoolean("home_change", value).apply()
    }

    fun finishGuide() {
        prefs.edit().putBoolean("first_pass", true).remove("step").remove("home_change").apply()
        applyRecommendation()
    }

    fun granted(access: SetupAccess): Boolean =
        when (access) {
            SetupAccess.NOTIFICATIONS -> rest.canShow()
            SetupAccess.HOME -> context.defaultHaloHome()
            SetupAccess.ACCESSIBILITY -> desktop.ready
            SetupAccess.USAGE -> usage.granted
            SetupAccess.OVERLAY -> rest.overlayAllowed
        }

    fun applyRecommendation() {
        // Notification-only tablets also need a countdown. Never override a parent's opt-out.
        rest.defaultNotificationsIfUnset()
    }

    fun openSettings(activity: Activity, access: SetupAccess): Boolean {
        val appUri = Uri.fromParts("package", context.packageName, null)
        val intent =
            when (access) {
                SetupAccess.NOTIFICATIONS ->
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                SetupAccess.HOME -> return activity.requestHaloHome()
                SetupAccess.ACCESSIBILITY -> {
                    desktop.leaveChildHome()
                    desktop.enable()
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                }
                SetupAccess.USAGE -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, appUri)
                SetupAccess.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, appUri)
            }
        if (runCatching { activity.startActivity(intent) }.isSuccess) return true
        if (access == SetupAccess.USAGE)
            return runCatching {
                    activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
                .isSuccess
        return false
    }

    fun requestNotification(activity: Activity, request: Int): Boolean {
        if (
            Build.VERSION.SDK_INT < 33 ||
                activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
        )
            return false
        activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), request)
        return true
    }
}

internal fun Context.haloHomeRoleHeld(): Boolean? {
    if (Build.VERSION.SDK_INT < 29) return null
    return runCatching {
        val roles = getSystemService(RoleManager::class.java) ?: return@runCatching null
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) roles.isRoleHeld(RoleManager.ROLE_HOME)
        else null
    }.getOrNull()
}

internal fun Context.resolvesToHaloHome(): Boolean? =
    runCatching {
        packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName?.let { it == packageName }
    }.getOrNull()

internal fun Context.defaultHaloHome(): Boolean =
    HomeChoice.resolve(haloHomeRoleHeld(), resolvesToHaloHome()) == HomeChoice.ACTIVE

internal const val REQUEST_HOME_ROLE = 42

@Suppress("DEPRECATION") // The system role dialog identifies the caller via the result request.
internal fun Activity.requestHaloHome(): Boolean {
    if (Build.VERSION.SDK_INT >= 29 &&
        runCatching {
            val roles = getSystemService(RoleManager::class.java) ?: return@runCatching false
            if (!roles.isRoleAvailable(RoleManager.ROLE_HOME)) return@runCatching false
            // The role dialog may immediately return success for a stale role holder.
            // A user can make an explicit new choice in the system settings instead.
            if (roles.isRoleHeld(RoleManager.ROLE_HOME)) return@runCatching false
            startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST_HOME_ROLE)
            true
        }.getOrDefault(false)
    ) return true

    return launchSystemHomeSettings()
}

internal fun Activity.launchSystemHomeSettings(): Boolean =
    runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }.isSuccess
