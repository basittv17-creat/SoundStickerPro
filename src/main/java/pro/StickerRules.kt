package pro

import java.io.File

/**
 * Shared validation rules for sticker packs and sound assets.
 * Keep these limits aligned with the official WhatsApp Android sticker contract.
 */
object StickerRules {
    const val MAX_PACKS = 10
    const val SIDE = 512
    const val TRAY_SIDE = 96
    const val MAX_TRAY_BYTES = 50_000L
    const val MAX_CLIP_MS = 10_000
    const val MAX_SOURCE_MS = 3_600_000
    const val MAX_FRAMES = 240
    const val MIN_FRAME_MS = 8
    const val MAX_IMAGE_BYTES = 64L * 1024 * 1024
    const val MAX_VIDEO_BYTES = 512L * 1024 * 1024
    const val MAX_AUDIO_BYTES = 64L * 1024 * 1024
    const val MIN_STICKERS_PER_PACK = 3
    const val MAX_STICKERS_PER_PACK = 30
    const val MAX_SOUND_FILE_NAME_LENGTH = 128
    const val MAX_SOUND_BYTES = 256L * 1024L
    const val MAX_SOUND_DURATION_MS = MAX_CLIP_MS.toLong()
    const val MAX_STATIC_WEBP_BYTES = 100_000L
    const val MAX_ANIMATED_WEBP_BYTES = 500_000L

    const val STICKER_CANVAS_SIZE = SIDE
    const val MIN_ANIMATION_FRAME_DURATION_MS = MIN_FRAME_MS.toLong()
    const val MAX_ANIMATION_DURATION_MS = MAX_CLIP_MS.toLong()
    const val MAX_TRAY_ICON_BYTES = MAX_TRAY_BYTES
    const val TRAY_ICON_SIZE = TRAY_SIDE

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
        if (!value.matches(Regex("[a-zA-Z0-9_-][a-zA-Z0-9_.-]*"))) return false
        return value.endsWith(".opus", ignoreCase = true) ||
            value.endsWith(".m4a", ignoreCase = true)
    }

    fun isValidSoundFile(file: File, durationMs: Long): Boolean {
        if (!file.isFile || !isSupportedSoundFileName(file.name)) return false
        if (file.length() !in 1L..MAX_SOUND_BYTES || durationMs !in 1L..MAX_SOUND_DURATION_MS) return false
        return when (file.extension.lowercase()) {
            "opus" -> (StickerAssetInspector.opusDurationMs(file) ?: return false) in 1L..MAX_SOUND_DURATION_MS
            "m4a" -> StickerAssetInspector.isM4aContainer(file)
            else -> false
        }
    }

    fun isValidStickerFile(file: File, animated: Boolean): Boolean =
        StickerAssetInspector.isValidStickerFile(file, animated)
}
