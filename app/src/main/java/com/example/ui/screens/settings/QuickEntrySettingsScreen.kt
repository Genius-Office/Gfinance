package com.example.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.LanguageService
import com.example.domain.QuickEntryConfig
import com.example.domain.QuickEntryFilterEngine
import com.example.ui.FinanceViewModel

/**
 * Settings -> Data Entry Settings -> Quick Entry
 *
 * Lets users control exactly which accounts, expense categories, income categories, and
 * sub-categories appear in Quick Entry and the Home Screen Widget, reorder them, choose defaults,
 * Select all / Reset, and decide whether newly created items appear automatically.
 *
 * Hiding an item here affects ONLY Quick Entry and the widget — never the normal entry form.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickEntrySettingsScreen(
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val config by viewModel.quickEntryConfig.collectAsState()
    val accounts by viewModel.visibleAccounts.collectAsState()
    val expenseCategories by viewModel.visibleExpenseCatalogCategories.collectAsState()
    val incomeCategories by viewModel.visibleIncomeCatalogCategories.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Accounts, 1 = Expense, 2 = Income
    var expandedParents by remember { mutableStateOf(setOf<String>()) }

    // Ordered accounts list for Quick Entry editing (respects custom order if set, else global sort)
    val orderedAccounts = remember(accounts, config.hasCustomAccountOrder, config.accountOrderKeys) {
        if (!config.hasCustomAccountOrder || config.accountOrderKeys.isEmpty()) {
            accounts
        } else {
            val idxMap = config.accountOrderKeys.withIndex().associate { (i, k) -> k to i }
            accounts.sortedWith(
                compareBy<com.example.data.local.AccountEntity> { idxMap[QuickEntryConfig.accountStableKey(it)] ?: Int.MAX_VALUE }
                    .thenBy { accounts.indexOf(it) }
            )
        }
    }

    val orderedExpenseCats = remember(expenseCategories, config.expenseCategoryOrder) {
        if (config.expenseCategoryOrder.isEmpty()) expenseCategories
        else {
            val idxMap = config.expenseCategoryOrder.withIndex().associate { (i, name) -> QuickEntryConfig.categoryKey(name) to i }
            expenseCategories.sortedWith(
                compareBy { idxMap[QuickEntryConfig.categoryKey(it.name)] ?: Int.MAX_VALUE }
            )
        }
    }

    val orderedIncomeCats = remember(incomeCategories, config.incomeCategoryOrder) {
        if (config.incomeCategoryOrder.isEmpty()) incomeCategories
        else {
            val idxMap = config.incomeCategoryOrder.withIndex().associate { (i, name) -> QuickEntryConfig.categoryKey(name) to i }
            incomeCategories.sortedWith(
                compareBy { idxMap[QuickEntryConfig.categoryKey(it.name)] ?: Int.MAX_VALUE }
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("quick_entry_settings_screen")
    ) {
        // Header bar with Back, Select all, and Reset
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("qe_settings_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.qe_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.qe_settings_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.selectAllQuickEntryItems() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 40.dp).testTag("qe_select_all_button")
                        ) {
                            Text(stringResource(R.string.action_select_all), fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { viewModel.resetQuickEntryConfig() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 40.dp).testTag("qe_reset_button")
                        ) {
                            Text(stringResource(R.string.action_reset), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Auto-include new items toggle
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = stringResource(R.string.qe_include_new_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.qe_include_new_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.autoIncludeNewItems,
                            onCheckedChange = { enabled ->
                                viewModel.updateQuickEntryConfig {
                                    val base = if (!enabled) {
                                        QuickEntryFilterEngine.snapshotKnownItems(
                                            accounts = accounts,
                                            expenseCategories = expenseCategories,
                                            incomeCategories = incomeCategories,
                                            current = this
                                        )
                                    } else this
                                    base.copy(autoIncludeNewItems = enabled)
                                }
                            },
                            modifier = Modifier.testTag("qe_auto_include_switch")
                        )
                    }
                }
            }
        }

        // Tabs: Accounts | Expense | Income
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.label_accounts), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("qe_tab_accounts")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.type_expense), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("qe_tab_expense")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text(stringResource(R.string.type_income), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("qe_tab_income")
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (selectedTab == 0) {
                if (config.hasCustomAccountOrder) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.qe_custom_order_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    viewModel.updateQuickEntryConfig {
                                        copy(hasCustomAccountOrder = false, accountOrderKeys = emptyList())
                                    }
                                }) {
                                    Text(stringResource(R.string.qe_use_global_sort), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                itemsIndexed(orderedAccounts, key = { _, acc -> acc.id }) { index, acc ->
                    val stableKey = QuickEntryConfig.accountStableKey(acc)
                    val isChecked = QuickEntryFilterEngine.isAccountAllowed(acc, config)
                    val isDefault = config.defaultAccountKey == stableKey
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(
                            1.dp,
                            if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    if (!checked && !QuickEntryFilterEngine.canHideAccount(acc, accounts, config)) {
                                        viewModel.showMessage(LanguageService.getLocalizedString(context, R.string.qe_keep_one_account))
                                    } else {
                                        viewModel.updateQuickEntryConfig {
                                            val nextHidden = hiddenAccountKeys.toMutableSet()
                                            val nextKnown = knownAccountKeys.toMutableSet()
                                            if (checked) {
                                                nextHidden.remove(stableKey)
                                                nextKnown.add(stableKey)
                                            } else {
                                                nextHidden.add(stableKey)
                                            }
                                            copy(hiddenAccountKeys = nextHidden, knownAccountKeys = nextKnown)
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("qe_account_check_${acc.id}")
                            )
                            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                                Text(
                                    text = acc.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isDefault) stringResource(R.string.qe_default_badge, acc.group) else acc.group,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    viewModel.updateQuickEntryConfig {
                                        copy(defaultAccountKey = if (isDefault) "" else stableKey)
                                    }
                                },
                                enabled = isChecked
                            ) {
                                Icon(
                                    imageVector = if (isDefault) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = stringResource(R.string.qe_set_default_account),
                                    tint = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                enabled = index > 0,
                                onClick = {
                                    val list = orderedAccounts.map { QuickEntryConfig.accountStableKey(it) }.toMutableList()
                                    val item = list.removeAt(index)
                                    list.add(index - 1, item)
                                    viewModel.updateQuickEntryConfig {
                                        copy(hasCustomAccountOrder = true, accountOrderKeys = list)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = stringResource(R.string.action_move_up), modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                enabled = index < orderedAccounts.lastIndex,
                                onClick = {
                                    val list = orderedAccounts.map { QuickEntryConfig.accountStableKey(it) }.toMutableList()
                                    val item = list.removeAt(index)
                                    list.add(index + 1, item)
                                    viewModel.updateQuickEntryConfig {
                                        copy(hasCustomAccountOrder = true, accountOrderKeys = list)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.action_move_down), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            } else {
                val catType = if (selectedTab == 1) "EXPENSE" else "INCOME"
                val catsList = if (selectedTab == 1) orderedExpenseCats else orderedIncomeCats
                val defaultCat = if (selectedTab == 1) config.defaultExpenseCategory else config.defaultIncomeCategory

                itemsIndexed(catsList, key = { _, cat -> "${cat.type}|${cat.name}" }) { index, cat ->
                    val catKey = QuickEntryConfig.categoryKey(cat.name)
                    val isChecked = QuickEntryFilterEngine.isCategoryAllowed(catType, cat, config)
                    val isDefault = defaultCat.equals(cat.name, ignoreCase = true)
                    val isExpanded = "${catType}|${cat.name}" in expandedParents

                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(
                            1.dp,
                            if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { checked ->
                                        if (!checked && !QuickEntryFilterEngine.canHideCategory(catType, cat, catsList, config)) {
                                            val localizedType = LanguageService.getLocalizedString(
                                                context,
                                                if (catType == "INCOME") R.string.type_income else R.string.type_expense
                                            )
                                            viewModel.showMessage(LanguageService.getLocalizedString(context, R.string.qe_keep_one_cat, localizedType))
                                        } else {
                                            viewModel.updateQuickEntryConfig {
                                                if (catType == "INCOME") {
                                                    val nextH = hiddenIncomeCategories.toMutableSet()
                                                    val nextK = knownIncomeCategories.toMutableSet()
                                                    if (checked) { nextH.remove(catKey); nextK.add(catKey) } else nextH.add(catKey)
                                                    copy(hiddenIncomeCategories = nextH, knownIncomeCategories = nextK)
                                                } else {
                                                    val nextH = hiddenExpenseCategories.toMutableSet()
                                                    val nextK = knownExpenseCategories.toMutableSet()
                                                    if (checked) { nextH.remove(catKey); nextK.add(catKey) } else nextH.add(catKey)
                                                    copy(hiddenExpenseCategories = nextH, knownExpenseCategories = nextK)
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("qe_cat_check_${catType.lowercase()}_${catKey}")
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = cat.subcategories.isNotEmpty()) {
                                            val expKey = "${catType}|${cat.name}"
                                            expandedParents = if (isExpanded) expandedParents - expKey else expandedParents + expKey
                                        }
                                ) {
                                    Text(
                                        text = cat.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subsCountText = pluralStringResource(
                                        R.plurals.count_subcategories,
                                        cat.subcategories.size,
                                        cat.subcategories.size
                                    )
                                    val defaultSuffix = stringResource(R.string.qe_default_suffix)
                                    Text(
                                        text = if (isDefault) "$subsCountText$defaultSuffix" else subsCountText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    enabled = isChecked,
                                    onClick = {
                                        viewModel.updateQuickEntryConfig {
                                            if (catType == "INCOME") {
                                                copy(defaultIncomeCategory = if (isDefault) "" else cat.name)
                                            } else {
                                                copy(defaultExpenseCategory = if (isDefault) "" else cat.name)
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isDefault) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = stringResource(R.string.qe_set_default_cat),
                                        tint = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    enabled = index > 0,
                                    onClick = {
                                        val list = catsList.map { it.name }.toMutableList()
                                        val item = list.removeAt(index)
                                        list.add(index - 1, item)
                                        viewModel.updateQuickEntryConfig {
                                            if (catType == "INCOME") copy(incomeCategoryOrder = list)
                                            else copy(expenseCategoryOrder = list)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = stringResource(R.string.action_move_up), modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    enabled = index < catsList.lastIndex,
                                    onClick = {
                                        val list = catsList.map { it.name }.toMutableList()
                                        val item = list.removeAt(index)
                                        list.add(index + 1, item)
                                        viewModel.updateQuickEntryConfig {
                                            if (catType == "INCOME") copy(incomeCategoryOrder = list)
                                            else copy(expenseCategoryOrder = list)
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.action_move_down), modifier = Modifier.size(18.dp))
                                }
                                if (cat.subcategories.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            val expKey = "${catType}|${cat.name}"
                                            expandedParents = if (isExpanded) expandedParents - expKey else expandedParents + expKey
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = stringResource(R.string.qe_toggle_subs)
                                        )
                                    }
                                }
                            }

                            if (isExpanded && cat.subcategories.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                val parentOrderKey = QuickEntryConfig.parentSubOrderKey(catType, cat.name)
                                val subOrder = config.subcategoryOrders[parentOrderKey].orEmpty()
                                val subIdxMap = subOrder.withIndex().associate { (i, s) -> QuickEntryConfig.categoryKey(s) to i }
                                val orderedSubs = if (subIdxMap.isEmpty()) cat.subcategories
                                else cat.subcategories.sortedBy { subIdxMap[QuickEntryConfig.categoryKey(it.name)] ?: Int.MAX_VALUE }

                                orderedSubs.forEachIndexed { sIdx, sub ->
                                    val subKey = QuickEntryConfig.subcategoryKey(catType, cat.name, sub.name)
                                    val subChecked = QuickEntryFilterEngine.isSubcategoryAllowed(catType, cat.name, sub.name, sub.isHidden, config)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 24.dp, top = 2.dp, bottom = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = subChecked,
                                            enabled = isChecked,
                                            onCheckedChange = { checked ->
                                                viewModel.updateQuickEntryConfig {
                                                    val nextH = hiddenSubcategories.toMutableSet()
                                                    val nextK = knownSubcategories.toMutableSet()
                                                    if (checked) { nextH.remove(subKey); nextK.add(subKey) } else nextH.add(subKey)
                                                    copy(hiddenSubcategories = nextH, knownSubcategories = nextK)
                                                }
                                            }
                                        )
                                        Text(
                                            text = sub.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        IconButton(
                                            enabled = sIdx > 0,
                                            onClick = {
                                                val list = orderedSubs.map { it.name }.toMutableList()
                                                val item = list.removeAt(sIdx)
                                                list.add(sIdx - 1, item)
                                                viewModel.updateQuickEntryConfig {
                                                    copy(subcategoryOrders = subcategoryOrders + (parentOrderKey to list))
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Default.ArrowUpward, contentDescription = stringResource(R.string.action_move_up), modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(
                                            enabled = sIdx < orderedSubs.lastIndex,
                                            onClick = {
                                                val list = orderedSubs.map { it.name }.toMutableList()
                                                val item = list.removeAt(sIdx)
                                                list.add(sIdx + 1, item)
                                                viewModel.updateQuickEntryConfig {
                                                    copy(subcategoryOrders = subcategoryOrders + (parentOrderKey to list))
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Default.ArrowDownward, contentDescription = stringResource(R.string.action_move_down), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
