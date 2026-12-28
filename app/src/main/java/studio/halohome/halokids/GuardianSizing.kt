
package studio.halohome.halokids

import android.text.Layout
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import kotlin.math.ceil
import kotlin.math.roundToInt

internal data class GuardianSizing(
    val width: Int,
    val height: Int,
    val landscape: Boolean,
    val topNavigation: Boolean,
    val fontScale: Float,
) {
    private val scale = fontScale.coerceAtLeast(1f)
    val available = (height - if (topNavigation) 196 else 88).coerceAtLeast(0)
    private val comfortableHeight = when {
        landscape -> 565
        topNavigation -> 725
        else -> 620
    }
    val compact = available < comfortableHeight * scale
    val shortLandscape = landscape && available < 365 * scale
    val tallPortrait = !landscape && available >= 640 * scale && height > width * 1.25f
    val gutter = if (shortLandscape) 8 else if (compact) 10 else 15
    val inset = if (shortLandscape) 10 else if (compact) 12 else 16
    val rowHeight = if (compact) 48 else 52
    val titleSize = if (shortLandscape) 24 else if (compact) 27 else 33
    val sectionSize = if (compact) 16 else 18
    val detailSize = if (compact) 13 else 14

    fun fitsColumns(columnWidth: Int) =
        width >= (2 * columnWidth * scale + gutter).roundToInt()
}

/** Measure both labels using their real font and the actual column width. */
@android.annotation.SuppressLint("ViewConstructor") // Holds two prebuilt labels. Never inflated from XML.
internal class SettingLabels(
    private val title: TextView,
    private val value: TextView,
    private val inlineGap: Int,
) : ViewGroup(title.context) {
    private var inline = true
    private var baseline = 0
    private val secondaryGap = title.context.dp(3)

    init {
        addView(title)
        addView(value)
    }

    override fun generateDefaultLayoutParams() = LayoutParams(WRAP, WRAP)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val valueWidth = ceil(Layout.getDesiredWidth(value.text, value.paint)).toInt() + 1
        val titleWidth = ceil(Layout.getDesiredWidth(title.text, title.paint)).toInt() + 1
        val natural = titleWidth + inlineGap + valueWidth
        val width =
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) natural
            else MeasureSpec.getSize(widthMeasureSpec)
        inline = natural <= width
        val wrap = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val captionSpace = if (inline) width - valueWidth - inlineGap else width
        val statusSpace = if (inline) valueWidth else width
        title.measure(MeasureSpec.makeMeasureSpec(captionSpace, MeasureSpec.EXACTLY), wrap)
        value.measure(MeasureSpec.makeMeasureSpec(statusSpace, MeasureSpec.EXACTLY), wrap)
        baseline = maxOf(title.baseline, value.baseline)
        val height =
            if (inline)
                baseline + maxOf(title.measuredHeight - title.baseline, value.measuredHeight - value.baseline)
            else title.measuredHeight + secondaryGap + value.measuredHeight
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        fun position(view: TextView, x: Int, y: Int) {
            view.layout(x, y, x + view.measuredWidth, y + view.measuredHeight)
        }
        if (inline) {
            position(title, if (rtl) width - title.measuredWidth else 0, baseline - title.baseline)
            position(value, if (rtl) 0 else width - value.measuredWidth, baseline - value.baseline)
        } else {
            position(title, 0, 0)
            position(value, 0, title.measuredHeight + secondaryGap)
        }
    }
}
