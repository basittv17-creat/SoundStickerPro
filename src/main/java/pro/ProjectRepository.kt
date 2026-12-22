package pro

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

enum class LayerKind { IMAGE, VIDEO_FRAME, TEXT, STICKER, AUDIO }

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
    val textSize: Float = 0.085f,
    val textColor: Int = -1,
    val strokeWidth: Float = 2f,
    val strokeColor: Int = -16777216,
    val shadow: Boolean = true,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val fontFamily: String = "sans-serif",
    val textAlignment: String = "CENTER"
)

data class EditorProject(
    val id: String,
    val name: String,
    val updatedAt: Long,
    val layers: List<EditorLayer>,
    val canvasColor: Int = 0
)

/** Offline project storage with a durable, bounded undo/redo journal. */
class ProjectRepository(private val root: File, private val historyLimit: Int = 50) {
    private data class ProjectSnapshot(val layers: List<EditorLayer>, val canvasColor: Int)
    private val undo = mutableMapOf<String, ArrayDeque<ProjectSnapshot>>()
    private val redo = mutableMapOf<String, ArrayDeque<ProjectSnapshot>>()
    private val historyLoaded = mutableSetOf<String>()

    init {
        require(historyLimit in 1..200)
        if (!root.exists()) root.mkdirs()
        check(root.isDirectory) { "Project storage is not a directory" }
    }

    private fun dir(id: String): File {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid project identifier" }
        return File(root, id)
    }

    @Synchronized
    fun list(): List<EditorProject> = root.listFiles().orEmpty()
        .filter { it.isDirectory && File(it, "project.properties").isFile }
        .mapNotNull { load(it.name) }
        .sortedByDescending { it.updatedAt }

    @Synchronized
    fun create(name: String, id: String = "p" + System.currentTimeMillis()): EditorProject {
        val safeName = name.trim().take(80).ifBlank { "Untitled project" }
        val folder = dir(id)
        require(!folder.exists()) { "Project already exists" }
        check(folder.mkdirs()) { "Cannot create project folder" }
        val project = EditorProject(id, safeName, System.currentTimeMillis(), emptyList())
        write(project)
        ensureHistory(id)
        persistHistory(id)
        return project
    }

    @Synchronized
    fun load(id: String): EditorProject? {
        val folder = dir(id)
        val file = File(folder, "project.properties")
        if (!file.isFile) return null

        readProject(file, id)?.let { return it }

        val backup = File(folder, "project.properties.bak")
        val recovered = readProject(backup, id) ?: return null
        runCatching { restoreBackup(backup, file) }
        return recovered
    }

    private fun readProject(file: File, id: String): EditorProject? {
        if (!file.isFile) return null
        return runCatching {
            val properties = Properties()
            file.inputStream().use(properties::load)
            val count = properties.getProperty("layer.count", "0").toInt()
            require(count in 0..100) { "Invalid project layer count" }
            val layers = (0 until count).map { index ->
                readLayer(properties, "layer.$index.")
            }
            validateLayers(layers)
            val name = properties.getProperty("name", "Untitled project").trim().take(80)
            require(name.isNotBlank()) { "Project name is missing" }
            val updated = properties.getProperty("updatedAt", "0").toLong()
            require(updated >= 0L) { "Invalid project timestamp" }
            val canvasColor = properties.getProperty("canvasColor", "0").toIntOrNull() ?: 0
            EditorProject(id, name, updated, layers, canvasColor)
        }.getOrNull()
    }

    private fun restoreBackup(backup: File, destination: File) {
        val staged = File(destination.parentFile, destination.name + ".restore.tmp")
        try {
            FileOutputStream(staged).use { output ->
                backup.inputStream().use { input -> input.copyTo(output) }
                output.flush()
                output.fd.sync()
            }
            try {
                Files.move(staged.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(staged.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (staged.exists()) staged.delete()
        }
    }

    @Synchronized
    fun save(project: EditorProject) {
        validateLayers(project.layers)
        write(project.copy(updatedAt = System.currentTimeMillis()))
    }

    @Synchronized
    fun setCanvasColor(id: String, color: Int): EditorProject {
        val current = load(id) ?: error("Project not found")
        if (current.canvasColor == color) return current
        ensureHistory(id)
        val history = undo.getOrPut(id) { ArrayDeque() }
        history.addLast(ProjectSnapshot(current.layers.toList(), current.canvasColor))
        while (history.size > historyLimit) history.removeFirst()
        redo.getOrPut(id) { ArrayDeque() }.clear()
        write(current.copy(canvasColor = color, updatedAt = System.currentTimeMillis()))
        persistHistory(id)
        return load(id)!!
    }

    @Synchronized
    fun rename(id: String, name: String): EditorProject {
        val current = load(id) ?: error("Project not found")
        val updated = current.copy(name = name.trim().take(80).ifBlank { "Untitled project" })
        save(updated)
        return load(id)!!
    }

    @Synchronized
    fun delete(id: String): Boolean {
        undo.remove(id)
        redo.remove(id)
        historyLoaded.remove(id)
        return dir(id).deleteRecursively()
    }

    @Synchronized
    fun updateLayers(id: String, layers: List<EditorLayer>): EditorProject {
        validateLayers(layers)
        val current = load(id) ?: error("Project not found")
        if (current.layers == layers) return current
        ensureHistory(id)
        val u = undo.getOrPut(id) { ArrayDeque() }
        u.addLast(ProjectSnapshot(current.layers.toList(), current.canvasColor))
        while (u.size > historyLimit) u.removeFirst()
        redo.getOrPut(id) { ArrayDeque() }.clear()
        write(current.copy(layers = layers.toList(), updatedAt = System.currentTimeMillis()))
        persistHistory(id)
        return load(id)!!
    }

    @Synchronized
    fun undo(id: String): EditorProject? {
        val current = load(id) ?: return null
        ensureHistory(id)
        val previous = undo[id]?.removeLastOrNull() ?: return current
        redo.getOrPut(id) { ArrayDeque() }.addLast(ProjectSnapshot(current.layers.toList(), current.canvasColor))
        write(current.copy(layers = previous.layers, canvasColor = previous.canvasColor, updatedAt = System.currentTimeMillis()))
        persistHistory(id)
        return load(id)
    }

    @Synchronized
    fun redo(id: String): EditorProject? {
        val current = load(id) ?: return null
        ensureHistory(id)
        val next = redo[id]?.removeLastOrNull() ?: return current
        undo.getOrPut(id) { ArrayDeque() }.addLast(ProjectSnapshot(current.layers.toList(), current.canvasColor))
        while ((undo[id]?.size ?: 0) > historyLimit) undo.getValue(id).removeFirst()
        write(current.copy(layers = next.layers, canvasColor = next.canvasColor, updatedAt = System.currentTimeMillis()))
        persistHistory(id)
        return load(id)
    }

    @Synchronized
    fun reorder(id: String, orderedIds: List<String>): EditorProject {
        val current = load(id) ?: error("Project not found")
        require(orderedIds.size == current.layers.size)
        require(orderedIds.toSet() == current.layers.map { it.id }.toSet())
        val byId = current.layers.associateBy { it.id }
        return updateLayers(id, orderedIds.map { byId.getValue(it) })
    }

    private fun validateLayers(layers: List<EditorLayer>) {
        require(layers.size <= 100) { "A project can contain at most 100 layers" }
        require(layers.map { it.id }.distinct().size == layers.size) { "Layer identifiers must be unique" }
        layers.forEach { layer ->
            require(layer.id.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid layer identifier" }
            require(layer.source.length <= 4096) { "Layer source is too long" }
            require(layer.text.length <= 500) { "Layer text is too long" }
            require(layer.kind == LayerKind.TEXT || layer.source.isNotBlank()) { "Media layers need a source" }
            require(layer.x.isFinite() && layer.y.isFinite() && layer.scale.isFinite() && layer.rotation.isFinite())
            require(layer.x in -0.5f..1.5f && layer.y in -0.5f..1.5f) { "Layer position is outside canvas bounds" }
            require(layer.scale in 0.05f..10f)
            require(layer.rotation in -360f..360f) { "Layer rotation must be between -360 and 360 degrees" }
            require(layer.textSize.isFinite() && layer.textSize in 0.02f..0.30f) { "Text size must be between 2% and 30%" }
            require(layer.strokeWidth.isFinite() && layer.strokeWidth in 0f..12f) { "Text outline width must be between 0 and 12" }
            require(layer.fontFamily in setOf("sans-serif", "serif", "monospace")) { "Unsupported font family" }
            require(layer.textAlignment in setOf("LEFT", "CENTER", "RIGHT")) { "Unsupported text alignment" }
        }
    }

    private fun readLayer(p: Properties, prefix: String): EditorLayer {
        val layer = EditorLayer(
            id = p.getProperty(prefix + "id") ?: error("Missing layer identifier"),
            kind = LayerKind.valueOf(p.getProperty(prefix + "kind") ?: error("Missing layer kind")),
            source = p.getProperty(prefix + "source", "").take(4096),
            text = p.getProperty(prefix + "text", "").take(500),
            x = p.getProperty(prefix + "x", "0.5").toFloat(),
            y = p.getProperty(prefix + "y", "0.5").toFloat(),
            scale = p.getProperty(prefix + "scale", "1").toFloat(),
            rotation = p.getProperty(prefix + "rotation", "0").toFloat(),
            visible = p.getProperty(prefix + "visible", "true").toBoolean(),
            locked = p.getProperty(prefix + "locked", "false").toBoolean(),
            textSize = p.getProperty(prefix + "textSize", "0.085").toFloat(),
            textColor = p.getProperty(prefix + "textColor", "-1").toInt(),
            strokeWidth = p.getProperty(prefix + "strokeWidth", "2").toFloat(),
            strokeColor = p.getProperty(prefix + "strokeColor", "-16777216").toInt(),
            shadow = p.getProperty(prefix + "shadow", "true").toBoolean(),
            bold = p.getProperty(prefix + "bold", "false").toBoolean(),
            italic = p.getProperty(prefix + "italic", "false").toBoolean(),
            fontFamily = p.getProperty(prefix + "fontFamily", "sans-serif"),
            textAlignment = p.getProperty(prefix + "textAlignment", "CENTER")
        )
        require(layer.x.isFinite() && layer.y.isFinite() && layer.scale.isFinite() && layer.rotation.isFinite())
        require(layer.scale in 0.05f..10f)
        require(layer.id.matches(Regex("[A-Za-z0-9_-]{1,64}")))
        require(layer.textSize.isFinite() && layer.textSize in 0.02f..0.30f)
        require(layer.strokeWidth.isFinite() && layer.strokeWidth in 0f..12f)
        require(layer.fontFamily in setOf("sans-serif", "serif", "monospace"))
        require(layer.textAlignment in setOf("LEFT", "CENTER", "RIGHT"))
        return layer
    }

    private fun ensureHistory(id: String) {
        if (!historyLoaded.add(id)) return
        val file = File(dir(id), "history.properties")
        val p = Properties()
        if (file.isFile) runCatching { file.inputStream().use(p::load) }
        val undoStack = ArrayDeque<ProjectSnapshot>()
        val redoStack = ArrayDeque<ProjectSnapshot>()
        val currentCanvasColor = load(id)?.canvasColor ?: 0
        fun readStack(name: String, target: ArrayDeque<ProjectSnapshot>) {
            val count = p.getProperty("$name.count", "0").toIntOrNull()?.coerceIn(0, historyLimit) ?: 0
            for (index in 0 until count) {
                runCatching {
                    val layerCount = p.getProperty("$name.$index.count", "0").toInt().coerceIn(0, 100)
                    val snapshot = (0 until layerCount).map { layerIndex ->
                        readLayer(p, "$name.$index.layer.$layerIndex.")
                    }
                    validateLayers(snapshot)
                    val canvasColor = p.getProperty("$name.$index.canvasColor", currentCanvasColor.toString())
                        .toIntOrNull() ?: currentCanvasColor
                    target.addLast(ProjectSnapshot(snapshot, canvasColor))
                }
            }
        }
        readStack("undo", undoStack)
        readStack("redo", redoStack)
        undo[id] = undoStack
        redo[id] = redoStack
    }

    private fun persistHistory(id: String) {
        val p = Properties()
        fun writeStack(name: String, stack: ArrayDeque<ProjectSnapshot>) {
            val snapshots = stack.toList().takeLast(historyLimit)
            p.setProperty("$name.count", snapshots.size.toString())
            snapshots.forEachIndexed { snapshotIndex, snapshot ->
                p.setProperty("$name.$snapshotIndex.count", snapshot.layers.size.toString())
                p.setProperty("$name.$snapshotIndex.canvasColor", snapshot.canvasColor.toString())
                snapshot.layers.forEachIndexed { layerIndex, layer ->
                    writeLayer(p, "$name.$snapshotIndex.layer.$layerIndex.", layer)
                }
            }
        }
        writeStack("undo", undo[id] ?: ArrayDeque())
        writeStack("redo", redo[id] ?: ArrayDeque())
        atomicProperties(File(dir(id), "history.properties"), p)
    }

    private fun writeLayer(p: Properties, prefix: String, layer: EditorLayer) {
        p.setProperty(prefix + "id", layer.id)
        p.setProperty(prefix + "kind", layer.kind.name)
        p.setProperty(prefix + "source", layer.source)
        p.setProperty(prefix + "text", layer.text)
        p.setProperty(prefix + "x", layer.x.toString())
        p.setProperty(prefix + "y", layer.y.toString())
        p.setProperty(prefix + "scale", layer.scale.toString())
        p.setProperty(prefix + "rotation", layer.rotation.toString())
        p.setProperty(prefix + "visible", layer.visible.toString())
        p.setProperty(prefix + "locked", layer.locked.toString())
        p.setProperty(prefix + "textSize", layer.textSize.toString())
        p.setProperty(prefix + "textColor", layer.textColor.toString())
        p.setProperty(prefix + "strokeWidth", layer.strokeWidth.toString())
        p.setProperty(prefix + "strokeColor", layer.strokeColor.toString())
        p.setProperty(prefix + "shadow", layer.shadow.toString())
        p.setProperty(prefix + "bold", layer.bold.toString())
        p.setProperty(prefix + "italic", layer.italic.toString())
        p.setProperty(prefix + "fontFamily", layer.fontFamily)
        p.setProperty(prefix + "textAlignment", layer.textAlignment)
    }

    private fun write(project: EditorProject) {
        validateLayers(project.layers)
        val folder = dir(project.id)
        if (!folder.exists()) check(folder.mkdirs())
        val p = Properties()
        p.setProperty("name", project.name.take(80))
        p.setProperty("updatedAt", project.updatedAt.toString())
        p.setProperty("canvasColor", project.canvasColor.toString())
        p.setProperty("layer.count", project.layers.size.toString())
        project.layers.forEachIndexed { i, layer -> writeLayer(p, "layer.$i.", layer) }
        atomicProperties(File(folder, "project.properties"), p)
    }

    private fun atomicProperties(target: File, properties: Properties) {
        val temp = File(target.parentFile, target.name + ".tmp")
        val backup = File(target.parentFile, target.name + ".bak")
        val backupTemp = File(target.parentFile, target.name + ".bak.tmp")
        try {
            FileOutputStream(temp).use { stream ->
                properties.store(stream, "SoundSticker Pro offline data")
                stream.flush()
                stream.fd.sync()
            }

            if (target.isFile) {
                FileOutputStream(backupTemp).use { output ->
                    target.inputStream().use { input -> input.copyTo(output) }
                    output.flush()
                    output.fd.sync()
                }
                try {
                    Files.move(backupTemp.toPath(), backup.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(backupTemp.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }

            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (temp.exists()) temp.delete()
            if (backupTemp.exists()) backupTemp.delete()
        }
    }
}
