package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*

/**
 * Localized Help & User Guide topics covering all 8 core GFinance capabilities.
 */
enum class HelpCategory(
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int,
    @param:StringRes val bodyRes: Int,
    val icon: ImageVector,
    val accentColor: Color,
    val tag: String,
    val isActionGuide: Boolean = false
) {
    GET_STARTED(
        titleRes = R.string.help_topic_start_title,
        subtitleRes = R.string.help_topic_start_sub,
        bodyRes = R.string.help_topic_start_body,
        icon = Icons.Default.RocketLaunch,
        accentColor = ForestGreenPrimary,
        tag = "get_started"
    ),
    HOW_TO_ENTRY(
        titleRes = R.string.help_topic_entry_title,
        subtitleRes = R.string.help_topic_entry_sub,
        bodyRes = R.string.help_topic_entry_body,
        icon = Icons.Default.AddCircle,
        accentColor = CrimsonExpense,
        tag = "entry",
        isActionGuide = true
    ),
    RECORDS(
        titleRes = R.string.help_topic_records_title,
        subtitleRes = R.string.help_topic_records_sub,
        bodyRes = R.string.help_topic_records_body,
        icon = Icons.AutoMirrored.Filled.ReceiptLong,
        accentColor = NavyAccent,
        tag = "records"
    ),
    BUDGETS(
        titleRes = R.string.help_topic_budgets_title,
        subtitleRes = R.string.help_topic_budgets_sub,
        bodyRes = R.string.help_topic_budgets_body,
        icon = Icons.Default.PieChart,
        accentColor = GracedGold,
        tag = "budgets"
    ),
    GOALS(
        titleRes = R.string.help_topic_goals_title,
        subtitleRes = R.string.help_topic_goals_sub,
        bodyRes = R.string.help_topic_goals_body,
        icon = Icons.Default.Flag,
        accentColor = MintAccent,
        tag = "goals"
    ),
    PLANNER(
        titleRes = R.string.help_topic_planner_title,
        subtitleRes = R.string.help_topic_planner_sub,
        bodyRes = R.string.help_topic_planner_body,
        icon = Icons.AutoMirrored.Filled.EventNote,
        accentColor = WarningAmber,
        tag = "planner"
    ),
    SMS_AUTO(
        titleRes = R.string.help_topic_sms_title,
        subtitleRes = R.string.help_topic_sms_sub,
        bodyRes = R.string.help_topic_sms_body,
        icon = Icons.Default.Sms,
        accentColor = ForestGreenLight,
        tag = "sms"
    ),
    BACKUP_SECURITY(
        titleRes = R.string.help_topic_backup_title,
        subtitleRes = R.string.help_topic_backup_sub,
        bodyRes = R.string.help_topic_backup_body,
        icon = Icons.Default.Security,
        accentColor = SlateGrey700,
        tag = "backup"
    )
}

private data class ResolvedHelpTopic(
    val category: HelpCategory,
    val title: String,
    val subtitle: String,
    val body: String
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
    var searchQuery by remember { mutableStateOf("") }
    var activeHighlightQuery by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current

    BackHandler {
        if (selectedCategory != null) {
            selectedCategory = null
            activeHighlightQuery = ""
        } else {
            onBack()
        }
    }

    // Resolve all 8 topics in the active language so search & suggestions match title, subtitle, and body
    val resolvedTopics = HelpCategory.entries.map { category ->
        ResolvedHelpTopic(
            category = category,
            title = stringResource(category.titleRes),
            subtitle = stringResource(category.subtitleRes),
            body = stringResource(category.bodyRes)
        )
    }

    val normalizedQuery = searchQuery.trim().lowercase()
    val matchedTopics = remember(resolvedTopics, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            resolvedTopics
        } else {
            resolvedTopics.filter { topic ->
                topic.title.lowercase().contains(normalizedQuery) ||
                    topic.subtitle.lowercase().contains(normalizedQuery) ||
                    topic.body.lowercase().contains(normalizedQuery)
            }
        }
    }

    val liveSuggestions = remember(matchedTopics, normalizedQuery) {
        if (normalizedQuery.length >= 2) matchedTopics.take(6) else emptyList()
    }

    val selectedTopic = remember(resolvedTopics, selectedCategory) {
        selectedCategory?.let { cat -> resolvedTopics.firstOrNull { it.category == cat } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = selectedTopic?.title ?: stringResource(R.string.help_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedTopic?.subtitle ?: stringResource(R.string.help_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (selectedCategory != null) {
                                selectedCategory = null
                                activeHighlightQuery = ""
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("help_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    if (selectedCategory != null) {
                        IconButton(
                            onClick = {
                                selectedCategory = null
                                activeHighlightQuery = ""
                            },
                            modifier = Modifier.testTag("help_all_topics_action")
                        ) {
                            Icon(
                                imageVector = Icons.Default.GridView,
                                contentDescription = stringResource(R.string.help_all_topics),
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
        modifier = modifier
            .fillMaxSize()
            .testTag("help_guide_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Search Bar, Replay Tour Card & Topic Filter Pills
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
                                text = stringResource(R.string.help_search_hint),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = stringResource(R.string.action_search),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        searchQuery = ""
                                        activeHighlightQuery = ""
                                        focusManager.clearFocus()
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.action_clear_search),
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
                            if (liveSuggestions.isNotEmpty()) {
                                activeHighlightQuery = searchQuery.trim()
                                selectedCategory = liveSuggestions.first().category
                                searchQuery = ""
                            }
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("help_search_input")
                    )

                    // Replay First-Time Tour Card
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
                                            text = stringResource(R.string.help_replay_tour_title),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = stringResource(R.string.help_replay_tour_sub),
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

                    // Live Search Suggestions
                    AnimatedVisibility(
                        visible = liveSuggestions.isNotEmpty(),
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
                                        text = stringResource(R.string.help_suggestions_header),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                liveSuggestions.forEach { topic ->
                                    val readableAccent = if (financeColors.isDark) {
                                        topic.category.accentColor.ensureDarkSurfaceReadable()
                                    } else {
                                        topic.category.accentColor
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                activeHighlightQuery = searchQuery.trim()
                                                selectedCategory = topic.category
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
                                            Icon(
                                                imageVector = topic.category.icon,
                                                contentDescription = null,
                                                tint = readableAccent,
                                                modifier = Modifier
                                                    .padding(4.dp)
                                                    .size(14.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = topic.title,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = topic.subtitle,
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

                    // Topic Filter Pills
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
                                    activeHighlightQuery = ""
                                    searchQuery = ""
                                },
                                label = { Text(stringResource(R.string.help_all_topics), fontSize = 12.sp) },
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

                        items(resolvedTopics, key = { it.category.name }) { topic ->
                            val isSelected = selectedCategory == topic.category
                            val chipInk = topic.category.accentColor.contrastingInk()
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedCategory = topic.category
                                    activeHighlightQuery = ""
                                    searchQuery = ""
                                },
                                label = { Text(topic.title, fontSize = 12.sp) },
                                leadingIcon = {
                                    Icon(topic.category.icon, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = topic.category.accentColor,
                                    selectedLabelColor = chipInk,
                                    selectedLeadingIconColor = chipInk
                                )
                            )
                        }
                    }
                }
            }

            // Directory <-> Topic Detail transition
            AnimatedContent(
                targetState = selectedTopic,
                transitionSpec = {
                    if (animationsEnabled) {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    } else {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    }
                },
                label = "helpDirectoryDetailTransition",
                modifier = Modifier.fillMaxSize()
            ) { currentTopic ->
                if (currentTopic == null) {
                    HelpTopicsDirectory(
                        topics = matchedTopics,
                        isFiltering = normalizedQuery.isNotEmpty(),
                        onSelectCategory = { cat ->
                            activeHighlightQuery = searchQuery.trim()
                            selectedCategory = cat
                        }
                    )
                } else {
                    HelpTopicDetailView(
                        topic = currentTopic,
                        allTopics = resolvedTopics,
                        highlightQuery = activeHighlightQuery,
                        onSelectAnotherCategory = { cat ->
                            selectedCategory = cat
                            activeHighlightQuery = ""
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpTopicsDirectory(
    topics: List<ResolvedHelpTopic>,
    isFiltering: Boolean,
    onSelectCategory: (HelpCategory) -> Unit
) {
    val financeColors = LocalFinanceColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("help_topics_directory"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!isFiltering) {
            item(key = "hero_banner") {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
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
                                    text = stringResource(R.string.help_master_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PureWhite
                                )
                                Text(
                                    text = stringResource(R.string.help_master_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateGrey300
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.help_topics_available, HelpCategory.entries.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MintAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = PureWhite.copy(alpha = 0.1f)
                            ) {
                                Text(
                                    text = stringResource(R.string.help_tap_topic),
                                    fontSize = 11.sp,
                                    color = PureWhite,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        items(topics, key = { it.category.name }) { topic ->
            TopicDirectoryCard(
                topic = topic,
                showMatchedBadge = isFiltering,
                onClick = { onSelectCategory(topic.category) }
            )
        }

        item(key = "footer") {
            GracedFooter()
        }
    }
}

@Composable
private fun TopicDirectoryCard(
    topic: ResolvedHelpTopic,
    showMatchedBadge: Boolean,
    onClick: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val readableAccent = if (financeColors.isDark) {
        topic.category.accentColor.ensureDarkSurfaceReadable()
    } else {
        topic.category.accentColor
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("help_card_${topic.category.tag}")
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
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = topic.category.icon,
                        contentDescription = null,
                        tint = readableAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = topic.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (showMatchedBadge) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.help_matched_badge),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else if (topic.category.isActionGuide) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = financeColors.expenseContainer
                        ) {
                            Text(
                                text = stringResource(R.string.help_action_guide),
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
                    text = topic.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun HelpTopicDetailView(
    topic: ResolvedHelpTopic,
    allTopics: List<ResolvedHelpTopic>,
    highlightQuery: String,
    onSelectAnotherCategory: (HelpCategory) -> Unit
) {
    val headerInk = topic.category.accentColor.contrastingInk()
    val financeColors = LocalFinanceColors.current
    val readableAccent = if (financeColors.isDark) {
        topic.category.accentColor.ensureDarkSurfaceReadable()
    } else {
        topic.category.accentColor
    }
    val listState = rememberLazyListState()

    LaunchedEffect(topic.category) {
        listState.scrollToItem(0)
    }

    val bodyLines = remember(topic.body) {
        topic.body
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
    val queryLower = highlightQuery.trim().lowercase()

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("help_detail_${topic.category.tag}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Topic Header Card
        item(key = "topic_header") {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = topic.category.accentColor),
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
                                imageVector = topic.category.icon,
                                contentDescription = null,
                                tint = headerInk,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = topic.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = headerInk
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = topic.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = headerInk.copy(alpha = 0.9f),
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }

        // Guide Steps / Points
        items(bodyLines.indices.toList(), key = { idx -> "line_$idx" }) { idx ->
            val rawLine = bodyLines[idx]
            val isMatched = queryLower.isNotEmpty() && rawLine.lowercase().contains(queryLower)
            val cleanedLine = rawLine
                .removePrefix("•")
                .trim()
                .replace(Regex("^\\d+\\.\\s*"), "")
                .trim()
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isMatched) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ),
                border = BorderStroke(
                    width = if (isMatched) 1.5.dp else 1.dp,
                    color = if (isMatched) MaterialTheme.colorScheme.primary else financeColors.cardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("help_section_${topic.category.tag}_$idx")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = readableAccent.copy(alpha = 0.16f),
                        modifier = Modifier.size(26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${idx + 1}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = readableAccent
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isMatched) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = stringResource(R.string.help_matched_badge),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = cleanedLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 20.sp
                        )
                    }
                }
            }
        }

        // Explore Other Topics
        item(key = "explore_other") {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.help_explore_other),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val otherTopics = allTopics.filter { it.category != topic.category }.take(3)
                    otherTopics.forEach { other ->
                        OutlinedButton(
                            onClick = { onSelectAnotherCategory(other.category) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = other.category.icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = other.title,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }

        item(key = "footer") {
            GracedFooter()
        }
    }
}
