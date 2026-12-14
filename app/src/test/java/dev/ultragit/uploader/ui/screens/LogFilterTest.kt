package dev.ultragit.uploader.ui.screens

import dev.ultragit.uploader.data.db.LogEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class LogFilterTest {

    private val logs = listOf(
        LogEntity(id = 1, ts = 1, level = "INFO", tag = "upload", message = "queued"),
        LogEntity(id = 2, ts = 2, level = "WARN", tag = "queue", message = "waiting for wifi"),
        LogEntity(id = 3, ts = 3, level = "ERROR", tag = "upload", message = "HTTP 413"),
        LogEntity(id = 4, ts = 4, level = "ERROR", tag = "hash", message = "digest mismatch")
    )

    @Test
    fun `errors filter keeps only errors`() {
        assertEquals(listOf(3L, 4L), visibleLogs(logs, "errors").map { it.id })
    }

    @Test
    fun `warnings filter keeps warnings and errors`() {
        assertEquals(listOf(2L, 3L, 4L), visibleLogs(logs, "warnings").map { it.id })
    }

    @Test
    fun `the default filter keeps everything in order`() {
        assertEquals(listOf(1L, 2L, 3L, 4L), visibleLogs(logs, "all").map { it.id })
    }
}
