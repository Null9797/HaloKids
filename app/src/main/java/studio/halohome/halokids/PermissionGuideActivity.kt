package studio.halohome.halokids

import android.app.Activity
import android.app.Dialog
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** An optional setup flow. Each permission is granted in Android's own UI. */
class PermissionGuideActivity : Activity() {
    private val family by lazy { Family.get(this) }
    private val permissions
        get() = family.permissions

    private lateinit var frame: FrameLayout
    private lateinit var content: FrameLayout
    private var step = 0
    private var askedForNotification = false
    private var lastReturnReady: Boolean? = null
    private var restPreview: Dialog? = null
    private val handler = Handler(Looper.getMainLooper())
    private val checkReturn = object : Runnable {
        override fun run() {
            if (step == SetupAccess.ACCESSIBILITY.ordinal || step == SetupAccess.entries.size) {
                val ready = permissions.granted(SetupAccess.ACCESSIBILITY)
                if (ready != lastReturnReady) drawStep()
            }
            handler.postDelayed(this, 850)
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        step =
            (state?.getInt("step") ?: permissions.guideStep).coerceIn(0, SetupAccess.entries.size)
        askedForNotification = state?.getBoolean("asked_notification") == true
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        frame = FrameLayout(this).apply { background = pageSurface() }
        frame.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val edges =
                    insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                    )
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            }
            insets
        }
        content = FrameLayout(this)
        val scaffold = col().apply {
            val inset = (resources.configuration.screenWidthDp * .039f).toInt().coerceIn(15, 44)
            val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            setPadding(dp(inset), dp(if (landscape) 6 else 16), dp(inset), dp(if (landscape) 6 else 15))
            put(panel(white, 23, if (landscape) 5 else 8).apply {
                put(row().apply {
                    isBaselineAligned = false
                    haloIdentity(if (landscape) 23 else 25, if (landscape) 39 else 44)
                    put(toolbarAction("返回", mark = Mark.BACK) { back() }, WRAP)
                })
            })
            put(content, FILL, 0, 1f)
        }
        frame.addView(scaffold, FrameLayout.LayoutParams(FILL, FILL))
        setContentView(frame)
        content.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right > left && right - left != oldRight - oldLeft)
                content.post { if (!isDestroyed) drawStep() }
        }
        if (Build.VERSION.SDK_INT >= 33)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(0, ::back)
    }

    override fun onResume() {
        super.onResume()
        permissions.applyRecommendation()
        drawStep()
        handler.postDelayed(checkReturn, 850)
    }

    override fun onPause() {
        handler.removeCallbacks(checkReturn)
        restPreview?.dismiss()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("step", step)
        outState.putBoolean("asked_notification", askedForNotification)
        super.onSaveInstanceState(outState)
    }

    private fun drawStep() {
        val access = SetupAccess.entries.getOrNull(step)
        val config = resources.configuration
        val measuredWidth = content.width
        if (measuredWidth <= 0) return
        val availableWidth = (measuredWidth / resources.displayMetrics.density).toInt()
        val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE &&
            availableWidth >= 480
        val sidePadding = if (landscape) 4 else 15
        val width = (availableWidth - sidePadding * 2).coerceIn(1, if (landscape) 940 else 580)
        val granted = access?.let(permissions::granted) == true
        if (access == SetupAccess.ACCESSIBILITY || access == null)
            lastReturnReady = permissions.granted(SetupAccess.ACCESSIBILITY)
        val left = col().apply {
            put(parentText(
                if (access == null) "家长权限引导"
                else "家长权限引导 · " + (step + 1) + " / " + SetupAccess.entries.size,
                ParentText.DETAIL,
            ))
            gap(if (landscape) 8 else 10)
            if (access == null) {
                val icon = if (landscape) 49 else 59
                put(iconChip(Mark.SHIELD, mint, 17, 29), icon, icon)
                gap(if (landscape) 8 else 11)
                put(label("权限设置完成", if (landscape) 30 else 35, ink, true).heading())
            } else {
                val icon = if (landscape) 49 else 59
                put(iconChip(access.mark, access.mark.tintChip, 17, 29), icon, icon)
                gap(if (landscape) 8 else 10)
                put(label(access.title, if (landscape) 30 else 35, ink, true).heading())
                if (access == SetupAccess.OVERLAY) {
                    gap(8)
                    put(toolbarAction("预览休息页", white, Mark.EYE) {
                        restPreview?.dismiss()
                        restPreview = showRestPreview { if (restPreview === it) restPreview = null }
                    }, WRAP)
                }
            }
        }
        val right = col().apply {
            if (access == null) {
                val authorized = SetupAccess.entries.count(permissions::granted)
                put(label("已开启 " + authorized + " 项权限", 17, deep, true))
                gap(9)
                put(label("当前到点方式为「" + family.restAlerts.panelStatus + "」。其余权限可在「桌面与恢复」随时补开。", 16, muted))
                gap(if (landscape) 11 else 19)
                put(toolbarAction("完成", purple, Mark.CHECK, ::done), if (landscape) WRAP else FILL)
            } else {
                put(label(access.explanation, 16, muted))
                gap(if (landscape) 7 else 10)
                put(label(
                    when {
                        granted -> "已开启"
                        access == SetupAccess.HOME ->
                            "系统列表没有 HaloKids 时，可以继续从应用图标打开。"
                        access == SetupAccess.ACCESSIBILITY && family.desktop.authorized ->
                            "系统已授权，等待自动返回服务连接。"
                        access == SetupAccess.OVERLAY -> "也可以使用已开启的通知或语音提醒。"
                        else -> "可以跳过，之后在家长设置中开启。"
                    },
                    14, if (granted) green else muted, granted,
                ))
                if (!granted && step == 0) {
                    gap(7)
                    put(label("授权通知后，系统可以在其他应用中提醒休息。", 14, muted))
                }
                gap(if (landscape) 8 else 13)
                val sideBySide = if (landscape) width * .57f >= 250 * config.fontScale
                    else width >= 355 && config.fontScale <= 1.35f
                put(guideActions(access, granted, sideBySide))
                if (!granted) {
                    gap(if (landscape) 3 else 5)
                    if (access == SetupAccess.HOME) {
                        put((if (sideBySide) row() else col()).apply {
                            isBaselineAligned = false
                            put(toolbarAction("稍后设置", click = ::done), WRAP)
                            gap(7)
                            put(toolbarAction("打开系统桌面设置") {
                                askHome { launchSystemHomeSettings() }
                            }, WRAP)
                        })
                    } else put(toolbarAction("稍后设置", click = ::done), WRAP)
                }
            }
        }
        val card = panel(white, 29, if (landscape) 18 else 27).apply {
            if (landscape) {
                put(row().apply {
                    gravity = Gravity.CENTER_VERTICAL
                    isBaselineAligned = false
                    put(left, 0, WRAP, .39f)
                    gap(20)
                    put(right, 0, WRAP, .61f)
                })
            } else {
                put(left)
                gap(8)
                put(right)
            }
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(col().apply {
                gravity = Gravity.CENTER
                pad(sidePadding, if (landscape) 5 else 14)
                put(centeredBox(card, width))
            })
        }
        content.removeAllViews()
        content.addView(scroll, FrameLayout.LayoutParams(FILL, FILL))
    }

    private fun guideActions(access: SetupAccess, granted: Boolean, sideBySide: Boolean): LinearLayout =
        (if (sideBySide) row() else col()).apply {
            isBaselineAligned = false
            put(toolbarAction(if (granted) "结束引导" else "暂不授权") {
                if (granted) done() else next()
            }, WRAP)
            gap(7)
            put(toolbarAction(if (granted) "下一项" else "去授权", purple, Mark.ARROW) {
                if (granted) next() else ask(access)
            }, WRAP)
        }

    private fun ask(access: SetupAccess) {
        if (
            access == SetupAccess.NOTIFICATIONS &&
                !askedForNotification &&
                permissions.requestNotification(this, REQUEST_NOTIFICATION)
        ) {
            askedForNotification = true
            return
        }
        if (access == SetupAccess.HOME) {
            askHome { permissions.openSettings(this, access) }
        } else if (!permissions.openSettings(this, access)) {
            Toast.makeText(this, "系统未提供入口，可以先跳过。", Toast.LENGTH_LONG).show()
        }
    }

    private fun askHome(open: () -> Boolean) {
        permissions.awaitingHomeChoice(true)
        if (!open()) {
            permissions.awaitingHomeChoice(false)
            Toast.makeText(
                this,
                "可在设备的「默认应用 → 桌面应用」里查看，也可以先跳过。",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun next() {
        if (step < SetupAccess.entries.size) step++
        permissions.saveStep(step)
        drawStep()
    }

    private fun done() {
        permissions.finishGuide()
        finish()
    }

    private fun back() {
        if (step > 0) {
            step--
            permissions.saveStep(step)
            drawStep()
        } else done()
    }

    @android.annotation.SuppressLint("GestureBackNavigation")
    @Deprecated("Back callback for Android 8–12")
    override fun onBackPressed() = back()

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        results: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == REQUEST_NOTIFICATION) {
            if (this.permissions.granted(SetupAccess.NOTIFICATIONS))
                family.restAlerts.setEnabled(true)
            this.permissions.applyRecommendation()
            drawStep()
        }
    }

    companion object {
        private const val REQUEST_NOTIFICATION = 72
    }
}
