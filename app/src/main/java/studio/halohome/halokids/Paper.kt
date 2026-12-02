package studio.halohome.halokids

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.os.Build
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

internal const val FILL = -1
internal const val WRAP = -2
internal val ink = 0xff232443.toInt()
internal val muted = 0xff4c526e.toInt()
internal val paper = 0xfff2f0ff.toInt()
internal val white = 0xffffffff.toInt()
internal val line = 0x28666999.toInt()
internal val sky = 0xffe6f5ff.toInt()
internal val apricot = 0xfff5c468.toInt()
internal val mint = 0xffe9f6f0.toInt()
internal val deep = 0xff3c319e.toInt()
internal val purple = 0xff4c3dbc.toInt()
internal val challengeBlue = 0xff3b5abf.toInt()
internal val lilac = 0xffeee7ff.toInt()
internal val peach = 0xfffff1d4.toInt()
internal val green = 0xff286951.toInt()
internal val quietInk = 0xff77728a.toInt()
internal val warningInk = 0xff9a3d49.toInt()
internal val warningFill = 0xfffceff0.toInt()

internal fun Context.dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()

internal fun View.pad(x: Int, y: Int = x) =
    setPadding(context.dp(x), context.dp(y), context.dp(x), context.dp(y))

internal fun Context.shape(color: Int, radius: Int = 18, border: Int = 0) =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (border != 0) setStroke(dp(1), border)
    }

internal fun Context.tapShape(color: Int, radius: Int = 16, border: Int = 0): Drawable {
    val base =
        StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(color, radius, deep))
            val fill = if (color == Color.TRANSPARENT) shape(color, radius, border)
                else glass(color, radius)
            addState(intArrayOf(), fill)
        }
    return RippleDrawable(
        ColorStateList.valueOf(0x285145b1),
        base,
        shape(android.graphics.Color.WHITE, radius),
    )
}

internal fun Context.col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun Context.row() =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

internal fun LinearLayout.put(v: View, w: Int = FILL, h: Int = WRAP, weight: Float = 0f) {
    fun px(n: Int) = if (n < 0) n else context.dp(n)
    addView(v, LinearLayout.LayoutParams(px(w), px(h), weight))
}

internal fun LinearLayout.gap(n: Int) {
    val vertical = orientation == LinearLayout.VERTICAL
    put(Space(context), if (vertical) 1 else n, if (vertical) n else 1)
}

internal enum class ParentText(val sp: Int) {
    TITLE(27),
    SECTION(18),
    ROW(16),
    DETAIL(14),
    NOTE(12),
}

internal fun Context.parentText(value: String, role: ParentText) =
    label(value, role.sp, if (role == ParentText.DETAIL || role == ParentText.NOTE) muted else ink)
        .apply {
            typeface =
                when (role) {
                    ParentText.TITLE,
                    ParentText.SECTION -> uiTypeface(670)
                    ParentText.ROW -> uiTypeface(580)
                    else -> uiTypeface()
                }
        }

internal fun Context.label(
    value: String,
    sp: Int,
    color: Int = ink,
    bold: Boolean = false,
): TextView =
    TextView(this).apply {
        text = value
        textSize = sp.toFloat()
        setTextColor(color)
        typeface = uiTypeface(if (bold) 680 else 400)
        textLocale = java.util.Locale.SIMPLIFIED_CHINESE
        includeFontPadding = false
        setLineSpacing(dp(2).toFloat(), 1f)
        if (Build.VERSION.SDK_INT >= 28) isFallbackLineSpacing = true
    }

internal fun TextView.heading() = apply {
    if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
}

internal fun Context.button(
    caption: String,
    fill: Int = purple,
    icon: Mark? = null,
    click: () -> Unit,
): Button =
    Button(this).apply {
        text = caption
        isAllCaps = false
        textSize = 16f
        setTextColor(if (fill in setOf(deep, ink, purple, challengeBlue)) white else ink)
        typeface = uiTypeface(650)
        stateListAnimator = null
        backgroundTintList = null
        background = tapShape(fill, 16, if (fill == white || fill == paper) line else 0)
        minHeight = dp(56)
        minimumHeight = dp(56)
        minWidth = dp(56)
        minimumWidth = dp(56)
        pad(14, 10)
        if (icon != null) {
            val mark = Glyph(this@button, icon, currentTextColor, 23)
            setCompoundDrawablesRelative(mark, null, null, null)
            compoundDrawablePadding = dp(7)
        }
        setOnClickListener { click() }
    }

internal fun Context.panel(fill: Int = white, radius: Int = 24, padding: Int = 22) =
    col().apply {
        background = glass(fill, radius)
        pad(padding)
        clipToOutline = true
    }

internal enum class Mark {
    SUN,
    LOCK,
    CLOCK,
    BOOK,
    STORY,
    PLAY,
    ARROW,
    CHECK,
    LEAF,
    HOME,
    CHEVRON,
    BACK,
    PLUS,
    SPARK,
    PAUSE,
    SPEAKER,
    INFO,
    GRID,
    SHIELD,
    PHOTO,
    CALENDAR,
    CUP,
    TIMER,
    ACCESS,
    ACTIVITY,
    LAYERS,
    BELL,
    EYE,
    HEART,
    X,
    FOLDER,
    MAIL,
    SUNRISE,
    SUNSET,
    TARGET,
    BABY,
    LIST,
    TURN,
}

internal class Glyph(context: Context, private val mark: Mark, private val tint: Int, size: Int) :
    Drawable() {
    private val px = context.dp(size)

    init {
        setBounds(0, 0, px, px)
    }

    private val drawable = context.getDrawable(mark.drawableId)!!.mutate().apply {
        setTint(tint)
    }

    override fun draw(canvas: Canvas) {
        drawable.bounds = bounds
        drawable.draw(canvas)
    }

    override fun getIntrinsicWidth() = px
    override fun getIntrinsicHeight() = px

    override fun setAlpha(alpha: Int) {
        drawable.alpha = alpha
    }

    override fun setColorFilter(filter: ColorFilter?) {
        drawable.colorFilter = filter
    }

    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal fun Context.symbol(mark: Mark, size: Int) =
    ImageView(this).apply {
        setImageDrawable(Glyph(context, mark, ink, size))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
