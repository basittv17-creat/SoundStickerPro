package pro

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException

class EditingTest {
    private fun sandbox(block: (File) -> Unit) {
        val root = Files.createTempDirectory("editor").toFile()
        try { block(root) } finally { root.deleteRecursively() }
    }

    @Test fun journalRetainsFiftyStepsAndBranches() = sandbox { root ->
        val repo = ProjectRepository(root)
        val p = repo.create("name")
        val layer = EditorLayer("t",LayerKind.TEXT,"",textSize=.15f,shadow=false,strokeWidth=3f,fontFamily="monospace")
        repeat(55) { repo.updateLayers(p.id,listOf(layer.copy(text=it.toString()))) }
        repeat(50) { ProjectRepository(root).undo(p.id) }
        assertEquals("4",repo.undo(p.id)!!.layers.single().text)
        assertEquals("5",repo.redo(p.id)!!.layers.single().text)
        repo.updateLayers(p.id,listOf(layer))
        assertEquals(layer,ProjectRepository(root).redo(p.id)!!.layers.single())
        assertEquals("changed",repo.rename(p.id,"changed").name)
        assertTrue(repo.delete(p.id))
        assertNull(repo.load(p.id))
    }

    @Test fun brokenHistoryDoesNotRestoreAnOlderScene() = sandbox { root ->
        val repo = ProjectRepository(root)
        val id = repo.create("draft").id
        val layer = EditorLayer("t",LayerKind.TEXT,"",text="current")
        repo.updateLayers(id,listOf(layer))
        repo.setCanvasColor(id,123)
        repo.undo(id)
        val file = root.child(id).child("project.properties")
        val data = java.util.Properties()
        file.inputStream().use { data.load(it) }
        data.setProperty("undo.count","broken")
        file.atomic { data.store(it,null) }
        val reopened = ProjectRepository(root)
        val saved = reopened.rename(id,"new")
        assertEquals(listOf(layer),saved.layers)
        assertEquals(0,saved.canvasColor)
        assertEquals(123,reopened.redo(id)!!.canvasColor)
        assertEquals(0,reopened.undo(id)!!.canvasColor)
    }

    @Test fun lockDuplicateDeleteAndInvalidState() = sandbox { root ->
        val repo = ProjectRepository(root)
        val p = repo.create("locked")
        val l = EditorLayer("a",LayerKind.IMAGE,"image",locked=true)
        val layers = listOf(l)
        assertThrows(IllegalArgumentException::class.java) { Layers.remove(layers,l) }
        assertThrows(IllegalArgumentException::class.java) { Layers.replace(layers,l.copy(x=1f)) }
        val copied = Layers.duplicate(layers,l)
        assertNotEquals(l.id,copied.last().id)
        assertEquals(layers,Layers.remove(copied,copied.last()))
        repo.updateLayers(p.id,copied)
        for (bad in listOf(l.copy(source="../outside"),l.copy(x=Float.NaN),l.copy(textSize=0f))) {
            assertThrows(IllegalArgumentException::class.java) { repo.updateLayers(p.id,listOf(bad)) }
        }
        assertEquals(copied,repo.load(p.id)!!.layers)
    }

    @Test fun repairingConflictingVoiceFilesPreservesSticker() = sandbox { root ->
        val dir = PackStore.edit(root,"a1","pack") {
            it.child("1.webp").writeText("original")
            it.child("1.opus").writeText("opus")
            it.child("1.m4a").writeText("aac")
            it.child("tray.png").writeBytes(byteArrayOf())
        }
        dir.child("version").writeText("broken")
        assertTrue(dir.child("title").delete())
        assertEquals("a1",PackStore.list(root).single().displayTitle())
        PackStore.edit(root,"a1","recovered") { it.child("1.webp").removeSounds() }
        assertEquals("recovered",dir.title())
        assertTrue(dir.version().toLong() > 0)
        assertNull(dir.child("1.webp").voice())
        assertEquals("original",dir.child("1.webp").readText())
    }

    @Test fun storageFailuresAndCancellationPreserveOriginal() = sandbox { root ->
        val file = File(root,"original").apply { writeText("ok") }
        assertThrows(StorageFull::class.java) { "payload".byteInputStream().copyLimited(file,20) { 1L } }
        assertThrows(TooLarge::class.java) { "payload".byteInputStream().copyLimited(file,1) }
        assertThrows(CancellationException::class.java) { file.atomic { throw CancellationException() } }
        assertEquals("ok",file.readText())
        assertEquals(1,root.list()!!.size)
        val dir = PackStore.edit(root,"a1","pack") { it.child("1.webp").writeText("first") }
        val version = dir.version()
        assertThrows(InvalidSound::class.java) {
            PackStore.edit(root,"a1") { it.child("1.webp").writeText("replacement"); throw InvalidSound() }
        }
        assertEquals("first",dir.child("1.webp").readText())
        assertEquals(version,dir.version())
        assertThrows(CancellationException::class.java) {
            PackStore.edit(root,"v2","batch") { throw CancellationException() }
        }
        assertFalse(root.child("v2").exists())
        PackStore.edit(root,"a1","new title") {}
        assertNotEquals(version,dir.version())
    }

    @Test fun corruptMetadataAndSymlinks() = sandbox { root ->
        val file = root.child("1.webp").apply { writeText("ok") }
        val sidecar = root.child("1.meta").apply { writeText("emoji=x") }
        assertEquals(StickerMetadata(),StickerMetadataStore.read(file))
        assertThrows(IllegalArgumentException::class.java) { StickerMetadata("🙂🙂🙂🙂").tags() }
        assertEquals(listOf("❤️","👩‍🍳"),StickerMetadata("❤️👩‍🍳").tags())
        sidecar.delete()
        Files.createSymbolicLink(sidecar.toPath(),file.toPath())
        assertThrows(IllegalArgumentException::class.java) { StickerMetadataStore.write(file,StickerMetadata()) }
        assertThrows(IllegalArgumentException::class.java) { root.child("../outside") }
        assertEquals("ok",file.readText())
    }

    @Test fun projectCannotReferenceAnotherProjectsMedia() = sandbox { root ->
        val repo = ProjectRepository(root)
        val a = repo.create("first")
        val b = repo.create("second")
        val source = repo.media(a.id).child("asset-photo").apply { writeText("private") }
        val layer = EditorLayer("photo",LayerKind.IMAGE,source.path)
        repo.updateLayers(a.id,listOf(layer))
        assertThrows(IllegalArgumentException::class.java) { repo.updateLayers(b.id,listOf(layer)) }
        assertEquals(layer,repo.load(a.id)!!.layers.single())
        assertTrue(repo.load(b.id)!!.layers.isEmpty())
    }

    @Test fun interruptedDirectorySwapRecoversOriginal() = sandbox { root ->
        val original = PackStore.edit(root,"a1","original") {}
        assertTrue(original.renameTo(File(root,".old-a1")))
        val stage = File(root,".stage-a1").apply { mkdir() }
        stage.child("title").writeText("partial")
        assertEquals("original",PackStore.list(root).single().title())
        assertFalse(stage.exists())
    }

    @Test fun codecCreationFailureIsReportedWithoutSwallowingCancellation() {
        assertThrows(UnsupportedMedia::class.java) { requiredCodec<Unit> { throw java.io.IOException() } }
        assertThrows(UnsupportedMedia::class.java) { requiredCodec<Unit> { throw IllegalArgumentException() } }
        assertThrows(CancellationException::class.java) { requiredCodec<Unit> { throw CancellationException() } }
    }

    @Test fun onboardingAndFiveDays() {
        assertTrue(Reminders.offerTour(false,null))
        assertFalse(Reminders.offerTour(true,null))
        assertFalse(Reminders.offerTour(false,0))
        assertTrue(Reminders.due(0,1))
        assertFalse(Reminders.due(1,Reminders.INTERVAL))
        assertTrue(Reminders.due(1,Reminders.INTERVAL+1))
        assertFalse(Reminders.due(100,50))
    }
}
