package studio.halohome.halokids

import java.util.concurrent.Executor

/** One scan for the launcher and guardian. Only readPackages runs off the main thread. */
internal class CatalogLoader<T : Any>(
    private val worker: Executor,
    private val main: Executor,
    private val readPackages: () -> T,
) {
    private var cached: T? = null
    private var revision = 0L
    private val pending = mutableListOf<(Result<T>) -> Unit>()

    fun invalidate() {
        revision++
        cached = null
    }

    fun load(deliver: (Result<T>) -> Unit) {
        cached?.let { return deliver(Result.success(it)) }
        pending.add(deliver)
        if (pending.size == 1) start()
    }

    private fun start() {
        val requested = revision
        worker.execute {
            val result = runCatching(readPackages)
            main.execute {
                // A package can change while its icons are being decoded. Discard the old
                // snapshot, then refresh all waiting screens together.
                if (requested != revision) {
                    start()
                } else {
                    cached = result.getOrNull()
                    val callbacks = pending.toList()
                    pending.clear()
                    callbacks.forEach { it(result) }
                }
            }
        }
    }
}
