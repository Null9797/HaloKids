package studio.halohome.halokids

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

internal fun shade(hex: String): Int = android.graphics.Color.parseColor("#" + hex)

internal fun Context.pageSurface() = GlassLight(this)

internal fun Context.star(sleeping: Boolean = false) =
    ImageView(this).apply {
        setImageResource(if (sleeping) R.drawable.design_sleep else R.drawable.design_star)
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

internal fun TextView.centerText() = apply { gravity = Gravity.CENTER }

internal fun TextView.numerals() = apply {
    typeface = context.uiTypeface(710)
    letterSpacing = -.05f
    fontFeatureSettings = "tnum"
}

internal fun Context.pictureMark(mark: Mark, size: Int, tone: Int = deep) =
    ImageView(this).apply {
        setImageDrawable(Glyph(this@pictureMark, mark, tone, size))
        scaleType = ImageView.ScaleType.CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

internal fun Context.iconChip(
    mark: Mark,
    color: Int = lilac,
    radius: Int = 12,
    size: Int = 20,
    tone: Int = deep,
) = pictureMark(mark, size, tone).apply { background = shape(color, radius) }

internal fun LinearLayout.rule(inset: Int = 0) {
    val divider =
        View(context).apply {
            setBackgroundColor(line)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    addView(
        divider,
        LinearLayout.LayoutParams(FILL, context.dp(1)).apply {
            marginStart = context.dp(inset)
            marginEnd = context.dp(inset)
        },
    )
}

internal fun Context.centeredBox(view: View, width: Int) =
    FrameLayout(this).apply {
        addView(
            view,
            FrameLayout.LayoutParams(dp(width), WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL),
        )
    }

internal class BalanceBar(context: Context) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val track = 0x389289be
    private var fill: android.graphics.LinearGradient? = null
    private var ratio = 0f

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun update(value: Float) {
        val next = value.coerceIn(0f, 1f)
        if (ratio == next) return
        ratio = next
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        fill = if (w > 0) android.graphics.LinearGradient(0f, 0f, w.toFloat(), 0f, shade("8A77E9"), shade("5D60D7"), android.graphics.Shader.TileMode.CLAMP) else null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val height = height.toFloat()
        val radius = height / 2
        brush.color = track
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height, radius, radius, brush)
        if (ratio > 0f) {
            brush.shader = fill
            brush.color = white
            canvas.drawRoundRect(0f, 0f, width * ratio, height, radius, radius, brush)
            brush.shader = null
        }
    }
}

internal fun Context.designSwitch(checked: Boolean, name: String, onChange: (Boolean) -> Unit) =
    android.widget.Switch(this).apply {
        contentDescription = name
        isChecked = checked
        minHeight = dp(52)
        splitTrack = false
        trackTintList =
            ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(shade("6854CE"), shade("BDB8D4")),
            )
        thumbTintList = ColorStateList.valueOf(white)
        setOnCheckedChangeListener { _, selected -> onChange(selected) }
    }

/** Parent controls use a denser density while child actions retain their larger targets. */
internal fun Context.smallButton(
    caption: String,
    fill: Int = purple,
    mark: Mark? = null,
    click: () -> Unit,
) =
    button(caption, fill, mark, click).apply {
        textSize = 15f
        minHeight = dp(45)
        minimumHeight = dp(45)
        pad(11, 5)
    }

internal val Mark.tintChip: Int
    get() = when (this) {
        Mark.HOME, Mark.CUP, Mark.LEAF, Mark.EYE -> mint
        Mark.STORY, Mark.SUN, Mark.SUNRISE, Mark.TARGET, Mark.SPARK, Mark.BELL, Mark.HEART -> peach
        Mark.CALENDAR, Mark.ACTIVITY, Mark.LIST, Mark.TURN, Mark.GRID -> sky
        Mark.SPEAKER, Mark.BABY -> shade("F7DFF0")
        else -> lilac
    }


internal fun Context.toolbarAction(
    caption: String,
    fill: Int = white,
    mark: Mark? = null,
    click: () -> Unit,
) = centeredAction(caption, fill, mark, 15, 46, 16, click)

internal fun Context.featureAction(caption: String, fill: Int, mark: Mark, size: Int, click: () -> Unit) =
    centeredAction(caption, fill, mark, size, if (size < 18) 52 else 60, 21, click)

private fun Context.centeredAction(
    caption: String,
    fill: Int,
    mark: Mark?,
    size: Int,
    height: Int,
    radius: Int,
    click: () -> Unit,
) =
    row().apply {
        gravity = Gravity.CENTER
        isBaselineAligned = false
        background = tapShape(fill, radius, if (fill == white) line else 0)
        minimumHeight = dp(height)
        val large = height >= 52
        val tone = if (fill in setOf(purple, deep, ink, challengeBlue)) white else ink
        pad(12, if (large) 8 else 6)
        if (mark != null) {
            val icon = if (large) 22 else 19
            put(pictureMark(mark, icon, tone), icon, icon)
            gap(7)
        }
        put(label(caption, size, tone, true).centerText().apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, WRAP)
        isFocusable = true
        contentDescription = caption
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: android.view.accessibility.AccessibilityNodeInfo,
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Button::class.java.name
            }
        }
        setOnClickListener { click() }
    }
