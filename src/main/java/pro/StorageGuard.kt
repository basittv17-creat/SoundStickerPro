package pro

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Stages external media imports in a temporary file and publishes them atomically.
 * An interrupted or failed copy never replaces a previously imported file with a partial one.
 */
object StorageGuard {
    const val DEFAULT_RESERVE_BYTES = 2L * 1024L * 1024L
    private const val BUFFER_SIZE = 64 * 1024

    fun hasSpace(
        usableBytes: Long,
        requiredBytes: Long,
        reserveBytes: Long = DEFAULT_RESERVE_BYTES
    ): Boolean {
        if (usableBytes < 0L || requiredBytes < 0L || reserveBytes < 0L) return false
        if (requiredBytes > usableBytes) return false
        return reserveBytes <= usableBytes - requiredBytes
    }

    /**
     * Copies at most [maxBytes] from [input] to [destination].
     * The caller owns and must close [input]. Staging occurs beside the destination so
     * the completed file can be atomically moved into place.
     */
    @Throws(IOException::class, InterruptedException::class)
    fun copy(
        input: InputStream,
        destination: File,
        maxBytes: Long,
        reserveBytes: Long = DEFAULT_RESERVE_BYTES,
        expectedBytes: Long? = null
    ): Long {
        require(maxBytes > 0L) { "Import size limit must be positive" }
        require(reserveBytes >= 0L) { "Storage reserve cannot be negative" }
        require(expectedBytes == null || expectedBytes in 1L..maxBytes) {
            "Expected file size must be within the import size limit"
        }

        val parent = destination.absoluteFile.parentFile
            ?: throw IOException("The destination folder is unavailable")
        if (!parent.isDirectory && !parent.mkdirs()) {
            throw IOException("Could not create the destination folder")
        }

        if (expectedBytes != null && !hasSpace(parent.usableSpace, expectedBytes, reserveBytes)) {
            throw IOException("Not enough free storage. Please free some space and try again")
        }
        val staged = File.createTempFile("ssp-import-", ".part", parent)
        var published = false
        try {
            var total = 0L
            var emptyReads = 0
            FileOutputStream(staged).use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    ProcessingCancellation.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) {
                        if (++emptyReads >= 16) throw IOException("Source stream stopped making progress")
                        continue
                    }
                    emptyReads = 0

                    if (count.toLong() > maxBytes - total) {
                        val limitMb = (maxBytes + 1_048_575L) / 1_048_576L
                        throw IOException("Selected file exceeds the supported ${limitMb} MB limit")
                    }
                    if (!hasSpace(parent.usableSpace, count.toLong(), reserveBytes)) {
                        throw IOException("Not enough free storage. Please free some space and try again")
                    }

                    output.write(buffer, 0, count)
                    total += count
                }
                if (total == 0L) throw IOException("Selected file is empty")
                if (expectedBytes != null && total != expectedBytes) {
                    throw IOException("Source file changed while it was being copied")
                }
                output.flush()
                output.fd.sync()
            }

            ProcessingCancellation.ensureActive()
            try {
                Files.move(staged.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(staged.toPath(), destination.toPath(), REPLACE_EXISTING)
            }
            published = true
            return total
        } finally {
            if (!published) staged.delete()
        }
    }

    /** Copies an existing local file using the same staged, size-checked publication path. */
    @Throws(IOException::class, InterruptedException::class)
    fun copyFile(
        source: File,
        destination: File,
        maxBytes: Long,
        reserveBytes: Long = DEFAULT_RESERVE_BYTES
    ): Long {
        if (!source.isFile) throw IOException("Source file is unavailable")
        val expectedBytes = source.length()
        if (expectedBytes <= 0L) throw IOException("Source file is empty")
        if (expectedBytes > maxBytes) throw IOException("Source file exceeds the supported size limit")
        return source.inputStream().use { input ->
            copy(input, destination, maxBytes, reserveBytes, expectedBytes)
        }
    }
}
