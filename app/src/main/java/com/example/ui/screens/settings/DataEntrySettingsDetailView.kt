package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AccountEntity
import com.example.domain.AppMode
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.LocalAppMode
import com.example.domain.OptionalEntryField
import com.example.domain.PastEntryRecord
import com.example.ui.FinanceViewModel
import com.example.ui.components.CustomizeDescriptionWordsDialog
import com.example.ui.components.formatAmountWithCommas
import com.example.ui.components.parseFormattedAmount

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DataEntrySettingsDetailView(
    viewModel: FinanceViewModel
) {
    val context = LocalContext.current
    val appMode = LocalAppMode.current
    val config by viewModel.dataEntryConfig.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()

    var showSavedPhrasesDialog by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showAddPresetDialog by remember { mutableStateOf(false) }
    var editingPresetIndex by remember { mutableStateOf<Int?>(null) }
    var presetInputStr by remember { mutableStateOf("") }
    var showQuickEntrySettings by remember { mutableStateOf(false) }

    if (showQuickEntrySettings) {
        QuickEntrySettingsScreen(
            viewModel = viewModel,
            onBack = { showQuickEntrySettings = false }
        )
        return
    }

    val availableCategories = remember(config.defaultEntryType) {
        val isExpense = config.defaultEntryType != "INCOME"
        if (isExpense) CategoryRegistry.getOrderedExpenseCategories(context)
        else CategoryRegistry.getOrderedIncomeCategories(context)
    }

    val pastFeedEntries = remember(transactions, config.suggestionHistoryClearedAtMillis) {
        transactions
            .filter { it.dateMillis >= config.suggestionHistoryClearedAtMillis }
            .map {
                PastEntryRecord(
                    title = it.title,
                    notes = it.notes,
                    category = it.category,
                    subcategory = it.subcategory,
                    timestamp = it.dateMillis
                )
            }
    }

    val orderedFields = remember(config.fieldOrder) { config.normalizedOrder() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("data_entry_settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Quick Entry Settings (Settings -> Data Entry Settings -> Quick Entry)
        item {
            SettingsCardSection(
                title = stringResource(R.string.qe_title),
                icon = Icons.Default.FlashOn,
                subtitle = stringResource(R.string.set_de_qe_sub)
            ) {
                OutlinedButton(
                    onClick = { showQuickEntrySettings = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_quick_entry_settings_button")
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.set_de_qe_btn), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // 1. Group Recording
        item {
            SettingsCardSection(
                title = stringResource(R.string.entry_group_recording),
                icon = Icons.Default.Layers,
                subtitle = stringResource(R.string.set_de_group_sub)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = stringResource(R.string.set_de_group_enable),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.set_de_group_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.groupRecordingEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateDataEntryConfig { copy(groupRecordingEnabled = enabled) }
                        },
                        modifier = Modifier.testTag("data_entry_group_recording_switch")
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.set_de_group_example_title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = stringResource(R.string.set_de_group_example_items),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
                        )
                        if (appMode == AppMode.LEARNER) {
                            Text(
                                text = stringResource(R.string.set_de_group_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Entry sections (Settings -> Data Entry Settings -> Entry sections)
        item {
            SettingsCardSection(
                title = stringResource(R.string.set_de_sections_title),
                icon = Icons.Default.ViewAgenda,
                subtitle = if (appMode == AppMode.LEARNER)
                    stringResource(R.string.set_de_sections_desc)
                else stringResource(R.string.set_de_sections_short)
            ) {
                // Locked required fields notice
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        stringResource(R.string.label_amount),
                        stringResource(R.string.label_account),
                        stringResource(R.string.label_category)
                    ).forEach { reqLabel ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = stringResource(R.string.set_de_always_visible),
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = reqLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                orderedFields.forEachIndexed { index, field ->
                    val isVisible = config.isFieldVisible(field)
                    val fieldLabel = optionalFieldLabel(field)
                    val fieldDesc = optionalFieldDescription(field)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = fieldLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (appMode == AppMode.LEARNER) {
                                Text(
                                    text = fieldDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                if (index > 0) {
                                    viewModel.updateDataEntryConfig {
                                        val list = normalizedOrder().toMutableList()
                                        val item = list.removeAt(index)
                                        list.add(index - 1, item)
                                        copy(fieldOrder = list)
                                    }
                                }
                            },
                            enabled = index > 0,
                            modifier = Modifier.testTag("field_move_up_${field.id.lowercase()}")
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = stringResource(R.string.action_move_up))
                        }
                        IconButton(
                            onClick = {
                                if (index < orderedFields.lastIndex) {
                                    viewModel.updateDataEntryConfig {
                                        val list = normalizedOrder().toMutableList()
                                        val item = list.removeAt(index)
                                        list.add(index + 1, item)
                                        copy(fieldOrder = list)
                                    }
                                }
                            },
                            enabled = index < orderedFields.lastIndex,
                            modifier = Modifier.testTag("field_move_down_${field.id.lowercase()}")
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.action_move_down))
                        }
                        Switch(
                            checked = isVisible,
                            onCheckedChange = { checked ->
                                viewModel.updateDataEntryConfig {
                                    val updated = visibleFields.toMutableSet()
                                    if (checked) updated.add(field) else updated.remove(field)
                                    copy(visibleFields = updated)
                                }
                            },
                            modifier = Modifier.testTag("field_toggle_${field.id.lowercase()}")
                        )
                    }
                }
            }
        }

        // 3. Defaults
        item {
            SettingsCardSection(
                title = stringResource(R.string.set_de_defaults_title),
                icon = Icons.AutoMirrored.Filled.PlaylistAddCheck,
                subtitle = stringResource(R.string.set_de_defaults_sub)
            ) {
                Text(
                    text = stringResource(R.string.set_de_default_type),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "EXPENSE" to stringResource(R.string.type_expense),
                        "INCOME" to stringResource(R.string.type_income),
                        "TRANSFER" to stringResource(R.string.type_transfer)
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = config.defaultEntryType == key,
                            onClick = {
                                viewModel.updateDataEntryConfig { copy(defaultEntryType = key) }
                            },
                            label = {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("default_type_chip_${key.lowercase()}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.set_de_default_records_view),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.set_de_default_records_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "TODAY" to stringResource(R.string.label_today),
                        "DAILY" to stringResource(R.string.label_daily),
                        "MONTHLY" to stringResource(R.string.label_monthly),
                        "CALENDAR" to stringResource(R.string.label_calendar)
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = config.defaultRecordsView.equals(key, ignoreCase = true),
                            onClick = {
                                viewModel.updateDataEntryConfig { copy(defaultRecordsView = key) }
                            },
                            label = {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            modifier = Modifier.testTag("default_records_view_chip_${key.lowercase()}")
                        )
                    }
                }

                // Default account selector
                val lastUsedAccLabel = stringResource(R.string.set_de_last_used_acc)
                val selectedAccName = accounts.find { it.id == config.defaultAccountId }?.name ?: lastUsedAccLabel
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { showAccountMenu = true }
                            .testTag("default_account_selector"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.set_de_default_acc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = selectedAccName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.set_de_choose_default_acc))
                        }
                    }
                    DropdownMenu(
                        expanded = showAccountMenu,
                        onDismissRequest = { showAccountMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(lastUsedAccLabel) },
                            onClick = {
                                viewModel.updateDataEntryConfig { copy(defaultAccountId = 0L) }
                                showAccountMenu = false
                            }
                        )
                        accounts.filter { it.isActive }.forEach { acc: AccountEntity ->
                            DropdownMenuItem(
                                text = { Text("${acc.name} (${acc.currency})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    viewModel.updateDataEntryConfig { copy(defaultAccountId = acc.id) }
                                    showAccountMenu = false
                                }
                            )
                        }
                    }
                }

                // Default category selector
                val lastUsedCatLabel = stringResource(R.string.set_de_last_used_cat)
                val selectedCatLabel = config.defaultCategory.ifBlank { lastUsedCatLabel }
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clickable { showCategoryMenu = true }
                            .testTag("default_category_selector"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.set_de_default_cat),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = selectedCatLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.set_de_choose_default_cat))
                        }
                    }
                    DropdownMenu(
                        expanded = showCategoryMenu,
                        onDismissRequest = { showCategoryMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(lastUsedCatLabel) },
                            onClick = {
                                viewModel.updateDataEntryConfig { copy(defaultCategory = "") }
                                showCategoryMenu = false
                            }
                        )
                        availableCategories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    viewModel.updateDataEntryConfig { copy(defaultCategory = cat) }
                                    showCategoryMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // 4. Smart Suggestions
        item {
            SettingsCardSection(
                title = stringResource(R.string.set_de_suggestions_title),
                icon = Icons.Default.TipsAndUpdates,
                subtitle = stringResource(R.string.set_de_suggestions_sub)
            ) {
                SuggestionToggleRow(
                    title = stringResource(R.string.set_de_enable_suggestions),
                    subtitle = stringResource(R.string.set_de_enable_suggestions_sub),
                    checked = config.suggestionsEnabled,
                    testTag = "suggestions_master_switch",
                    onCheckedChange = { enabled ->
                        viewModel.updateDataEntryConfig { copy(suggestionsEnabled = enabled) }
                    }
                )
                HorizontalDivider()
                SuggestionToggleRow(
                    title = stringResource(R.string.set_de_show_ranking),
                    subtitle = stringResource(R.string.set_de_show_ranking_sub),
                    checked = config.showPickerQuickSuggestions,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_picker_quick_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(showPickerQuickSuggestions = it) } }
                )
                SuggestionToggleRow(
                    title = stringResource(R.string.set_de_suggest_desc),
                    subtitle = stringResource(R.string.set_de_suggest_desc_sub),
                    checked = config.suggestDescriptions,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_descriptions_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(suggestDescriptions = it) } }
                )
                SuggestionToggleRow(
                    title = stringResource(R.string.set_de_suggest_cats),
                    subtitle = stringResource(R.string.set_de_suggest_cats_sub),
                    checked = config.suggestCategories,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_categories_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(suggestCategories = it) } }
                )
                SuggestionToggleRow(
                    title = stringResource(R.string.set_de_suggest_accs),
                    subtitle = stringResource(R.string.set_de_last_used_acc),
                    checked = config.suggestAccounts,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_accounts_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(suggestAccounts = it) } }
                )
                SuggestionToggleRow(
                    title = stringResource(R.string.set_de_suggest_amts),
                    subtitle = stringResource(R.string.set_de_suggest_amts_sub),
                    checked = config.suggestAmounts,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_amounts_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(suggestAmounts = it) } }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showSavedPhrasesDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("manage_saved_phrases_button")
                    ) {
                        Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.entry_saved_phrases), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { showClearHistoryConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("clear_suggestion_history_button")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.set_de_clear_history), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 5. Quick Amount Presets
        item {
            SettingsCardSection(
                title = stringResource(R.string.set_de_quick_amounts),
                icon = Icons.Default.AddCircleOutline,
                subtitle = stringResource(R.string.set_de_quick_amounts_sub)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    config.quickAmounts.forEachIndexed { idx, amt ->
                        InputChip(
                            selected = false,
                            onClick = {
                                editingPresetIndex = idx
                                presetInputStr = amt.toString()
                                showAddPresetDialog = true
                            },
                            label = {
                                Text(
                                    "+${CurrencyService.format(amt.toDouble(), baseCurrency).substringBeforeLast(".00")}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingIcon = {
                                if (config.quickAmounts.size > 1) {
                                    IconButton(
                                        onClick = {
                                            viewModel.updateDataEntryConfig {
                                                copy(quickAmounts = quickAmounts.filterIndexed { i, _ -> i != idx })
                                            }
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.action_delete),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("quick_amount_chip_$amt")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            editingPresetIndex = null
                            presetInputStr = ""
                            showAddPresetDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("add_quick_amount_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.set_de_add_preset), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { viewModel.resetQuickAmounts() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reset_quick_amounts_button")
                    ) {
                        Text(stringResource(R.string.action_reset))
                    }
                }
            }
        }
    }

    if (showSavedPhrasesDialog) {
        CustomizeDescriptionWordsDialog(
            initialCategory = config.defaultCategory.ifBlank { availableCategories.firstOrNull() ?: "" },
            pastFeedEntries = pastFeedEntries,
            onDismiss = { showSavedPhrasesDialog = false },
            onWordUpdated = { }
        )
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text(stringResource(R.string.set_de_clear_hist_title)) },
            text = {
                Text(stringResource(R.string.set_de_clear_hist_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearSuggestionHistory()
                        showClearHistoryConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.action_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showAddPresetDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddPresetDialog = false
                editingPresetIndex = null
            },
            title = {
                Text(
                    stringResource(
                        if (editingPresetIndex != null) R.string.set_de_edit_quick_amt else R.string.set_de_add_quick_amt
                    )
                )
            },
            text = {
                OutlinedTextField(
                    value = presetInputStr,
                    onValueChange = { presetInputStr = formatAmountWithCommas(it) },
                    label = { Text(stringResource(R.string.records_amount_currency, baseCurrency)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_amount_dialog_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = parseFormattedAmount(presetInputStr).toLong()
                        if (parsed > 0L) {
                            viewModel.updateDataEntryConfig {
                                val next = quickAmounts.toMutableList()
                                val editIdx = editingPresetIndex
                                if (editIdx != null && editIdx in next.indices) {
                                    next[editIdx] = parsed
                                } else if (parsed !in next) {
                                    next.add(parsed)
                                }
                                copy(quickAmounts = next.distinct().sorted())
                            }
                            showAddPresetDialog = false
                            editingPresetIndex = null
                        }
                    },
                    modifier = Modifier.testTag("quick_amount_dialog_save")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddPresetDialog = false
                        editingPresetIndex = null
                    }
                ) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun optionalFieldLabel(field: OptionalEntryField): String = when (field) {
    OptionalEntryField.DESCRIPTION -> stringResource(R.string.label_description)
    OptionalEntryField.NOTE -> stringResource(R.string.label_note)
    OptionalEntryField.RECURRENCE -> stringResource(R.string.entry_repeat_plan)
    OptionalEntryField.RECEIPT -> stringResource(R.string.label_receipt)
}

@Composable
private fun optionalFieldDescription(field: OptionalEntryField): String = when (field) {
    OptionalEntryField.DESCRIPTION -> stringResource(R.string.qe_desc_hint)
    OptionalEntryField.NOTE -> stringResource(R.string.qe_note_hint)
    OptionalEntryField.RECURRENCE -> stringResource(R.string.entry_recurrence_options)
    OptionalEntryField.RECEIPT -> stringResource(R.string.entry_attach_receipt_photo)
}

@Composable
private fun SettingsCardSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun SuggestionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
