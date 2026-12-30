package studio.halohome.halokids

import studio.halohome.halokids.core.Book
import studio.halohome.halokids.core.Gate

internal enum class LaunchIssue(val message: String, val refreshCatalog: Boolean = false) {
    ENTRY("应用入口有变化，请家长重新查看应用与分组。", true),
    NOT_ALLOWED("这个应用还没加入小屋，请家长检查应用与分组。", true),
    BLOCKED("系统限制了这个应用，请家长检查应用是否已暂停或受限。", true),
    FAILED("暂时无法启动，请稍后重试，或请家长检查应用是否可用。", true),
    ACTIVE("上一段计时还在进行，请稍后重试。"),
    REST("到休息时间了，先休息一下吧。"),
    DAILY("今天的使用时间已用完。"),
    CLOSED("现在不在可用时段内。"),
    EXPIRED("本次加时已失效，请回到小屋重新选择。"),
}

internal object CatalogLaunch {
    /** A different alias, reinstall or signer requires a new guardian selection. */
    fun verify(
        selectedKey: String,
        installedKey: String,
        exportedLauncher: String?,
        suspended: Boolean,
    ): LaunchIssue? =
        when {
            selectedKey != installedKey -> LaunchIssue.ENTRY
            suspended -> LaunchIssue.BLOCKED
            selectedKey.substringBefore('|') != exportedLauncher -> LaunchIssue.ENTRY
            else -> null
        }

    /** Both paths target the very same verified launcher component and Android user. */
    fun start(explicit: () -> Unit, viaLauncher: () -> Unit): LaunchIssue? {
        try {
            explicit()
            return null
        } catch (first: RuntimeException) {
            return try {
                viaLauncher()
                null
            } catch (last: RuntimeException) {
                if (first is SecurityException || last is SecurityException) LaunchIssue.BLOCKED
                else LaunchIssue.FAILED
            }
        }
    }

    fun rejected(gate: Gate) =
        when (gate) {
            Gate.RUNNING -> LaunchIssue.ACTIVE
            Gate.REST -> LaunchIssue.REST
            Gate.DAILY -> LaunchIssue.DAILY
            Gate.CLOSED -> LaunchIssue.CLOSED
            Gate.PAUSED, Gate.READY -> LaunchIssue.EXPIRED
        }

    fun rollback(before: Book, opened: Book, current: Book): Book {
        if (opened.run == null || current.run != opened.run ||
            current.sessionApp != opened.sessionApp || current.day != before.day
        ) return current
        // Undo just the fields consumed by Policy.launch, keeping the current clock and ledger.
        return current.copy(
            run = before.run,
            paused = before.paused,
            reserve = before.reserve,
            reserveUntil = before.reserveUntil,
            receipt = before.receipt,
            sessionApp = before.sessionApp,
        )
    }
}
