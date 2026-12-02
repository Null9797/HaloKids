package studio.halohome.halokids

import android.graphics.Typeface
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText

internal fun HomeActivity.previewGuardianRest() = parent {
    dialog?.dismiss()
    dialog = showRestPreview { if (dialog === it) dialog = null }
}

internal fun HomeActivity.recoveryCodeSettings() = parent {
    if (!vault.recoveryConfigured) presentRecoveryCode()
    else choose("密码恢复码", arrayOf("重新生成恢复码", "关闭恢复码")) { choice ->
        parent {
            if (choice == 0) presentRecoveryCode()
            else glassDialog(
                "关闭恢复码？",
                label("保存过的恢复码将失效。以后可在家长设置重新启用。", 15, muted),
                listOf(GlassAction("取消"), GlassAction("关闭恢复码", true) { popup ->
                    parent {
                        if (runCatching { vault.removeRecoveryCode() }.isSuccess) {
                            popup.dismiss()
                            navigate(Screen.SYSTEM)
                        } else tell("暂时无法关闭恢复码。")
                    }
                }),
            )
        }
    }
}

private fun HomeActivity.presentRecoveryCode() {
    val replacing = vault.recoveryConfigured
    val code = RecoveryCode.create()
    val printed = code.split("-").chunked(4).joinToString("\n") { it.joinToString("-") }
    val copy = col().apply {
        put(label(
            "请把恢复码保存在只有家长能访问的地方。恢复码可以重设密码并保留家庭规则，只能用一次。",
            15, muted,
        ))
        gap(10)
        put(panel(lilac, 16, 10).apply {
            put(label(printed, 19, deep, true).apply {
                typeface = Typeface.MONOSPACE
                gravity = Gravity.CENTER
                setTextIsSelectable(true)
                isSaveEnabled = false
            })
        })
        gap(8)
        put(label(
            if (replacing) "本次保存后，之前的恢复码会失效。"
            else "启用后，应用不会再次显示这组恢复码。",
            14, muted,
        ))
    }
    glassDialog(
        "保存一次性恢复码",
        copy,
        listOf(GlassAction("取消"), GlassAction("已保存，启用恢复码", true) { popup ->
            parent {
                if (runCatching { vault.saveRecoveryCode(code) }.isSuccess) {
                    popup.dismiss()
                    navigate(Screen.SYSTEM)
                    tell("恢复码已启用。")
                } else tell("未能保存恢复码，请重试。")
            }
        }),
        secure = true,
    )
}

internal fun HomeActivity.recoverPasswordOptions() {
    if (!vault.recoveryConfigured) {
        info("家长恢复路径", recoveryText)
        return
    }
    choose("忘记密码？", arrayOf("用恢复码重设密码", "查看其它恢复步骤")) { choice ->
        if (choice == 0) showRecoveryForm() else info("家长恢复路径", recoveryText)
    }
}

private fun HomeActivity.showRecoveryForm() {
    val code = recoveryField("一次性恢复码", 64, InputType.TYPE_CLASS_TEXT or
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
    val passwordType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    val first = recoveryField("新密码（6 位数字）", 6, passwordType)
    val again = recoveryField("确认新密码", 6, passwordType)
    val status = label("", 14, deep).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    fun showError(text: String) {
        status.text = text
    }
    val content = col().apply {
        put(label("输入事先保存的恢复码。重设密码后，应用分组、时长和答题记录会保留。", 15, muted))
        gap(6)
        put(code)
        if (contentDp >= 460 && resources.configuration.fontScale <= 1.35f) {
            put(row().apply {
                put(first, 0, WRAP, 1f)
                gap(10)
                put(again, 0, WRAP, 1f)
            })
        } else {
            put(first)
            put(again)
        }
        put(status)
    }
    glassDialog(
        "用恢复码重设密码",
        content,
        listOf(GlassAction("取消"), GlassAction("重设密码", true, submit@{ popup ->
            if (pinBusy) return@submit
            val wait = vault.recoveryWaitMs()
            if (wait > 0L) {
                showError("请等 " + lengthText(wait) + " 后再试。")
                return@submit
            }
            if (code.text.isBlank()) {
                showError("请输入事先保存的恢复码。")
                return@submit
            }
            if (first.length() != 6 || first.text.any { it !in '0'..'9' }) {
                showError("请输入 6 位数字作为新密码。")
                return@submit
            }
            if (again.length() != 6 || (0 until 6).any { first.text[it] != again.text[it] }) {
                showError("两次输入的新密码需要一致。")
                return@submit
            }
            val digits = CharArray(6) { first.text[it] }
            val recoveryCode = code.text.toString()
            first.text.clear()
            again.text.clear()
            showError("正在重设密码…")
            resetWithRecoveryCode(recoveryCode, digits, popup, ::showError)
        })),
        secure = true,
    )
}

private fun HomeActivity.recoveryField(name: String, length: Int, type: Int) = EditText(this).apply {
    hint = name
    contentDescription = name
    inputType = type
    setSingleLine()
    filters = arrayOf(InputFilter.LengthFilter(length))
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    isSaveEnabled = false
    textSize = 16f
    setTextColor(ink)
    minHeight = dp(49)
}
