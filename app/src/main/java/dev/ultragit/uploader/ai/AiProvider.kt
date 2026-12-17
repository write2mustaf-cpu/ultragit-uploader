package dev.ultragit.uploader.ai

/**
 * Every provider the app can talk to, with the endpoint and model it starts from. Nothing here is
 * hard-wired into the UI: a user can override the base URL and the model for any of them, and add a
 * fully custom OpenAI-compatible endpoint (a local server, a proxy, a self-hosted gateway).
 */
enum class AiProvider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    /** Where the user gets a key, shown next to the field so nobody has to search for it. */
    val keyHint: String,
    val kind: Kind,
    val editableBaseUrl: Boolean = false
) {
    OPENAI(
        id = "openai",
        label = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        keyHint = "platform.openai.com/api-keys",
        kind = Kind.OPENAI_COMPATIBLE
    ),
    OPENROUTER(
        id = "openrouter",
        label = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "openai/gpt-4o-mini",
        keyHint = "openrouter.ai/keys",
        kind = Kind.OPENAI_COMPATIBLE
    ),
    GROQ(
        id = "groq",
        label = "Groq",
        baseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        keyHint = "console.groq.com/keys",
        kind = Kind.OPENAI_COMPATIBLE
    ),
    DEEPSEEK(
        id = "deepseek",
        label = "DeepSeek",
        baseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        keyHint = "platform.deepseek.com/api_keys",
        kind = Kind.OPENAI_COMPATIBLE
    ),
    MISTRAL(
        id = "mistral",
        label = "Mistral",
        baseUrl = "https://api.mistral.ai/v1",
        defaultModel = "mistral-small-latest",
        keyHint = "console.mistral.ai/api-keys",
        kind = Kind.OPENAI_COMPATIBLE
    ),
    TOGETHER(
        id = "together",
        label = "Together AI",
        baseUrl = "https://api.together.xyz/v1",
        defaultModel = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
        keyHint = "api.together.xyz/settings/api-keys",
        kind = Kind.OPENAI_COMPATIBLE
    ),
    GEMINI(
        id = "gemini",
        label = "Google Gemini",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.0-flash",
        keyHint = "aistudio.google.com/apikey",
        kind = Kind.GEMINI
    ),
    ANTHROPIC(
        id = "anthropic",
        label = "Anthropic",
        baseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-3-5-haiku-latest",
        keyHint = "console.anthropic.com/settings/keys",
        kind = Kind.ANTHROPIC
    ),
    CUSTOM(
        id = "custom",
        label = "Custom (OpenAI-compatible)",
        baseUrl = "http://127.0.0.1:11434/v1",
        defaultModel = "llama3.2",
        keyHint = "Ollama, LM Studio, vLLM or any compatible gateway",
        kind = Kind.OPENAI_COMPATIBLE,
        editableBaseUrl = true
    );

    enum class Kind { OPENAI_COMPATIBLE, ANTHROPIC, GEMINI }

    companion object {
        fun fromId(id: String?): AiProvider = entries.firstOrNull { it.id == id } ?: OPENAI
    }
}

/** One provider, one key, one model. The key never leaves the vault except as a header. */
data class AiConfig(
    val provider: AiProvider = AiProvider.OPENAI,
    val model: String = AiProvider.OPENAI.defaultModel,
    val baseUrl: String = AiProvider.OPENAI.baseUrl,
    val maxTokens: Int = 1200,
    val temperature: Double = 0.2
) {
    val endpoint: String get() = baseUrl.trim().trimEnd('/')

    fun withProvider(provider: AiProvider): AiConfig = copy(
        provider = provider,
        model = provider.defaultModel,
        baseUrl = provider.baseUrl
    )

    companion object {
        val SUPPORTED_TEMPERATURES = listOf(0.0, 0.2, 0.5, 0.8)
    }
}

enum class AiFailure {
    NO_KEY,
    INVALID_KEY,
    MODEL_NOT_FOUND,
    RATE_LIMIT,
    QUOTA,
    BAD_URL,
    BAD_REQUEST,
    PROVIDER_DOWN,
    NETWORK,
    BAD_RESPONSE,
    LIMIT,
    CONFLICT,
    GITHUB,
    FILE_NOT_FOUND,
    PATH_REQUIRED
}

/** Carries the provider's own words so the UI can show what actually went wrong. */
class AiException(
    val failure: AiFailure,
    message: String,
    val status: Int? = null,
    val providerMessage: String? = null,
    cause: Throwable? = null
) : Exception(message, cause)
