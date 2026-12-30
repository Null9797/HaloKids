package studio.halohome.halokids

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View

internal fun HomeActivity.feedbackPage() {
    titleBlock("反馈与更新")
    val size = guardianSizing
    val update = panel(white, 24, size.inset).apply {
        put(label("软件更新", size.sectionSize, ink, true).heading())
        gap(4)
        put(label("当前版本 " + BuildConfig.VERSION_NAME, size.detailSize, muted))
        val state = when (updates.work) {
            UpdateCenter.Work.CHECKING -> "正在检查更新…"
            UpdateCenter.Work.DOWNLOADING -> "正在下载并校验 APK…"
            null -> updates.message
        }
        if (state != null) {
            gap(5)
            put(label(state, size.detailSize, deep).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            })
        }
        val idle = updates.work == null
        val next = updates.offer
        if (idle) {
            gap(8)
            put(toolbarAction("检查更新", if (next == null) purple else white, Mark.ARROW) {
                parent { updates.check(manual = true) }
            }, WRAP)
        }
        if (next != null) {
            gap(11)
            rule()
            gap(8)
            put(label("发现新版 v" + next.version, size.sectionSize, ink, true).heading())
            gap(4)
            put(label(
                when {
                    updates.ready -> "安装包已校验，更新由 Android 确认。"
                    next.digest != null -> "下载时核对 SHA-256 和 HaloKids 的发布签名。"
                    else -> "发布附件未提供 SHA-256，仍会核对 HaloKids 的发布签名。"
                },
                size.detailSize, muted,
            ))
            if (idle) {
                gap(8)
                put(toolbarAction(if (updates.ready) "安装更新" else "下载更新", purple, Mark.ARROW) {
                    parent {
                        if (updates.ready) installUpdate() else updates.download()
                    }
                }, WRAP)
            }
            if (next.notes.isNotBlank()) {
                gap(5)
                put(toolbarAction("更新说明", white, Mark.INFO) {
                    parent { info("v" + next.version + " 更新说明", next.notes) }
                }, WRAP)
            }
        }
    }
    val feedback = panel(white, 24, size.inset).apply {
        put(label("问题反馈", size.sectionSize, ink, true).heading())
        gap(5)
        put(label(
            "可复制版本、设备型号和权限状态，再到 GitHub 描述遇到的问题。诊断信息由你决定是否粘贴。",
            size.detailSize, muted,
        ))
        gap(9)
        put(toolbarAction("复制诊断信息", white, Mark.CHECK) {
            parent {
                copyFeedbackText("HaloKids 诊断信息", diagnostics())
                tell("诊断信息已复制。")
            }
        }, WRAP)
        gap(6)
        put(toolbarAction("前往 GitHub 反馈", lilac, Mark.ARROW) {
            parent { openIssueForm() }
        }, WRAP)
    }
    putGuardianCards(update, feedback, 228)
}

internal fun HomeActivity.diagnostics(
    role: Boolean? = haloHomeRoleHeld(),
    actual: Boolean? = resolvesToHaloHome(),
    granted: (SetupAccess) -> Boolean = permissions::granted,
): String {
    fun flag(on: Boolean) = if (on) "已开启" else "未开启"
    fun status(access: SetupAccess) = flag(granted(access))
    val ready = granted(SetupAccess.ACCESSIBILITY)
    return listOf(
        "HaloKids " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")",
        "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")",
        "设备：" + Build.MANUFACTURER + " " + Build.MODEL,
        "系统版本：" + Build.DISPLAY,
        "默认桌面：" + status(SetupAccess.HOME),
        "系统 Home 角色：" + when (role) {
            true -> "已持有"
            false -> "未持有"
            null -> "不可查询"
        },
        "系统主页解析：" + when (actual) {
            true -> "HaloKids"
            false -> "未指向 HaloKids"
            null -> "不可查询"
        },
        "通知权限：" + status(SetupAccess.NOTIFICATIONS),
        "跨应用休息通知开关：" + flag(restAlerts.enabled),
        "无障碍自动返回：" + flag(ready),
        "自动返回服务连接：" + if (desktop.serviceConnected) "已连接" else "未连接",
        "防跳过开关：" + flag(desktop.protectSwitches),
        "防跳过状态：" + desktop.switchStatus(ready),
        "使用情况访问权：" + status(SetupAccess.USAGE),
        "上层显示：" + status(SetupAccess.OVERLAY),
        "到点行为：" + restAlerts.panelStatus,
    ).joinToString("\n")
}

private fun HomeActivity.copyFeedbackText(title: String, value: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(title, value))
}

private fun HomeActivity.openIssueForm() {
    val uri = Uri.parse("https://github.com/" + BuildConfig.UPDATE_REPOSITORY + "/issues/new/choose")
    try {
        startActivity(Intent(Intent.ACTION_VIEW, uri))
        if (desktop.protectSwitches) desktop.leaveChildHome()
    } catch (_: ActivityNotFoundException) {
        offerIssueAddress(uri)
    } catch (_: SecurityException) {
        offerIssueAddress(uri)
    }
}

private fun HomeActivity.offerIssueAddress(uri: Uri) {
    glassDialog(
        "GitHub 反馈",
        label(uri.toString(), 15, muted),
        listOf(GlassAction("关闭"), GlassAction("复制反馈地址", true) { popup ->
            copyFeedbackText("HaloKids 反馈地址", uri.toString())
            popup.dismiss()
            tell("反馈地址已复制。")
        }),
    )
}

private fun HomeActivity.installUpdate() {
    if (!packageManager.canRequestPackageInstalls()) {
        glassDialog(
            "允许安装更新",
            label(
                "请在系统中允许 HaloKids 安装更新。返回后验证家长密码，再点「安装更新」。",
                16, muted,
            ),
            listOf(GlassAction("取消"), GlassAction("打开系统设置", true) { popup ->
                parent {
                    popup.dismiss()
                    openUpdateDestination(Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", packageName, null),
                    ))
                }
            }),
        )
        return
    }
    val installer = updates.installation()
    if (installer == null) tell("更新包缓存已清理，请重新下载。")
    else openUpdateDestination(installer)
}
