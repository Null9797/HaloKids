package studio.halohome.halokids

import android.app.KeyguardManager
import android.content.*
import android.os.Build
import android.os.PowerManager
import studio.halohome.halokids.core.*

/** Single main-thread mode for both the HOME task and the normal launcher icon. */
internal object Household {
    private val mode = FamilyMode()
    val adult
        get() = mode.active

    val generation
        get() = mode.generation

    private var installed = false
    private val observers = linkedSetOf<() -> Unit>()
    private val off =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) end(context)
            }
        }

    fun listen(c: Context, listener: () -> Unit) {
        if (!installed) {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            val app = c.applicationContext
            if (Build.VERSION.SDK_INT >= 33)
                app.registerReceiver(off, filter, Context.RECEIVER_NOT_EXPORTED)
            else app.registerReceiver(off, filter)
            installed = true
        }
        observers.add(listener)
    }

    fun unlisten(listener: () -> Unit) {
        observers.remove(listener)
    }

    fun unlocked(c: Context) =
        c.getSystemService(PowerManager::class.java).isInteractive &&
            !c.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    fun enter(c: Context, verified: Boolean): Boolean {
        val f = Family.get(c)
        if (!verified || !installed || !unlocked(c) || !f.pin.onboarded || !f.pin.configured)
            return false
        f.data.transact(Policy::pause)
        f.reminderEpoch++
        // The in-memory mode suspends the guard. Keep the child's persisted arm for process death.
        f.restAlerts.stopVoice()
        f.restAlerts.cancel()
        f.restAlerts.releasePlayback()
        if (!mode.enter(verified, unlocked(c), true)) return false
        observers.toList().forEach { it() }
        return true
    }

    fun end(c: Context) {
        if (!mode.end()) return
        val f = Family.get(c)
        if (f.pin.onboarded) f.desktop.enterChildHome()
        observers.toList().forEach { it() }
    }
}
