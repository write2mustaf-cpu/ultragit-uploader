package dev.ultragit.uploader.ai

/**
 * Rewrites one text file of a repository from a plain-language instruction. The model returns the
 * whole file, because a patch format it half-remembers is how silent corruption starts.
 */
object EditAssistant {

    /** Above this the request costs more than the edit is worth, and providers truncate anyway. */
    const val MAX_CHARS = 200_000

    /** Past this a small-context model refuses the request, so the editor warns before the call. */
    const val COMFORTABLE_TOKENS = 32_000

    /** About four characters per token for code and prose; a hint for the user, not a tokenizer. */
    fun estimateTokens(chars: Int): Int = chars / 4

    data class Request(
        val path: String,
        val content: String,
        val instruction: String,
        val language: String = "en"
    )

    fun systemPrompt(language: String): String = """
        You edit files in a GitHub repository. Return the complete new file content and nothing else:
        no explanation, no code fence, no diff. Keep the file's language, indentation and line endings.
        If the instruction cannot be applied, return the file unchanged.
        Comments and any text you write inside the file must be in ${languageName(language)} only when the
        instruction asks for text; otherwise keep the file's existing language.
    """.trimIndent()

    fun userPrompt(request: Request): String = buildString {
        appendLine("Path: ${request.path}")
        appendLine("Instruction: ${request.instruction}")
        appendLine("Current content follows between the markers.")
        appendLine("<<<FILE")
        appendLine(request.content)
        appendLine("FILE>>>")
    }

    suspend fun edit(client: AiClient, config: AiConfig, request: Request): String {
        validate(request)
        val answer = client.complete(
            config.copy(maxTokens = maxOf(config.maxTokens, 4000)),
            systemPrompt(request.language),
            userPrompt(request)
        )
        return extractFile(answer)
    }

    fun validate(request: Request) {
        if (request.instruction.isBlank()) {
            throw AiException(AiFailure.BAD_REQUEST, "The instruction is empty")
        }
        if (request.content.length > MAX_CHARS) {
            throw AiException(
                AiFailure.LIMIT,
                "The file is ${request.content.length} characters; the editor stops at $MAX_CHARS"
            )
        }
        if (request.content.contains('\u0000')) {
            throw AiException(AiFailure.LIMIT, "Binary files cannot be edited as text")
        }
    }

    /**
     * A model told not to use a fence still uses one about half the time. Only the fence is removed:
     * an answer without one is the file as the model wrote it, trailing newline included.
     */
    fun extractFile(answer: String): String {
        if (!answer.trimStart().startsWith("```")) return answer
        var text = answer.trimStart()
        val firstNewline = text.indexOf('\n')
        if (firstNewline < 0) return answer
        text = text.substring(firstNewline + 1)
        val closing = text.lastIndexOf("```")
        if (closing >= 0) text = text.substring(0, closing)
        return text.trimEnd('\n')
    }

    private fun languageName(code: String): String = when (code.lowercase().take(2)) {
        "ar" -> "Arabic"
        "ru" -> "Russian"
        else -> "English"
    }
}

/**
 * Line counts for the preview card. Trimming the common prefix and suffix and calling the rest
 * "removed then added" is what a reviewer needs (did this rewrite one block or the whole file?), and
 * it stays linear on a 200 KB file where a full LCS would not.
 */
object TextDiff {

    enum class Kind { SAME, ADDED, REMOVED }

    data class Line(val kind: Kind, val text: String)

    data class Result(
        val added: Int,
        val removed: Int,
        val totalLines: Int,
        val preview: List<Line>,
        val identical: Boolean
    ) {
        /**
         * A model that refuses, or truncates, returns prose or a fragment where the file was. Both
         * look like a huge deletion here, which is exactly what the user must be warned about before
         * a commit — the diff still shows what happened either way.
         */
        val looksDestructive: Boolean
            get() = !identical &&
                totalLines >= 12 &&
                removed * 4 > totalLines * 3 &&
                added * 4 < totalLines
    }

    fun between(old: String, new: String, previewLimit: Int = 12): Result {
        val oldLines = old.lines()
        if (old == new) return Result(0, 0, oldLines.size, emptyList(), identical = true)
        val newLines = new.lines()

        var prefix = 0
        val shortest = minOf(oldLines.size, newLines.size)
        while (prefix < shortest && oldLines[prefix] == newLines[prefix]) prefix++

        var suffix = 0
        while (suffix < shortest - prefix &&
            oldLines[oldLines.size - 1 - suffix] == newLines[newLines.size - 1 - suffix]
        ) {
            suffix++
        }

        val removedLines = oldLines.subList(prefix, oldLines.size - suffix)
        val addedLines = newLines.subList(prefix, newLines.size - suffix)

        val preview = buildList {
            addAll(removedLines.take(previewLimit).map { Line(Kind.REMOVED, it) })
            addAll(addedLines.take(previewLimit).map { Line(Kind.ADDED, it) })
        }
        return Result(
            added = addedLines.size,
            removed = removedLines.size,
            totalLines = oldLines.size,
            preview = preview,
            identical = addedLines.isEmpty() && removedLines.isEmpty()
        )
    }
}
