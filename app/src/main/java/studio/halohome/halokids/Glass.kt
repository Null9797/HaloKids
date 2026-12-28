package studio.halohome.halokids

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build

internal enum class GlassMood(val colors: IntArray) {
    CHILD(intArrayOf(0xffcbebfa.toInt(), 0xffdfefff.toInt(), 0xffa1e6d2.toInt())),
    PARENT(intArrayOf(0xffe6f5ff.toInt(), 0xffc6e9ff.toInt())),
    REST(intArrayOf(0xffbfccff.toInt(), 0xffefe8ff.toInt(), 0xffddd9ff.toInt())),
}

// Keep the native fallback available without loading any full-screen bitmap on startup.
internal class GlassLight : GradientDrawable(Orientation.TL_BR, GlassMood.CHILD.colors) {
    var mood = GlassMood.CHILD
        set(value) {
            if (field != value) {
                field = value
                colors = value.colors
            }
        }
}

internal fun Context.glass(fill: Int = white, radius: Int = 28, strong: Boolean = false) =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        when {
            fill == purple || fill == deep -> intArrayOf(shade("6454D9"), shade("4938B7"), shade("453AB0"))
            fill == challengeBlue -> intArrayOf(shade("4F73D8"), shade("3B5ABF"))
            strong -> intArrayOf(0xf4ffffff.toInt(), 0xeaf7f3ff.toInt(), 0xdef4faff.toInt())
            fill == white || fill == paper -> intArrayOf(0xbaffffff.toInt(), 0x79ffffff, 0x65f9f9ff)
            else -> intArrayOf(withAlpha(fill, 213), withAlpha(mixWhite(fill), 154), 0x75ffffff)
        },
    ).apply {
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1).coerceAtLeast(1), if (fill == purple || fill == challengeBlue) 0xa8f8f3ff.toInt() else 0xe6ffffff.toInt())
    }

private fun withAlpha(color: Int, alpha: Int) = (color and 0xffffff) or (alpha shl 24)

private fun mixWhite(color: Int) = Color.rgb(
    (Color.red(color) * 3 + 255) / 4,
    (Color.green(color) * 3 + 255) / 4,
    (Color.blue(color) * 3 + 255) / 4,
)

internal fun Context.uiTypeface(weight: Int = 400): Typeface =
    if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, weight, false)
    else when {
        weight >= 650 -> Typeface.DEFAULT_BOLD
        weight >= 500 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
        else -> Typeface.DEFAULT
    }
