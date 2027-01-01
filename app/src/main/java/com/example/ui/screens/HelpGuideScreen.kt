package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*

/**
 * Help topic definitions covering all core app capabilities.
 */
enum class HelpCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentColor: Color,
    val tag: String
) {
    GET_STARTED(
        title = "Get Started",
        subtitle = "App overview, onboarding, setup, and navigation philosophy",
        icon = Icons.Default.RocketLaunch,
        accentColor = ForestGreenPrimary,
        tag = "get_started"
    ),
    DASHBOARD(
        title = "Dashboard",
        subtitle = "Net balance, unified wealth meter, cash flow, and quick controls",
        icon = Icons.Default.Dashboard,
        accentColor = NavyAccent,
        tag = "dashboard"
    ),
    BUDGET(
        title = "Budget",
        subtitle = "Visual Evaluator, Income Evaluator, Frameworks & Budget Limits",
        icon = Icons.Default.PieChart,
        accentColor = GracedGold,
        tag = "budget"
    ),
    MILESTONES(
        title = "Milestones",
        subtitle = "Financial target tracker, goal progress, and habit streaks",
        icon = Icons.Default.Flag,
        accentColor = MintAccent,
        tag = "milestones"
    ),
    JOURNAL(
        title = "Journal",
        subtitle = "Financial reflections, emotional spending logs, and bill reminders",
        icon = Icons.Default.Book,
        accentColor = WarningAmber,
        tag = "journal"
    ),
    AI_ADVISORY(
        title = "Ai Advisory",
        subtitle = "Intelligent leak detection, budget audits, and tailored recommendations",
        icon = Icons.Default.AutoAwesome,
        accentColor = ForestGreenLight,
        tag = "ai_advisory"
    ),
    SETTINGS(
        title = "Settings",
        subtitle = "Multi-currency, app lock & privacy, language options, and reminders",
        icon = Icons.Default.Settings,
        accentColor = SlateGrey700,
        tag = "settings"
    ),
    HOW_TO(
        title = "How to",
        subtitle = "Step-by-step master guides for entering entries and performing every action",
        icon = Icons.AutoMirrored.Filled.Help,
        accentColor = CrimsonExpense,
        tag = "how_to"
    )
}

data class SearchSuggestion(
    val title: String,
    val category: HelpCategory,
    val snippet: String,
    val targetSection: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpGuideScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialCategory: HelpCategory? = null,
    onReplayTour: (() -> Unit)? = null
) {
    var selectedCategory by remember { mutableStateOf<HelpCategory?>(initialCategory) }
    var selectedTargetSection by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current

    // Hardware/Gesture back handler: return to main topic directory if inside detail, or exit help screen
    BackHandler {
        if (selectedCategory != null) {
            selectedCategory = null
            selectedTargetSection = null
        } else {
            onBack()
        }
    }

    // Comprehensive knowledge index for fast search & auto-suggestions
    val knowledgeBase = remember {
        listOf(
            SearchSuggestion(
                title = "How to Enter a New Entry (Expense/Income)",
                category = HelpCategory.HOW_TO,
                snippet = "Detailed 6-step procedure for feeding income, expense, or transfers via Keypad",
                targetSection = "enter_entry"
            ),
            SearchSuggestion(
                title = "How to Evaluate Your Finances",
                category = HelpCategory.HOW_TO,
                snippet = "Step-by-step workflow: Visual Evaluator, Income Evaluator, and Budget Limits",
                targetSection = "evaluate_finances"
            ),
            SearchSuggestion(
                title = "Visual Evaluator Overview",
                category = HelpCategory.BUDGET,
                snippet = "Default budget opening screen with visual distribution bar and interactive charts",
                targetSection = "visual_evaluator"
            ),
            SearchSuggestion(
                title = "Income Evaluator & Frameworks",
                category = HelpCategory.BUDGET,
                snippet = "Distribute base revenue using 50/30/20, 70/20/10, or custom pillar models",
                targetSection = "income_evaluator"
            ),
            SearchSuggestion(
                title = "Budget Limits & Category Caps",
                category = HelpCategory.BUDGET,
                snippet = "Set spending caps with safe green (<80%), warning amber (80-100%), and exceeded red alerts",
                targetSection = "budget_limits"
            ),
            SearchSuggestion(
                title = "Dashboard Net Worth & Liquidity",
                category = HelpCategory.DASHBOARD,
                snippet = "Cash, Bank, Mobile Money, and Savings balances aggregated in real time",
                targetSection = "net_balance"
            ),
            SearchSuggestion(
                title = "Unified Wealth Meter",
                category = HelpCategory.DASHBOARD,
                snippet = "Composite financial health score tracking your savings rate and budget discipline",
                targetSection = "wealth_meter"
            ),
            SearchSuggestion(
                title = "Customize Dashboard Layout",
                category = HelpCategory.DASHBOARD,
                snippet = "Use the Tune icon to toggle cards, sync indicator, and visual distribution bar",
                targetSection = "customize_dashboard"
            ),
            SearchSuggestion(
                title = "Milestone Goal Tracker",
                category = HelpCategory.MILESTONES,
                snippet = "Create short, medium, and long-term targets (Emergency Fund, Investment, House)",
                targetSection = "goal_tracker"
            ),
            SearchSuggestion(
                title = "Financial Habit Streaks",
                category = HelpCategory.MILESTONES,
                snippet = "Build daily money disciplines (e.g. logging daily coffee, no impulse buys)",
                targetSection = "habits"
            ),
            SearchSuggestion(
                title = "Journal Reflections & Emotional Spending",
                category = HelpCategory.JOURNAL,
                snippet = "Log emotional triggers, mindful reflections, financial wins, and lessons learned",
                targetSection = "reflections"
            ),
            SearchSuggestion(
                title = "Bill & Due-Date Reminders",
                category = HelpCategory.JOURNAL,
                snippet = "Never miss a debt installment, utility bill, or subscription renewal",
                targetSection = "reminders"
            ),
            SearchSuggestion(
                title = "AI Advisory Chat, Diet Review & Routine Check-In",
                category = HelpCategory.AI_ADVISORY,
                snippet = "Interactive Gemini AI Logic & offline advisor with evidence links, voice input, diet review & routine logging",
                targetSection = "ai_insights"
            ),
            SearchSuggestion(
                title = "Intelligent Financial Import (.mmbak, Excel, CSV, JSON)",
                category = HelpCategory.SETTINGS,
                snippet = "8-stage guided import wizard with account/category reconciliation, duplicate checks & batch rollback",
                targetSection = "intelligent_import"
            ),
            SearchSuggestion(
                title = "Selective Data Reset & Fresh Start",
                category = HelpCategory.SETTINGS,
                snippet = "Reset specific departments or full workspace while keeping default accounts, categories & backups safe",
                targetSection = "reset_fresh_start"
            ),
            SearchSuggestion(
                title = "App Lock Security (PIN & Biometrics)",
                category = HelpCategory.SETTINGS,
                snippet = "Protect GFinance with a PBKDF2-encrypted PIN, fingerprint/biometrics, and auto-lock timeout",
                targetSection = "security_app_lock"
            ),
            SearchSuggestion(
                title = "Auto-Entries SMS Sensor & Transfer Tariffs",
                category = HelpCategory.SETTINGS,
                snippet = "Auto-detect M-Pesa, Tigo Pesa, CRDB, NMB SMS alerts with fee splitting & duplicate detection",
                targetSection = "sms_sensor"
            ),
            SearchSuggestion(
                title = "Multi-Currency & Conversion Rates",
                category = HelpCategory.SETTINGS,
                snippet = "Configure base currency ($ USD, € EUR, £ GBP, KES, UGX, etc.) and exchange rates",
                targetSection = "currency_setup"
            ),
            SearchSuggestion(
                title = "App Architecture & First Steps",
                category = HelpCategory.GET_STARTED,
                snippet = "Quick onboarding guide: currency setup, first account balance, and navigation",
                targetSection = "onboarding"
            ),
            SearchSuggestion(
                title = "Language Settings: Option 2 Swahili (Kiswahili)",
                category = HelpCategory.SETTINGS,
                snippet = "Switch app language to Swahili, French, Spanish, Arabic, or explore Swahili financial terms",
                targetSection = "language_settings"
            ),
            SearchSuggestion(
                title = "How to Change Language to Swahili",
                category = HelpCategory.HOW_TO,
                snippet = "4-step quick guide to switch language to Swahili (Kiswahili) or other languages",
                targetSection = "change_language"
            )
        )
    }

    // Dynamic suggestions matching user input
    val suggestions by remember(searchQuery) {
        derivedStateOf {
            if (searchQuery.trim().length >= 2) {
                val queryLower = searchQuery.trim().lowercase()
                knowledgeBase.filter { item ->
                    item.title.lowercase().contains(queryLower) ||
                    item.snippet.lowercase().contains(queryLower) ||
                    item.category.title.lowercase().contains(queryLower)
                }.take(6)
            } else {
                emptyList()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (selectedCategory != null) selectedCategory!!.title else "Help & Knowledge Centre",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selectedCategory != null) "Unified Wealth & Lifestyle Mastery Guide" else "Answers, Explanations & Master Guides",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedCategory != null) {
                                selectedCategory = null
                                selectedTargetSection = null
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("help_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    if (selectedCategory != null) {
                        IconButton(
                            onClick = {
                                selectedCategory = null
                                selectedTargetSection = null
                            },
                            modifier = Modifier.testTag("help_all_topics_action")
                        ) {
                            Icon(
                                imageVector = Icons.Default.GridView,
                                contentDescription = "All Topics",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Interactive Search & Suggestions Header
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = "Search features, how to, evaluator...",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        searchQuery = ""
                                        focusManager.clearFocus()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear Search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            focusManager.clearFocus()
                            if (suggestions.isNotEmpty()) {
                                val first = suggestions.first()
                                selectedCategory = first.category
                                selectedTargetSection = first.targetSection
                                searchQuery = ""
                            }
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("help_search_input")
                    )

                    // Replay First-Time Starter Tour banner (English / Kiswahili)
                    if (onReplayTour != null && selectedCategory == null && searchQuery.isBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ForestGreenPrimary.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onReplayTour)
                                .testTag("help_replay_tour_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayCircleOutline,
                                        contentDescription = null,
                                        tint = ForestGreenPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Replay First-Time Tour",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "6-step walkthrough in English or Kiswahili",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                    contentDescription = null,
                                    tint = ForestGreenPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    // Live Suggestions Dropdown List as user types
                    AnimatedVisibility(
                        visible = suggestions.isNotEmpty(),
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lightbulb,
                                        contentDescription = null,
                                        tint = GracedGold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "SUGGESTIONS WHILE TYPING",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                suggestions.forEach { suggestion ->
                                    val readableAccent = if (financeColors.isDark) {
                                        suggestion.category.accentColor.ensureDarkSurfaceReadable()
                                    } else {
                                        suggestion.category.accentColor
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                selectedCategory = suggestion.category
                                                selectedTargetSection = suggestion.targetSection
                                                searchQuery = ""
                                                focusManager.clearFocus()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            color = readableAccent.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = suggestion.category.title,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = readableAccent,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = suggestion.title,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = suggestion.snippet,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Topic Navigation Pills (Horizontal Row)
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp)
                    ) {
                        item(key = "ALL_TOPICS") {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = {
                                    selectedCategory = null
                                    selectedTargetSection = null
                                    searchQuery = ""
                                },
                                label = { Text("All Topics", fontSize = 12.sp) },
                                leadingIcon = {
                                    Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ForestGreenPrimary,
                                    selectedLabelColor = PureWhite,
                                    selectedLeadingIconColor = PureWhite
                                )
                            )
                        }

                        items(HelpCategory.values(), key = { it.name }) { category ->
                            val isSelected = selectedCategory == category
                            val chipInk = category.accentColor.contrastingInk()
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedCategory = category
                                    selectedTargetSection = null
                                    searchQuery = ""
                                },
                                label = { Text(category.title, fontSize = 12.sp) },
                                leadingIcon = {
                                    Icon(category.icon, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = category.accentColor,
                                    selectedLabelColor = chipInk,
                                    selectedLeadingIconColor = chipInk
                                )
                            )
                        }
                    }
                }
            }

            // Main Content Area: Animated Directory <-> Topic Detail transition
            AnimatedContent(
                targetState = selectedCategory,
                transitionSpec = {
                    if (animationsEnabled) {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    } else {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    }
                },
                label = "helpDirectoryDetailTransition",
                modifier = Modifier.fillMaxSize()
            ) { currentCategory ->
                if (currentCategory == null) {
                    HelpTopicsDirectory(
                        searchQuery = searchQuery,
                        onSelectCategory = {
                            selectedCategory = it
                            selectedTargetSection = null
                        }
                    )
                } else {
                    HelpTopicDetailView(
                        category = currentCategory,
                        onSelectAnotherCategory = {
                            selectedCategory = it
                            selectedTargetSection = null
                        },
                        initialTargetSection = selectedTargetSection
                    )
                }
            }
        }
    }
}

/**
 * Grid/List of all 8 core topics with visual preview cards.
 */
@Composable
fun HelpTopicsDirectory(
    searchQuery: String,
    onSelectCategory: (HelpCategory) -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val filteredCategories = remember(searchQuery) {
        if (searchQuery.isBlank()) {
            HelpCategory.values().toList()
        } else {
            val q = searchQuery.lowercase().trim()
            HelpCategory.values().filter {
                it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("help_topics_directory"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Guide Banner with Assistive Graphic
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = financeColors.heroCardContainer
                ),
                border = BorderStroke(1.dp, financeColors.heroCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = ForestGreenLight.copy(alpha = 0.2f),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.School,
                                    contentDescription = null,
                                    tint = ForestGreenLight,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "GFinance Master Guide",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                            Text(
                                text = "Everything you need to master your wealth & lifestyle",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey300
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Assistive Visual Banner Graphic
                    AssistiveAppFlowDiagram()

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "8 Comprehensive Topics Available",
                            style = MaterialTheme.typography.labelSmall,
                            color = MintAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PureWhite.copy(alpha = 0.1f)
                        ) {
                            Text(
                                text = "Tap any topic below",
                                fontSize = 11.sp,
                                color = PureWhite,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Section Title
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Topic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "SELECT A TOPIC TO LEARN",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Topics Cards
        items(filteredCategories, key = { it.name }) { category ->
            TopicDirectoryCard(
                category = category,
                onClick = { onSelectCategory(category) }
            )
        }

        // Graced Footer
        item {
            GracedFooter()
        }
    }
}

@Composable
fun TopicDirectoryCard(
    category: HelpCategory,
    onClick: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val readableAccent = if (financeColors.isDark) {
        category.accentColor.ensureDarkSurfaceReadable()
    } else {
        category.accentColor
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("help_card_${category.tag}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = readableAccent.copy(alpha = 0.14f),
                modifier = Modifier.size(50.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = category.icon,
                        contentDescription = null,
                        tint = readableAccent,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (category == HelpCategory.HOW_TO) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = financeColors.expenseContainer
                        ) {
                            Text(
                                text = "Action Guide",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = financeColors.expense,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = category.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun helpSectionScrollIndex(category: HelpCategory, targetSection: String?): Int? {
    if (targetSection.isNullOrBlank()) return null
    // Item 0 = Topic Header Card, Item 1 = Assistive Visual Card, Item 2+ = Section cards
    return when (category) {
        HelpCategory.GET_STARTED -> when (targetSection) {
            "onboarding" -> 3
            else -> null
        }
        HelpCategory.DASHBOARD -> when (targetSection) {
            "net_balance" -> 2
            "wealth_meter" -> 3
            "customize_dashboard" -> 4
            else -> null
        }
        HelpCategory.BUDGET -> when (targetSection) {
            "visual_evaluator" -> 2
            "income_evaluator" -> 3
            "budget_limits" -> 4
            else -> null
        }
        HelpCategory.MILESTONES -> when (targetSection) {
            "goal_tracker" -> 2
            "habits" -> 3
            else -> null
        }
        HelpCategory.JOURNAL -> when (targetSection) {
            "reflections" -> 2
            "reminders" -> 3
            else -> null
        }
        HelpCategory.AI_ADVISORY -> when (targetSection) {
            "ai_insights" -> 2
            else -> null
        }
        HelpCategory.SETTINGS -> when (targetSection) {
            "currency_setup" -> 3
            "language_settings" -> 5
            else -> null
        }
        HelpCategory.HOW_TO -> when (targetSection) {
            "enter_entry" -> 2
            "evaluate_finances" -> 3
            "change_language" -> 7
            else -> null
        }
    }
}

/**
 * Detailed view for an individual Help Topic with Assistive Pictures/Diagrams,
 * functional walkthroughs, and step-by-step guides.
 */
@Composable
fun HelpTopicDetailView(
    category: HelpCategory,
    onSelectAnotherCategory: (HelpCategory) -> Unit,
    initialTargetSection: String? = null
) {
    val headerInk = category.accentColor.contrastingInk()
    val listState = rememberLazyListState()

    LaunchedEffect(category, initialTargetSection) {
        val targetIndex = helpSectionScrollIndex(category, initialTargetSection)
        if (targetIndex != null) {
            listState.animateScrollToItem(targetIndex)
        } else {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("help_detail_${category.tag}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Item 0: Topic Header Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = category.accentColor
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = headerInk.copy(alpha = 0.2f),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = category.icon,
                                contentDescription = null,
                                tint = headerInk,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = category.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = headerInk
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = category.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = headerInk.copy(alpha = 0.9f)
                        )
                    }
                }
            }
        }

        // Item 1..N: Topic-specific assistive diagram & individual expandable section items
        when (category) {
            HelpCategory.GET_STARTED -> getStartedTopicItems(initialTargetSection)
            HelpCategory.DASHBOARD -> dashboardTopicItems(initialTargetSection)
            HelpCategory.BUDGET -> budgetTopicItems(initialTargetSection)
            HelpCategory.MILESTONES -> milestonesTopicItems(initialTargetSection)
            HelpCategory.JOURNAL -> journalTopicItems(initialTargetSection)
            HelpCategory.AI_ADVISORY -> aiAdvisoryTopicItems(initialTargetSection)
            HelpCategory.SETTINGS -> settingsTopicItems(initialTargetSection)
            HelpCategory.HOW_TO -> howToTopicItems(initialTargetSection)
        }

        // Next/Related Topics suggestions
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "EXPLORE OTHER TOPICS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val otherCategories = HelpCategory.values().filter { it != category }.take(3)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        otherCategories.forEach { other ->
                            OutlinedButton(
                                onClick = { onSelectAnotherCategory(other) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = other.title,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Graced Footer
        item {
            GracedFooter()
        }
    }
}

/* ==============================================================================
 * 1. GET STARTED CONTENT & ASSISTIVE DIAGRAMS
 * ============================================================================== */
@Composable
fun GetStartedTopicContent() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Assistive Visual: Onboarding Roadmap Diagram
        AssistiveSectionCard(
            title = "Assistive Visual: App Architecture Roadmap",
            icon = Icons.Default.Map
        ) {
            AssistiveRoadmapDiagram()
        }

        HelpSectionItem(
            stepNumber = "1",
            title = "What is GFinance?",
            content = "GFinance is a Unified Wealth & Lifestyle Mastery application engineered to bridge the gap between daily transactions, strategic income allocation frameworks (like 50/30/20), milestone goals, mindfulness journaling, and algorithmic AI advisory."
        )

        HelpSectionItem(
            stepNumber = "2",
            title = "First Steps to Complete",
            content = "1. Navigate to Settings -> Multi-currency: Set your primary base currency (e.g. USD $, EUR €, KES, UGX).\n" +
                      "2. Navigate to Dashboard -> Accounts tab: Review or customize Cash, Bank, Mobile Money, and Savings accounts.\n" +
                      "3. Navigate to Budget -> Income Evaluator: Select an allocation framework (e.g. 50% Needs, 30% Wants, 20% Savings).\n" +
                      "4. Tap the '+' Floating Action Button (FAB) at any time to record your first income or expense."
        )

        HelpSectionItem(
            stepNumber = "3",
            title = "Navigation Bar Guide",
            content = "• Dashboard: Overview of total net balance, liquidity cards, unified wealth meter, cash flow chart, and quick actions.\n" +
                      "• Records: Comprehensive transactions ledger with date filtering and search.\n" +
                      "• Budgets: Three top tabs (Visual Evaluator, Income Evaluator, Budget Limits) for full financial evaluation.\n" +
                      "• Milestones: Goal savings targets, linked accounts, progress percentages, and habit streaks.\n" +
                      "• Journal: Financial diary, emotional spending logs, reflection tags, and bill reminders.\n" +
                      "• AI Advisory: Automated financial audit engine analyzing your leaks and suggesting optimizations.\n" +
                      "• Settings: Multi-currency converter, theme options, security, and daily entry reminders."
        )
    }
}

/* ==============================================================================
 * 2. DASHBOARD CONTENT & ASSISTIVE DIAGRAMS
 * ============================================================================== */
@Composable
fun DashboardTopicContent() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Assistive Visual: Dashboard Interface Anatomy
        AssistiveSectionCard(
            title = "Assistive Visual: Dashboard Anatomy & Key Callouts",
            icon = Icons.AutoMirrored.Filled.ViewQuilt
        ) {
            AssistiveDashboardMockup()
        }

        HelpSectionItem(
            stepNumber = "1",
            title = "Net Liquidity & Multi-Account Cards",
            content = "Displays your total consolidated wealth across all liquid channels:\n" +
                      "• Cash on Hand: Physical cash balances.\n" +
                      "• Bank Accounts: Checking, payroll, and current accounts.\n" +
                      "• Mobile Money: M-Pesa, Airtel Money, or digital wallets.\n" +
                      "• Savings & Investments: High-yield savings, emergency reserves.\n" +
                      "• Credit & Liabilities: Outstanding credit card or borrowed obligations."
        )

        HelpSectionItem(
            stepNumber = "2",
            title = "Unified Wealth Meter & Financial Health Score",
            content = "The gauge in the middle evaluates your monthly health score from 0 to 100 based on:\n" +
                      "• Savings Ratio: Total savings relative to total income.\n" +
                      "• Budget Discipline: Adherence to budget limits without exceeding warning thresholds.\n" +
                      "• Cash Flow Trend: Positive net cash flow increases the index to 'Optimal' or 'Mastery'."
        )

        HelpSectionItem(
            stepNumber = "3",
            title = "Quick Actions & Customizable Widgets",
            content = "• Add Entry (+): Opens the comprehensive classified entry dialog to record income, expense, or transfer.\n" +
                      "• Fast Evaluation: Quickly navigates to the Visual Evaluator.\n" +
                      "• Tune Icon (Top Right): Customize which cards appear on your dashboard (show/hide cloud sync status, wealth meter, visual distribution bar, or quick actions)."
        )
    }
}

/* ==============================================================================
 * 3. BUDGET CONTENT & ASSISTIVE DIAGRAMS
 * ============================================================================== */
@Composable
fun BudgetTopicContent() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Assistive Visual: Three Top Tabs Comparison
        AssistiveSectionCard(
            title = "Assistive Visual: The Three Budget Tabs",
            icon = Icons.AutoMirrored.Filled.CompareArrows
        ) {
            AssistiveBudgetTabsComparison()
        }

        HelpSectionItem(
            stepNumber = "1",
            title = "Tab 1: Visual Evaluator (Default Screen)",
            content = "When you tap the Budget tab, it defaults to the Visual Evaluator.\n" +
                      "• Visual Financial Distribution Bar: Real-time proportion bar illustrating where money flowed (Housing, Food, Transport, Savings, Leisure).\n" +
                      "• Key Metrics: Total spent, remaining surplus, average daily burn rate, and projected end-of-month balance.\n" +
                      "• Interactive Breakdown: Tap on any category to view individual transaction contributions."
        )

        HelpSectionItem(
            stepNumber = "2",
            title = "Tab 2: Income Evaluator",
            content = "The core engine for strategic wealth planning. Swipe right or tap the top tab:\n" +
                      "• Base Revenue: Evaluates your revenue dynamically from recorded income entries, or lets you choose manual presets ($1,000, $2,000, $5,000, $10,000, etc.).\n" +
                      "• Allocation Frameworks: Pick proven strategies:\n" +
                      "   - 50/30/20 Rule: 50% Needs, 30% Wants, 20% Savings.\n" +
                      "   - 70/20/10 Rule: 70% Living, 20% Savings/Investments, 10% Debt/Giving.\n" +
                      "   - 80/20 Rule: 80% Living, 20% Savings.\n" +
                      "   - Custom Pillar Rules: Build your own bespoke financial allocation pillars.\n" +
                      "• Sync to Budget Groups: Automatically push strategic pillar amounts directly into your category budget limits."
        )

        HelpSectionItem(
            stepNumber = "3",
            title = "Tab 3: Budget Limits",
            content = "Set hard and soft spending ceilings on each expense category:\n" +
                      "• Safe Zone (Green <80%): You are well within your planned expenditure.\n" +
                      "• Warning Zone (Amber 80%–100%): You are approaching the limit; cautionary alerts appear.\n" +
                      "• Exceeded Zone (Red >100%): Budget breached; dynamic notifications prompt corrective action."
        )

        HelpSectionItem(
            stepNumber = "4",
            title = "How to Evaluate Your Finances in 4 Steps",
            content = "1. Open Visual Evaluator: Inspect the Distribution Bar to see which categories consume the largest share.\n" +
                      "2. Switch to Income Evaluator: Align your income with a recognized framework (e.g. 50/30/20) and check if your actual spending fits inside the Needs/Wants buckets.\n" +
                      "3. Check Budget Limits: Note any amber or red categories, and adjust habits before month end.\n" +
                      "4. Review AI Advisory: View algorithmically detected anomalies and leakages."
        )
    }
}

/* ==============================================================================
 * 4. MILESTONES CONTENT & ASSISTIVE DIAGRAMS
 * ============================================================================== */
@Composable
fun MilestonesTopicContent() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AssistiveSectionCard(
            title = "Assistive Visual: Milestone Goal & Habit Tracker",
            icon = Icons.Default.Flag
        ) {
            AssistiveMilestoneGraphic()
        }

        HelpSectionItem(
            stepNumber = "1",
            title = "Financial Goals & Target Tracking",
            content = "Set measurable financial goals:\n" +
                      "• Short Term: Emergency Fund ($1,000), Vacation, Laptop.\n" +
                      "• Medium Term: Car Down Payment, Wedding, Debt Snowball payoff.\n" +
                      "• Long Term: House Mortgage Down Payment, Retirement corpus.\n" +
                      "Each goal tracks target amount, current saved amount, target date, and computes daily saving requirements."
        )

        HelpSectionItem(
            stepNumber = "2",
            title = "Financial Habit Disciplines",
            content = "Wealth is built through daily consistency:\n" +
                      "• Track micro-habits like 'Log every expense daily', 'No impulse takeout today', 'Transfer $10 to savings'.\n" +
                      "• Maintain streaks to cultivate financial mindfulness."
        )
    }
}

/* ==============================================================================
 * 5. JOURNAL CONTENT & ASSISTIVE DIAGRAMS
 * ============================================================================== */
@Composable
fun JournalTopicContent() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AssistiveSectionCard(
            title = "Assistive Visual: Financial Journal & Reminders",
            icon = Icons.Default.Book
        ) {
            AssistiveJournalGraphic()
        }

        HelpSectionItem(
            stepNumber = "1",
            title = "Mindful Financial Diary",
            content = "Log the emotional context behind your financial moves:\n" +
                      "• Emotional Triggers: Identify stress spending, celebration purchases, or peer-pressure expenses.\n" +
                      "• Tags & Wins: Tag entries with #SmartChoice, #ImpulseResisted, #LessonLearned.\n" +
                      "• Reflection Notes: Write weekly or monthly takeaways on what worked well."
        )

        HelpSectionItem(
            stepNumber = "2",
            title = "Bill & Due-Date Reminders",
            content = "Prevent late fees and preserve credit scores:\n" +
                      "• Add reminders for rent, utilities, credit card statements, and loan installments.\n" +
                      "• Visual badges show 'Due Soon' and 'Overdue' statuses."
        )
    }
}

/* ==============================================================================
 * 6. AI ADVISORY CONTENT & ASSISTIVE DIAGRAMS
 * ============================================================================== */
@Composable
fun AiAdvisoryTopicContent() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AssistiveSectionCard(
            title = "Assistive Visual: AI Audit Engine",
            icon = Icons.Default.AutoAwesome
        ) {
            AssistiveAiAdvisoryGraphic()
        }

        HelpSectionItem(
            stepNumber = "1",
            title = "How AI Advisory Analyzes Your Finances",
            content = "The engine compares your recorded transactions against your selected Income Evaluator framework and Budget Limits:\n" +
                      "• Spending Leak Detection: Identifies recurring small expenses that balloon over the month.\n" +
                      "• Framework Drift: Flags when 'Wants' exceed your 30% guideline.\n" +
                      "• Surplus Allocation: Suggests how to route surplus income toward your top Milestone goals."
        )

        HelpSectionItem(
            stepNumber = "2",
            title = "Actionable Recommendations",
            content = "Each advisory card provides:\n" +
                      "• Severity Level: Optimization (Green), Caution (Amber), Alert (Red).\n" +
                      "• Estimated Savings: Quantified monthly impact.\n" +
                      "• Action Buttons: Direct links to adjust budget caps or transfer funds."
        )
    }
}

/* ==============================================================================
 * 7. SETTINGS CONTENT & ASSISTIVE DIAGRAMS
 * ============================================================================== */
@Composable
fun SettingsTopicContent() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AssistiveSectionCard(
            title = "Assistive Visual: Cloud Sync & Data Security",
            icon = Icons.Default.CloudSync
        ) {
            AssistiveSettingsGraphic()
        }

        HelpSectionItem(
            stepNumber = "1",
            title = "App Mode & Personalization",
            content = "Tailor your user experience:\n" +
                      "• Learner Mode: Includes comprehensive financial definitions, tips, and step guides.\n" +
                      "• Pro Mode: Compact, high-density professional dashboard for fast bookkeeping."
        )

        HelpSectionItem(
            stepNumber = "2",
            title = "Multi-Currency & Conversion",
            content = "• Change base display currency ($ USD, € EUR, £ GBP, KES, UGX, INR, CAD, etc.).\n" +
                      "• Manage custom exchange rates for foreign currency spending."
        )

        HelpSectionItem(
            stepNumber = "3",
            title = "Daily Entry Reminders",
            content = "• Configure scheduled alerts to never forget to record daily transactions.\n" +
                      "• Smart quiet mode automatically pauses reminders once entries have been made."
        )

        HelpSectionItem(
            stepNumber = "4",
            title = "Language Settings & Option 2: Swahili (Kiswahili)",
            content = "Tailor the app language to your preference:\n" +
                      "• Option 1: English (Default system language).\n" +
                      "• Option 2: Swahili (Kiswahili) - fully localized for East Africa.\n" +
                      "• Followed by French, Spanish, Arabic, German, Portuguese, Hindi, and Chinese.\n" +
                      "• Includes a comprehensive financial glossary translating key terms like Mapato, Matumizi, Bajeti, Malengo & Shajara."
        )
    }
}

/* ==============================================================================
 * 8. HOW TO CONTENT & DETAILED STEP-BY-STEP ACTION GUIDES
 * ============================================================================== */
@Composable
fun HowToTopicContent() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Master Banner
        AssistiveSectionCard(
            title = "Assistive Visual: Step-by-Step Entry Flow",
            icon = Icons.AutoMirrored.Filled.PlaylistAddCheck
        ) {
            AssistiveHowToEntryFlowDiagram()
        }

        // Action 1: How to enter a new entry / feed expense or income
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = ForestGreenPrimary,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = PureWhite, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "HOW TO ENTER A NEW ENTRY (EXPENSE OR INCOME)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Follow these precise steps whenever you spend or receive money:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                HowToStepRow(step = "Step 1", title = "Tap the '+' FAB Button", description = "Locate the emerald circular '+' button at the bottom-right corner of the screen, or tap 'Quick Add' on the Dashboard.")
                HowToStepRow(step = "Step 2", title = "Select Entry Type", description = "Toggle between 'Expense' (Red), 'Income' (Blue), or 'Transfer' (Navy) at the top of the dialog.")
                HowToStepRow(step = "Step 3", title = "Enter Amount & Title", description = "Use the built-in clean financial keypad to punch in the exact amount (e.g. 45.00). Type a brief title (e.g. 'Grocery Shopping' or 'Freelance Payment').")
                HowToStepRow(step = "Step 4", title = "Choose Category & Account", description = "Pick an appropriate category (e.g. Food & Dining, Utilities, Housing, Salary). Select the account debited or credited (Cash, Bank, Mobile Money).")
                HowToStepRow(step = "Step 5", title = "Optional Notes, Date & Tags", description = "Add optional notes, assign to a subcategory, or choose a custom transaction date if logging a past receipt.")
                HowToStepRow(step = "Step 6", title = "Tap 'Save Entry'", description = "Hit the emerald 'Save Entry' button. The app immediately updates your Net Balance, Visual Evaluator, Budget Limits, and Cash Flow trends!")
            }
        }

        // Action 2: How to evaluate your finances
        val financeColors = LocalFinanceColors.current
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = BorderStroke(1.dp, financeColors.warning.copy(alpha = 0.35f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = GracedGold,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.QueryStats, contentDescription = null, tint = GracedGold.contrastingInk(), modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "HOW TO EVALUATE YOUR FINANCES",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = financeColors.warning
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HowToStepRow(step = "Step 1", title = "Open the Budget Tab", description = "Tap 'Budgets' on the bottom navigation bar. It opens straight into the Visual Evaluator by default.")
                HowToStepRow(step = "Step 2", title = "Inspect Visual Distribution Bar", description = "Look at the colorful distribution bar: are essential Needs taking more than 50%? Are Wants expanding excessively?")
                HowToStepRow(step = "Step 3", title = "Swipe Left to Income Evaluator", description = "Review your revenue allocation. Compare actual monthly spending against the 50/30/20 or 70/20/10 strategic targets. Use manual presets if your income fluctuates.")
                HowToStepRow(step = "Step 4", title = "Swipe to Budget Limits", description = "Check if any category progress bar turned Amber (warning) or Red (exceeded). Rebalance your discretionary budget accordingly.")
                HowToStepRow(step = "Step 5", title = "Consult AI Advisory", description = "Open AI Advisory to see algorithmic recommendations for reducing overhead and increasing monthly savings.")
            }
        }

        // Action 3: How to set and edit budget limits
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "HOW TO SET AND EDIT BUDGET LIMITS",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                HowToStepRow(step = "1", title = "Go to Budget -> Budget Limits", description = "Swipe to the 3rd tab 'Budget Limits'.")
                HowToStepRow(step = "2", title = "Tap 'Set Category Limit'", description = "Choose the category (e.g. Dining Out) and enter your monthly ceiling.")
                HowToStepRow(step = "3", title = "Monitor Progress", description = "The bar will stay green until 80%, turns amber at 80%-100%, and warns with red if exceeded.")
            }
        }

        // Action 4: How to create a Milestone
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "HOW TO CREATE A MILESTONE GOAL",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                HowToStepRow(step = "1", title = "Navigate to Milestones", description = "Select Milestones from the bottom navigation bar.")
                HowToStepRow(step = "2", title = "Tap 'Add Milestone'", description = "Set title, target amount (e.g. $5,000 for Emergency Fund), deadline date, and category icon.")
                HowToStepRow(step = "3", title = "Fund the Goal", description = "Tap 'Deposit' on the goal card to allocate savings directly from your accounts.")
            }
        }

        // Action: How to Set Daily Reminders
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "HOW TO SET DAILY ENTRY REMINDERS",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                HowToStepRow(step = "1", title = "Go to Settings", description = "Tap Settings on the bottom navigation bar.")
                HowToStepRow(step = "2", title = "Select Daily Entry Reminders", description = "Turn on reminders and choose your desired evening or morning notification time.")
                HowToStepRow(step = "3", title = "Choose Frequency & Preferences", description = "Select daily, weekdays, or smart quiet mode when entries are already logged.")
            }
        }

        // Action 5: How to Change Language (Option 2: Swahili)
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = ForestGreenPrimary,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("5", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "HOW TO CHANGE LANGUAGE (OPTION 2: SWAHILI)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                HowToStepRow(step = "1", title = "Open Settings", description = "Tap 'Settings' on the bottom navigation bar.")
                HowToStepRow(step = "2", title = "Select Language Settings", description = "Tap 'Language Settings' (Option 2: Swahili & other languages).")
                HowToStepRow(step = "3", title = "Choose Swahili (Option 2)", description = "Tap on 'Swahili (Kiswahili)' or any other desired language. It activates instantly with toast feedback.")
                HowToStepRow(step = "4", title = "Explore Financial Terms", description = "View the 'Financial Terms & Glossary' tab to see translations for Mapato, Matumizi, Bajeti and Shajara.")
            }
        }
    }
}

/* ==============================================================================
 * ASSISTIVE VISUAL COMPOSABLES (HIGH QUALITY PICTURES & DIAGRAMS IN COMPOSE)
 * ============================================================================== */

@Composable
fun AssistiveSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            content()
        }
    }
}

@Composable
fun AssistiveAppFlowDiagram() {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateGrey800,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DiagramNode(icon = Icons.Default.AddCircle, label = "Record Entry", color = MintAccent)
                DiagramArrow()
                DiagramNode(icon = Icons.Default.PieChart, label = "Visual Eval", color = GracedGold)
                DiagramArrow()
                DiagramNode(icon = Icons.Default.Flag, label = "Milestone", color = NavyAccent)
                DiagramArrow()
                DiagramNode(icon = Icons.Default.AutoAwesome, label = "AI Insights", color = ForestGreenLight)
            }
        }
    }
}

@Composable
fun DiagramNode(icon: ImageVector, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = color.copy(alpha = 0.2f),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, fontSize = 9.sp, color = PureWhite, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun DiagramArrow() {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
        contentDescription = null,
        tint = SlateGrey500,
        modifier = Modifier.size(14.dp)
    )
}

@Composable
fun AssistiveRoadmapDiagram() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        RoadmapStepCard(step = "1", title = "Base Setup", desc = "Choose currency & customize initial account balances", color = ForestGreenPrimary)
        RoadmapStepCard(step = "2", title = "Income Framework", desc = "Adopt 50/30/20 or custom pillar allocation model", color = NavyPrimary)
        RoadmapStepCard(step = "3", title = "Feed Entries", desc = "Log daily expenses & incomes using the quick FAB keypad", color = GracedGold)
        RoadmapStepCard(step = "4", title = "Evaluate & Optimize", desc = "Inspect Visual Evaluator & let AI Advisory detect leaks", color = ForestGreenLight)
    }
}

@Composable
fun RoadmapStepCard(step: String, title: String, desc: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = color,
            modifier = Modifier.size(24.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(text = step, color = color.contrastingInk(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(text = title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(text = desc, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AssistiveDashboardMockup() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SlateGrey900, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mock Top Banner
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("GFINANCE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PureWhite)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(color = ForestGreenPrimary, shape = CircleShape, modifier = Modifier.size(8.dp)) {}
                Surface(color = WarningAmber, shape = CircleShape, modifier = Modifier.size(8.dp)) {}
            }
        }

        // Mock Net Balance Card
        Surface(
            color = SlateGrey800,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("[1] CONSOLIDATED NET BALANCE", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MintAccent)
                    Text("$24,850.00", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                }
                Surface(color = ForestGreenLight.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
                    Text("+14.2% MoM", fontSize = 9.sp, color = ForestGreenLight, modifier = Modifier.padding(4.dp))
                }
            }
        }

        // Mock Wealth Meter & Accounts
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                color = SlateGrey800,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("[2] WEALTH METER", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = GracedGold)
                    Text("88/100", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                    Text("Optimal Health", fontSize = 8.sp, color = MintAccent)
                }
            }

            Surface(
                color = SlateGrey800,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("[3] QUICK ACTIONS", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = NavyAccent)
                    Text("+ Add Entry", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MintAccent)
                    Text("Fast Evaluator", fontSize = 8.sp, color = SlateGrey300)
                }
            }
        }

        Text(
            text = "Annotated Callouts: [1] Liquidity Cards  [2] Health Index  [3] Quick Controls",
            fontSize = 9.sp,
            color = SlateGrey400,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun AssistiveBudgetTabsComparison() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mock Tab Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TabBadge(title = "Income Evaluator", isSelected = false, color = ForestGreenPrimary)
            TabBadge(title = "Visual Evaluator (Default)", isSelected = true, color = NavyPrimary)
            TabBadge(title = "Budget Limits", isSelected = false, color = WarningAmber)
        }

        // Tab Comparison Details
        ComparisonRow(
            tabName = "Visual Evaluator",
            role = "DEFAULT OPENING VIEW",
            feature = "Interactive Distribution Bar, spend analytics, surplus calculation, category proportions",
            color = NavyPrimary
        )
        ComparisonRow(
            tabName = "Income Evaluator",
            role = "STRATEGY & FRAMEWORKS",
            feature = "Revenue base, manual presets ($2k/$5k), 50/30/20 & custom pillar allocation",
            color = ForestGreenPrimary
        )
        ComparisonRow(
            tabName = "Budget Limits",
            role = "CEILINGS & ALERTS",
            feature = "Category caps with green safe, amber warning, and red exceeded status indicators",
            color = CrimsonExpense
        )
    }
}

@Composable
fun TabBadge(title: String, isSelected: Boolean, color: Color) {
    Surface(
        color = if (isSelected) color else Color.Transparent,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = title,
            fontSize = 9.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) color.contrastingInk() else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun ComparisonRow(tabName: String, role: String, feature: String, color: Color) {
    val financeColors = LocalFinanceColors.current
    val readableColor = if (financeColors.isDark) color.ensureDarkSurfaceReadable() else color
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
            .border(1.dp, readableColor.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(color = readableColor.copy(alpha = 0.16f), shape = RoundedCornerShape(4.dp)) {
            Text(
                text = tabName,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = readableColor,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(text = role, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = feature, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun AssistiveMilestoneGraphic() {
    Surface(
        color = SlateGrey900,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = MintAccent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Emergency Fund Milestone", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                }
                Text("68% Completed", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MintAccent)
            }
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { 0.68f },
                color = MintAccent,
                trackColor = SlateGrey700,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Saved: $6,800.00", fontSize = 10.sp, color = PureWhite)
                Text("Target: $10,000.00", fontSize = 10.sp, color = SlateGrey400)
            }
        }
    }
}

@Composable
fun AssistiveJournalGraphic() {
    val financeColors = LocalFinanceColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Reflection & Due Date Reminders", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Surface(color = financeColors.warningContainer, shape = RoundedCornerShape(4.dp)) {
                    Text("Due in 3 Days", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = financeColors.warning, modifier = Modifier.padding(4.dp))
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "\"Reviewed monthly dining expenditure. Cooked at home 4 times this week, saved $85 towards emergency fund!\"",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(4.dp)) {
                    Text("#SmartHabit", fontSize = 9.sp, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                }
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(4.dp)) {
                    Text("#MilestoneBoost", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                }
            }
        }
    }
}

@Composable
fun AssistiveAiAdvisoryGraphic() {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("AI Advisory Audit Engine", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Detected: Subscription overhead is 14% higher than your 50/30/20 target. Canceling 2 dormant streaming services could save ~$38/month.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Potential Impact: +$456/year", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Surface(color = ForestGreenPrimary, shape = RoundedCornerShape(6.dp)) {
                    Text("Apply to Budget", fontSize = 9.sp, color = PureWhite, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
        }
    }
}

@Composable
fun AssistiveSettingsGraphic() {
    Surface(
        color = NavyDarkContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = CircleShape, color = PureWhite.copy(alpha = 0.15f), modifier = Modifier.size(36.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MintAccent, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Daily Entry Reminders", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                Text("Scheduled alerts • Multi-currency • App lock & privacy", fontSize = 9.sp, color = SlateGrey300)
            }
            Surface(color = ForestGreenLight.copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
                Text("Active", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MintAccent, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
            }
        }
    }
}

@Composable
fun AssistiveHowToEntryFlowDiagram() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SlateGrey900, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("6-STEP ENTRY CREATION PIPELINE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = GracedGold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlowStepBadge(step = "1", label = "Tap FAB", color = ForestGreenLight)
            DiagramArrow()
            FlowStepBadge(step = "2", label = "Type", color = NavyAccent)
            DiagramArrow()
            FlowStepBadge(step = "3", label = "Keypad", color = WarningAmber)
            DiagramArrow()
            FlowStepBadge(step = "4", label = "Category", color = MintAccent)
            DiagramArrow()
            FlowStepBadge(step = "5", label = "Save", color = ForestGreenPrimary)
        }
    }
}

@Composable
fun FlowStepBadge(step: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = color, modifier = Modifier.size(26.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(text = step, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color.contrastingInk())
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = label, fontSize = 8.sp, color = PureWhite)
    }
}

@Composable
fun HelpSectionItem(
    stepNumber: String,
    title: String,
    content: String,
    initialExpanded: Boolean = true,
    highlighted: Boolean = false,
    sectionId: String? = null
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    var expanded by remember(sectionId, initialExpanded, highlighted) {
        mutableStateOf(initialExpanded || highlighted)
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (highlighted) 3.dp else 1.dp),
        border = BorderStroke(
            width = if (highlighted) 2.dp else 1.dp,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .let { mod -> if (sectionId != null) mod.testTag("help_section_$sectionId") else mod }
            .animateContentSize(animationSpec = if (animationsEnabled) tween(220) else snap())
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stepNumber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (highlighted) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "MATCHED",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse section" else "Expand section",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = content,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun ExpandableHowToCard(
    title: String,
    titleColor: Color,
    borderColor: Color? = null,
    badgeContent: (@Composable () -> Unit)? = null,
    initialExpanded: Boolean = true,
    highlighted: Boolean = false,
    sectionId: String? = null,
    body: @Composable ColumnScope.() -> Unit
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    var expanded by remember(sectionId, initialExpanded, highlighted) {
        mutableStateOf(initialExpanded || highlighted)
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (highlighted) 4.dp else 2.dp),
        border = when {
            highlighted -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            borderColor != null -> BorderStroke(1.dp, borderColor)
            else -> null
        },
        modifier = Modifier
            .fillMaxWidth()
            .let { mod -> if (sectionId != null) mod.testTag("help_section_$sectionId") else mod }
            .animateContentSize(animationSpec = if (animationsEnabled) tween(220) else snap())
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (badgeContent != null) {
                    badgeContent()
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    modifier = Modifier.weight(1f)
                )
                if (highlighted) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "MATCHED",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse guide" else "Expand guide",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(10.dp))
                body()
            }
        }
    }
}

private fun LazyListScope.getStartedTopicItems(targetSection: String?) {
    item {
        AssistiveSectionCard(
            title = "Assistive Visual: App Architecture Roadmap",
            icon = Icons.Default.Map
        ) {
            AssistiveRoadmapDiagram()
        }
    }
    item {
        HelpSectionItem(
            stepNumber = "1",
            title = "What is GFinance?",
            content = "GFinance is a Unified Wealth & Lifestyle Mastery application engineered to bridge the gap between daily transactions, strategic income allocation frameworks (like 50/30/20), milestone goals, mindfulness journaling, and algorithmic AI advisory.",
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "what_is_gfinance"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "2",
            title = "First Steps to Complete",
            content = "1. Navigate to Settings -> Multi-currency: Set your primary base currency (e.g. USD $, EUR €, KES, UGX).\n" +
                "2. Navigate to Dashboard -> Accounts tab: Review or customize Cash, Bank, Mobile Money, and Savings accounts.\n" +
                "3. Navigate to Budget -> Income Evaluator: Select an allocation framework (e.g. 50% Needs, 30% Wants, 20% Savings).\n" +
                "4. Tap the '+' Floating Action Button (FAB) at any time to record your first income or expense.",
            initialExpanded = targetSection == null || targetSection == "onboarding",
            highlighted = targetSection == "onboarding",
            sectionId = "onboarding"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "3",
            title = "Navigation Bar Guide",
            content = "• Dashboard: Overview of total net balance, liquidity cards, unified wealth meter, cash flow chart, and quick actions.\n" +
                "• Records: Comprehensive transactions ledger with date filtering and search.\n" +
                "• Budgets: Three top tabs (Visual Evaluator, Income Evaluator, Budget Limits) for full financial evaluation.\n" +
                "• Milestones: Goal savings targets, linked accounts, progress percentages, and habit streaks.\n" +
                "• Journal: Financial diary, emotional spending logs, reflection tags, and bill reminders.\n" +
                "• AI Advisory: Automated financial audit engine analyzing your leaks and suggesting optimizations.\n" +
                "• Settings: Multi-currency converter, theme options, security, and daily entry reminders.",
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "navigation_guide"
        )
    }
}

private fun LazyListScope.dashboardTopicItems(targetSection: String?) {
    item {
        AssistiveSectionCard(
            title = "Assistive Visual: Dashboard Anatomy & Key Callouts",
            icon = Icons.AutoMirrored.Filled.ViewQuilt
        ) {
            AssistiveDashboardMockup()
        }
    }
    item {
        HelpSectionItem(
            stepNumber = "1",
            title = "Net Liquidity & Multi-Account Cards",
            content = "Displays your total consolidated wealth across all liquid channels:\n" +
                "• Cash on Hand: Physical cash balances.\n" +
                "• Bank Accounts: Checking, payroll, and current accounts.\n" +
                "• Mobile Money: M-Pesa, Airtel Money, or digital wallets.\n" +
                "• Savings & Investments: High-yield savings, emergency reserves.\n" +
                "• Credit & Liabilities: Outstanding credit card or borrowed obligations.",
            initialExpanded = targetSection == null || targetSection == "net_balance",
            highlighted = targetSection == "net_balance",
            sectionId = "net_balance"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "2",
            title = "Unified Wealth Meter & Financial Health Score",
            content = "The gauge in the middle evaluates your monthly health score from 0 to 100 based on:\n" +
                "• Savings Ratio: Total savings relative to total income.\n" +
                "• Budget Discipline: Adherence to budget limits without exceeding warning thresholds.\n" +
                "• Cash Flow Trend: Positive net cash flow increases the index to 'Optimal' or 'Mastery'.",
            initialExpanded = targetSection == null || targetSection == "wealth_meter",
            highlighted = targetSection == "wealth_meter",
            sectionId = "wealth_meter"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "3",
            title = "Quick Actions & Customizable Widgets",
            content = "• Add Entry (+): Opens the comprehensive classified entry dialog to record income, expense, or transfer.\n" +
                "• Fast Evaluation: Quickly navigates to the Visual Evaluator.\n" +
                "• Tune Icon (Top Right): Customize which cards appear on your dashboard (show/hide cloud sync status, wealth meter, visual distribution bar, or quick actions).",
            initialExpanded = targetSection == null || targetSection == "customize_dashboard",
            highlighted = targetSection == "customize_dashboard",
            sectionId = "customize_dashboard"
        )
    }
}

private fun LazyListScope.budgetTopicItems(targetSection: String?) {
    item {
        AssistiveSectionCard(
            title = "Assistive Visual: The Three Budget Tabs",
            icon = Icons.AutoMirrored.Filled.CompareArrows
        ) {
            AssistiveBudgetTabsComparison()
        }
    }
    item {
        HelpSectionItem(
            stepNumber = "1",
            title = "Tab 1: Visual Evaluator (Default Screen)",
            content = "When you tap the Budget tab, it defaults to the Visual Evaluator.\n" +
                "• Visual Financial Distribution Bar: Real-time proportion bar illustrating where money flowed (Housing, Food, Transport, Savings, Leisure).\n" +
                "• Key Metrics: Total spent, remaining surplus, average daily burn rate, and projected end-of-month balance.\n" +
                "• Interactive Breakdown: Tap on any category to view individual transaction contributions.",
            initialExpanded = targetSection == null || targetSection == "visual_evaluator",
            highlighted = targetSection == "visual_evaluator",
            sectionId = "visual_evaluator"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "2",
            title = "Tab 2: Income Evaluator",
            content = "The core engine for strategic wealth planning. Swipe right or tap the top tab:\n" +
                "• Base Revenue: Evaluates your revenue dynamically from recorded income entries, or lets you choose manual presets ($1,000, $2,000, $5,000, $10,000, etc.).\n" +
                "• Allocation Frameworks: Pick proven strategies:\n" +
                "   - 50/30/20 Rule: 50% Needs, 30% Wants, 20% Savings.\n" +
                "   - 70/20/10 Rule: 70% Living, 20% Savings/Investments, 10% Debt/Giving.\n" +
                "   - 80/20 Rule: 80% Living, 20% Savings.\n" +
                "   - Custom Pillar Rules: Build your own bespoke financial allocation pillars.\n" +
                "• Sync to Budget Groups: Automatically push strategic pillar amounts directly into your category budget limits.",
            initialExpanded = targetSection == null || targetSection == "income_evaluator",
            highlighted = targetSection == "income_evaluator",
            sectionId = "income_evaluator"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "3",
            title = "Tab 3: Budget Limits",
            content = "Set hard and soft spending ceilings on each expense category:\n" +
                "• Safe Zone (Green <80%): You are well within your planned expenditure.\n" +
                "• Warning Zone (Amber 80%–100%): You are approaching the limit; cautionary alerts appear.\n" +
                "• Exceeded Zone (Red >100%): Budget breached; dynamic notifications prompt corrective action.",
            initialExpanded = targetSection == null || targetSection == "budget_limits",
            highlighted = targetSection == "budget_limits",
            sectionId = "budget_limits"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "4",
            title = "How to Evaluate Your Finances in 4 Steps",
            content = "1. Open Visual Evaluator: Inspect the Distribution Bar to see which categories consume the largest share.\n" +
                "2. Switch to Income Evaluator: Align your income with a recognized framework (e.g. 50/30/20) and check if your actual spending fits inside the Needs/Wants buckets.\n" +
                "3. Check Budget Limits: Note any amber or red categories, and adjust habits before month end.\n" +
                "4. Review AI Advisory: View algorithmically detected anomalies and leakages.",
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "evaluate_4_steps"
        )
    }
}

private fun LazyListScope.milestonesTopicItems(targetSection: String?) {
    item {
        AssistiveSectionCard(
            title = "Assistive Visual: Milestone Goal & Habit Tracker",
            icon = Icons.Default.Flag
        ) {
            AssistiveMilestoneGraphic()
        }
    }
    item {
        HelpSectionItem(
            stepNumber = "1",
            title = "Financial Goals & Target Tracking",
            content = "Set measurable financial goals:\n" +
                "• Short Term: Emergency Fund ($1,000), Vacation, Laptop.\n" +
                "• Medium Term: Car Down Payment, Wedding, Debt Snowball payoff.\n" +
                "• Long Term: House Mortgage Down Payment, Retirement corpus.\n" +
                "Each goal tracks target amount, current saved amount, target date, and computes daily saving requirements.",
            initialExpanded = targetSection == null || targetSection == "goal_tracker",
            highlighted = targetSection == "goal_tracker",
            sectionId = "goal_tracker"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "2",
            title = "Financial Habit Disciplines",
            content = "Wealth is built through daily consistency:\n" +
                "• Track micro-habits like 'Log every expense daily', 'No impulse takeout today', 'Transfer $10 to savings'.\n" +
                "• Maintain streaks to cultivate financial mindfulness.",
            initialExpanded = targetSection == null || targetSection == "habits",
            highlighted = targetSection == "habits",
            sectionId = "habits"
        )
    }
}

private fun LazyListScope.journalTopicItems(targetSection: String?) {
    item {
        AssistiveSectionCard(
            title = "Assistive Visual: Financial Journal & Reminders",
            icon = Icons.Default.Book
        ) {
            AssistiveJournalGraphic()
        }
    }
    item {
        HelpSectionItem(
            stepNumber = "1",
            title = "Mindful Financial Diary",
            content = "Log the emotional context behind your financial moves:\n" +
                "• Emotional Triggers: Identify stress spending, celebration purchases, or peer-pressure expenses.\n" +
                "• Tags & Wins: Tag entries with #SmartChoice, #ImpulseResisted, #LessonLearned.\n" +
                "• Reflection Notes: Write weekly or monthly takeaways on what worked well.",
            initialExpanded = targetSection == null || targetSection == "reflections",
            highlighted = targetSection == "reflections",
            sectionId = "reflections"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "2",
            title = "Bill & Due-Date Reminders",
            content = "Prevent late fees and preserve credit scores:\n" +
                "• Add reminders for rent, utilities, credit card statements, and loan installments.\n" +
                "• Visual badges show 'Due Soon' and 'Overdue' statuses.",
            initialExpanded = targetSection == null || targetSection == "reminders",
            highlighted = targetSection == "reminders",
            sectionId = "reminders"
        )
    }
}

private fun LazyListScope.aiAdvisoryTopicItems(targetSection: String?) {
    item {
        AssistiveSectionCard(
            title = "Assistive Visual: AI Audit Engine",
            icon = Icons.Default.AutoAwesome
        ) {
            AssistiveAiAdvisoryGraphic()
        }
    }
    item {
        HelpSectionItem(
            stepNumber = "1",
            title = "Interactive AI Chat, Diet Deep Review & Daily Routine",
            content = "GFinance's AI Financial Advisor calculates every figure directly from your on-device ledger and explains it clearly in English or Swahili:\n" +
                "• Grounded Financial Answers: Totals, comparisons, budgets, and recurring bills match Records 100% with tap-to-open evidence chips.\n" +
                "• Deep Food & Diet Review: Categorizes food entries (including Group Recording items) into 7 buckets with 1-tap Remove & Recalculate.\n" +
                "• Chat Entry Logging & Daily Routine: Type or speak (Voice Mic) multi-item purchases for Save/Edit/Cancel approval cards.\n" +
                "• Privacy First: Requires explicit cloud consent, supports per-account/category exclusions, and redacts PINs, phone numbers, and raw SMS.",
            initialExpanded = targetSection == null || targetSection == "ai_insights",
            highlighted = targetSection == "ai_insights",
            sectionId = "ai_insights"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "2",
            title = "Actionable Recommendations",
            content = "Each advisory card provides:\n" +
                "• Severity Level: Optimization (Green), Caution (Amber), Alert (Red).\n" +
                "• Estimated Savings: Quantified monthly impact.\n" +
                "• Action Buttons: Direct links to adjust budget caps or transfer funds.",
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "ai_recommendations"
        )
    }
}

private fun LazyListScope.settingsTopicItems(targetSection: String?) {
    item {
        AssistiveSectionCard(
            title = "Assistive Visual: Cloud Sync & Data Security",
            icon = Icons.Default.CloudSync
        ) {
            AssistiveSettingsGraphic()
        }
    }
    item {
        HelpSectionItem(
            stepNumber = "1",
            title = "App Mode & Personalization",
            content = "Tailor your user experience:\n" +
                "• Learner Mode: Includes comprehensive financial definitions, tips, and step guides.\n" +
                "• Pro Mode: Compact, high-density professional dashboard for fast bookkeeping.",
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "app_mode"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "2",
            title = "Multi-Currency & Conversion",
            content = "• Change base display currency ($ USD, € EUR, £ GBP, KES, UGX, INR, CAD, etc.).\n" +
                "• Manage custom exchange rates for foreign currency spending.",
            initialExpanded = targetSection == null || targetSection == "currency_setup",
            highlighted = targetSection == "currency_setup",
            sectionId = "currency_setup"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "3",
            title = "Daily Entry Reminders",
            content = "• Configure scheduled alerts to never forget to record daily transactions.\n" +
                "• Smart quiet mode automatically pauses reminders once entries have been made.",
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "daily_reminders"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "4",
            title = "Language Settings & Option 2: Swahili (Kiswahili)",
            content = "Tailor the app language to your preference:\n" +
                "• Option 1: English (Default system language).\n" +
                "• Option 2: Swahili (Kiswahili) - fully localized for East Africa.\n" +
                "• Followed by French, Spanish, Arabic, German, Portuguese, Hindi, and Chinese.\n" +
                "• Includes a comprehensive financial glossary translating key terms like Mapato, Matumizi, Bajeti, Malengo & Shajara.",
            initialExpanded = targetSection == null || targetSection == "language_settings",
            highlighted = targetSection == "language_settings",
            sectionId = "language_settings"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "5",
            title = "Intelligent Import Wizard & Cloud Backup",
            content = "Located under Settings → Data Management → Cloud Backup & Restore:\n" +
                "• Encrypted Local & Google Drive Backups: Zero-knowledge AES-GCM snapshots with automatic lost-device recovery.\n" +
                "• 8-Stage Intelligent Import: Import .mmbak, Excel (.xlsx/.xls), CSV, and JSON files with interactive Account/Category mapping, duplicate filtering, and 1-tap batch rollback.",
            initialExpanded = targetSection == "intelligent_import",
            highlighted = targetSection == "intelligent_import",
            sectionId = "intelligent_import"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "6",
            title = "Selective Data Reset & Fresh Start",
            content = "Located under Settings → Data Management → Reset & Fresh Start:\n" +
                "• Choose individual departments (Transactions, Accounts, Budgets, Goals, Habits, Planner, Import History, AI History) or RESET ALL.\n" +
                "• Automatically checks cross-department dependencies, creates a recovery checkpoint, preserves GFinance's 5 default accounts & built-in categories, and keeps local/cloud backup files protected unless explicitly selected.",
            initialExpanded = targetSection == "reset_fresh_start",
            highlighted = targetSection == "reset_fresh_start",
            sectionId = "reset_fresh_start"
        )
    }
    item {
        HelpSectionItem(
            stepNumber = "7",
            title = "Security, App Lock & SMS Auto-Detection",
            content = "• Security & Privacy: Enable PBKDF2-protected PIN + Biometric App Lock, configure auto-lock timeout, and manage AI Privacy consent.\n" +
                "• SMS Auto-Detection: Automatically reads M-Pesa, Tigo Pesa, Airtel Money, CRDB, and NMB alerts with tiered fee splitting and duplicate protection.",
            initialExpanded = targetSection == "security_app_lock" || targetSection == "sms_sensor",
            highlighted = targetSection == "security_app_lock" || targetSection == "sms_sensor",
            sectionId = "security_app_lock"
        )
    }
}

private fun LazyListScope.howToTopicItems(targetSection: String?) {
    item {
        AssistiveSectionCard(
            title = "Assistive Visual: Step-by-Step Entry Flow",
            icon = Icons.AutoMirrored.Filled.PlaylistAddCheck
        ) {
            AssistiveHowToEntryFlowDiagram()
        }
    }
    // Index 2: Action 1 - enter_entry
    item {
        ExpandableHowToCard(
            title = "HOW TO ENTER A NEW ENTRY (EXPENSE OR INCOME)",
            titleColor = MaterialTheme.colorScheme.primary,
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            badgeContent = {
                Surface(
                    shape = CircleShape,
                    color = ForestGreenPrimary,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = PureWhite, modifier = Modifier.size(20.dp))
                    }
                }
            },
            initialExpanded = targetSection == null || targetSection == "enter_entry",
            highlighted = targetSection == "enter_entry",
            sectionId = "enter_entry"
        ) {
            Text(
                text = "Follow these precise steps whenever you spend or receive money:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            HowToStepRow(step = "Step 1", title = "Tap the '+' FAB Button", description = "Locate the emerald circular '+' button at the bottom-right corner of the screen, or tap 'Quick Add' on the Dashboard.")
            HowToStepRow(step = "Step 2", title = "Select Entry Type", description = "Toggle between 'Expense' (Red), 'Income' (Blue), or 'Transfer' (Navy) at the top of the dialog.")
            HowToStepRow(step = "Step 3", title = "Enter Amount & Title", description = "Use the built-in clean financial keypad to punch in the exact amount (e.g. 45.00). Type a brief title (e.g. 'Grocery Shopping' or 'Freelance Payment').")
            HowToStepRow(step = "Step 4", title = "Choose Category & Account", description = "Pick an appropriate category (e.g. Food & Dining, Utilities, Housing, Salary). Select the account debited or credited (Cash, Bank, Mobile Money).")
            HowToStepRow(step = "Step 5", title = "Optional Notes, Date & Tags", description = "Add optional notes, assign to a subcategory, or choose a custom transaction date if logging a past receipt.")
            HowToStepRow(step = "Step 6", title = "Tap 'Save Entry'", description = "Hit the emerald 'Save Entry' button. The app immediately updates your Net Balance, Visual Evaluator, Budget Limits, and Cash Flow trends!")
        }
    }
    // Index 3: Action 2 - evaluate_finances
    item {
        val financeColors = LocalFinanceColors.current
        ExpandableHowToCard(
            title = "HOW TO EVALUATE YOUR FINANCES",
            titleColor = financeColors.warning,
            borderColor = financeColors.warning.copy(alpha = 0.35f),
            badgeContent = {
                Surface(
                    shape = CircleShape,
                    color = GracedGold,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.QueryStats, contentDescription = null, tint = GracedGold.contrastingInk(), modifier = Modifier.size(20.dp))
                    }
                }
            },
            initialExpanded = targetSection == null || targetSection == "evaluate_finances",
            highlighted = targetSection == "evaluate_finances",
            sectionId = "evaluate_finances"
        ) {
            HowToStepRow(step = "Step 1", title = "Open the Budget Tab", description = "Tap 'Budgets' on the bottom navigation bar. It opens straight into the Visual Evaluator by default.")
            HowToStepRow(step = "Step 2", title = "Inspect Visual Distribution Bar", description = "Look at the colorful distribution bar: are essential Needs taking more than 50%? Are Wants expanding excessively?")
            HowToStepRow(step = "Step 3", title = "Swipe Left to Income Evaluator", description = "Review your revenue allocation. Compare actual monthly spending against the 50/30/20 or 70/20/10 strategic targets. Use manual presets if your income fluctuates.")
            HowToStepRow(step = "Step 4", title = "Swipe to Budget Limits", description = "Check if any category progress bar turned Amber (warning) or Red (exceeded). Rebalance your discretionary budget accordingly.")
            HowToStepRow(step = "Step 5", title = "Consult AI Advisory", description = "Open AI Advisory to see algorithmic recommendations for reducing overhead and increasing monthly savings.")
        }
    }
    // Index 4: Action 3 - Budget limits
    item {
        ExpandableHowToCard(
            title = "HOW TO SET AND EDIT BUDGET LIMITS",
            titleColor = MaterialTheme.colorScheme.secondary,
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "set_budget_limits"
        ) {
            HowToStepRow(step = "1", title = "Go to Budget -> Budget Limits", description = "Swipe to the 3rd tab 'Budget Limits'.")
            HowToStepRow(step = "2", title = "Tap 'Set Category Limit'", description = "Choose the category (e.g. Dining Out) and enter your monthly ceiling.")
            HowToStepRow(step = "3", title = "Monitor Progress", description = "The bar will stay green until 80%, turns amber at 80%-100%, and warns with red if exceeded.")
        }
    }
    // Index 5: Action 4 - Create Milestone
    item {
        ExpandableHowToCard(
            title = "HOW TO CREATE A MILESTONE GOAL",
            titleColor = MaterialTheme.colorScheme.primary,
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "create_milestone"
        ) {
            HowToStepRow(step = "1", title = "Navigate to Milestones", description = "Select Milestones from the bottom navigation bar.")
            HowToStepRow(step = "2", title = "Tap 'Add Milestone'", description = "Set title, target amount (e.g. $5,000 for Emergency Fund), deadline date, and category icon.")
            HowToStepRow(step = "3", title = "Fund the Goal", description = "Tap 'Deposit' on the goal card to allocate savings directly from your accounts.")
        }
    }
    // Index 6: Daily Reminders
    item {
        ExpandableHowToCard(
            title = "HOW TO SET DAILY ENTRY REMINDERS",
            titleColor = MaterialTheme.colorScheme.onSurface,
            initialExpanded = targetSection == null,
            highlighted = false,
            sectionId = "set_daily_reminders"
        ) {
            HowToStepRow(step = "1", title = "Go to Settings", description = "Tap Settings on the bottom navigation bar.")
            HowToStepRow(step = "2", title = "Select Daily Entry Reminders", description = "Turn on reminders and choose your desired evening or morning notification time.")
            HowToStepRow(step = "3", title = "Choose Frequency & Preferences", description = "Select daily, weekdays, or smart quiet mode when entries are already logged.")
        }
    }
    // Index 7: Action 5 - change_language
    item {
        ExpandableHowToCard(
            title = "HOW TO CHANGE LANGUAGE (OPTION 2: SWAHILI)",
            titleColor = MaterialTheme.colorScheme.onSurface,
            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            badgeContent = {
                Surface(
                    shape = CircleShape,
                    color = ForestGreenPrimary,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("5", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            },
            initialExpanded = targetSection == null || targetSection == "change_language",
            highlighted = targetSection == "change_language",
            sectionId = "change_language"
        ) {
            HowToStepRow(step = "1", title = "Open Settings", description = "Tap 'Settings' on the bottom navigation bar.")
            HowToStepRow(step = "2", title = "Select Language Settings", description = "Tap 'Language Settings' (Option 2: Swahili & other languages).")
            HowToStepRow(step = "3", title = "Choose Swahili (Option 2)", description = "Tap on 'Swahili (Kiswahili)' or any other desired language. It activates instantly with toast feedback.")
            HowToStepRow(step = "4", title = "Explore Financial Terms", description = "View the 'Financial Terms & Glossary' tab to see translations for Mapato, Matumizi, Bajeti and Shajara.")
        }
    }
}

@Composable
fun HowToStepRow(
    step: String,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.widthIn(min = 52.dp)
        ) {
            Text(
                text = step,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
        }
    }
}
