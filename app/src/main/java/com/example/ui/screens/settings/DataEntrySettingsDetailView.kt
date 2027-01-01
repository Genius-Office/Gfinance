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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AccountEntity
import com.example.domain.AppMode
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.DataEntryConfig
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
                title = "Quick Entry",
                icon = Icons.Default.FlashOn,
                subtitle = "Choose which accounts, categories & sub-categories appear in Quick Entry and the home screen widget"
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
                    Text("Configure Quick Entry Items, Order & Defaults", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // 1. Group Recording
        item {
            SettingsCardSection(
                title = "Group Recording",
                icon = Icons.Default.Layers,
                subtitle = "Expenses only · saves each item as its own normal entry"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Enable Group Recording",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Fill in several items from one purchase on one screen and save once.",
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
                            text = "Example · One shopping trip (Total: 12,000)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "4,000 Vegetables  ·  5,000 Cooking Oil  ·  2,000 Drinks  ·  1,000 Salt",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
                        )
                        if (appMode == AppMode.LEARNER) {
                            Text(
                                text = "When ON, a group icon appears next to Amount for expenses. Each saved row becomes an independent record you can edit or delete separately.",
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
                title = "Entry sections",
                icon = Icons.Default.ViewAgenda,
                subtitle = if (appMode == AppMode.LEARNER)
                    "Receipt and Note start hidden. Show, hide, or reorder optional sections here — changes apply to your next entry without deleting saved data."
                else "Show, hide, or reorder optional entry sections"
            ) {
                // Locked required fields notice
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Amount", "Account", "Category").forEach { reqLabel ->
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
                                    contentDescription = "Always visible",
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = field.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (appMode == AppMode.LEARNER) {
                                Text(
                                    text = field.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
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
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Move ${field.label} up")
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
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move ${field.label} down")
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
                title = "Defaults",
                icon = Icons.AutoMirrored.Filled.PlaylistAddCheck,
                subtitle = "Prefill new entries faster (always editable)"
            ) {
                Text(
                    text = "Default entry type",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("EXPENSE" to "Expense", "INCOME" to "Income", "TRANSFER" to "Transfer").forEach { (key, label) ->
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
                    text = "Default Records view",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Which tab Records opens on first (Today is recommended)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "TODAY" to "Today",
                        "DAILY" to "Daily",
                        "MONTHLY" to "Monthly",
                        "CALENDAR" to "Calendar"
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
                val selectedAccName = accounts.find { it.id == config.defaultAccountId }?.name ?: "Last used account"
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
                                    text = "Default Account",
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
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose default account")
                        }
                    }
                    DropdownMenu(
                        expanded = showAccountMenu,
                        onDismissRequest = { showAccountMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Last used account") },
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
                val selectedCatLabel = config.defaultCategory.ifBlank { "Last used category" }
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
                                    text = "Default Category",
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
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose default category")
                        }
                    }
                    DropdownMenu(
                        expanded = showCategoryMenu,
                        onDismissRequest = { showCategoryMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Last used category") },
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
                title = "Suggestions",
                icon = Icons.Default.TipsAndUpdates,
                subtitle = "All suggestions run locally on this device"
            ) {
                SuggestionToggleRow(
                    title = "Enable Suggestions",
                    subtitle = "Master switch for all smart entry hints",
                    checked = config.suggestionsEnabled,
                    testTag = "suggestions_master_switch",
                    onCheckedChange = { enabled ->
                        viewModel.updateDataEntryConfig { copy(suggestionsEnabled = enabled) }
                    }
                )
                HorizontalDivider()
                SuggestionToggleRow(
                    title = "Show Last used & Most used in pickers",
                    subtitle = "Show quick ranking sections above the full account and category lists",
                    checked = config.showPickerQuickSuggestions,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_picker_quick_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(showPickerQuickSuggestions = it) } }
                )
                SuggestionToggleRow(
                    title = "Suggest Descriptions",
                    subtitle = "Show past titles and saved phrases while typing",
                    checked = config.suggestDescriptions,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_descriptions_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(suggestDescriptions = it) } }
                )
                SuggestionToggleRow(
                    title = "Suggest Categories",
                    subtitle = "Fill usual category when picking a description",
                    checked = config.suggestCategories,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_categories_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(suggestCategories = it) } }
                )
                SuggestionToggleRow(
                    title = "Suggest Accounts",
                    subtitle = "Preselect your most recently used account",
                    checked = config.suggestAccounts,
                    enabled = config.suggestionsEnabled,
                    testTag = "suggestions_accounts_switch",
                    onCheckedChange = { viewModel.updateDataEntryConfig { copy(suggestAccounts = it) } }
                )
                SuggestionToggleRow(
                    title = "Suggest Amounts",
                    subtitle = "Offer quick amount presets and past amounts",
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
                        Text("Saved Phrases", maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                        Text("Clear History", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 5. Quick Amount Presets
        item {
            SettingsCardSection(
                title = "Quick Amounts",
                icon = Icons.Default.AddCircleOutline,
                subtitle = "Tap buttons such as +1,000 and +5,000 on entry screens"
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
                                            contentDescription = "Remove preset $amt",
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
                        Text("Add Preset", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { viewModel.resetQuickAmounts() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reset_quick_amounts_button")
                    ) {
                        Text("Reset")
                    }
                }
            }
        }
    }

    if (showSavedPhrasesDialog) {
        CustomizeDescriptionWordsDialog(
            initialCategory = config.defaultCategory.ifBlank { "Food & Beverages" },
            pastFeedEntries = pastFeedEntries,
            onDismiss = { showSavedPhrasesDialog = false },
            onWordUpdated = { }
        )
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text("Clear Suggestion History?") },
            text = {
                Text("Past descriptions and amounts recorded before now will no longer appear as suggestions. Your transactions and saved phrases stay intact.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearSuggestionHistory()
                        showClearHistoryConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddPresetDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddPresetDialog = false
                editingPresetIndex = null
            },
            title = { Text(if (editingPresetIndex != null) "Edit Quick Amount" else "Add Quick Amount") },
            text = {
                OutlinedTextField(
                    value = presetInputStr,
                    onValueChange = { presetInputStr = formatAmountWithCommas(it) },
                    label = { Text("Amount ($baseCurrency)") },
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
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddPresetDialog = false
                        editingPresetIndex = null
                    }
                ) { Text("Cancel") }
            }
        )
    }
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
                        maxLines = 1,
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
                maxLines = 1,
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
