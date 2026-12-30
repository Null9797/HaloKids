package studio.halohome.halokids

import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import studio.halohome.halokids.core.*

internal enum class Screen {
    INTRO,
    PIN,
    HOME,
    REST,
    QUIZ,
    RESULT,
    PARENT,
    APPS,
    TIME,
    QUIZ_RULES,
    SYSTEM,
    VOICE,
    AUTHOR,
    FEEDBACK,
    ADD_TODAY,
    ERROR,
}

internal val adminScreens =
    setOf(
        Screen.PARENT,
        Screen.APPS,
        Screen.TIME,
        Screen.QUIZ_RULES,
        Screen.SYSTEM,
        Screen.VOICE,
        Screen.AUTHOR,
        Screen.FEEDBACK,
        Screen.ADD_TODAY,
    )

private val childScreens = setOf(Screen.HOME, Screen.REST, Screen.QUIZ, Screen.RESULT)

internal class Family(context: Context) {
    val clock = DeviceClock(context)
    val data = Ledger(clock, LocalRecord(context))
    val pin = PinVault(context, clock)
    val apps = Catalog(context)
    val desktop = DesktopGuard(context)
    val crypto = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    val appList = CatalogLoader(
        Executors.newSingleThreadExecutor(),
        java.util.concurrent.Executor { main.post(it) },
        apps::scan,
    )
    val usageAccess = UsageAccess(context)
    val restAlerts = RestAlerts(context, usageAccess)
    val permissions = HaloPermissions(context, desktop, restAlerts, usageAccess)
    val updates = UpdateCenter(context)
    // Shared by both child entry points and touched only on the main thread.
    var reminderEpoch = 0L
    var savedShelf = Group.LEARN

    companion object {
        private var instance: Family? = null

        @Synchronized
        fun get(c: Context) = instance ?: Family(c.applicationContext).also { instance = it }
    }
}

open class HomeActivity : Activity() {
    private lateinit var family: Family
    internal val vault
        get() = family.pin

    internal val catalog
        get() = family.apps

    internal val desktop
        get() = family.desktop

    internal val permissions
        get() = family.permissions

    internal val updates
        get() = family.updates

    internal lateinit var reading: Reading
    internal var screen = Screen.HOME
    internal var group = Group.LEARN
    internal var apps: List<AppItem> = emptyList()
    internal var appSelection: ComponentName? = null
    internal var appListPosition = 0
    internal var appListTop = 0
    internal var scanning = true
    internal var scanFailed = false
    private var scanGeneration = 0
    internal lateinit var voice: TimeVoice
    internal val restAlerts
        get() = family.restAlerts

    private var sky:SkyDesk?=null
    private var adultAccessGranted=false
    internal val modePin get()=guardian && vault.onboarded && intent.getBooleanExtra("switch_parent",false)
    internal fun skyActive()=active && !isFinishing && !isDestroyed && ::reading.isInitialized
    internal fun skyReturningSystem(){returnToRestSettings=true}
    internal fun skyCancelledSystem(){returnToRestSettings=false}
    internal fun skyRefresh(){sync(true)}
    private val modeListener:()->Unit={
        voice.stop()
        cancelRewardReturn()
        grantUntil=0
        sensitiveGeneration++
        painted=null
        if(!Household.adult) {
            sky?.hide()
            if(guardian)finish()
            else if(active)guarded{sync(true)}
        }
    }
    private fun skyFallback(){
        sky?.dispose()
        sky=null
        if(Household.adult)Household.end(this)
        if(guardian){grantUntil=0;screen=Screen.PIN}
        painted=null
        if(screen==Screen.ERROR) fatal() else if(active)guarded{sync(true)}
    }
    private fun onSystemBack(){
        if(sky!=null && screen!=Screen.ERROR)sky?.back() else back()
    }
    private var active = false
    private var leavingForApp = false
    private var openingGuardian = false
    private var openUpdatesAfterPin = false
    private var waitingForVisibleReturn = false
    private var legacyIconPending = false
    private var reminderEpoch = -1L
    private var suppressRotationGreeting = false
    private var lastGreeting = -5000L
    private var rewardReturnId: Long? = null
    private val rewardReturn = Runnable {
        val id = rewardReturnId ?: return@Runnable
        rewardReturnId = null
        if (active && screen == Screen.RESULT)
            guarded {
                val target =
                    if (hasWindowFocus() && unlockedDisplay())
                        family.rewardTarget(family.data.transact())
                    else null
                if (target == null || !launchSession(target, id)) sync(true)
            }
    }

    internal val returningAfterQuiz: Boolean
        get() = rewardReturnId != null

    private fun appReminderReading(): Reading? {
        if (
            !leavingForApp ||
                reminderEpoch != family.reminderEpoch ||
                hasWindowFocus() ||
                !unlockedDisplay()
        )
            return null
        return runCatching { family.data.transact() }.getOrNull()
    }

    private val warningReminder = Runnable {
        val r = appReminderReading()
        if (r != null && r.gate == Gate.RUNNING && r.segment <= MINUTE)
            voice.speak(VoiceEvent.SOON, listOf("soon"))
    }

    private val restReminder = Runnable {
        val r = appReminderReading()
        if (r != null) runCatching { restAlerts.prompt(r) }
    }

    // An outgoing task can keep (or momentarily regain) focus during a cold start.
    // Never cancel a live session just because Android hasn't completed the transition yet.
    private var returnCandidate: FocusedReturn? = null
    private val confirmReturn = Runnable {
        if (active && hasWindowFocus() && unlockedDisplay()) completeVisibleReturn(confirmed = true)
        else cancelReturnConfirmation()
    }
    private val checkLaunch = Runnable {
        if (active && leavingForApp && !waitingForVisibleReturn && reminderEpoch == family.reminderEpoch) {
            waitingForVisibleReturn = true
            if (hasWindowFocus() && unlockedDisplay()) {
                completeVisibleReturn(confirmed = true)
                if (screen == Screen.HOME) tell("系统没有切换到应用，计时已暂停，请再试一次。")
            }
        }
    }

    private fun cancelReturnConfirmation() {
        handler.removeCallbacks(confirmReturn)
        returnCandidate = null
    }

    private fun greet() {
        if (Household.adult) return
        val now = SystemClock.elapsedRealtime()
        if (screen in setOf(Screen.HOME, Screen.REST) && now - lastGreeting > 1200) {
            lastGreeting = now
            if (
                screen == Screen.REST &&
                    restAlerts.announceRestPage(reading, includeBalances = true)
            ) {
                voice.stop()
                return
            }
            restAlerts.stopVoice()
            voice.speak(VoiceEvent.RETURN, VoiceLines.home(reading))
        }
    }

    private var grantUntil = 0L
    private var sensitiveGeneration = 0L
    internal var pinBusy = false
    internal var pinError = ""
    internal var dialog: android.app.Dialog? = null
    private var dialogGlassVisible = false
    private var dialogBlur: android.graphics.RenderEffect? = null
    internal var dynamic: ((Reading) -> Unit)? = null
    private var painted: Screen? = null
    private var lastGate: Gate? = null
    private var lastDay = Long.MIN_VALUE
    private var autoScroll = 0
    private lateinit var frame: FrameLayout
    internal lateinit var sheet: LinearLayout
    private var pageScroll: ScrollView? = null
    internal var shelfGrid: android.widget.GridView? = null
    private var shelfPosition = 0
    private var mountedHome: HomeKey? = null
    private data class HomeKey(val width: Int, val height: Int, val font: Float, val default: Boolean)
    private lateinit var pageBody: FrameLayout
    private lateinit var toolbar: FrameLayout
    private var configuredToolbar = ""
    private var mountedAdmin: AdminLayout? = null

    // At most one sheet per stable settings page. Never retain a PIN or a live balance.
    private data class FormKey(val size: GuardianSizing, val rules: Rules)

    private val forms = mutableMapOf<Screen, Pair<FormKey, LinearLayout>>()

    private data class AdminLayout(
        val size: GuardianSizing,
        val nav: GuardianRail,
        val pane: FrameLayout,
    )

    internal var refreshShelf: (() -> Unit)? = null
    private val guardian
        get() = this is GuardianActivity

    internal val quickTimePin
        get() = guardian && vault.onboarded && intent.getBooleanExtra(EXTRA_QUICK_TIME, false)

    internal var wide = false
    internal var splitHome = false
    internal var parentWide = false
    internal var parentTabs = false
    internal var contentDp = 0
    internal var viewportDp = 0
    internal var guardianSizing = GuardianSizing(0, 0, false, false, 1f)
    private val handler = Handler(Looper.getMainLooper())
    private val random = SecureRandom()
    private val beat =
        object : Runnable {
            override fun run() {
                if (active) {
                    guarded {
                        when {
                            !::reading.isInitialized -> sync(true)
                            !guardian && waitingForVisibleReturn && hasWindowFocus() ->
                                completeVisibleReturn()
                            screen == Screen.PIN -> dynamic?.invoke(reading)
                            (screen == Screen.SYSTEM || screen==Screen.INTRO && sky!=null) &&
                                (hasGrant() || screen==Screen.INTRO) &&
                                (lastOverlayStatus != restAlerts.permissionStatus ||
                                    lastDesktopConnected != desktop.serviceConnected) -> sync(true)
                            screen in adminScreens && hasGrant() -> Unit
                            screen == Screen.INTRO -> Unit
                            else -> sync(false)
                        }
                    }
                    handler.postDelayed(this, 850)
                }
            }
        }
    private val updateChanged: () -> Unit = {
        if (active && screen == Screen.FEEDBACK && hasGrant()) guarded { sync(true) }
        else showUpdateNotice()
    }
    private var packageReceiverRegistered = false
    private var warnedAboutDesktop = false
    private var warnedAboutHomeChoice = false
    private val checkDesktop = Runnable {
        if (active && ::family.isInitialized && screen != Screen.ERROR) {
            val warning = !Household.adult && desktop.wanted && !desktop.ready
            if (warning && !warnedAboutDesktop)
                tell("自动返回未连接，请家长到「桌面与恢复」检查。")
            warnedAboutDesktop = warning
            if (sky != null && !guardian && !Household.adult && screen == Screen.HOME && !warning) {
                val held = haloHomeRoleHeld()
                val resolved = resolvesToHaloHome()
                val choice = HomeChoice.resolve(held, resolved)
                if (!warnedAboutHomeChoice) {
                    when (choice) {
                        HomeChoice.INCONSISTENT ->
                            tell("Home 键仍指向其他入口，请家长在「桌面与恢复」重新选择。")
                        HomeChoice.UNVERIFIED ->
                            tell("请家长按 Home 键，确认能否返回 HaloKids。")
                        HomeChoice.NOT_SET ->
                            tell("当前未设为默认桌面，仍可从 HaloKids 图标进入。")
                        else -> Unit
                    }
                }
                warnedAboutHomeChoice = choice != HomeChoice.ACTIVE
            }
        }
    }
    private val pkgChanges =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (::family.isInitialized) {
                    family.appList.invalidate()
                    if (active) scan()
                }
            }
        }

    @Suppress("DEPRECATION")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        frame = FrameLayout(this).apply { background = pageSurface() }
        voice = TimeVoice(this)
        suppressRotationGreeting = lastNonConfigurationInstance == true
        if (guardian) screen = Screen.PIN
        legacyIconPending = isLegacyIcon(intent)
        val shell = col()
        toolbar = FrameLayout(this)
        pageBody = FrameLayout(this)
        shell.put(toolbar)
        shell.put(pageBody, FILL, 0, 1f)
        frame.addView(shell, FrameLayout.LayoutParams(FILL, FILL))
        setContentView(frame)
        frame.setOnApplyWindowInsetsListener { v, inset ->
            if (Build.VERSION.SDK_INT >= 30) {
                val edges =
                    inset.getInsets(
                        WindowInsets.Type.systemBars() or
                            WindowInsets.Type.displayCutout() or
                            WindowInsets.Type.ime()
                    )
                v.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            }
            inset
        }
        shell.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            val widthChanged = r - l != or - ol
            val heightChanged = b - t != ob - ot
            // A navigation bar can resize the inner shell without changing the window bounds.
            if (active && r > l && (widthChanged || heightChanged && screen != Screen.PIN)) {
                shell.post {
                    if (active && (widthChanged || screen != Screen.PIN)) guarded { sync(true) }
                }
            }
        }
        val savedGroup = state?.getString("group")
        group = Group.entries.firstOrNull { it.name == savedGroup } ?: Group.LEARN
        autoScroll = state?.getInt("page_scroll") ?: 0
        shelfPosition = state?.getInt("shelf_position") ?: 0
        if (Build.VERSION.SDK_INT >= 33)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) {
                onSystemBack()
            }
        guarded {
            family = Family.get(this)
            Household.listen(this,modeListener)
            if(!guardian)group=family.savedShelf
            sky=runCatching{SkyDesk(this,frame,::skyFallback)}.getOrNull()
            if (sky==null && Household.adult) Household.end(this)
            openUpdatesAfterPin = guardian &&
                (state?.getBoolean(EXTRA_UPDATES) ?: intent.getBooleanExtra(EXTRA_UPDATES, false))
            updates.addListener(updateChanged)
        }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pkgChanges, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(pkgChanges, filter)
        packageReceiverRegistered = true
    }

    override fun onConfigurationChanged(newConfig:android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        frame.requestApplyInsets()
        if(active && ::family.isInitialized)frame.post{if(active)guarded{sync(true)}}
    }

    override fun onRetainNonConfigurationInstance(): Any = true

    private var defaultHomeOnResume: Boolean? = null
    private var askedFirstPermissions = false

    override fun onResume() {
        super.onResume()
        defaultHomeOnResume = null
        openingGuardian = false
        active = true
        if (::family.isInitialized && screen != Screen.ERROR) {
            if (Household.adult && !unlockedDisplay()) Household.end(this)
            if (!redirectLegacyIcon()) {
                sky?.onResume()
                permissions.applyRecommendation()
                if (
                    !guardian &&
                        !vault.configured &&
                        (!permissions.firstGuideFinished || permissions.finishingHomeChange) &&
                        !askedFirstPermissions
                ) {
                    askedFirstPermissions = true
                    sky?.beginFirstGuide() ?: openPermissionGuide()
                }
                scan()
                if (guardian) {
                    family.crypto.execute { runCatching { vault.warm() } }
                    if(sky!=null && Household.adult && !adultAccessGranted && unlockedDisplay()){
                        adultAccessGranted=true
                        grantUntil=SystemClock.elapsedRealtime()+180_000L
                        screen=Screen.PARENT
                    }
                    guarded { sync(true) }
                } else {
                    if(sky!=null) {
                        group=family.savedShelf
                        painted=null
                    }
                    waitingForVisibleReturn = true
                    if (hasWindowFocus()) completeVisibleReturn()
                    else guarded { sync(painted == null) }
                }
            }
        }
        handler.removeCallbacks(beat)
        handler.postDelayed(beat, 700)
        handler.removeCallbacks(checkDesktop)
        handler.postDelayed(checkDesktop, 1_200)
    }

    private fun unlockedDisplay() =
        getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked

    private fun isLegacyIcon(intent: Intent) =
        javaClass == HomeActivity::class.java &&
            intent.action == Intent.ACTION_MAIN &&
            !intent.hasCategory(Intent.CATEGORY_HOME)

    private fun redirectLegacyIcon(): Boolean {
        if (!legacyIconPending) return false
        legacyIconPending = false
        return try {
            startActivity(
                Intent(this, AppEntryActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun armDesktopReturn() {
        if (!Household.adult && screen in childScreens) desktop.enterChildHome()
    }

    private fun completeVisibleReturn(confirmed: Boolean = false) {
        if (
            guardian || !active || !hasWindowFocus() || !unlockedDisplay() || screen == Screen.ERROR
        )
            return
        if (leavingForApp && !waitingForVisibleReturn) return
        if (waitingForVisibleReturn) {
            if (!confirmed) {
                if (returnCandidate != null) return
                val snapshot = runCatching { family.data.transact() }.getOrElse { fatal(); return }
                returnCandidate = FocusedReturn.capture(snapshot)
                if (returnCandidate != null) {
                    handler.postDelayed(confirmReturn, FocusedReturn.SETTLE_MS)
                    return
                }
            }
            val candidate = returnCandidate
            cancelReturnConfirmation()
            waitingForVisibleReturn = false
            leavingForApp = false
            family.reminderEpoch++
            handler.removeCallbacks(checkLaunch)
            handler.removeCallbacks(restReminder)
            handler.removeCallbacks(warningReminder)
            guarded {
                val fresh = family.data.transact { now ->
                    candidate?.pause(now) ?: Policy.pause(now)
                }
                // A second launcher task may already have opened a new timed app.
                if (fresh.book.run != null) return@guarded
                // Keep playback paused during the handoff from the foreground timer or the overlay.
                if (!Household.adult) restAlerts.pausePlayback(fresh)
                restAlerts.cancel()
                sync(painted == null, fresh)
                if (screen == Screen.HOME) refreshShelf?.invoke()
                if (!suppressRotationGreeting) greet()
            }
            suppressRotationGreeting = false
        }
        armDesktopReturn()
        checkForUpdatesOnHome()
    }

    private fun canShowUpdateNotice() =
        active && !guardian && !Household.adult && !openingGuardian && !leavingForApp && screen == Screen.HOME &&
            vault.onboarded && hasWindowFocus() && unlockedDisplay()

    private fun checkForUpdatesOnHome() {
        if (canShowUpdateNotice()) {
            updates.check(manual = false)
            showUpdateNotice()
        }
    }

    private fun showUpdateNotice() {
        if (!canShowUpdateNotice() || dialog?.isShowing == true) return
        val next = updates.unseenOffer() ?: return
        sky?.let { it.notice(next);updates.acknowledge(next);return }
        glassDialog(
            "发现新版 HaloKids",
            label("v" + next.version + " 已发布，请家长验证密码后查看和下载。", 16, muted),
            listOf(GlassAction("稍后"), GlassAction("家长设置", true) { popup ->
                // Reserve focus before dismissing so the restored home cannot prompt over the PIN.
                openGuardian(update = true)
                popup.dismiss()
            }),
        )
        updates.acknowledge(next)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) cancelReturnConfirmation()
        if (hasFocus && ::family.isInitialized) {
            if (guardian) restAlerts.guardianVisible()
            else completeVisibleReturn()
        }
    }

    override fun onPause() {
        active = false
        if (guardian || Household.adult) sky?.hide()
        handler.removeCallbacks(checkDesktop)
        if (rewardReturnId != null) {
            cancelRewardReturn()
            painted = null
        }
        if (::family.isInitialized) {
            if (guardian && !isChangingConfigurations) restAlerts.guardianLeft()
            if (screen in setOf(Screen.REST, Screen.QUIZ, Screen.RESULT)) {
                if (isChangingConfigurations) restAlerts.releasePlaybackAfterRotation()
                else restAlerts.releasePlayback()
            }
        }
        handler.removeCallbacks(checkLaunch)
        cancelReturnConfirmation()
        if (!leavingForApp) voice.stop()
        if (screen == Screen.REST && ::family.isInitialized) restAlerts.stopVoice()
        grantUntil = 0
        sensitiveGeneration++
        pinBusy = false
        pinError = ""
        handler.removeCallbacks(beat)
        dialog?.dismiss()
        dialog = null
        setDialogGlass(false)
        if (screen in adminScreens || screen == Screen.PIN) {
            screen = if (guardian) Screen.PIN else Screen.HOME
            pageBody.removeAllViews()
            forms.clear()
            mountedAdmin = null
            painted = null
        }
        super.onPause()
    }

    override fun onDestroy() {
        Household.unlisten(modeListener)
        sky?.dispose()
        sky=null
        cancelRewardReturn()
        handler.removeCallbacks(checkLaunch)
        handler.removeCallbacks(restReminder)
        handler.removeCallbacks(warningReminder)
        voice.close()
        if (::family.isInitialized) updates.removeListener(updateChanged)
        handler.removeCallbacks(checkDesktop)
        if (packageReceiverRegistered) {
            unregisterReceiver(pkgChanges)
            packageReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean(EXTRA_UPDATES, openUpdatesAfterPin)
        out.putString("group", group.name)
        out.putInt("page_scroll", pageScroll?.scrollY ?: 0)
        out.putInt("shelf_position", shelfGrid?.firstVisiblePosition ?: 0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (guardian) return
        cancelRewardReturn()
        legacyIconPending = isLegacyIcon(intent)
        if (active && redirectLegacyIcon()) return
        grantUntil = 0
        sensitiveGeneration++
        dialog?.dismiss()
        screen = Screen.HOME
        waitingForVisibleReturn = true
        if (active && ::family.isInitialized) {
            if (hasWindowFocus()) completeVisibleReturn() else guarded { sync(true) }
        }
    }

    // Android 13+ uses the platform OnBackInvokedDispatcher registered in onCreate.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Deprecated("Used on Android 8–12")
    override fun onBackPressed() = onSystemBack()

    internal fun back() {
        when (screen) {
            Screen.ADD_TODAY -> navigate(Screen.HOME)
            Screen.PIN ->
                navigate(if (vault.configured && vault.onboarded) Screen.HOME else Screen.INTRO)
            Screen.APPS,
            Screen.TIME,
            Screen.QUIZ_RULES,
            Screen.SYSTEM,
            Screen.VOICE,
            Screen.AUTHOR,
            Screen.FEEDBACK -> navigate(Screen.PARENT)
            Screen.PARENT -> {
                grantUntil = 0
                navigate(Screen.HOME)
            }
            Screen.RESULT -> command { it.book.copy(receipt = null) }
            Screen.QUIZ ->
                choose("先休息一会儿？", arrayOf("继续答题", "结束本轮挑战")) { n ->
                    if (n == 1) command { it.book.copy(challenge = null) }
                }
            Screen.INTRO,
            Screen.HOME -> if (this is AppEntryActivity || !isDefaultHome()) moveTaskToBack(true)
            Screen.REST -> Unit
            Screen.ERROR -> moveTaskToBack(true)
        }
    }

    internal fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (_: Exception) {
            fatal()
        }
    }

    private fun fatal() {
        grantUntil = 0
        screen = Screen.ERROR
        if (::family.isInitialized) desktop.leaveChildHome()
        dynamic = null
        dialog?.dismiss()
        sky?.let { it.fatal();return }
        frame.removeAllViews()
        val box =
            col().apply {
                pad(24)
                put(label("请家长检查本地设置", 26).heading())
                gap(18)
                put(label("暂时无法安全读取或保存规则。请先检查平板剩余空间，再重新打开 HaloKids。", 18))
                gap(20)
                put(label(recoveryText, 16, muted))
                gap(16)
                put(button("打开系统桌面选择", white, Mark.HOME) { systemHomes() })
            }
        frame.addView(ScrollView(this).apply { addView(box) })
    }

    private fun scan() {
        val token = ++scanGeneration
        family.appList.load { result ->
            if (active && !isDestroyed && token == scanGeneration) updateApps(result)
        }
    }

    private fun updateApps(result: Result<List<AppItem>>) {
        val next = result.getOrDefault(apps)
        val changed = apps != next || scanning || scanFailed != result.isFailure
        apps = next
        scanning = false
        scanFailed = result.isFailure
        if (!changed) return
        if (screen == Screen.HOME) guarded { if(sky!=null && ::reading.isInitialized)sky?.show(reading) else refreshShelf?.invoke() }
        else if (screen == Screen.APPS || screen == Screen.PARENT) guarded { sync(true) }
    }

    internal fun retryScan() {
        scanning = true
        scanFailed = false
        family.appList.invalidate()
        scan()
        guarded { sync(true) }
    }

    internal fun openGuardian(quickTime: Boolean = false, update: Boolean = false, mode:Boolean=false) {
        if (guardian || openingGuardian) return
        // A deliberate tap during the brief Recents transition is a real return too.
        if (waitingForVisibleReturn) completeVisibleReturn(confirmed = true)
        openingGuardian = true
        try {
            startActivity(
                Intent(this, GuardianActivity::class.java)
                    .putExtra("switch_parent",mode)
                    .putExtra(EXTRA_QUICK_TIME, quickTime)
                    .putExtra(EXTRA_UPDATES, update)
            )
        } catch (_: ActivityNotFoundException) {
            openingGuardian = false
            tell("请重新打开 HaloKids，再进入家长设置。")
        }
    }

    internal fun navigate(to: Screen) {
        if (to == Screen.PIN && !guardian) {
            openGuardian()
            return
        }
        if (guardian && (to == Screen.HOME || to == Screen.INTRO)) {
            grantUntil = 0
            finish()
            return
        }
        if (to != screen) {
            autoScroll = 0
            sensitiveGeneration++
            pinError = ""
            pinBusy = false
        }
        if (screen in adminScreens && to !in adminScreens) grantUntil = 0
        screen = to
        guarded {
            sync(true)
            if (to == Screen.FEEDBACK) updates.check(manual = false)
        }
    }

    private var returnToRestSettings = false

    internal fun openUpdateDestination(destination: Intent) {
        openUpdatesAfterPin = true
        try {
            startActivity(destination)
        } catch (_: ActivityNotFoundException) {
            openUpdatesAfterPin = false
            tell("系统未提供此安装入口。")
        } catch (_: SecurityException) {
            openUpdatesAfterPin = false
            tell("系统禁止了本次安装，请检查设备的安装权限。")
        }
    }

    internal var lastOverlayStatus: String? = null
    internal var lastDesktopConnected = false

    internal fun openPermissionGuide() {
        val guide = {
            if (guardian) returnToRestSettings = true
            startActivity(Intent(this, PermissionGuideActivity::class.java))
        }
        if (guardian) parent(guide) else if (!vault.configured) guide()
    }

    internal fun openPermissionSetting(access: SetupAccess) =
        openParentSystemSetting("系统未提供此入口，可以从设备设置查找相关权限。") {
            permissions.openSettings(this, access)
        }

    private fun openParentSystemSetting(unavailable: String, open: () -> Boolean) = parent {
        val wasArmed = desktop.armed
        desktop.leaveChildHome()
        returnToRestSettings = true
        if (!open()) {
            if (wasArmed) desktop.enterChildHome()
            returnToRestSettings = false
            tell(unavailable)
        }
    }

    internal fun openOverlaySettings() = openPermissionSetting(SetupAccess.OVERLAY)

    internal fun restNotificationOptions() = parent {
        val options = arrayOf("开启跨应用休息通知", "关闭跨应用休息通知", "系统通知权限")
        choose("休息通知", options, if (restAlerts.enabled) 0 else 1) { index ->
            parent {
                when (index) {
                    0 ->
                        if (!permissions.requestNotification(this, REST_PERMISSION_REQUEST)) {
                            restAlerts.setEnabled(true)
                            if (restAlerts.canShow()) sync(true)
                            else openPermissionSetting(SetupAccess.NOTIFICATIONS)
                        }
                    1 -> {
                        restAlerts.setEnabled(false)
                        sync(true)
                    }
                    2 -> openPermissionSetting(SetupAccess.NOTIFICATIONS)
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        names: Array<out String>,
        grants: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, names, grants)
        if (requestCode == REST_PERMISSION_REQUEST) {
            val allowed = grants.firstOrNull() == PackageManager.PERMISSION_GRANTED
            restAlerts.setEnabled(allowed)
            permissions.applyRecommendation()
            if (active && hasGrant() && screen == Screen.SYSTEM) guarded { sync(true) }
        }
    }

    internal fun hasGrant() = active && SystemClock.elapsedRealtime() < grantUntil

    internal fun parent(block: () -> Unit) {
        if (!hasGrant()) {
            grantUntil = 0
            dialog?.dismiss()
            navigate(Screen.PIN)
            return
        }
        guarded(block)
    }

    internal fun command(edit: (Reading) -> Book) {
        guarded {
            val next = family.data.transact(edit)
            if (
                screen == Screen.QUIZ &&
                    next.book.receipt != null &&
                    family.rewardTarget(next) != null
            ) {
                rewardReturnId = next.book.receipt.id
                handler.postDelayed(rewardReturn, REWARD_RETURN_DELAY)
            } else if (screen == Screen.RESULT && next.book.receipt == null) cancelRewardReturn()
            sync(true, next)
        }
    }

    private fun cancelRewardReturn() {
        rewardReturnId = null
        handler.removeCallbacks(rewardReturn)
    }

    internal fun changeRules(edit: (Rules) -> Rules) = parent {
        command { Policy.revise(it, edit(it.book.rules)) }
    }

    internal fun startQuiz() {
        restAlerts.stopVoice()
        command { Policy.startQuiz(it, random.nextLong()) }
    }

    internal fun grantTime(shown: Reading, kind: TimeCredit, minutes: Int) = parent {
        val quick = screen == Screen.ADD_TODAY && quickTimePin
        if (!quick && screen != Screen.PARENT && screen != Screen.ADD_TODAY) return@parent
        var changed = false
        var overflow = false
        val current =
            family.data.transact { fresh ->
                if (
                    fresh.day != shown.day ||
                        (kind == TimeCredit.REST && fresh.book.restUntil != shown.book.restUntil)
                )
                    fresh.book
                else
                    try {
                        Policy.credit(fresh, kind, minutes).also { changed = it != fresh.book }
                    } catch (_: ArithmeticException) {
                        overflow = true
                        return@transact fresh.book
                    }
            }
        if (changed) {
            tell(kind.title + "已增加 " + minutes + " 分钟。")
            if (quick || screen == Screen.ADD_TODAY) navigate(Screen.HOME) else sync(true, current)
        } else {
            tell(if (overflow) "分钟数超出可存储范围，请重新输入。" else "休息状态或日期已变化，请重新选择。")
            sync(true, current)
        }
    }

    private fun sync(force: Boolean, current: Reading? = null) {
        if (screen == Screen.ERROR) return
        val previous = if (::reading.isInitialized) reading else null
        reading = current ?: family.data.transact()
        val restOptionsChanged =
            screen == Screen.REST &&
                previous != null &&
                (previous.canChallenge != reading.canChallenge ||
                    previous.book.rules.quiz != reading.book.rules.quiz ||
                    previous.book.attempted != reading.book.attempted ||
                    previous.book.awards != reading.book.awards)
        if (screen in adminScreens && !hasGrant()) {
            sky?.timeout()
            dialog?.dismiss()
            sensitiveGeneration++
            screen = Screen.PIN
        }
        if (screen !in adminScreens && screen != Screen.PIN) {
            screen =
                when {
                    !vault.configured || !vault.onboarded -> Screen.INTRO
                    !guardian && Household.adult -> Screen.HOME
                    reading.gate == Gate.CLOSED || reading.gate == Gate.DAILY -> Screen.REST
                    reading.book.receipt != null -> Screen.RESULT
                    reading.book.challenge != null -> Screen.QUIZ
                    reading.gate == Gate.REST -> Screen.REST
                    else -> Screen.HOME
                }
        }
        val enteringNewScreen = painted != screen
        if (
            force ||
                restOptionsChanged ||
                enteringNewScreen ||
                (screen in setOf(Screen.HOME, Screen.REST) &&
                    (lastGate != reading.gate || lastDay != reading.day))
        )
            paint()
        else dynamic?.invoke(reading)
        if (!guardian && enteringNewScreen && active && hasWindowFocus()) {
            if (screen == Screen.REST || screen == Screen.QUIZ) restAlerts.pausePlayback(reading)
            else if (screen == Screen.HOME) {
                restAlerts.releasePlayback()
                handler.post { checkForUpdatesOnHome() }
            }
        }
        lastGate = reading.gate
        lastDay = reading.day
    }

    private var lastRecentsAllowed: Boolean? = null

    @Suppress("DEPRECATION") // adjustResize is still needed on Android 8–10.
    private fun paint() {
        val secure = screen == Screen.PIN || screen == Screen.PARENT || screen == Screen.SYSTEM || Household.adult
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        if (secure != (window.attributes.flags and flag != 0)) {
            if (secure) window.addFlags(flag) else window.clearFlags(flag)
        }
        if (secure) {
            val mode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            if (window.attributes.softInputMode != mode) window.setSoftInputMode(mode)
        }
        sky?.let { surface ->
            painted=screen
            dynamic={ r->surface.tick(r) }
            val allowRecents = !guardian && !Household.adult
            if (Build.VERSION.SDK_INT >= 33 && lastRecentsAllowed != allowRecents) {
                setRecentsScreenshotEnabled(allowRecents)
                lastRecentsAllowed = allowRecents
            }
            (frame.background as? GlassLight)?.mood = if (guardian) GlassMood.PARENT else GlassMood.CHILD
            surface.show(reading)
            return
        }
        val dpWidth =
            if (frame.width > 0)
                ((frame.width - frame.paddingLeft - frame.paddingRight) /
                        resources.displayMetrics.density)
                    .toInt()
            else resources.configuration.screenWidthDp
        viewportDp =
            if (frame.height > 0)
                ((frame.height - frame.paddingTop - frame.paddingBottom) /
                        resources.displayMetrics.density)
                    .toInt()
            else resources.configuration.screenHeightDp
        val freshHome = if (screen == Screen.HOME)
            HomeKey(dpWidth, viewportDp, resources.configuration.fontScale, isDefaultHome()) else null
        if (freshHome != null && painted == Screen.HOME && mountedHome == freshHome && refreshShelf != null) {
            refreshShelf?.invoke()
            dynamic?.invoke(reading)
            return
        }
        if (painted == screen) {
            autoScroll = pageScroll?.scrollY ?: 0
            shelfPosition = shelfGrid?.firstVisiblePosition ?: 0
        } else if (painted != null) {
            autoScroll = 0
            shelfPosition = 0
        }
        mountedHome = freshHome
        dynamic = null
        (frame.background as? GlassLight)?.mood = when {
            screen in adminScreens && screen != Screen.ADD_TODAY -> GlassMood.PARENT
            screen == Screen.REST || screen == Screen.QUIZ || screen == Screen.RESULT -> GlassMood.REST
            else -> GlassMood.CHILD
        }
        val total = minOf(1440, dpWidth.coerceAtLeast(220))
        val landscape =
            resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val fontScale = resources.configuration.fontScale
        wide = dpWidth >= 720 && landscape && fontScale < 1.65f
        splitHome = screen == Screen.HOME && wide
        val inset =
            when {
                wide -> (total * .0328f).roundToInt().coerceIn(22, 45)
                total >= 680 -> (total * .0525f).roundToInt().coerceIn(25, 44)
                else -> 20
            }
        val bodyWidth = total - 2 * inset
        parentWide =
            screen in adminScreens && screen != Screen.ADD_TODAY && wide && bodyWidth >= 710
        parentTabs =
            screen in adminScreens &&
                screen != Screen.ADD_TODAY &&
                !landscape &&
                bodyWidth >= maxOf(500f, 435 * fontScale) &&
                viewportDp >= 700
        val railWidth = if (parentWide) (bodyWidth * .183f).roundToInt().coerceIn(166, 225) else 0
        val railGap = if (parentWide) (bodyWidth * .0184f).roundToInt().coerceIn(14, 23) else 0
        contentDp = bodyWidth - railWidth - railGap
        guardianSizing = GuardianSizing(contentDp, viewportDp, landscape, parentTabs, fontScale)
        refreshShelf = null
        shelfGrid = null
        pageScroll = null
        val areaKey = if (parentWide || parentTabs) "admin" else screen.name
        val toolbarStamp = "$areaKey:$total:$inset:$wide:$fontScale:${viewportDp < 535}:${guardianSizing.shortLandscape}:${guardianSizing.compact}:${vault.onboarded}"
        if (configuredToolbar != toolbarStamp) {
            configuredToolbar = toolbarStamp
            toolbar.removeAllViews()
            toolbar.addView(
                designToolbar(inset),
                FrameLayout.LayoutParams(dp(total), WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL),
            )
        }
        val fixed = screen == Screen.HOME || screen == Screen.REST || screen == Screen.APPS
        if (screen == Screen.PIN) forms.clear()
        val cacheForm =
            screen == Screen.TIME ||
                screen == Screen.QUIZ_RULES ||
                screen == Screen.AUTHOR ||
                screen == Screen.VOICE
        val formKey = FormKey(guardianSizing, reading.book.rules)
        val cached = if (cacheForm) forms[screen]?.takeIf { it.first == formKey }?.second else null
        if (cached != null) (cached.parent as? android.view.ViewGroup)?.removeView(cached)
        sheet =
            cached
                ?: col().apply {
                    val top =
                        when {
                            screen == Screen.PIN || screen == Screen.ADD_TODAY -> 14
                            screen == Screen.HOME -> if (viewportDp < 535) 14 else 22
                            screen == Screen.QUIZ -> 23
                            screen == Screen.REST || screen == Screen.RESULT -> 8
                            screen in adminScreens -> if (guardianSizing.compact) 5 else 9
                            viewportDp < 510 -> 12
                            wide -> 30
                            else -> 20
                        }
                    val bottom =
                        when {
                            screen == Screen.HOME -> 16
                            fixed -> 6
                            screen in adminScreens && guardianSizing.shortLandscape -> 4
                            else -> 10
                        }
                    setPadding(0, dp(top), 0, dp(bottom))
                    if (screen in setOf(Screen.PIN, Screen.INTRO, Screen.ADD_TODAY, Screen.REST, Screen.RESULT))
                        gravity = Gravity.CENTER
                    isFocusableInTouchMode = true
                }

        val content =
            if (fixed) sheet
            else
                ScrollView(this).apply {
                    isFillViewport = true
                    clipToPadding = false
                    isVerticalScrollBarEnabled = true
                    addView(sheet)
                    pageScroll = this
                }

        if (parentWide || parentTabs) {
            val key = guardianSizing
            val admin =
                mountedAdmin?.takeIf { it.size == key }
                    ?: run {
                        val nav = GuardianRail(this, tabs = parentTabs)
                        val rail =
                            ScrollView(this).apply {
                                if (!parentTabs) {
                                    background = glass(white, 27)
                                    isFillViewport = true
                                }
                                isVerticalScrollBarEnabled = false
                                setPadding(0, dp(if (parentTabs) 8 else 4), 0, dp(6))
                                clipToPadding = false
                                addView(nav)
                            }
                        val pane = FrameLayout(this)
                        val split =
                            if (parentTabs)
                                col().apply {
                                    put(rail, FILL, WRAP)
                                    put(pane, FILL, 0, 1f)
                                }
                            else
                                row().apply {
                                    gravity = Gravity.TOP
                                    put(rail, railWidth, FILL)
                                    gap(railGap)
                                    put(pane, 0, FILL, 1f)
                                }
                        val area =
                            FrameLayout(this).apply {
                                setPadding(dp(inset), 0, dp(inset), 0)
                                addView(split, FrameLayout.LayoutParams(FILL, FILL))
                            }
                        pageBody.removeAllViews()
                        pageBody.addView(
                            area,
                            FrameLayout.LayoutParams(
                                dp(total),
                                FILL,
                                Gravity.TOP or Gravity.CENTER_HORIZONTAL,
                            ),
                        )
                        AdminLayout(key, nav, pane).also { mountedAdmin = it }
                    }
            admin.nav.select(screen)
            admin.pane.removeAllViews()
            admin.pane.addView(content, FrameLayout.LayoutParams(FILL, FILL))
        } else {
            mountedAdmin = null
            val area =
                FrameLayout(this).apply {
                    setPadding(dp(inset), 0, dp(inset), 0)
                    addView(content, FrameLayout.LayoutParams(FILL, FILL))
                }
            pageBody.removeAllViews()
            pageBody.addView(
                area,
                FrameLayout.LayoutParams(dp(total), FILL, Gravity.TOP or Gravity.CENTER_HORIZONTAL),
            )
        }
        val previous = painted
        painted = screen
        if (cached == null)
            when (screen) {
                Screen.HOME -> homePage()
                Screen.REST -> restPage()
                Screen.QUIZ -> challengeSurface().quizPage()
                Screen.RESULT -> challengeSurface().resultPage()
                Screen.INTRO -> welcomePage()
                Screen.PIN -> pinPage()
                Screen.PARENT -> parentPage()
                Screen.APPS -> appPage()
                Screen.TIME -> timePage()
                Screen.QUIZ_RULES -> quizRulesPage()
                Screen.SYSTEM -> systemPage()
                Screen.VOICE -> voicePage()
                Screen.AUTHOR -> authorPage()
                Screen.FEEDBACK -> feedbackPage()
                Screen.ADD_TODAY -> addTodayPage()
                Screen.ERROR -> fatal()
            }
        if (cacheForm && cached == null) forms[screen] = formKey to sheet
        if (!fixed && screen !in adminScreens && screen != Screen.PIN) sheet.gap(12)
        val y = autoScroll
        val scrollTarget = pageScroll
        if (y > 0) scrollTarget?.post { scrollTarget.scrollTo(0, y) }
        val position = shelfPosition
        val grid = shelfGrid
        if (grid != null && position > 0 && grid.count > 0) {
            grid.setSelection(position.coerceAtMost(grid.count - 1))
        }
        if (previous != screen) {
            val name =
                when (screen) {
                    Screen.HOME -> "儿童首页"
                    Screen.PIN -> "家长密码"
                    Screen.INTRO -> "初次设置"
                    Screen.PARENT -> "家长空间"
                    Screen.REST -> "休息"
                    Screen.QUIZ -> "小挑战"
                    Screen.RESULT -> "挑战结果"
                    Screen.APPS -> "应用与分组"
                    Screen.TIME -> "使用时间"
                    Screen.QUIZ_RULES -> "答题加时"
                    Screen.SYSTEM -> "桌面与恢复"
                    Screen.VOICE -> "语音提醒"
                    Screen.AUTHOR -> "打赏与联系"
                    Screen.FEEDBACK -> "反馈与更新"
                    Screen.ADD_TODAY -> "增加时间"
                    Screen.ERROR -> "本地设置"
                }
            title = "HaloKids · $name"
            if (Build.VERSION.SDK_INT >= 28) sheet.accessibilityPaneTitle = name
        }
    }

    internal fun validatePin(pin: CharArray, creating: Boolean) {
        if (pinBusy || screen != Screen.PIN) {
            pin.fill('0')
            return
        }
        pinBusy = true
        pinError = ""
        dynamic?.invoke(reading)
        val token = sensitiveGeneration
        family.crypto.execute {
            val success = runCatching {
                if (creating) {
                    vault.create(pin)
                    true
                } else vault.verify(pin)
            }
            pin.fill('0')
            runOnUiThread {
                if (!active || isDestroyed || token != sensitiveGeneration || screen != Screen.PIN)
                    return@runOnUiThread
                pinBusy = false
                if (success.isFailure) {
                    if (!creating && vault.recoveryConfigured) {
                        pinError = "密码暂时无法验证。可点「忘记密码？」使用恢复码。"
                        guarded { sync(true) }
                    } else fatal()
                    return@runOnUiThread
                }
                if (success.getOrDefault(false)) {
                    (getSystemService(INPUT_METHOD_SERVICE)
                            as android.view.inputmethod.InputMethodManager)
                        .hideSoftInputFromWindow(frame.windowToken, 0)
                    grantUntil = SystemClock.elapsedRealtime() + 180_000
                    restAlerts.guardianVerified()
                    val destination =
                        when {
                            quickTimePin -> Screen.ADD_TODAY
                            openUpdatesAfterPin -> Screen.FEEDBACK
                            returnToRestSettings -> Screen.SYSTEM
                            else -> Screen.PARENT
                        }
                    sky?.unlocked()
                    openUpdatesAfterPin = false
                    returnToRestSettings = false
                    navigate(destination)
                } else {
                    pinError = "密码不正确，请重新输入。"
                    guarded { sync(true) }
                }
            }
        }
    }

    internal fun resetWithRecoveryCode(
        code: String,
        newPin: CharArray,
        popup: android.app.Dialog,
        error: (String) -> Unit,
    ) {
        if (pinBusy || !active || screen != Screen.PIN) {
            newPin.fill('0')
            return
        }
        pinBusy = true
        val token = sensitiveGeneration
        family.crypto.execute {
            val result = runCatching { vault.recover(code, newPin) }
            newPin.fill('0')
            runOnUiThread {
                if (!active || isDestroyed || token != sensitiveGeneration || screen != Screen.PIN)
                    return@runOnUiThread
                pinBusy = false
                when (result.getOrNull()) {
                    PinRecovery.RESET -> {
                        popup.window?.decorView?.windowToken?.let {
                            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                                .hideSoftInputFromWindow(it, 0)
                        }
                        popup.dismiss()
                        pinError = ""
                        tell("密码已重设，请用新密码验证。")
                        guarded { sync(true) }
                    }
                    PinRecovery.INVALID_CODE, PinRecovery.WAIT -> {
                        val left = vault.recoveryWaitMs()
                        error(if (left > 0) "请等 " + lengthText(left) + " 后再试。" else "恢复码不正确。")
                    }
                    PinRecovery.UNAVAILABLE -> error("当前没有可用的恢复码。")
                    null -> error("暂时无法保存新密码。请稍后重试。")
                }
            }
        }
    }

    internal fun launch(item: AppItem) = guarded {
        if (leavingForApp && !waitingForVisibleReturn) return@guarded
        if (!hasWindowFocus() || !active || !unlockedDisplay()) return@guarded
        if (waitingForVisibleReturn) completeVisibleReturn(confirmed = true)
        if (screen == Screen.HOME) launchSession(item.key)
    }

    private fun launchSession(key: String, receiptId: Long? = null): Boolean {
        val next = family.openChildApp(this, key, receiptId) { issue ->
            if (receiptId == null) {
                sky?.launchFailed(issue) ?: tell(issue.message)
                if (issue.refreshCatalog) retryScan() else sync(true)
            }
        }
        if (next == null) {
            if (receiptId != null) tell("未能返回原应用，可以从首页重新选择。")
            return false
        }
        leavingForApp = true
        reminderEpoch = ++family.reminderEpoch
        lastGreeting = -5000L
        voice.speak(VoiceEvent.OPEN, VoiceLines.launch(next.segment))
        if (voice.enabled(VoiceEvent.SOON) && next.segment > MINUTE + 5000L)
            handler.postDelayed(warningReminder, next.segment - MINUTE + 120L)
        handler.postDelayed(restReminder, next.segment + 160L)
        handler.postDelayed(checkLaunch, 4_000L)
        tell("本段还可用 " + lengthText(next.segment))
        return true
    }

    internal fun tell(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    internal fun setDialogGlass(open: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 31 || !::frame.isInitialized || !frame.isHardwareAccelerated) return false
        if (dialogGlassVisible == open) return open
        val blur = dp(8).toFloat()
        val effect = if (!open) null else dialogBlur ?: android.graphics.RenderEffect.createBlurEffect(
            blur, blur, android.graphics.Shader.TileMode.CLAMP,
        ).also { dialogBlur = it }
        dialogGlassVisible = open
        frame.setRenderEffect(effect)
        return open
    }

    internal fun choose(
        title: String,
        options: Array<String>,
        selected: Int = -1,
        action: (Int) -> Unit,
    ) {
        glassDialog(title, choiceBody(options, selected) { index ->
            dialog?.dismiss()
            action(index)
        }, listOf(GlassAction("取消")))
    }

    internal fun info(title: String, text: String) {
        glassDialog(title, label(text, 16, muted), listOf(GlassAction("知道了", true)))
    }

    internal fun isDefaultHome(): Boolean =
        defaultHomeOnResume ?: defaultHaloHome().also { defaultHomeOnResume = it }

    internal fun requestHome() = parent {
        val openSystemSettings = {
            openParentSystemSetting("请在设备设置中查找「默认应用 → 桌面应用」。") {
                launchSystemHomeSettings()
            }
        }
        if (isDefaultHome()) {
            openSystemSettings()
        } else {
            glassDialog(
                "默认桌面",
                label(
                    "在系统列表选择 HaloKids，按系统主页键检查是否生效。" +
                        "列表里没有 HaloKids 时，可以从应用图标进入。",
                    16, muted,
                ),
                listOf(
                    GlassAction("打开系统桌面设置") { popup ->
                        popup.dismiss()
                        openSystemSettings()
                    },
                    GlassAction("设为默认桌面", true) { popup ->
                        popup.dismiss()
                        openPermissionSetting(SetupAccess.HOME)
                    },
                ),
            )
        }
    }

    internal fun switchSystemHome() = parent {
        if (launchSystemHomeSettings()) desktop.disable()
        else tell("系统未提供桌面选择页，已保留原有守护设置。")
    }

    internal fun enableDesktopReturn() = parent {
        glassDialog(
            "允许 HaloKids 自动返回？",
            label(
                "孩子使用 HaloKids 时，误进入系统桌面，HaloKids 会尝试拉回儿童主页。" +
                    "Android 会显示通用无障碍权限说明。HaloKids 只根据桌面窗口的应用和界面标识，在本机判断是否返回。" +
                    "你可以随时关闭。\n\n请在系统中手动开启「HaloKids 自动返回」，再回到 HaloKids 首页。",
                16, muted,
            ),
            listOf(GlassAction("取消"), GlassAction("同意并打开设置", true) { popup ->
                parent {
                    popup.dismiss()
                    desktop.enable()
                    openAccessibilitySettings()
                }
            }),
        )
    }

    internal fun openAccessibilitySettings() = openPermissionSetting(SetupAccess.ACCESSIBILITY)

    internal fun systemHomes() {
        if (!launchSystemHomeSettings()) {
            info("系统未提供桌面选择页", "请在系统设置中寻找「应用 → 默认应用 → 桌面应用」。也可以从 HaloKids 应用图标进入。")
        }
    }

    @Deprecated("Activity result bridge for the system desktop selector")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_HOME_ROLE) {
            // Android can deliver the result before onResume invalidates the old state.
            defaultHomeOnResume = null
            if (resultCode != RESULT_OK && !isDefaultHome())
                tell("当前未设为默认桌面。可打开系统桌面设置，或继续使用 HaloKids 图标。")
        }
    }
}

private const val EXTRA_QUICK_TIME = "guardian_today_time"
private const val EXTRA_UPDATES = "guardian_updates"

internal const val recoveryText =
    "先在系统「无障碍」里关闭「HaloKids 自动返回」，再到「应用 → 默认应用 → 桌面应用」选择原来的系统桌面。忘记密码时，可使用事先保存的恢复码重设。没有恢复码时，可到「应用 → HaloKids → 存储」清除数据并重新设置，白名单、规则和额度会一并删除。各机型菜单名称可能不同。"

internal fun lengthText(ms: Long): String {
    val sec = (ms.coerceAtLeast(0) + 999) / 1000
    return when {
        sec == 0L -> "0 分钟"
        sec < 60 -> "$sec 秒"
        sec % 60 == 0L -> "${sec/60} 分钟"
        else -> "${sec/60} 分 ${sec%60} 秒"
    }
}

internal fun clockText(ms: Long): String {
    val seconds = (ms.coerceAtLeast(0) + 999) / 1000
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}

internal fun hhmm(min: Int) = String.format(Locale.ROOT, "%02d:%02d", min / 60, min % 60)
