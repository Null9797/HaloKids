package studio.halohome.halokids

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.halohome.halokids.core.Book
import studio.halohome.halokids.core.BookCodec

class LocalRecordRecoveryTest {
    @get:Rule val files = TemporaryFolder()
    private fun load() = readCommittedRecord(files.root.resolve("family")) { BookCodec.decode(it) }

    @Test
    fun missingBothIsNewButInvalidBytesAreAnError() {
        assertNull(load())
        files.root.resolve("family").writeText("bad")
        assertThrows(Exception::class.java) { load() }
    }

    @Test
    fun fallsBackOnIoOrDecodeFailureAndUsesAValidPrimaryFirst() {
        val primary = files.root.resolve("family")
        val backup = BookCodec.encode(Book(used = 15, awards = 1))
        files.root.resolve("family.bak").writeBytes(backup)
        assertArrayEquals(backup, load())

        primary.mkdir()
        assertArrayEquals(backup, load())
        assertTrue(primary.delete())
        primary.writeText("invalid")
        assertArrayEquals(backup, load())

        val current = BookCodec.encode(Book(used = 25, awards = 2))
        primary.writeBytes(current)
        assertArrayEquals(current, load())
    }
}
