package dev.ultragit.uploader.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * One call shape for every provider. The three wire formats differ in headers, body and where the
 * text hides in the response, and nothing else; keeping them here means the advisor and the editor
 * never learn which provider answered.
 */
class AiClient(
    private val http: OkHttpClient = defaultHttp(),
    /** Reads the key on every call so a key edited in the UI is used without rebuilding anything. */
    private val keyProvider: (AiProvider) -> String?
) {

    suspend fun complete(config: AiConfig, system: String, user: String): String {
        val key = keyProvider(config.provider)?.trim().orEmpty()
        if (key.isEmpty() && config.provider != AiProvider.CUSTOM) {
            throw AiException(AiFailure.NO_KEY, "No API key for ${config.provider.label}")
        }
        if (config.endpoint.isBlank()) throw AiException(AiFailure.BAD_URL, "Empty base URL")
        val (url, request) = when (config.provider.kind) {
            AiProvider.Kind.OPENAI_COMPATIBLE -> openAiRequest(config, key, system, user)
            AiProvider.Kind.ANTHROPIC -> anthropicRequest(config, key, system, user)
            AiProvider.Kind.GEMINI -> geminiRequest(config, key, system, user)
        }
        val body = execute(request, url, config.provider)
        // A provider behind a proxy can answer 200 with HTML, a truncated stream or an empty body.
        // That must surface as a readable failure, never as a serialization exception out of a
        // coroutine — which would take the whole app down instead of showing a card.
        val text = try {
            when (config.provider.kind) {
                AiProvider.Kind.OPENAI_COMPATIBLE -> openAiText(body)
                AiProvider.Kind.ANTHROPIC -> anthropicText(body)
                AiProvider.Kind.GEMINI -> geminiText(body)
            }
        } catch (e: AiException) {
            throw e
        } catch (e: Exception) {
            throw AiException(AiFailure.BAD_RESPONSE, "Unreadable answer: ${e.message ?: e::class.simpleName}", cause = e)
        }
        if (text.isBlank()) throw AiException(AiFailure.BAD_RESPONSE, "The model returned nothing")
        return text
    }

    /**
     * What "test the key" means here: ask the provider which models the key can see. Anthropic has no
     * such endpoint, so a one-token message is the honest equivalent.
     */
    suspend fun probe(config: AiConfig): List<String> {
        val key = keyProvider(config.provider)?.trim().orEmpty()
        if (key.isEmpty() && config.provider != AiProvider.CUSTOM) {
            throw AiException(AiFailure.NO_KEY, "No API key for ${config.provider.label}")
        }
        if (config.endpoint.isBlank()) throw AiException(AiFailure.BAD_URL, "Empty base URL")
        return when (config.provider.kind) {
            AiProvider.Kind.OPENAI_COMPATIBLE -> {
                val request = base(config.endpoint + "/models")
                    .header("Authorization", "Bearer $key")
                    .get()
                    .build()
                val body = execute(request, "models", config.provider)
                try {
                    (Json.parseToJsonElement(body) as? JsonObject)
                        ?.get("data")?.jsonArray
                        ?.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNullSafe() }
                        ?.sorted()
                        ?: throw AiException(AiFailure.BAD_RESPONSE, "No model list in the answer")
                } catch (e: AiException) {
                    throw e
                } catch (e: Exception) {
                    throw AiException(AiFailure.BAD_RESPONSE, "Unreadable model list", cause = e)
                }
            }

            AiProvider.Kind.GEMINI -> {
                val request = base(config.endpoint + "/models?pageSize=50")
                    .header("x-goog-api-key", key)
                    .get()
                    .build()
                val body = execute(request, "models", config.provider)
                try {
                    (Json.parseToJsonElement(body) as? JsonObject)
                        ?.get("models")?.jsonArray
                        ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNullSafe() }
                        ?.map { it.removePrefix("models/") }
                        ?.sorted()
                        ?: throw AiException(AiFailure.BAD_RESPONSE, "No model list in the answer")
                } catch (e: AiException) {
                    throw e
                } catch (e: Exception) {
                    throw AiException(AiFailure.BAD_RESPONSE, "Unreadable model list", cause = e)
                }
            }

            AiProvider.Kind.ANTHROPIC -> {
                // No listing endpoint: prove the key with the cheapest possible real call.
                complete(config.copy(maxTokens = 8), "Reply with the single word ok.", "ping")
                listOf(config.model)
            }
        }
    }

    // ------------------------------------------------------------------ request builders

    private fun openAiRequest(config: AiConfig, key: String, system: String, user: String): Pair<String, Request> {
        val payload = buildJsonObject {
            put("model", config.model)
            put("temperature", config.temperature)
            put("max_tokens", config.maxTokens)
            put(
                "messages",
                buildJsonArray {
                    add(buildJsonObject { put("role", "system"); put("content", system) })
                    add(buildJsonObject { put("role", "user"); put("content", user) })
                }
            )
        }
        val request = base(config.endpoint + "/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return "chat/completions" to request
    }

    private fun anthropicRequest(config: AiConfig, key: String, system: String, user: String): Pair<String, Request> {
        val payload = buildJsonObject {
            put("model", config.model)
            put("max_tokens", config.maxTokens)
            put("temperature", config.temperature)
            put("system", system)
            put(
                "messages",
                buildJsonArray { add(buildJsonObject { put("role", "user"); put("content", user) }) }
            )
        }
        val request = base(config.endpoint + "/messages")
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return "messages" to request
    }

    private fun geminiRequest(config: AiConfig, key: String, system: String, user: String): Pair<String, Request> {
        val payload = buildJsonObject {
            put(
                "system_instruction",
                buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", system) }) })
                }
            )
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray { add(buildJsonObject { put("text", user) }) })
                        }
                    )
                }
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("temperature", config.temperature)
                    put("maxOutputTokens", config.maxTokens)
                }
            )
        }
        val model = config.model.removePrefix("models/")
        val request = base("${config.endpoint}/models/$model:generateContent")
            .header("x-goog-api-key", key)
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return "generateContent" to request
    }

    private fun base(url: String): Request.Builder =
        Request.Builder().url(url).header("Content-Type", "application/json")

    // ------------------------------------------------------------------ transport

    private suspend fun execute(request: Request, label: String, provider: AiProvider): String =
        withContext(Dispatchers.IO) {
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AiException(
                    AiFailure.NETWORK,
                    "${provider.label}: ${e.message ?: "connection failed"}",
                    providerMessage = e.message
                )
            }
            response.use {
                val text = it.body?.string().orEmpty()
                if (it.isSuccessful) return@withContext text
                throw mapError(it.code, text, provider, label)
            }
        }

    private fun mapError(status: Int, body: String, provider: AiProvider, label: String): AiException {
        val providerMessage = runCatching {
            val json = Json.parseToJsonElement(body) as? JsonObject
            val error = json?.get("error")
            when (error) {
                is JsonObject -> error["message"]?.jsonPrimitive?.contentOrNullSafe()
                else -> error?.jsonPrimitive?.contentOrNullSafe()
            } ?: json?.get("message")?.jsonPrimitive?.contentOrNullSafe()
        }.getOrNull() ?: body.take(300).ifBlank { null }

        val failure = when (status) {
            401, 403 -> AiFailure.INVALID_KEY
            404 -> AiFailure.MODEL_NOT_FOUND
            429 -> if (body.contains("insufficient_quota", true) || body.contains("quota", true)) {
                AiFailure.QUOTA
            } else {
                AiFailure.RATE_LIMIT
            }
            400, 422 -> AiFailure.BAD_REQUEST
            in 500..599 -> AiFailure.PROVIDER_DOWN
            else -> AiFailure.BAD_REQUEST
        }
        return AiException(
            failure,
            "${provider.label} HTTP $status on $label: ${providerMessage ?: "no message"}",
            status = status,
            providerMessage = providerMessage
        )
    }

    // ------------------------------------------------------------------ response readers

    private fun openAiText(body: String): String {
        val json = Json.parseToJsonElement(body) as? JsonObject
            ?: throw AiException(AiFailure.BAD_RESPONSE, "Answer is not JSON")
        val message = json["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
        val content = message?.get("content")
        // Some gateways answer with an array of parts instead of a single string.
        val text = when (content) {
            is JsonArray -> content.mapNotNull {
                it.jsonObject["text"]?.jsonPrimitive?.contentOrNullSafe()
            }.joinToString("")

            is JsonObject -> null
            else -> content?.jsonPrimitive?.contentOrNullSafe()
        }
        return text?.takeIf { it.isNotBlank() }
            ?: throw AiException(AiFailure.BAD_RESPONSE, "The answer carried no text")
    }

    private fun anthropicText(body: String): String {
        val json = Json.parseToJsonElement(body) as? JsonObject
            ?: throw AiException(AiFailure.BAD_RESPONSE, "Answer is not JSON")
        val text = json["content"]?.jsonArray
            ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNullSafe() }
            ?.joinToString("")
            .orEmpty()
        return text.takeIf { it.isNotBlank() }
            ?: throw AiException(AiFailure.BAD_RESPONSE, "The answer carried no text")
    }

    private fun geminiText(body: String): String {
        val json = Json.parseToJsonElement(body) as? JsonObject
            ?: throw AiException(AiFailure.BAD_RESPONSE, "Answer is not JSON")
        if (json["promptFeedback"]?.jsonObject?.get("blockReason") != null) {
            throw AiException(AiFailure.BAD_REQUEST, "The provider blocked the prompt")
        }
        val text = json["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNullSafe() }
            ?.joinToString("")
            .orEmpty()
        return text.takeIf { it.isNotBlank() }
            ?: throw AiException(AiFailure.BAD_RESPONSE, "The answer carried no text")
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}

/** `contentOrNull` is not available on every kotlinx.serialization version this project pins. */
internal fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
    if (this is kotlinx.serialization.json.JsonNull) null else content
