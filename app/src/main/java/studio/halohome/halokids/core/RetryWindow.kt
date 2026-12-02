package studio.halohome.halokids.core

object RetryWindow {
    fun delay(failures: Int): Long =
        if (failures < 5) 0L else minOf(900_000L, 30_000L shl (failures - 5).coerceAtMost(10))

    fun remaining(
        now: Moment,
        savedBoot: Int,
        elapsedEnd: Long,
        duration: Long,
    ): Long {
        val bounded = duration.coerceIn(0L, 900_000L)
        val originalStart = (elapsedEnd - bounded).coerceAtLeast(0)
        val sameBoot = now.boot == savedBoot && now.elapsed >= originalStart
        val left = if (sameBoot) elapsedEnd - now.elapsed else bounded - now.elapsed
        return left.coerceIn(0L, bounded)
    }
}
