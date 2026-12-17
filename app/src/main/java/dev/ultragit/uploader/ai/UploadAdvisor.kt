package dev.ultragit.uploader.ai

import dev.ultragit.uploader.core.ArchiveLimits
import dev.ultragit.uploader.core.FileKinds
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.GitHubLimits
import dev.ultragit.uploader.core.StrategySelector
import dev.ultragit.uploader.core.UploadStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Asks a model what to do with a file, then checks the answer against the limits GitHub actually
 * enforces. The model proposes; this object disposes. A suggestion that the platform would reject
 * (a 3 GB commit, a 5 GB LFS object) is replaced by the locally computed plan and the substitution is
 * reported, so the app never plans an upload that cannot work.
 */
object UploadAdvisor {

    private const val MIB = 1024L * 1024L

    enum class Source { AI, LOCAL }

    enum class Note {
        STRATEGY_REJECTED_BY_LIMITS,
        PART_SIZE_CLAMPED,
        TAG_SANITIZED,
        MESSAGE_TRUNCATED,
        REASON_EMPTY
    }

    data class Facts(
        val fileName: String,
        val sizeBytes: Long,
        val mimeType: String? = null,
        val repo: String = "",
        val branch: String = "main",
        val isPrivateRepo: Boolean = false,
        val preferLfs: Boolean = false,
        val unpackArchives: Boolean = true,
        /** ISO code of the UI language, so the model answers in the language the user reads. */
        val language: String = "en"
    ) {
        val isArchive: Boolean get() = FileKinds.isArchive(fileName)
        val isZip: Boolean get() = FileKinds.isZip(fileName)
    }

    data class Advice(
        val strategy: UploadStrategy,
        val partMiB: Int,
        val releaseTag: String?,
        val commitMessage: String,
        val reason: String,
        val source: Source,
        val notes: List<Note> = emptyList()
    )

    fun systemPrompt(language: String): String = """
        You plan file uploads to GitHub for an Android app. Answer with one JSON object and nothing
        else: no prose, no code fence.

        Hard limits you must respect:
        - a file committed through the Contents API must be <= ${GitHubLimits.REPO_API_SAFE_LIMIT / MIB} MiB
        - a release asset is <= ${GitHubLimits.RELEASE_ASSET_LIMIT / MIB} MiB (2 GiB)
        - a Git LFS object is <= ${GitHubLimits.LFS_OBJECT_LIMIT / MIB} MiB
        - a chunked release splits the file into parts of 8..1984 MiB and uploads each as its own asset
        - unpacking an archive into a commit is only worth it for ZIP files <= ${ArchiveLimits.MAX_TOTAL_BYTES / MIB} MiB

        Strategies: REPO_COMMIT, REPO_TREE (unpack a ZIP into files), LFS, RELEASE_ASSET, CHUNKED_RELEASE.

        Answer exactly:
        {"strategy":"...","part_mib":512,"release_tag":"v1.0.0","commit_message":"...","reason":"..."}
        "part_mib" only matters for CHUNKED_RELEASE; use 0 otherwise. "release_tag" may be null.
        Write "reason" in ${languageName(language)}, in one sentence, for a non-technical user.
    """.trimIndent()

    fun userPrompt(facts: Facts): String = buildString {
        appendLine("File: ${facts.fileName}")
        appendLine("Size: ${facts.sizeBytes} bytes (${Formatting.bytes(facts.sizeBytes)})")
        appendLine("Type: ${facts.mimeType ?: "unknown"}${if (facts.isArchive) ", archive" else ""}")
        if (facts.repo.isNotBlank()) {
            appendLine("Repository: ${facts.repo} (${if (facts.isPrivateRepo) "private" else "public"})")
            appendLine("Branch: ${facts.branch}")
        }
        appendLine("User prefers Git LFS when it fits: ${facts.preferLfs}")
        appendLine("User allows unpacking ZIP archives into a commit: ${facts.unpackArchives}")
    }

    suspend fun advise(client: AiClient, config: AiConfig, facts: Facts): Advice {
        val answer = client.complete(config, systemPrompt(facts.language), userPrompt(facts))
        return parse(answer, facts)
    }

    /**
     * Validates the model's JSON. Throws [AiException] with [AiFailure.BAD_RESPONSE] when there is no
     * JSON to read, because silently ignoring a broken answer would look like the app ignored the user.
     */
    fun parse(answer: String, facts: Facts): Advice {
        val json = extractJson(answer)
            ?: throw AiException(AiFailure.BAD_RESPONSE, "The model did not answer with JSON")
        val notes = mutableListOf<Note>()

        val rawStrategy = json.string("strategy")?.trim()?.uppercase()
        val proposed = UploadStrategy.entries.firstOrNull { it.name == rawStrategy && it != UploadStrategy.AUTO }
        val local = local(facts)

        val strategy = when {
            proposed == null -> {
                notes += Note.STRATEGY_REJECTED_BY_LIMITS
                local.strategy
            }

            !feasible(proposed, facts) -> {
                notes += Note.STRATEGY_REJECTED_BY_LIMITS
                local.strategy
            }

            else -> proposed
        }

        val partMiB = when (strategy) {
            UploadStrategy.CHUNKED_RELEASE -> {
                val asked = json.int("part_mib")?.takeIf { it > 0 } ?: local.partMiB
                val clamped = asked.coerceIn((GitHubLimits.MIN_PART_SIZE / MIB).toInt(), MAX_PART_MIB)
                if (clamped != asked) notes += Note.PART_SIZE_CLAMPED
                // A part larger than the file would leave one part and no benefit.
                val ceiling = ((facts.sizeBytes + MIB - 1) / MIB).coerceAtLeast(1L).toInt()
                clamped.coerceAtMost(ceiling.coerceAtLeast((GitHubLimits.MIN_PART_SIZE / MIB).toInt()))
            }

            else -> 0
        }

        val rawTag = json.string("release_tag")?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }
        val tag = rawTag?.let { sanitizeTag(it) }
        if (rawTag != null && tag != rawTag) notes += Note.TAG_SANITIZED
        val releaseTag = when {
            strategy.isReleaseFamily -> tag ?: local.releaseTag
            else -> null
        }

        val rawMessage = json.string("commit_message")?.trim().orEmpty()
        val message = when {
            rawMessage.isBlank() -> local.commitMessage
            rawMessage.length > 200 -> {
                notes += Note.MESSAGE_TRUNCATED
                rawMessage.take(200)
            }

            else -> rawMessage.replace('\n', ' ')
        }

        val reason = json.string("reason")?.trim()?.take(400)?.takeIf { it.isNotBlank() }
            ?: run {
                notes += Note.REASON_EMPTY
                local.reason
            }

        return Advice(
            strategy = strategy,
            partMiB = partMiB,
            releaseTag = releaseTag,
            commitMessage = message,
            reason = reason,
            source = Source.AI,
            notes = notes
        )
    }

    /** The plan the app would pick on its own. Also the fallback when the model misbehaves. */
    fun local(facts: Facts): Advice {
        val plan = StrategySelector.select(
            size = facts.sizeBytes.coerceAtLeast(1),
            requested = UploadStrategy.AUTO,
            preferLfs = facts.preferLfs,
            releaseRequested = false,
            manualPartSize = null,
            fileName = facts.fileName,
            unpackArchives = facts.unpackArchives
        )
        val parts = plan.parts.size
        val partMiB = if (plan.strategy == UploadStrategy.CHUNKED_RELEASE) {
            (plan.chunkSize / MIB).toInt().coerceIn((GitHubLimits.MIN_PART_SIZE / MIB).toInt(), MAX_PART_MIB)
        } else {
            0
        }
        val reason = when (plan.strategy) {
            UploadStrategy.REPO_COMMIT -> "The file fits the repository limit, so it is committed directly."
            UploadStrategy.REPO_TREE -> "The archive fits the unpacking budget, so its files are committed."
            UploadStrategy.LFS -> "Git LFS holds this file and keeps the repository history small."
            UploadStrategy.RELEASE_ASSET -> "The file is too big for a commit, so it becomes a release asset."
            UploadStrategy.CHUNKED_RELEASE ->
                "The file is larger than one release asset, so it is split into $parts parts of $partMiB MiB."

            UploadStrategy.AUTO -> "Chosen automatically."
        }
        return Advice(
            strategy = plan.strategy,
            partMiB = partMiB,
            releaseTag = if (plan.strategy.isReleaseFamily) defaultTag() else null,
            commitMessage = "Add ${facts.fileName} (${Formatting.bytes(facts.sizeBytes)})",
            reason = reason,
            source = Source.LOCAL
        )
    }

    fun feasible(strategy: UploadStrategy, facts: Facts): Boolean {
        val size = facts.sizeBytes
        return when (strategy) {
            UploadStrategy.REPO_COMMIT -> size in 1..GitHubLimits.REPO_API_SAFE_LIMIT
            UploadStrategy.REPO_TREE -> facts.isZip && size in 1..ArchiveLimits.MAX_TOTAL_BYTES
            UploadStrategy.LFS -> size in 1..GitHubLimits.LFS_OBJECT_LIMIT
            UploadStrategy.RELEASE_ASSET -> size in 1..GitHubLimits.RELEASE_ASSET_LIMIT
            UploadStrategy.CHUNKED_RELEASE -> size > 0
            UploadStrategy.AUTO -> false
        }
    }

    private const val MAX_PART_MIB = 1984

    private fun defaultTag(): String {
        val now = java.time.LocalDateTime.now()
        val stamp = "%04d%02d%02d-%02d%02d".format(now.year, now.monthValue, now.dayOfMonth, now.hour, now.minute)
        return "v$stamp"
    }

    /**
     * Git accepts almost anything in a tag, but a tag with spaces or `..` is rejected at push time.
     * Spaces are dropped and every other run of unsupported characters becomes a single dash.
     */
    private fun sanitizeTag(raw: String): String {
        val cleaned = raw.trim()
            .replace(" ", "")
            .replace(Regex("[^A-Za-z0-9._-]+"), "-")
            .trim('-', '.')
            .replace(Regex("-{2,}"), "-")
        return cleaned.take(100).ifBlank { defaultTag() }
    }

    /** Models like to wrap JSON in a fence or a sentence; the object is what matters. */
    internal fun extractJson(text: String): JsonObject? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val slice = text.substring(start, end + 1)
        return runCatching { Json.parseToJsonElement(slice) as? JsonObject }.getOrNull()
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt()

    private fun languageName(code: String): String = when (code.lowercase().take(2)) {
        "ar" -> "Arabic"
        "ru" -> "Russian"
        else -> "English"
    }
}
