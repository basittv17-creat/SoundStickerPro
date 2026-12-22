package pro

import android.app.AlertDialog
import android.content.*
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.net.Uri
import android.provider.MediaStore
import android.widget.ImageView
import com.soundsticker.studio.R.string as S
import java.io.File
import java.nio.ByteBuffer

enum class Export { PREVIEW, PACK, PROJECT, REPLACE }

private data class Rendered(val image: ByteArray, val sound: ByteArray?, val animated: Boolean)

fun Studio.export(p: EditorProject, action: Export, title: String = "") {
    if (p.layers.none { it.visual && it.visible }) { msg(S.need_image); return }
    work({
        val image = exportImage(p.scene())
        Rendered(image,renderAudio(p.layers),Webp.parse(image).animated)
    },{ if (it is IllegalArgumentException || it is IllegalStateException) msg(S.unsupported) else report(it) }) { out ->
        when (action) {
            Export.PREVIEW -> preview(out)
            Export.PROJECT -> work({
                val voice = out.sound?.let { File.createTempFile("rendered",".opus",cacheDir) }
                try {
                    if (voice != null) voice.atomic { stream -> stream.write(checkNotNull(out.sound)) }
                    importProject(null,title,meta=p.metadata,voice=voice) { it.writeBytes(out.image) }
                } finally { voice?.delete() }
            }) { openProject(it.id) }
            else -> saveTo(p,out,action == Export.REPLACE)
        }
    }
}

private fun Studio.preview(out: Rendered) {
    work({ ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(out.image))) }) { drawable ->
        val view = ImageView(this).apply {
            contentDescription = s(S.preview)
            setImageDrawable(drawable)
            adjustViewBounds = true
            minimumHeight = dp(260)
        }
        if (out.animated && drawable !is Animatable) throw UnsupportedMedia()
        val builder = AlertDialog.Builder(this).setView(view).setPositiveButton(S.close,null)
        if (out.animated || out.sound != null) builder.setNeutralButton(S.replay,null)
        val d = dialog(builder)
        fun start() {
            val animation = drawable as? Animatable
            animation?.stop()
            if (out.sound == null) animation?.start() else play(out.sound) { animation?.start() }
        }
        view.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) = Unit
            override fun onViewDetachedFromWindow(v: android.view.View) {
                (drawable as? Animatable)?.stop()
                stopAudio()
            }
        })
        d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { safe { start() } }
        start()
    }
}

private fun Studio.saveTo(p: EditorProject, out: Rendered, replace: Boolean) {
    val prefix = if (out.animated) "v" else "a"
    val packs = PackStore.list(filesDir)
    val matching = packs.filter { it.name.startsWith(prefix) && (replace ||
        it.items().size < StickerRules.MAX_STICKERS_PER_PACK) }
    fun publish(id: String, title: String? = null) {
        work({
            PackStore.edit(filesDir,id,title) { stage ->
                var stamp = System.currentTimeMillis()
                if (!replace) while (stage.child("$stamp.webp").exists()) stamp++
                val file = stage.child(if (replace) p.original else "$stamp.webp")
                if (replace) require(file.isFile) else require(!file.exists())
                val meta = if (replace) StickerMetadataStore.checked(file) else p.metadata
                file.writeBytes(out.image)
                file.removeSounds()
                out.sound?.let { file.sound().writeBytes(it) }
                StickerMetadataStore.write(file,meta)
                validateSticker(file,out.animated)
                stage.refreshTray()
            }
        }) { pack(it) }
    }
    if (matching.any { it.name == p.pack }) { publish(p.pack); return }
    if (replace) { msg(S.pack_limit); return }
    if (p.pack.isNotBlank()) msg(S.pack_limit)
    val names = matching.map { it.displayTitle() }.toMutableList()
    if (packs.size < StickerRules.MAX_PACKS) names += s(S.new_pack)
    if (names.isEmpty()) { msg(S.pack_limit); return }
    choose(s(S.save_pack),names) {
        if (it == matching.size) name(title=S.pack_name) { title -> publish(prefix+System.currentTimeMillis(),title) }
        else publish(matching[it].name)
    }
}

fun Studio.pack(dir: File) {
    clear("pack")
    packId = dir.name
    val items = dir.items()
    label(dir.displayTitle(),22f)
    if (runCatching { dir.title() }.isFailure) label(s(S.damaged_pack))
    label(s(if (dir.name.startsWith("v")) S.animated_pack else S.static_pack)+" · "+items.size)
    if (!StickerRules.isValidPackSize(items.size)) label(s(S.minimum))
    else {
        label(s(S.wa_note),14f)
        val options = listOf(S.whatsapp to "com.whatsapp",S.business to "com.whatsapp.w4b")
        val buttons = options.mapIndexed { i,(label,pkg) ->
            button(label) {
                // Revalidate immediately before handing the current pack to either client.
                work({
                    synchronized(PackStore) {
                        validatePack(dir)
                        dir.title()
                    }
                }, { msg(S.pack_invalid) }) { title ->
                    val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").setPackage(pkg)
                        .putExtra("sticker_pack_id",dir.name)
                        .putExtra("sticker_pack_name",title)
                        .putExtra("sticker_pack_authority","$packageName.packs")
                    if (intent.resolveActivity(packageManager) == null) msg(S.wa_error)
                    else runCatching { startActivityForResult(intent,41+i) }.onFailure { msg(S.wa_error) }
                }
            }.apply { isEnabled = false; alpha = .45f }
        }
        work({ validatePack(dir) },{ msg(S.pack_invalid) }) {
            buttons.forEach { it.isEnabled = true; it.alpha = 1f }
        }
    }
    if (items.size < StickerRules.MAX_STICKERS_PER_PACK) button(S.add_another) {
        if (dir.name.startsWith("v")) pick(1,"video/*","image/webp") else pick(1,"image/*")
    }
    if (items.isNotEmpty()) button(S.repair) {
        work({ PackStore.edit(filesDir,dir.name) { it.refreshTray() } }) { pack(it) }
    }
    button(S.rename) { name(dir.displayTitle(),S.pack_name) { title ->
        work({ PackStore.edit(filesDir,dir.name,title) {} }) { pack(it) }
    } }
    button(S.home) { home() }
    items.forEachIndexed { index,file ->
        val meta = StickerMetadataStore.read(file)
        val voice = runCatching { file.voice() }.getOrNull()
        val attached = file.sound().exists() || file.aac().exists()
        if (attached && voice == null) label(s(S.remove_sound_hint))
        val iv = ImageView(this)
        body.addView(iv,-1,dp(150))
        thumbnail(iv,meta.accessibilityText) { image(file,224,true) }
        button("${index+1} · ${meta.emoji} · ${meta.accessibilityText}") {
            choose(s(S.details),listOf(S.preview,S.details,S.copy,S.gallery,S.share,S.delete).map(::s)) { action ->
                when (action) {
                    0 -> work({
                        validateSticker(file,dir.name.startsWith("v"))
                        Rendered(file.readBytes(),voice?.readBytes(),dir.name.startsWith("v"))
                    }) { preview(it) }
                    1 -> Form().run {
                        val emoji = field(S.emoji,meta.emoji)
                        val desc = field(S.description,meta.accessibilityText)
                        show(S.details) {
                            val updated = StickerMetadata(emoji.text.toString().trim(),desc.text.toString().trim()).checked()
                            work({ PackStore.edit(filesDir,dir.name) { stage ->
                                StickerMetadataStore.write(stage.child(file.name),updated)
                            } }) { pack(it) }
                        }
                    }
                    2 -> work({
                        if (attached && voice == null) throw InvalidSound()
                        importProject(null,dir.displayTitle(),dir.name,file.name,meta,voice=voice) {
                            StorageGuard.copyFile(file,it,StickerRules.MAX_ANIMATED_WEBP_BYTES)
                        }
                    }) { openProject(it.id) }
                    3,4 -> gallery(dir,file,action == 4)
                    else -> confirm {
                        work({ PackStore.edit(filesDir,dir.name) { stage ->
                            val item = stage.child(file.name)
                            item.removeSounds()
                            StickerMetadataStore.delete(item)
                            check(item.delete())
                            stage.refreshTray()
                        } }) { pack(it) }
                    }
                }
            }
        }
        if (attached) button(S.remove_voice) {
            confirm(S.remove_voice_confirm,S.remove_voice) {
                work({ PackStore.edit(filesDir,dir.name) { it.child(file.name).removeSounds() } }) { pack(it) }
            }
        }
        if (voice != null) {
            button(S.play) { work({ validateSound(voice); voice.readBytes() }) { play(it) } }
            button(S.stop) { stopAudio() }
        }
    }
    button(s(S.delete)+" · "+dir.displayTitle()) { confirm { work({ PackStore.delete(dir) }) { home() } } }
}

private fun Studio.gallery(dir: File, sticker: File, share: Boolean) {
    if (share) {
        val hasSound = sticker.sound().exists() || sticker.aac().exists()
        val voice = runCatching { sticker.voice() }.getOrNull()
        if (hasSound) {
            if (voice == null) {
                msg(S.remove_sound_hint)
                return
            }
            choose(s(S.share),listOf(S.whatsapp,S.business).map(::s)) { index ->
                val pkg = if (index == 0) "com.whatsapp" else "com.whatsapp.w4b"
                work({
                    synchronized(PackStore) {
                        validatePack(dir)
                        require(sticker.parentFile == dir && sticker.isFile)
                        validateSound(checkNotNull(sticker.voice()))
                        dir.title()
                    }
                }, { msg(S.pack_invalid) }) { title ->
                    val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK").setPackage(pkg)
                        .putExtra("sticker_pack_id",dir.name)
                        .putExtra("sticker_pack_name",title)
                        .putExtra("sticker_pack_authority","$packageName.packs")
                    if (intent.resolveActivity(packageManager) == null) msg(S.wa_error)
                    else runCatching { startActivityForResult(intent,41+index) }.onFailure { msg(S.wa_error) }
                }
            }
            return
        }
    }
    work({
        require(sticker.isFile && sticker.length() in 1..StickerRules.MAX_ANIMATED_WEBP_BYTES)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME,sticker.name)
            put(MediaStore.MediaColumns.MIME_TYPE,"image/webp")
            put(MediaStore.MediaColumns.RELATIVE_PATH,android.os.Environment.DIRECTORY_PICTURES+"/SoundSticker Pro")
            put(MediaStore.MediaColumns.IS_PENDING,1)
        }
        val uri = checkNotNull(contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values))
        try {
            checkNotNull(contentResolver.openOutputStream(uri,"w")).use { out ->
                sticker.inputStream().use { input ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        checkpoint()
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) throw java.io.IOException()
                        out.write(buffer,0,count)
                    }
                }
            }
            checkpoint()
            check(contentResolver.update(uri,ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING,0) },null,null) == 1)
            uri
        } catch (failure: Throwable) {
            contentResolver.delete(uri,null,null)
            throw failure
        }
    }) { uri ->
        if (share) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/webp"
                putExtra(Intent.EXTRA_STREAM,uri)
                clipData = ClipData.newUri(contentResolver,s(S.sticker),uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent,s(S.share)))
        } else msg(S.saved)
    }
}
