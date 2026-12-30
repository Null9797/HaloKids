package studio.halohome.halokids

import android.content.Context
import studio.halohome.halokids.core.Book
import studio.halohome.halokids.core.Gate
import studio.halohome.halokids.core.Policy
import studio.halohome.halokids.core.Reading

internal const val REWARD_RETURN_DELAY = 5_000L

internal fun Family.rewardTarget(reading: Reading): String? =
    reading.rewardApp?.takeIf { apps.childTarget(it) != null }

internal fun Family.openChildApp(
    context: Context,
    key: String,
    receiptId: Long? = null,
    onFailure: (LaunchIssue) -> Unit = {},
): Reading? {
    if (Household.adult) {
        onFailure(LaunchIssue.NOT_ALLOWED)
        return null
    }
    val target = apps.childTarget(key, onFailure) ?: return null
    lateinit var before: Book
    val opened =
        data.transact { fresh ->
            before = fresh.book
            if (receiptId == null) Policy.launch(fresh, key)
            else Policy.resumeReward(fresh, receiptId, key)
        }
    if (before.run != null || opened.gate != Gate.RUNNING) {
        onFailure(CatalogLaunch.rejected(opened.gate))
        return null
    }
    // Schedule once for both launch paths, before the target moves us to the background.
    restAlerts.schedule(opened)
    val issue = apps.start(context, target)
    if (issue != null) {
        restAlerts.cancel(dismissPanel = false)
        data.transact { fresh -> CatalogLaunch.rollback(before, opened.book, fresh.book) }
        onFailure(issue)
        return null
    }
    restAlerts.releasePlayback()
    return opened
}
