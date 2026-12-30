package studio.halohome.halokids

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Process
import android.util.LruCache
import java.security.MessageDigest
import java.text.Collator
import studio.halohome.halokids.core.Group

data class AppItem(
    val component: ComponentName,
    val key: String,
    val name: String,
    val icon: Bitmap,
)

@Suppress("DEPRECATION")
class Catalog(private val context: Context) {
    private val pm = context.packageManager
    private val prefs = context.getSharedPreferences("shelf", Context.MODE_PRIVATE)
    private val icons =
        object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }

    // Shared by the guardian, launcher entry and HOME. App scans alone do not track assignments.
    var assignmentRevision = 0L
        private set

    private data class Identity(val key: String, val updated: Long)

    private fun identity(
        component: ComponentName,
        packages: MutableMap<String, PackageInfo>? = null,
    ): Identity {
        val flags =
            if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val pkg = component.packageName
        val p =
            packages?.getOrPut(pkg) { pm.getPackageInfo(pkg, flags) }
                ?: pm.getPackageInfo(pkg, flags)
        val signatures =
            if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures
        val digest = MessageDigest.getInstance("SHA-256")
        val signers =
            signatures
                .orEmpty()
                .map { s ->
                    android.util.Base64.encodeToString(
                        digest.digest(s.toByteArray()),
                        android.util.Base64.NO_WRAP,
                    )
                }
                .sorted()
                .joinToString(",")
        return Identity(
            "${component.flattenToString()}|${p.firstInstallTime}|$signers",
            p.lastUpdateTime,
        )
    }

    fun scan(): List<AppItem> {
        val packages = mutableMapOf<String, PackageInfo>()
        val list =
            pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                0,
            )
        val size = (64 * context.resources.displayMetrics.density).toInt().coerceIn(64, 192)
        val entries =
            list.mapNotNull { info ->
                val a = info.activityInfo ?: return@mapNotNull null
                // Query flags 0 already exclude disabled components and respect user overrides.
                // An alias enabled at runtime can still have enabled=false in the manifest.
                if (a.packageName == context.packageName || !a.exported)
                    return@mapNotNull null
                try {
                    val cmp = ComponentName(a.packageName, a.name)
                    val (key, updated) = identity(cmp, packages)
                    val bitmapKey = "$key|$updated|$size"
                    val icon =
                        icons.get(bitmapKey)
                            ?: Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
                                bitmap ->
                                info.loadIcon(pm).apply {
                                    setBounds(0, 0, size, size)
                                    draw(Canvas(bitmap))
                                }
                                icons.put(bitmapKey, bitmap)
                            }
                    AppItem(cmp, key, info.loadLabel(pm).toString(), icon)
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                } catch (_: RuntimeException) {
                    // A broken or disappearing package should not prevent the other apps from loading.
                    null
                }
            }
        val collator = Collator.getInstance()
        return entries
            .distinctBy { it.component }
            .sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    fun group(item: AppItem): Group? = storedGroup(item.key)

    private fun storedGroup(key: String): Group? {
        val name = prefs.getString(key, null)
        return Group.entries.firstOrNull { it.name == name }
    }

    fun assign(item: AppItem, group: Group?) {
        val previous = this.group(item)
        if (previous == group) return
        if (!prefs.edit().putString(item.key, group?.name).commit()) {
            // SharedPreferences updates its memory map even when the durable write fails.
            prefs.edit().putString(item.key, previous?.name).apply()
            error("Could not persist the application group")
        }
        assignmentRevision++
    }

    internal fun openParentApp(caller: Context, item: AppItem): LaunchIssue? {
        if (!Household.adult) return LaunchIssue.NOT_ALLOWED
        var issue = LaunchIssue.ENTRY
        val target = verifiedComponent(item.key) { issue = it } ?: return issue
        return start(caller, target)
    }

    internal fun childTarget(key: String, onFailure: (LaunchIssue) -> Unit = {}): ComponentName? {
        if (storedGroup(key) == null) {
            onFailure(LaunchIssue.NOT_ALLOWED)
            return null
        }
        return verifiedComponent(key, onFailure)
    }

    private fun verifiedComponent(key: String, onFailure: (LaunchIssue) -> Unit): ComponentName? {
        val component = ComponentName.unflattenFromString(key.substringBefore('|'))
        if (component == null || component.packageName == context.packageName) {
            onFailure(LaunchIssue.ENTRY)
            return null
        }
        val issue = try {
            // Use the same live launcher filter as scan(). getActivityInfo alone may still
            // resolve a component whose MAIN/LAUNCHER filter has been removed by an update.
            val activity = pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setPackage(component.packageName), 0,
            ).firstOrNull {
                val info = it.activityInfo
                info != null && info.exported && info.packageName == component.packageName &&
                    info.name == component.className
            }?.activityInfo
            CatalogLaunch.verify(
                key, identity(component).key,
                activity?.let { ComponentName(it.packageName, it.name).flattenToString() },
                ((activity?.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SUSPENDED) != 0,
            )
        } catch (_: PackageManager.NameNotFoundException) {
            LaunchIssue.ENTRY
        } catch (_: SecurityException) {
            LaunchIssue.BLOCKED
        } catch (_: RuntimeException) {
            LaunchIssue.FAILED
        }
        if (issue != null) onFailure(issue)
        return component.takeIf { issue == null }
    }

    internal fun start(caller: Context, target: ComponentName): LaunchIssue? =
        CatalogLaunch.start(
            explicit = {
                caller.startActivity(
                    Intent.makeMainActivity(target).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                    )
                )
            },
            viaLauncher = {
                context.getSystemService(LauncherApps::class.java)
                    .startMainActivity(target, Process.myUserHandle(), null, null)
            },
        )
}
