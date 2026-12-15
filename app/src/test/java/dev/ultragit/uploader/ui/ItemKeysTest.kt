package dev.ultragit.uploader.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * A duplicated key in a LazyColumn throws `IllegalArgumentException` while scrolling, so the file row
 * and the plan row of the same file must never share a key. That crash shipped once: both lists used
 * the bare URI.
 */
class ItemKeysTest {

    private val uri = "content://com.android.externalstorage.documents/document/primary%3AMT2%2Fapks%2F%D8%AF.zip"

    @Test
    fun `a file and its plan never collide`() {
        assertNotEquals(ItemKeys.fileRow(uri), ItemKeys.planRow(uri))
    }

    @Test
    fun `a repository and a release with the same id never collide`() {
        assertNotEquals(ItemKeys.repoRow(7), ItemKeys.releaseRow(7))
    }

    @Test
    fun `every row of a selection gets its own key across both sections`() {
        val files = listOf(uri, "$uri.2", "$uri.3")

        val keys = files.map(ItemKeys::fileRow) + files.map(ItemKeys::planRow)

        assertEquals("keys must be unique across both sections", keys.size, keys.toSet().size)
    }
}
