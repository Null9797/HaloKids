package studio.halohome.halokids

import android.content.res.ColorStateList
import android.graphics.Color
import android.text.InputFilter
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.TextView
import studio.halohome.halokids.core.Band
import studio.halohome.halokids.core.Group
import studio.halohome.halokids.core.MAX_DAILY_MINUTES
import studio.halohome.halokids.core.QuizRules
import studio.halohome.halokids.core.Subject

private fun appIconView(activity: HomeActivity, app: AppItem) =
    ImageView(activity).apply {
        setImageBitmap(app.icon)
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

internal fun HomeActivity.appPage() {
    titleBlock("应用与分组", "从中间列表选择一款应用，再设置孩子在哪一组看见它。")
    if (scanning || scanFailed || apps.isEmpty()) {
        sheet.put(
            panel(white, 22, 15).apply {
                put(label(if (scanning) "正在读取应用…" else "没有读取到可启动应用。", 16, muted))
                if (!scanning) {
                    gap(9)
                    put(smallButton("重新读取", white) { parent { retryScan() } }, WRAP)
                }
            }
        )
        return
    }

    val size = guardianSizing
    val split = size.landscape && size.fitsColumns(292) && size.available >= 345 * size.fontScale
    if (split && apps.none { it.component == appSelection }) appSelection = apps.first().component
    val previousPosition = appListPosition
    val previousTop = appListTop
    val allowed = label("", 14, muted)
    val adapter = GroupAppAdapter(this, apps)
    val list =
        ListView(this).apply {
            this.adapter = adapter
            itemsCanFocus = true
            divider = null
            cacheColorHint = Color.TRANSPARENT
            isVerticalScrollBarEnabled = true
            clipToPadding = false
            setOnScrollListener(
                object : AbsListView.OnScrollListener {
                    override fun onScrollStateChanged(view: AbsListView, state: Int) = Unit

                    override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                        if (visible != 0 && isAttachedToWindow) {
                            appListPosition = first
                            appListTop = view.getChildAt(0)?.top ?: 0
                        }
                    }
                }
            )
        }
    val details = FrameLayout(this)

    fun update(refreshList: Boolean) {
        val selected = apps.firstOrNull { it.component == appSelection }
        allowed.text =
            getString(R.string.allowed_apps_count, apps.count { catalog.group(it) != null })
        if (refreshList) {
            val first = list.firstVisiblePosition
            val top = list.getChildAt(0)?.top ?: 0
            adapter.notifyDataSetChanged()
            list.setSelectionFromTop(first, top)
        }
        if (split && selected != null) {
            details.removeAllViews()
            details.addView(
                appDetails(selected) { update(true) },
                FrameLayout.LayoutParams(FILL, WRAP),
            )
        }
    }

    adapter.onChoose = { item ->
        parent {
            if (split) {
                if (appSelection != item.component) {
                    appSelection = item.component
                    update(true)
                }
            } else assignWithDialog(item)
        }
    }
    update(false)

    val browser =
        panel(white, 21, 7).apply {
            put(
                row().apply {
                    pad(9, 7)
                    put(label("应用 · ${apps.size} 个", 16, ink, true), 0, WRAP, 1f)
                    put(allowed, WRAP)
                }
            )
            rule(6)
            gap(3)
            put(list, FILL, 0, 1f)
        }
    if (split) {
        sheet.put(
            row().apply {
                gravity = Gravity.TOP
                put(browser, 0, FILL, .58f)
                gap(size.gutter)
                put(details, 0, FILL, .42f)
            },
            FILL,
            0,
            1f,
        )
    } else sheet.put(browser, FILL, 0, 1f)
    list.post { list.setSelectionFromTop(previousPosition.coerceIn(apps.indices), previousTop) }
}

private class GroupAppAdapter(private val host: HomeActivity, private val entries: List<AppItem>) :
    BaseAdapter() {
    private data class Row(val logo: ImageView, val name: TextView, val subtitle: TextView)

    var onChoose: (AppItem) -> Unit = {}

    override fun getCount() = entries.size

    override fun getItem(position: Int) = entries[position]

    override fun getItemId(position: Int) = entries[position].component.hashCode().toLong()

    override fun hasStableIds() = true

    override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
        val item = getItem(position)
        val view =
            recycled
                ?: host.row().apply {
                    pad(9, 6)
                    minimumHeight = host.dp(54)
                    val logo =
                        ImageView(host).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }
                    val name =
                        host.parentText("", ParentText.ROW).apply {
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                        }
                    val description = host.parentText("", ParentText.DETAIL)
                    put(logo, 35, 35)
                    gap(9)
                    put(
                        host.col().apply {
                            put(name)
                            gap(3)
                            put(description)
                        },
                        0,
                        WRAP,
                        1f,
                    )
                    gap(5)
                    put(host.pictureMark(Mark.CHEVRON, 16, quietInk), 17, 17)
                    tag = Row(logo, name, description)
                }
        val row = view.tag as Row
        val subtitle = host.catalog.group(item)?.let { "已允许 · " + it.title } ?: "未允许"
        row.logo.setImageBitmap(item.icon)
        row.name.text = item.name
        row.subtitle.text = subtitle
        view.background =
            host.shape(
                if (host.appSelection == item.component) shade("F0EDFC") else Color.TRANSPARENT,
                11,
            )
        view.tooltipText = item.name
        view.contentDescription = item.name + "，" + subtitle
        view.isFocusable = true
        view.setOnClickListener { onChoose(item) }
        return view
    }
}

private fun HomeActivity.assignWithDialog(item: AppItem) {
    val details = appDetails(item, framed = false) {
        dialog?.dismiss()
        navigate(Screen.APPS)
    }
    glassDialog("应用分组", details, listOf(GlassAction("完成", true)), 590)
}

private fun HomeActivity.appDetails(item: AppItem, framed: Boolean = true, onUpdate: () -> Unit) =
    (if (framed) panel(white, 24, 16) else col()).apply {
        val saved = catalog.group(item)
        put(
            row().apply {
                put(appIconView(this@appDetails, item), 45, 45)
                gap(13)
                put(
                    col().apply {
                        put(
                            label(item.name, 19, ink, true).apply {
                                maxLines = 2
                                ellipsize = TextUtils.TruncateAt.END
                                tooltipText = item.name
                            }
                        )
                        gap(5)
                        put(
                            label(
                                saved?.let { "已允许 · " + it.title } ?: "未允许",
                                14,
                                if (saved != null) green else muted,
                            )
                        )
                    },
                    0,
                    WRAP,
                    1f,
                )
            }
        )
        gap(8)
        rule()
        gap(11)
        put(label("孩子能在哪个分组看到它？", 16, ink, true))
        gap(8)
        (Group.entries + listOf(null)).forEach { category ->
            val selected = category == saved
            val title = category?.title ?: "不允许"
            put(
                row().apply {
                    minimumHeight = dp(45)
                    pad(8, 4)
                    background = tapShape(if (selected) lilac else Color.TRANSPARENT, 13)
                    put(
                        pictureMark(
                            category?.mark ?: Mark.LOCK,
                            20,
                            if (selected) purple else muted,
                        ),
                        24,
                        24,
                    )
                    gap(8)
                    put(label(title, 17, if (selected) deep else ink), 0, WRAP, 1f)
                    put(
                        RadioButton(context).apply {
                            isChecked = selected
                            isClickable = false
                            isFocusable = false
                            buttonTintList =
                                ColorStateList.valueOf(if (selected) purple else shade("BCB7CE"))
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        },
                        WRAP,
                    )
                    isSelected = selected
                    contentDescription = title + if (selected) "，已选中" else ""
                    isFocusable = true
                    setOnClickListener {
                        parent {
                            if (category != saved) {
                                catalog.assign(item, category)
                                onUpdate()
                            }
                        }
                    }
                }
            )
            gap(4)
        }
        gap(8)
        put(label("新安装的应用默认不允许。", 14, muted))
    }

private fun HomeActivity.number(
    title: String,
    current: Int,
    range: IntRange,
    unit: String,
    save: (Int) -> Unit,
) {
    val input = EditText(this).apply {
        setText(getString(R.string.ascii_field_value, current.toString()))
        contentDescription = title
        filters = arrayOf(InputFilter.LengthFilter(4))
    }
    val presets = when (title) {
        "单次时长" -> listOf(10, 20, 30)
        "每日上限" -> listOf(30, 60, 90)
        "休息时长" -> listOf(5, 10, 15)
        else -> when (unit) {
            "分钟" -> listOf(1, 3, 5)
            else -> listOf(1, 2, 3)
        }
    }.filter { it in range }
    val box = col().apply {
        put(label("可填 " + range.first + "–" + range.last + " " + unit, 16, muted))
        gap(8)
        put(glassNumberField(input, unit))
        if (presets.size > 1) {
            gap(8)
            put(numberPresets(presets, unit, input))
        }
    }
    glassDialog(title, box, listOf(GlassAction("取消"), GlassAction("保存", true) { popup ->
        parent {
            val value = input.text.toString().toIntOrNull()
            if (value == null || value !in range)
                input.error = "请输入 " + range.first + "–" + range.last + " 之间的数字"
            else {
                popup.dismiss()
                save(value)
            }
        }
    }))
}

private fun HomeActivity.setTime(start: Boolean) {
    val rules = reading.book.rules
    val initial = if (start) rules.from else rules.to
    fun wheel(maximum: Int, current: Int, name: String) = android.widget.NumberPicker(this).apply {
        minValue = 0
        maxValue = maximum
        wrapSelectorWheel = true
        value = current
        setFormatter { it.toString().padStart(2, '0') }
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        contentDescription = name
        background = glass(lilac, 17)
    }
    val hour = wheel(23, initial / 60, "小时")
    val minute = wheel(59, initial % 60, "分钟")
    val content = row().apply {
        gravity = Gravity.CENTER
        put(hour, 0, 158, 1f)
        gap(9)
        put(label(":", 29, deep, true), WRAP)
        gap(9)
        put(minute, 0, 158, 1f)
    }
    glassDialog(if (start) "选择开始时间" else "选择结束时间", content,
        listOf(GlassAction("取消"), GlassAction("确定", true) { popup ->
            parent {
                val value = hour.value * 60 + minute.value
                if (value == if (start) rules.to else rules.from) tell("开始和结束需不同，全天可用请关闭时段限制。")
                else {
                    popup.dismiss()
                    changeRules { if (start) it.copy(from = value) else it.copy(to = value) }
                }
            }
        }),
    )
}

private fun HomeActivity.switchRow(
    caption: String,
    subtitle: String,
    current: Boolean,
    mark: Mark? = null,
    change: (Boolean) -> Unit,
) =
    row().apply {
        val size = guardianSizing
        minimumHeight = dp(size.rowHeight)
        pad(size.inset, 0)
        if (mark != null) {
            val chip = if (size.compact) 28 else 32
            put(iconChip(mark, mark.tintChip, 10, if (size.compact) 16 else 18), chip, chip)
            gap(if (size.compact) 7 else 9)
        }
        put(
            col().apply {
                pad(0, if (size.compact) 5 else 7)
                put(parentText(caption, ParentText.ROW).apply { if (size.compact) textSize = 15f })
                if (subtitle.isNotEmpty()) {
                    gap(2)
                    put(parentText(subtitle, ParentText.DETAIL).apply { textSize = size.detailSize.toFloat() })
                }
            },
            0,
            WRAP,
            1f,
        )
        gap(8)
        val toggle =
            designSwitch(current, caption) { checked -> parent { change(checked) } }.apply {
                minimumHeight = dp(size.rowHeight)
                minHeight = dp(size.rowHeight)
            }
        put(toggle, WRAP)
        setOnClickListener { toggle.isChecked = !toggle.isChecked }
    }

internal fun HomeActivity.timePage() {
    val current = reading.book.rules
    val size = guardianSizing
    titleBlock("使用时间")
    val limits =
        settingsGroup(
            settingRow("单次时长", "${current.session} 分钟", Mark.TIMER) {
                number("单次时长", current.session, 1..180, "分钟") { n ->
                    changeRules { it.copy(session = n) }
                }
            },
            settingRow("休息时长", "${current.rest} 分钟", Mark.CUP) {
                number("休息时长", current.rest, 1..120, "分钟") { n ->
                    changeRules { it.copy(rest = n) }
                }
            },
            settingRow("每日上限", "${current.daily} 分钟", Mark.CALENDAR) {
                number("每日上限", current.daily, 1..MAX_DAILY_MINUTES, "分钟") { n ->
                    changeRules { it.copy(daily = n) }
                }
            },
            heading = "时长与休息",
        )
    val toggle =
        switchRow(
            "限制使用时段",
            if (current.window) hhmm(current.from) + "–" + hhmm(current.to) else "全天可用",
            current.window,
            Mark.CALENDAR,
        ) { enabled -> changeRules { it.copy(window = enabled) } }
    val hours =
        if (current.window)
            settingsGroup(
                toggle,
                settingRow("开始时间", hhmm(current.from), Mark.SUNRISE) { setTime(true) },
                settingRow("结束时间", hhmm(current.to), Mark.SUNSET) { setTime(false) },
                heading = "可用时段",
            )
        else
            settingsGroup(
                toggle,
                settingRow("开始时间", "任意时间", Mark.SUNRISE),
                settingRow("结束时间", "任意时间", Mark.SUNSET),
                heading = "可用时段",
            )
    putGuardianCards(limits, hours, 218)
    sheet.gap(size.gutter)
    sheet.put(panel(lilac, 22, size.inset).apply {
        val caption = label("打开应用开始计时，回到首页暂停。", size.detailSize, muted)
        val help = smallButton("查看完整计时规则", white, Mark.INFO) { info("完整计时规则", fullTimeRules) }
        if (size.fitsColumns(216))
            put(row().apply {
                put(caption, 0, WRAP, 1f)
                gap(size.gutter)
                put(help, WRAP)
            })
        else {
            put(caption)
            gap(5)
            put(help, WRAP)
        }
    })
}

private val fullTimeRules =
    "从应用小屋打开应用开始计时。回到 HaloKids 首页暂停，再打开任意允许的应用会接着使用同一段余额。\n\n" +
        "常规顺序为禁用时段、每日额度、休息、本段额度。答题奖励受这些规则限制。家长可单独延长今日额度、一次观看或一次休息。家长授权的一次观看可在禁用时段使用，余额不足时自动补足。\n\n" +
        "同一次开机内，按记录的本地时区和经过时间计时。开始晚于结束表示跨午夜，跨日刷新每日额度，未完的休息继续。\n\n" +
        "没有回到 HaloKids 时，关屏或切到其他系统页面仍会计入当前段，最多扣到本段截止。在其他应用中使用前台倒计时，普通闹钟作为备用。系统限制后台时，备用提醒可能延迟。"

internal fun HomeActivity.quizRulesPage() {
    val quiz = reading.book.rules.quiz
    val ages = listOf(Band.TODDLER, Band.LITTLE, Band.MIDDLE, Band.BIG)
    val subjects =
        if (quiz.band == Band.TODDLER) Subject.entries.filter { it != Subject.EVERYDAY }
        else Subject.entries
    fun subjectName(subject: Subject) =
        when {
            quiz.band == Band.TODDLER && subject == Subject.NUMBER -> "看图数数"
            quiz.band == Band.TODDLER && subject == Subject.PATTERN -> "形状和颜色"
            else -> subject.title
        }
    fun modify(edit: (QuizRules) -> QuizRules) = changeRules { it.copy(quiz = edit(it.quiz)) }
    val size = guardianSizing
    titleBlock("答题加时")
    val toggle = switchRow("允许答题加时", "", quiz.enabled) { enabled ->
        modify { it.copy(enabled = enabled) }
    }
    val ruleHelp = {
        info(
            "答题与奖励",
            "每次休息最多挑战一轮。题目开始后沿用本轮难度和题量，休息自然结束或进入禁用时段会收起未完成挑战。每轮结算一次，奖励在下次打开应用时使用。剩余额度不足会缩短奖励。",
        )
    }
    if (!quiz.enabled) {
        sheet.put(settingsGroup(toggle))
        return
    }
    val fields =
        settingsGroup(
            toggle,
            settingRow("年龄 / 难度", quiz.band.title) {
                choose(
                    "年龄 / 难度",
                    ages.map { it.title }.toTypedArray(),
                    ages.indexOf(quiz.band),
                ) { index ->
                    modify {
                        val band = ages[index]
                        val subject =
                            if (band == Band.TODDLER && it.subject == Subject.EVERYDAY) Subject.MIXED
                            else it.subject
                        it.copy(band = band, subject = subject)
                    }
                }
            },
            settingRow("科目", subjectName(quiz.subject)) {
                choose(
                    "科目",
                    subjects.map(::subjectName).toTypedArray(),
                    subjects.indexOf(quiz.subject),
                ) { index -> modify { it.copy(subject = subjects[index]) } }
            },
            settingRow("每轮题量", "${quiz.count} 道") {
                number("每轮题量", quiz.count, 1..8, "道") { count ->
                    modify { it.copy(count = count, target = minOf(it.target, count)) }
                }
            },
            settingRow("达标标准", "至少答对 ${quiz.target} 道") {
                number("至少答对几道", quiz.target, 1..quiz.count, "道") {
                    modify { rules -> rules.copy(target = it) }
                }
            },
            heading = "题目",
        )
    val reward =
        settingsGroup(
            settingRow("每轮加时", "${quiz.bonus} 分钟") {
                number("每轮加时", quiz.bonus, 1..30, "分钟") {
                    modify { rules -> rules.copy(bonus = it) }
                }
            },
            settingRow("每天奖励次数", "最多 ${quiz.perDay} 次") {
                number("每天奖励次数", quiz.perDay, 1..8, "次") {
                    modify { rules -> rules.copy(perDay = it) }
                }
            },
            col().apply {
                pad(size.inset, 7)
                put(panel(shade("FFF4E5"), 19, size.inset).apply {
                    put(label("答对 ${quiz.target} / ${quiz.count} 道，奖励 ${quiz.bonus} 分钟", size.sectionSize, ink, true))
                    gap(4)
                    val note =
                        if (size.shortLandscape) "奖励受今日额度和可用时段限制。"
                        else "下次打开应用时使用，受今日额度和可用时段限制。"
                    put(label(note, size.detailSize, muted))
                })
                gap(4)
                put(smallButton("查看答题规则", white, Mark.INFO, ruleHelp), WRAP)
            },
            heading = "奖励",
        )
    putGuardianCards(fields, reward, 232)
}

internal fun DesktopGuard.switchStatus(ready: Boolean): String =
    when {
        !protectSwitches -> "未开启"
        Household.adult -> "家长模式 · 已暂停"
        !ready -> "等待自动返回连接"
        !armed -> "回到儿童首页后启用"
        else -> "守护中"
    }

private fun HomeActivity.switchProtectionDialog() {
    val enabled = desktop.protectSwitches
    val ready = desktop.ready
    val actions = mutableListOf(GlassAction("取消"))
    if (enabled) {
        actions += GlassAction("关闭防跳过") { popup ->
            parent {
                popup.dismiss()
                desktop.protectSwitches(false)
                navigate(Screen.SYSTEM)
            }
        }
    }
    if (!enabled || !ready) {
        val action = when {
            enabled -> "检查连接"
            ready -> "同意并开启"
            else -> "同意并去授权"
        }
        actions += GlassAction(action, true) { popup ->
            parent {
                popup.dismiss()
                desktop.protectSwitches(true)
                if (!desktop.ready) openAccessibilitySettings()
                if (hasGrant()) navigate(Screen.SYSTEM)
            }
        }
    }
    glassDialog(
        "防跳过",
        label(
            "开启「HaloKids 自动返回」并回到儿童首页后生效。除正在计时的应用外，从最近任务打开受守护应用时，HaloKids 会尝试返回小屋。家长模式下暂停守护。\n\n" +
                "仅在本机核对应用窗口标识。若已授予使用情况访问权，还会核对前台应用。不读取屏幕内容，不保存切换历史。\n\n" +
                "系统设置、电话等仍可使用。系统限制或分屏可能影响返回。可随时在这里关闭防跳过。",
            16, muted,
        ),
        actions,
    )
}

internal fun HomeActivity.systemPage() {
    val home = isDefaultHome()
    val overlay = restAlerts.permissionStatus
    lastOverlayStatus = overlay
    lastDesktopConnected = desktop.serviceConnected
    val authorized = desktop.wanted && desktop.authorized
    val guardStatus =
        when {
            !desktop.wanted -> "已关闭"
            !authorized -> "待授权"
            !lastDesktopConnected -> "已授权 · 服务未连接"
            desktop.armed -> "已开启"
            else -> "回到首页后启用"
        }
    val notification =
        when {
            !permissions.granted(SetupAccess.NOTIFICATIONS) -> "待授权"
            restAlerts.enabled -> "已开启"
            else -> "已关闭"
        }
    val behavior =
        if (restAlerts.overlayAllowed) "到点自动进入休息页。"
        else "开启上层显示权限后，到点可自动进入休息页。"
    val size = guardianSizing
    titleBlock("桌面与恢复", behavior.takeUnless { size.shortLandscape })
    val systemAccess =
        settingsGroup(
            settingRow("默认桌面", if (home) "已设为默认" else "当前未设为默认桌面", Mark.HOME) {
                requestHome()
            },
            settingRow("无障碍自动返回", guardStatus, Mark.ACCESS) {
                if (!desktop.wanted) enableDesktopReturn()
                else
                    choose("无障碍自动返回", arrayOf("打开系统无障碍设置", "关闭自动返回")) { index ->
                        if (index == 0) openAccessibilitySettings()
                        else
                            parent {
                                desktop.disable()
                                navigate(Screen.SYSTEM)
                            }
                    }
            },
            settingRow(
                "使用情况访问权",
                if (permissions.granted(SetupAccess.USAGE)) "已允许" else "待授权",
                Mark.ACTIVITY,
            ) { openPermissionSetting(SetupAccess.USAGE) },
            settingRow("上层显示权限", overlay, Mark.LAYERS) { openOverlaySettings() },
            settingRow("通知权限", notification, Mark.BELL) { restNotificationOptions() },
            heading = "系统权限",
        )
    val recovery = mutableListOf<View>(
            settingRow("防跳过", desktop.switchStatus(authorized && lastDesktopConnected), Mark.SHIELD) {
                switchProtectionDialog()
            },
            settingRow("权限引导", mark = Mark.ARROW) { openPermissionGuide() },
            settingRow("预览休息页", "体验示例，不扣时间", Mark.EYE) {
                if (!restAlerts.overlayAllowed || !restAlerts.previewPage())
                    previewGuardianRest()
            },
            settingRow("切回系统桌面", "关闭自动返回", Mark.TURN) { switchSystemHome() },
            settingRow("密码恢复码", if (vault.recoveryConfigured) "已启用" else "可选设置", Mark.LOCK) {
                recoveryCodeSettings()
            },
        )
    if (size.shortLandscape)
        recovery.add(label(behavior, size.detailSize, muted).apply { pad(size.inset, 8) })
    val actions = settingsGroup(*recovery.toTypedArray(), heading = "恢复与检查")
    putGuardianCards(systemAccess, actions, 273)
}

internal fun HomeActivity.voicePage() {
    val size = guardianSizing
    titleBlock("语音提醒")
    fun eventRow(event: VoiceEvent): View {
        val mark = when (event) {
            VoiceEvent.OPEN -> Mark.PLAY
            VoiceEvent.RETURN -> Mark.HOME
            VoiceEvent.SOON -> Mark.CLOCK
            VoiceEvent.REST -> Mark.BELL
            VoiceEvent.QUIZ -> Mark.BABY
        }
        return switchRow(event.title, event.detail, voice.enabled(event), mark) { voice.set(event, it) }
    }
    val controls =
        settingsGroup(
            *VoiceEvent.entries.filter { it != VoiceEvent.QUIZ }.map(::eventRow).toTypedArray(),
            heading = "哪些时候会播报？",
        )
    val preview =
        settingsGroup(
            eventRow(VoiceEvent.QUIZ),
            col().apply {
                pad(size.inset, size.inset)
                put(parentText("试听提醒", ParentText.SECTION).heading().apply { textSize = size.sectionSize.toFloat() })
                gap(4)
                put(label("听一听孩子打开应用时的提醒。", size.detailSize, muted))
                gap(6)
                put(smallButton("试听一段", purple, Mark.SPEAKER) { parent { voice.preview() } }, WRAP)
            },
            heading = "答题与试听",
        ).apply { background = glass(lilac, 23) }
    putGuardianCards(controls, preview, 255)
}
