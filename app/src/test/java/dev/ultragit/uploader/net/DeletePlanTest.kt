package dev.ultragit.uploader.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a picked row means when the tree write needs blob paths. */
class DeletePlanTest {

    private val tree = listOf(
        GhTreeEntry(path = "docs", type = "tree", sha = "t1"),
        GhTreeEntry(path = "docs/a.txt", sha = "a1"),
        GhTreeEntry(path = "docs/deep/b.txt", sha = "b1"),
        GhTreeEntry(path = "readme.md", sha = "r1")
    )

    private fun file(path: String) = GhContentEntry(name = path.substringAfterLast('/'), path = path, sha = "x", type = "file")
    private fun dir(path: String) = GhContentEntry(name = path, path = path, sha = "t1", type = "dir")

    @Test
    fun `a folder stands for every blob under it`() {
        assertEquals(listOf("docs/a.txt", "docs/deep/b.txt"), DeletePlan.paths(listOf(dir("docs")), tree))
    }

    @Test
    fun `a file stands for itself`() {
        assertEquals(listOf("readme.md"), DeletePlan.paths(listOf(file("readme.md")), tree))
    }

    @Test
    fun `a mixed selection keeps the order it was picked in and never repeats`() {
        val paths = DeletePlan.paths(
            listOf(dir("docs"), file("readme.md"), file("docs/a.txt")),
            tree
        )

        assertEquals(listOf("docs/a.txt", "docs/deep/b.txt", "readme.md"), paths)
    }

    @Test
    fun `a row that is no longer in the tree contributes nothing`() {
        assertTrue(DeletePlan.paths(listOf(file("gone.txt")), tree).isEmpty())
        assertTrue(DeletePlan.paths(listOf(dir("gone")), tree).isEmpty())
    }

    @Test
    fun `a folder name that only shares a prefix is not swallowed`() {
        val tree = listOf(GhTreeEntry(path = "docs2/x.txt", sha = "x1"))

        assertTrue(DeletePlan.paths(listOf(dir("docs")), tree).isEmpty())
    }
}
