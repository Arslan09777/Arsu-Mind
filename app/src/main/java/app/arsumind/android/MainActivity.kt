package app.arsumind.android

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import app.arsumind.android.app.AppContainer
import app.arsumind.android.app.ArsuMindApplication
import app.arsumind.android.core.design.AppLanguage
import app.arsumind.android.core.design.ArsuMark
import app.arsumind.android.core.design.ArsuMindTheme
import app.arsumind.android.core.design.ArsuPrimaryButton
import app.arsumind.android.core.design.ArsuSpacing
import app.arsumind.android.core.design.ArsuTheme
import app.arsumind.android.core.design.ArsuType
import app.arsumind.android.core.design.ArsuWordmark
import app.arsumind.android.data.AppPreferences
import app.arsumind.android.data.ChatEntity
import app.arsumind.android.feature.chat.ChatScreen
import app.arsumind.android.feature.chat.ChatViewModel
import app.arsumind.android.feature.history.HistorySearchScreen
import app.arsumind.android.feature.keys.ApiKeysScreen
import app.arsumind.android.feature.models.ModelsScreen
import app.arsumind.android.feature.settings.SettingsScreen
import app.arsumind.android.feature.usage.UsageScreen
import app.arsumind.android.feature.files.FilesScreen
import app.arsumind.android.feature.studio.DocumentStudioScreen
import app.arsumind.android.feature.testing.ModelTestingScreen
import app.arsumind.android.feature.tools.ToolsScreen
import app.arsumind.android.feature.welcome.LanguageSelectorScreen
import app.arsumind.android.feature.welcome.ProviderSetupWizardScreen
import app.arsumind.android.feature.welcome.WelcomeScreen
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Science
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.arsumind.android.feature.keys.ApiKeysViewModel
import app.arsumind.android.feature.keys.RepositoryApiKeyOperations
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class AppRoute {
    CHAT,
    SEARCH,
    ARCHIVED,
    TRASH,
    DOCUMENT_STUDIO,
    TOOLS,
    FILES,
    MODELS,
    MODEL_TESTING,
    API_KEYS,
    USAGE,
    SETTINGS
}

private enum class OnboardingStep {
    LANGUAGE,
    WELCOME,
    SETUP
}

class MainActivity : FragmentActivity() {
    private lateinit var container: AppContainer
    private lateinit var chatViewModel: ChatViewModel
    private lateinit var apiKeysViewModel: ApiKeysViewModel
    private var appLockEnabledCache: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        container = (application as ArsuMindApplication).container

        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
                modelClass.isAssignableFrom(ChatViewModel::class.java) -> ChatViewModel(container) as T
                modelClass.isAssignableFrom(ApiKeysViewModel::class.java) ->
                    ApiKeysViewModel(RepositoryApiKeyOperations(container.repository)) as T
                else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
        val vmProvider = ViewModelProvider(this, factory)
        chatViewModel = vmProvider[ChatViewModel::class.java]
        apiKeysViewModel = vmProvider[ApiKeysViewModel::class.java]

        val isColdStart = savedInstanceState == null

        setContent {
            val prefs by container.preferencesStore.preferencesFlow.collectAsState(initial = null)
            val isLocked by container.appLockManager.isLocked.collectAsState()
            val keystoreBroken by container.keystoreInvalidated.collectAsState()

            LaunchedEffect(prefs?.screenshotProtection, prefs?.appLockEnabled) {
                prefs?.let { p ->
                    appLockEnabledCache = p.appLockEnabled
                    if (p.screenshotProtection) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            }

            // Enforce lock ONLY on genuine cold start — never lock the user out on screen rotation!
            LaunchedEffect(isColdStart) {
                val p = container.preferencesStore.preferencesFlow.first()
                appLockEnabledCache = p.appLockEnabled
                if (isColdStart) {
                    container.appLockManager.enforceInitialLock(p.appLockEnabled)
                }
            }

            val currentPrefs = prefs
            val lang = currentPrefs?.language ?: AppLanguage.EN

            ArsuMindTheme(
                themeMode = currentPrefs?.themeMode ?: app.arsumind.android.core.design.ThemeMode.MIDNIGHT,
                language = lang
            ) {
                when {
                    currentPrefs == null -> {
                        Box(
                            modifier = Modifier.fillMaxSize().background(ArsuTheme.colors.canvas),
                            contentAlignment = Alignment.Center
                        ) {
                            ArsuMark(size = 48.dp)
                        }
                    }

                    keystoreBroken -> {
                        KeystoreRecoveryScreen(
                            onResetVault = {
                                container.vault.resetVaultExplicitly()
                                recreate()
                            }
                        )
                    }

                    isLocked -> {
                        val lockTitle = ArsuTheme.strings.lockScreenTitle
                        val lockSubtitle = ArsuTheme.strings.lockScreenSubtitle
                        AppLockScreen(
                            onUnlockClick = {
                                container.appLockManager.promptUnlock(
                                    activity = this@MainActivity,
                                    title = lockTitle,
                                    subtitle = lockSubtitle,
                                    onSuccess = {},
                                    onError = {}
                                )
                            }
                        )
                    }

                    !currentPrefs.onboardingComplete -> {
                        OnboardingHost(
                            container = container,
                            apiKeysViewModel = apiKeysViewModel,
                            prefs = currentPrefs,
                            onFinished = { offline ->
                                if (offline) chatViewModel.startOfflineDemoChat()
                            }
                        )
                    }

                    else -> {
                        MainAppShell(
                            container = container,
                            prefs = currentPrefs,
                            chatViewModel = chatViewModel,
                            apiKeysViewModel = apiKeysViewModel,
                            activity = this@MainActivity
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (appLockEnabledCache) {
            container.appLockManager.onAppBackgrounded()
        }
    }

    override fun onStart() {
        super.onStart()
        container.appLockManager.onAppForegrounded(appLockEnabledCache)
    }
}

@Composable
private fun OnboardingHost(
    container: AppContainer,
    apiKeysViewModel: ApiKeysViewModel,
    prefs: AppPreferences,
    onFinished: (offline: Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var step by rememberSaveable {
        mutableStateOf(
            when {
                prefs.language == null -> OnboardingStep.LANGUAGE
                prefs.setupPendingStep == "setup" -> OnboardingStep.SETUP
                else -> OnboardingStep.WELCOME
            }
        )
    }

    when (step) {
        OnboardingStep.LANGUAGE -> LanguageSelectorScreen(
            initialSelection = prefs.language,
            onSelectLanguage = { lang ->
                scope.launch { container.preferencesStore.setLanguage(lang) }
            },
            onContinue = { lang ->
                scope.launch {
                    container.preferencesStore.setLanguage(lang)
                    step = OnboardingStep.WELCOME
                }
            }
        )

        OnboardingStep.WELCOME -> WelcomeScreen(
            onAddApiKey = {
                scope.launch { container.preferencesStore.setSetupPendingStep("setup") }
                step = OnboardingStep.SETUP
            },
            onExploreOffline = {
                scope.launch {
                    container.preferencesStore.setOnboardingComplete(complete = true, offlineDemo = true)
                    onFinished(true)
                }
            },
            onBack = { step = OnboardingStep.LANGUAGE }
        )

        OnboardingStep.SETUP -> ProviderSetupWizardScreen(
            container = container,
            apiKeysViewModel = apiKeysViewModel,
            onComplete = {
                scope.launch {
                    container.preferencesStore.setOnboardingComplete(complete = true, offlineDemo = false)
                    onFinished(false)
                }
            },
            onSkipToOffline = {
                scope.launch {
                    container.preferencesStore.setOnboardingComplete(complete = true, offlineDemo = true)
                    onFinished(true)
                }
            },
            onBack = { step = OnboardingStep.WELCOME }
        )
    }
}

@Composable
private fun MainAppShell(
    container: AppContainer,
    prefs: AppPreferences,
    chatViewModel: ChatViewModel,
    apiKeysViewModel: ApiKeysViewModel,
    activity: FragmentActivity
) {
    val colors = ArsuTheme.colors
    val lang = prefs.language ?: AppLanguage.EN
    val activeChats by chatViewModel.activeChats.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var route by rememberSaveable { mutableStateOf(AppRoute.CHAT) }

    BackHandler(enabled = drawerState.isOpen || route != AppRoute.CHAT) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            route != AppRoute.CHAT -> route = AppRoute.CHAT
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(colors.canvas)) {
        val isTablet = maxWidth >= ArsuSpacing.tabletBreakpoint

        val drawerContent: @Composable () -> Unit = {
            AppDrawerContent(
                activeChats = activeChats,
                onNewChat = {
                    chatViewModel.startNewChat()
                    route = AppRoute.CHAT
                    scope.launch { drawerState.close() }
                },
                onOpenChat = { id ->
                    chatViewModel.openChat(id)
                    route = AppRoute.CHAT
                    scope.launch { drawerState.close() }
                },
                onNavigate = { target ->
                    route = target
                    scope.launch { drawerState.close() }
                },
                onLockApp = {
                    container.appLockManager.lockNow()
                    scope.launch { drawerState.close() }
                },
                showLockShortcut = prefs.appLockEnabled
            )
        }

        val screenBody: @Composable () -> Unit = {
            when (route) {
                AppRoute.CHAT -> ChatScreen(
                    viewModel = chatViewModel,
                    attachmentStore = container.attachmentStore,
                    language = lang,
                    showMenuButton = !isTablet,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenModelsManager = { route = AppRoute.MODELS },
                    onOpenModelTesting = { route = AppRoute.MODEL_TESTING },
                    onOpenSettings = { route = AppRoute.SETTINGS },
                    onOpenApiKeys = { route = AppRoute.API_KEYS },
                    onOpenSearch = { route = AppRoute.SEARCH },
                    fileManager = container.fileManager
                )

                AppRoute.SEARCH -> HistorySearchScreen(
                    container = container,
                    initialTab = 0,
                    onOpenChat = { id ->
                        chatViewModel.openChat(id)
                        route = AppRoute.CHAT
                    },
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.ARCHIVED -> HistorySearchScreen(
                    container = container,
                    initialTab = 1,
                    onOpenChat = { id ->
                        chatViewModel.openChat(id)
                        route = AppRoute.CHAT
                    },
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.TRASH -> HistorySearchScreen(
                    container = container,
                    initialTab = 2,
                    onOpenChat = { id ->
                        chatViewModel.openChat(id)
                        route = AppRoute.CHAT
                    },
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.MODELS -> ModelsScreen(
                    container = container,
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.MODEL_TESTING -> ModelTestingScreen(
                    container = container,
                    onManage = { route = AppRoute.MODELS },
                    language = lang,
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.API_KEYS -> ApiKeysScreen(
                    container = container,
                    viewModel = apiKeysViewModel,
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.USAGE -> UsageScreen(
                    container = container,
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.DOCUMENT_STUDIO -> DocumentStudioScreen(
                    container = container,
                    language = lang,
                    onOpenFiles = { route = AppRoute.FILES },
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.TOOLS -> ToolsScreen(
                    container = container,
                    language = lang,
                    onOpenFiles = { route = AppRoute.FILES },
                    onStartChatWithPrompt = { prompt ->
                        if (prompt == "/agent ") chatViewModel.prepareAgent()
                        else chatViewModel.updateDraft(prompt)
                        route = AppRoute.CHAT
                    },
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.FILES -> FilesScreen(
                    container = container,
                    onBack = { route = AppRoute.CHAT }
                )

                AppRoute.SETTINGS -> SettingsScreen(
                    container = container,
                    prefs = prefs,
                    activity = activity,
                    onBack = { route = AppRoute.CHAT }
                )
            }
        }

        if (isTablet) {
            Row(modifier = Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier.width(ArsuSpacing.tabletDrawerWidth).fillMaxHeight(),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.divider)
                ) {
                    drawerContent()
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    screenBody()
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = colors.surface,
                        modifier = Modifier.fillMaxWidth(.88f)
                    ) {
                        drawerContent()
                    }
                }
            ) {
                screenBody()
            }
        }
    }
}

@Composable
private fun AppDrawerContent(
    activeChats: List<ChatEntity>,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onNavigate: (AppRoute) -> Unit,
    onLockApp: () -> Unit,
    showLockShortcut: Boolean
) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    val pinned = remember(activeChats) { activeChats.filter { it.isPinned } }
    val recent = remember(activeChats) { activeChats.filterNot { it.isPinned } }
    var workspace by rememberSaveable { mutableStateOf(false) }
    val hl = s.language == AppLanguage.HINGLISH
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        LazyColumn(modifier = Modifier.weight(1f)) {
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    ArsuWordmark(markSize = 26.dp, fontSize = 19.sp, knockoutColor = colors.surface)
                }
                DrawerItemRow(Icons.Rounded.AddComment, s.newChat, onNewChat, accent = colors.cyanFocus)
                DrawerItemRow(Icons.Rounded.Search, s.navSearch, { onNavigate(AppRoute.SEARCH) })
                Row(Modifier.fillMaxWidth().padding(12.dp).background(colors.raisedSheet, RoundedCornerShape(16.dp)).padding(4.dp)) {
                    listOf("Chats", if (hl) "Tools aur models" else "Workspace").forEachIndexed { i, title ->
                        val selected = workspace == (i == 1)
                        Text(title, color = if (selected) colors.cyanFocus else colors.secondaryText,
                            style = ArsuType.button, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f).background(if (selected) colors.cyanFocus.copy(alpha = .12f)
                                else colors.raisedSheet, RoundedCornerShape(12.dp)).clickable { workspace = i == 1 }
                                .padding(vertical = 14.dp, horizontal = 4.dp))
                    }
                }
            }
            if (!workspace) {
            if (pinned.isNotEmpty()) {
                item {
                    Text(
                        s.navPinned,
                        style = ArsuType.metadata,
                        color = colors.secondaryText,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                items(pinned, key = { "pin_${it.id}" }) { chat ->
                    ChatHistoryRow(chat.title, pinned = true) { onOpenChat(chat.id) }
                }
            }
            if (recent.isNotEmpty()) {
                item {
                    Text(
                        s.navRecent,
                        style = ArsuType.metadata,
                        color = colors.secondaryText,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                items(recent, key = { "rec_${it.id}" }) { chat ->
                    ChatHistoryRow(chat.title, pinned = false) { onOpenChat(chat.id) }
                }
            }
                item {
                    HorizontalDivider(color = colors.divider)
                    DrawerItemRow(Icons.Rounded.Archive, s.navArchived, { onNavigate(AppRoute.ARCHIVED) })
                    DrawerItemRow(Icons.Rounded.Delete, s.navTrash, { onNavigate(AppRoute.TRASH) })
                }
            } else {
                item {
                    DrawerItemRow(Icons.Rounded.Palette, "Document Studio", { onNavigate(AppRoute.DOCUMENT_STUDIO) }, accent = colors.primary)
                    DrawerItemRow(Icons.Rounded.Build, "ARSU Tools", { onNavigate(AppRoute.TOOLS) }, accent = colors.cyanFocus)
                    DrawerItemRow(Icons.Rounded.Folder, "ARSU Files", { onNavigate(AppRoute.FILES) })
                    HorizontalDivider(color = colors.divider, modifier = Modifier.padding(12.dp))
                    DrawerItemRow(Icons.Rounded.Memory, s.navModels, { onNavigate(AppRoute.MODELS) })
                    DrawerItemRow(Icons.Rounded.Science, "Model Testing", { onNavigate(AppRoute.MODEL_TESTING) }, accent = colors.cyanFocus)
                    DrawerItemRow(Icons.Rounded.Key, s.navApiKeys, { onNavigate(AppRoute.API_KEYS) })
                    DrawerItemRow(Icons.Rounded.BarChart, s.navUsage, { onNavigate(AppRoute.USAGE) })
                }
            }
        }
        HorizontalDivider(color = colors.divider)
        DrawerItemRow(Icons.Rounded.Settings, s.navSettings, { onNavigate(AppRoute.SETTINGS) })
        if (showLockShortcut) DrawerItemRow(Icons.Rounded.Lock, s.navAppLock, onLockApp, accent = colors.limitedWarning)
    }
}

@Composable
private fun DrawerItemRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    accent: androidx.compose.ui.graphics.Color? = null
) {
    val colors = ArsuTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = accent ?: colors.secondaryText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = ArsuType.button.copy(fontSize = 14.sp), color = accent ?: colors.primaryText)
    }
}

@Composable
private fun ChatHistoryRow(title: String, pinned: Boolean, onClick: () -> Unit) {
    val colors = ArsuTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (pinned) {
            Icon(Icons.Rounded.PushPin, contentDescription = null, tint = colors.cyanFocus, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = title,
            style = ArsuType.metadata.copy(fontSize = 13.sp),
            color = colors.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AppLockScreen(onUnlockClick: () -> Unit) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ArsuMark(size = 64.dp, knockoutColor = colors.canvas)
        Spacer(Modifier.height(20.dp))
        Text(s.lockScreenTitle, style = ArsuType.screenTitle, color = colors.primaryText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(s.lockScreenSubtitle, style = ArsuType.metadata.copy(fontSize = 14.sp), color = colors.secondaryText, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        ArsuPrimaryButton(
            text = s.unlockBtn,
            icon = Icons.Rounded.Lock,
            onClick = onUnlockClick
        )
    }
}

@Composable
private fun KeystoreRecoveryScreen(onResetVault: () -> Unit) {
    val colors = ArsuTheme.colors
    val s = ArsuTheme.strings
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ArsuMark(size = 56.dp, knockoutColor = colors.canvas)
        Spacer(Modifier.height(16.dp))
        Text(s.keystoreWarning, style = ArsuType.button, color = colors.errorBlocked, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        ArsuPrimaryButton(text = s.resetVault, onClick = onResetVault)
    }
}
