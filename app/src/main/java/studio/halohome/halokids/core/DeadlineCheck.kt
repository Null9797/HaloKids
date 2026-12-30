package studio.halohome.halokids.core

/** Reconcile the persisted launch with the ledger before delivering any timer or alarm. */
internal enum class DeadlineCheck {
    REARM, SHOW, STALE;

    companion object {
        fun resolve(token: Long, due: Long, now: Reading): DeadlineCheck {
            if (token < 0 || due <= token) return STALE
            val b = now.book
            if (b.run != null)
                return if (b.run.start == token && now.gate == Gate.RUNNING && now.segment > 0)
                    REARM else STALE
            // A stale callback must not replace a question/result or reopen a completed break.
            if (now.at < due || b.paused != null || b.receipt != null || b.challenge != null)
                return STALE
            return when (now.gate) {
                Gate.REST, Gate.DAILY, Gate.CLOSED -> SHOW
                else -> STALE
            }
        }
    }
}
