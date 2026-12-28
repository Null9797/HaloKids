package studio.halohome.halokids

import android.content.Context
import studio.halohome.halokids.core.Book
import studio.halohome.halokids.core.Gate
import studio.halohome.halokids.core.Policy
import studio.halohome.halokids.core.Reading

internal const val REWARD_RETURN_DELAY = 5_000L

internal fun Family.rewardTarget(reading: Reading): String? =
    reading.rewardApp?.takeIf { apps.launchIntent(it) != null }

internal fun Family.openChildApp(context: Context, key: String, receiptId: Long? = null): Reading? {
    if (Household.adult) return null
    val intent = apps.launchIntent(key) ?: return null
    var previous: Book? = null
    val opened =
        data.transact { fresh ->
            previous = fresh.book
            if (receiptId == null) Policy.launch(fresh, key)
            else Policy.resumeReward(fresh, receiptId, key)
        }
    val before = previous ?: return null
    if (before.run != null || opened.gate != Gate.RUNNING) return null
    // A foreground caller may start the timer before the target app takes over.
    restAlerts.schedule(opened)
    try {
        context.startActivity(intent)
    } catch (_: RuntimeException) {
        restAlerts.cancel(dismissPanel = false)
        data.transact { fresh ->
            if (fresh.book.run == opened.book.run) before.copy(anchor = fresh.book.anchor)
            else fresh.book
        }
        return null
    }
    restAlerts.releasePlayback()
    return opened
}
