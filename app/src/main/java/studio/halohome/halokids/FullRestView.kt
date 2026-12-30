package studio.halohome.halokids

import android.app.Activity
import android.app.Dialog
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.security.SecureRandom
import java.time.ZoneId
import studio.halohome.halokids.core.Book
import studio.halohome.halokids.core.Gate
import studio.halohome.halokids.core.MINUTE
import studio.halohome.halokids.core.Policy
import studio.halohome.halokids.core.Reading
import studio.halohome.halokids.core.QuizRules
import studio.halohome.halokids.core.Rules

internal fun restPreviewReading(): Reading {
    val at = System.currentTimeMillis()
    val book = Book(rules = Rules(quiz = QuizRules(enabled = true)), restUntil = at + 5 * MINUTE)
    return Reading(book, at, ZoneId.systemDefault())
}

internal fun Activity.showRestPreview(onClosed: (Dialog) -> Unit = {}): Dialog {
    val preview = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
    val page = FullRestView(
        this,
        restPreviewReading(),
        preview = true,
        openApp = {},
        openGuardian = {},
        close = preview::dismiss,
        onPreviewSeen = {},
    )
    val refresh = object : Runnable {
        override fun run() {
            if (!preview.isShowing) return
            page.tick()
            if (preview.isShowing) page.postDelayed(this, 1_000)
        }
    }
    preview.setContentView(page)
    preview.setOnDismissListener {
        page.removeCallbacks(refresh)
        onClosed(preview)
    }
    preview.show()
    preview.window?.apply {
        if (Build.VERSION.SDK_INT >= 30) setDecorFitsSystemWindows(false)
        setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
    }
    page.post(refresh)
    return preview
}

/**
 * The same rest, quiz and result views also work when the OS declines to foreground an activity.
 */
@android.annotation.SuppressLint("ViewConstructor") // Always built with the current rest session.
internal class FullRestView(
    context: Context,
    private val initial: Reading,
    private val preview: Boolean,
    private val openApp: () -> Unit,
    private val openGuardian: () -> Unit,
    private val close: () -> Unit,
    private val onPreviewSeen: () -> Unit,
) : LinearLayout(context) {
    private val body = FrameLayout(context)
    private val voice = TimeVoice(context)
    private val elapsed = SystemClock.elapsedRealtime()
    private var current = initial
    private var rest: RestContent? = null
    private var sky:SkyWeb?=null
    private fun skyState(){
        val web=sky?:return
        val d=org.json.JSONObject().put("page",current.skyStage()).put("preview",preview)
        d.skyTime(current)
        if(current.skyStage() in listOf("quiz","result","resultRetry"))d.skyChallenge(current,voice,returnReceipt!=null)
        web.state(d)
    }
    private fun action(data:org.json.JSONObject){
        if(!isAttachedToWindow || !isShown || !Household.unlocked(context))return
        when(data.optString("op")){
            "parent"->if(!preview)openGuardian()
            "exitPreview"->if(preview){onPreviewSeen();close()}
            else-> if(preview || !Household.adult) handleChallenge(data,current,voice,{
                if(!preview)Family.get(context).restAlerts.stopVoice()
            },::applyEdit)
        }
    }
    private var awaitingShelf = false
    private var returnReceipt: Long? = null
    private val returnToApp = Runnable {
        val id = returnReceipt ?: return@Runnable
        returnReceipt = null
        if (
            !isAttachedToWindow ||
                !isShown ||
                windowVisibility != View.VISIBLE ||
                !context.getSystemService(PowerManager::class.java).isInteractive ||
                context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        )
            return@Runnable
        val family = Family.get(context)
        current = snapshot()
        val target = family.rewardTarget(current)
        if (target != null && family.openChildApp(context, target, id) != null) close()
        else render()
    }
    val showingRestPage: Boolean
        get() = sky?.let { it.isShown && current.skyStage()=="rest" } ?: (rest?.view?.let { it.isShown && it.windowVisibility == View.VISIBLE } == true)

    init {
        orientation = VERTICAL
        background = context.pageSurface().apply { mood = GlassMood.REST }
        isClickable = true
        val side = 0
        val top = 0
        val bottom = 0
        setPadding(side, top, side, bottom)
        setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val edges = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(side + edges.left, top + edges.top, side + edges.right, bottom + edges.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    side + insets.systemWindowInsetLeft,
                    top + insets.systemWindowInsetTop,
                    side + insets.systemWindowInsetRight,
                    bottom + insets.systemWindowInsetBottom,
                )
            }
            insets
        }
        put(
            context.panel(white, 23, 8).apply {
                put(context.row().apply {
                    haloIdentity()
                    if (preview)
                        put(context.toolbarAction("结束预览", white, Mark.X) {
                            onPreviewSeen()
                            close()
                        }, WRAP)
                    else put(context.toolbarAction("家长设置", white, Mark.LOCK, openGuardian), WRAP)
                })
            }
        )
        put(body, FILL, 0, 1f)
        sky=runCatching{
            SkyWeb(context,::action){
                sky?.dispose()
                sky=null
                getChildAt(0).visibility=VISIBLE
                render()
            }
        }.getOrNull()
        sky?.let{
            getChildAt(0).visibility=GONE
            body.addView(it,FrameLayout.LayoutParams(FILL,FILL))
            skyState()
        }
        body.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot)
                body.post { if (body.isAttachedToWindow) render() }
        }
    }

    private fun snapshot(edit: ((Reading) -> Book)? = null): Reading {
        if (!preview) return Family.get(context).data.transact(edit)
        val now = initial.at + SystemClock.elapsedRealtime() - elapsed
        val shown = Reading(current.book, now, initial.zone)
        return Reading(edit?.invoke(shown) ?: shown.book, now, initial.zone)
    }

    fun tick() {
        val before = current
        current = snapshot()
        if (
            current.book.receipt == null &&
                current.gate !in setOf(Gate.REST, Gate.DAILY, Gate.CLOSED)
        ) {
            if (preview || current.gate == Gate.RUNNING || Household.adult) close()
            else returnToShelf()
        } else if (
            before.gate != current.gate ||
                before.canChallenge != current.canChallenge ||
                before.book.rules.quiz != current.book.rules.quiz ||
                before.book.challenge != current.book.challenge ||
                before.book.receipt != current.book.receipt
        )
            render()
        else if (current.skyStage() == "rest" || current.skyStage() == "restOff") {
            if (sky != null) sky?.event("tick", ((current.segment + 999) / 1000).toString())
            else rest?.update?.invoke(current)
        }
    }

    private fun applyEdit(edit: (Reading) -> Book) {
        val wasQuiz = current.book.challenge != null
        val resultWasVisible = current.book.receipt != null
        current = snapshot(edit)
        val receipt = current.book.receipt
        if (
            !preview &&
                wasQuiz &&
                receipt != null &&
                Family.get(context).rewardTarget(current) != null
        ) {
            returnReceipt = receipt.id
            postDelayed(returnToApp, REWARD_RETURN_DELAY)
        } else if (receipt == null && returnReceipt != null) {
            returnReceipt = null
            removeCallbacks(returnToApp)
        }
        if (resultWasVisible && current.book.receipt == null && current.gate != Gate.REST) {
            if (preview) close() else returnToShelf()
        } else render()
    }

    // A background start can be declined without throwing. Hand off to the real shelf once,
    // and let HomeActivity dismiss us on focus. Never silently resume the underlying app.
    private fun returnToShelf() {
        if (awaitingShelf) return
        awaitingShelf = true
        removeCallbacks(returnToApp)
        returnReceipt = null
        voice.stop()
        sky?.dispose()
        sky = null
        body.removeAllViews()
        rest = null
        getChildAt(0).visibility = VISIBLE
        val card = context.panel(white, 26, 24).apply {
            gravity = Gravity.CENTER
            put(context.label("回到应用小屋", 26, ink, true), WRAP)
            gap(12)
            put(context.label("请从小屋打开应用，继续计时。", 17, muted), WRAP)
            gap(18)
            put(context.button("回到小屋", purple, Mark.HOME) { openApp() }, FILL, 58)
            gap(10)
            put(context.label("若没有跳转，请按主页键或从 HaloKids 图标进入。", 14, muted), WRAP)
        }
        body.addView(card, FrameLayout.LayoutParams(minOf(body.width, context.dp(440)), WRAP, Gravity.CENTER))
        if (isShown && Household.unlocked(context)) openApp()
    }

    private fun render() {
        if (awaitingShelf) {
            if (current.gate == Gate.READY || current.gate == Gate.PAUSED) return
            awaitingShelf = false
        }
        if (body.width <= 0 || body.height <= 0) return
        if(sky!=null){skyState();return}
        body.removeAllViews()
        rest = null
        val density = resources.displayMetrics.density
        val w = (body.width / density).toInt()
        val h = (body.height / density).toInt()
        val wide = w > h
        if (
            current.gate !in setOf(Gate.CLOSED, Gate.DAILY) &&
                (current.book.challenge != null || current.book.receipt != null)
        ) {
            val sheet = context.col().apply { setPadding(0, context.dp(19), 0, context.dp(8)) }
            val surface =
                ChallengeSurface(
                    context,
                    sheet,
                    wide,
                    w,
                    { current },
                    voice,
                    ::applyEdit,
                    returnReceipt != null,
                )
            val result = current.book.receipt != null
            if (result) {
                sheet.gravity = Gravity.CENTER
                sheet.pad(0, 8)
                surface.resultPage()
            } else surface.quizPage()
            val scroll =
                ScrollView(context).apply {
                    isFillViewport = result
                    addView(sheet)
                }
            body.addView(scroll, FrameLayout.LayoutParams(FILL, FILL))
        } else {
            val content =
                context.restContent(current, w, h, wide) {
                    if (!preview) Family.get(context).restAlerts.stopVoice()
                    applyEdit { fresh ->
                        if (fresh.book.restUntil == current.book.restUntil && fresh.canChallenge)
                            Policy.startQuiz(fresh, SecureRandom().nextLong())
                        else fresh.book
                    }
                }
            rest = content
            body.addView(content.view, FrameLayout.LayoutParams(FILL, WRAP, Gravity.CENTER))
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(returnToApp)
        sky?.dispose()
        sky=null
        voice.close()
        super.onDetachedFromWindow()
    }
}
