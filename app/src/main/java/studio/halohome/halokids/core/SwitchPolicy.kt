package studio.halohome.halokids.core

/** Only evaluated for launchable apps after excluding system UI and the parent's recovery paths. */
internal object SwitchPolicy {
    // A second app opened directly from Recents is not a duplicate HOME event.
    fun acceptEvent(now: Long, at: Long, last: Long, sameTarget: Boolean, home: Boolean): Boolean {
        if (home && sameTarget) return DesktopHealth.shouldReturn(now, at, last)
        return DesktopHealth.timely(now, at) && (!sameTarget || now - last >= 150L)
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
