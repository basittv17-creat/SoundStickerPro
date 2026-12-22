package pro

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.MatrixCursor
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

fun File.items(): List<File> =
    listFiles()?.filter { it.isFile && it.extension.equals("webp", ignoreCase = true) }
        ?.sortedBy { it.name }.orEmpty()

fun File.sound(): File = File(parentFile, nameWithoutExtension + ".opus")

class Packs : ContentProvider() {
    override fun onCreate() = true

    private fun validSound(file: File): Boolean {
        val duration = if (file.extension.equals("opus", true)) {
            StickerAssetInspector.opusDurationMs(file)
        } else {
            val extractor = MediaExtractor()
            val hasAacTrack = try {
                extractor.setDataSource(file.path)
                (0 until extractor.trackCount).any { index ->
                    extractor.getTrackFormat(index).getString("mime") == "audio/mp4a-latm"
                }
            } catch (_: Exception) {
                false
            } finally {
                extractor.release()
            }
            if (!hasAacTrack) return false
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.path)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } catch (_: Exception) {
                null
            } finally {
                retriever.release()
            }
        } ?: return false
        return StickerRules.isValidSoundFile(file, duration)
    }

    private fun packs(): List<File> = context!!.filesDir.listFiles().orEmpty().filter { dir ->
        val animated = dir.name.startsWith("v")
        val stickers = dir.items()
        dir.isDirectory &&
            dir.canonicalFile.parentFile == context!!.filesDir.canonicalFile &&
            StickerRules.isValidPackIdentifier(dir.name) &&
            File(dir, "title").isFile &&
            File(dir, "tray.png").isFile &&
            StickerRules.isValidPackSize(stickers.size) &&
            stickers.all { StickerRules.isValidStickerFile(it, animated) }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): MatrixCursor {
        val parts = uri.pathSegments
        require(parts.isNotEmpty() && parts[0] in setOf("metadata", "stickers")) {
            "Unknown provider path"
        }
        require(parts.size in 1..2) { "Invalid provider path" }

        val available = packs()
        return when (parts[0]) {
            "metadata" -> {
                val selected = if (parts.size == 1) available else available.filter { it.name == parts[1] }
                MatrixCursor(
                    arrayOf(
                        "sticker_pack_identifier",
                        "sticker_pack_name",
                        "sticker_pack_publisher",
                        "sticker_pack_icon",
                        "android_play_store_link",
                        "ios_app_store_link",
                        "sticker_pack_publisher_email",
                        "sticker_pack_publisher_website",
                        "sticker_pack_privacy_policy_website",
                        "sticker_pack_license_agreement_website",
                        "image_data_version",
                        "whatsapp_will_not_cache_stickers",
                        "animated_sticker_pack"
                    )
                ).apply {
                    selected.forEach { dir ->
                        val title = File(dir, "title")
                        addRow(
                            arrayOf<Any>(
                                dir.name,
                                title.readText().take(100),
                                "SoundSticker Pro",
                                "tray.png",
                                "",
                                "",
                                "",
                                "",
                                "",
                                "",
                                title.lastModified().toString(),
                                0,
                                if (dir.name.startsWith("v")) 1 else 0
                            )
                        )
                    }
                    setNotificationUri(context!!.contentResolver, uri)
                }
            }
            "stickers" -> {
                require(parts.size == 2) { "Sticker pack identifier is required" }
                val dir = available.singleOrNull { it.name == parts[1] }
                    ?: return MatrixCursor(
                        arrayOf(
                            "sticker_file_name",
                            "sticker_emoji",
                            "sticker_accessibility_text",
                            "sticker_sound_file_name"
                        )
                    )
                MatrixCursor(
                    arrayOf(
                        "sticker_file_name",
                        "sticker_emoji",
                        "sticker_accessibility_text",
                        "sticker_sound_file_name"
                    )
                ).apply {
                    dir.items().forEach { sticker ->
                        val sound = sticker.sound()
                        val metadata = StickerMetadataStore.read(sticker)
                        addRow(
                            arrayOf<Any>(
                                sticker.name,
                                metadata.emoji,
                                metadata.accessibilityText,
                                if (
                                    sound.isFile &&
                                    StickerRules.isSupportedSoundFileName(sound.name) &&
                                    validSound(sound)
                                ) {
                                    sound.name
                                } else {
                                    ""
                                }
                            )
                        )
                    }
                    setNotificationUri(context!!.contentResolver, uri)
                }
            }
            else -> error("Unsupported provider path")
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        val parts = uri.pathSegments
        require(mode == "r" && parts.size == 3 && parts[0] == "stickers_asset") {
            "Invalid sticker asset request"
        }
        val pack = packs().singleOrNull { it.name == parts[1] }
            ?: throw FileNotFoundException("Unknown sticker pack")
        val fileName = parts[2]
        val file = File(pack, fileName)
        val allowed = fileName == "tray.png" ||
            (StickerRules.isValidStickerFileName(fileName) && StickerRules.isValidStickerFile(file, pack.name.startsWith("v"))) ||
            (StickerRules.isSupportedSoundFileName(fileName) && validSound(file))
        require(allowed) { "Invalid sticker asset name" }

        if (!file.isFile || file.canonicalFile.parentFile != pack.canonicalFile) {
            throw FileNotFoundException("Sticker asset not found")
        }
        return AssetFileDescriptor(
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
            0,
            file.length()
        )
    }

    override fun getType(uri: Uri): String {
        val parts = uri.pathSegments
        if (parts.isEmpty()) throw IllegalArgumentException("Unknown URI: $uri")
        return when (parts[0]) {
            "metadata" -> if (parts.size == 1) {
                "vnd.android.cursor.dir/vnd.${uri.authority}.metadata"
            } else {
                "vnd.android.cursor.item/vnd.${uri.authority}.metadata"
            }
            "stickers" -> "vnd.android.cursor.dir/vnd.${uri.authority}.stickers"
            "stickers_asset" -> when (uri.lastPathSegment?.substringAfterLast('.')) {
                "opus" -> "audio/ogg"
                "m4a" -> "audio/mp4"
                "webp" -> "image/webp"
                "png" -> "image/png"
                else -> throw IllegalArgumentException("Unknown sticker asset URI: $uri")
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Not supported")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = throw UnsupportedOperationException("Not supported")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Not supported")
}
