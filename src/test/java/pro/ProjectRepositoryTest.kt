package pro

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ProjectRepositoryTest {
    @Test fun persistsProjectsAndLayersOffline() {
        val root = createTempDir(prefix = "sound-projects")
        try {
            val repo = ProjectRepository(root)
            val created = repo.create("Election poster", "project_1")
            val layers = listOf(
                EditorLayer("image", LayerKind.IMAGE, "media/base.webp"),
                EditorLayer("title", LayerKind.TEXT, "", text = "Vote today", x = .4f, y = .3f)
            )
            repo.updateLayers(created.id, layers)
            val reopened = ProjectRepository(root).load(created.id)!!
            assertEquals("Election poster", reopened.name)
            assertEquals(layers, reopened.layers)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun undoRedoAndReorderWork() {
        val root = createTempDir(prefix = "sound-history")
        try {
            val repo = ProjectRepository(root)
            val p = repo.create("Test", "history")
            val first = EditorLayer("a", LayerKind.TEXT, "", text = "A")
            val second = EditorLayer("b", LayerKind.STICKER, "sticker.webp")
            repo.updateLayers(p.id, listOf(first))
            repo.updateLayers(p.id, listOf(first, second))
            assertEquals(listOf(first), repo.undo(p.id)!!.layers)
            assertEquals(listOf(first, second), repo.redo(p.id)!!.layers)
            assertEquals(listOf(second, first), repo.reorder(p.id, listOf("b", "a")).layers)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun rejectsUnsafeIdentifiersAndDuplicateLayers() {
        val root = createTempDir(prefix = "sound-validation")
        try {
            val repo = ProjectRepository(root)
            try { repo.create("Bad", "../escape"); fail("Expected invalid identifier") }
            catch (_: IllegalArgumentException) {}
            val p = repo.create("Valid", "valid")
            val layer = EditorLayer("same", LayerKind.TEXT, "")
            try { repo.updateLayers(p.id, listOf(layer, layer)); fail("Expected duplicate rejection") }
            catch (_: IllegalArgumentException) {}
        } finally {
            root.deleteRecursively()
        }
    }
}
