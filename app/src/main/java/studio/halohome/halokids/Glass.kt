
package studio.halohome.halokids

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.LruCache
import kotlin.math.roundToInt

internal enum class GlassMood { CHILD, PARENT, REST }

private object GlassImages {
    private val images = object : LruCache<Int, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap) = value.allocationByteCount
    }

    @Synchronized
    fun get(context: Context, id: Int): Bitmap =
        images[id] ?: BitmapFactory.decodeResource(
            context.resources, id, BitmapFactory.Options().apply { inSampleSize = 2 },
        ).also { images.put(id, it) }

    fun warm(context: Context) {
        val id = if (context.resources.configuration.screenWidthDp >
            context.resources.configuration.screenHeightDp
        ) R.drawable.glass_light_land else R.drawable.glass_light_port
        get(context, id)
    }
}

internal fun warmGlassImages(context: Context) = GlassImages.warm(context)

internal class GlassLight(private val context: Context) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val source = Rect()
    private var frame: Bitmap? = null
    private var parentFilter: ColorFilter? = null
    private var restFilter: ColorFilter? = null

    var mood = GlassMood.CHILD
        set(value) {
            if (field == value) return
            field = value
            paint.colorFilter = when (value) {
                GlassMood.CHILD -> null
                GlassMood.PARENT -> parentFilter ?: filter(.85f, 0f, 0f, 0f).also { parentFilter = it }
                GlassMood.REST -> restFilter ?: filter(.89f, -2f, 1f, 4f).also { restFilter = it }
            }
            invalidateSelf()
        }

    private fun filter(saturation: Float, r: Float, g: Float, b: Float) =
        ColorMatrixColorFilter(ColorMatrix().apply {
            setSaturation(saturation)
            postConcat(ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, r,
                0f, 1f, 0f, 0f, g,
                0f, 0f, 1f, 0f, b,
                0f, 0f, 0f, 1f, 0f,
            )))
        })

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.width() <= 0 || bounds.height() <= 0) return
        val wide = bounds.width() >= bounds.height()
        val picture = GlassImages.get(context, if (wide) R.drawable.glass_light_land else R.drawable.glass_light_port)
        val scale = maxOf(bounds.width().toFloat() / picture.width, bounds.height().toFloat() / picture.height)
        val clipW = (bounds.width() / scale).roundToInt().coerceIn(1, picture.width)
        val clipH = (bounds.height() / scale).roundToInt().coerceIn(1, picture.height)
        val x = (picture.width - clipW) / 2
        val y = (picture.height - clipH) / 2
        source.set(x, y, x + clipW, y + clipH)
        frame = picture
    }

    override fun draw(canvas: Canvas) {
        frame?.let { canvas.drawBitmap(it, source, bounds, paint) } ?: canvas.drawColor(paper)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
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

private object GlassFonts {
    private val faces = mutableMapOf<Int, Typeface>()

    @Synchronized
    fun get(context: Context, weight: Int): Typeface =
        faces.getOrPut(weight) {
            runCatching {
                Typeface.Builder(context.assets, "fonts/NotoSansSC.ttf")
                    .setFontVariationSettings("'wght' $weight")
                    .setWeight(weight)
                    .setFallback("sans-serif")
                    .build()
            }.getOrNull() ?: Typeface.create("sans-serif", if (weight >= 650) Typeface.BOLD else Typeface.NORMAL)
        }
}

internal fun Context.uiTypeface(weight: Int = 400) = GlassFonts.get(this, weight)
