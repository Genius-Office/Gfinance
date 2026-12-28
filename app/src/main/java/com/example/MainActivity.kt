package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.domain.AppLanguage
import com.example.domain.CategoryRegistry
import com.example.domain.AppMode
import com.example.domain.LanguageService
import com.example.domain.LocalAppMode
import com.example.domain.WidgetIconRegistry
import com.example.domain.security.AppLockManager
import com.example.ui.FinanceViewModel
import com.example.ui.components.AutoParseDialog
import com.example.ui.components.ComprehensiveEntryDialog
import com.example.ui.components.JournalSortCustomizationDialog
import com.example.ui.components.SyncAnimationOverlay
import com.example.ui.screens.*
import com.example.ui.screens.security.AppLockScreen
import com.example.ui.theme.ForestGreenPrimary
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.contrastingInk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Home : Screen("home", "Dashboard", Icons.Default.Dashboard)
    object Transactions : Screen("transactions", "Records", Icons.AutoMirrored.Filled.ReceiptLong)
    object Budgets : Screen("budgets", "Budgets", Icons.Default.PieChart)
    object GoalsHabits : Screen("goals_habits", "Milestones", Icons.Default.Flag)
    object Journal : Screen("journal", "Planner", Icons.AutoMirrored.Filled.EventNote)
    object Advisory : Screen("advisory", "AI Advisory", Icons.Default.AutoAwesome)
    object Settings : Screen("settings", "Settings", Icons.Default.Settings)
}

sealed class AppDestination {
    abstract val navToken: Long

    data class Home(override val navToken: Long = System.nanoTime()) : AppDestination()
    data class Transactions(val initialTab: Int = 0, override val navToken: Long = System.nanoTime()) : AppDestination()
    data class Budgets(val initialPage: Int = 1, override val navToken: Long = System.nanoTime()) : AppDestination()
    data class GoalsHabits(val initialTab: Int = 0, override val navToken: Long = System.nanoTime()) : AppDestination()
    data class Journal(val initialTag: String = "ALL", override val navToken: Long = System.nanoTime()) : AppDestination()
    data class Advisory(override val navToken: Long = System.nanoTime()) : AppDestination()
    data class Settings(override val navToken: Long = System.nanoTime()) : AppDestination()
}

data class PendingDeepLink(
    val openScreen: String? = null,
    val highlightTxId: Long = 0L,
    val token: Long = System.nanoTime()
)

class MainActivity : FragmentActivity() {

    private val viewModel: FinanceViewModel by viewModels()
    private val _pendingDeepLink = MutableStateFlow<PendingDeepLink?>(null)
    val pendingDeepLink = _pendingDeepLink.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLockManager.init(this)
        enableEdgeToEdge()

        handleIncomingIntent(intent)

        setContent {
            val themePref by viewModel.themePreference.collectAsState()
            val animationsEnabled by viewModel.isAnimationsEnabled.collectAsState()
            val privacyEnabled by AppLockManager.privacyScreenEnabledFlow.collectAsState()
            val currentLanguage by viewModel.currentLanguage.collectAsState()

            val isDark = when (themePref) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
            }

            // Apply FLAG_SECURE reactively for screenshot & Recents privacy protection
            LaunchedEffect(privacyEnabled) {
                if (privacyEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            val layoutDirection = if (currentLanguage == AppLanguage.ARABIC) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                MyApplicationTheme(
                    darkTheme = isDark,
                    animationsEnabled = animationsEnabled
                ) {
                    val isAppLocked by AppLockManager.isAppLocked.collectAsState()
                    val deepLink by pendingDeepLink.collectAsState()
                    if (isAppLocked) {
                        AppLockScreen(
                            activity = this@MainActivity,
                            onUnlocked = { AppLockManager.unlock() }
                        )
                    } else {
                        MainAppScaffold(
                            viewModel = viewModel,
                            pendingDeepLink = deepLink,
                            onConsumeDeepLink = { _pendingDeepLink.value = null }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppLockManager.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        AppLockManager.onAppBackgrounded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        try {
            if (intent == null) return

            // 1. Handle Google Drive OAuth 2.0 PKCE redirect callback
            val dataUri = intent.data
            if (dataUri != null &&
                dataUri.scheme == "com.aistudio.genstopcentre.nxqrv" &&
                dataUri.host == "oauth2redirect"
            ) {
                viewModel.handleGoogleDriveAuthCallback(dataUri)
                return
            }

            // 2. Handle SMS review intent or shared text from another app
            val reviewSms = intent.getStringExtra("SMS_REVIEW_RAW_TEXT")
            if (!reviewSms.isNullOrBlank()) {
                val reviewSender = intent.getStringExtra("SMS_REVIEW_SENDER") ?: ""
                val reviewTs = intent.getLongExtra("SMS_REVIEW_RECEIVED_AT", 0L)
                viewModel.setSharedTextToParse(reviewSms, reviewSender, reviewTs)
                return
            }

            if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!sharedText.isNullOrBlank()) {
                    viewModel.setSharedTextToParse(sharedText)
                    return
                }
            }

            // 3. Handle notification deep links (EntryReminderReceiver / SmsAutoDetectionReceiver)
            val openScreen = intent.getStringExtra("OPEN_SCREEN")
            val highlightTxId = intent.getLongExtra("HIGHLIGHT_TX_ID", 0L)
            if (!openScreen.isNullOrBlank()) {
                _pendingDeepLink.value = PendingDeepLink(
                    openScreen = openScreen,
                    highlightTxId = highlightTxId
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScaffold(
    viewModel: FinanceViewModel,
    pendingDeepLink: PendingDeepLink? = null,
    onConsumeDeepLink: () -> Unit = {}
) {
    val context = LocalContext.current
    val animationsEnabled = LocalAnimationsEnabled.current

    val backStack = remember { mutableStateListOf<AppDestination>(AppDestination.Home()) }
    val currentDestination = backStack.lastOrNull() ?: AppDestination.Home()
    val currentScreen: Screen = when (currentDestination) {
        is AppDestination.Home -> Screen.Home
        is AppDestination.Transactions -> Screen.Transactions
        is AppDestination.Budgets -> Screen.Budgets
        is AppDestination.GoalsHabits -> Screen.GoalsHabits
        is AppDestination.Journal -> Screen.Journal
        is AppDestination.Advisory -> Screen.Advisory
        is AppDestination.Settings -> Screen.Settings
    }

    fun screenOf(dest: AppDestination): Screen = when (dest) {
        is AppDestination.Home -> Screen.Home
        is AppDestination.Transactions -> Screen.Transactions
        is AppDestination.Budgets -> Screen.Budgets
        is AppDestination.GoalsHabits -> Screen.GoalsHabits
        is AppDestination.Journal -> Screen.Journal
        is AppDestination.Advisory -> Screen.Advisory
        is AppDestination.Settings -> Screen.Settings
    }

    // Deduplicated navigation: keeps back-stack bounded and intuitive
    fun navigateTo(dest: AppDestination) {
        val last = backStack.lastOrNull()
        val isSame = when {
            last is AppDestination.Home && dest is AppDestination.Home -> true
            last is AppDestination.Transactions && dest is AppDestination.Transactions && last.initialTab == dest.initialTab -> true
            last is AppDestination.Budgets && dest is AppDestination.Budgets && last.initialPage == dest.initialPage -> true
            last is AppDestination.GoalsHabits && dest is AppDestination.GoalsHabits && last.initialTab == dest.initialTab -> true
            last is AppDestination.Journal && dest is AppDestination.Journal && last.initialTag == dest.initialTag -> true
            last is AppDestination.Advisory && dest is AppDestination.Advisory -> true
            last is AppDestination.Settings && dest is AppDestination.Settings -> true
            else -> false
        }
        if (isSame) return

        // Remove any prior occurrence of the same top-level screen (except Home root)
        val targetScreen = screenOf(dest)
        if (targetScreen == Screen.Home) {
            backStack.clear()
            backStack.add(dest)
        } else {
            backStack.removeAll { screenOf(it) == targetScreen }
            backStack.add(dest)
        }
    }

    fun navigateBack(): Boolean {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.size - 1)
            return true
        }
        return false
    }

    var journalInitialTag by remember { mutableStateOf("ALL") }

    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val isAccountsTabActive by viewModel.isAccountsTabActive.collectAsState()
    val isSettingsSubPageActive by viewModel.isSettingsSubPageActive.collectAsState()
    val isDetailedFinancialPageActive by viewModel.isDetailedFinancialPageActive.collectAsState()
    val sharedTextToParse by viewModel.sharedTextToParse.collectAsState()
    val sharedSmsSender by viewModel.sharedSmsSender.collectAsState()
    val sharedSmsReceivedAt by viewModel.sharedSmsReceivedAt.collectAsState()
    val userMessage by viewModel.userMessage.collectAsState()
    val appMode by viewModel.appMode.collectAsState()
    val widgetConfig by viewModel.widgetConfig.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showHelpPortal by remember { mutableStateOf(false) }
    var showAutoParseModal by remember { mutableStateOf(false) }
    var autoParseInitialText by remember { mutableStateOf("") }
    var autoParseInitialSender by remember { mutableStateOf("") }
    var autoParseInitialReceivedAt by remember { mutableStateOf(0L) }
    var showComprehensiveEntryDialog by remember { mutableStateOf(false) }
    var showJournalSortDialog by remember { mutableStateOf(false) }
    var showQuickEntryFromWidget by remember { mutableStateOf(false) }

    // First-launch / empty-device Lost-Device Cloud Recovery onboarding prompt
    val onboardingPrefs = remember {
        context.getSharedPreferences("gfinance_onboarding_prefs", Context.MODE_PRIVATE)
    }
    var showLostDevicePrompt by remember {
        mutableStateOf(!onboardingPrefs.getBoolean("cloud_restore_prompt_dismissed", false))
    }
    val txList by viewModel.transactions.collectAsState()
    val isCloudAuthorized by viewModel.isCloudAuthorized.collectAsState()

    // Consume notification deep links
    LaunchedEffect(pendingDeepLink?.token) {
        val dl = pendingDeepLink ?: return@LaunchedEffect
        when (dl.openScreen) {
            "quick_add" -> showComprehensiveEntryDialog = true
            "transactions" -> navigateTo(AppDestination.Transactions(0))
            "settings" -> navigateTo(AppDestination.Settings())
        }
        onConsumeDeepLink()
    }

    BackHandler(enabled = backStack.size > 1 || showHelpPortal) {
        if (showHelpPortal) {
            showHelpPortal = false
        } else {
            navigateBack()
        }
    }

    LaunchedEffect(sharedTextToParse) {
        if (!sharedTextToParse.isNullOrBlank()) {
            autoParseInitialText = sharedTextToParse!!
            autoParseInitialSender = sharedSmsSender
            autoParseInitialReceivedAt = sharedSmsReceivedAt
            showAutoParseModal = true
            viewModel.setSharedTextToParse(null)
        }
    }

    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    // Material 3 clean 5-destination primary NavigationBar (prevents 7-tab 9sp cramping)
    val primaryNavScreens = remember {
        listOf(
            Screen.Home,
            Screen.Transactions,
            Screen.Budgets,
            Screen.GoalsHabits,
            Screen.Settings
        )
    }

    CompositionLocalProvider(LocalAppMode provides appMode) {
        AnimatedContent(
            targetState = showHelpPortal,
            transitionSpec = {
                if (!animationsEnabled) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (targetState) {
                    (slideInHorizontally(tween(260)) { it / 4 } + fadeIn(tween(220))) togetherWith
                        fadeOut(tween(160))
                } else {
                    fadeIn(tween(200)) togetherWith
                        (slideOutHorizontally(tween(240)) { it / 4 } + fadeOut(tween(180)))
                }
            },
            label = "help_portal_transition"
        ) { showingHelp ->
            if (showingHelp) {
                HelpGuideScreen(onBack = { showHelpPortal = false })
            } else {
                val hideFab = currentScreen == Screen.Journal ||
                        currentScreen == Screen.Settings ||
                        currentScreen == Screen.Budgets ||
                        (currentScreen == Screen.Transactions && isAccountsTabActive)

                Scaffold(
                    topBar = {
                        val shouldShowTopBar = currentScreen != Screen.Transactions &&
                                currentScreen != Screen.Home &&
                                !(currentScreen == Screen.Settings && isSettingsSubPageActive) &&
                                !isDetailedFinancialPageActive

                        if (shouldShowTopBar) {
                            TopAppBar(
                                title = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "GFinance",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (appMode == AppMode.PRO) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = "PRO",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                },
                                actions = {
                                    // Direct 1-tap access to Planner & AI Advisory from TopAppBar
                                    IconButton(
                                        onClick = {
                                            journalInitialTag = "ALL"
                                            navigateTo(AppDestination.Journal("ALL"))
                                        },
                                        modifier = Modifier.testTag("nav_journal")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.EventNote,
                                            contentDescription = LanguageService.getString("nav_journal", currentLanguage),
                                            tint = if (currentScreen == Screen.Journal) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    IconButton(
                                        onClick = { navigateTo(AppDestination.Advisory()) },
                                        modifier = Modifier.testTag("nav_advisory")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = LanguageService.getString("nav_advisory", currentLanguage),
                                            tint = if (currentScreen == Screen.Advisory) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    if (appMode == AppMode.LEARNER) {
                                        IconButton(
                                            onClick = { showHelpPortal = true },
                                            modifier = Modifier.testTag("top_bar_help_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                                contentDescription = "Help & User Guide",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showJournalSortDialog = true },
                                        modifier = Modifier.testTag("top_bar_customization_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Tune,
                                            contentDescription = "Customization & Sort Options",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                )
                            )
                        }
                    },
                    floatingActionButton = {
                        if (!hideFab) {
                            FloatingActionButton(
                                onClick = {
                                    if (currentScreen == Screen.GoalsHabits) {
                                        viewModel.triggerAddMilestoneOrGoal()
                                    } else {
                                        showComprehensiveEntryDialog = true
                                    }
                                },
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite,
                                shape = CircleShape,
                                modifier = Modifier.testTag("fab_new_entry")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = if (currentScreen == Screen.GoalsHabits) "Add Milestone or Goal" else "New Entry",
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary,
                            tonalElevation = 4.dp,
                            modifier = Modifier.testTag("bottom_nav_bar")
                        ) {
                            primaryNavScreens.forEach { screen ->
                                val isSelected = currentScreen == screen ||
                                        (screen == Screen.GoalsHabits && (currentScreen == Screen.Journal || currentScreen == Screen.Advisory))
                                val screenTitle = when (screen) {
                                    Screen.Home -> LanguageService.getString("nav_dashboard", currentLanguage)
                                    Screen.Transactions -> LanguageService.getString("nav_records", currentLanguage)
                                    Screen.Budgets -> LanguageService.getString("nav_budgets", currentLanguage)
                                    Screen.GoalsHabits -> LanguageService.getString("nav_milestones", currentLanguage)
                                    Screen.Settings -> LanguageService.getString("nav_settings", currentLanguage)
                                    else -> screen.title
                                }
                                NavigationBarItem(
                                    selected = isSelected,
                                    onClick = {
                                        if (currentScreen != screen) {
                                            val dest = when (screen) {
                                                Screen.Home -> AppDestination.Home()
                                                Screen.Transactions -> AppDestination.Transactions(0)
                                                Screen.Budgets -> AppDestination.Budgets(1)
                                                Screen.GoalsHabits -> AppDestination.GoalsHabits(0)
                                                Screen.Settings -> AppDestination.Settings()
                                                else -> AppDestination.Home()
                                            }
                                            navigateTo(dest)
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = screen.icon,
                                            contentDescription = screenTitle,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = screenTitle,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("nav_${screen.route}")
                                )
                            }
                        }
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets.safeDrawing,
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        AnimatedContent(
                            targetState = currentDestination,
                            transitionSpec = {
                                if (!animationsEnabled) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.985f)) togetherWith
                                        fadeOut(tween(150))
                                }
                            },
                            contentKey = { dest -> screenOf(dest).route },
                            label = "main_tab_transition",
                            modifier = Modifier.fillMaxSize()
                        ) { destination ->
                            when (destination) {
                                is AppDestination.Home -> HomeScreen(
                                    viewModel = viewModel,
                                    onNavigateToTransactions = { navigateTo(AppDestination.Transactions(0)) },
                                    onNavigateToBudgets = { navigateTo(AppDestination.Budgets(1)) },
                                    onNavigateToGoals = { navigateTo(AppDestination.GoalsHabits(0)) },
                                    onNavigateToHabitsPortal = { navigateTo(AppDestination.GoalsHabits(1)) },
                                    onNavigateToIncomeAllocation = { navigateTo(AppDestination.Budgets(0)) },
                                    onNavigateToAdvisory = { navigateTo(AppDestination.Advisory()) },
                                    onNavigateToJournalReminders = {
                                        journalInitialTag = "REMINDER"
                                        navigateTo(AppDestination.Journal("REMINDER"))
                                    },
                                    onOpenHelp = { showHelpPortal = true }
                                )
                                is AppDestination.Transactions -> TransactionsScreen(
                                    viewModel = viewModel,
                                    onOpenHelp = { showHelpPortal = true },
                                    isActive = true,
                                    onBack = { navigateBack() }
                                )
                                is AppDestination.Budgets -> BudgetAllocationScreen(
                                    viewModel = viewModel,
                                    initialPage = destination.initialPage,
                                    navToken = destination.navToken,
                                    isActive = true,
                                    onBack = { navigateBack() }
                                )
                                is AppDestination.GoalsHabits -> GoalsHabitsScreen(
                                    viewModel = viewModel,
                                    initialTab = destination.initialTab,
                                    navToken = destination.navToken,
                                    isActive = true,
                                    onBack = { navigateBack() }
                                )
                                is AppDestination.Journal -> JournalRemindersScreen(
                                    viewModel = viewModel,
                                    initialTagFilter = destination.initialTag.ifBlank { journalInitialTag },
                                    isActive = true,
                                    onBack = { navigateBack() }
                                )
                                is AppDestination.Advisory -> AdvisoryFeedbackScreen(
                                    viewModel = viewModel,
                                    isActive = true,
                                    onBack = { navigateBack() }
                                )
                                is AppDestination.Settings -> SettingsScreen(
                                    viewModel = viewModel,
                                    isActive = true,
                                    onBack = { navigateBack() }
                                )
                            }
                        }

                        // In-App Floating Quick-Entry Widget Button — positioned cleanly above primary FAB (zero overlap!)
                        val showInAppWidget = widgetConfig.isEnabled &&
                                widgetConfig.showInAppFloatingButton &&
                                currentScreen != Screen.Home &&
                                currentScreen != Screen.Settings &&
                                currentScreen != Screen.Journal &&
                                currentScreen != Screen.Budgets &&
                                currentScreen != Screen.GoalsHabits &&
                                currentScreen != Screen.Transactions

                        if (showInAppWidget) {
                            val iconItem = remember(widgetConfig.selectedIconId) {
                                WidgetIconRegistry.getIconById(widgetConfig.selectedIconId)
                            }
                            val themeColor = remember(widgetConfig.colorTheme, widgetConfig.customColorHex) {
                                Color(widgetConfig.resolvedColorHex)
                            }
                            val buttonSize = widgetConfig.buttonSize.sizeDp.dp
                            val bottomOffset = if (!hideFab) 84.dp else 16.dp

                            FloatingActionButton(
                                onClick = { showQuickEntryFromWidget = true },
                                containerColor = themeColor.copy(alpha = widgetConfig.alphaFloat.coerceAtLeast(0.45f)),
                                contentColor = themeColor.contrastingInk(),
                                shape = CircleShape,
                                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 16.dp, bottom = bottomOffset)
                                    .size(buttonSize)
                                    .testTag("in_app_floating_widget_button")
                            ) {
                                Icon(
                                    imageVector = iconItem.icon,
                                    contentDescription = "Quick Entry Widget Shortcut",
                                    modifier = Modifier.size((widgetConfig.buttonSize.sizeDp * 0.45).dp)
                                )
                            }
                        }
                    }
                }

                SyncAnimationOverlay(viewModel = viewModel)
            }
        }
    }

    // Lost-Device Cloud Recovery Onboarding Dialog (shown once on fresh empty install)
    if (showLostDevicePrompt && txList.isEmpty() && !isCloudAuthorized) {
        AlertDialog(
            onDismissRequest = {
                onboardingPrefs.edit().putBoolean("cloud_restore_prompt_dismissed", true).apply()
                showLostDevicePrompt = false
            },
            icon = {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = "Welcome to GFinance",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "Lost or replaced your previous device? Sign in with Google Drive to securely detect and restore your encrypted cloud backup, or start fresh right away.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onboardingPrefs.edit().putBoolean("cloud_restore_prompt_dismissed", true).apply()
                        showLostDevicePrompt = false
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, viewModel.buildGoogleDriveAuthUri()))
                        } catch (_: Exception) {
                            navigateTo(AppDestination.Settings())
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Restore from Cloud")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onboardingPrefs.edit().putBoolean("cloud_restore_prompt_dismissed", true).apply()
                        showLostDevicePrompt = false
                    }
                ) {
                    Text("Start Fresh", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showComprehensiveEntryDialog) {
        ComprehensiveEntryDialog(
            viewModel = viewModel,
            initialType = "EXPENSE",
            onDismiss = { showComprehensiveEntryDialog = false }
        )
    }

    // Scoped collection: only collect accounts & baseCurrency when QuickEntryDialog is open
    if (showQuickEntryFromWidget) {
        val accounts by viewModel.accounts.collectAsState()
        val baseCurrency by viewModel.baseCurrency.collectAsState()
        QuickEntryDialog(
            widgetConfig = widgetConfig,
            accounts = accounts,
            baseCurrency = baseCurrency,
            onSave = { amount, type, title, category, subcategory, fromAccountId, toAccountId, note, description, dateMillis ->
                val combinedNotes = when {
                    note.isNotBlank() && description.isNotBlank() -> "$note • $description"
                    note.isNotBlank() -> note
                    else -> description
                }
                val fromAcc = accounts.find { it.id == fromAccountId } ?: accounts.firstOrNull()
                val toAcc = accounts.find { it.id == toAccountId }
                val finalTitle = title.ifBlank {
                    if (type == "TRANSFER" && fromAcc != null && toAcc != null) {
                        "Transfer: ${fromAcc.name} → ${toAcc.name}"
                    } else {
                        description.ifBlank { note.ifBlank { category } }
                    }
                }
                viewModel.recordComprehensiveTransaction(
                    title = finalTitle,
                    amount = amount,
                    currency = fromAcc?.currency ?: baseCurrency,
                    type = type,
                    category = category,
                    subcategory = subcategory,
                    dateMillis = dateMillis,
                    notes = combinedNotes,
                    fromAccountId = if (type == "EXPENSE" || type == "TRANSFER") fromAccountId else null,
                    toAccountId = if (type == "INCOME") fromAccountId else if (type == "TRANSFER") toAccountId else null
                )
                showQuickEntryFromWidget = false
            },
            onDismiss = { showQuickEntryFromWidget = false }
        )
    }

    if (showAutoParseModal) {
        val allAccounts by viewModel.accounts.collectAsState()
        val customCats by viewModel.customCategories.collectAsState()
        val availableCatNames = remember(customCats) {
            (CategoryRegistry.expenseCategories.keys +
                CategoryRegistry.incomeCategories.keys +
                CategoryRegistry.otherCategories.keys +
                customCats.map { it.name }).distinct().toList()
        }
        AutoParseDialog(
            initialText = autoParseInitialText,
            initialSender = autoParseInitialSender,
            initialReceivedAtMillis = autoParseInitialReceivedAt,
            accounts = allAccounts,
            availableCategories = availableCatNames,
            parseFunction = { raw, sender, ts ->
                viewModel.parseSharedTextWithSmsEngine(
                    rawText = raw,
                    senderAddress = sender,
                    receivedAtMillis = if (ts > 0L) ts else System.currentTimeMillis()
                )
            },
            onDismiss = { showAutoParseModal = false },
            onConfirmResult = { confirmedResult, rawText ->
                viewModel.ingestAutoDetectedTransaction(confirmedResult, rawText)
                val merchantKey = confirmedResult.counterpartyName.ifBlank { confirmedResult.cleanTitle }
                if (merchantKey.isNotBlank() && !confirmedResult.type.equals("TRANSFER", ignoreCase = true)) {
                    viewModel.saveMerchantMemoryForEntry(merchantKey, confirmedResult.category)
                }
                showAutoParseModal = false
            }
        )
    }

    if (showJournalSortDialog) {
        JournalSortCustomizationDialog(
            viewModel = viewModel,
            onDismiss = { showJournalSortDialog = false }
        )
    }
}
