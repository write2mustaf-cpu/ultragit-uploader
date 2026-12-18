package dev.ultragit.uploader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.ultragit.uploader.data.ShareIntake
import dev.ultragit.uploader.net.GhRelease
import dev.ultragit.uploader.ui.components.AppTopBar
import dev.ultragit.uploader.ui.components.AppNavigationBar
import dev.ultragit.uploader.net.DeviceCodeResponse
import dev.ultragit.uploader.ui.AppViewModel
import dev.ultragit.uploader.ui.components.DeviceCodeDialog
import dev.ultragit.uploader.ui.components.SignInDialog
import dev.ultragit.uploader.ui.messageText
import dev.ultragit.uploader.ui.AiViewModel
import dev.ultragit.uploader.ui.screens.AiScreen
import dev.ultragit.uploader.ui.screens.FilesScreen
import dev.ultragit.uploader.ui.screens.HomeScreen
import dev.ultragit.uploader.ui.screens.LogScreen
import dev.ultragit.uploader.ui.screens.QueueScreen
import dev.ultragit.uploader.ui.screens.ReposScreen
import dev.ultragit.uploader.ui.screens.SettingsScreen
import dev.ultragit.uploader.ui.theme.CreamBackground
import dev.ultragit.uploader.ui.theme.LocalMotion
import dev.ultragit.uploader.ui.theme.Sizes
import dev.ultragit.uploader.ui.theme.UltraGitTheme
import dev.ultragit.uploader.util.ShizukuBridge
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

class MainActivity : AppCompatActivity() {

    private val container by lazy { (application as UltraGitApp).container }
    private val viewModel: AppViewModel by viewModels {
        viewModelFactory { initializer { AppViewModel(container) } }
    }

    private var pendingRestore: GhRelease? = null
    private var openUploadsInitially = false
    // Set when an intent asks for a screen (a share lands on Files); AppRoot consumes it once.
    private var requestedRoute by mutableStateOf<String?>(null)

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        viewModel.addFiles(uris)
    }

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.addFolder(uri)
        }
    }

    private val createRestoreTarget =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val release = pendingRestore
            if (uri != null && release != null) viewModel.restoreRelease(release, uri)
            pendingRestore = null
        }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // One call decides the whole edge-to-edge policy: transparent bars, content behind them, and
        // every inset handled by the shell in AppRoot. The old code disabled fitting without adding
        // the insets back, which is why headers slid under the status bar.
        enableEdgeToEdge()
        openUploadsInitially = intent?.getBooleanExtra(EXTRA_OPEN_UPLOADS, false) == true
        takeSharedFiles(intent)

        applyLanguage()
        requestNotificationPermission()

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val dark = when (settings.theme) {
                "dark" -> true
                "light" -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            UltraGitTheme(darkTheme = dark) {
                CreamBackground {
                    AppRoot(
                        viewModel = viewModel,
                        startDestination = if (openUploadsInitially) "uploads" else "home",
                        routeRequest = requestedRoute,
                        onRouteHandled = { requestedRoute = null },
                        onPickFiles = { pickFiles.launch(arrayOf("*/*")) },
                        onPickFolder = { pickFolder.launch(null) },
                        onRestore = { release ->
                            pendingRestore = release
                            createRestoreTarget.launch(
                                release.tagName.ifBlank { release.name ?: "" }.ifBlank { "restored.bin" }
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Whatever the system did to the process, returning to the app must restart the queue.
        runCatching { container.engine.kick() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPLOADS, false)) requestedRoute = "uploads"
        takeSharedFiles(intent)
    }

    /**
     * A share must be read while this activity is alive: the read grant it carries dies with us, so
     * the ViewModel either persists it or stages a copy right now.
     */
    private fun takeSharedFiles(intent: Intent?) {
        val shared = ShareIntake.uris(intent)
        if (shared.isEmpty()) return
        requestedRoute = "files"
        viewModel.adoptShared(shared)
    }

    private fun applyLanguage() {
        lifecycleScope.launch {
            container.settings.state.collect { settings ->
                val desired = if (settings.language == "system") "" else settings.language
                val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                if (desired != current) {
                    val locales = if (desired.isEmpty()) LocaleListCompat.getEmptyLocaleList()
                    else LocaleListCompat.forLanguageTags(desired)
                    AppCompatDelegate.setApplicationLocales(locales)
                }
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) ShizukuBridge.unbind()
    }

    companion object {
        const val EXTRA_OPEN_UPLOADS = "open_uploads"
    }
}

@Composable
private fun AppRoot(
    viewModel: AppViewModel,
    startDestination: String,
    routeRequest: String?,
    onRouteHandled: () -> Unit,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onRestore: (GhRelease) -> Unit
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val message by viewModel.message.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val authState by viewModel.auth.collectAsStateWithLifecycle()
    val taskList by viewModel.tasks.collectAsStateWithLifecycle()

    // Hoisted out of the "ai" route on purpose: a back stack entry is destroyed when the user walks
    // to another tab, which would drop a loaded file, a diff and an advice mid-flow.
    val aiViewModel: AiViewModel = viewModel(
        factory = viewModelFactory {
            initializer { AiViewModel((context.applicationContext as UltraGitApp).container) }
        }
    )

    var signIn by remember { mutableStateOf(false) }
    var deviceCode by remember { mutableStateOf<DeviceCodeResponse?>(null) }
    val clientId = settings.oauthClientId.ifBlank { BuildConfig.OAUTH_CLIENT_ID }

    // One tap on the account pill starts the device flow when the one-time client id is in place;
    // without it the sheet opens, because that is where the id is entered.
    val beginSignIn: () -> Unit = {
        if (clientId.isNotBlank()) viewModel.signInWithDeviceFlow(clientId) { code -> deviceCode = code }
        else signIn = true
    }

    // The approval happens in a browser, so the app closes the code sheet itself once GitHub answers.
    LaunchedEffect(authState.isConnected) {
        if (authState.isConnected) deviceCode = null
    }

    LaunchedEffect(message) {
        val text = message
        if (!text.isNullOrBlank()) {
            snackbarHostState.showSnackbar(messageText(context, text))
            viewModel.consumeMessage()
        }
    }

    if (signIn) {
        SignInDialog(
            busy = busy,
            clientId = clientId,
            report = authState.report,
            onContinue = { entered ->
                // Persist a first-time client id so the next tap is the one-tap path.
                if (entered != settings.oauthClientId) viewModel.updateSettings { it.copy(oauthClientId = entered) }
                signIn = false
                viewModel.signInWithDeviceFlow(entered) { code -> deviceCode = code }
            },
            onSignIn = { token ->
                viewModel.signInWithToken(token)
                signIn = false
            },
            onOpenTokens = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/settings/tokens/new?scopes=repo,workflow&description=UltraGit%20Uploader")
                        )
                    )
                }
            },
            onOpenOAuthApps = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/applications/new")))
                }
            },
            onDismiss = { signIn = false }
        )
    }

    deviceCode?.let { device ->
        // The complete URI opens GitHub with the code already filled in, so nothing is typed.
        val uri = device.verificationUriComplete.ifBlank { device.verificationUri }
        LaunchedEffect(device.userCode) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
        }
        DeviceCodeDialog(
            code = device.userCode,
            verificationUri = device.verificationUri,
            waiting = true,
            expiresInSeconds = device.expiresIn,
            onCopy = { clipboard.setText(AnnotatedString(device.userCode)) },
            onOpenBrowser = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
            },
            onDismiss = { deviceCode = null }
        )
    }

    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: startDestination

    LaunchedEffect(routeRequest, backStack) {
        val target = routeRequest ?: return@LaunchedEffect
        // A share arrives before the NavHost has attached its graph on a cold start, and navigating
        // then throws. backStack is the state that turns non-null once the graph exists.
        val current = backStack ?: return@LaunchedEffect
        if (target != current.destination.route) navController.navigate(target) { launchSingleTop = true }
        onRouteHandled()
    }
    val activeUploads = taskList.count {
        !dev.ultragit.uploader.core.TaskStatus.valueOf(it.status).isTerminal
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        // The top and bottom bars consume the system bar insets themselves; letting Scaffold add
        // them again would double the gap and push the content off a small screen.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp)
            )
        },
        topBar = {
            AppTopBar(
                connected = authState.isConnected,
                login = authState.login,
                onAccount = {
                    if (authState.isConnected) {
                        navController.navigate("settings") { launchSingleTop = true }
                    } else {
                        beginSignIn()
                    }
                }
            )
        },
        bottomBar = {
            AppNavigationBar(current = route, activeUploads = activeUploads) { target ->
                navController.navigate(target) {
                    popUpTo("home") { inclusive = false }
                    launchSingleTop = true
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        val motion = LocalMotion.current
        NavHost(
            navController = navController,
            startDestination = startDestination,
            // Light, short crossfades; a phone with animations turned off gets an instant swap.
            enterTransition = { fadeIn(tween(if (motion) 180 else 0)) },
            exitTransition = { fadeOut(tween(if (motion) 120 else 0)) },
            popEnterTransition = { fadeIn(tween(if (motion) 180 else 0)) },
            popExitTransition = { fadeOut(tween(if (motion) 120 else 0)) },
            modifier = Modifier
                .widthIn(max = Sizes.contentMaxWidth)
                .fillMaxSize()
                // Landscape cutouts live on the left or right edge; portrait has no horizontal inset.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            composable("home") {
                HomeScreen(
                    vm = viewModel,
                    onPickFiles = onPickFiles,
                    onPickFolder = onPickFolder,
                    onNavigate = { navController.navigate(it) { launchSingleTop = true } },
                    onSignIn = { beginSignIn() }
                )
            }
            composable("files") {
                FilesScreen(
                    vm = viewModel,
                    onPickFiles = onPickFiles,
                    onPickFolder = onPickFolder,
                    onQueued = { navController.navigate("uploads") { launchSingleTop = true } },
                    onOpenAssistant = { navController.navigate("ai") { launchSingleTop = true } }
                )
            }
            composable("uploads") { QueueScreen(viewModel, onPickFiles = onPickFiles) }
            composable("repos") {
                ReposScreen(viewModel, onRestore, onSignIn = { beginSignIn() })
            }
            composable("ai") {
                AiScreen(
                    appVm = viewModel,
                    aiVm = aiViewModel,
                    onApplyAdvice = { advice ->
                        viewModel.applyAdvice(
                            strategy = advice.strategy,
                            partMiB = advice.partMiB,
                            releaseTag = advice.releaseTag,
                            commitMessage = advice.commitMessage
                        )
                        navController.navigate("files") { launchSingleTop = true }
                    }
                )
            }
            composable("logs") { LogScreen(viewModel) }
            composable("settings") {
                SettingsScreen(
                    vm = viewModel,
                    onSignIn = { beginSignIn() },
                    onOpenLogs = { navController.navigate("logs") { launchSingleTop = true } }
                )
            }
        }
        }
    }
}
