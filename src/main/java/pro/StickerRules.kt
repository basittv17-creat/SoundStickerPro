package pro

import java.io.File

/**
 * Shared validation rules for sticker packs and sound assets.
 * Keep these limits aligned with the official WhatsApp Android sticker contract.
 */
object StickerRules {
    const val MIN_STICKERS_PER_PACK = 3
    const val MAX_STICKERS_PER_PACK = 30
    const val MAX_SOUND_FILE_NAME_LENGTH = 128
    const val MAX_SOUND_BYTES = 256_000L
    const val MAX_SOUND_DURATION_MS = 10_000L
    const val MAX_STATIC_WEBP_BYTES = 100_000L
    const val MAX_ANIMATED_WEBP_BYTES = 500_000L

    private val packId = Regex("[av][0-9]{1,20}")
    private val stickerFile = Regex("[0-9]{1,20}\\.webp")

    fun isValidPackIdentifier(value: String): Boolean = packId.matches(value)

    fun isValidPackSize(count: Int): Boolean =
        count in MIN_STICKERS_PER_PACK..MAX_STICKERS_PER_PACK

    fun isValidStickerFileName(value: String): Boolean =
        value.length <= MAX_SOUND_FILE_NAME_LENGTH && stickerFile.matches(value)

    fun isSupportedSoundFileName(value: String?): Boolean {
        if (value.isNullOrBlank() || value.length > MAX_SOUND_FILE_NAME_LENGTH) return false
        if ('/' in value || '\\' in value || ".." in value) return false
        return value.endsWith(".opus", ignoreCase = true) ||
            value.endsWith(".m4a", ignoreCase = true)
    }

    fun isValidSoundFile(file: File, durationMs: Long): Boolean =
        file.isFile &&
            isSupportedSoundFileName(file.name) &&
            file.length() in 1L..MAX_SOUND_BYTES &&
            durationMs in 1L..MAX_SOUND_DURATION_MS
}
