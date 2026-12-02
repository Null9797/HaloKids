package studio.halohome.halokids

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import studio.halohome.halokids.core.Gate
import studio.halohome.halokids.core.MINUTE
import studio.halohome.halokids.core.MAX_CREDIT_MINUTES
import studio.halohome.halokids.core.Reading
import studio.halohome.halokids.core.TimeCredit

internal fun HomeActivity.welcomePage() {
    val returning = vault.configured
    val card = panel(lilac, 33, if (wide) 31 else 25)
    val copy = col().apply {
        put(label(
            if (returning) "继续准备儿童桌面" else "欢迎来到 HaloKids",
            if (wide) 41 else 34, ink, true,
        ).heading())
        gap(12)
        put(label("为孩子准备应用小屋、观看时间和休息规则。先请家长完成设置。", 18, muted))
        gap(18)
        put(button(if (returning) "输入密码继续" else "设置家长密码", purple, Mark.LOCK) {
            navigate(Screen.PIN)
        }, WRAP)
        gap(8)
        if (!returning)
            put(smallButton("权限引导", white, Mark.SHIELD) { openPermissionGuide() }, WRAP)
        gap(6)
        put(smallButton("找回访问权限", white, Mark.INFO) { info("家长恢复路径", recoveryText) }, WRAP)
    }
    val illustration = centeredBox(star(), if (wide) minOf(206, contentDp / 4) else minOf(186, contentDp / 2))
    if (wide) {
        card.put(row().apply {
            put(copy, 0, WRAP, 1.25f)
            gap(17)
            put(illustration, 0, if (viewportDp < 520) 157 else 206, .75f)
        })
    } else {
        card.put(illustration, FILL, 186)
        card.gap(14)
        card.put(copy)
    }
    sheet.put(centeredBox(card, minOf(contentDp, if (wide) 895 else 585)))
}

private data class ParentItem(val screen: Screen, val title: String, val mark: Mark, val tone: Int)

private val guardianPages =
    listOf(
        ParentItem(Screen.PARENT, "概览", Mark.GRID, lilac),
        ParentItem(Screen.SYSTEM, "桌面与恢复", Mark.HOME, mint),
        ParentItem(Screen.APPS, "应用与分组", Mark.GRID, sky),
        ParentItem(Screen.TIME, "使用时间", Mark.CLOCK, lilac),
        ParentItem(Screen.QUIZ_RULES, "答题加时", Mark.SPARK, peach),
        ParentItem(Screen.VOICE, "语音提醒", Mark.SPEAKER, shade("F9DEF0")),
        ParentItem(Screen.AUTHOR, "打赏与联系", Mark.HEART, peach),
        ParentItem(Screen.FEEDBACK, "反馈与更新", Mark.INFO, lilac),
    )

// Constructed in the parent workspace; not inflated from a layout resource.
@android.annotation.SuppressLint("ViewConstructor")
internal class GuardianRail(private val host: HomeActivity, tabs: Boolean = false) :
    LinearLayout(host) {
    private val choices = linkedMapOf<Screen, LinearLayout>()

    init {
        orientation = VERTICAL
        if (tabs) background = host.glass(white, 23)
        val size = host.guardianSizing
        pad(if (size.compact) 7 else 9, if (size.compact) 5 else 9)
        if (!tabs && !size.shortLandscape)
            put(
                host.col().apply {
                    setPadding(host.dp(8), 0, host.dp(5), 0)
                    put(host.parentText("家长空间", ParentText.SECTION))
                }
            )
        if (!tabs && !size.shortLandscape) gap(if (size.compact) 4 else 8)
        var strip: LinearLayout = this
        guardianPages.forEachIndexed { index, item ->
            if (tabs && index % 4 == 0) {
                strip = host.row()
                if (index != 0) gap(3)
                put(strip)
            }
            val place =
                host.row().apply {
                    minimumHeight = host.dp(if (size.shortLandscape) 44 else 48)
                    if (tabs) gravity = Gravity.CENTER
                    pad(6, 4)
                    background = host.tapShape(Color.TRANSPARENT, 13)
                    val showIcon = !tabs || host.contentDp >= 550 * size.fontScale.coerceAtLeast(1f)
                    if (showIcon) {
                        put(host.iconChip(item.mark, item.tone, 9, if (tabs) 15 else 18), if (tabs) 24 else 31, if (tabs) 24 else 31)
                        gap(if (tabs) 5 else 8)
                    }
                    put(
                        host.parentText(item.title, ParentText.ROW).apply {
                            if (tabs || size.compact) textSize = if (tabs) 14f else 15f
                        },
                        if (tabs) WRAP else 0,
                        WRAP,
                        if (tabs) 0f else 1f,
                    )
                    isFocusable = true
                    contentDescription = item.title
                    setOnClickListener {
                        if (host.screen != item.screen)
                            host.parent {
                                select(item.screen)
                                host.navigate(item.screen)
                            }
                    }
                }
            choices[item.screen] = place
            if (tabs) {
                strip.put(place, 0, WRAP, 1f)
                if (index == guardianPages.lastIndex)
                    repeat((4 - guardianPages.size % 4) % 4) {
                        strip.put(android.widget.Space(host), 0, 1, 1f)
                    }
            } else {
                put(place)
                if (!size.shortLandscape) gap(if (size.compact) 1 else 2)
            }
        }
    }

    fun select(screen: Screen) {
        choices.forEach { (target, item) ->
            val selected = target == screen
            if (item.isSelected != selected) {
                item.isSelected = selected
                item.background =
                    host.tapShape(if (selected) white else Color.TRANSPARENT, 15)
            }
        }
    }
}

internal fun HomeActivity.settingRow(
    title: String,
    value: String = "",
    mark: Mark? = null,
    min: Int = guardianSizing.rowHeight,
    onTap: (() -> Unit)? = null,
) =
    row().apply {
        val size = guardianSizing
        minimumHeight = dp(min.coerceAtLeast(48))
        pad(size.inset, if (size.compact) 5 else 7)
        if (mark != null) {
            val chip = if (size.compact) 28 else 32
            put(iconChip(mark, mark.tintChip, 10, if (size.compact) 16 else 18), chip, chip)
            gap(if (size.compact) 7 else 9)
        }
        val caption = parentText(title, ParentText.ROW).apply {
            if (size.compact) textSize = 15f
        }
        val labels =
            if (value.isEmpty()) caption
            else SettingLabels(
                caption,
                parentText(value, ParentText.DETAIL).apply { textSize = size.detailSize.toFloat() },
                dp(8),
            )
        put(labels, 0, WRAP, 1f)
        if (onTap != null) {
            gap(6)
            put(pictureMark(Mark.CHEVRON, 16, quietInk), 16, 16)
            background = tapShape(Color.TRANSPARENT, 13)
            isFocusable = true
            contentDescription = if (value.isEmpty()) title else "$title，$value"
            setOnClickListener { parent(onTap) }
        } else if (value.isNotEmpty()) gap(22)
    }

internal fun HomeActivity.settingsGroup(vararg rows: View, heading: String? = null) =
    panel(white, 23, 0).apply {
        val size = guardianSizing
        if (heading != null)
            put(parentText(heading, ParentText.SECTION).heading().apply {
                textSize = size.sectionSize.toFloat()
                setPadding(dp(size.inset), dp(size.inset), dp(size.inset), dp(if (size.compact) 4 else 7))
            })
        rows.forEachIndexed { i, control ->
            if (i != 0) rule(size.inset)
            put(control)
        }
    }

internal fun HomeActivity.parentPage() {
    val start = !vault.onboarded
    val size = guardianSizing
    if (start) titleBlock("准备应用和规则", "密码已保存。选好应用后，即可交给孩子。") else titleBlock("概览")
    val rules = reading.book.rules
    val count = apps.count { catalog.group(it) != null }
    if (start) {
        sheet.put(
            panel(lilac, 24, 20).apply {
                put(label("准备好了吗？", 23, deep, true))
                gap(10)
                put(label("可以先选应用和使用时间，之后随时从「家长设置」回来调整。", 16, muted))
                gap(8)
                put(
                    button("完成设置，交给孩子", purple, Mark.CHECK) {
                        parent {
                            vault.finishSetup()
                            navigate(Screen.HOME)
                        }
                    },
                    WRAP,
                )
            }
        )
        sheet.gap(13)
    } else {
        val balance =
            col().apply {
                background = glass(lilac, 26)
                pad(size.inset, if (size.shortLandscape) 6 else size.inset)
                put(
                    row().apply {
                        put(pictureMark(Mark.CLOCK, 19), 21, 21)
                        gap(6)
                        put(label("今日剩余", 16, deep, true), WRAP)
                    }
                )
                gap(if (size.shortLandscape) 2 else 5)
                put(label(lengthText(reading.dailyLeft), if (size.compact) 29 else 38, ink, true).numerals())
                gap(if (size.shortLandscape) 3 else 6)
                val extra = reading.book.todayExtraMinutes
                val limit =
                    if (extra > 0) "今日上限 " + reading.dailyLimitMinutes + " 分钟 · 已加 " + extra + " 分钟"
                    else "每日上限 " + rules.daily + " 分钟"
                put(label(limit, size.detailSize, muted))
                gap(if (size.shortLandscape) 3 else 6)
                put(
                    BalanceBar(this@parentPage).apply {
                        update(reading.dailyLeft.toFloat() / (reading.dailyLimitMinutes * MINUTE))
                    },
                    FILL,
                    6,
                )
                gap(if (size.shortLandscape) 3 else 5)
                val detail =
                    when (reading.gate) {
                        Gate.PAUSED -> "本段已暂停 · " + clockText(reading.segment)
                        Gate.REST -> "正在休息"
                        else -> "已获得 " + reading.book.awards + " 次答题奖励"
                    }
                put(label(detail, 13, muted))
            }
        val temporary =
            panel(white, 26, size.inset).apply {
                put(label("本段临时加时", size.sectionSize, ink, true).heading())
                gap(5)
                val explanation =
                    if (size.shortLandscape) "今日余额不足时自动补足。"
                    else "可单独批准一次观看，今日余额不足时自动补足。"
                put(label(explanation, size.detailSize, muted))
                gap(8)
                put(
                    smallButton("选择时长", lilac, Mark.CLOCK) {
                        parent { creditDialog(reading, TimeCredit.SESSION) }
                    },
                    WRAP,
                )
            }
        putGuardianCards(balance, temporary, 218, stackOnTallPortrait = false)
        sheet.gap(size.gutter)
    }
    val rows =
        guardianPages
            .filter { it.screen != Screen.PARENT }
            .map { item ->
                val value =
                    when (item.screen) {
                        Screen.APPS -> "已允许 " + count + " 个应用"
                        Screen.TIME -> rules.session.toString() + " 分 · 休息 " + rules.rest + " 分"
                        Screen.QUIZ_RULES ->
                            if (rules.quiz.enabled)
                                "答对 " + rules.quiz.target + " / " + rules.quiz.count + " 道达标"
                            else "已关闭"
                        Screen.SYSTEM -> if (isDefaultHome()) "已设默认" else "未设默认"
                        else -> ""
                    }
                settingRow(item.title, value, item.mark) { navigate(item.screen) }
            }
    if (size.landscape && size.fitsColumns(260)) {
        val middle = (rows.size + 1) / 2
        sheet.putAlignedCards(
            settingsGroup(*rows.take(middle).toTypedArray()),
            settingsGroup(*rows.drop(middle).toTypedArray()),
            size.gutter,
        )
    } else {
        sheet.put(settingsGroup(*rows.toTypedArray(), heading = if (start) null else "设置项目"))
    }
}

private fun creditExplanation(kind: TimeCredit) =
    when (kind) {
        TimeCredit.DAY -> "增加今天的总额度，单次时长和休息安排沿用原设置。"
        TimeCredit.SESSION -> "延长当前一段。若正在休息或时段已关闭，则另开一段；今日余额不足时自动补足。打开应用才计时，本段最晚到今天午夜。"
        TimeCredit.REST -> "正在休息时立即延长，否则加到今天的下一次休息。"
    }

internal fun HomeActivity.addTodayPage() {
    val shown = reading
    val card =
        panel(white, 31, 24).apply {
            put(label("增加时间", 34, ink, true).heading())
            gap(6)
            put(label("选择一项，输入要增加的分钟数。保存后自动锁定。", 14, muted))
            gap(15)
            put(
                settingsGroup(
                    *TimeCredit.entries
                        .map { kind ->
                            val detail =
                                when (kind) {
                                    TimeCredit.DAY -> "今天还可用 " + lengthText(shown.dailyLeft)
                                    TimeCredit.SESSION ->
                                        when (shown.gate) {
                                            Gate.READY,
                                            Gate.PAUSED,
                                            Gate.RUNNING -> "本段还可用 " + lengthText(shown.segment)
                                            else -> "家长可以开启一段临时观看时间"
                                        }
                                    TimeCredit.REST ->
                                        if (shown.book.restUntil > shown.at)
                                            "本次还需休息 " + lengthText(shown.book.restUntil - shown.at)
                                        else
                                            "下次休息 " +
                                                (shown.book.rules.rest.toLong() +
                                                    shown.book.nextRestExtraMinutes) +
                                                " 分钟"
                                }
                            settingRow(kind.title, detail, when (kind) {
                                TimeCredit.DAY -> Mark.CALENDAR
                                TimeCredit.SESSION -> Mark.TIMER
                                TimeCredit.REST -> Mark.CUP
                            }, min = 60) {
                                parent { creditDialog(shown, kind) }
                            }
                        }
                        .toTypedArray()
                )
            )
        }
    sheet.put(centeredBox(card, minOf(contentDp, 520)))
}

private fun HomeActivity.creditDialog(shown: Reading, kind: TimeCredit) {
    val amount = EditText(this).apply {
        hint = "输入 1 至 $MAX_CREDIT_MINUTES"
        contentDescription = "自定义分钟数"
    }
    val content = col().apply {
        put(label(creditExplanation(kind), 16, muted))
        gap(10)
        put(glassNumberField(amount, "分钟"))
        gap(8)
        put(numberPresets(listOf(5, 15, 30), "分钟", amount))
    }
    glassDialog(kind.title, content, listOf(GlassAction("取消"), GlassAction("保存加时", true) { popup ->
        parent {
            val minutes = amount.text.toString().toIntOrNull()
            if (minutes == null || minutes !in 1..MAX_CREDIT_MINUTES)
                amount.error = "每次可增加 1 至 $MAX_CREDIT_MINUTES 分钟"
            else {
                popup.dismiss()
                grantTime(shown, kind, minutes)
            }
        }
    }))
}
