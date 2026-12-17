package dev.ultragit.uploader.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.ultragit.uploader.AppContainer
import dev.ultragit.uploader.ai.AiConfig
import dev.ultragit.uploader.ai.AiException
import dev.ultragit.uploader.ai.AiFailure
import dev.ultragit.uploader.ai.AiFailures
import dev.ultragit.uploader.ai.AiProvider
import dev.ultragit.uploader.ai.EditAssistant
import dev.ultragit.uploader.ai.TextDiff
import dev.ultragit.uploader.ai.UploadAdvisor
import dev.ultragit.uploader.core.Base64Codec
import dev.ultragit.uploader.core.SourceFile
import dev.ultragit.uploader.net.GhRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Everything the assistant screen does. It owns no upload state: applying an advice is a callback the
 * screen hands back to [AppViewModel], so the AI can propose but never silently change a plan.
 */
class AiViewModel(private val container: AppContainer) : ViewModel() {

    data class State(
        val provider: AiProvider = AiProvider.OPENAI,
        val model: String = AiProvider.OPENAI.defaultModel,
        val baseUrl: String = AiProvider.OPENAI.baseUrl,
        val hasKey: Boolean = false,
        val maskedKey: String? = null,
        val busy: Boolean = false,
        val models: List<String> = emptyList(),
        val status: Status? = null,
        val failure: AiFailure? = null,
        val error: String? = null,
        val advice: UploadAdvisor.Advice? = null,
        val adviceFile: String? = null,
        val path: String = "",
        val original: String? = null,
        val edited: String? = null,
        val diff: TextDiff.Result? = null,
        val commitMessage: String = "",
        val committed: Boolean = false,
        /** A rewrite GitHub refused because the file moved on. Kept so a reload does not lose it. */
        val pendingEdit: String? = null
    ) {
        val configured: Boolean get() = hasKey || provider == AiProvider.CUSTOM
    }

    /** Something worth telling the user once, in their language: a code plus an optional detail. */
    data class Status(val code: String, val detail: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        val settings = container.settings.current
        val provider = AiProvider.fromId(settings.aiProvider)
        _state.value = State(
            provider = provider,
            model = settings.aiModel.ifBlank { provider.defaultModel },
            baseUrl = settings.aiBaseUrl.ifBlank { provider.baseUrl }
        )
        refreshKeyState()
    }

    // ------------------------------------------------------------------ configuration

    fun selectProvider(provider: AiProvider) {
        val settings = container.settings.current
        val model = if (settings.aiProvider == provider.id) settings.aiModel.ifBlank { provider.defaultModel }
        else provider.defaultModel
        val base = if (settings.aiProvider == provider.id) settings.aiBaseUrl.ifBlank { provider.baseUrl }
        else provider.baseUrl
        _state.update {
            it.copy(
                provider = provider,
                model = model,
                baseUrl = base,
                models = emptyList(),
                status = null,
                failure = null,
                error = null,
                advice = null,
                adviceFile = null
            )
        }
        save { it.copy(aiProvider = provider.id, aiModel = model, aiBaseUrl = base) }
        refreshKeyState()
    }

    fun saveKey(raw: String) {
        val provider = _state.value.provider
        try {
            container.aiVault.saveKey(provider, raw)
            _state.update { it.copy(failure = null, error = null, status = null) }
            refreshKeyState()
        } catch (t: Throwable) {
            _state.update { it.copy(failure = AiFailure.NO_KEY, error = t.message) }
        }
    }

    fun clearKey() {
        container.aiVault.clearKey(_state.value.provider)
        _state.update { it.copy(status = null, models = emptyList(), failure = null, error = null) }
        refreshKeyState()
    }

    fun saveModel(model: String) {
        _state.update { it.copy(model = model) }
        save { it.copy(aiModel = model.trim()) }
    }

    fun saveBaseUrl(url: String) {
        _state.update { it.copy(baseUrl = url) }
        save { it.copy(aiBaseUrl = url.trim()) }
    }

    fun consumeStatus() = _state.update { it.copy(status = null, failure = null, error = null) }

    private fun refreshKeyState() {
        val provider = _state.value.provider
        val has = container.aiVault.hasKey(provider)
        _state.update { it.copy(hasKey = has, maskedKey = if (has) container.aiVault.maskedKey(provider) else null) }
    }

    private fun save(transform: (dev.ultragit.uploader.data.AppSettings) -> dev.ultragit.uploader.data.AppSettings) {
        viewModelScope.launch { runCatching { container.settings.update(transform) } }
    }

    private fun config(): AiConfig {
        val s = _state.value
        return AiConfig(
            provider = s.provider,
            model = s.model.trim().ifBlank { s.provider.defaultModel },
            baseUrl = s.baseUrl.trim().ifBlank { s.provider.baseUrl }
        )
    }

    private fun language(): String {
        val setting = container.settings.current.language
        return if (setting == "system") Locale.getDefault().language else setting
    }

    // ------------------------------------------------------------------ connection

    fun testConnection() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, status = null, failure = null, error = null) }
        viewModelScope.launch {
            runCatching { container.aiClient.probe(config()) }
                .onSuccess { models ->
                    _state.update {
                        it.copy(busy = false, models = models, status = Status("AI_OK", models.size.toString()))
                    }
                    container.logger.info("ai", "Probe succeeded: ${models.size} models visible")
                }
                .onFailure { fail(it) }
        }
    }

    // ------------------------------------------------------------------ upload advice

    fun advise(file: SourceFile, repo: GhRepo?, branch: String) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, status = null, failure = null, error = null, advice = null) }
        viewModelScope.launch {
            val settings = container.settings.current
            val facts = UploadAdvisor.Facts(
                fileName = file.displayName,
                sizeBytes = file.size,
                mimeType = file.mimeType,
                repo = repo?.fullName.orEmpty(),
                branch = branch,
                isPrivateRepo = repo?.private ?: false,
                preferLfs = settings.preferLfs,
                unpackArchives = settings.unpackArchives,
                language = language()
            )
            runCatching { UploadAdvisor.advise(container.aiClient, config(), facts) }
                .onSuccess { advice ->
                    _state.update { it.copy(busy = false, advice = advice, adviceFile = file.displayName) }
                    container.logger.info(
                        "ai",
                        "Advice for ${file.displayName}: ${advice.strategy} (${advice.source})"
                    )
                }
                .onFailure { fail(it) }
        }
    }

    fun dismissAdvice() = _state.update { it.copy(advice = null, adviceFile = null) }

    // ------------------------------------------------------------------ file editing

    fun setPath(path: String) = _state.update {
        it.copy(
            path = path,
            original = null,
            edited = null,
            diff = null,
            committed = false,
            pendingEdit = null,
            failure = null,
            error = null
        )
    }

    fun loadFile(repo: GhRepo, branch: String) {
        val path = _state.value.path.trim().trimStart('/')
        if (path.isEmpty()) {
            _state.update { it.copy(failure = AiFailure.PATH_REQUIRED, error = null) }
            return
        }
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, status = null, failure = null, error = null) }
        viewModelScope.launch {
            runCatching { container.api.getFileText(ownerOf(repo), repo.name, path, branch) }
                .onSuccess { text ->
                    _state.update {
                        it.copy(
                            busy = false,
                            original = text,
                            edited = null,
                            diff = null,
                            committed = false,
                            failure = null,
                            error = null,
                            commitMessage = "Update ${path.substringAfterLast('/')}"
                        )
                    }
                    if (text == null) {
                        _state.update { it.copy(failure = AiFailure.FILE_NOT_FOUND, error = null) }
                    }
                }
                .onFailure { fail(it) }
        }
    }

    fun edit(instruction: String) {
        val original = _state.value.original ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, status = null, failure = null, error = null) }
        viewModelScope.launch {
            val request = EditAssistant.Request(
                path = _state.value.path.trim(),
                content = original,
                instruction = instruction,
                language = language()
            )
            runCatching { EditAssistant.edit(container.aiClient, config(), request) }
                .onSuccess { text ->
                    _state.update {
                        it.copy(
                            busy = false,
                            edited = text,
                            diff = TextDiff.between(original, text),
                            committed = false
                        )
                    }
                }
                .onFailure { fail(it) }
        }
    }

    fun setCommitMessage(text: String) = _state.update { it.copy(commitMessage = text) }

    fun discardEdit() = _state.update {
        it.copy(
            edited = null,
            diff = null,
            committed = false,
            pendingEdit = null,
            failure = null,
            error = null
        )
    }

    fun commit(repo: GhRepo, branch: String) {
        val s = _state.value
        val edited = s.edited ?: return
        if (s.busy) return
        val path = s.path.trim().trimStart('/')
        val message = s.commitMessage.trim().ifBlank { "Update ${path.substringAfterLast('/')}" }
        _state.update { it.copy(busy = true, status = null, failure = null, error = null) }
        viewModelScope.launch {
            runCatching {
                val existing = container.api.getFileSha(ownerOf(repo), repo.name, path, branch)
                container.api.putFile(
                    owner = ownerOf(repo),
                    repo = repo.name,
                    path = path,
                    contentBase64 = Base64Codec.encode(edited.toByteArray(Charsets.UTF_8)),
                    message = message,
                    branch = branch,
                    existingSha = existing
                )
            }.onSuccess {
                _state.update {
                    it.copy(
                        busy = false,
                        committed = true,
                        original = edited,
                        edited = null,
                        diff = null,
                        pendingEdit = null,
                        failure = null,
                        error = null,
                        status = Status("AI_COMMITTED", path)
                    )
                }
                container.logger.info("ai", "Committed $path to ${repo.fullName}")
            }.onFailure {
                if (it is dev.ultragit.uploader.net.GitHubException && it.isConflict) {
                    _state.update { state -> state.copy(pendingEdit = edited) }
                }
                fail(it)
            }
        }
    }

    /** Re-applies the rewrite GitHub refused, now that the file has been reloaded. */
    fun applyPendingEdit() {
        val pending = _state.value.pendingEdit ?: return
        val original = _state.value.original ?: return
        _state.update {
            it.copy(
                edited = pending,
                diff = TextDiff.between(original, pending),
                pendingEdit = null,
                failure = null,
                error = null,
                committed = false
            )
        }
    }

    fun dropPendingEdit() = _state.update { it.copy(pendingEdit = null) }

    // ------------------------------------------------------------------ errors

    private fun fail(t: Throwable) {
        if (t is CancellationException) throw t
        val ai = AiFailures.of(t)
        _state.update {
            it.copy(
                busy = false,
                failure = ai.failure,
                error = ai.providerMessage ?: ai.message
            )
        }
        container.logger.error("ai", "Assistant failed: ${ai.failure} ${ai.message}")
    }

    private fun ownerOf(repo: GhRepo): String =
        repo.owner?.login ?: repo.fullName.substringBefore('/')
}
