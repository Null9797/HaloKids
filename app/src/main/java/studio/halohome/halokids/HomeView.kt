
package studio.halohome.halokids

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import studio.halohome.halokids.core.Gate
import studio.halohome.halokids.core.Group
import studio.halohome.halokids.core.MINUTE
import studio.halohome.halokids.core.Reading
import studio.halohome.halokids.core.minuteProgress

internal fun homeGreeting(hour: Int) = when (hour) {
    in 5..10 -> "上午好"
    in 11..17 -> "中午好"
    else -> "晚上好"
}

private val homeDate = DateTimeFormatter.ofPattern("M月d日 · EEEE", Locale.SIMPLIFIED_CHINESE)

internal fun HomeActivity.homePage() {
    val landscape = splitHome
    val short = viewportDp < 535
    val laneGap = if (landscape) (contentDp * .022f).roundToInt().coerceIn(16, 27) else 0
    val timeWidth = if (landscape) (contentDp * .297f).roundToInt().coerceIn(198, 370) else contentDp
    val salute = label("", if (landscape) 39 else if (short) 35 else 49, ink, true)
        .heading().apply { letterSpacing = -.055f }
    val date = label("", if (landscape) 14 else if (short) 13 else 16, muted, true)
    val hero = timeWidget(timeWidth, landscape)
    val shelf = createShelf(if (landscape) contentDp - timeWidth - laneGap else contentDp)
    val condensed = if (landscape) timeWidget(timeWidth, true, condensed = true) else null
    val compactSalute = if (landscape) label("", 27, ink, true).heading() else null
    val compactDate = if (landscape) label("", 12, muted, true) else null

    if (condensed != null && compactSalute != null && compactDate != null) {
        val normal = col().apply {
            setPadding(0, dp(4), 0, 0)
            put(salute)
            gap(4)
            put(date)
            homeStatus(this, spacing = 5)
            gap(12)
            put(hero.view, FILL, 0, 1f)
        }
        val header = col().apply {
            put(compactSalute)
            put(compactDate)
            gap(6)
        }
        val compact = col().apply {
            put(header)
            put(condensed.view, FILL, 0, 1f)
        }
        sheet.put(row().apply {
            gravity = Gravity.TOP
            put(FittedTimeRail(normal, compact, header, condensed.view), timeWidth, FILL)
            gap(laneGap)
            put(shelf, 0, FILL, 1f)
        }, FILL, 0, 1f)
    } else {
        if (contentDp < 400 || resources.configuration.fontScale > 1.4f) {
            sheet.put(salute)
            sheet.gap(4)
            sheet.put(date)
        } else sheet.put(row().apply {
            gravity = Gravity.BOTTOM
            put(salute, 0, WRAP, 1f)
            put(date, WRAP)
        })
        sheet.gap(if (short) 7 else 12)
        sheet.put(hero.view)
        homeStatus()
        sheet.gap(if (short) 10 else 19)
        sheet.put(shelf, FILL, 0, 1f)
    }
    dynamic = { state ->
        val greeting = homeGreeting(state.local.hour)
        val dateText = state.local.format(homeDate)
        salute.showText(greeting)
        date.showText(dateText)
        hero.refresh(state)
        compactSalute?.showText(greeting)
        compactDate?.showText(dateText)
        condensed?.refresh?.invoke(state)
    }
    dynamic?.invoke(reading)
}

/** Choose the fixed rail using the height after the toolbar and system bars are laid out. */
@android.annotation.SuppressLint("ViewConstructor")
private class FittedTimeRail(
    private val normal: View,
    private val compact: View,
    private val compactHeader: View,
    private val compactCard: View,
) : FrameLayout(normal.context) {
    init {
        addView(normal, LayoutParams(FILL, FILL))
        addView(compact, LayoutParams(FILL, FILL))
        compact.visibility = View.GONE
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY)
        val natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        fun heightOf(view: View): Int {
            view.measure(width, natural)
            return view.measuredHeight
        }
        val limit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED)
            Int.MAX_VALUE else MeasureSpec.getSize(heightMeasureSpec)
        val useCompact = heightOf(normal) > limit
        normal.visibility = if (useCompact) View.GONE else View.VISIBLE
        compact.visibility = if (useCompact) View.VISIBLE else View.GONE
        if (useCompact) {
            val showHeader = heightOf(compactHeader) + heightOf(compactCard) <= limit
            compactHeader.visibility = if (showHeader) View.VISIBLE else View.GONE
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

private fun TextView.showText(value: String) {
    if (text.toString() != value) text = value
}

private class TimeWidget(val view: View, val refresh: (Reading) -> Unit)

private fun HomeActivity.timeWidget(
    width: Int,
    landscape: Boolean,
    condensed: Boolean = false,
): TimeWidget {
    val short = viewportDp < 535
    val fontScale = resources.configuration.fontScale
    val split = !landscape && width >= 354 && fontScale < 1.5f
    val compact = condensed || width < 265 || !landscape && short
    val inset = when {
        condensed -> 12
        landscape -> (width * .068f).roundToInt().coerceIn(15, 25)
        compact -> 14
        else -> 21
    }
    val title = label("", if (compact) 14 else 16, deep, true)
    val clockSize = when {
        condensed -> 39
        landscape -> if (compact) 49 else 57
        compact -> 44
        else -> 52
    }
    val totalSize = when {
        condensed -> 27
        landscape -> if (compact) 30 else 34
        compact -> 27
        split -> 39
        else -> 32
    }
    val clock = label("", clockSize, shade("302557")).numerals().apply {
        if (landscape) fitLandscapeNumber(clockSize, 20)
    }
    val caption = label("", if (compact) 13 else 15, muted)
    val total = label("", totalSize, ink, true).numerals().apply {
        maxLines = 1
        if (landscape) fitLandscapeNumber(totalSize, 16)
    }
    val bar = BalanceBar(this)
    val session = col().apply {
        put(row().apply {
            put(pictureMark(Mark.CLOCK, 17), 19, 19)
            gap(7)
            put(title, WRAP)
        })
        gap(if (compact) 4 else 6)
        put(clock)
        if (!landscape) {
            gap(if (split || compact) 3 else 6)
            put(caption)
        }
    }
    val dailyInset = if (condensed) 9 else if (compact) 11 else 14
    val inlineTotal = landscape && width - 2 * (inset + dailyInset) >= 176 * fontScale
    val today = (if (landscape) panel(white, 18, dailyInset) else col()).apply {
        val heading = row().apply {
            put(pictureMark(Mark.CALENDAR, 16, muted), 18, 18)
            gap(6)
            put(label("今日剩余", 14, muted, true), WRAP)
        }
        if (inlineTotal) {
            total.gravity = Gravity.END or Gravity.CENTER_VERTICAL
            put(row().apply {
                isBaselineAligned = false
                put(heading, WRAP)
                gap(7)
                put(total, 0, WRAP, 1f)
            })
        } else {
            put(heading)
            gap(if (compact) 3 else 6)
            put(total)
        }
        gap(if (compact) 5 else 9)
        put(bar, FILL, if (landscape) 5 else 6)
    }
    val card = panel(lilac, 29, inset).apply {
        if (landscape) {
            val artShare = if (condensed) .29f else .40f
            val artSize = (width * artShare / fontScale.coerceAtLeast(1f)).roundToInt()
                .coerceIn(39, if (condensed) 88 else 126)
            pad(inset, if (condensed) 10 else 18)
            put(col().apply {
                // Only the upper section grows. The daily panel stays at the bottom of the card.
                gravity = Gravity.CENTER_VERTICAL
                put(row().apply {
                    isBaselineAligned = false
                    put(session, 0, WRAP, 1f)
                    gap(if (condensed) 6 else 10)
                    put(star(), artSize, artSize)
                })
                gap(if (condensed) 3 else 7)
                put(caption)
            }, FILL, 0, 1f)
            gap(if (condensed) 8 else 12)
            put(today)
        } else if (split) {
            val decoratedSession = FrameLayout(context).apply {
                addView(session, FrameLayout.LayoutParams(FILL, WRAP))
                if (width >= 474 && fontScale < 1.38f) {
                    val size = dp(minOf(90, width / 7))
                    addView(star().apply { rotation = -8f },
                        FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END))
                }
            }
            put(row().apply {
                put(decoratedSession, 0, WRAP, 1.25f)
                gap(if (compact) 11 else 19)
                put(View(this@timeWidget).apply { setBackgroundColor(line) }, 1, if (compact) 64 else 91)
                gap(if (compact) 11 else 19)
                put(today, 0, WRAP, .9f)
            })
        } else {
            put(session)
            gap(if (compact) 10 else 17)
            rule()
            gap(if (compact) 9 else 13)
            put(today)
        }
    }
    return TimeWidget(card) { state ->
        val running = state.gate == Gate.RUNNING
        title.showText(if (running) "本段剩余" else "本段可用")
        val segment = state.segment
        val available = lengthText(segment)
        if (landscape) clock.showDuration(available, .46f)
        else clock.showText(clockText(segment))
        val description = "本段还可用 " + available
        if (clock.contentDescription != description) clock.contentDescription = description
        caption.showText(when {
            state.gate == Gate.PAUSED -> "计时已暂停，打开应用就继续。"
            running -> "正在使用这段时间。"
            state.book.reserve > 0 -> "加时已备好，打开应用就开始。"
            else -> "打开允许的应用开始计时。"
        })
        val daily = if (state.dailyLeft >= MINUTE) (state.dailyLeft / MINUTE).toString() + " 分钟" else lengthText(state.dailyLeft)
        total.showDuration(daily, if (landscape) .6f else .55f)
        val dailyDescription = "今日剩余 " + lengthText(state.dailyLeft)
        if (total.contentDescription != dailyDescription) total.contentDescription = dailyDescription
        bar.update(minuteProgress(state.dailyLeft, state.dailyLimitMinutes))
    }
}

private fun TextView.showDuration(value: String, unitScale: Float) {
    if (text.toString() == value) return
    text = SpannableString(value).apply {
        val unit = value.indexOfFirst { !it.isDigit() }
        if (unit >= 0) setSpan(RelativeSizeSpan(unitScale), unit, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

private fun TextView.fitLandscapeNumber(maximum: Int, minimum: Int) {
    maxLines = 1
    setAutoSizeTextTypeUniformWithConfiguration(minimum, maximum, 1, TypedValue.COMPLEX_UNIT_SP)
}

private fun HomeActivity.createShelf(width: Int): LinearLayout {
    val landscape = splitHome
    val short = viewportDp < 535
    val scale = resources.configuration.fontScale.coerceAtLeast(1f)
    val inset = if (width < 365) 12 else if (short) 18 else 23
    val inside = (width - 2 * inset).coerceAtLeast(130)
    val columns = if (landscape) (inside / (98 * scale)).toInt().coerceIn(2, 6)
        else (inside / (103 * scale)).toInt().coerceIn(2, 4)
    val side = (inside / columns - 18).coerceIn(49, if (short) 71 else if (landscape) 84 else 89)
    val shelf = panel(white, 30, inset)
    val counter = label("", 14, muted)
    shelf.put(row().apply {
        put(label("应用小屋", if (short) 27 else 34, ink, true).heading(), 0, WRAP, 1f)
        gap(6)
        put(counter, WRAP)
    })
    shelf.gap(if (short) 12 else 16)
    val tabs = linkedMapOf<Group, View>()
    shelf.put(row().apply {
        background = glass(lilac, 20)
        pad(4)
        for (category in Group.entries) {
            val glyphSize = if (inside >= 350) 20 else 16
            val tone = when (category) {
                Group.LEARN -> deep
                Group.STORY -> shade("774621")
                Group.PLAY -> shade("20584E")
            }
            val fill = when (category) {
                Group.LEARN -> white
                Group.STORY -> peach
                Group.PLAY -> mint
            }
            val icon = pictureMark(category.mark, glyphSize, tone)
            val title = label(category.title, if (inside >= 350) 16 else 13, muted, true).apply {
                isDuplicateParentStateEnabled = true
                setTextColor(ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
                    intArrayOf(tone, muted),
                ))
            }
            val view = row().apply {
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_pressed), glass(lilac, 15))
                    addState(intArrayOf(android.R.attr.state_focused), shape(lilac, 15, purple))
                    addState(intArrayOf(android.R.attr.state_selected), glass(fill, 15))
                    addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
                }
                isFocusable = true
                put(icon, glyphSize + 2, glyphSize + 2)
                gap(if (inside >= 350) 6 else 3)
                put(title, WRAP)
                contentDescription = category.title
                setOnClickListener {
                    if (group != category) {
                        group = category
                        refreshShelf?.invoke()
                    }
                }
            }
            if (category != Group.LEARN) gap(4)
            put(view, 0, WRAP, 1f)
            tabs[category] = view
        }
    })
    shelf.gap(if (short) 12 else 19)

    val cells = KidsGrid(this, side)
    val grid = GridView(this).apply {
        numColumns = columns
        stretchMode = GridView.STRETCH_COLUMN_WIDTH
        horizontalSpacing = dp(if (inside > 430) 10 else 6)
        verticalSpacing = dp(if (short) 16 else if (landscape) 24 else 26)
        selector = tapShape(Color.TRANSPARENT, 17)
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, dp(4), 0, dp(9))
        clipToPadding = false
        isVerticalScrollBarEnabled = false
        adapter = cells
    }
    val overlay = FrameLayout(this)
    val empty = mutableMapOf<Group, View>()
    val loadingView by lazy { label("正在读取应用…", 16, muted).centerText() }
    val errorView by lazy {
        col().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            put(label("应用小屋暂时无法打开。", 18).centerText())
            gap(10)
            put(button("再试一次", white) { retryScan() }, WRAP)
        }
    }
    var visibleMessage: View? = null
    shelfGrid = grid
    shelf.put(FrameLayout(this).apply {
        addView(grid, FrameLayout.LayoutParams(FILL, FILL))
        addView(overlay, FrameLayout.LayoutParams(FILL, WRAP, Gravity.TOP))
    }, FILL, 0, 1f)

    var drawn: Group? = null
    var loading = false
    var failed = false
    refreshShelf = refresh@{
        val allowed = apps.filter { catalog.group(it) == group }
        val sameGroup = drawn == group
        if (sameGroup && cells.items == allowed && loading == scanning && failed == scanFailed) return@refresh
        val position = if (sameGroup) grid.firstVisiblePosition else 0
        drawn = group
        loading = scanning
        failed = scanFailed
        for ((category, tab) in tabs) tab.isSelected = group == category
        counter.showText(getString(R.string.shelf_count, allowed.size))
        if (cells.items != allowed) {
            cells.replace(allowed)
            if (allowed.isNotEmpty()) grid.setSelection(position.coerceIn(0, allowed.lastIndex))
        }
        val next = when {
            loading -> loadingView
            failed && allowed.isEmpty() -> errorView
            allowed.isEmpty() -> empty.getOrPut(group) { emptyShelf(group) }
            else -> null
        }
        if (next !== visibleMessage) {
            visibleMessage?.visibility = View.GONE
            if (next != null) {
                if (next.parent == null) overlay.addView(next, FrameLayout.LayoutParams(FILL, WRAP, Gravity.TOP))
                next.visibility = View.VISIBLE
            }
            visibleMessage = next
        }
        grid.visibility = if (next == null) View.VISIBLE else View.INVISIBLE
        overlay.visibility = if (next == null) View.GONE else View.VISIBLE
    }
    refreshShelf?.invoke()
    return shelf
}

private val appTileColors by lazy { listOf(lilac, sky, mint, peach, shade("F8E1F1"), shade("E3E9FF")) }

private class KidsGrid(private val host: HomeActivity, private val side: Int) : BaseAdapter() {
    var items: List<AppItem> = emptyList()
        private set
    fun replace(list: List<AppItem>) {
        if (items != list) {
            items = list
            notifyDataSetChanged()
        }
    }

    override fun getCount() = items.size
    override fun getItem(position: Int) = items[position]
    override fun getItemId(position: Int) = items[position].component.hashCode().toLong()
    override fun hasStableIds() = true

    private data class Tile(val outline: FrameLayout, val icon: ImageView, val title: TextView, var tint: Int = 0)

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: host.col().apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            background = host.tapShape(Color.TRANSPARENT, 17)
            isFocusable = true
            val icon = ImageView(host).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val outline = FrameLayout(host).apply {
                clipToOutline = true
                val margin = host.dp(maxOf(2, side / 13))
                addView(icon, FrameLayout.LayoutParams(FILL, FILL).apply { setMargins(margin, margin, margin, margin) })
            }
            put(outline, side, side)
            gap(8)
            val title = host.label("", if (side < 65) 14 else 16, ink, true).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(title, LinearLayout.LayoutParams(FILL, 2 * title.lineHeight + host.dp(4)))
            tag = Tile(outline, icon, title)
        }
        val item = getItem(position)
        val tile = view.tag as Tile
        val tint = appTileColors[(item.component.hashCode() ushr 1) % appTileColors.size]
        if (tile.tint != tint) {
            tile.tint = tint
            tile.outline.background = host.glass(tint, (side * .27f).roundToInt())
        }
        tile.icon.setImageBitmap(item.icon)
        tile.title.showText(item.name)
        view.contentDescription = item.name
        view.tooltipText = item.name
        // The cell handles its own tap so its long-press tooltip cannot swallow GridView clicks.
        view.setOnClickListener { host.launch(item) }
        return view
    }
}

private fun HomeActivity.emptyShelf(category: Group) = col().apply {
    gravity = Gravity.CENTER_HORIZONTAL
    gap(if (splitHome) 34 else 26)
    put(pictureMark(Mark.FOLDER, 52, purple), 73, 67)
    gap(11)
    put(label(category.title + "组暂时是空的", 22, ink, true).centerText())
    gap(7)
    put(label("可以去看看其他分组。", 16, muted).centerText())
    gap(14)
    val target = if (category == Group.LEARN) Group.STORY else Group.LEARN
    put(button("去" + target.title, lilac, target.mark) {
        group = target
        refreshShelf?.invoke()
    }, WRAP)
}
