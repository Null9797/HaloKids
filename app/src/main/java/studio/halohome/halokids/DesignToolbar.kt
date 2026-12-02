package studio.halohome.halokids

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import studio.halohome.halokids.core.Group

internal fun HomeActivity.designToolbar(edge: Int): View {
    val page = screen
    val settingsSurface = page in adminScreens || page == Screen.PIN
    val compact = settingsSurface && guardianSizing.compact
    val short = settingsSurface && guardianSizing.shortLandscape
    val quickTime = vault.onboarded && page == Screen.HOME
    val stackActions =
        quickTime &&
            (contentDp < 295 || contentDp < 425 && resources.configuration.fontScale > 1.35f)
    val canLock = page in adminScreens && page != Screen.ADD_TODAY && vault.onboarded
    val action =
        when (page) {
            Screen.INTRO,
            Screen.ERROR -> null
            Screen.PIN -> if (vault.onboarded) "回到首页" else "返回"
            Screen.QUIZ, Screen.RESULT -> "返回休息"
            Screen.HOME,
            Screen.REST -> "家长设置"
            Screen.PARENT -> if (vault.onboarded) "锁定并回到首页" else "锁定"
            Screen.ADD_TODAY -> "回到首页"
            else -> if (parentWide || parentTabs) "锁定并回到首页" else "返回管理"
        }
    val mark =
        when {
            page == Screen.PIN || page == Screen.ADD_TODAY -> Mark.HOME
            page in setOf(Screen.QUIZ, Screen.RESULT) || action == "返回管理" -> Mark.BACK
            else -> Mark.LOCK
        }
    val actions =
        row().apply {
            isBaselineAligned = false
            if (quickTime) {
                put(
                    toolbarAction("增加时间", lilac, Mark.PLUS) { openGuardian(true) },
                    WRAP,
                )
                gap(8)
            }
            if (action != null) {
                val select: () -> Unit = {
                    when (page) {
                        Screen.HOME,
                        Screen.REST -> openGuardian()
                        Screen.QUIZ,
                        Screen.RESULT -> back()
                        Screen.PIN -> navigate(if (vault.onboarded) Screen.HOME else Screen.INTRO)
                        Screen.PARENT,
                        Screen.ADD_TODAY -> navigate(Screen.HOME)
                        else ->
                            navigate(if (parentWide || parentTabs) Screen.HOME else Screen.PARENT)
                    }
                }
                put(
                    toolbarAction(action, white, mark, select),
                    WRAP,
                )
            }
        }
    return col().apply {
        setPadding(dp(edge), dp(if (compact) 5 else if (viewportDp < 535) 8 else 14), dp(edge), 0)
        val bar = panel(white, 23, if (short) 4 else if (compact) 5 else 8).apply {
            put(row().apply {
                isBaselineAligned = false
                val brandSize = if (resources.configuration.screenWidthDp < 445 || short) 20 else 25
                haloIdentity(brandSize, if (short) 36 else 44)
                if (!stackActions && action != null) {
                    gap(8)
                    put(actions, WRAP)
                }
            })
            if (stackActions) {
                gap(6)
                actions.gravity = Gravity.END
                put(actions)
            }
        }
        put(bar)
        if (canLock) {
            gap(if (short) 4 else 6)
            put(
                parentText("已验证 · 有效期 3 分钟    离开后自动锁定", ParentText.NOTE).apply {
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    setPadding(0, 0, dp(4), dp(2))
                }
            )
        }
    }
}

internal fun LinearLayout.haloIdentity(size: Int = 25, iconSize: Int = 44) {
    put(ImageView(context).apply {
        setImageResource(R.drawable.design_mark)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, iconSize, iconSize)
    gap(if (iconSize < 44) 8 else 10)
    put(context.label("HaloKids", size, ink, true).apply {
        typeface = context.uiTypeface(750)
        letterSpacing = -.045f
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }, 0, WRAP, 1f)
}

internal fun HomeActivity.titleBlock(title: String, sub: String? = null) {
    val inSettings = screen in adminScreens
    val size = guardianSizing
    sheet.put(
        label(title, if (inSettings) size.titleSize else if (wide) 37 else 31, ink, true)
            .heading()
    )
    if (sub != null) {
        sheet.gap(if (inSettings) 4 else 11)
        sheet.put(label(sub, if (inSettings) size.detailSize else 16, muted))
    }
    sheet.gap(if (inSettings) size.gutter else if (wide) 24 else 18)
}

internal fun HomeActivity.putGuardianCards(
    left: View,
    right: View,
    columnWidth: Int,
    stackOnTallPortrait: Boolean = true,
) {
    val size = guardianSizing
    val stack = stackOnTallPortrait && size.tallPortrait
    if (!stack && size.fitsColumns(columnWidth)) sheet.putAlignedCards(left, right, size.gutter)
    else {
        sheet.put(left)
        sheet.gap(size.gutter)
        sheet.put(right)
    }
}

internal fun LinearLayout.putColumns(
    left: View,
    right: View,
    leftWeight: Float,
    gap: Int,
    twoUp: Boolean,
    stackedGap: Int,
) {
    if (twoUp) {
        put(
            context.row().apply {
                gravity = Gravity.TOP
                put(left, 0, WRAP, leftWeight)
                gap(gap)
                put(right, 0, WRAP, 1f - leftWeight)
            }
        )
    } else {
        put(left)
        gap(stackedGap)
        put(right)
    }
}

internal fun LinearLayout.putAlignedCards(left: View, right: View, separation: Int) {
    put(AlignedGlassRow(context).apply {
        put(left, 0, WRAP, 1f)
        gap(separation)
        put(right, 0, WRAP, 1f)
    })
}

/** Let both cards determine their natural height, then align the lower edge to the taller one. */
private class AlignedGlassRow(context: Context) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        gravity = Gravity.TOP
        isBaselineAligned = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val height = (measuredHeight - paddingTop - paddingBottom).coerceAtLeast(0)
        for (i in intArrayOf(0, childCount - 1)) {
            val child = getChildAt(i) ?: continue
            if (child.measuredHeight < height) {
                child.measure(
                    MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
                )
            }
        }
    }
}

internal fun HomeActivity.homeStatus(view: LinearLayout = sheet, spacing: Int = 7) {
    if (isDefaultHome()) return
    view.gap(spacing)
    view.put(
        row().apply {
            put(pictureMark(Mark.INFO, 15, homeSecondary), 18, 18)
            gap(7)
            put(label("当前未设为默认桌面", 14, homeSecondary), WRAP)
        }
    )
}

internal val HomeActivity.homeSecondary
    get() = muted

internal val Group.mark
    get() =
        when (this) {
            Group.LEARN -> Mark.BOOK
            Group.STORY -> Mark.STORY
            Group.PLAY -> Mark.PLAY
        }
