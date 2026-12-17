package dev.ultragit.uploader

import android.app.Application
import androidx.room.Room
import dev.ultragit.uploader.ai.AiClient
import dev.ultragit.uploader.ai.AiProvider
import dev.ultragit.uploader.ai.AiVault
import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.data.AuthRepository
import dev.ultragit.uploader.data.CredentialVault
import dev.ultragit.uploader.data.SettingsStore
import dev.ultragit.uploader.data.SourceResolver
import dev.ultragit.uploader.data.db.UltraGitDatabase
import dev.ultragit.uploader.net.ApiConfig
import dev.ultragit.uploader.net.DeviceFlowAuth
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.net.HttpClientFactory
import dev.ultragit.uploader.upload.UploadEngine
import dev.ultragit.uploader.upload.RestoreNotifier
import dev.ultragit.uploader.upload.UploadNotifier
import dev.ultragit.uploader.util.AppLogger
import dev.ultragit.uploader.util.CrashReporter
import dev.ultragit.uploader.util.UploadWatchdog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Manual dependency container: one place that owns the database, the encrypted vault, the HTTP
 * stack and the single upload engine instance shared by the UI and WorkManager.
 */
class AppContainer(private val app: Application) {

    val context: android.content.Context get() = app

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: UltraGitDatabase = Room.databaseBuilder(app, UltraGitDatabase::class.java, UltraGitDatabase.NAME)
        .fallbackToDestructiveMigration()
        .build()

    val vault = CredentialVault(app)
    val settings = SettingsStore(app, scope)
    val logger = AppLogger(database.logDao(), scope)
    val notifier = UploadNotifier(app)
    val restoreNotifier = RestoreNotifier(app)
    val limiter = SpeedLimiter(0)
    val http = HttpClientFactory.create()
    val sourceResolver = SourceResolver(app)

    /** AI keys are separate from the GitHub token: different alias, different prefs file. */
    val aiVault = AiVault(app)
    val aiClient = AiClient(keyProvider = { aiVault.key(it) })

    val apiConfig = MutableStateFlow(ApiConfig())

    val api: GitHubApi
        get() = GitHubApi(apiConfig.value, { vault.token() }, http, limiter)

    val deviceFlow: DeviceFlowAuth
        get() = DeviceFlowAuth(http, apiConfig.value)

    val auth = AuthRepository(
        vault,
        apiFactory = { api },
        tokenApiFactory = { token -> GitHubApi(apiConfig.value, { token }, http, limiter) },
        deviceFlowFactory = { deviceFlow },
        logger = logger
    )

    val engine = UploadEngine(
        context = app,
        dao = database.uploadDao(),
        settings = settings,
        sourceResolver = sourceResolver,
        apiFactory = { api },
        logger = logger,
        notifier = notifier,
        limiter = limiter,
        versionName = BuildConfig.VERSION_NAME
    )

    init {
        scope.launch {
            settings.state.collect { current ->
                limiter.limitBytesPerSecond = current.speedLimitBytesPerSecond
                apiConfig.value = ApiConfig.fromUserInput(current.apiBaseUrl)
            }
        }
        scope.launch {
            dev.ultragit.uploader.core.RestorePaths.migrateLegacy(app)
            auth.refresh()
            UploadWatchdog.consume(app)?.let { report ->
                // The previous process vanished mid-upload: say so, with the memory it had.
                logger.error(
                    "watchdog",
                    "The app was killed while uploading (system memory or battery manager).\n$report"
                )
            }
            runCatching {
                val swept = sourceResolver.purgeInbox(database.uploadDao().liveSourceUris())
                if (swept > 0) logger.info("inbox", "Removed $swept unused shared file copies")
            }
            engine.recoverInterrupted()
            // A task can also be left QUEUED when the process dies (queued, paused by Wi-Fi, or
            // resumed a moment before the kill). Recovery only rewrites running rows, so start the
            // queue here or nothing would ever pick it up.
            engine.kick()
        }
    }
}

class UltraGitApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CrashReporter.install(this, container.logger)
        runCatching { container.notifier.ensureChannels() }
    }
}
