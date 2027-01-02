package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.AppLanguage
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.domain.advisory.*
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.screens.advisory.*
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdvisoryFeedbackScreen(
    viewModel: FinanceViewModel,
    isActive: Boolean = true,
    onBack: () -> Unit = {},
    onNavigateToTarget: (AdvisoryAppTarget) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = isActive) {
        onBack()
    }

    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    val transactions by viewModel.transactions.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val budgets by viewModel.budgets.collectAsState()
    val goals by viewModel.goals.collectAsState()
    val nextExpenses by viewModel.nextExpenses.collectAsState()
    val customCategories by viewModel.customCategories.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()

    val settings by viewModel.advisorySettings.collectAsState()
    val selectedPeriod by viewModel.advisorySelectedPeriod.collectAsState()
    val conversations by viewModel.advisoryConversations.collectAsState()
    val activeConvId by viewModel.activeAdvisoryConversationId.collectAsState()
    val isGenerating by viewModel.isAdvisoryGenerating.collectAsState()
    val activeRoutine by viewModel.activeRoutineSession.collectAsState()

    val aiReport by viewModel.aiReport.collectAsState()
    val isGeneratingReport by viewModel.isGeneratingReport.collectAsState()
    val feedbackList by viewModel.feedbackList.collectAsState()

    var selectedTopTab by remember { mutableIntStateOf(0) } // 0 = AI Chat, 1 = Overview & Feedback
    var inputText by remember { mutableStateOf("") }
    var showConsentDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showPrivacySettingsDialog by remember { mutableStateOf(false) }

    // Evidence drill-down modal state
    var evidenceDialogState by remember { mutableStateOf<Triple<String, String, List<Long>>?>(null) }
    // Inline draft entry editor state
    var draftToEdit by remember { mutableStateOf<Pair<String, ChatDraftEntry>?>(null) }

    val activeConversation = remember(conversations, activeConvId) {
        conversations.firstOrNull { it.id == activeConvId } ?: conversations.firstOrNull()
    }
    val messages = activeConversation?.messages.orEmpty()
    val isSwahili = currentLanguage == AppLanguage.SWAHILI

    // Offload heavy O(N) analytics to Dispatchers.Default so Main thread stays 60fps smooth
    val snapshot by produceState(
        initialValue = PeriodSnapshot(
            period = selectedPeriod,
            startMillis = 0L,
            endMillis = 0L,
            totalIncome = 0.0,
            totalExpenses = 0.0,
            totalFees = 0.0,
            netBalance = 0.0,
            entryCount = 0,
            currency = baseCurrency
        ),
        key1 = transactions,
        key2 = settings,
        key3 = selectedPeriod to baseCurrency
    ) {
        value = withContext(Dispatchers.Default) {
            AdvisoryDataTools.computePeriodSnapshot(transactions, settings, selectedPeriod, baseCurrency)
        }
    }

    val dataQuality by produceState(
        initialValue = DataQualityReport(
            scorePercent = 100,
            totalEntries = 0,
            clearEntries = 0,
            vagueEntries = 0,
            vagueEntryIds = emptyList()
        ),
        key1 = transactions,
        key2 = settings
    ) {
        value = withContext(Dispatchers.Default) {
            AdvisoryDataTools.computeDataQualityScore(transactions, settings)
        }
    }

    val proactiveAlerts by produceState(
        initialValue = emptyList<AdvisoryAlertItem>(),
        key1 = transactions to budgets,
        key2 = nextExpenses to accounts,
        key3 = settings to baseCurrency
    ) {
        value = withContext(Dispatchers.Default) {
            AdvisoryDataTools.computeProactiveAlerts(transactions, budgets, nextExpenses, accounts, settings, baseCurrency)
        }
    }

    val suggestedChips by produceState(
        initialValue = emptyList<String>(),
        key1 = transactions to goals,
        key2 = settings to isSwahili
    ) {
        value = withContext(Dispatchers.Default) {
            AdvisoryDataTools.buildSuggestedQuestionChips(transactions, goals, settings, isSwahili)
        }
    }

    val allCategoryNames = remember(customCategories, transactions) {
        (CategoryRegistry.expenseCategories.keys +
            CategoryRegistry.incomeCategories.keys +
            customCategories.map { it.name } +
            transactions.map { it.category })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    // Voice Input Launcher (Section 5: English & Swahili voice input)
    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                inputText = if (inputText.isBlank()) spoken else "$inputText $spoken"
            }
        }
    }

    val chatListState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && selectedTopTab == 0) {
            val targetIdx = (chatListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            chatListState.animateScrollToItem(targetIdx)
        }
    }

    LaunchedEffect(Unit) {
        if (aiReport == null) viewModel.refreshAiReport()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .imePadding()
            .testTag("advisory_analytics_scroll")
    ) {
        // =====================================================================
        // TOP HEADER: SNAPSHOT + PERIOD SWITCHER + QUICK ACTIONS
        // =====================================================================
        Surface(
            color = financeColors.heroCardContainer,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = CircleShape,
                            color = ForestGreenPrimary,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = PureWhite, modifier = Modifier.size(18.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.adv_title),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (settings.hasConsentedToCloudAi && settings.aiEnabled) {
                                    "Gemini AI • ${settings.toneMode.label}"
                                } else {
                                    "${stringResource(R.string.adv_use_on_device)} • ${settings.answerStyle.label}"
                                },
                                fontSize = 10.5.sp,
                                color = MintAccent
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = {
                                selectedTopTab = 0
                                viewModel.startDailyRoutineCheckIn()
                            },
                            modifier = Modifier.size(36.dp).testTag("advisory_routine_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAddCheck, contentDescription = stringResource(R.string.adv_checkin_cd), tint = MintAccent, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = { showHistoryDialog = true },
                            modifier = Modifier.size(36.dp).testTag("advisory_history_button")
                        ) {
                            Icon(Icons.Default.History, contentDescription = stringResource(R.string.adv_history_cd), tint = PureWhite, modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = { showPrivacySettingsDialog = true },
                            modifier = Modifier.size(36.dp).testTag("advisory_settings_button")
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = stringResource(R.string.adv_privacy_cd), tint = PureWhite, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Compact Period Snapshot Strip (Income | Spending | Balance)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SnapshotMiniMetric(
                        label = stringResource(R.string.type_income),
                        value = CurrencyService.format(snapshot.totalIncome, baseCurrency),
                        valueColor = IncomeBlueDarkSurface,
                        modifier = Modifier.weight(1f)
                    )
                    SnapshotMiniMetric(
                        label = stringResource(R.string.type_expenses),
                        value = CurrencyService.format(snapshot.totalExpenses, baseCurrency),
                        valueColor = ExpenseRedDarkSurface,
                        modifier = Modifier.weight(1f)
                    )
                    SnapshotMiniMetric(
                        label = stringResource(R.string.label_balance),
                        value = CurrencyService.format(snapshot.netBalance, baseCurrency),
                        valueColor = if (snapshot.netBalance >= 0) MintAccent else ExpenseRedDarkSurface,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Dedicated Primary Tab Switcher Row (cleanly separated from Period filters)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selectedTopTab == 0) ForestGreenPrimary else DarkNavyCard,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { selectedTopTab = 0 }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(
                                text = stringResource(R.string.adv_tab_chat),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selectedTopTab == 1) ForestGreenPrimary else DarkNavyCard,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { selectedTopTab = 1 }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(
                                text = stringResource(R.string.adv_tab_overview),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Period selector chips (shown ONLY on AI Chat tab where period snapshot drives chat context)
                if (selectedTopTab == 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            AdvisoryPeriod.THIS_WEEK,
                            AdvisoryPeriod.THIS_MONTH,
                            AdvisoryPeriod.LAST_30_DAYS,
                            AdvisoryPeriod.LAST_90_DAYS,
                            AdvisoryPeriod.LAST_MONTH
                        ).forEach { period ->
                            val active = period == selectedPeriod
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (active) MintAccent.copy(alpha = 0.25f) else DarkNavyCard,
                                border = if (active) BorderStroke(1.dp, MintAccent) else null,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { viewModel.setAdvisoryPeriod(period) }
                            ) {
                                Text(
                                    text = if (isSwahili) period.swahiliLabel else period.label,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) MintAccent else SlateGrey300,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (selectedTopTab == 0) {
            // =================================================================
            // TAB 0: INTERACTIVE AI CHAT
            // =================================================================

            // Consent Banner before first Cloud Gemini use
            if (!settings.hasConsentedToCloudAi && settings.aiEnabled) {
                Surface(
                    color = colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.adv_on_device_banner),
                                fontSize = 11.5.sp,
                                color = colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        TextButton(
                            onClick = { showConsentDialog = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text(stringResource(R.string.adv_review_consent_btn), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                        }
                    }
                }
            }

            val dietPrompt = stringResource(R.string.adv_prompt_diet)
            val skipPrompt = stringResource(R.string.action_skip)

            // Middle Chat Feed
            LazyColumn(
                state = chatListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Welcome Card + Data Quality Score + Opt-in Alerts when chat is fresh
                if (messages.isEmpty()) {
                    item(key = "welcome_card") {
                        AdvisoryWelcomeCard(
                            dataQuality = dataQuality,
                            alerts = proactiveAlerts,
                            onRunDeepReview = {
                                viewModel.sendAdvisoryMessage(
                                    dietPrompt,
                                    deepReviewRequested = true
                                )
                            },
                            onStartRoutine = { viewModel.startDailyRoutineCheckIn() },
                            onOpenDataQualityEntries = {
                                evidenceDialogState = Triple(
                                    LanguageService.getLocalizedString(context, R.string.adv_vague_entries_title),
                                    LanguageService.getLocalizedString(context, R.string.adv_vague_entries_sub, dataQuality.vagueEntries, dataQuality.totalEntries),
                                    dataQuality.vagueEntryIds
                                )
                            },
                            onNavigateToTarget = onNavigateToTarget
                        )
                    }
                }

                itemsIndexed(messages, key = { idx, it -> "${idx}_${it.id}" }) { _, msg ->
                    AdvisoryMessageBubble(
                        message = msg,
                        baseCurrency = baseCurrency,
                        onOpenEvidence = { title, subtitle, ids ->
                            evidenceDialogState = Triple(title, subtitle, ids)
                        },
                        onRemoveDeepReviewItem = { txId ->
                            viewModel.removeDeepReviewItemAndRecalculate(msg.id, txId)
                        },
                        onApproveDraftEntry = { draft -> viewModel.approveChatDraftEntry(msg.id, draft) },
                        onEditDraftEntry = { draft -> draftToEdit = msg.id to draft },
                        onCancelDraftEntry = { draftId -> viewModel.cancelChatDraftEntry(msg.id, draftId) },
                        onApproveDraftPlan = { plan -> viewModel.approveChatDraftPlan(msg.id, plan) },
                        onApplyVagueSuggestion = { sugg -> viewModel.applyVagueCategorySuggestion(msg.id, sugg) },
                        onRespondToneUpgrade = { accept, tone -> viewModel.respondToToneUpgrade(msg.id, accept, tone) },
                        onFeatureLinkClick = onNavigateToTarget,
                        onRateMessage = { rating -> viewModel.rateAdvisoryMessage(msg.id, rating) }
                    )
                }
            }

            // =================================================================
            // BOTTOM AREA: QUESTION CHIPS + DEEP REVIEW + INPUT + VOICE + STOP
            // =================================================================
            Surface(
                color = colorScheme.surface,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    // Contextual Routine Bar OR Suggested Question Chips
                    if (activeRoutine != null && !activeRoutine!!.isFinished) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeRoutine!!.currentStep?.typicalAmount?.takeIf { it > 0.0 }?.let { avg ->
                                val rounded = (avg / 500.0).toInt().coerceAtLeast(1) * 500
                                AssistChip(
                                    onClick = { viewModel.sendAdvisoryMessage(rounded.toString()) },
                                    label = { Text(stringResource(R.string.adv_usual_amt, CurrencyService.format(rounded.toDouble(), baseCurrency)), fontSize = 11.sp) }
                                )
                            }
                            AssistChip(
                                onClick = { viewModel.sendAdvisoryMessage(skipPrompt) },
                                label = { Text(stringResource(R.string.action_skip), fontSize = 11.sp) }
                            )
                            AssistChip(
                                onClick = { viewModel.finishRoutineCheckInEarly() },
                                label = { Text(stringResource(R.string.adv_finish_confirm), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Dedicated Deep Review trigger chip (Section 6)
                            AssistChip(
                                onClick = {
                                    viewModel.sendAdvisoryMessage(
                                        dietPrompt,
                                        deepReviewRequested = true
                                    )
                                },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ManageSearch, contentDescription = null, modifier = Modifier.size(15.dp), tint = colorScheme.primary) },
                                label = { Text(stringResource(R.string.adv_deep_review), fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                modifier = Modifier.testTag("advisory_deep_review_button")
                            )
                            suggestedChips.forEach { chip ->
                                SuggestionChip(
                                    onClick = { viewModel.sendAdvisoryMessage(chip) },
                                    label = { Text(chip, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }

                    // Input Row: Text box + Mic + Send/Stop
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            placeholder = {
                                Text(
                                    text = if (activeRoutine != null) {
                                        stringResource(R.string.adv_checkin_input_hint)
                                    } else {
                                        stringResource(R.string.adv_chat_input_hint)
                                    },
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("advisory_chat_input"),
                            textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                        )

                        // Voice Microphone Button (Section 5 & 6)
                        IconButton(
                            onClick = {
                                try {
                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (currentLanguage == AppLanguage.SWAHILI) "sw-TZ" else Locale.getDefault().toLanguageTag())
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, LanguageService.getLocalizedString(context, R.string.adv_voice_prompt))
                                    }
                                    voiceLauncher.launch(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, LanguageService.getLocalizedString(context, R.string.adv_voice_unavailable), Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.size(40.dp).testTag("advisory_voice_button")
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = stringResource(R.string.adv_voice_cd), tint = colorScheme.primary)
                        }

                        if (isGenerating) {
                            FilledIconButton(
                                onClick = { viewModel.stopAdvisoryGeneration() },
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = CrimsonExpense, contentColor = PureWhite),
                                modifier = Modifier.size(42.dp).testTag("advisory_stop_button")
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.adv_stop_cd), modifier = Modifier.size(20.dp))
                            }
                        } else {
                            FilledIconButton(
                                onClick = {
                                    val msg = inputText.trim()
                                    if (msg.isNotBlank()) {
                                        inputText = ""
                                        viewModel.sendAdvisoryMessage(msg)
                                    }
                                },
                                enabled = inputText.isNotBlank() && settings.aiEnabled,
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                                modifier = Modifier.size(42.dp).testTag("advisory_send_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.adv_send_cd), modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
        } else {
            // =================================================================
            // TAB 1: CLASSIC 50/30/20 OVERVIEW, DATA QUALITY & USER FEEDBACK
            // =================================================================
            AdvisoryOverviewAndFeedbackTab(
                viewModel = viewModel,
                aiReport = aiReport,
                isGenerating = isGeneratingReport,
                feedbackList = feedbackList,
                dataQuality = dataQuality,
                alerts = proactiveAlerts,
                currentLanguage = currentLanguage,
                onNavigateToTarget = onNavigateToTarget,
                modifier = Modifier.weight(1f)
            )
        }
    }

    // ---- Modals & Sheets ----
    if (showConsentDialog) {
        AdvisoryConsentDialog(
            onAllowCloud = {
                viewModel.updateAdvisorySettings { it.copy(hasConsentedToCloudAi = true, aiEnabled = true) }
                showConsentDialog = false
            },
            onUseOnDeviceOnly = {
                viewModel.updateAdvisorySettings { it.copy(hasConsentedToCloudAi = false, aiEnabled = true) }
                showConsentDialog = false
            },
            onDismiss = { showConsentDialog = false }
        )
    }

    if (showHistoryDialog) {
        AdvisoryChatHistoryDialog(
            conversations = conversations,
            activeConversationId = activeConvId,
            onSelect = { viewModel.selectAdvisoryConversation(it) },
            onNewChat = { viewModel.startNewAdvisoryChat() },
            onDeleteOne = { viewModel.deleteAdvisoryConversation(it) },
            onDeleteAll = { viewModel.deleteAllAdvisoryChats() },
            onDismiss = { showHistoryDialog = false }
        )
    }

    if (showPrivacySettingsDialog) {
        AdvisoryPrivacySettingsDialog(
            settings = settings,
            accounts = accounts,
            allCategoryNames = allCategoryNames,
            onUpdateSettings = { viewModel.updateAdvisorySettings(it) },
            onDeleteMemory = { viewModel.deleteAdvisorMemory(it) },
            onDeleteAllChats = { viewModel.deleteAllAdvisoryChats() },
            onDismiss = { showPrivacySettingsDialog = false }
        )
    }

    evidenceDialogState?.let { (title, subtitle, ids) ->
        val idSet = ids.toSet()
        val matchedTxs = remember(transactions, ids) { transactions.filter { it.id in idSet }.sortedByDescending { it.dateMillis } }
        AdvisoryEvidenceDialog(
            title = title,
            subtitle = subtitle,
            transactions = matchedTxs,
            accounts = accounts,
            onDismiss = { evidenceDialogState = null }
        )
    }

    draftToEdit?.let { (msgId, draft) ->
        ChatDraftEntryEditDialog(
            draft = draft,
            accounts = accounts,
            onDismiss = { draftToEdit = null },
            onSaveEdit = { updated ->
                viewModel.editChatDraftEntry(msgId, updated)
                draftToEdit = null
            }
        )
    }
}

@Composable
private fun SnapshotMiniMetric(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = DarkNavyCard,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(label, fontSize = 10.sp, color = SlateGrey400)
            Text(
                text = value,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AdvisoryWelcomeCard(
    dataQuality: DataQualityReport,
    alerts: List<AdvisoryAlertItem>,
    onRunDeepReview: () -> Unit,
    onStartRoutine: () -> Unit,
    onOpenDataQualityEntries: () -> Unit,
    onNavigateToTarget: (AdvisoryAppTarget) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(1.dp, financeColors.cardBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.adv_welcome_title),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.adv_welcome_body),
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )

                // Data Quality Score Pill
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { if (dataQuality.vagueEntries > 0) onOpenDataQualityEntries() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.AutoMirrored.Filled.FactCheck, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.adv_data_quality_score, dataQuality.scorePercent),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = if (dataQuality.vagueEntries > 0) {
                                        stringResource(R.string.adv_vague_tap_review, dataQuality.vagueEntries)
                                    } else {
                                        stringResource(R.string.adv_great_descriptions, dataQuality.totalEntries)
                                    },
                                    fontSize = 10.5.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRunDeepReview,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.adv_quick_diet), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onStartRoutine,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAddCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.adv_quick_checkin), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Opt-in Proactive Alerts (when turned on in settings)
        alerts.forEach { alert ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (alert.severity == "HIGH") colorScheme.errorContainer else financeColors.warningContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { alert.actionTarget?.let(onNavigateToTarget) }
            ) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = if (alert.severity == "HIGH") colorScheme.onErrorContainer else financeColors.warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(alert.title, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colorScheme.onSurface)
                        Text(alert.detail, fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdvisoryMessageBubble(
    message: AdvisoryChatMessage,
    baseCurrency: String,
    onOpenEvidence: (title: String, subtitle: String, ids: List<Long>) -> Unit,
    onRemoveDeepReviewItem: (Long) -> Unit,
    onApproveDraftEntry: (ChatDraftEntry) -> Unit,
    onEditDraftEntry: (ChatDraftEntry) -> Unit,
    onCancelDraftEntry: (String) -> Unit,
    onApproveDraftPlan: (ChatDraftPlan) -> Unit,
    onApplyVagueSuggestion: (VagueEntrySuggestion) -> Unit,
    onRespondToneUpgrade: (Boolean, AdvisorToneMode) -> Unit,
    onFeatureLinkClick: (AdvisoryAppTarget) -> Unit,
    onRateMessage: (Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val isUser = message.role == ChatRole.USER

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = if (isUser) ForestGreenPrimary else colorScheme.surface,
            border = if (isUser) null else BorderStroke(1.dp, financeColors.cardBorder),
            modifier = Modifier.widthIn(max = if (isUser) 300.dp else 360.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isUser) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(14.dp))
                            Text(
                                text = when {
                                    message.isDeepReview -> stringResource(R.string.adv_deep_review)
                                    message.poweredByCloudGemini -> "Gemini AI"
                                    else -> stringResource(R.string.adv_title)
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = colorScheme.primary
                            )
                        }
                        if (message.isStreaming) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        }
                    }
                }

                Text(
                    text = message.text.ifBlank { if (message.isStreaming) stringResource(R.string.adv_analyzing) else "" },
                    fontSize = 13.sp,
                    color = if (isUser) PureWhite else colorScheme.onSurface,
                    lineHeight = 19.sp
                )

                // Evidence Chip (Section 1: Evidence with every insight + open matching entries!)
                message.evidence?.let { ev ->
                    val evCountText = pluralStringResource(R.plurals.count_entries, ev.entryCount, ev.entryCount)
                    val evTitle = stringResource(R.string.adv_evidence_val, ev.periodLabel)
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onOpenEvidence(
                                    evTitle,
                                    "$evCountText${if (ev.description.isNotBlank()) " • ${ev.description}" else ""}",
                                    ev.transactionIds
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(14.dp))
                            Text(
                                text = stringResource(R.string.adv_tap_inspect, ev.periodLabel, evCountText),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                // Interactive In-Chat Bar Chart (tapping any slice opens matching entries!)
                if (message.chartSlices.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val maxAmt = message.chartSlices.maxOfOrNull { it.amount }?.coerceAtLeast(1.0) ?: 1.0
                        message.chartSlices.forEach { slice ->
                            val fraction = (slice.amount / maxAmt).toFloat().coerceIn(0.06f, 1f)
                            val barColor = runCatching { Color(android.graphics.Color.parseColor(slice.colorHex)) }.getOrDefault(colorScheme.primary)
                            val sliceCountText = pluralStringResource(R.plurals.count_entries, slice.count, slice.count)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        onOpenEvidence(
                                            slice.label,
                                            "$sliceCountText • ${CurrencyService.format(slice.amount, baseCurrency)} (${slice.percentage}%)",
                                            slice.transactionIds
                                        )
                                    }
                                    .padding(vertical = 2.dp)
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${slice.label} (${slice.count})", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text("${CurrencyService.format(slice.amount, baseCurrency)} (${slice.percentage}%)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(colorScheme.surfaceVariant)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(fraction)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(barColor)
                                    )
                                }
                            }
                        }
                    }
                }

                // Deep Review Audit List (Counted / Unclear + 1-tap Remove & Recalculate!)
                if (message.deepReviewItems.isNotEmpty()) {
                    var expandedAudit by remember { mutableStateOf(false) }
                    val groupLabel = stringResource(R.string.label_group)
                    HorizontalDivider(color = financeColors.cardBorder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedAudit = !expandedAudit },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.adv_audit_items,
                                message.deepReviewItems.size,
                                message.deepReviewItems.count { it.isUnclear },
                                message.leftOutCount
                            ),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                        Icon(if (expandedAudit) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                    if (expandedAudit) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            message.deepReviewItems.take(12).forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${item.title} (${item.groupLabel})${if (item.isGroupRecorded) " [$groupLabel]" else ""}",
                                            fontSize = 11.sp,
                                            color = if (item.isUnclear) financeColors.warning else colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = { onRemoveDeepReviewItem(item.transactionId) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(26.dp)
                                    ) {
                                        Text(stringResource(R.string.next_exp_remove), fontSize = 10.5.sp, color = financeColors.expense, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                // What-If Summary Card
                message.whatIfSummary?.let { w ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = financeColors.positiveContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(stringResource(R.string.adv_what_if, w.scenarioLabel), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = financeColors.positive)
                            Text(stringResource(R.string.adv_monthly_savings_unlocked, CurrencyService.format(w.projectedMonthlySavings, w.currency)), fontSize = 11.5.sp, color = colorScheme.onSurface)
                            if (w.goalTitle != null && w.newMonthsToGoal != null) {
                                Text(stringResource(R.string.adv_goal_new_months, w.goalTitle, w.newMonthsToGoal), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                            }
                        }
                    }
                }

                // Draft Entry Approval Cards (Save / Edit / Cancel)
                message.draftEntries.forEach { draft ->
                    val localizedType = when (draft.type.uppercase()) {
                        "INCOME" -> stringResource(R.string.type_income)
                        "TRANSFER" -> stringResource(R.string.type_transfer)
                        else -> stringResource(R.string.type_expense)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (draft.isUncertain) financeColors.expense else financeColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    if (draft.isUncertain) {
                                        Icon(Icons.Default.Error, contentDescription = stringResource(R.string.adv_uncertain_entry), tint = financeColors.expense, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                    Text(draft.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(CurrencyService.format(draft.amount, draft.currency), fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, color = if (draft.type == "INCOME") financeColors.income else financeColors.expense)
                            }
                            Text(
                                text = "$localizedType • ${draft.category}${if (draft.subcategory.isNotBlank()) " / ${draft.subcategory}" else ""} • ${draft.accountName}",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            if (draft.estimatedFee > 0.0) {
                                Text(stringResource(R.string.adv_est_tariff_fee, CurrencyService.format(draft.estimatedFee, draft.currency)), fontSize = 10.5.sp, color = financeColors.warning)
                            }
                            draft.duplicateWarning?.let { warn ->
                                Text("⚠ $warn", fontSize = 10.5.sp, color = financeColors.expense, fontWeight = FontWeight.SemiBold)
                            }

                            when {
                                draft.isSaved -> Text(stringResource(R.string.adv_saved_to_records), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = financeColors.positive)
                                draft.isCancelled -> Text(stringResource(R.string.adv_cancelled), fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
                                else -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onApproveDraftEntry(draft) },
                                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) { Text(stringResource(R.string.action_save), fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                                    OutlinedButton(
                                        onClick = { onEditDraftEntry(draft) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) { Text(stringResource(R.string.action_edit), fontSize = 11.5.sp) }
                                    TextButton(
                                        onClick = { onCancelDraftEntry(draft.draftId) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) { Text(stringResource(R.string.action_cancel), fontSize = 11.5.sp, color = financeColors.expense) }
                                }
                            }
                        }
                    }
                }

                // Draft Goal / Budget / Milestone / Challenge Cards
                message.draftPlans.forEach { plan ->
                    val planActionLabel = when (plan.kind) {
                        DraftPlanKind.GOAL -> stringResource(R.string.goals_new_goal)
                        DraftPlanKind.BUDGET -> stringResource(R.string.budget_set_budget)
                        DraftPlanKind.MILESTONE -> stringResource(R.string.goals_new_milestone)
                        DraftPlanKind.CHALLENGE -> stringResource(R.string.adv_approve_btn)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(plan.title, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = colorScheme.onSurface)
                                Text(
                                    text = "${stringResource(R.string.tracker_target_val, CurrencyService.format(plan.targetAmount, plan.currency))}${if (plan.notes.isNotBlank()) " • ${plan.notes}" else ""}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (plan.isSaved) {
                                Text(stringResource(R.string.adv_added_badge), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = financeColors.positive)
                            } else {
                                Button(
                                    onClick = { onApproveDraftPlan(plan) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp)
                                ) { Text(planActionLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }

                // Vague-Entry Category Suggestions (User approves individually!)
                if (message.vagueSuggestions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.adv_suggested_cats), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurfaceVariant)
                        message.vagueSuggestions.forEach { s ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "'${s.currentTitle}' → ${s.suggestedCategory}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (s.isApplied) {
                                    Text("✓ ${stringResource(R.string.action_done)}", fontSize = 10.5.sp, color = financeColors.positive, fontWeight = FontWeight.Bold)
                                } else {
                                    TextButton(
                                        onClick = { onApplyVagueSuggestion(s) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(26.dp)
                                    ) { Text(stringResource(R.string.adv_approve_btn), fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }
                }

                // Tone Upgrade Confirmation Card (asks user before becoming informal!)
                message.toneUpgradePrompt?.takeIf { !it.resolved }?.let { prompt ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.adv_customize_tone), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colorScheme.onSurface)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onRespondToneUpgrade(true, prompt.proposedTone) },
                                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                                    modifier = Modifier.height(32.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                ) { Text("${stringResource(R.string.action_confirm)}: ${prompt.proposedTone.label}", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                OutlinedButton(
                                    onClick = { onRespondToneUpgrade(false, AdvisorToneMode.FORMAL) },
                                    modifier = Modifier.height(32.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                ) { Text(stringResource(R.string.adv_stay_formal), fontSize = 11.sp) }
                            }
                        }
                    }
                }

                // Feature Jump Links
                if (message.featureLinks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        message.featureLinks.forEach { link ->
                            AssistChip(
                                onClick = { onFeatureLinkClick(link.target) },
                                label = { Text(link.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(13.dp)) }
                            )
                        }
                    }
                }

                // Coaching Tip (max 1 per conversation)
                message.coachingTip?.let { tip ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = financeColors.warningContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "💡 $tip",
                            fontSize = 11.sp,
                            color = colorScheme.onSurface,
                            modifier = Modifier.padding(8.dp),
                            lineHeight = 15.sp
                        )
                    }
                }

                // Footer: Disclaimer + Thumbs Up / Thumbs Down
                if (!isUser && !message.isStreaming) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = message.disclaimerLabel,
                            fontSize = 9.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Row {
                            IconButton(onClick = { onRateMessage(1) }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    Icons.Default.ThumbUp,
                                    contentDescription = stringResource(R.string.adv_helpful_cd),
                                    tint = if (message.feedbackRating == 1) financeColors.positive else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            IconButton(onClick = { onRateMessage(-1) }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    Icons.Default.ThumbDown,
                                    contentDescription = stringResource(R.string.adv_needs_improvement_cd),
                                    tint = if (message.feedbackRating == -1) financeColors.expense else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdvisoryOverviewAndFeedbackTab(
    viewModel: FinanceViewModel,
    aiReport: com.example.domain.AiFinancialReport?,
    isGenerating: Boolean,
    feedbackList: List<com.example.data.local.UserFeedbackEntity>,
    dataQuality: DataQualityReport,
    alerts: List<AdvisoryAlertItem>,
    currentLanguage: AppLanguage,
    onNavigateToTarget: (AdvisoryAppTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val financeColors = LocalFinanceColors.current
    var feedbackType by remember { mutableStateOf("FEATURE_REQUEST") }
    var ratingInt by remember { mutableIntStateOf(5) }
    var feedbackMessage by remember { mutableStateOf("") }
    var showSubmittedBanner by remember { mutableStateOf(false) }

    LaunchedEffect(showSubmittedBanner) {
        if (showSubmittedBanner) {
            delay(3000)
            showSubmittedBanner = false
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_diagnosis_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                border = BorderStroke(1.dp, financeColors.heroCardBorder)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.adv_synthesis_header), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MintAccent)
                        IconButton(onClick = { viewModel.refreshAiReport() }, modifier = Modifier.size(28.dp).testTag("refresh_ai_report_button")) {
                            if (isGenerating) CircularProgressIndicator(color = MintAccent, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.adv_refresh_cd), tint = MintAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = aiReport?.summaryOverview ?: stringResource(R.string.adv_calculating_ratios),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PureWhite,
                        lineHeight = 20.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.adv_needs_pct, aiReport?.needsRatio ?: 50), fontSize = 11.5.sp, color = PureWhite)
                        Text(stringResource(R.string.adv_wants_pct, aiReport?.wantsRatio ?: 30), fontSize = 11.5.sp, color = PureWhite)
                        Text(stringResource(R.string.adv_savings_pct, aiReport?.savingsRatio ?: 20), fontSize = 11.5.sp, color = MintAccent, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                        Box(modifier = Modifier.weight((aiReport?.needsRatio ?: 50).coerceAtLeast(1).toFloat()).fillMaxHeight().background(ForestGreenLight))
                        Box(modifier = Modifier.weight((aiReport?.wantsRatio ?: 30).coerceAtLeast(1).toFloat()).fillMaxHeight().background(NavyAccent))
                        Box(modifier = Modifier.weight((aiReport?.savingsRatio ?: 20).coerceAtLeast(1).toFloat()).fillMaxHeight().background(GracedGold))
                    }
                }
            }
        }

        // Data Quality & Proactive Alerts Summary inside Overview & Feedback tab
        item(key = "overview_data_quality") {
            val colorScheme = MaterialTheme.colorScheme
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.AutoMirrored.Filled.FactCheck, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(R.string.adv_data_quality_title),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = colorScheme.onSurface
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = financeColors.positiveContainer
                        ) {
                            Text(
                                text = "${dataQuality.scorePercent}%",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                color = financeColors.positive,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = if (dataQuality.vagueEntries > 0) {
                            stringResource(R.string.adv_vague_entries_sub, dataQuality.vagueEntries, dataQuality.totalEntries)
                        } else {
                            stringResource(R.string.adv_great_descriptions, dataQuality.totalEntries)
                        },
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                    if (alerts.isNotEmpty()) {
                        HorizontalDivider(color = financeColors.cardBorder)
                        Text(
                            text = stringResource(R.string.adv_active_alerts, alerts.size),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = colorScheme.onSurface
                        )
                        alerts.forEach { alert ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (alert.severity == "HIGH") colorScheme.errorContainer else financeColors.warningContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { alert.actionTarget?.let(onNavigateToTarget) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.NotificationsActive,
                                        contentDescription = null,
                                        tint = if (alert.severity == "HIGH") colorScheme.onErrorContainer else financeColors.warning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(alert.title, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = colorScheme.onSurface)
                                        Text(alert.detail, fontSize = 11.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Expert Perspectives
        aiReport?.expertAdvices?.let { advices ->
            itemsIndexed(advices, key = { idx, it -> "${idx}_${it.expertName}_${it.expertTitle}" }) { _, advice ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${advice.expertName} • ${advice.expertTitle}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                        Text(advice.recommendation, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 18.sp)
                    }
                }
            }
        }

        // User Feedback Telemetry Card (preserved for continuity & existing testTags)
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("user_feedback_card"),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.adv_feedback_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${stringResource(R.string.adv_rating_label)} ", fontSize = 13.sp)
                        (1..5).forEach { star ->
                            IconButton(onClick = { ratingInt = star }, modifier = Modifier.size(30.dp)) {
                                Icon(if (star <= ratingInt) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = stringResource(R.string.adv_stars_cd, star), tint = GracedGold)
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("FEATURE_REQUEST", "BUG_REPORT", "SATISFACTION").forEach { type ->
                            FilterChip(
                                selected = feedbackType == type,
                                onClick = { feedbackType = type },
                                label = { Text(type.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = feedbackMessage,
                        onValueChange = { feedbackMessage = it },
                        label = { Text(stringResource(R.string.adv_feedback_hint)) },
                        modifier = Modifier.fillMaxWidth().height(85.dp).testTag("feedback_message_input")
                    )
                    Button(
                        onClick = {
                            if (feedbackMessage.isNotBlank()) {
                                viewModel.submitFeedback(feedbackType, ratingInt, feedbackMessage)
                                feedbackMessage = ""
                                showSubmittedBanner = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth().testTag("submit_feedback_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.adv_log_feedback_btn))
                    }
                    AnimatedVisibility(visible = showSubmittedBanner, enter = fadeIn(), exit = fadeOut()) {
                        Text(stringResource(R.string.adv_feedback_logged), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = financeColors.positive)
                    }
                    if (feedbackList.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        feedbackList.take(3).forEach { fb ->
                            val formattedDate = LanguageService.formatLocalizedDate(fb.timestampMillis, "MMM dd, yyyy", currentLanguage)
                            Text("${fb.feedbackType} (${fb.rating}★) • $formattedDate: ${fb.message}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item { GracedFooter() }
    }
}
