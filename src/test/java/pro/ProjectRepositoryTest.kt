package pro

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ProjectRepositoryTest {
    @Test fun duplicationRejectsFullLayerAndAudioLimits() {
        val full = (1..100).map { EditorLayer("text_$it", LayerKind.TEXT, "") }
        try {
            Layers.duplicate(full, full.first())
            fail("Expected layer limit")
        } catch (_: IllegalArgumentException) {}
        val audio = (1..8).map { EditorLayer("audio_$it", LayerKind.AUDIO, "audio.opus") }
        try {
            Layers.duplicate(audio, audio.first())
            fail("Expected audio layer limit")
        } catch (_: IllegalArgumentException) {}
        val duplicate = Layers.duplicate(full.take(1), full.first())
        assertEquals(2, duplicate.size)
        assertNotEquals(duplicate[0].id, duplicate[1].id)
    }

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

    @Test fun videoStickerPackAssignmentPersistsAcrossRepositoryRecreation() {
        val root = createTempDir(prefix = "sound-project-pack")
        try {
            val repo = ProjectRepository(root)
            val project = repo.create("Video sticker", "video_pack")
            val assigned = repo.setPack(project.id, "v1735000000000")
            assertEquals("v1735000000000", assigned.pack)
            assertEquals("v1735000000000", ProjectRepository(root).load(project.id)!!.pack)
            val cleared = ProjectRepository(root).setPack(project.id, "")
            assertEquals("", cleared.pack)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun persistsStickerDisplayNameInProjectMetadata() {
        val root = createTempDir(prefix = "sound-project-sticker-name")
        try {
            val metadata = StickerMetadata("🔥", "A celebration", "Party")
            val repository = ProjectRepository(root)
            val project = repository.create("Named sticker", "named_sticker", metadata = metadata)
            val reopened = ProjectRepository(root).load(project.id)!!
            assertEquals(metadata, reopened.metadata)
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

    @Test fun canvasBackgroundColorParticipatesInDurableUndoAndRedo() {
        val root = createTempDir(prefix = "sound-project-background-history")
        try {
            val repository = ProjectRepository(root)
            val project = repository.create("Background history", "background_history")
            val white = android.graphics.Color.WHITE
            val black = android.graphics.Color.BLACK
            val yellow = android.graphics.Color.YELLOW

            repository.setCanvasColor(project.id, white)
            repository.setCanvasColor(project.id, black)

            val reopened = ProjectRepository(root)
            assertEquals(black, reopened.load(project.id)!!.canvasColor)
            assertEquals(white, reopened.undo(project.id)!!.canvasColor)
            assertEquals(black, ProjectRepository(root).redo(project.id)!!.canvasColor)

            val latest = ProjectRepository(root)
            latest.setCanvasColor(project.id, yellow)
            assertEquals(yellow, latest.load(project.id)!!.canvasColor)
            assertEquals(yellow, latest.redo(project.id)!!.canvasColor)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun undoRedoHistorySurvivesRepositoryRecreation() {
        val root = createTempDir(prefix = "sound-durable-history")
        try {
            val repo = ProjectRepository(root)
            val project = repo.create("Persistent history", "durable")
            val first = EditorLayer("text_a", LayerKind.TEXT, "", text = "First")
            val second = EditorLayer("text_b", LayerKind.TEXT, "", text = "Second")
            repo.updateLayers(project.id, listOf(first))
            repo.updateLayers(project.id, listOf(first, second))

            val reopened = ProjectRepository(root)
            assertEquals(listOf(first), reopened.undo(project.id)!!.layers)
            val afterUndoRestart = ProjectRepository(root)
            assertEquals(listOf(first, second), afterUndoRestart.redo(project.id)!!.layers)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun limitsLayerCountAndScale() {
        val root = createTempDir(prefix = "sound-layer-limits")
        try {
            val repo = ProjectRepository(root)
            val project = repo.create("Limits", "limits")
            val invalid = EditorLayer("bad_scale", LayerKind.IMAGE, "image.webp", scale = 99f)
            try {
                repo.updateLayers(project.id, listOf(invalid))
                fail("Expected invalid scale rejection")
            } catch (_: IllegalArgumentException) {}
            val tooMany = (0..100).map { EditorLayer("layer_$it", LayerKind.TEXT, "") }
            try {
                repo.updateLayers(project.id, tooMany)
                fail("Expected layer count rejection")
            } catch (_: IllegalArgumentException) {}
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun persistsTextStyleAndCanvasBackground() {
        val root=createTempDir(prefix="sound-project-style")
        try {
            val repo=ProjectRepository(root)
            val project=repo.create("Styled project","styled")
            val layer=EditorLayer(
                "heading",LayerKind.TEXT,"",text="Sound Sticker",
                textSize=.14f,textColor=0xffffcc00.toInt(),strokeWidth=4f,
                strokeColor=0xff222222.toInt(),shadow=false,bold=true,italic=true,
                fontFamily="serif",textAlignment="LEFT"
            )
            repo.updateLayers(project.id,listOf(layer))
            repo.setCanvasColor(project.id,0xffdceeff.toInt())
            val reopened=ProjectRepository(root).load(project.id)!!
            assertEquals(layer,reopened.layers.single())
            assertEquals(0xffdceeff.toInt(),reopened.canvasColor)
        } finally { root.deleteRecursively() }
    }

    @Test fun legacyProjectDefaultsToTransparentCanvasAndDefaultTextStyle() {
        val root=createTempDir(prefix="sound-project-legacy")
        try {
            val project=ProjectRepository(root).create("Legacy","legacy")
            val text=EditorLayer("caption",LayerKind.TEXT,"",text="Old project")
            ProjectRepository(root).updateLayers(project.id,listOf(text))
            val reopened=ProjectRepository(root).load(project.id)!!
            assertEquals(0,reopened.canvasColor)
            assertEquals(.085f,reopened.layers.single().textSize,0.0001f)
            assertEquals("CENTER",reopened.layers.single().textAlignment)
        } finally { root.deleteRecursively() }
    }

    @Test fun recoversProjectFromLastValidBackupWhenCurrentFileIsCorrupt() {
        val root = createTempDir(prefix = "sound-project-recovery")
        try {
            val repo = ProjectRepository(root)
            val project = repo.create("Recover me", "recovery")
            val firstLayer = EditorLayer("first", LayerKind.TEXT, "", text = "Last valid state")
            val latestLayer = EditorLayer("latest", LayerKind.TEXT, "", text = "Newer state")

            repo.updateLayers(project.id, listOf(firstLayer))
            repo.updateLayers(project.id, listOf(latestLayer))

            val projectFile = File(File(root, project.id), "project.properties")
            projectFile.writeText("layer.count=invalid\\n")

            val recovered = ProjectRepository(root).load(project.id)

            assertNotNull(recovered)
            assertEquals(listOf(firstLayer), recovered!!.layers)
            assertTrue(File(projectFile.parentFile, "project.properties.bak").isFile)
            assertEquals(listOf(firstLayer), ProjectRepository(root).load(project.id)!!.layers)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun doesNotUseCorruptBackupWhenNoValidProjectFileExists() {
        val root = createTempDir(prefix = "sound-project-no-recovery")
        try {
            val folder = File(root, "broken").apply { mkdirs() }
            File(folder, "project.properties").writeText("layer.count=invalid\\n")
            File(folder, "project.properties.bak").writeText("layer.count=also-invalid\\n")

            assertNull(ProjectRepository(root).load("broken"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun rejectsUnsupportedTextStyleValues() {
        val root=createTempDir(prefix="sound-project-style-validation")
        try {
            val repo=ProjectRepository(root)
            val project=repo.create("Validation","style_validation")
            try {
                repo.updateLayers(project.id,listOf(EditorLayer("bad_font",LayerKind.TEXT,"",fontFamily="comic-sans")))
                fail("Expected unsupported font to be rejected")
            } catch (_:IllegalArgumentException) {}
            try {
                repo.updateLayers(project.id,listOf(EditorLayer("bad_size",LayerKind.TEXT,"",textSize=.5f)))
                fail("Expected invalid text size to be rejected")
            } catch (_:IllegalArgumentException) {}
        } finally { root.deleteRecursively() }
    }

}
