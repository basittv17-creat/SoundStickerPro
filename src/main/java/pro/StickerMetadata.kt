package pro

import java.io.File
import java.util.Properties

data class StickerMetadata(val emoji: String = "😊", val accessibilityText: String = "Sound sticker", val name: String = "") {
    fun tags(): List<String> {
        require(emoji.length in 1..16)
        val result = mutableListOf<String>()
        var at = 0
        fun next() = if (at < emoji.length) emoji.codePointAt(at) else -1
        fun consume() { at += Character.charCount(next()) }
        while (at < emoji.length) {
            if (next() in listOf(32,44)) { consume(); continue }
            val start = at
            do {
                if (at != start) consume()
                val cp = next()
                require(cp in 0x1f000..0x1faff || cp in 0x2600..0x27bf || cp in 0x2300..0x23ff ||
                    cp in listOf(0x2764,0x2b50,0x2b55,0xa9,0xae,0x2122))
                consume()
                if (cp in 0x1f1e6..0x1f1ff && next() in 0x1f1e6..0x1f1ff) consume()
                if (next() == 0xfe0f) consume()
                if (next() in 0x1f3fb..0x1f3ff) consume()
            } while (next() == 0x200d)
            result += emoji.substring(start,at)
        }
        require(result.size in 1..3)
        return result
    }

    fun checked(): StickerMetadata {
        tags()
        require(accessibilityText.isNotBlank() && accessibilityText.length <= 80 &&
            accessibilityText.none(Char::isISOControl))
        require(name.length <= 80 && name.none(Char::isISOControl))
        return this
    }
}

object StickerMetadataStore {
    private fun sidecar(sticker: File): File {
        require(StickerRules.isValidStickerFileName(sticker.name))
        val parent = checkNotNull(sticker.parentFile)
        parent.child(sticker.name)
        return parent.child(sticker.nameWithoutExtension + ".meta")
    }

    fun checked(sticker: File): StickerMetadata {
        val file = sidecar(sticker)
        if (!file.exists()) return StickerMetadata()
        require(file.isFile && file.length() in 1..4096)
        val properties = Properties()
        file.inputStream().use(properties::load)
        return StickerMetadata(checkNotNull(properties.getProperty("emoji")),
            checkNotNull(properties.getProperty("accessibilityText")), properties.getProperty("name", "")).checked()
    }

    fun read(sticker: File) = runCatching { checked(sticker) }.getOrDefault(StickerMetadata())

    fun write(sticker: File, metadata: StickerMetadata) {
        require(sticker.isFile)
        metadata.checked()
        val properties = Properties().apply {
            setProperty("emoji",metadata.emoji)
            setProperty("accessibilityText",metadata.accessibilityText)
            setProperty("name",metadata.name)
        }
        sidecar(sticker).atomic { properties.store(it,"SoundSticker Pro") }
    }

    fun delete(sticker: File) = sidecar(sticker).delete()
}
