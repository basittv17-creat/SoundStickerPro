package pro

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Binder
import android.content.pm.ApplicationInfo
import android.util.Log
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

fun File.items(): List<File> = checkNotNull(listFiles())
    .filter { it.isFile && it.extension.equals("webp",true) }.sortedBy { it.name }

fun File.sound(): File = checkNotNull(parentFile).child("$nameWithoutExtension.opus")
fun File.aac(): File = checkNotNull(parentFile).child("$nameWithoutExtension.m4a")
fun File.voice(): File? = listOf(sound(),aac()).filter { it.isFile }.let {
    require(it.size <= 1)
    it.firstOrNull()
}

fun File.removeSounds() {
    require(StickerRules.isValidStickerFileName(name))
    for (asset in listOf(sound(),aac())) if (asset.exists()) check(asset.delete())
}

fun File.displayTitle() = runCatching { title() }.getOrDefault(name)

fun File.title(): String {
    val title = child("title")
    require(title.length() in 1..512)
    return title.readText().also { require(it.isNotBlank() && it.length <= 128 && it.none(Char::isISOControl)) }
}

fun File.version() = child("version").let {
    if (it.isFile && it.length() in 1..20) it.readText().toLong().toString() else child("title").lastModified().toString()
}

fun File.refreshTray() {
    val file = items().firstOrNull()
    val tray = child("tray.png")
    if (file == null) {
        tray.delete()
        return
    }
    image(file,StickerRules.TRAY_SIDE,true).consumed { b ->
        require(b.width == StickerRules.TRAY_SIDE && b.height == StickerRules.TRAY_SIDE)
        tray.atomic { check(b.compress(Bitmap.CompressFormat.PNG,100,it)) }
    }
}

fun validateSticker(sticker: File, animated: Boolean) {
    require(StickerRules.isValidStickerFileName(sticker.name))
    checkNotNull(sticker.parentFile).child(sticker.name)
    require(sticker.length() in 1..StickerRules.MAX_ANIMATED_WEBP_BYTES)
    val info = Webp.validate(sticker.readBytes(),animated)
    StickerMetadataStore.checked(sticker)
    sticker.voice()?.let(::validateSound)
    if (animated) {
        val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(sticker))
        require(drawable is AnimatedImageDrawable)
        drawable.stop()
        Animation(info).use { it.frame(info.duration-1).recycle() }
    } else image(sticker).consumed { require(it.width == StickerRules.SIDE && it.height == StickerRules.SIDE) }
}

fun validatePack(dir: File) {
    require(StickerRules.isValidPackIdentifier(dir.name))
    dir.title()
    val items = dir.items()
    require(StickerRules.isValidPackSize(items.size))
    validateTray(dir)
    items.forEach { checkpoint(); validateSticker(it,dir.name.startsWith("v")) }
}

private fun validateTray(dir: File) {
    val tray = dir.child("tray.png")
    require(tray.length() in 1..StickerRules.MAX_TRAY_BYTES)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(tray.path,bounds)
    require(bounds.outMimeType == "image/png" && bounds.outWidth == StickerRules.TRAY_SIDE &&
        bounds.outHeight == StickerRules.TRAY_SIDE)
    image(tray).recycle()
}

class Packs : ContentProvider() {
    override fun onCreate() = true

    /**
     * Debug-only provider tracing. WhatsApp sound support can only be diagnosed if
     * we know whether the client requested the optional sound column and opened its
     * matching asset URI. Never log user media bytes or content.
     */
    private fun traceProvider(event: String, uri: Uri, detail: String = "") {
        val ctx = context ?: return
        if (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val caller = runCatching {
            ctx.packageManager.getPackagesForUid(Binder.getCallingUid())
                ?.joinToString(",").takeUnless { it.isNullOrBlank() } ?: "uid:${Binder.getCallingUid()}"
        }.getOrDefault("unknown")
        Log.i("SoundStickerPacks", "$event caller=$caller path=${uri.path} $detail")
    }

    private fun parts(uri: Uri): List<String> {
        require(uri.authority == context!!.packageName + ".packs" && uri.scheme == "content")
        val parts = uri.pathSegments
        require(parts.isNotEmpty())
        when (parts.first()) {
            "metadata" -> require(parts.size in 1..2)
            "stickers" -> require(parts.size == 2)
            "stickers_asset" -> {
                require(parts.size == 3)
                val name = parts[2]
                require(name == "tray.png" || StickerRules.isValidStickerFileName(name) ||
                    StickerRules.isSupportedSoundFileName(name))
            }
            else -> throw IllegalArgumentException()
        }
        if (parts.size > 1) require(StickerRules.isValidPackIdentifier(parts[1]))
        return parts
    }

    // Check complete pack membership before advertising any of its assets.
    // Cache only successful validation. Edits always change the version.
    private val verified = mutableMapOf<String,String>()

    private fun available(id: String?) = PackStore.list(context!!.filesDir).filter { dir ->
        (id == null || id == dir.name) && runCatching {
            val items = dir.items()
            require(StickerRules.isValidPackSize(items.size))
            val fingerprint = buildString {
                append(dir.version())
                for (entry in checkNotNull(dir.listFiles()).sortedBy { it.name }) {
                    require(entry.canonicalFile == File(dir.canonicalFile,entry.name))
                    append('|').append(entry.name).append('/').append(entry.length())
                        .append('/').append(entry.lastModified())
                }
            }
            if (verified[dir.name] != fingerprint) {
                dir.title()
                validateTray(dir)
                items.forEach { item ->
                    require(StickerRules.isValidStickerFileName(item.name))
                    require(item.length() in 1..StickerRules.MAX_ANIMATED_WEBP_BYTES)
                    Webp.validate(item.readBytes(),dir.name.startsWith("v"))
                    StickerMetadataStore.checked(item)
                    item.voice()?.let(::validateSound)
                }
                if (verified.size >= StickerRules.MAX_PACKS) verified.clear()
                verified[dir.name] = fingerprint
            }
            true
        }.getOrDefault(false)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor = synchronized(PackStore) {
        traceProvider("query",uri,"projection=${projection?.joinToString(",") ?: "*"}")
        try {
            val parts = parts(uri)
            val packs = available(parts.getOrNull(1))
            val cursor = when (parts[0]) {
                "metadata" -> MatrixCursor(arrayOf(
                    "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
                    "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email",
                    "sticker_pack_publisher_website", "sticker_pack_privacy_policy_website",
                    "sticker_pack_license_agreement_website","image_data_version",
                    "whatsapp_will_not_cache_stickers","animated_sticker_pack"
                )).apply {
                    packs.forEach { d ->
                        addRow(arrayOf<Any>(d.name,d.title(),"SoundSticker Pro","tray.png","","","","",
                            POLICY,"",d.version(),0,if (d.name.startsWith("v")) 1 else 0))
                    }
                }
                "stickers" -> MatrixCursor(arrayOf("sticker_file_name","sticker_emoji",
                    "sticker_accessibility_text","sticker_sound_file_name")).apply {
                    packs.singleOrNull()?.items()?.forEach { file ->
                        val metadata = StickerMetadataStore.checked(file)
                        val voice = file.voice()
                        addRow(arrayOf(file.name,metadata.tags().joinToString(","),metadata.accessibilityText,
                            voice?.name.orEmpty()))
                    }
                }
                else -> throw IllegalArgumentException()
            }
            cursor.apply { setNotificationUri(context!!.contentResolver,uri) }
            traceProvider("query-result",uri,"rows=${cursor.count} columns=${cursor.columnNames.joinToString(",")}")
            cursor
        } catch (failure: Throwable) {
            traceProvider("query-failed",uri,"error=${failure.javaClass.simpleName}")
            throw failure
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor = synchronized(PackStore) {
        traceProvider("openAssetFile",uri,"mode=$mode")
        try {
            val parts = parts(uri)
            require(mode == "r" && parts.first() == "stickers_asset")
            val dir = available(parts[1]).singleOrNull() ?: throw FileNotFoundException()
            val file = dir.child(parts[2])
            if (!file.isFile || (file.name != "tray.png" && dir.items().none { it == file || it.voice() == file }))
                throw FileNotFoundException()
            // Validate the requested asset again under the same lock as pack replacement.
            when (file.extension.lowercase()) {
                "opus", "m4a" -> validateSound(file)
                "webp" -> require(file.length() in 1..(if (dir.name.startsWith("v"))
                    StickerRules.MAX_ANIMATED_WEBP_BYTES else StickerRules.MAX_STATIC_WEBP_BYTES))
                "png" -> require(file.name == "tray.png" && file.length() in 1..StickerRules.MAX_TRAY_BYTES)
                else -> throw FileNotFoundException()
            }
            val descriptor = ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
            traceProvider("asset-opened",uri,"bytes=${file.length()} mime=${getType(uri)}")
            AssetFileDescriptor(descriptor,0,file.length())
        } catch (failure: Throwable) {
            traceProvider("asset-failed",uri,"error=${failure.javaClass.simpleName}")
            throw failure
        }
    }

    override fun getType(uri: Uri): String {
        val parts = parts(uri)
        return when (parts.first()) {
            "metadata" -> "vnd.android.cursor." + (if (parts.size == 1) "dir" else "item") +
                "/vnd.${uri.authority}.metadata"
            "stickers" -> "vnd.android.cursor.dir/vnd.${uri.authority}.stickers"
            else -> when (parts.last().substringAfterLast('.').lowercase()) {
                "opus" -> "audio/ogg"
                "m4a" -> "audio/mp4"
                "webp" -> "image/webp"
                "png" -> "image/png"
                else -> throw IllegalArgumentException()
            }
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}

const val POLICY = "https://github.com/basittv17-creat/SoundStickerPro/blob/main/PRIVACY_POLICY.md"
