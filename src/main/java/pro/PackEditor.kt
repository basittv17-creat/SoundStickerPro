package pro

import android.app.AlertDialog
import android.content.*
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.drawable.Animatable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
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

    fun publish(id: String, title: String? = null) {
        work({
            val saved = PackStore.edit(filesDir,id,title) { stage ->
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
            if (!replace) repo.setPack(p.id,id)
            saved
        }) { myStickers() }
    }

    if (replace) {
        if (packs.any { it.name == p.pack }) publish(p.pack) else msg(S.pack_limit)
        return
    }

    val matching = packs.filter { it.name.startsWith(prefix) }
    val linked = matching.firstOrNull {
        it.name == p.pack && it.items().size < StickerRules.MIN_STICKERS_PER_PACK
    }
    val partial = linked ?: matching.firstOrNull {
        it.items().size < StickerRules.MIN_STICKERS_PER_PACK
    }
    if (partial != null) {
        publish(partial.name)
        return
    }

    if (packs.size >= StickerRules.MAX_PACKS) {
        msg(S.auto_pack_limit)
        return
    }
    publish(PackNaming.nextId(filesDir,prefix),PackNaming.nextTitle(filesDir,s(S.auto_pack_name)))
}

fun Studio.myStickers() {
    clear("my-stickers")
    body.setBackgroundColor(0xfff7f5fb.toInt())
    label(s(S.my_stickers_card),24f)
    label(s(S.my_stickers_desc),14f)
    button(S.projects) { projectGallery() }

    work({
        synchronized(PackStore) {
            PackStore.list(filesDir).map { dir -> dir to dir.items() }
        }
    }) { packs ->
        if (packs.isEmpty()) {
            label(s(S.my_stickers_empty),15f)
            button(S.generate_stickers) { generateScreen() }
        } else {
            packs.forEach { (dir,items) ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12),dp(10),dp(12),dp(12))
                    background = GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = dp(18).toFloat()
                        setStroke(dp(1),0xffe6defa.toInt())
                    }
                }
                val heading = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    isFocusable = true
                    setPadding(dp(4),dp(4),dp(4),dp(8))
                }
                heading.addView(TextView(this).apply {
                    text = dir.displayTitle()
                    textSize = 17f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(0xff241943.toInt())
                },LinearLayout.LayoutParams(0,-2,1f))
                heading.addView(TextView(this).apply {
                    text = getString(S.pack_count,items.size)
                    textSize = 12f
                    setTextColor(0xff6d5b8c.toInt())
                })
                heading.setOnClickListener { pack(dir) }
                card.addView(heading)

                items.chunked(3).forEachIndexed { rowIndex,group ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER
                    }
                    group.forEachIndexed { columnIndex,file ->
                        val index = rowIndex * 3 + columnIndex
                        val meta = StickerMetadataStore.read(file)
                        val displayName = meta.name.ifBlank {
                            getString(S.sticker_default_name,index+1)
                        }
                        val cell = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER
                            isClickable = true
                            isFocusable = true
                            setPadding(dp(4),dp(4),dp(4),dp(4))
                            background = RippleDrawable(
                                android.content.res.ColorStateList.valueOf(0x226d28d9),
                                GradientDrawable().apply {
                                    setColor(0xfffaf9ff.toInt())
                                    cornerRadius = dp(13).toFloat()
                                },null
                            )
                        }
                        val iv = ImageView(this).apply {
                            scaleType = ImageView.ScaleType.CENTER_INSIDE
                            setPadding(dp(5),dp(5),dp(5),dp(5))
                            contentDescription = displayName
                            background = GradientDrawable().apply {
                                setColor(0xfff0ecfa.toInt())
                                cornerRadius = dp(11).toFloat()
                            }
                        }
                        cell.addView(iv,LinearLayout.LayoutParams(-1,dp(82)))
                        cell.addView(TextView(this).apply {
                            text = displayName
                            textSize = 12f
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            gravity = Gravity.CENTER
                            setTextColor(0xff34264f.toInt())
                            setPadding(0,dp(5),0,0)
                        },LinearLayout.LayoutParams(-1,-2))
                        cell.setOnClickListener { stickerActions(dir,file,index) }
                        row.addView(cell,LinearLayout.LayoutParams(0,-2,1f).apply {
                            if (columnIndex < group.lastIndex) marginEnd = dp(7)
                        })
                        thumbnail(iv,displayName) { image(file,96,true) }
                    }
                    card.addView(row,LinearLayout.LayoutParams(-1,-2).apply {
                        topMargin = dp(5)
                    })
                }
                if (items.isEmpty()) {
                    card.addView(TextView(this).apply {
                        text = s(S.my_stickers_empty)
                        textSize = 13f
                        setTextColor(0xff6d5b8c.toInt())
                    })
                }
                body.addView(card,LinearLayout.LayoutParams(-1,-2).apply {
                    topMargin = dp(10)
                })
            }
            button(S.generate_stickers) { generateScreen() }
        }
    }
}

private fun Studio.stickerActions(dir: File, sticker: File, index: Int) {
    val meta = StickerMetadataStore.read(sticker)
    val displayName = meta.name.ifBlank { getString(S.sticker_default_name,index+1) }
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18),dp(15),dp(18),dp(20))
        background = GradientDrawable().apply {
            setColor(Color.WHITE)
            setCornerRadii(FloatArray(8) { dp(22).toFloat() })
        }
    }
    panel.addView(View(this).apply {
        background = GradientDrawable().apply {
            setColor(0xffd8d1e8.toInt())
            cornerRadius = dp(3).toFloat()
        }
    },LinearLayout.LayoutParams(dp(38),dp(4)).apply {
        gravity = Gravity.CENTER
        bottomMargin = dp(13)
    })
    panel.addView(TextView(this).apply {
        text = displayName
        textSize = 18f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(0xff241943.toInt())
        setPadding(dp(3),0,dp(3),dp(13))
    })

    var sheet: AlertDialog? = null
    val actions = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }
    fun addAction(label: Int, glyph: String, tint: Int, action: () -> Unit) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(dp(5),dp(10),dp(5),dp(9))
            background = RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x226d28d9),
                GradientDrawable().apply {
                    setColor(0xfff7f4ff.toInt())
                    cornerRadius = dp(14).toFloat()
                },null
            )
            contentDescription = this@stickerActions.s(label)
            addView(TextView(this@stickerActions).apply {
                text = glyph
                textSize = 25f
                gravity = Gravity.CENTER
                setTextColor(tint)
            },LinearLayout.LayoutParams(-1,dp(34)))
            addView(TextView(this@stickerActions).apply {
                text = this@stickerActions.s(label)
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(0xff34264f.toInt())
                maxLines = 2
            },LinearLayout.LayoutParams(-1,-2))
            setOnClickListener {
                sheet?.dismiss()
                this@stickerActions.safe(action)
            }
        }
        actions.addView(item,LinearLayout.LayoutParams(0,dp(76),1f).apply {
            if (actions.childCount < 2) marginEnd = dp(8)
        })
    }
    addAction(S.edit_sticker,"✎",0xff6d28d9.toInt()) {
        editStickerName(dir,sticker,index)
    }
    addAction(S.share,"↗",0xff6d28d9.toInt()) {
        gallery(dir,sticker,true)
    }
    addAction(S.delete,"⌫",0xffc62828.toInt()) {
        confirm {
            work({
                PackStore.edit(filesDir,dir.name) { stage ->
                    val item = stage.child(sticker.name)
                    item.removeSounds()
                    StickerMetadataStore.delete(item)
                    check(item.delete())
                    stage.refreshTray()
                }
            }) { myStickers() }
        }
    }
    panel.addView(actions,LinearLayout.LayoutParams(-1,-2))
    sheet = dialog(AlertDialog.Builder(this).setView(panel))
    sheet?.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setGravity(Gravity.BOTTOM)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.attributes = window.attributes.apply { dimAmount = .32f }
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT)
    }
}

private fun Studio.editStickerName(dir: File, sticker: File, index: Int) {
    val current = StickerMetadataStore.read(sticker)
    val initial = current.name.ifBlank { getString(S.sticker_default_name,index+1) }
    name(initial,S.sticker_name) { updatedName ->
        work({
            PackStore.edit(filesDir,dir.name) { stage ->
                val target = stage.child(sticker.name)
                val latest = StickerMetadataStore.read(target)
                StickerMetadataStore.write(target,latest.copy(name=updatedName))
            }
        }) { myStickers() }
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
    if (items.size < StickerRules.MIN_STICKERS_PER_PACK) button(S.add_another) {
        if (dir.name.startsWith("v")) pick(1,"video/*","image/webp") else pick(1,"image/*")
    }
    if (items.isNotEmpty()) button(S.repair) {
        work({ PackStore.edit(filesDir,dir.name) { it.refreshTray() } }) { pack(it) }
    }
    button(S.home) { home() }
    items.forEachIndexed { index,file ->
        val meta = StickerMetadataStore.read(file)
        val voice = runCatching { file.voice() }.getOrNull()
        val attached = file.sound().exists() || file.aac().exists()
        if (attached && voice == null) label(s(S.remove_sound_hint))
        val iv = ImageView(this)
        body.addView(iv,-1,dp(150))
        thumbnail(iv,meta.name.ifBlank { meta.accessibilityText }) { image(file,224,true) }
        button("${index+1} · ${meta.name.ifBlank { getString(S.sticker_default_name,index+1) }} · ${meta.emoji}") {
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
                            val updated = StickerMetadata(emoji.text.toString().trim(),desc.text.toString().trim(),meta.name).checked()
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
