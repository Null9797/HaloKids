package studio.halohome.halokids

import android.app.Activity
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** Optional extra confirmation before uninstall. Android retains full control of deactivation. */
class RemovalAdmin : DeviceAdminReceiver()

internal class RemovalProtection(context: Context) {
    private val adminComponent = ComponentName(context, RemovalAdmin::class.java)
    private val manager = context.getSystemService(DevicePolicyManager::class.java)
    val supported = manager != null &&
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN)

    val active: Boolean
        get() = supported && runCatching { manager.isAdminActive(adminComponent) }.getOrDefault(false)

    fun request(activity: Activity) {
        check(supported)
        activity.startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, activity.getString(R.string.removal_details))
        })
    }

    fun deactivate() {
        if (active) manager.removeActiveAdmin(adminComponent)
    }
}
