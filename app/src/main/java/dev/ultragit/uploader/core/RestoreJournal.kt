package dev.ultragit.uploader.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What a restore has already put on disk. Written after every appended part so a process that dies
 * at 90% of a 50 GB release resumes there instead of starting over.
 */
@Serializable
data class RestoreJournal(
    val owner: String,
    val repo: String,
    val releaseId: Long,
    val releaseName: String,
    /** The user-chosen destination, so a resume does not need a second file picker. */
    val target: String,
    val originalName: String,
    val size: Long,
    val sha256: String,
    val appendedParts: List<String> = emptyList(),
    val appendedBytes: Long = 0
) {
    companion object {
        const val FILE_NAME = "journal.json"

        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

        fun read(dir: File): RestoreJournal? {
            val file = File(dir, FILE_NAME)
            if (!file.exists()) return null
            return runCatching { json.decodeFromString(serializer(), file.readText()) }.getOrNull()
        }

        /** Written through a temporary file: a kill mid-write must not destroy the journal. */
        fun write(dir: File, journal: RestoreJournal) {
            dir.mkdirs()
            val file = File(dir, FILE_NAME)
            val temp = File(dir, "$FILE_NAME.tmp")
            temp.writeText(json.encodeToString(serializer(), journal))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }
    }
}
