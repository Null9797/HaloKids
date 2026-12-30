package studio.halohome.halokids

import android.content.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import studio.halohome.halokids.core.*

private val pages =
    mapOf(
        Screen.INTRO to "welcome",
        Screen.PARENT to "parent",
        Screen.SYSTEM to "system",
        Screen.APPS to "apps",
        Screen.TIME to "time",
        Screen.QUIZ_RULES to "quizRules",
        Screen.VOICE to "voice",
        Screen.AUTHOR to "author",
        Screen.FEEDBACK to "feedback",
        Screen.ADD_TODAY to "add",
        Screen.ERROR to "dataError",
    )
private val settings =
    pages.filterKeys { it in adminScreens }.entries.associate { it.value to it.key }
private val checks =
    setOf(
        "checkHome",
        "checkPass",
        "checkMissing",
        "checkMismatch",
        "permissionPlan",
        "advanced",
        "advancedResult",
    )
private val steps = listOf("guide", "guideHome", "guideAccess", "guideUsage", "guideOverlay")
private const val ISSUES = "https://github.com/Null9797/HaloKids/issues/new/choose"

private fun Group?.id() = this?.name?.lowercase(Locale.ROOT) ?: "none"

internal class SkyDesk(private val h: HomeActivity, host: FrameLayout, onFailure: () -> Unit) {
    private val family = Family.get(h)
    private val web = SkyWeb(h, ::handle, onFailure)
    private var sub = ""
    private var continueAfterUnlock = ""
    private var pendingCode: String? = null
    private var pinWait = -1L
    private var pinWasBusy = false
    private var countedApps: List<AppItem>? = null
    private var countedRevision = -1L
    private var counts = JSONObject()
    private var listedRevision = -1L
    private var shownRoute = ""
    private var catalogVersion = 0
    private var lastCatalog: List<AppItem>? = null
    private var lastFull = false
    private var visibleApps = emptyMap<String, AppItem>()
    private var pendingRelock = false
    private var confirmedMode = false
    private var notificationPending = false
    private var pendingOverlayCheck = false
    private var navigationToken = 0
    private var preview: android.app.Dialog? = null
    private var lastReading: Reading? = null
    private var recoveryRunning = false
    private var guideMask = 31
    private var sample: Challenge? = null
    private var sampleSerial = 0L
    private val guardian = h is GuardianActivity
    private val lightEffects = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish" ||
        h.getSystemService(android.app.ActivityManager::class.java).let { it.isLowRamDevice || it.memoryClass <= 192 }
    private val removal by lazy { RemovalProtection(h.applicationContext) }

    fun beginFirstGuide() {
        if (guardian || h.vault.configured || h.permissions.firstGuideFinished) return
        guideMask = 31
        sub = steps.getOrElse(h.permissions.guideStep) { "guide" }
    }

    init {
        host.addView(web, FrameLayout.LayoutParams(-1, -1))
    }

    fun dispose() {
        preview?.dismiss()
        web.dispose()
    }

    fun hide() {
        endSample()
        web.redact()
        pendingCode = null
        navigationToken++
        shownRoute = ""
        confirmedMode = false
        preview?.dismiss()
        preview = null
        lastCatalog = null
        visibleApps = emptyMap()
        if (guardian) sub = ""
    }

    fun launchFailed(issue: LaunchIssue) {
        if (issue == LaunchIssue.ENTRY) web.event("sheet", "appGone")
        else web.event("error", issue.message)
    }

    fun fatal() {
        web.visibility = View.VISIBLE
        web.state(JSONObject().put("page", "dataError").put("token", ++navigationToken))
    }

    fun back() {
        web.event("back")
    }

    fun notice(next: PublishedUpdate) {
        web.event("updateNotice", next.version.toString())
    }

    fun timeout() {
        pendingRelock = true
        sub = ""
        pendingCode = null
        confirmedMode = false
    }

    fun onResume() {
        if (notificationPending) {
            notificationPending = false
            if (h.restAlerts.canShow()) h.restAlerts.setEnabled(true)
        }
    }

    fun unlocked() {
        sub =
            when {
                !h.vault.onboarded -> ""
                h.modePin -> "adultConfirm"
                else -> continueAfterUnlock
            }
        continueAfterUnlock = ""
        confirmedMode = sub == "adultConfirm"
    }

    private fun route(r: Reading): String =
        when {
            h.screen == Screen.PIN ->
                when {
                    !h.vault.configured -> "pinCreate"
                    pinWait > 0 -> "pinError"
                    h.modePin -> "pinAdult"
                    h.quickTimePin -> "pinQuick"
                    else -> "pin"
                }
            h.screen == Screen.INTRO -> sub.ifEmpty { "welcome" }
            !guardian && Household.adult -> "adult"
            !guardian -> r.skyStage()
            sub.isNotEmpty() -> sub
            else -> pages[h.screen] ?: "pin"
        }

    fun tick(r: Reading) {
        if (h.screen == Screen.PIN) {
            // Include busy -> idle even when two wrong attempts have the same error text.
            if (pinWasBusy != h.pinBusy || pinWait != (h.vault.waitMs() + 999) / 1000) show(r)
            return
        }
        if (h.screen == Screen.REST && r.gate == Gate.REST) {
            if (lastReading?.let { (it.segment + 999) / 1000 } == (r.segment + 999) / 1000) return
            lastReading = r
            web.event("tick", ((r.segment + 999) / 1000).toString())
        }
        if (h.screen != Screen.HOME || guardian || Household.adult) return
        val previous = lastReading ?: return
        if (previous.local.toLocalDate() != r.local.toLocalDate() || previous.local.hour != r.local.hour) {
            show(r)
        } else if (previous.dailyLeft != r.dailyLeft) {
            // A focused launcher may be drawn during a task transition, before pause is confirmed.
            show(r)
        } else if (previous.segment != r.segment) {
            // Spending pauses at home. The end of a usage window can still limit the next session.
            lastReading = r
            web.event("budget", ((r.segment + 999) / 1000).toString())
        }
    }

    // The dashboard and child preview only need counts, not names, icons or launch keys.
    private fun putCounts(data: JSONObject) {
        if (countedApps !== h.apps || countedRevision != h.catalog.assignmentRevision) {
            val grouped = h.apps.mapNotNull { h.catalog.group(it) }.groupingBy { it }.eachCount()
            counts = JSONObject()
            Group.entries.forEach { counts.put(it.id(), grouped[it] ?: 0) }
            countedRevision = h.catalog.assignmentRevision
            countedApps = h.apps
        }
        data.put("counts", counts)
    }

    private fun appsFor(data: JSONObject, all: Boolean) {
        if (lastCatalog !== h.apps || lastFull != all ||
            (!all && listedRevision != h.catalog.assignmentRevision)
        ) {
            listedRevision = h.catalog.assignmentRevision
            lastCatalog = h.apps
            lastFull = all
            catalogVersion++
            visibleApps =
                h.apps
                    .filter { all || h.catalog.group(it) != null }
                    .mapIndexed { i, a -> "$catalogVersion-$i" to a }
                    .toMap()
            web.icons(visibleApps.mapValues { it.value.icon })
        }
        val rows = JSONArray()
        visibleApps.forEach { (token, item) ->
            rows.put(
                JSONArray().put(item.name.take(150)).put(token).put(h.catalog.group(item).id())
            )
        }
        data.put("items", rows)
        data.put("scanning", h.scanning).put("scanFailed", h.scanFailed)
    }

    private fun access(d: JSONObject) {
        val actual = h.resolvesToHaloHome()
        val role = h.haloHomeRoleHeld()
        val home = HomeChoice.resolve(role, actual)
        val flags =
            SetupAccess.entries.map {
                if (it == SetupAccess.HOME) home == HomeChoice.ACTIVE
                else runCatching { h.permissions.granted(it) }.getOrDefault(false)
            }
        d.put("grants", JSONArray(flags))
            .put("notifications", flags[0] && h.restAlerts.enabled)
            .put(
                "disconnected",
                h.desktop.wanted && h.desktop.authorized && !h.desktop.serviceConnected,
            )
        h.lastOverlayStatus = h.restAlerts.permissionStatus
        h.lastDesktopConnected = h.desktop.serviceConnected
        d.put("homeHealth", home.key)
            .put(
                "role",
                when (role) {
                    true -> "HaloKids"
                    false -> "未选择"
                    null -> "不可用"
                },
            )
            .put(
                "resolved",
                when (actual) {
                    true -> "HaloKids"
                    false -> "其他或待选择"
                    null -> "未能确定"
                },
            )
        // Package-manager queries and diagnostic formatting are needed only in
        // the detailed checks. Never use cached grants to authorize an action.
        if (h.screen == Screen.SYSTEM) {
            d.put("switchProtection", h.desktop.protectSwitches)
                .put("switchArmed", h.desktop.armed)
                .put("adminAvailable", removal.supported)
                .put("adminActive", removal.active)
        }
        val detailed = h.screen == Screen.SYSTEM && (sub.startsWith("check") || sub == "advancedResult")
        if (detailed) {
            val candidate =
                runCatching {
                        h.packageManager
                            .queryIntentActivities(
                                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                                0,
                            )
                            .any { it.activityInfo?.packageName == h.packageName }
                    }
                    .getOrNull()
            d.put(
                "candidate",
                when (candidate) {
                    true -> "可声明桌面"
                    false -> "未找到"
                    null -> "无法查询"
                },
            )
        }
        if (detailed || h.screen == Screen.FEEDBACK) {
            d.put("diagnostics", h.diagnostics(role, actual) { flags[it.ordinal] })
        }
        if (sub == "advanced") {
            d.put(
                "developer",
                runCatching {
                        Settings.Global.getInt(
                            h.contentResolver,
                            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                            0,
                        ) == 1
                    }
                    .getOrDefault(false),
            )
        }
    }

    fun show(r: Reading) {
        lastReading = r
        if (h.screen == Screen.PIN) {
            pinWasBusy = h.pinBusy
            pinWait = (h.vault.waitMs() + 999) / 1000
        }
        val page = route(r)
        val elevated = guardian && h.screen in adminScreens && h.hasGrant()
        val adult = Household.adult
        if (guardian && h.screen in adminScreens && !elevated) {
            web.redact()
            return
        }
        val d =
            JSONObject()
                .put("page", page)
                .put("lightEffects", lightEffects)
                .put("isAdult", adult)
                .put("version", BuildConfig.VERSION_NAME)
                .put("group", h.group.id())
                .put("firstSetup", !h.vault.onboarded)
                .put("configured", h.vault.configured)
        if (page != shownRoute) {
            endSample()
            navigationToken++
            if (h.screen != Screen.SYSTEM) pendingCode = null
        }
        shownRoute = page
        d.put("token", navigationToken)
        if (h.screen == Screen.PIN) {
            d.put(
                    "pinMessage",
                    when {
                        pinWait > 0 -> "请等 $pinWait 秒后再试。"
                        h.pinBusy -> "正在验证…"
                        else -> h.pinError
                    },
                )
                .put("waiting", h.pinBusy)
            if (pendingRelock) {
                d.put("open", "relock")
                pendingRelock = false
            }
        }
        if (
            page == "home" ||
                page == "paused" ||
                page == "adult" ||
                elevated && h.screen == Screen.APPS
        ) {
            appsFor(d, adult || elevated)
        } else if (elevated && h.screen == Screen.PARENT) putCounts(d)
        if (page == "home" || page == "paused") {
            val today = r.local
            d.put(
                "date",
                today.format(DateTimeFormatter.ofPattern("M 月 d 日　EEEE", Locale.SIMPLIFIED_CHINESE)),
            )
            d.put("greeting", homeGreeting(today.hour))
        }
        d.skyTime(r)
        if (!adult && !guardian && h.screen in setOf(Screen.QUIZ, Screen.RESULT))
            d.skyChallenge(r, h.voice, h.returningAfterQuiz)
        if (elevated || h.screen == Screen.INTRO) {
            if (h.screen in setOf(Screen.SYSTEM, Screen.PARENT, Screen.FEEDBACK, Screen.INTRO))
                access(d)
            d.put("guideMask", guideMask)
            if (pendingOverlayCheck && page == "guideOverlay") {
                pendingOverlayCheck = false
                if (!h.restAlerts.overlayAllowed) d.put("open", "accessDeclined")
            }
        }
        if (elevated) {
            val s = r.book.rules
            val q = s.quiz
            d.put("session", s.session)
                .put("window", s.window)
                .put("restMinutes", s.rest)
                .put(
                    "segmentText",
                    if (r.gate in setOf(Gate.READY, Gate.PAUSED, Gate.RUNNING))
                        lengthText(r.segment)
                    else "可另开一段",
                )
                .put(
                    "restText",
                    if (r.gate == Gate.REST) lengthText(r.segment)
                    else (s.rest.toLong() + r.book.nextRestExtraMinutes).toString() + " 分钟",
                )
                .put("quizEnabled", q.enabled)
                .put("age", q.band.title)
                .put("subject", q.subject.title)
                .put("count", q.count)
                .put("target", q.target)
                .put("awards", q.perDay)
                .put("bonus", q.bonus)
                .put("voice", JSONArray(VoiceEvent.entries.map { h.voice.enabled(it) }))
                .put("recoveryEnabled", h.vault.recoveryConfigured)
            if (h.screen == Screen.FEEDBACK) {
                val u = h.updates
                val offer = u.offer
                d.put("nextVersion", offer?.version?.toString().orEmpty())
                    .put("notes", offer?.notes.orEmpty().take(6000))
                    .put("status", u.message.orEmpty())
                    .put("updateFailed", u.failed)
                    .put(
                        "update",
                        when {
                            u.work == UpdateCenter.Work.CHECKING -> "checking"
                            u.work == UpdateCenter.Work.DOWNLOADING -> "downloading"
                            u.ready -> "downloaded"
                            offer != null -> "available"
                            !u.failed && u.message != null -> "current"
                            else -> "idle"
                        },
                    )
            }
        }
        web.visibility = View.VISIBLE
        web.state(d)
    }

    private fun handle(j: JSONObject) {
        if (h.screen == Screen.ERROR) {
            if (j.optString("op") == "retry") h.recreate()
            else if (j.optString("op") == "systemHome") h.launchSystemHomeSettings()
            return
        }
        if (!h.skyActive() || !Household.unlocked(h) || j.optInt("token", -1) != navigationToken)
            return
        val op = j.optString("op")
        val v = j.optString("value")
        try {
            if (op == "hideInput") {
                h.getSystemService(InputMethodManager::class.java)
                    .hideSoftInputFromWindow(web.windowToken, 0)
                return
            }
            if (op == "back") {
                if (sub.isNotEmpty()) {
                    sub = ""
                    show(h.reading)
                } else h.back()
                return
            }
            if (op == "exit") {
                if (guardian) h.finish() else if (Household.adult) Household.end(h) else h.back()
                return
            }
            if (!guardian) {
                if (op == "child" && Household.adult) {
                    Household.end(h)
                    return
                }
                if (h.screen == Screen.INTRO) {
                    when (op) {
                        "parent" -> h.openGuardian()
                        "step",
                        "permission",
                        "finishGuide",
                        "homeSettings",
                        "reload" -> permissionAction(op, v, j)
                        "preview" -> previewRest()
                    }
                    return
                }
                if (op == "parent") {
                    h.openGuardian(
                        quickTime = v == "quick",
                        update = v == "update",
                        mode = v == "mode" && !Household.adult,
                    )
                    return
                }
                if (h.screen == Screen.HOME) {
                    when (op) {
                        "group" -> {
                            if (!Household.adult) {
                                val group = Group.entries.firstOrNull { it.id() == v } ?: return
                                h.group = group
                                family.savedShelf = group
                                // All three shelves share one authorized catalog. Keep the
                                // clock, tabs and decoded icons mounted across switches.
                                web.event("shelf", group.id())
                            }
                        }
                        "launch" -> {
                            val item = visibleApps[v] ?: return
                            if (Household.adult) {
                                h.catalog.openParentApp(h, item)?.let { issue ->
                                    launchFailed(issue)
                                    if (issue.refreshCatalog) h.retryScan()
                                }
                            } else if (h.catalog.group(item) == h.group) h.launch(item)
                        }
                        "rescan" -> h.retryScan()
                    }
                } else if (
                    !Household.adult && h.screen in setOf(Screen.REST, Screen.QUIZ, Screen.RESULT)
                ) {
                    handleChallenge(j, h.reading, h.voice, { h.restAlerts.stopVoice() }, h::command)
                }
                return
            }
            if (h.screen == Screen.PIN) {
                if (!h.pinBusy && !recoveryRunning)
                    when (op) {
                        "pin" ->
                            if (v.matches(Regex("[0-9]{6}")) && h.vault.waitMs() == 0L)
                                h.validatePin(v.toCharArray(), !h.vault.configured)
                        "resetPin" ->
                            if (h.vault.configured && v.matches(Regex("[0-9]{6}")))
                                recover(j.optString("code"), v)
                    }
                return
            }
            if (h.screen !in adminScreens) return
            h.parent { runCatching { admin(op, v, j) }.onFailure { invalid() } }
        } catch (_: Exception) {
            invalid()
        }
    }

    private fun invalid() {
        web.event("error", "操作未完成，请检查设置后重试。")
        if (h.skyActive()) h.guarded { h.skyRefresh() }
    }

    private fun requireScreen(vararg options: Screen) {
        require(h.screen in options)
    }

    private fun admin(op: String, v: String, j: JSONObject) {
        when (op) {
            "protection" -> {
                requireScreen(Screen.SYSTEM)
                require(sub.isEmpty())
                when (v) {
                    "switchOn", "switchOff" -> {
                        val turnOn = v == "switchOn"
                        h.desktop.protectSwitches(turnOn)
                        if (turnOn && !h.desktop.ready) {
                            permissionAction("permission", "2", j)
                            return
                        }
                    }
                    "adminOn" -> {
                        if (!removal.active) {
                            h.skyReturningSystem()
                            try {
                                removal.request(h)
                            } catch (_: RuntimeException) {
                                h.skyCancelledSystem()
                                web.event("error", "系统未提供设备管理应用入口")
                            }
                            return
                        }
                    }
                    "adminOff" -> {
                        removal.deactivate()
                        // Android commits deactivation asynchronously. Only show system state.
                        for (delay in listOf(450L, 1800L)) web.postDelayed({
                            if (h.skyActive() && h.screen == Screen.SYSTEM && h.hasGrant()) show(h.reading)
                        }, delay)
                    }
                    else -> return
                }
                show(h.reading)
                web.event("toast", when (v) {
                    "adminOff" -> "已请求停用，请核对系统状态"
                    "switchOn" -> "回到儿童首页后开始守护"
                    else -> "已关闭防跳过"
                })
            }
            "sample", "sampleSound", "sampleEnd" -> practice(op, v, j)
            "closeSettings" -> {
                h.finish()
            }
            "child" -> {
                if (!h.vault.onboarded) h.vault.finishSetup()
                Household.end(h)
                h.finish()
            }
            "askAdult" -> {
                if (!h.vault.onboarded) {
                    web.event("error", "请先完成首次设置")
                    return
                }
                confirmedMode = true
                sub = "adultConfirm"
                show(h.reading)
            }
            "enterAdult" -> {
                if (confirmedMode && sub == "adultConfirm" && Household.enter(h, h.hasGrant()))
                    h.finish()
            }
            "page" -> {
                confirmedMode = false
                if (v in checks) {
                    sub = v
                    h.navigate(Screen.SYSTEM)
                } else {
                    val to = settings[v] ?: return
                    sub = ""
                    h.navigate(to)
                }
            }
            "step",
            "permission",
            "finishGuide",
            "homeSettings",
            "reload",
            "developer",
            "switchHome",
            "notificationOff",
            "disableAccess" -> {
                // The overview also offers both supported HOME routes in its default-home sheet.
                if (op == "homeSettings" || (op == "permission" && v == "1"))
                    requireScreen(Screen.SYSTEM, Screen.PARENT)
                else requireScreen(Screen.SYSTEM)
                permissionAction(op, v, j)
            }
            "preview" -> {
                requireScreen(Screen.SYSTEM)
                previewRest()
            }
            "rule" -> {
                val key = j.optString("key")
                requireScreen(
                    if (key in setOf("session", "daily", "restMinutes", "window", "from", "to"))
                        Screen.TIME
                    else Screen.QUIZ_RULES
                )
                val new = h.reading.book.rules.withSkySetting(key, v)
                h.changeRules { new }
                web.event("saved")
            }
            "credit" -> {
                requireScreen(Screen.ADD_TODAY)
                val type =
                    when (j.optString("key")) {
                        "creditDay" -> TimeCredit.DAY
                        "creditSession" -> TimeCredit.SESSION
                        "creditRest" -> TimeCredit.REST
                        else -> return
                    }
                val amount = v.toInt()
                require(amount in 1..MAX_CREDIT_MINUTES)
                h.grantTime(h.reading, type, amount)
            }
            "assign" -> {
                requireScreen(Screen.APPS)
                val key = j.optString("item")
                val item = visibleApps[key] ?: return
                val group = if (v == "none") null else Group.entries.first { it.id() == v }
                h.catalog.assign(item, group)
                // Only acknowledge the row after a successful durable write. A scan or
                // revocation produces a new full snapshot with different item keys.
                web.event("assignment", "$key:${group.id()}")
            }
            "rescan" -> {
                requireScreen(Screen.APPS)
                h.retryScan()
            }
            "voice" -> {
                requireScreen(Screen.VOICE)
                val event = VoiceEvent.entries[v.toInt()]
                h.voice.set(event, !h.voice.enabled(event))
                show(h.reading)
            }
            "listen" -> {
                requireScreen(Screen.VOICE)
                val token = navigationToken
                var started = false
                h.voice.preview { playing ->
                    if (token == navigationToken && h.screen == Screen.VOICE && h.hasGrant()) {
                        val state = if (playing) "playing" else if (started) "idle" else "failed"
                        web.event("previewVoice", state)
                    }
                    started = started || playing
                }
            }
            "newCode" -> {
                requireScreen(Screen.SYSTEM, Screen.PARENT)
                pendingCode = RecoveryCode.create()
                web.event("recovery", pendingCode!!)
            }
            "dropCode" -> pendingCode = null
            "saveCode",
            "deleteCode" -> {
                requireScreen(Screen.PARENT, Screen.SYSTEM)
                if (op == "saveCode") h.vault.saveRecoveryCode(pendingCode ?: return)
                else h.vault.removeRecoveryCode()
                pendingCode = null
                show(h.reading)
                web.event("saved")
            }
            "copy" -> {
                val data =
                    when (v) {
                        "mail" -> "1227888560@qq.com"
                        "link" -> ISSUES
                        "diagnostics" -> h.diagnostics()
                        else -> return
                    }
                h.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("HaloKids", data))
                web.event("toast", "已复制")
            }
            "github" -> {
                requireScreen(Screen.SYSTEM, Screen.FEEDBACK)
                if (
                    runCatching {
                        h.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ISSUES)))
                        if (h.desktop.protectSwitches) h.desktop.leaveChildHome()
                    }
                        .isFailure
                )
                    web.event("sheet", "noBrowser")
            }
            "check",
            "download",
            "install",
            "allowInstall" -> {
                requireScreen(Screen.FEEDBACK)
                when (op) {
                    "check" -> h.updates.check(true)
                    "download" -> h.updates.download()
                    "allowInstall" ->
                        h.openUpdateDestination(
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.fromParts("package", h.packageName, null),
                            )
                        )
                    "install" ->
                        if (!h.packageManager.canRequestPackageInstalls())
                            web.event("sheet", "installPermission")
                        else
                            h.updates.installation()?.let(h::openUpdateDestination)
                                ?: web.event("sheet", "lostDownload")
                }
            }
        }
    }

    private fun endSample() {
        if (sample != null) h.voice.stop()
        sample = null
    }

    // Only authenticated parents may inspect answers. This path never writes to the ledger.
    private fun practice(op: String, v: String, request: JSONObject) {
        requireScreen(Screen.QUIZ_RULES)
        val settings = h.reading.book.rules.quiz
        val previous = sample?.takeIf { it.settings == settings }
        if (op == "sampleEnd") {
            endSample()
            return
        }
        if (op == "sample") {
            val step = PracticeBank.stride(settings.band, settings.subject)
            val size = PracticeBank.size(settings.band, settings.subject).toLong()
            val seed = previous?.let { (it.seed + step) % size } ?: kotlin.random.Random.nextLong(size)
            endSample()
            val challenge = Challenge(++sampleSerial, seed, settings, selected = 0)
            sample = challenge
            val question = Questions.at(challenge)
            val payload = JSONObject()
            payload.presentQuestion(challenge, question,
                settings.band == Band.TODDLER && h.voice.enabled(VoiceEvent.QUIZ))
            web.event("sample", payload.toString())
            return
        }
        if (previous == null || request.optString("sampleId") != previous.id.toString() ||
            settings.band != Band.TODDLER || !h.voice.enabled(VoiceEvent.QUIZ)) return
        val question = Questions.at(previous)
        val cue = question.pictures ?: return
        val index = v.toIntOrNull()
        val clip = when {
            v == "prompt" -> cue.sayPrompt
            index != null && index in question.options.indices ->
                cue.answerVoice(index, question.options[index])
            else -> return
        }
        h.voice.previewQuestion(clip)
    }

    private fun previewRest() {
        if (preview?.isShowing == true) return
        if (!h.restAlerts.previewPage()) preview = h.showRestPreview { preview = null }
    }

    private fun permissionAction(op: String, v: String, j: JSONObject) {
        if (!guardian && h.vault.configured) return
        if (op == "step") {
            if (v !in steps && v != "guideDone") return
            guideMask = j.optInt("mask", 31).takeIf { it in 1..31 } ?: 31
            sub = v
            if (!guardian) h.permissions.saveStep(steps.indexOf(v).coerceAtLeast(0))
            show(h.reading)
            return
        }
        if (op == "finishGuide") {
            h.permissions.finishGuide()
            sub = ""
            show(h.reading)
            return
        }
        if (op == "reload") {
            h.permissions.applyRecommendation()
            show(h.reading)
            return
        }
        if (op == "notificationOff") {
            h.restAlerts.setEnabled(false)
            show(h.reading)
            return
        }
        if (op == "disableAccess") {
            h.desktop.disable()
            show(h.reading)
            return
        }
        // Enabling an already granted notification switch stays in this page.
        if (op == "permission" && v == "0" && j.optBoolean("enable", false) && h.restAlerts.canShow()) {
            h.restAlerts.setEnabled(true)
            show(h.reading)
            return
        }
        if (op == "permission" && sub in steps && steps.indexOf(sub) != v.toInt()) return
        val wasArmed = h.desktop.armed
        h.desktop.leaveChildHome()
        if (guardian) {
            continueAfterUnlock = sub
            h.skyReturningSystem()
        }
        val opened =
            when (op) {
                "developer" ->
                    runCatching {
                            h.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                            )
                        }
                        .isSuccess
                "switchHome" -> h.launchSystemHomeSettings().also { if (it) h.desktop.disable() }
                "homeSettings" -> h.launchSystemHomeSettings()
                "permission" -> {
                    val access = SetupAccess.entries[v.toInt()]
                    // Viewing Android settings is separate from turning reminders on.
                    if (access == SetupAccess.NOTIFICATIONS && j.optBoolean("enable", false)) {
                        notificationPending = true
                        if (h.permissions.requestNotification(h, REST_PERMISSION_REQUEST)) true
                        else h.permissions.openSettings(h, access)
                    } else h.permissions.openSettings(h, access)
                }
                else -> false
            }
        pendingOverlayCheck = opened && sub == "guideOverlay" && op == "permission" && v == "4"
        if (!opened) {
            if (wasArmed) h.desktop.enterChildHome()
            if (guardian) {
                continueAfterUnlock = ""
                h.skyCancelledSystem()
            }
            notificationPending = false
            if (op == "homeSettings" || op == "switchHome" || v == "1")
                web.event("sheet", "roleUnavailable")
            else web.event("error", "系统未提供该入口，请在系统设置中查找。")
        }
    }

    private fun recover(code: String, newPin: String) {
        val token = navigationToken
        val securePin = newPin.toCharArray()
        recoveryRunning = true
        family.crypto.execute {
            val outcome = runCatching { h.vault.recover(code, securePin) }.getOrNull()
            securePin.fill('0')
            h.runOnUiThread {
                recoveryRunning = false
                if (!h.skyActive() || navigationToken != token || h.screen != Screen.PIN)
                    return@runOnUiThread
                when (outcome) {
                    PinRecovery.RESET -> {
                        h.pinError = "密码已重设，请验证新密码。"
                        web.event("reset")
                        show(h.reading)
                    }
                    PinRecovery.UNAVAILABLE -> web.event("error", "当前没有可用的恢复码。")
                    else -> {
                        val delay = h.vault.recoveryWaitMs()
                        web.event(
                            "error",
                            when {
                                delay > 0 -> "请等 " + lengthText(delay) + " 后再试。"
                                outcome == null -> "暂时无法重设密码。"
                                else -> "恢复码不正确。"
                            },
                        )
                    }
                }
            }
        }
    }
}
