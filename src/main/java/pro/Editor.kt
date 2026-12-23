package pro

import android.app.AlertDialog
import android.graphics.*
import android.widget.*
import com.soundsticker.studio.R.string as S
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

fun Studio.home() {
    clear("home")
    body.setPadding(dp(4),dp(12),dp(4),dp(28))
    body.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = android.view.Gravity.CENTER
        setPadding(dp(12),dp(18),dp(12),dp(22))
        addView(ImageView(this@home).apply {
            setImageDrawable(applicationInfo.loadIcon(packageManager)); contentDescription = s(S.app_name)
        },dp(76),dp(76))
        addView(TextView(this@home).apply {
            text=s(S.app_name); textSize=27f; typeface=Typeface.DEFAULT_BOLD
            gravity=android.view.Gravity.CENTER; setTextColor(0xff25004b.toInt())
            setPadding(0,dp(10),0,dp(2))
        },-1,-2)
        addView(TextView(this@home).apply {
            text=s(S.home_tagline); textSize=14f; gravity=android.view.Gravity.CENTER
            setTextColor(0xff66557f.toInt())
        },-1,-2)
    },-1,-2)
    homeActionCard(s(S.my_stickers_card),s(S.my_stickers_desc),"▣",0xff6500d8.toInt()) { projectGallery() }
    homeActionCard(s(S.generate_stickers),s(S.generate_desc),"✦",0xffffbe2e.toInt(),true) { generateScreen() }
}

fun Studio.projectGallery(page: Int = 0) {
    clear("gallery")
    label(s(S.projects),22f)
    button(S.blank) { name { title -> work({ repo.create(title) }) { openProject(it.id) } } }
    button(S.home) { home() }
    work({ repo.list() }) { projects ->
        if (projects.isEmpty()) label(s(S.empty))
        val offset = (page * 12).coerceAtMost((projects.lastIndex.coerceAtLeast(0)/12)*12)
        if (offset > 0) button(S.back) { projectGallery(offset/12-1) }
        projects.drop(offset).take(12).forEach { p ->
            val iv = ImageView(this)
            body.addView(iv,-1,dp(112))
            thumbnail(iv,p.name) { Composition(p.withLegacyAnimations().scene()).use { it.render(size=160) } }
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(p.updatedAt))
            label(s(S.edited)+" · "+date,14f)
            button(p.name+" · "+p.layers.size+" "+s(S.layers)) {
                if (p.layers.any { it.kind == LayerKind.VIDEO_FRAME && it.motion }) videoEditor(p.id)
                else openProject(p.id)
            }
            button(s(S.rename)+" · "+p.name) { name(p.name) { title ->
                work({ repo.rename(p.id,title) }) { projectGallery() }
            } }
            button(s(S.delete)+" · "+p.name) { confirm { work({ check(repo.delete(p.id)) }) { projectGallery() } } }
        }
        val savedPacks = PackStore.list(filesDir)
        if (savedPacks.isNotEmpty()) {
            label(s(S.my_sticker_packs),21f)
            savedPacks.forEach { d ->
                val type=s(if(d.name.startsWith("v")) S.animated_pack else S.static_pack)
                button("${d.displayTitle()} · $type · ${d.items().size}/${StickerRules.MAX_STICKERS_PER_PACK}") { pack(d) }
            }
        }
        if (offset+12 < projects.size) button(S.next) { projectGallery(offset/12+1) }
    }
}

fun Studio.thumbnail(iv: ImageView, title: String, load: () -> Bitmap) {
    iv.contentDescription = title
    iv.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: android.view.View) = Unit
        override fun onViewDetachedFromWindow(v: android.view.View) {
            iv.setImageDrawable(null)
        }
    })
    Studio.worker.execute {
        if (!isDestroyed && iv.parent != null) {
            val result = runCatching(load).getOrNull()
            runOnUiThread {
                if (iv.parent == null || isDestroyed) result?.recycle()
                else if (result == null) iv.contentDescription = s(S.missing)
                else iv.setImageBitmap(result)
            }
        }
    }
}

private class Board(val p: EditorProject, val images: Map<String,Bitmap>?) : AutoCloseable {
    override fun close() { images?.values?.forEach(Bitmap::recycle) }
}

fun Studio.openProject(id: String, change: (() -> EditorProject?)? = null) {
    fun failed(error: Throwable) {
        report(error)
        if (change != null) openProject(id) else home()
    }
    work({
        val p = checkNotNull(if (change != null) change() else repo.load(id)).withLegacyAnimations()
        Board(p,runCatching { Composition(p.scene()).use { it.first() } }.getOrNull())
    },::failed,persist = change != null) { board ->
        val p = board.p
        clear("editor")
        projectId = id
        label(p.name,22f)
        label(s(if (board.images == null) S.missing else S.autosaved),14f)
        if (board.images == null) button(S.retry) { openProject(id) }
        val list = p.layers
        if (list.none { it.id == selected }) selected = list.lastOrNull()?.id
        lateinit var current: Button
        val canvas = ProjectCanvasView(this,p.scene(),board.images.orEmpty(),selected,{ hit ->
            selected = hit.id
            current.text = getString(S.selected,layerTitle(hit))
        }) { next -> saveLayers(p,next.filter { it.kind != LayerKind.BACKGROUND }) }
        body.addView(canvas,-1,dp(300))
        list.find { it.id == selected }?.let { l ->
            current = button(getString(S.selected,layerTitle(l))) {
                layerMenu(p,list.single { it.id == selected })
            }
        }
        if (list.isNotEmpty()) button(S.layers) {
            val ordered = list.reversed()
            choose(s(S.layers),ordered.map { layerTitle(it) }) { i ->
                val l = ordered[i]
                selected = l.id
                canvas.selectedId = selected
                canvas.invalidate()
                current.text = getString(S.selected,layerTitle(l))
                layerMenu(p,l)
            }
        }
        button(S.undo) { openProject(id) { repo.undo(id).also { unchanged(p,it) } } }
        button(S.redo) { openProject(id) { repo.redo(id).also { unchanged(p,it) } } }
        button(S.add_text) { editText(p,EditorLayer(newId(),LayerKind.TEXT,"")) }
        button(S.add_media) { pick(1,"image/*","video/*") }
        button(S.background) {
            choose(s(S.background),listOf(s(S.transparent),s(S.color))) { i ->
                if (i == 0) openProject(id) { repo.setCanvasColor(id,0) }
                else Form().run {
                    val color = field(S.color,hex(if (p.canvasColor == 0) Color.WHITE else p.canvasColor))
                    show(S.background) {
                        val c = color.rgb()
                        openProject(id) { repo.setCanvasColor(id,c) }
                    }
                }
            }
        }
        button(S.import_sound) { pick(2,"audio/*","video/*") }
        button(S.record) { record() }
        if (list.any { it.kind == LayerKind.AUDIO && it.visible }) {
            button(S.play) { work({ renderAudio(p.layers) }) { if (it == null) msg(S.bad_audio) else play(it) } }
            button(S.stop) { stopAudio() }
        }
        button(S.preview) { export(p,Export.PREVIEW) }
        button(S.save_pack) { export(p,Export.PACK) }
        if (p.original.isNotBlank()) button(S.replace) {
            confirm(S.replace_confirm,S.replace) { export(p,Export.REPLACE) }
        }
        button(S.save_project) { name(p.name) { export(p,Export.PROJECT,it) } }
        button(S.rename) { name(p.name) { title -> openProject(id) { repo.rename(id,title) } } }
        button(S.projects) { projectGallery() }
        button(S.home) { home() }
    }
}

private fun Studio.unchanged(before: EditorProject, after: EditorProject?) {
    if (before == after) runOnUiThread { msg(S.no_history) }
}

private fun Studio.saveLayers(p: EditorProject, layers: List<EditorLayer>) {
    Layers.validate(layers)
    openProject(p.id) { repo.updateLayers(p.id,layers) }
}

private fun Studio.layerTitle(l: EditorLayer): String {
    val type = when (l.kind) {
        LayerKind.IMAGE -> S.image
        LayerKind.AUDIO -> S.audio
        LayerKind.STICKER -> S.sticker
        LayerKind.VIDEO_FRAME -> if (l.motion) S.clip else S.frame
        LayerKind.TEXT -> S.text
        LayerKind.BACKGROUND -> S.background
    }
    return listOfNotNull(s(type),l.name.ifBlank { l.text.take(30) }.takeIf { it.isNotEmpty() },
        if (l.locked) s(S.locked) else null,if (!l.visible) s(S.hidden) else null).joinToString(" · ")
}

private fun Studio.layerMenu(p: EditorProject, l: EditorLayer) {
    val layers = p.layers
    val i = layers.indexOf(l)
    fun update(next: EditorLayer) = saveLayers(p,Layers.replace(layers,next))
    fun move(to: Int) = saveLayers(p,layers.toMutableList().apply { java.util.Collections.swap(this,i,to) })
    val actions = linkedMapOf<Int,() -> Unit>()
    if (!l.locked) {
        if (l.visual) {
            actions[S.transform] = { transform(l,::update) }
            actions[S.reset] = { update(l.copy(x=.5f,y=.5f,rotation=0f,scale=1f)) }
        }
        if (l.kind == LayerKind.TEXT) actions[S.edit] = { editText(p,l) }
        if (l.kind == LayerKind.AUDIO || l.kind == LayerKind.VIDEO_FRAME)
            actions[S.trim] = { timing(p,l,::update) }
        if (l.kind == LayerKind.VIDEO_FRAME && layers.none { it.linked == l.id }) {
            actions[S.soundtrack] = {
                work({ audioLength(File(l.source)) }) { duration ->
                    if (duration <= l.start) msg(S.bad_audio)
                    else saveLayers(p,layers + EditorLayer(newId(),LayerKind.AUDIO,l.source,linked=l.id))
                }
            }
        }
        if (l.kind == LayerKind.AUDIO) {
            actions[S.record_replace] = { record(l.id) }
            actions[S.replace_audio] = { pick(4,"audio/*","video/*") }
            actions[if (l.visible) S.mute else S.unmute] = { update(l.copy(visible=!l.visible)) }
        } else actions[if (l.visible) S.hide else S.show] = { update(l.copy(visible=!l.visible)) }
        actions[S.rename] = { name(l.name) { update(l.copy(name=it)) } }
        if (i < layers.lastIndex) actions[S.forward] = { move(i+1) }
        if (i > 0) actions[S.backward] = { move(i-1) }
        actions[S.delete] = { confirm { saveLayers(p,Layers.remove(layers,l)) } }
    }
    actions[if (l.locked) S.unlock else S.lock] = { update(l.copy(locked=!l.locked)) }
    actions[S.duplicate] = {
        val next = Layers.duplicate(layers,l)
        selected = next[i+1].id
        saveLayers(p,next)
    }
    choose(layerTitle(l),actions.keys.map(::s)) { actions.values.elementAt(it)() }
}

private fun hex(color: Int) = String.format(Locale.ROOT,"#%06X",color and 0xffffff)
private fun EditText.rgb(): Int {
    require(text.matches(Regex("#[0-9a-fA-F]{6}")))
    return Color.parseColor(text.toString())
}
private fun EditText.number() = text.toString().trim().toInt()
private fun EditText.percent() = text.toString().toFloat()/100
private fun Studio.transform(l: EditorLayer, apply: (EditorLayer) -> Unit) = Form().run {
    val x = field(S.x_axis,l.x*100,true)
    val y = field(S.y_axis,l.y*100,true)
    val scale = field(S.zoom,l.scale*100,true)
    val rotation = field(S.rotation,l.rotation,true)
    val media = l.kind != LayerKind.TEXT
    val fit = if (media) spinner(S.framing,l.fit.ordinal,S.inset,S.fit,S.crop) else null
    val light = if (media) field(S.brightness,l.brightness,true) else null
    val color = if (media) field(S.saturation,l.saturation,true) else null
    show(S.transform) {
        apply(l.copy(x=x.percent(),y=y.percent(),scale=scale.percent(),rotation=rotation.text.toString().toFloat(),
            fit=Fit.entries[fit?.selectedItemPosition ?: l.fit.ordinal],brightness=light?.number() ?: 0,
            saturation=color?.number() ?: 100))
    }
}

private fun Studio.editText(p: EditorProject, l: EditorLayer) = Form().run {
    val input = field(S.text,l.text)
    val fonts = listOf("sans-serif","serif","monospace")
    val font = spinner(S.font,fonts.indexOf(l.fontFamily),S.sans,S.serif,S.mono)
    val size = field(S.size,l.textSize*512,true)
    val fill = field(S.color,hex(l.textColor))
    val align = spinner(S.alignment,Alignment.valueOf(l.textAlignment).ordinal,S.left,S.center,S.right)
    val stroke = field(S.outline,l.strokeWidth,true)
    val border = field(S.stroke_color,hex(l.strokeColor))
    fun toggle(id: Int, checked: Boolean) = CheckBox(this@editText).apply {
        text = s(id); isChecked = checked; minHeight = dp(48); column.addView(this)
    }
    val shadow = toggle(S.shadow,l.shadow)
    val bold = toggle(S.bold,l.bold)
    val italic = toggle(S.italic,l.italic)
    show(S.text) {
        val text = input.text.toString()
        require(text.isNotBlank())
        val next = l.copy(text=text,textSize=size.text.toString().toFloat()/512,
            fontFamily=fonts[font.selectedItemPosition],textColor=fill.rgb(),
            textAlignment=Alignment.entries[align.selectedItemPosition].name,strokeColor=border.rgb(),
            strokeWidth=stroke.text.toString().toFloat(),shadow=shadow.isChecked,bold=bold.isChecked,italic=italic.isChecked)
        selected = l.id
        saveLayers(p,if (l in p.layers) Layers.replace(p.layers,next) else p.layers+next)
    }
}

private fun Studio.timing(p: EditorProject,l: EditorLayer,apply: (EditorLayer) -> Unit) {
    val audio = l.kind == LayerKind.AUDIO
    val linked = p.layers.firstOrNull { it.id == l.linked }
    work({
        if (audio) audioLength(File(l.source)) - (linked?.start ?: 0) else Video(File(l.source)).use { it.duration }
    }) { total ->
        Form().run {
            note(s(S.duration)+" · "+total)
            if (linked != null) note(s(S.linked))
            note(s(S.trim_limit))
            val start = field(S.start,l.start,true)
            val initial = if (audio) runCatching { Sound.editableDuration(l,p.layers,total) }
                .getOrDefault(0) else l.length
            val length = field(S.duration,initial,true)
            var desired = initial
            column.addView(SeekBar(this@timing).apply {
                contentDescription = s(S.start)
                max = (total-1).coerceAtLeast(0)
                progress = l.start
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, position: Int, user: Boolean) {
                        if (!user) return
                        start.setText(position.toString())
                        val ms = length.text.toString().toIntOrNull() ?: return
                        if (length.hasFocus()) desired = ms
                        length.setText(minOf(desired,total-position).toString())
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
            },-1,dp(48))
            val mode = if (!audio) spinner(S.video,if (l.motion) 0 else 1,S.clip,S.frame) else null
            val delay = if (audio) field(S.delay,l.delay,true) else null
            val gain = if (audio) field(S.gain,l.volume,true) else null
            val fade = if (audio) field(S.fade,l.fade,true) else null
            val effect = if (audio) spinner(S.effect,l.effect.ordinal,S.original,S.echo,S.deep,S.chip,S.robot) else null
            fun draft(): EditorLayer {
                val from = start.number()
                val ms = if (mode?.selectedItemPosition == 1) 0 else length.number()
                require(from in 0 until total && ms <= total-from && (ms >= 100 || mode?.selectedItemPosition == 1))
                val next = l.copy(start=from,length=ms,delay=delay?.number() ?: 0,volume=gain?.number() ?: 100,
                    fade=fade?.number() ?: 0,effect=Effect.entries[effect?.selectedItemPosition ?: 0])
                Layers.validate(Layers.replace(p.layers,next))
                if (audio) {
                    val actual = Sound.editableDuration(next,p.layers,total)
                    if (actual != ms) {
                        length.setText(actual.toString())
                        msg(S.trim_limit)
                        return next.copy(length=actual)
                    }
                }
                return next
            }
            if (audio) {
                action(S.audition) {
                    val candidate = draft().copy(visible=true)
                    val solo = listOfNotNull(linked,candidate)
                    work({ renderAudio(solo) ?: throw InvalidSound() }) { bytes -> play(bytes) }
                }
                action(S.stop) { stopAudio() }
            } else {
                action(S.try_clip) {
                    val candidate = draft().copy(visible=true)
                    export(p.copy(layers=Layers.replace(p.layers,candidate)),Export.PREVIEW)
                }
            }
            show(S.trim) { apply(draft()) }
        }
    }
}
