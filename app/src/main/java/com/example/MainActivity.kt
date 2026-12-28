package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import com.example.domain.security.AppLockManager
import com.example.ui.screens.security.AppLockScreen
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppMode
import com.example.domain.LanguageService
import com.example.domain.LocalAppMode
import com.example.domain.WidgetIconRegistry
import com.example.ui.FinanceViewModel
import com.example.ui.components.AutoParseDialog
import com.example.ui.components.ComprehensiveEntryDialog
import com.example.ui.components.JournalSortCustomizationDialog
import com.example.ui.components.SyncAnimationOverlay
import com.example.ui.screens.*
import com.example.ui.theme.ForestGreenPrimary
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey900

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Home : Screen("home", "Dashboard", Icons.Default.Dashboard)
    object Transactions : Screen("transactions", "Records", Icons.Default.ReceiptLong)
    object Budgets : Screen("budgets", "Budgets", Icons.Default.PieChart)
    object GoalsHabits : Screen("goals_habits", "Milestones", Icons.Default.Flag)
    object Journal : Screen("journal", "Planner", Icons.Default.EventNote)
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

class MainActivity : FragmentActivity() {

    private val viewModel: FinanceViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLockManager.init(this)
        enableEdgeToEdge()

        // Handle shared text intent from other apps (e.g. sharing an SMS or bank notification)
        handleIncomingIntent(intent)

        setContent {
            MyApplicationTheme {
                val isAppLocked by AppLockManager.isAppLocked.collectAsState()
                if (isAppLocked) {
                    AppLockScreen(
                        activity = this@MainActivity,
                        onUnlocked = {
                            AppLockManager.unlock()
                        }
                    )
                } else {
                    MainAppScaffold(viewModel = viewModel)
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

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        try {
            super.startActivityForResult(intent, requestCode, options)
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "startActivityForResult failed: ${e.message}", e)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(intent: Intent, requestCode: Int) {
        startActivityForResult(intent, requestCode, null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        try {
            if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!sharedText.isNullOrBlank()) {
                    viewModel.setSharedTextToParse(sharedText)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScaffold(viewModel: FinanceViewModel) {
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
        if (!isSame) {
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
    val userMessage by viewModel.userMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showHelpPortal by remember { mutableStateOf(false) }
    var showAutoParseModal by remember { mutableStateOf(false) }
    var autoParseInitialText by remember { mutableStateOf("") }
    var showComprehensiveEntryDialog by remember { mutableStateOf(false) }
    var showJournalSortDialog by remember { mutableStateOf(false) }
    val appMode by viewModel.appMode.collectAsState()
    val widgetConfig by viewModel.widgetConfig.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    var showQuickEntryFromWidget by remember { mutableStateOf(false) }

    // Step-Back Navigation Handler: Returns to previous screen visited instead of jumping to home
    BackHandler(enabled = backStack.size > 1 || showHelpPortal) {
        if (showHelpPortal) {
            showHelpPortal = false
        } else {
            navigateBack()
        }
    }

    // When shared text is detected from intent
    LaunchedEffect(sharedTextToParse) {
        if (!sharedTextToParse.isNullOrBlank()) {
            autoParseInitialText = sharedTextToParse!!
            showAutoParseModal = true
            viewModel.setSharedTextToParse(null)
        }
    }

    // Trigger snackbars on user messages
    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    CompositionLocalProvider(LocalAppMode provides appMode) {
        if (showHelpPortal) {
            HelpGuideScreen(
                onBack = { showHelpPortal = false }
            )
        } else {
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
                                            shape = RoundedCornerShape(4.dp),
                                            color = ForestGreenPrimary.copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = "PRO",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = ForestGreenPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            },
                            actions = {
                                if (appMode == AppMode.LEARNER) {
                                    IconButton(
                                        onClick = { showHelpPortal = true },
                                        modifier = Modifier.testTag("top_bar_help_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.HelpOutline,
                                            contentDescription = "Help & User Guide",
                                            tint = ForestGreenPrimary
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
                                        tint = ForestGreenPrimary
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
                val hideFab = currentScreen == Screen.Journal ||
                        currentScreen == Screen.Settings ||
                        currentScreen == Screen.Budgets ||
                        (currentScreen == Screen.Transactions && isAccountsTabActive)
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
                    contentColor = ForestGreenPrimary,
                    tonalElevation = 6.dp,
                    modifier = Modifier.testTag("bottom_nav_bar")
                ) {
                    val screens = listOf(
                        Screen.Home,
                        Screen.Transactions,
                        Screen.Budgets,
                        Screen.GoalsHabits,
                        Screen.Journal,
                        Screen.Advisory,
                        Screen.Settings
                    )

                    screens.forEach { screen ->
                        val isSelected = currentScreen == screen
                        val screenTitle = when (screen) {
                            Screen.Home -> LanguageService.getString("nav_dashboard", currentLanguage)
                            Screen.Transactions -> LanguageService.getString("nav_records", currentLanguage)
                            Screen.Budgets -> LanguageService.getString("nav_budgets", currentLanguage)
                            Screen.GoalsHabits -> LanguageService.getString("nav_milestones", currentLanguage)
                            Screen.Journal -> LanguageService.getString("nav_journal", currentLanguage)
                            Screen.Advisory -> LanguageService.getString("nav_advisory", currentLanguage)
                            Screen.Settings -> LanguageService.getString("nav_settings", currentLanguage)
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
                                        Screen.Journal -> {
                                            journalInitialTag = "ALL"
                                            AppDestination.Journal("ALL")
                                        }
                                        Screen.Advisory -> AppDestination.Advisory()
                                        Screen.Settings -> AppDestination.Settings()
                                    }
                                    navigateTo(dest)
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = screen.icon,
                                    contentDescription = screenTitle,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = screenTitle,
                                    fontSize = 9.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ForestGreenPrimary,
                                selectedTextColor = ForestGreenPrimary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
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
                val visitedScreens = remember { mutableStateMapOf<Screen, Boolean>() }
                visitedScreens[currentScreen] = true

                val allScreens = remember {
                    listOf(
                        Screen.Home,
                        Screen.Transactions,
                        Screen.Budgets,
                        Screen.GoalsHabits,
                        Screen.Journal,
                        Screen.Advisory,
                        Screen.Settings
                    )
                }

                allScreens.forEach { screen ->
                    if (visitedScreens[screen] == true) {
                        val isActive = currentScreen == screen
                        Box(
                            modifier = if (isActive) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier
                                    .size(0.dp)
                                    .alpha(0f)
                                    .clearAndSetSemantics { }
                            }
                        ) {
                            when (screen) {
                                Screen.Home -> HomeScreen(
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
                                Screen.Transactions -> TransactionsScreen(
                                    viewModel = viewModel,
                                    onOpenHelp = { showHelpPortal = true },
                                    isActive = isActive,
                                    onBack = { navigateBack() }
                                )
                                Screen.Budgets -> BudgetAllocationScreen(
                                    viewModel = viewModel,
                                    initialPage = (currentDestination as? AppDestination.Budgets)?.initialPage ?: 1,
                                    navToken = (currentDestination as? AppDestination.Budgets)?.navToken ?: 0L,
                                    isActive = isActive,
                                    onBack = { navigateBack() }
                                )
                                Screen.GoalsHabits -> GoalsHabitsScreen(
                                    viewModel = viewModel,
                                    initialTab = (currentDestination as? AppDestination.GoalsHabits)?.initialTab ?: 0,
                                    navToken = (currentDestination as? AppDestination.GoalsHabits)?.navToken ?: 0L,
                                    isActive = isActive,
                                    onBack = { navigateBack() }
                                )
                                Screen.Journal -> JournalRemindersScreen(
                                    viewModel = viewModel,
                                    initialTagFilter = (currentDestination as? AppDestination.Journal)?.initialTag ?: journalInitialTag,
                                    isActive = isActive,
                                    onBack = { navigateBack() }
                                )
                                Screen.Advisory -> AdvisoryFeedbackScreen(
                                    viewModel = viewModel,
                                    isActive = isActive,
                                    onBack = { navigateBack() }
                                )
                                Screen.Settings -> SettingsScreen(
                                    viewModel = viewModel,
                                    isActive = isActive,
                                    onBack = { navigateBack() }
                                )
                            }
                        }
                    }
                }

                // Screen Floating Green Button (Widget representation on the screen - not shown in Settings, Journal, Budgets, Goals, or Accounts)
                if (widgetConfig.isEnabled && widgetConfig.showInAppFloatingButton && currentScreen != Screen.Settings && currentScreen != Screen.Journal && currentScreen != Screen.Budgets && currentScreen != Screen.GoalsHabits && !(currentScreen == Screen.Transactions && isAccountsTabActive)) {
                    val iconItem = remember(widgetConfig.selectedIconId) {
                        WidgetIconRegistry.getIconById(widgetConfig.selectedIconId)
                    }
                    val themeColor = remember(widgetConfig.colorTheme) {
                        Color(widgetConfig.colorTheme.hexColor)
                    }
                    val buttonSize = widgetConfig.buttonSize.sizeDp.dp

                    FloatingActionButton(
                        onClick = { showQuickEntryFromWidget = true },
                        containerColor = themeColor.copy(alpha = widgetConfig.alphaFloat),
                        contentColor = PureWhite,
                        shape = CircleShape,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 16.dp)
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

        // Subtle Compose Sync & Milestone Animation Indicator
        SyncAnimationOverlay(viewModel = viewModel)
    }
    }

    // Comprehensive Classified Entry Dialog (Default fill page on EXPENSE with accounts & subcategories)
    if (showComprehensiveEntryDialog) {
        ComprehensiveEntryDialog(
            viewModel = viewModel,
            initialType = "EXPENSE",
            onDismiss = { showComprehensiveEntryDialog = false }
        )
    }

    // Quick Entry Dialog Popup from Widget
    if (showQuickEntryFromWidget) {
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

    // Smart Auto-Parser Modal
    if (showAutoParseModal) {
        AutoParseDialog(
            initialText = autoParseInitialText,
            onDismiss = { showAutoParseModal = false },
            onConfirm = { title, amount, currency, type, category, subcategory, notes, rawText ->
                viewModel.addTransaction(
                    title = title,
                    amount = amount,
                    currency = currency,
                    type = type,
                    category = category,
                    subcategory = subcategory,
                    notes = notes,
                    rawSharedText = rawText,
                    isAutoParsed = true
                )
                showAutoParseModal = false
            }
        )
    }

    // Customization & Sort Options Dialog
    if (showJournalSortDialog) {
        JournalSortCustomizationDialog(
            viewModel = viewModel,
            onDismiss = { showJournalSortDialog = false }
        )
    }
}
