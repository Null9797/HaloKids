package studio.halohome.halokids.core

internal enum class HomeChoice(val key: String) {
    ACTIVE("pass"), INCONSISTENT("mismatch"), UNVERIFIED("selected"), NOT_SET("unset");

    companion object {
        /** A held role alone is insufficient. Some devices restore a different HOME on reboot. */
        fun resolve(role: Boolean?, resolved: Boolean?): HomeChoice =
            when {
                role == true && resolved == false -> INCONSISTENT
                role == true && resolved == null -> UNVERIFIED
                role != false && resolved == true -> ACTIVE
                else -> NOT_SET
            }
    }
}

internal object DesktopHealth {
    const val HEARTBEAT_INTERVAL_MS = 8_000L
    private const val HEARTBEAT_LIFETIME_MS = 25_000L
    private const val WINDOW_EVENT_LIFETIME_MS = 4_000L
    private const val RETURN_COOLDOWN_MS = 900L

    fun armed(wanted: Boolean, boot: Int, armedBoot: Int?, adult: Boolean = false): Boolean =
        wanted && !adult && armedBoot == boot

    fun fresh(now: Long, heartbeat: Long, sameProcess: Boolean, sameBoot: Boolean): Boolean =
        sameProcess && sameBoot && heartbeat >= 0 && now - heartbeat in 0L..HEARTBEAT_LIFETIME_MS

    fun ready(wanted: Boolean, authorized: Boolean, connected: Boolean): Boolean =
        wanted && authorized && connected

    fun timely(now: Long, eventAt: Long): Boolean = now - eventAt in 0L..WINDOW_EVENT_LIFETIME_MS

    fun shouldReturn(now: Long, eventAt: Long, lastAttempt: Long): Boolean =
        timely(now, eventAt) && now - lastAttempt >= RETURN_COOLDOWN_MS
}
