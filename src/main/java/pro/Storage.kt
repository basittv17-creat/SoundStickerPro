package pro

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CancellationException

fun checkpoint() {
    if (Thread.currentThread().isInterrupted) throw CancellationException()
}

fun File.child(name: String): File {
    require(name.matches(Regex("[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,127}")) && ".." !in name)
    return File(this, name).also { require(it.canonicalFile == File(canonicalFile, name)) }
}

fun File.atomic(write: (OutputStream) -> Unit) {
    val temp = File.createTempFile(".write", ".tmp", parentFile)
    try {
        temp.outputStream().use { out ->
            val buffer = out.buffered()
            write(buffer)
            buffer.flush()
            out.fd.sync()
        }
        checkpoint()
        Files.move(temp.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        temp.delete()
    }
}

class StorageFull : IOException()
class UnsupportedMedia : IOException()
class TooLarge : IOException()
class InvalidSound : IOException()

fun InputStream.copyLimited(file: File, limit: Long, available: () -> Long = { file.parentFile!!.usableSpace }) {
    file.atomic { output ->
        val buffer = ByteArray(64 * 1024)
        var remaining = limit
        while (true) {
            checkpoint()
            val n = read(buffer)
            if (n < 0) break
            if (n == 0) throw IOException()
            remaining -= n
            if (remaining < 0) throw TooLarge()
            if (available() < n + 2L * 1024 * 1024) throw StorageFull()
            output.write(buffer, 0, n)
        }
        require(remaining < limit)
    }
}

/** Stage the entire pack. A process death between the two renames restores the old
 * directory on next access. Readers use the same lock while opening descriptors. */
object PackStore {
    @Synchronized
    fun list(root: File): List<File> {
        val entries = root.listFiles() ?: throw IOException()
        // Never expose abandoned staging folders or partially deleted packs.
        entries.filter {
            (it.name.startsWith(".stage-") || it.name.startsWith(".deleted-")) &&
                StickerRules.isValidPackIdentifier(it.name.substringAfter('-')) &&
                it.canonicalFile == File(root.canonicalFile,it.name)
        }.forEach { it.deleteRecursively() }
        entries.filter { it.name.startsWith(".old-") }.forEach { old ->
            val id = old.name.removePrefix(".old-")
            if (StickerRules.isValidPackIdentifier(id) && old.isDirectory &&
                old.canonicalFile == File(root.canonicalFile,old.name)) {
                val pack = root.child(id)
                if (!pack.exists()) check(old.renameTo(pack)) else check(old.deleteRecursively())
            }
        }
        return root.listFiles().orEmpty().filter {
            StickerRules.isValidPackIdentifier(it.name) && it.isDirectory &&
                it.canonicalFile == File(root.canonicalFile, it.name) && it.child("title").isFile
        }.sortedByDescending { it.name.drop(1) }
    }

    @Synchronized
    fun edit(root: File, id: String, newTitle: String? = null, change: (File) -> Unit): File {
        require(StickerRules.isValidPackIdentifier(id))
        val packs = list(root)
        val target = root.child(id)
        val creating = !target.exists()
        if (creating) require(newTitle != null && packs.size < StickerRules.MAX_PACKS)
        val stage = File(root, ".stage-$id")
        val old = File(root, ".old-$id")
        if (stage.exists()) check(stage.deleteRecursively())
        check(stage.mkdir())
        try {
            if (!creating) {
                val entries = target.listFiles() ?: throw IOException()
                require(entries.size <= 150)
                entries.forEach { entry ->
                    checkpoint()
                    require(entry.isFile && entry.canonicalFile == File(target.canonicalFile, entry.name))
                    require(entry.length() <= StickerRules.MAX_ANIMATED_WEBP_BYTES)
                    // Legacy metadata may legitimately be empty; media must not be.
                    if (entry.length() == 0L) {
                        require(entry.extension !in setOf("webp","opus","m4a","png"))
                        File(stage, entry.name).atomic { }
                    } else StorageGuard.copyFile(entry, File(stage, entry.name), StickerRules.MAX_ANIMATED_WEBP_BYTES)
                }
            }
            val title = stage.child("title")
            if (newTitle != null) {
                require(newTitle.isNotBlank() && newTitle.length <= 100 && newTitle.none(Char::isISOControl))
                title.writeText(newTitle)
            }
            change(stage)
            require(stage.items().size <= StickerRules.MAX_STICKERS_PER_PACK)
            val version = stage.child("version")
            val last = if (version.isFile) version.readText().toLong() else target.child("title").lastModified()
            require(last in 0 until Long.MAX_VALUE)
            version.writeText(maxOf(last + 1, System.currentTimeMillis()).toString())
            checkpoint()
            if (!creating) check(target.renameTo(old))
            if (!stage.renameTo(target)) {
                if (!creating) check(old.renameTo(target))
                throw IOException()
            }
            old.deleteRecursively()
            return target
        } finally {
            stage.deleteRecursively()
        }
    }

    @Synchronized
    fun delete(dir: File) {
        require(StickerRules.isValidPackIdentifier(dir.name))
        val trash = File(dir.parentFile, ".deleted-" + dir.name)
        check(dir.renameTo(trash))
        check(trash.deleteRecursively())
    }
}
