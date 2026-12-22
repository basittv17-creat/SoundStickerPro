package pro

import java.io.File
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
    val locked: Boolean = false
)

data class EditorProject(
    val id: String,
    val name: String,
    val updatedAt: Long,
    val layers: List<EditorLayer>
)

/**
 * Offline project persistence and bounded undo/redo history.
 * Source paths are app-owned paths; imported media should be copied into project storage.
 */
class ProjectRepository(private val root: File, private val historyLimit: Int = 50) {
    private val undo = mutableMapOf<String, ArrayDeque<List<EditorLayer>>>()
    private val redo = mutableMapOf<String, ArrayDeque<List<EditorLayer>>>()

    init {
        require(historyLimit in 1..200)
        if (!root.exists()) root.mkdirs()
    }

    private fun dir(id: String): File {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid project identifier" }
        return File(root, id)
    }

    fun list(): List<EditorProject> = root.listFiles().orEmpty()
        .filter { it.isDirectory && File(it, "project.properties").isFile }
        .mapNotNull { load(it.name) }
        .sortedByDescending { it.updatedAt }

    fun create(name: String, id: String = "p" + System.currentTimeMillis()): EditorProject {
        val safeName = name.trim().take(80).ifBlank { "Untitled project" }
        val folder = dir(id)
        require(!folder.exists()) { "Project already exists" }
        check(folder.mkdirs()) { "Cannot create project folder" }
        val project = EditorProject(id, safeName, System.currentTimeMillis(), emptyList())
        write(project)
        return project
    }

    fun load(id: String): EditorProject? {
        val folder = dir(id)
        val file = File(folder, "project.properties")
        if (!file.isFile) return null
        return runCatching {
            val p = Properties()
            file.inputStream().use(p::load)
            val count = p.getProperty("layer.count", "0").toInt().coerceIn(0, 500)
            val layers = (0 until count).map { i ->
                EditorLayer(
                    id = p.getProperty("layer.$i.id"),
                    kind = LayerKind.valueOf(p.getProperty("layer.$i.kind")),
                    source = p.getProperty("layer.$i.source", ""),
                    text = p.getProperty("layer.$i.text", ""),
                    x = p.getProperty("layer.$i.x", "0.5").toFloat().coerceIn(-2f, 2f),
                    y = p.getProperty("layer.$i.y", "0.5").toFloat().coerceIn(-2f, 2f),
                    scale = p.getProperty("layer.$i.scale", "1").toFloat().coerceIn(0.05f, 10f),
                    rotation = p.getProperty("layer.$i.rotation", "0").toFloat().coerceIn(-3600f, 3600f),
                    visible = p.getProperty("layer.$i.visible", "true").toBoolean(),
                    locked = p.getProperty("layer.$i.locked", "false").toBoolean()
                )
            }
            EditorProject(id, p.getProperty("name", "Untitled project"), p.getProperty("updatedAt", "0").toLong(), layers)
        }.getOrNull()
    }

    fun save(project: EditorProject) = write(project.copy(updatedAt = System.currentTimeMillis()))

    fun rename(id: String, name: String): EditorProject {
        val current = load(id) ?: error("Project not found")
        val updated = current.copy(name = name.trim().take(80).ifBlank { "Untitled project" })
        save(updated)
        return load(id)!!
    }

    fun delete(id: String): Boolean {
        undo.remove(id)
        redo.remove(id)
        return dir(id).deleteRecursively()
    }

    fun updateLayers(id: String, layers: List<EditorLayer>): EditorProject {
        require(layers.size <= 100) { "A project can contain at most 100 layers" }
        require(layers.map { it.id }.distinct().size == layers.size) { "Layer identifiers must be unique" }
        val current = load(id) ?: error("Project not found")
        val u = undo.getOrPut(id) { ArrayDeque() }
        u.addLast(current.layers.toList())
        while (u.size > historyLimit) u.removeFirst()
        redo.getOrPut(id) { ArrayDeque() }.clear()
        save(current.copy(layers = layers.toList()))
        return load(id)!!
    }

    fun undo(id: String): EditorProject? {
        val current = load(id) ?: return null
        val previous = undo[id]?.removeLastOrNull() ?: return current
        redo.getOrPut(id) { ArrayDeque() }.addLast(current.layers)
        save(current.copy(layers = previous))
        return load(id)
    }

    fun redo(id: String): EditorProject? {
        val current = load(id) ?: return null
        val next = redo[id]?.removeLastOrNull() ?: return current
        undo.getOrPut(id) { ArrayDeque() }.addLast(current.layers)
        save(current.copy(layers = next))
        return load(id)
    }

    fun reorder(id: String, orderedIds: List<String>): EditorProject {
        val current = load(id) ?: error("Project not found")
        require(orderedIds.size == current.layers.size && orderedIds.toSet() == current.layers.map { it.id }.toSet())
        val byId = current.layers.associateBy { it.id }
        return updateLayers(id, orderedIds.map { byId.getValue(it) })
    }

    private fun write(project: EditorProject) {
        val folder = dir(project.id)
        if (!folder.exists()) check(folder.mkdirs())
        val p = Properties()
        p.setProperty("name", project.name.take(80))
        p.setProperty("updatedAt", project.updatedAt.toString())
        p.setProperty("layer.count", project.layers.size.toString())
        project.layers.forEachIndexed { i, layer ->
            p.setProperty("layer.$i.id", layer.id)
            p.setProperty("layer.$i.kind", layer.kind.name)
            p.setProperty("layer.$i.source", layer.source)
            p.setProperty("layer.$i.text", layer.text)
            p.setProperty("layer.$i.x", layer.x.toString())
            p.setProperty("layer.$i.y", layer.y.toString())
            p.setProperty("layer.$i.scale", layer.scale.toString())
            p.setProperty("layer.$i.rotation", layer.rotation.toString())
            p.setProperty("layer.$i.visible", layer.visible.toString())
            p.setProperty("layer.$i.locked", layer.locked.toString())
        }
        val target = File(folder, "project.properties")
        val temp = File(folder, "project.properties.tmp")
        temp.outputStream().use { p.store(it, "SoundSticker Pro offline project") }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }
}
