package pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PackNamingTest {
    @Test fun generatedPackNamesAndIdsAreUnique() {
        val root = createTempDir(prefix = "automatic-packs")
        try {
            val firstId = PackNaming.nextId(root, "a")
            val firstTitle = PackNaming.nextTitle(root, "Sticker Pack")
            PackStore.edit(root, firstId, firstTitle) {}

            val secondId = PackNaming.nextId(root, "a")
            val secondTitle = PackNaming.nextTitle(root, "Sticker Pack")
            PackStore.edit(root, secondId, secondTitle) {}

            assertNotEquals(firstId, secondId)
            assertEquals("Sticker Pack 1", firstTitle)
            assertEquals("Sticker Pack 2", secondTitle)
            assertEquals(2, PackStore.list(root).size)
        } finally {
            root.deleteRecursively()
        }
    }
}
