
package studio.halohome.halokids

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView

internal class GlassAction(
    val text: String,
    val prominent: Boolean = false,
    val run: (Dialog) -> Unit = { it.dismiss() },
)

@Suppress("DEPRECATION") // Resizes the standalone dialog for numeric input on older releases.
internal fun HomeActivity.glassDialog(
    title: String,
    content: View,
    actions: List<GlassAction>,
    width: Int = 535,
    secure: Boolean = false,
): Dialog {
    dialog?.dismiss()
    val popup = Dialog(this)
    popup.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val sheet = panel(white, 30, if (contentDp < 354) 16 else 23).apply {
        background = glass(white, 30, strong = true)
        put(row().apply {
            put(label(title, if (contentDp < 354) 20 else 25, ink, true).heading(), 0, WRAP, 1f)
            gap(8)
            put(pictureMark(Mark.X, 20, ink).apply {
                background = tapShape(white, 14)
                isFocusable = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                contentDescription = "关闭"
                setOnClickListener { popup.dismiss() }
            }, 44, 44)
        })
        gap(12)
        val body = GlassScroll(this@glassDialog, dp((viewportDp - 190).coerceAtLeast(140)))
        body.addView(content)
        put(body)
        if (actions.isNotEmpty()) {
            gap(14)
            val stacked = contentDp < 365 || resources.configuration.fontScale > 1.35f || actions.size > 2 && contentDp < 500
            val footer = if (stacked) col() else row().apply { gravity = Gravity.END }
            for ((index, action) in actions.withIndex()) {
                if (index > 0) footer.gap(7)
                footer.put(
                    smallButton(action.text, if (action.prominent) purple else white) {
                        action.run(popup)
                    },
                    if (stacked) FILL else WRAP,
                )
            }
            put(footer)
        }
        elevation = dp(7).toFloat()
        isFocusableInTouchMode = true
    }
    popup.setContentView(sheet)
    popup.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        if (secure || screen == Screen.PIN) addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setDimAmount(if (setDialogGlass(true)) .24f else .34f)
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    popup.setOnDismissListener {
        if (dialog == popup || dialog == null) {
            dialog = null
            setDialogGlass(false)
        }
    }
    popup.setCanceledOnTouchOutside(true)
    dialog = popup
    popup.show()
    val available = (resources.configuration.screenWidthDp - 32).coerceAtLeast(200)
    popup.window?.setLayout(dp(minOf(width, available)), WRAP)
    sheet.requestFocus()
    return popup
}

@android.annotation.SuppressLint("ViewConstructor") // Built by glassDialog with a measured height cap.
private class GlassScroll(context: Context, private val limit: Int) : ScrollView(context) {
    init {
        isVerticalScrollBarEnabled = false
        clipToPadding = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val parent = MeasureSpec.getSize(heightMeasureSpec)
        val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) limit else minOf(parent, limit)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST))
    }
}

internal fun HomeActivity.choiceBody(options: Array<String>, selected: Int, pick: (Int) -> Unit) =
    panel(white, 18, 4).apply {
        for ((index, name) in options.withIndex()) {
            if (index > 0) rule(10)
            val checked = index == selected
            put(row().apply {
                minimumHeight = dp(51)
                pad(11, 4)
                put(label(name, 16, ink, true), 0, WRAP, 1f)
                put(RadioButton(context).apply {
                    isChecked = checked
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    buttonTintList = ColorStateList.valueOf(if (checked) purple else quietInk)
                }, WRAP)
                background = tapShape(Color.TRANSPARENT, 13)
                isFocusable = true
                contentDescription = name + if (checked) "，已选中" else ""
                isSelected = checked
                setOnClickListener { pick(index) }
            })
        }
    }

internal fun Context.glassNumberField(input: EditText, unit: String): LinearLayout =
    row().apply {
        background = glass(lilac, 17)
        pad(12, 4)
        input.apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
            typeface = uiTypeface(670)
            textSize = 21f
            setTextColor(ink)
            background = null
            setPadding(0, 0, 0, 0)
            minHeight = dp(50)
        }
        put(input, 0, WRAP, 1f)
        put(label(unit, 15, muted), WRAP)
    }

internal fun Context.numberPresets(values: List<Int>, unit: String, input: EditText): View =
    row().apply {
        for ((index, value) in values.withIndex()) {
            if (index > 0) gap(6)
            put(smallButton(value.toString() + " " + unit, lilac) {
                input.setText(context.getString(R.string.ascii_field_value, value.toString()))
                input.setSelection(input.length())
            }, 0, WRAP, 1f)
        }
    }
