package studio.halohome.halokids.core

/** Only evaluated for launchable apps after excluding system UI and the parent's recovery paths. */
internal object SwitchPolicy {
    // A second app opened directly from Recents is not a duplicate HOME event.
    fun acceptEvent(now: Long, at: Long, last: Long, sameTarget: Boolean, home: Boolean): Boolean {
        if (home && sameTarget) return DesktopHealth.shouldReturn(now, at, last)
        return DesktopHealth.timely(now, at) && (!sameTarget || now - last >= 150L)
    }

    // A popup, a disappearing pane or an unnamed window may belong to a background app.
    // Treat these as hints, never as sufficient evidence to interrupt another activity.
    fun needsConfirmation(name: String?, changes: Int): Boolean =
        changes != 0 || name.isNullOrBlank() || name.startsWith("android.widget.") ||
            name.startsWith("android.view.") || name.startsWith("android.app.")

    fun lookBackStart(wall: Long, since: Long, uptime: Long, focus: Long): Long {
        val maxAge = DesktopHealth.HEARTBEAT_INTERVAL_MS + 1_000L
        val age = if (focus < 0) maxAge else (uptime - focus).coerceIn(0L, maxAge)
        return maxOf(since, wall - age)
    }

    fun returnToShelf(
        armed: Boolean, optedIn: Boolean, adult: Boolean, target: String,
        gate: Gate, sessionKey: String?,
    ): Boolean {
        if (!armed || !optedIn || adult || target.isBlank()) return false
        val current = sessionKey?.substringBefore('|')?.substringBefore('/', "")
        // A new app (even an allowed one) must start through the shelf, so a paused
        // or expired session cannot be reused by tapping its Recents thumbnail.
        return gate != Gate.RUNNING || current != target
    }
}

/** Fold a short UsageEvents window in order. No history is retained after this query. */
internal class RecentSwitch(private val since: Long, private val until: Long) {
    private var last = since
    private var active: String? = null

    fun observe(at: Long, pkg: String?, resumed: Boolean) {
        if (at !in last..until) return
        last = at
        // Include *all* resumed activities in the decision, including Settings and HaloKids.
        // Filtering to watched apps before finding the latest package would replay a stale switch.
        if (resumed) active = pkg
        else if (pkg == null || pkg == active) active = null
    }

    fun target(watched: Set<String>): String? = active?.takeIf { it in watched }
}
