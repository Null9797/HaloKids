package studio.halohome.halokids

import java.util.concurrent.Executor
import org.junit.Assert.*
import org.junit.Test

class CatalogLoaderTest {
    private class Queue : Executor {
        val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks.addLast(command) }
        fun step() = tasks.removeFirst().run()
    }

    @Test
    fun packageChangeCannotRestoreOldAppsAndConcurrentRequestsShareScans() {
        val worker = Queue()
        val main = Queue()
        var installed = listOf("old")
        val loader = CatalogLoader(worker, main) { installed }
        val shown = mutableListOf<List<String>>()
        loader.load { shown.add(it.getOrThrow()) }
        worker.step()
        installed = listOf("new")
        loader.invalidate()
        loader.load { shown.add(it.getOrThrow()) }
        loader.invalidate()
        main.step()
        assertTrue(shown.isEmpty())
        assertEquals(1, worker.tasks.size)
        worker.step()
        main.step()
        assertEquals(listOf(installed, installed), shown)
        loader.load { shown.add(it.getOrThrow()) }
        assertEquals(3, shown.size)
        assertTrue(worker.tasks.isEmpty())
    }

    @Test
    fun transientErrorIsNotCachedAsAnEmptyList() {
        var attempts = 0
        val direct = Executor { it.run() }
        val loader = CatalogLoader(direct, direct) {
            if (++attempts == 1) error("package manager unavailable")
            emptyList<String>()
        }
        loader.load { assertTrue(it.isFailure) }
        loader.load { assertEquals(emptyList<String>(), it.getOrThrow()) }
        assertEquals(2, attempts)
    }
}
