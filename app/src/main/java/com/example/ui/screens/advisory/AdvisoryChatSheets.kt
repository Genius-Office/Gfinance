package com.example.ui.screens.advisory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.domain.advisory.*
import com.example.ui.theme.*

/**
 * First-use Privacy & Consent Dialog (Section 7):
 * Explains cloud Gemini AI via Firebase AI Logic vs On-Device mode clearly before first cloud use.
 */
@Composable
fun AdvisoryConsentDialog(
    onAllowCloud: () -> Unit,
    onUseOnDeviceOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = colorScheme.primary)
                Text(
                    text = stringResource(R.string.adv_consent_title),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.adv_consent_body),
                    fontSize = 12.5.sp,
                    color = colorScheme.onSurface,
                    lineHeight = 18.sp
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.adv_consent_stays_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.adv_consent_bullets),
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 17.sp
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.adv_consent_footer),
                    fontSize = 11.5.sp,
                    color = financeColors.subtleText,
                    lineHeight = 16.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAllowCloud,
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                modifier = Modifier.testTag("advisory_consent_allow_button")
            ) {
                Text(stringResource(R.string.adv_allow_gemini), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onUseOnDeviceOnly,
                modifier = Modifier.testTag("advisory_consent_local_only_button")
            ) {
                Text(stringResource(R.string.adv_use_on_device))
            }
        }
    )
}

/**
 * Evidence Drill-Down Modal: opens the exact matching database transactions behind any insight or chart bar.
 */
@Composable
fun AdvisoryEvidenceDialog(
    title: String,
    subtitle: String,
    transactions: List<TransactionEntity>,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val currentLanguage by LanguageService.currentLanguage.collectAsState()
    val unassignedLabel = stringResource(R.string.label_unassigned)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = colorScheme.onSurface)
                Text(subtitle, fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
            }
        },
        text = {
            if (transactions.isEmpty()) {
                Text(
                    text = stringResource(R.string.adv_no_matching_tx),
                    fontSize = 12.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(transactions.take(100), key = { it.id }) { tx ->
                        val accName = (tx.fromAccountId ?: tx.toAccountId)?.let { accMap[it]?.name } ?: unassignedLabel
                        val formattedDate = LanguageService.formatLocalizedDate(tx.dateMillis, "dd MMM yyyy", currentLanguage)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, financeColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tx.title.ifBlank { tx.category },
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$formattedDate • ${tx.category}${if (tx.subcategory.isNotBlank()) " / ${tx.subcategory}" else ""} • $accName",
                                        fontSize = 10.5.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = CurrencyService.format(tx.amount, tx.currency),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (tx.type.equals("INCOME", ignoreCase = true)) financeColors.income else financeColors.expense
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite)
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

/**
 * Inline Draft Entry Editor so the user can modify any proposed chat entry before approving it.
 */
@Composable
fun ChatDraftEntryEditDialog(
    draft: ChatDraftEntry,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onSaveEdit: (ChatDraftEntry) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var title by remember { mutableStateOf(draft.title) }
    var amountStr by remember { mutableStateOf(draft.amount.toString()) }
    var category by remember { mutableStateOf(draft.category) }
    var subcategory by remember { mutableStateOf(draft.subcategory) }
    var notes by remember { mutableStateOf(draft.notes) }
    var selectedAccId by remember { mutableStateOf(draft.accountId) }
    var showAccDropdown by remember { mutableStateOf(false) }

    val availableCats = remember(draft.type) {
        if (draft.type.equals("INCOME", ignoreCase = true)) CategoryRegistry.incomeCategories.keys.toList()
        else CategoryRegistry.expenseCategories.keys.toList()
    }
    var showCatDropdown by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = {
            Text(
                text = stringResource(R.string.adv_edit_proposed_title),
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.label_description)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text(stringResource(R.string.records_amount_currency, draft.currency)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(stringResource(R.string.label_category)) },
                        trailingIcon = {
                            IconButton(onClick = { showCatDropdown = true }) {
                                Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.label_category))
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    DropdownMenu(expanded = showCatDropdown, onDismissRequest = { showCatDropdown = false }) {
                        availableCats.forEach { c ->
                            DropdownMenuItem(text = { Text(c) }, onClick = { category = c; showCatDropdown = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = subcategory,
                    onValueChange = { subcategory = it },
                    label = { Text(stringResource(R.string.label_subcategory)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (accounts.isNotEmpty()) {
                    val accName = accounts.firstOrNull { it.id == selectedAccId }?.name ?: draft.accountName
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { showAccDropdown = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.cat_analytics_account_val, accName),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = showAccDropdown, onDismissRequest = { showAccDropdown = false }) {
                            accounts.forEach { acc ->
                                DropdownMenuItem(
                                    text = { Text("${acc.name} (${acc.currency})") },
                                    onClick = { selectedAccId = acc.id; showAccDropdown = false }
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.label_notes)) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = amountStr.replace(",", "").toDoubleOrNull()?.takeIf { it > 0.0 } ?: draft.amount
                    val acc = accounts.firstOrNull { it.id == selectedAccId }
                    onSaveEdit(
                        draft.copy(
                            title = title.trim().ifBlank { draft.title },
                            amount = amt,
                            category = category.trim().ifBlank { draft.category },
                            subcategory = subcategory.trim(),
                            accountId = acc?.id ?: draft.accountId,
                            accountName = acc?.name ?: draft.accountName,
                            notes = notes.trim()
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite)
            ) {
                Text(stringResource(R.string.adv_update_draft_btn), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * Chat History Drawer / Modal: browse, switch, create new, or delete conversations.
 */
@Composable
fun AdvisoryChatHistoryDialog(
    conversations: List<AdvisoryConversation>,
    activeConversationId: String,
    onSelect: (String) -> Unit,
    onNewChat: () -> Unit,
    onDeleteOne: (String) -> Unit,
    onDeleteAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val currentLanguage by LanguageService.currentLanguage.collectAsState()
    var showConfirmDeleteAll by remember { mutableStateOf(false) }

    if (showConfirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteAll = false },
            title = {
                Text(
                    text = stringResource(R.string.adv_delete_all_chats_title),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.adv_delete_all_chats_body),
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDeleteAll = false
                        onDeleteAll()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonExpense, contentColor = PureWhite)
                ) {
                    Text(stringResource(R.string.adv_delete_all_btn), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteAll = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.adv_history_cd),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                TextButton(onClick = { onNewChat(); onDismiss() }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.adv_new_chat_btn), fontWeight = FontWeight.Bold)
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(conversations, key = { it.id }) { conv ->
                    val isSelected = conv.id == activeConversationId
                    val formattedTime = LanguageService.formatLocalizedDate(conv.updatedAtMillis, "dd MMM, HH:mm", currentLanguage)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (isSelected) colorScheme.primary else financeColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(conv.id); onDismiss() }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = conv.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stringResource(R.string.adv_messages_count, conv.messages.size, formattedTime),
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteOne(conv.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = stringResource(R.string.adv_delete_chat_cd),
                                    tint = financeColors.expense,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_done))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { showConfirmDeleteAll = true },
                colors = ButtonDefaults.textButtonColors(contentColor = financeColors.expense)
            ) {
                Text(stringResource(R.string.adv_delete_all_btn))
            }
        }
    )
}

/**
 * Full AI Privacy, Exclusions, Style, Tone, Automation, Remote Model Config & Preference Memory Sheet.
 */
@Composable
fun AdvisoryPrivacySettingsDialog(
    settings: AdvisoryConsentAndSettings,
    accounts: List<AccountEntity>,
    allCategoryNames: List<String>,
    onUpdateSettings: ((AdvisoryConsentAndSettings) -> AdvisoryConsentAndSettings) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onDeleteAllChats: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var regionInput by remember { mutableStateOf(settings.userRegion) }
    var flashModelInput by remember { mutableStateOf(settings.flashModelName) }
    var proModelInput by remember { mutableStateOf(settings.deepReviewModelName) }
    var showConfirmDeleteAll by remember { mutableStateOf(false) }
    val excludedBadge = stringResource(R.string.accounts_excluded_badge)

    fun commitTextEdits() {
        val trimmedRegion = regionInput.trim()
        val trimmedFlash = flashModelInput.trim()
        val trimmedPro = proModelInput.trim()
        if (trimmedRegion != settings.userRegion ||
            (trimmedFlash.isNotBlank() && trimmedFlash != settings.flashModelName) ||
            (trimmedPro.isNotBlank() && trimmedPro != settings.deepReviewModelName)
        ) {
            onUpdateSettings { s ->
                s.copy(
                    userRegion = trimmedRegion,
                    flashModelName = trimmedFlash.ifBlank { s.flashModelName },
                    deepReviewModelName = trimmedPro.ifBlank { s.deepReviewModelName }
                )
            }
        }
    }

    if (showConfirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteAll = false },
            title = {
                Text(
                    text = stringResource(R.string.adv_delete_all_chats_title),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.adv_delete_all_chats_body),
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDeleteAll = false
                        onDeleteAllChats()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonExpense, contentColor = PureWhite)
                ) {
                    Text(stringResource(R.string.adv_delete_all_btn), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteAll = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = {
            commitTextEdits()
            onDismiss()
        },
        modifier = Modifier.imePadding(),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = colorScheme.primary)
                Text(
                    text = stringResource(R.string.adv_privacy_prefs_title),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SettingToggleRow(
                    title = stringResource(R.string.adv_enable_ai_title),
                    subtitle = stringResource(R.string.adv_enable_ai_sub),
                    checked = settings.aiEnabled,
                    onCheckedChange = { on -> onUpdateSettings { it.copy(aiEnabled = on) } }
                )

                SettingToggleRow(
                    title = stringResource(R.string.adv_allow_cloud_title),
                    subtitle = stringResource(R.string.adv_allow_cloud_sub),
                    checked = settings.hasConsentedToCloudAi,
                    onCheckedChange = { on -> onUpdateSettings { it.copy(hasConsentedToCloudAi = on) } }
                )

                SettingToggleRow(
                    title = stringResource(R.string.adv_add_no_confirm_title),
                    subtitle = stringResource(R.string.adv_add_no_confirm_sub),
                    checked = settings.autoAddWithoutConfirmation,
                    onCheckedChange = { on -> onUpdateSettings { it.copy(autoAddWithoutConfirmation = on) } }
                )

                SettingToggleRow(
                    title = stringResource(R.string.adv_coaching_tips_title),
                    subtitle = stringResource(R.string.adv_coaching_tips_sub),
                    checked = settings.coachingTipsEnabled,
                    onCheckedChange = { on -> onUpdateSettings { it.copy(coachingTipsEnabled = on) } }
                )

                SettingToggleRow(
                    title = stringResource(R.string.adv_proactive_alerts_title),
                    subtitle = stringResource(R.string.adv_proactive_alerts_sub),
                    checked = settings.alertsEnabled,
                    onCheckedChange = { on -> onUpdateSettings { it.copy(alertsEnabled = on) } }
                )

                HorizontalDivider(color = financeColors.cardBorder)

                // Answer Style
                Text(
                    text = stringResource(R.string.adv_answer_style),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnswerStyle.values().forEach { style ->
                        FilterChip(
                            selected = settings.answerStyle == style,
                            onClick = { onUpdateSettings { it.copy(answerStyle = style) } },
                            label = { Text(style.label, fontSize = 11.5.sp) }
                        )
                    }
                }

                // Advisor Tone
                Text(
                    text = stringResource(R.string.adv_conversation_tone),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AdvisorToneMode.values().forEach { mode ->
                        FilterChip(
                            selected = settings.toneMode == mode,
                            onClick = { onUpdateSettings { it.copy(toneMode = mode, informalToneDeclined = mode == AdvisorToneMode.FORMAL) } },
                            label = { Text(mode.label, fontSize = 11.sp) }
                        )
                    }
                }

                // Optional User Region for rent & local tips (saved on Done/dismiss so spaces can be typed freely)
                OutlinedTextField(
                    value = regionInput,
                    onValueChange = { regionInput = it },
                    label = { Text(stringResource(R.string.adv_city_region_label)) },
                    placeholder = { Text(stringResource(R.string.adv_city_region_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = financeColors.cardBorder)

                // Exclude Accounts
                if (accounts.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.adv_excluded_accounts),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        accounts.forEach { acc ->
                            val excluded = acc.id in settings.excludedAccountIds
                            FilterChip(
                                selected = excluded,
                                onClick = {
                                    onUpdateSettings { s ->
                                        val next = if (excluded) s.excludedAccountIds - acc.id else s.excludedAccountIds + acc.id
                                        s.copy(excludedAccountIds = next)
                                    }
                                },
                                label = { Text(if (excluded) "${acc.name} $excludedBadge" else acc.name, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                // Exclude Categories
                if (allCategoryNames.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.adv_excluded_categories),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        allCategoryNames.forEach { cat ->
                            val excluded = cat in settings.excludedCategories
                            FilterChip(
                                selected = excluded,
                                onClick = {
                                    onUpdateSettings { s ->
                                        val next = if (excluded) s.excludedCategories - cat else s.excludedCategories + cat
                                        s.copy(excludedCategories = next)
                                    }
                                },
                                label = { Text(if (excluded) "$cat $excludedBadge" else cat, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = financeColors.cardBorder)

                // Remote Model Names (configurable without app update; committed on Done)
                Text(
                    text = stringResource(R.string.adv_model_config),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    color = colorScheme.onSurface
                )
                OutlinedTextField(
                    value = flashModelInput,
                    onValueChange = { flashModelInput = it },
                    label = { Text(stringResource(R.string.adv_model_flash)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = proModelInput,
                    onValueChange = { proModelInput = it },
                    label = { Text(stringResource(R.string.adv_model_pro)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // View & Delete Remembered Preferences
                if (settings.rememberedPreferences.isNotEmpty()) {
                    HorizontalDivider(color = financeColors.cardBorder)
                    Text(
                        text = stringResource(R.string.adv_remembered_prefs, settings.rememberedPreferences.size),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = colorScheme.onSurface
                    )
                    settings.rememberedPreferences.forEach { mem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("• ${mem.summary}", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onDeleteMemory(mem.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.adv_delete_pref_cd),
                                    tint = financeColors.expense,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showConfirmDeleteAll = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = financeColors.expense),
                    border = BorderStroke(1.dp, financeColors.expense.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.adv_delete_all_history_btn),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    commitTextEdits()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite)
            ) {
                Text(stringResource(R.string.adv_save_done_btn), fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, color = colorScheme.onSurface)
            Text(subtitle, fontSize = 11.sp, color = colorScheme.onSurfaceVariant, lineHeight = 14.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
