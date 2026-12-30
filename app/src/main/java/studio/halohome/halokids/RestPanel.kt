package studio.halohome.halokids

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import studio.halohome.halokids.core.Reading

/** Shows the actual rest and quiz content when Android declines to bring the activity forward. */
internal class RestPanel(private val app: Context, private val stopVoice: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var attached: Pair<WindowManager, FullRestView>? = null
    private var previewing = false
    val showingRest get() = !previewing && attached?.second?.isShown == true
    private var onScreenLocked: (() -> Unit)? = null
    private val end = Runnable(::close)
    private var clockUpdate: Runnable? = null
    private var openingGuardian = false
    private val guardianLaunchWait = Runnable { openingGuardian = false }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val afterClose = onScreenLocked
            close()
            afterClose?.invoke()
        }
    }

    fun displayUnlocked() =
        app.getSystemService(PowerManager::class.java).isInteractive &&
            !app.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    @Suppress("DEPRECATION") // Layout flags are the equivalent of fitInsetsTypes on older Android.
    fun show(
        reading: Reading,
        preview: Boolean = false,
        onFullRestVisible: () -> Unit = {},
        onLocked: () -> Unit = {},
        onPreviewSeen: () -> Unit = {},
    ): Boolean {
        if (!displayUnlocked()) return false
        dismiss()
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val display =
            app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                ?: return false
        val displayContext = app.createDisplayContext(display)
        val context =
            if (Build.VERSION.SDK_INT >= 30) displayContext.createWindowContext(type, null)
            else displayContext
        val manager = context.getSystemService(WindowManager::class.java)
        val panel = FullRestView(
            context, reading, preview, ::openRestPage, ::openGuardian,
            if (preview) ::dismiss else ::close, onPreviewSeen,
        )
        panel.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        val params = WindowManager.LayoutParams(
            FILL,
            FILL,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                if (Build.VERSION.SDK_INT < 30) WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR else 0,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.FILL
            setTitle("HaloKids 完整休息页")
            if (Build.VERSION.SDK_INT >= 30) {
                // Paint beneath translucent system bars. FullRestView insets its interactive content.
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        return try {
            manager.addView(panel, params)
            previewing = preview
            onScreenLocked = if (preview) null else onLocked
            attached = manager to panel
            panel.requestApplyInsets()
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= 33)
                app.registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED)
            else app.registerReceiver(screenOff, filter)
            val tick = object : Runnable {
                override fun run() {
                    if (attached?.second !== panel) return
                    try {
                        panel.tick()
                    } catch (e: Exception) {
                        Log.w("HaloKidsRest", "Rest refresh failed: " + e.javaClass.simpleName)
                        close()
                        return
                    }
                    if (attached?.second === panel) handler.postDelayed(this, 1000)
                }
            }
            clockUpdate = tick
            handler.postDelayed(tick, 1000)
            if (preview) handler.postDelayed(end, 30_000L)
            if (!preview) {
                // addView may succeed before the system makes the overlay visible. Do not lose
                // the only handoff just because its first animation frame was early.
                val handoff = object : Runnable {
                    private var attempts = 0
                    override fun run() {
                        if (attached?.second !== panel || openingGuardian || Household.adult) return
                        if (!displayUnlocked()) {
                            val afterClose = onScreenLocked
                            close()
                            afterClose?.invoke()
                            return
                        }
                        if ((!panel.isShown || panel.windowVisibility != View.VISIBLE) && ++attempts < 4) {
                            handler.postDelayed(this, 140L)
                            return
                        }
                        openRestPage()
                        if (reading.canChallenge) handler.postDelayed({
                            if (attached?.second === panel && panel.showingRestPage && displayUnlocked())
                                onFullRestVisible()
                        }, 900L)
                    }
                }
                handler.postDelayed(handoff, 80L)
            }
            true
        } catch (e: RuntimeException) {
            Log.w("HaloKidsRest", "Rest window rejected: " + e.javaClass.simpleName)
            dismiss()
            false
        }
    }

    private fun openRestPage() {
        try {
            app.startActivity(
                Intent(app, AppEntryActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (e: RuntimeException) {
            Log.i("HaloKidsRest", "Rest activity unavailable; keeping interactive overlay")
        }
    }

    private fun openGuardian() {
        if (openingGuardian || attached == null) return
        openingGuardian = true
        try {
            app.startActivity(
                Intent(app, GuardianActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            handler.postDelayed(guardianLaunchWait, 2000L)
        } catch (_: RuntimeException) {
            openingGuardian = false
        }
    }

    fun guardianVisible() {
        if (!openingGuardian) return
        handler.removeCallbacks(guardianLaunchWait)
        attached?.second?.visibility = View.INVISIBLE
    }

    fun guardianLeft() {
        if (!openingGuardian) return
        openingGuardian = false
        handler.removeCallbacks(guardianLaunchWait)
        attached?.second?.visibility = View.VISIBLE
    }

    fun guardianVerified() {
        if (openingGuardian) close()
    }

    private fun close() {
        stopVoice()
        dismiss()
    }

    fun dismiss() {
        handler.removeCallbacks(end)
        handler.removeCallbacks(guardianLaunchWait)
        clockUpdate?.let(handler::removeCallbacks)
        clockUpdate = null
        openingGuardian = false
        onScreenLocked = null
        val (manager, panel) = attached ?: return
        attached = null
        runCatching { app.unregisterReceiver(screenOff) }
        runCatching { manager.removeViewImmediate(panel) }
    }
}
