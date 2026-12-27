package pro

import java.io.File

/** Deterministic, local-only names and IDs for automatically generated sticker packs. */
object PackNaming {
    fun nextId(root: File, prefix: String): String {
        require(prefix == "a" || prefix == "v")
        val used = PackStore.list(root).mapTo(mutableSetOf()) { it.name }
        var stamp = System.currentTimeMillis()
        while (prefix + stamp in used) stamp++
        return prefix + stamp
    }

    fun nextTitle(root: File, baseName: String): String {
        val base = baseName.trim().take(60).ifBlank { "Sticker Pack" }
        val used = PackStore.list(root).mapNotNull {
            runCatching { it.displayTitle().trim() }.getOrNull()
        }.toSet()
        var number = 1
        while ("$base $number" in used) number++
        return "$base $number"
    }
}
