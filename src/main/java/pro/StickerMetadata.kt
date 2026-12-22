package pro

import java.io.File
import java.util.Properties

data class StickerMetadata(
    val emoji: String = "😊",
    val accessibilityText: String = "Sound sticker"
)

/** Small sidecar metadata store; never changes the sticker image itself. */
object StickerMetadataStore {
    private fun sidecar(sticker: File): File {
        require(sticker.extension.equals("webp", ignoreCase = true))
        return File(sticker.parentFile, sticker.nameWithoutExtension + ".meta")
    }

    fun read(sticker: File): StickerMetadata {
        val file = sidecar(sticker)
        if (!file.isFile || file.canonicalFile.parentFile != sticker.canonicalFile.parentFile) {
            return StickerMetadata()
        }
        val properties = Properties()
        runCatching { file.inputStream().use(properties::load) }
        return StickerMetadata(
            emoji = properties.getProperty("emoji", "😊").take(16).ifBlank { "😊" },
            accessibilityText = properties.getProperty("accessibilityText", "Sound sticker")
                .take(80).ifBlank { "Sticker" }
        )
    }

    fun write(sticker: File, metadata: StickerMetadata) {
        require(sticker.extension.equals("webp", ignoreCase = true) && sticker.isFile)
        val emoji = metadata.emoji.trim()
        val description = metadata.accessibilityText.trim()
        require(emoji.isNotEmpty() && emoji.length <= 16 && emoji.none { it.isISOControl() }) {
            "Enter one or more emoji (up to 16 characters)"
        }
        require(description.isNotEmpty() && description.length <= 80 && description.none { it.isISOControl() }) {
            "Description must contain 1–80 characters"
        }
        val target = sidecar(sticker)
        require(target.canonicalFile.parentFile == sticker.canonicalFile.parentFile)
        val temp = File(target.parentFile, target.name + ".tmp")
        val properties = Properties().apply {
            setProperty("emoji", emoji)
            setProperty("accessibilityText", description)
        }
        temp.outputStream().buffered().use { properties.store(it, "SoundSticker Pro sticker metadata") }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            check(temp.delete()) { "Could not finish saving sticker metadata" }
        }
    }

    fun delete(sticker: File): Boolean = sidecar(sticker).delete()
}
