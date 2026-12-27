package pro

import java.io.File
import java.util.Properties
import java.util.UUID

enum class LayerKind { IMAGE, VIDEO_FRAME, TEXT, STICKER, AUDIO, BACKGROUND }
enum class Fit { LEGACY, FIT, CROP }
enum class Alignment { LEFT, CENTER, RIGHT }
enum class Effect { ORIGINAL, ECHO, DEEP, CHIPMUNK, ROBOT }

data class EditorLayer(
    val id: String,
    val kind: LayerKind,
    val source: String,
    val text: String = "",
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val name: String = "",
    val fit: Fit = Fit.LEGACY,
    val brightness: Int = 0,
    val saturation: Int = 100,
    val textSize: Float = 0.085f,
    val textColor: Int = -1,
    val strokeWidth: Float = 2f,
    val strokeColor: Int = -16777216,
    val shadow: Boolean = true,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val fontFamily: String = "sans-serif",
    val textAlignment: String = "CENTER",
    val start: Int = 0,
    val length: Int = 0,
    val delay: Int = 0,
    val volume: Int = 100,
    val effect: Effect = Effect.ORIGINAL,
    val fade: Int = 0,
    val linked: String = "",
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f
) {
    val motion get() = kind == LayerKind.VIDEO_FRAME && length > 0 || kind == LayerKind.STICKER && length > 0
    val visual get() = kind !in listOf(LayerKind.AUDIO, LayerKind.BACKGROUND)
}

data class EditorProject(
    val id: String,
    val name: String,
    val updatedAt: Long,
    val layers: List<EditorLayer>,
    val canvasColor: Int = 0,
    val pack: String = "",
    val original: String = "",
    val metadata: StickerMetadata = StickerMetadata()
)

fun newId() = UUID.randomUUID().toString()

object Layers {
    fun replace(layers: List<EditorLayer>, changed: EditorLayer): List<EditorLayer> {
        val before = layers.single { it.id == changed.id }
        require(!before.locked || changed == before.copy(locked = false))
        return layers.map { if (it.id == changed.id) changed else it }
    }

    fun duplicate(layers: List<EditorLayer>, layer: EditorLayer): List<EditorLayer> {
        require(layer in layers && layer.kind != LayerKind.BACKGROUND)
        require(layers.size < 100)
        require(layer.kind != LayerKind.AUDIO || layers.count { it.kind == LayerKind.AUDIO } < 8)
        return layers.toMutableList().apply {
            add(indexOf(layer) + 1, layer.copy(id = newId(), locked = false))
        }
    }

    fun remove(layers: List<EditorLayer>, layer: EditorLayer): List<EditorLayer> {
        require(layer in layers && !layer.locked)
        return layers.minus(layer).map {
            if (it.linked == layer.id) it.copy(linked = "", start = (it.start.toLong() + layer.start).coerceAtMost(StickerRules.MAX_SOURCE_MS.toLong()).toInt()) else it
        }
    }

    fun validate(layers: List<EditorLayer>) {
        require(layers.size <= 100 && layers.distinctBy { it.id }.size == layers.size)
        require(layers.count { it.kind == LayerKind.BACKGROUND } <= 1)
        require(layers.count { it.kind == LayerKind.AUDIO } <= 8)
        layers.forEach { l ->
            require(l.id.matches(Regex("[A-Za-z0-9_-]{1,64}")))
            require(l.name.length <= 80 && l.text.length <= 500 && l.source.length <= 4096)
            require(l.x in -.5f..1.5f && l.y in -.5f..1.5f && l.rotation.isFinite() && l.scale in .05f..10f)
            require(l.brightness in -100..100 && l.saturation in 0..200)
            require(l.rotation in -360f..360f && l.textSize in .02f.. .30f && l.strokeWidth in 0f..12f)
            require(l.cropLeft.isFinite() && l.cropTop.isFinite() && l.cropRight.isFinite() && l.cropBottom.isFinite())
            require(l.cropLeft in 0f..0.95f && l.cropTop in 0f..0.95f &&
                l.cropRight in 0.05f..1f && l.cropBottom in 0.05f..1f &&
                l.cropRight-l.cropLeft >= 0.05f && l.cropBottom-l.cropTop >= 0.05f)
            require(l.fontFamily in listOf("sans-serif","serif","monospace"))
            require(l.textAlignment in listOf("LEFT","CENTER","RIGHT"))
            require(l.start in 0..StickerRules.MAX_SOURCE_MS && l.length in 0..StickerRules.MAX_CLIP_MS)
            require(l.delay in 0 until StickerRules.MAX_CLIP_MS && l.fade in 0..2000 && l.volume in 0..200)
            require(l.linked.isEmpty() || layers.any { it.id == l.linked && it.kind == LayerKind.VIDEO_FRAME })
            require(".." !in l.source.split('/', '\\') && '\u0000' !in l.source)
            if (l.kind !in listOf(LayerKind.TEXT, LayerKind.BACKGROUND)) require(l.source.isNotBlank())
        }
    }
}

/** A single atomic snapshot includes the journal. Read the original separate journal
 * until the first successful write. Keep media referenced by undo and redo snapshots. */
class ProjectRepository(private val root: File, private val historyLimit: Int = 50) {
    private data class Snapshot(val layers: List<EditorLayer>, val color: Int)
    private fun EditorProject.snapshot() = Snapshot(layers,canvasColor)
    private data class Journal(
        val project: EditorProject,
        val past: List<Snapshot> = emptyList(),
        val future: List<Snapshot> = emptyList()
    )

    init {
        require(historyLimit in 1..50)
        check(root.isDirectory || root.mkdirs())
    }

    private fun dir(id: String): File {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,64}")))
        return root.child(id)
    }

    fun media(id: String) = dir(id).child("media").also { check(it.isDirectory || it.mkdir()) }

    @Synchronized
    fun list(): List<EditorProject> = checkNotNull(root.listFiles()).filter {
        it.isDirectory && it.name.matches(Regex("[A-Za-z0-9_-]{1,64}"))
    }.mapNotNull { load(it.name) }.sortedByDescending { it.updatedAt }

    @Synchronized
    fun create(name: String, id: String = "p" + newId(), pack: String = "", original: String = "",
               metadata: StickerMetadata = StickerMetadata()): EditorProject {
        val folder = dir(id)
        require(!folder.exists())
        check(folder.mkdir())
        return try {
            commit(Journal(EditorProject(id, name.trim().take(80).ifBlank { "Untitled project" },
                System.currentTimeMillis(), emptyList(), 0, pack, original, metadata)))
        } catch (failure: Throwable) {
            folder.deleteRecursively()
            throw failure
        }
    }

    @Synchronized
    fun load(id: String): EditorProject? {
        val folder = dir(id)
        return runCatching { read(folder, false)?.project }.getOrNull()
    }

    @Synchronized
    fun setPack(id: String, pack: String): EditorProject {
        require(pack.isBlank() || StickerRules.isValidPackIdentifier(pack))
        val state = checkNotNull(read(dir(id)))
        if (state.project.pack == pack) return state.project
        return commit(state.copy(project = state.project.copy(pack = pack)))
    }

    @Synchronized
    fun setCanvasColor(id: String, color: Int): EditorProject {
        val state = checkNotNull(read(dir(id)))
        if (state.project.canvasColor == color) return state.project
        return commit(Journal(state.project.copy(canvasColor=color),
            (state.past + state.project.snapshot()).takeLast(historyLimit)))
    }

    @Synchronized
    fun rename(id: String, name: String): EditorProject {
        require(name.isNotBlank())
        val state = checkNotNull(read(dir(id)))
        return commit(state.copy(project = state.project.copy(name = name.trim().take(80))))
    }

    @Synchronized
    fun delete(id: String): Boolean = dir(id).deleteRecursively()

    private fun checkSources(folder: File, layers: List<EditorLayer>) {
        val media = folder.child("media").canonicalFile
        layers.asSequence().map { it.source }.distinct().forEach { source ->
            val asset = File(source)
            if (asset.isAbsolute) {
                require(asset.canonicalFile == File(media,asset.name))
            }
        }
    }

    @Synchronized
    fun updateLayers(id: String, layers: List<EditorLayer>): EditorProject {
        Layers.validate(layers)
        checkSources(dir(id),layers)
        val state = checkNotNull(read(dir(id)))
        if (state.project.layers == layers) return state.project
        return commit(Journal(state.project.copy(layers = layers.toList()),
            (state.past + listOf(state.project.snapshot())).takeLast(historyLimit)))
    }

    @Synchronized
    fun undo(id: String): EditorProject? = move(id, true)

    @Synchronized
    fun redo(id: String): EditorProject? = move(id, false)

    private fun move(id: String, back: Boolean): EditorProject? {
        val state = read(dir(id)) ?: return null
        val from = if (back) state.past else state.future
        val to = if (back) state.future else state.past
        val layers = from.lastOrNull() ?: return state.project
        checkSources(dir(id),layers.layers)
        val pushed = (to + listOf(state.project.snapshot())).takeLast(historyLimit)
        val popped = from.dropLast(1)
        return commit(Journal(state.project.copy(layers = layers.layers, canvasColor = layers.color),
            if (back) popped else pushed, if (back) pushed else popped))
    }

    @Synchronized
    fun reorder(id: String, orderedIds: List<String>): EditorProject {
        val layers = checkNotNull(load(id)).layers
        val byId = layers.associateBy { it.id }
        require(orderedIds.size == layers.size && orderedIds.toSet() == byId.keys)
        return updateLayers(id, orderedIds.map { byId.getValue(it) })
    }

    private fun properties(file: File) = Properties().apply {
        require(file.length() <= 24L * 1024 * 1024)
        file.inputStream().buffered().use { load(it) }
    }

    private fun read(folder: File, history: Boolean = true): Journal? {
        val file = folder.child("project.properties")
        val backup = folder.child("project.properties.bak")
        if (!file.exists() && !backup.exists()) return null
        return try { parse(folder,file,history) } catch (e: Exception) {
            if (!backup.isFile) throw e
            val recovered = parse(folder,backup,history)
            file.atomic { out -> backup.inputStream().use { it.copyTo(out) } }
            recovered
        }
    }

    private fun parse(folder: File, file: File, history: Boolean): Journal {
        val p = properties(file)
        fun layers(data: Properties, key: String): List<EditorLayer> {
            val count = requireNotNull(data.getProperty(key + "count")).toInt()
            require(count in 0..100)
            val prefix = if (key == "layer.") key else key + "layer."
            return List(count) { index ->
                fun value(k: String, default: String = "") = data.getProperty("$prefix$index.$k", default)
                EditorLayer(
                    value("id"), LayerKind.valueOf(value("kind")), value("source"), value("text"),
                    value("x","0.5").toFloat(), value("y","0.5").toFloat(), value("scale","1").toFloat(),
                    value("rotation","0").toFloat(), value("visible","true").toBooleanStrict(),
                    value("locked","false").toBooleanStrict(), value("name"), Fit.valueOf(value("fit","LEGACY")),
                    value("brightness","0").toInt(), value("saturation","100").toInt(), value("textSize","0.085").toFloat(),
                    value("textColor","-1").toInt(),value("strokeWidth","2").toFloat(),
                    value("strokeColor","-16777216").toInt(),value("shadow","true").toBooleanStrict(),
                    value("bold","false").toBooleanStrict(),value("italic","false").toBooleanStrict(),
                    value("fontFamily","sans-serif"),value("textAlignment","CENTER"), value("start","0").toInt(), value("length","0").toInt(),
                    value("delay","0").toInt(), value("volume","100").toInt(),
                    Effect.valueOf(value("effect","ORIGINAL")), value("fade","0").toInt(), value("linked"),
                    value("cropLeft","0").toFloat(), value("cropTop","0").toFloat(),
                    value("cropRight","1").toFloat(), value("cropBottom","1").toFloat()
                )
            }.also(Layers::validate)
        }
        val name = p.getProperty("name").trim().take(80)
        val updated = p.getProperty("updatedAt").toLong()
        require(name.isNotBlank() && updated >= 0)
        val project = EditorProject(folder.name, name, updated,
            layers(p, "layer."), p.getProperty("canvasColor","0").toInt(), p.getProperty("pack",""), p.getProperty("original",""),
            StickerMetadata(p.getProperty("emoji","😊"), p.getProperty("description","Sound sticker"), p.getProperty("stickerName","")))
        checkSources(folder,project.layers)
        if (!history) return Journal(project)
        val legacy = folder.child("history.properties")
        // A journal error must never roll a valid current scene back to the backup.
        val data = if (!p.containsKey("undo.count") && legacy.isFile) {
            try { properties(legacy) } catch (_: IllegalArgumentException) { return Journal(project) }
        } else p
        fun stack(key: String): List<Snapshot> = try {
            val n = data.getProperty("$key.count","0").toInt()
            require(n in 0..200)
            (maxOf(0, n - historyLimit) until n).mapNotNull {
                val prefix = "$key.$it."
                try {
                    val saved = layers(data,prefix)
                    checkSources(folder,saved)
                    Snapshot(saved,data.getProperty(prefix+"canvasColor",project.canvasColor.toString()).toInt())
                } catch (_: IllegalArgumentException) { null }
            }
        } catch (_: IllegalArgumentException) { emptyList() }
        return Journal(project, stack("undo"), stack("redo"))
    }

    private fun commit(state: Journal): EditorProject {
        val project = state.project.copy(updatedAt = maxOf(System.currentTimeMillis(), state.project.updatedAt + 1))
        val p = Properties()
        p["name"] = project.name
        p["updatedAt"] = project.updatedAt.toString()
        p["canvasColor"] = project.canvasColor.toString()
        p["pack"] = project.pack
        p["original"] = project.original
        p["emoji"] = project.metadata.emoji
        p["description"] = project.metadata.accessibilityText
        p["stickerName"] = project.metadata.name
        fun write(key: String, layers: List<EditorLayer>) {
            p[key + "count"] = layers.size.toString()
            val prefix = if (key == "layer.") key else key + "layer."
            layers.forEachIndexed { index, l ->
                fun set(k: String, v: Any) { p["$prefix$index.$k"] = v.toString() }
                set("id", l.id); set("kind", l.kind); set("source", l.source); set("text", l.text)
                set("x", l.x); set("y", l.y); set("rotation", l.rotation); set("scale", l.scale)
                set("visible", l.visible); set("locked", l.locked); set("name", l.name)
                set("fit", l.fit); set("brightness", l.brightness); set("saturation", l.saturation)
                set("textSize",l.textSize); set("textColor",l.textColor); set("strokeWidth",l.strokeWidth)
                set("strokeColor",l.strokeColor); set("bold",l.bold); set("italic",l.italic)
                set("fontFamily",l.fontFamily); set("textAlignment",l.textAlignment)
                set("shadow", l.shadow); set("start", l.start)
                set("length", l.length); set("delay", l.delay); set("volume", l.volume)
                set("effect", l.effect); set("fade", l.fade); set("linked", l.linked)
                set("cropLeft",l.cropLeft); set("cropTop",l.cropTop)
                set("cropRight",l.cropRight); set("cropBottom",l.cropBottom)
            }
        }
        write("layer.", project.layers)
        mapOf("undo" to state.past, "redo" to state.future).forEach { (key, stack) ->
            p["$key.count"] = stack.size.toString()
            stack.forEachIndexed { i, snapshot ->
                p["$key.$i.canvasColor"] = snapshot.color.toString()
                write("$key.$i.",snapshot.layers) }
        }
        val folder = dir(project.id)
        val target = folder.child("project.properties")
        if (target.isFile) folder.child("project.properties.bak").atomic { out ->
            target.inputStream().use { it.copyTo(out) }
        }
        target.atomic { p.store(it, "SoundSticker Pro") }
        folder.child("history.properties").delete()
        val referenced = (state.past + state.future + project.snapshot()).flatMap { it.layers }.map { it.source }.toSet()
        // A dropped history entry may still belong to the preceding recovery snapshot.
        runCatching {
            val oldMedia = folder.child("media-index")
            val previous = if (oldMedia.isFile && oldMedia.length() <= 2_000_000) oldMedia.readLines().toSet() else null
            oldMedia.atomic { it.write(referenced.joinToString("\n").toByteArray()) }
            if (previous != null) {
                folder.child("media").listFiles()?.filter {
                    it.name.startsWith("asset-") && it.path !in referenced && it.path !in previous
                }?.forEach { it.delete() }
            }
        }
        return project
    }
}
