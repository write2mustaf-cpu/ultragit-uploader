package dev.ultragit.uploader.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules that decide what a "move these into that folder" means. */
class MovePlanTest {

    private fun entry(path: String) =
        GhContentEntry(name = path.substringAfterLast('/'), path = path, sha = "s-$path")

    @Test
    fun `each entry keeps its own name under the folder`() {
        val moves = MovePlan.targets(listOf(entry("build/a.apk"), entry("docs/b.txt")), "archive")

        assertEquals(listOf("build/a.apk" to "archive/a.apk", "docs/b.txt" to "archive/b.txt"), moves)
    }

    @Test
    fun `a blank folder means the repository root`() {
        val moves = MovePlan.targets(listOf(entry("build/a.apk")), "   ")

        assertEquals(listOf("build/a.apk" to "a.apk"), moves)
    }

    @Test
    fun `slashes around the folder are ignored`() {
        val moves = MovePlan.targets(listOf(entry("a.apk")), "/archive/releases/")

        assertEquals(listOf("a.apk" to "archive/releases/a.apk"), moves)
    }

    @Test
    fun `an entry already in the folder is not moved onto itself`() {
        assertTrue(MovePlan.targets(listOf(entry("archive/a.apk")), "archive").isEmpty())
        assertTrue(MovePlan.targets(listOf(entry("a.apk")), "").isEmpty())
    }

    @Test
    fun `one destination is never claimed twice`() {
        val moves = MovePlan.targets(
            listOf(entry("one/a.apk"), entry("two/a.apk")),
            "archive"
        )

        assertEquals("the first pick wins, the second cannot land on the same path", 1, moves.size)
        assertEquals("one/a.apk", moves.single().first)
    }
}
