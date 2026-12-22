package pro

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

class StorageGuardTest {
    @Test
    fun truncatedSourceDoesNotReplaceExistingMedia() {
        val folder = createTempDir(prefix = "storage-truncated-")
        try {
            val destination = File(folder, "media")
            destination.writeText("previous")
            try {
                StorageGuard.copy(ByteArrayInputStream(ByteArray(4)), destination,
                    maxBytes = 16L, reserveBytes = 0L, expectedBytes = 8L)
                throw AssertionError("Truncated source must fail")
            } catch (_: IOException) {
                assertEquals("previous", destination.readText())
                assertTrue(folder.listFiles().orEmpty().none { it.extension == "part" })
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun stalledStreamPreservesExistingDestination() {
        val folder = createTempDir(prefix = "storage-stalled-")
        try {
            val destination = File(folder, "media")
            destination.writeText("previous")
            val stalled = object : java.io.InputStream() {
                override fun read(): Int = 0
                override fun read(b: ByteArray, off: Int, len: Int): Int = 0
            }
            try {
                StorageGuard.copy(stalled, destination, 100L, 0L)
                throw AssertionError("Stalled stream must fail")
            } catch (_: IOException) {
                assertEquals("previous", destination.readText())
                assertTrue(folder.listFiles().orEmpty().none { it.extension == "part" })
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun copiesLocalFileThroughStagedPublication() {
        val folder = createTempDir(prefix = "storage-file-copy-")
        val source = File(folder, "source.bin")
        val destination = File(folder, "destination.bin")
        try {
            val expected = ByteArray(8192) { (it % 239).toByte() }
            source.writeBytes(expected)
            destination.writeBytes("old".toByteArray())

            val copied = StorageGuard.copyFile(source, destination, expected.size.toLong(), 0L)

            assertEquals(expected.size.toLong(), copied)
            assertArrayEquals(expected, destination.readBytes())
            assertTrue(folder.listFiles().orEmpty().none { it.extension == "part" })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun rejectsOversizedLocalFileWithoutReplacingDestination() {
        val folder = createTempDir(prefix = "storage-file-copy-")
        val source = File(folder, "source.bin")
        val destination = File(folder, "destination.bin")
        val previous = "previous complete file".toByteArray()
        try {
            source.writeBytes(ByteArray(32))
            destination.writeBytes(previous)

            try {
                StorageGuard.copyFile(source, destination, 16L, 0L)
                throw AssertionError("Oversized local file should be rejected")
            } catch (_: IOException) {
                // Expected: the prior destination is not changed.
            }

            assertArrayEquals(previous, destination.readBytes())
            assertTrue(folder.listFiles().orEmpty().none { it.extension == "part" })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun acceptsExactStorageBoundaryAndRejectsInsufficientReserve() {
        assertTrue(StorageGuard.hasSpace(12L, 7L, 5L))
        assertFalse(StorageGuard.hasSpace(11L, 7L, 5L))
        assertFalse(StorageGuard.hasSpace(5L, 6L, 0L))
        assertFalse(StorageGuard.hasSpace(-1L, 1L, 0L))
        assertFalse(StorageGuard.hasSpace(10L, 1L, -1L))
    }

    @Test
    fun copiesAndAtomicallyReplacesDestination() {
        val folder = createTempDir(prefix = "storage-guard-")
        val destination = File(folder, "photo.webp")
        try {
            destination.writeBytes("old".toByteArray())
            val expected = ByteArray(128 * 1024) { (it % 251).toByte() }

            val copied = StorageGuard.copy(
                ByteArrayInputStream(expected),
                destination,
                maxBytes = expected.size.toLong(),
                reserveBytes = 0L
            )

            assertEquals(expected.size.toLong(), copied)
            assertArrayEquals(expected, destination.readBytes())
            assertTrue(folder.listFiles().orEmpty().none { it.extension == "part" })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun rejectsOversizedInputWithoutDamagingExistingDestination() {
        val folder = createTempDir(prefix = "storage-guard-")
        val destination = File(folder, "photo.webp")
        val oldContent = "previous valid file".toByteArray()
        try {
            destination.writeBytes(oldContent)

            try {
                StorageGuard.copy(ByteArrayInputStream(ByteArray(5)), destination, 4L, 0L)
                throw AssertionError("Oversized input should be rejected")
            } catch (_: IOException) {
                // Expected: the old destination must remain untouched.
            }

            assertArrayEquals(oldContent, destination.readBytes())
            assertTrue(folder.listFiles().orEmpty().none { it.extension == "part" })
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun rejectsEmptyInputAndLeavesNoPartialFile() {
        val folder = createTempDir(prefix = "storage-guard-")
        val destination = File(folder, "empty.webp")
        try {
            try {
                StorageGuard.copy(ByteArrayInputStream(ByteArray(0)), destination, 10L, 0L)
                throw AssertionError("Empty input should be rejected")
            } catch (_: IOException) {
                // Expected.
            }

            assertFalse(destination.exists())
            assertTrue(folder.listFiles().orEmpty().none { it.extension == "part" })
        } finally {
            folder.deleteRecursively()
        }
    }
}
