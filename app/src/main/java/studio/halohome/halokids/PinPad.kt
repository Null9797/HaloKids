package studio.halohome.halokids

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout

private class PinInput(context: Context, name: String) {
    private val cells = context.row()
    private val dots =
        List(6) { i ->
            if (i > 0) cells.gap(5)
            context.label("", 15, deep).centerText().apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                cells.put(this, 0, 42, 1f)
            }
        }
    val input =
        EditText(context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
            showSoftInputOnFocus = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setTextColor(Color.TRANSPARENT)
            isCursorVisible = false
            isSaveEnabled = false
            isLongClickable = false
            filters = arrayOf(InputFilter.LengthFilter(6))
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_DONE
            contentDescription = name
            background = null
        }

    val view =
        FrameLayout(context).apply {
            addView(cells, FrameLayout.LayoutParams(FILL, context.dp(42)))
            addView(input, FrameLayout.LayoutParams(FILL, FILL))
        }

    var onFilled: () -> Unit = {}

    init {
        input.setOnFocusChangeListener { _, _ -> render() }
        input.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) = Unit

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) =
                    render()

                override fun afterTextChanged(s: Editable?) {
                    if (s?.length == 6)
                        input.post {
                            if (input.isAttachedToWindow && input.length() == 6) onFilled()
                        }
                }
            }
        )
        render()
    }

    private fun render() {
        val c = input.context
        dots.forEachIndexed { index, dot ->
            dot.text = if (index < input.length()) "●" else ""
            dot.background =
                if (input.hasFocus() && index == input.length())
                    c.shape(shade("F1ECFF"), 14, shade("8C79DF"))
                else c.glass(lilac, 14)
        }
    }
}

@android.annotation.SuppressLint("ViewConstructor")
private class PinKey(context: Context, private val caption: String, click: () -> Unit) :
    Button(context) {
    private val inkBounds = Rect()

    init {
        text = caption
        isAllCaps = false
        textSize = if (caption.length == 1) 22f else 14f
        typeface = context.uiTypeface(670)
        setTextColor(android.content.res.ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(quietInk, ink),
        ))
        includeFontPadding = false
        setPadding(0, 0, 0, 0)
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        stateListAnimator = null
        backgroundTintList = null
        background = context.tapShape(lilac, 19)
        setOnClickListener { click() }
    }

    override fun onDraw(canvas: Canvas) {
        // Center the visible glyph, rather than the font's asymmetric line metrics.
        val brush = paint
        brush.color = currentTextColor
        brush.textAlign = android.graphics.Paint.Align.LEFT
        brush.getTextBounds(caption, 0, caption.length, inkBounds)
        canvas.drawText(caption, width / 2f - inkBounds.exactCenterX(),
            height / 2f - inkBounds.exactCenterY(), brush)
    }
}

internal fun HomeActivity.pinPage() {
    val creating = !vault.configured
    val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val width = minOf(contentDp, if (landscape) 845 else 550)
    val twoColumns = landscape && width >= 490 * resources.configuration.fontScale.coerceAtLeast(1f)
    val compact = guardianSizing.compact
    val keyHeight = when {
        compact -> 48
        viewportDp < 725 -> 52
        else -> 60
    }
    val first = PinInput(this, if (creating) "新的 6 位数字密码" else "6 位家长密码")
    val second = if (creating) PinInput(this, "再次输入密码") else null
    val status =
        label(pinError, 14, warningInk).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        }
    val controls = mutableListOf<View>()
    fun isBlocked() = pinBusy || (!creating && vault.waitMs() > 0)
    fun message(value: String) {
        if (status.text.toString() != value) status.text = value
        status.visibility = View.VISIBLE
    }
    fun submit() {
        if (isBlocked()) return
        val original = first.input
        val confirmation = second?.input
        val pin = CharArray(original.length()) { original.text[it] }
        if (pin.size != 6 || pin.any { it !in '0'..'9' }) {
            pin.fill('0')
            message("请输入完整的 6 位数字。")
            original.requestFocus()
            return
        }
        if (
            confirmation != null &&
                (confirmation.length() != pin.size ||
                    pin.indices.any { pin[it] != confirmation.text[it] })
        ) {
            pin.fill('0')
            confirmation.text.clear()
            confirmation.requestFocus()
            message("两次输入不一致，请再确认一次。")
            return
        }
        original.text.clear()
        confirmation?.text?.clear()
        validatePin(pin, creating)
    }
    first.onFilled = { if (creating) second?.input?.requestFocus() else submit() }
    (second ?: first).input.setOnEditorActionListener { _, action, key ->
        if (action == EditorInfo.IME_ACTION_DONE || key?.keyCode == KeyEvent.KEYCODE_ENTER) {
            submit()
            true
        } else false
    }

    val form =
        col().apply {
            put(label(if (creating) "创建家长密码" else "家长验证", if (viewportDp < 530) 29 else 36, ink, true).heading())
            gap(8)
            val instruction =
                when {
                    creating -> "设置孩子不知道的 6 位数字。"
                    quickTimePin -> "输入 6 位数字密码，调整这一次的时间。"
                    else -> "输入 6 位数字密码，验证后进入设置。"
                }
            put(label(instruction, 14, muted))
            gap(12)
            put(first.view)
            if (second != null) {
                gap(8)
                put(label("再输入一次", 13, muted))
                gap(6)
                put(second.view)
            }
            gap(6)
            put(status)
            gap(8)
            val caption =
                when {
                    creating -> "保存密码，继续设置"
                    quickTimePin -> "验证并加时"
                    else -> "进入家长空间"
                }
            val confirm = smallButton(caption, purple, Mark.LOCK) { submit() }
            controls.add(confirm)
            put(confirm)
            gap(6)
            put(smallButton("忘记密码？", white) { recoverPasswordOptions() }, WRAP)
        }

    val keys = col()
    val rows =
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("清空", "0", "删除"),
        )
    rows.forEachIndexed { index, group ->
        if (index > 0) keys.gap(5)
        keys.put(
            row().apply {
                group.forEachIndexed { position, value ->
                    if (position > 0) gap(5)
                    val key =
                        PinKey(this@pinPage, value) {
                                if (!isBlocked()) {
                                    val field =
                                        if (
                                            second != null &&
                                                (second.input.hasFocus() ||
                                                    !first.input.hasFocus() &&
                                                        first.input.length() == 6)
                                        )
                                            second.input
                                        else first.input
                                    field.requestFocus()
                                    when (value) {
                                        "清空" -> field.text.clear()
                                        "删除" ->
                                            if (field.length() > 0)
                                                field.text.delete(
                                                    field.length() - 1,
                                                    field.length(),
                                                )
                                        else -> if (field.length() < 6) field.text.append(value)
                                    }
                                }
                            }
                    controls.add(key)
                    put(key, 0, keyHeight, 1f)
                }
            }
        )
    }

    keys.gap(9)
    keys.put(label("离开或 3 分钟后自动锁定", 13, muted).centerText())
    val card = panel(white, 34, if (compact) 16 else 26)
    if (twoColumns)
        card.put(
            row().apply {
                gravity = Gravity.TOP
                put(form, 0, WRAP, 1.13f)
                gap(15)
                put(keys, 0, WRAP, 1f)
            }
        )
    else {
        card.put(form)
        card.gap(10)
        card.put(keys)
    }
    sheet.put(centeredBox(card, width))
    first.input.requestFocus()
    first.input.post {
        if (first.input.isAttachedToWindow && screen == Screen.PIN) {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                first.input.windowInsetsController?.hide(android.view.WindowInsets.Type.ime())
            } else {
                getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    .hideSoftInputFromWindow(first.input.windowToken, 0)
            }
        }
    }

    var wasWaiting = false
    dynamic = {
        val delay = if (creating) 0L else vault.waitMs()
        val enabled = delay == 0L && !pinBusy
        controls.forEach { if (it.isEnabled != enabled) it.isEnabled = enabled }
        if (delay > 0L) {
            wasWaiting = true
            message(getString(R.string.wait_pin, (delay + 999) / 1000))
        } else if (pinBusy) message("正在校验…")
        else if (wasWaiting) {
            wasWaiting = false
            message("现在可以重新输入。")
        }
    }
    dynamic?.invoke(reading)
}
