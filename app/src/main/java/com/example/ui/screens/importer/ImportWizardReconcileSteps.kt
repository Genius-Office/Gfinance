package com.example.ui.screens.importer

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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.CustomCategoryEntity
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.domain.importer.*
import com.example.ui.theme.*
import java.util.Locale

// =============================================================================
// STAGE 4: INTERACTIVE ACCOUNT, CATEGORY & SUBCATEGORY RECONCILIATION
// =============================================================================

@Composable
internal fun ImportReconcileStageContent(
    reconciliation: ReconciliationState,
    existingAccounts: List<AccountEntity>,
    existingCustomCategories: List<CustomCategoryEntity>,
    onUpdateReconciliation: (ReconciliationState) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    var selectedTab by remember { mutableIntStateOf(0) }
    val expTree = remember(existingCustomCategories) {
        ImportReconciliationEngine.getExistingCategoryTree("EXPENSE", existingCustomCategories)
    }
    val incTree = remember(existingCustomCategories) {
        ImportReconciliationEngine.getExistingCategoryTree("INCOME", existingCustomCategories)
    }

    val tabs = listOf(
        stringResource(R.string.import_reconcile_accounts_tab, reconciliation.accounts.size),
        stringResource(R.string.import_reconcile_exp_tab, reconciliation.expenseCategories.size),
        stringResource(R.string.import_reconcile_inc_tab, reconciliation.incomeCategories.size)
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // Currency normalization summary pill
        if (reconciliation.currencies.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.CurrencyExchange, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(
                        text = "${stringResource(R.string.import_currencies_label)} " + reconciliation.currencies.joinToString(" • ") { "${it.normalizedCode} (${it.transactionCount})" },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Category & Account Tab Strip
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.surface,
            contentColor = colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    modifier = Modifier.testTag("reconcile_tab_$idx"),
                    text = {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (selectedTab) {
            0 -> {
                if (reconciliation.accounts.isEmpty()) {
                    EmptyReconcileHint(stringResource(R.string.import_no_ext_accounts))
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(reconciliation.accounts, key = { it.sourceKey }) { item ->
                            AccountReconciliationCard(
                                item = item,
                                existingAccounts = existingAccounts,
                                onUpdate = { updated ->
                                    onUpdateReconciliation(
                                        reconciliation.copy(
                                            accounts = reconciliation.accounts.map {
                                                if (it.sourceKey == updated.sourceKey) updated else it
                                            }
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }

            1 -> {
                CategoryAndSubcategoryReconcileList(
                    isIncome = false,
                    typeLabel = stringResource(R.string.type_expense),
                    categories = reconciliation.expenseCategories,
                    subcategories = reconciliation.expenseSubcategories,
                    existingTree = expTree,
                    onUpdateCategory = { updated ->
                        onUpdateReconciliation(
                            reconciliation.copy(
                                expenseCategories = reconciliation.expenseCategories.map {
                                    if (it.sourceKey == updated.sourceKey) updated else it
                                }
                            )
                        )
                    },
                    onUpdateSubcategory = { updated ->
                        onUpdateReconciliation(
                            reconciliation.copy(
                                expenseSubcategories = reconciliation.expenseSubcategories.map {
                                    if (it.sourceKey == updated.sourceKey) updated else it
                                }
                            )
                        )
                    }
                )
            }

            2 -> {
                CategoryAndSubcategoryReconcileList(
                    isIncome = true,
                    typeLabel = stringResource(R.string.type_income),
                    categories = reconciliation.incomeCategories,
                    subcategories = reconciliation.incomeSubcategories,
                    existingTree = incTree,
                    onUpdateCategory = { updated ->
                        onUpdateReconciliation(
                            reconciliation.copy(
                                incomeCategories = reconciliation.incomeCategories.map {
                                    if (it.sourceKey == updated.sourceKey) updated else it
                                }
                            )
                        )
                    },
                    onUpdateSubcategory = { updated ->
                        onUpdateReconciliation(
                            reconciliation.copy(
                                incomeSubcategories = reconciliation.incomeSubcategories.map {
                                    if (it.sourceKey == updated.sourceKey) updated else it
                                }
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun EmptyReconcileHint(message: String) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = message, color = colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}

@Composable
private fun AccountReconciliationCard(
    item: AccountReconciliationItem,
    existingAccounts: List<AccountEntity>,
    onUpdate: (AccountReconciliationItem) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var showExistingDropdown by remember { mutableStateOf(false) }

    val selectedExisting = existingAccounts.firstOrNull { it.id == item.selectedExistingAccountId }
    val presetGroups = listOf("Banks", "Mobile Money", "Cash", "Savings", "Investments")
    val presetTypes = listOf("CHECKING", "SAVINGS", "CASH", "INVESTMENT", "CREDIT")

    Card(
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        border = BorderStroke(1.dp, financeColors.cardBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row: Imported account name + count + match confidence
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.sourceName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${pluralStringResource(R.plurals.count_entries, item.transactionCount, item.transactionCount)} • ${item.sourceCurrency}${if (item.matchReason.isNotBlank()) " • ${item.matchReason}" else ""}",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                ConfidenceBadge(score = item.matchConfidence)
            }

            // Action chips: Use Existing | Create New | Skip (horizontally scrollable so 360dp screens never clip)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AccountReconciliationAction.values().forEach { act ->
                    val enabled = act != AccountReconciliationAction.USE_EXISTING || existingAccounts.isNotEmpty()
                    val selected = item.action == act
                    val actLabel = when (act) {
                        AccountReconciliationAction.USE_EXISTING -> stringResource(R.string.import_match_label)
                        AccountReconciliationAction.CREATE_NEW -> stringResource(R.string.action_add)
                        AccountReconciliationAction.SKIP -> stringResource(R.string.action_skip)
                    }
                    FilterChip(
                        selected = selected,
                        enabled = enabled,
                        onClick = {
                            val defaultId = if (act == AccountReconciliationAction.USE_EXISTING) {
                                item.selectedExistingAccountId ?: item.suggestedExistingAccountId ?: existingAccounts.firstOrNull()?.id
                            } else item.selectedExistingAccountId
                            onUpdate(item.copy(action = act, selectedExistingAccountId = defaultId))
                        },
                        label = {
                            Text(
                                text = actLabel,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colorScheme.primaryContainer,
                            selectedLabelColor = colorScheme.onPrimaryContainer
                        )
                    )
                }
            }

            when (item.action) {
                AccountReconciliationAction.USE_EXISTING -> {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showExistingDropdown = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = selectedExisting?.let { "${it.name} (${it.group} • ${it.currency})" }
                                        ?: stringResource(R.string.set_de_choose_default_acc),
                                    fontSize = 12.5.sp,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = colorScheme.primary)
                            }
                        }

                        DropdownMenu(
                            expanded = showExistingDropdown,
                            onDismissRequest = { showExistingDropdown = false }
                        ) {
                            val suggestedSuffix = " ${stringResource(R.string.import_suggested_badge)}"
                            existingAccounts.forEach { acc ->
                                val isSuggested = acc.id == item.suggestedExistingAccountId
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = acc.name + if (isSuggested) suggestedSuffix else "",
                                                fontWeight = if (isSuggested) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 13.sp
                                            )
                                            Text(
                                                text = "${acc.group} • ${acc.type} • ${acc.currency} (${CurrencyService.format(acc.currentBalance, acc.currency)})",
                                                fontSize = 11.sp,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        onUpdate(item.copy(selectedExistingAccountId = acc.id))
                                        showExistingDropdown = false
                                    }
                                )
                            }
                        }
                    }
                }

                AccountReconciliationAction.CREATE_NEW -> {
                    OutlinedTextField(
                        value = item.newAccountName,
                        onValueChange = { onUpdate(item.copy(newAccountName = it)) },
                        label = { Text(stringResource(R.string.import_new_acc_name), fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presetGroups.forEach { grp ->
                            val grpLabel = when (grp) {
                                "Banks" -> stringResource(R.string.entry_group_banks)
                                "Mobile Money" -> stringResource(R.string.entry_group_network)
                                "Cash" -> stringResource(R.string.entry_group_in_hand)
                                "Savings" -> stringResource(R.string.entry_group_savings)
                                "Investments" -> stringResource(R.string.entry_group_investments)
                                else -> grp
                            }
                            FilterChip(
                                selected = item.newAccountGroup == grp,
                                onClick = { onUpdate(item.copy(newAccountGroup = grp)) },
                                label = { Text(grpLabel, fontSize = 10.5.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            presetTypes.forEach { t ->
                                FilterChip(
                                    selected = item.newAccountType == t,
                                    onClick = { onUpdate(item.copy(newAccountType = t)) },
                                    label = { Text(t, fontSize = 10.sp) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = item.newAccountCurrency,
                            onValueChange = { onUpdate(item.copy(newAccountCurrency = it.uppercase(Locale.ROOT).take(3))) },
                            label = { Text(stringResource(R.string.set_curr_tab_currencies), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            modifier = Modifier.width(88.dp),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
                        )
                    }
                }

                AccountReconciliationAction.SKIP -> {
                    Text(
                        text = stringResource(R.string.import_skip_acc_warn, item.transactionCount, item.sourceName),
                        fontSize = 11.5.sp,
                        color = financeColors.warning
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryAndSubcategoryReconcileList(
    isIncome: Boolean,
    typeLabel: String,
    categories: List<CategoryReconciliationItem>,
    subcategories: List<SubcategoryReconciliationItem>,
    existingTree: Map<String, List<String>>,
    onUpdateCategory: (CategoryReconciliationItem) -> Unit,
    onUpdateSubcategory: (SubcategoryReconciliationItem) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    if (categories.isEmpty()) {
        EmptyReconcileHint(stringResource(R.string.import_no_cats_detected, typeLabel))
        return
    }

    val existingCatNames = remember(existingTree) { existingTree.keys.toList() }
    val subsByParentKey = remember(subcategories) { subcategories.groupBy { it.parentSourceKey } }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(categories, key = { "${it.categoryType}_${it.sourceKey}" }) { catItem ->
            var showCatDropdown by remember { mutableStateOf(false) }
            val childSubs = subsByParentKey[catItem.sourceKey].orEmpty()

            val resolvedParentName = when (catItem.action) {
                CategoryReconciliationAction.USE_EXISTING -> catItem.selectedExistingCategoryName ?: catItem.sourceName
                CategoryReconciliationAction.CREATE_NEW -> catItem.newCategoryName.ifBlank { catItem.sourceName }
                else -> catItem.sourceName
            }
            val existingSubsForParent = existingTree.entries
                .firstOrNull { it.key.equals(resolvedParentName, ignoreCase = true) }
                ?.value
                .orEmpty()

            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = catItem.sourceName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(typeLabel)
                                    append(" • ")
                                    append(pluralStringResource(R.plurals.count_entries, catItem.transactionCount, catItem.transactionCount))
                                    if (childSubs.isNotEmpty()) {
                                        append(" • ")
                                        append(pluralStringResource(R.plurals.count_subcategories, childSubs.size, childSubs.size))
                                    }
                                },
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        ConfidenceBadge(score = catItem.matchConfidence)
                    }

                    // Action chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CategoryReconciliationAction.values().forEach { act ->
                            val selected = catItem.action == act
                            val actLabel = when (act) {
                                CategoryReconciliationAction.USE_EXISTING -> stringResource(R.string.import_match_label)
                                CategoryReconciliationAction.CREATE_NEW -> stringResource(R.string.action_add)
                                CategoryReconciliationAction.UNASSIGNED -> stringResource(R.string.label_unassigned)
                                CategoryReconciliationAction.SKIP -> stringResource(R.string.action_skip)
                            }
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val target = if (act == CategoryReconciliationAction.USE_EXISTING) {
                                        catItem.selectedExistingCategoryName
                                            ?: catItem.suggestedExistingCategoryName
                                            ?: existingCatNames.firstOrNull()
                                    } else catItem.selectedExistingCategoryName
                                    onUpdateCategory(catItem.copy(action = act, selectedExistingCategoryName = target))
                                },
                                label = { Text(actLabel, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colorScheme.primaryContainer,
                                    selectedLabelColor = colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }

                    when (catItem.action) {
                        CategoryReconciliationAction.USE_EXISTING -> {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { showCatDropdown = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = catItem.selectedExistingCategoryName ?: stringResource(R.string.set_de_choose_default_cat),
                                            fontSize = 12.5.sp,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = colorScheme.primary)
                                    }
                                }
                                DropdownMenu(
                                    expanded = showCatDropdown,
                                    onDismissRequest = { showCatDropdown = false }
                                ) {
                                    val suggestedSuffix = " ${stringResource(R.string.import_suggested_badge)}"
                                    existingCatNames.forEach { name ->
                                        val isSugg = name.equals(catItem.suggestedExistingCategoryName, ignoreCase = true)
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = name + if (isSugg) suggestedSuffix else "",
                                                    fontWeight = if (isSugg) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 13.sp
                                                )
                                            },
                                            onClick = {
                                                onUpdateCategory(catItem.copy(selectedExistingCategoryName = name))
                                                showCatDropdown = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        CategoryReconciliationAction.CREATE_NEW -> {
                            OutlinedTextField(
                                value = catItem.newCategoryName,
                                onValueChange = { onUpdateCategory(catItem.copy(newCategoryName = it)) },
                                label = { Text(stringResource(R.string.import_new_cat_name, typeLabel), fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                            )
                        }

                        CategoryReconciliationAction.UNASSIGNED -> {
                            Text(
                                text = "${stringResource(R.string.label_unassigned)} → ${stringResource(if (isIncome) R.string.home_other_revenue else R.string.home_other_expense)}",
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }

                        CategoryReconciliationAction.SKIP -> {
                            Text(
                                text = stringResource(R.string.import_skip_cat_warn, catItem.transactionCount, catItem.sourceName),
                                fontSize = 11.5.sp,
                                color = financeColors.warning
                            )
                        }
                    }

                    // Nested Subcategories Reconciliation under this parent category
                    if (childSubs.isNotEmpty() && catItem.action != CategoryReconciliationAction.SKIP) {
                        HorizontalDivider(color = financeColors.cardBorder)
                        Text(
                            text = stringResource(R.string.import_subs_under, resolvedParentName),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        childSubs.forEach { subItem ->
                            SubcategoryReconcileRow(
                                subItem = subItem,
                                existingSubsForParent = existingSubsForParent,
                                onUpdate = onUpdateSubcategory
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubcategoryReconcileRow(
    subItem: SubcategoryReconciliationItem,
    existingSubsForParent: List<String>,
    onUpdate: (SubcategoryReconciliationItem) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var showSubDropdown by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "↳ ${subItem.sourceName} (${subItem.transactionCount})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        CategoryReconciliationAction.USE_EXISTING to stringResource(R.string.import_match_label),
                        CategoryReconciliationAction.CREATE_NEW to stringResource(R.string.action_add),
                        CategoryReconciliationAction.UNASSIGNED to stringResource(R.string.label_unassigned)
                    ).forEach { (act, lbl) ->
                        val enabled = act != CategoryReconciliationAction.USE_EXISTING || existingSubsForParent.isNotEmpty()
                        val selected = subItem.action == act
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (selected) colorScheme.primary else colorScheme.surface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = enabled) {
                                    val defSub = if (act == CategoryReconciliationAction.USE_EXISTING) {
                                        subItem.selectedExistingSubcategoryName
                                            ?: subItem.suggestedExistingSubcategoryName
                                            ?: existingSubsForParent.firstOrNull()
                                    } else subItem.selectedExistingSubcategoryName
                                    onUpdate(subItem.copy(action = act, selectedExistingSubcategoryName = defSub))
                                }
                        ) {
                            Text(
                                text = lbl,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) colorScheme.onPrimary else if (enabled) colorScheme.onSurface else colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            when (subItem.action) {
                CategoryReconciliationAction.USE_EXISTING -> {
                    Box {
                        OutlinedButton(
                            onClick = { showSubDropdown = true },
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = subItem.selectedExistingSubcategoryName ?: stringResource(R.string.import_pick_sub),
                                    fontSize = 11.5.sp,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                        DropdownMenu(expanded = showSubDropdown, onDismissRequest = { showSubDropdown = false }) {
                            existingSubsForParent.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s, fontSize = 12.sp) },
                                    onClick = {
                                        onUpdate(subItem.copy(selectedExistingSubcategoryName = s))
                                        showSubDropdown = false
                                    }
                                )
                            }
                        }
                    }
                }
                CategoryReconciliationAction.CREATE_NEW -> {
                    OutlinedTextField(
                        value = subItem.newSubcategoryName,
                        onValueChange = { onUpdate(subItem.copy(newSubcategoryName = it)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
                        placeholder = { Text(stringResource(R.string.import_sub_name_hint), fontSize = 11.sp) }
                    )
                }
                else -> {}
            }
        }
    }
}

@Composable
internal fun ConfidenceBadge(score: Int) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val (bg, fg, label) = when {
        score >= 90 -> Triple(financeColors.positiveContainer, financeColors.positive, stringResource(R.string.import_pct_match, score))
        score >= 65 -> Triple(financeColors.warningContainer, financeColors.warning, stringResource(R.string.import_pct_likely, score))
        else -> Triple(colorScheme.secondaryContainer, colorScheme.onSecondaryContainer, stringResource(R.string.action_add))
    }
    Surface(shape = RoundedCornerShape(6.dp), color = bg) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

// =============================================================================
// STAGE 5: VALIDATE & DEDUPLICATE
// =============================================================================

@Composable
internal fun ImportValidateStageContent(
    drafts: List<ImportTransactionDraft>,
    onUpdateDrafts: (List<ImportTransactionDraft>) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    var filterMode by remember { mutableStateOf("ALL") }
    val errorCount = remember(drafts) { drafts.count { it.hasBlockingError } }
    val warningCount = remember(drafts) { drafts.count { !it.hasBlockingError && it.hasWarning } }
    val dupCount = remember(drafts) { drafts.count { it.duplicateStatus != DuplicateStatus.NEW } }
    val readyCount = remember(drafts) { drafts.count { it.isIncluded && !it.hasBlockingError } }

    val filtered = remember(drafts, filterMode) {
        when (filterMode) {
            "ERRORS" -> drafts.filter { it.hasBlockingError }
            "WARNINGS" -> drafts.filter { !it.hasBlockingError && it.hasWarning }
            "DUPLICATES" -> drafts.filter { it.duplicateStatus != DuplicateStatus.NEW }
            "SKIPPED" -> drafts.filter { !it.isIncluded }
            else -> drafts
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // KPI Summary Row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ValidationStatChip(stringResource(R.string.import_ready_label), readyCount, financeColors.positiveContainer, financeColors.positive, Modifier.weight(1f))
            ValidationStatChip(stringResource(R.string.import_errors_label), errorCount, colorScheme.errorContainer, colorScheme.onErrorContainer, Modifier.weight(1f))
            ValidationStatChip(stringResource(R.string.import_warnings_label), warningCount, financeColors.warningContainer, financeColors.warning, Modifier.weight(1f))
            ValidationStatChip(stringResource(R.string.import_duplicates_label), dupCount, colorScheme.secondaryContainer, colorScheme.onSecondaryContainer, Modifier.weight(1f))
        }

        // Quick Bulk Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onUpdateDrafts(drafts.map { d ->
                        if (d.duplicateStatus != DuplicateStatus.NEW) d.copy(isIncluded = false) else d
                    })
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(stringResource(R.string.import_skip_all_dups), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = {
                    onUpdateDrafts(drafts.map { d ->
                        if (d.amount <= 0.0 || d.isSampleRow) d.copy(isIncluded = false) else d
                    })
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(stringResource(R.string.import_skip_zero_sample), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = {
                    onUpdateDrafts(drafts.map { d ->
                        if (!d.hasBlockingError && !d.isSampleRow && d.amount > 0.0) d.copy(isIncluded = true) else d
                    })
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(stringResource(R.string.import_include_all_valid), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "ALL" to stringResource(R.string.import_all_count, drafts.size),
                "ERRORS" to stringResource(R.string.import_errors_count, errorCount),
                "WARNINGS" to stringResource(R.string.import_warnings_count, warningCount),
                "DUPLICATES" to stringResource(R.string.import_dups_count, dupCount),
                "SKIPPED" to stringResource(R.string.import_skipped_count, drafts.count { !it.isIncluded })
            ).forEach { (key, label) ->
                FilterChip(
                    selected = filterMode == key,
                    onClick = { filterMode = key },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
        }

        // Paginated-friendly LazyColumn (display up to 300 in list with notice for huge datasets)
        val displayRows = remember(filtered) { filtered.take(300) }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(displayRows, key = { it.draftId }) { draft ->
                val localizedType = localizedDraftTypeLabel(draft.type)
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            draft.hasBlockingError -> colorScheme.errorContainer.copy(alpha = 0.45f)
                            draft.duplicateStatus != DuplicateStatus.NEW -> financeColors.warningContainer.copy(alpha = 0.55f)
                            else -> colorScheme.surface
                        }
                    ),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = draft.isIncluded,
                            enabled = !draft.hasBlockingError,
                            onCheckedChange = { checked ->
                                onUpdateDrafts(drafts.map { if (it.draftId == draft.draftId) it.copy(isIncluded = checked) else it })
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "#${draft.sourceRowNumber} • ${draft.title}",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = CurrencyService.format(draft.amount, draft.currency),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = when (draft.type) {
                                        "INCOME" -> financeColors.income
                                        "TRANSFER" -> financeColors.transfer
                                        else -> financeColors.expense
                                    }
                                )
                            }
                            Text(
                                text = "${LanguageService.formatLocalizedDate(draft.dateMillis, "dd MMM yyyy")} • $localizedType • ${draft.sourceAccountName}",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            draft.issues.forEach { issue ->
                                Text(
                                    text = "• ${issue.message}",
                                    fontSize = 10.5.sp,
                                    color = when (issue.severity) {
                                        ValidationSeverity.BLOCKING_ERROR -> colorScheme.error
                                        ValidationSeverity.WARNING -> financeColors.warning
                                        ValidationSeverity.INFO -> colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
            if (filtered.size > 300) {
                item {
                    Text(
                        text = stringResource(R.string.import_showing_first, filtered.size),
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun localizedDraftTypeLabel(type: String): String = when (type) {
    "INCOME" -> stringResource(R.string.type_income)
    "TRANSFER" -> stringResource(R.string.type_transfer)
    else -> stringResource(R.string.type_expense)
}

@Composable
private fun ValidationStatChip(
    label: String,
    count: Int,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(shape = RoundedCornerShape(8.dp), color = bg, modifier = modifier) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = count.toString(), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = fg, maxLines = 1)
            Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// =============================================================================
// STAGE 6: PREVIEW, SEARCH, BULK ASSIGN & INLINE ROW EDITOR
// =============================================================================

@Composable
internal fun ImportPreviewStageContent(
    drafts: List<ImportTransactionDraft>,
    reconciliation: ReconciliationState,
    existingAccounts: List<AccountEntity>,
    existingCustomCategories: List<CustomCategoryEntity>,
    onUpdateDrafts: (List<ImportTransactionDraft>) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    var searchQuery by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("ALL") }
    var editingDraft by remember { mutableStateOf<ImportTransactionDraft?>(null) }
    var showBulkAccountMenu by remember { mutableStateOf(false) }

    val filtered = remember(drafts, searchQuery, typeFilter) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        drafts.filter { d ->
            val typeOk = when (typeFilter) {
                "EXPENSE" -> d.type == "EXPENSE"
                "INCOME" -> d.type == "INCOME"
                "TRANSFER" -> d.type == "TRANSFER"
                "FLAGGED" -> d.hasBlockingError || d.hasWarning || d.duplicateStatus != DuplicateStatus.NEW
                else -> true
            }
            val queryOk = q.isEmpty() ||
                d.title.lowercase(Locale.ROOT).contains(q) ||
                d.sourceAccountName.lowercase(Locale.ROOT).contains(q) ||
                d.sourceCategoryName.lowercase(Locale.ROOT).contains(q) ||
                d.sourceSubcategoryName.lowercase(Locale.ROOT).contains(q) ||
                d.notes.lowercase(Locale.ROOT).contains(q)
            typeOk && queryOk
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.import_search_records_hint), fontSize = 12.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.action_clear), modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                "ALL" to stringResource(R.string.entry_group_all),
                "EXPENSE" to stringResource(R.string.type_expenses),
                "INCOME" to stringResource(R.string.type_income),
                "TRANSFER" to stringResource(R.string.type_transfer),
                "FLAGGED" to stringResource(R.string.import_flagged_label)
            ).forEach { (k, lbl) ->
                FilterChip(
                    selected = typeFilter == k,
                    onClick = { typeFilter = k },
                    label = { Text(lbl, fontSize = 11.sp) }
                )
            }

            if (existingAccounts.isNotEmpty() && filtered.isNotEmpty()) {
                Box {
                    AssistChip(
                        onClick = { showBulkAccountMenu = true },
                        label = { Text(stringResource(R.string.import_bulk_assign_acc, filtered.size), fontSize = 11.sp) },
                        leadingIcon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    )
                    DropdownMenu(expanded = showBulkAccountMenu, onDismissRequest = { showBulkAccountMenu = false }) {
                        existingAccounts.forEach { acc ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.import_set_account_to, acc.name, acc.currency), fontSize = 12.5.sp) },
                                onClick = {
                                    val ids = filtered.map { it.draftId }.toSet()
                                    onUpdateDrafts(drafts.map { d ->
                                        if (d.draftId in ids) d.copy(overrideAccountId = acc.id, sourceAccountName = acc.name) else d
                                    })
                                    showBulkAccountMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = stringResource(
                R.string.import_tap_edit_inline,
                minOf(filtered.size, 250),
                filtered.size,
                drafts.count { it.isIncluded }
            ),
            fontSize = 11.sp,
            color = colorScheme.onSurfaceVariant
        )

        val noAccountLabel = stringResource(R.string.import_no_account)
        val displayRows = remember(filtered) { filtered.take(250) }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(displayRows, key = { it.draftId }) { draft ->
                val (finalCat, finalSub) = ImportReconciliationEngine.resolveFinalCategoryAndSubcategory(draft, reconciliation)
                val targetAccName = draft.overrideAccountId?.let { id ->
                    existingAccounts.firstOrNull { it.id == id }?.name
                } ?: draft.sourceAccountName

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (draft.isIncluded) colorScheme.surface else colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { editingDraft = draft }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = draft.title,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (draft.isIncluded) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(LanguageService.formatLocalizedDate(draft.dateMillis, "dd MMM yyyy"))
                                    append(" • ")
                                    append(targetAccName.ifBlank { noAccountLabel })
                                    if (draft.type == "TRANSFER" && draft.sourceToAccountName.isNotBlank()) {
                                        append(" → ${draft.sourceToAccountName}")
                                    } else {
                                        append(" • $finalCat")
                                        if (finalSub.isNotBlank()) append(" / $finalSub")
                                    }
                                },
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = CurrencyService.format(draft.amount, draft.currency),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = when {
                                    !draft.isIncluded -> colorScheme.onSurfaceVariant
                                    draft.type == "INCOME" -> financeColors.income
                                    draft.type == "TRANSFER" -> financeColors.transfer
                                    else -> financeColors.expense
                                }
                            )
                            Text(
                                text = stringResource(if (draft.isIncluded) R.string.action_edit else R.string.import_skipped_label),
                                fontSize = 10.sp,
                                color = if (draft.isIncluded) colorScheme.primary else colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    // Inline Row Editor Dialog
    editingDraft?.let { target ->
        InlineDraftEditDialog(
            draft = target,
            reconciliation = reconciliation,
            existingAccounts = existingAccounts,
            existingCustomCategories = existingCustomCategories,
            onDismiss = { editingDraft = null },
            onSave = { edited ->
                onUpdateDrafts(drafts.map { if (it.draftId == edited.draftId) edited else it })
                editingDraft = null
            }
        )
    }
}

@Composable
private fun InlineDraftEditDialog(
    draft: ImportTransactionDraft,
    reconciliation: ReconciliationState,
    existingAccounts: List<AccountEntity>,
    existingCustomCategories: List<CustomCategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (ImportTransactionDraft) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val (initCat, initSub) = remember(draft) {
        ImportReconciliationEngine.resolveFinalCategoryAndSubcategory(draft, reconciliation)
    }
    var title by remember { mutableStateOf(draft.title) }
    var amountStr by remember { mutableStateOf(draft.amount.toString()) }
    var type by remember { mutableStateOf(draft.type) }
    var category by remember { mutableStateOf(initCat) }
    var subcategory by remember { mutableStateOf(initSub) }
    var notes by remember { mutableStateOf(draft.notes) }
    var included by remember { mutableStateOf(draft.isIncluded) }
    var overrideAccountId by remember { mutableStateOf(draft.overrideAccountId) }
    var showAccountMenu by remember { mutableStateOf(false) }

    val availableCats = remember(type, existingCustomCategories) {
        if (type == "INCOME") ImportReconciliationEngine.getExistingCategoryTree("INCOME", existingCustomCategories).keys.toList()
        else ImportReconciliationEngine.getExistingCategoryTree("EXPENSE", existingCustomCategories).keys.toList()
    }
    var showCatMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = { Text(stringResource(R.string.import_edit_entry_title, draft.sourceRowNumber), fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.import_include_in_import), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = colorScheme.onSurface)
                    Switch(checked = included, onCheckedChange = { included = it })
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("EXPENSE", "INCOME", "TRANSFER").forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(localizedDraftTypeLabel(t), fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.import_title_desc_label)) },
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

                if (existingAccounts.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { showAccountMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            val accLabel = overrideAccountId?.let { id -> existingAccounts.firstOrNull { it.id == id }?.name }
                                ?: stringResource(
                                    R.string.import_mapped_val,
                                    draft.sourceAccountName.ifBlank { stringResource(R.string.label_general) }
                                )
                            Text(accLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DropdownMenu(expanded = showAccountMenu, onDismissRequest = { showAccountMenu = false }) {
                            existingAccounts.forEach { acc ->
                                DropdownMenuItem(
                                    text = { Text("${acc.name} (${acc.currency})") },
                                    onClick = {
                                        overrideAccountId = acc.id
                                        showAccountMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (type != "TRANSFER") {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = category,
                            onValueChange = { category = it },
                            label = { Text(stringResource(R.string.label_category)) },
                            trailingIcon = {
                                IconButton(onClick = { showCatMenu = true }) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.label_category))
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        DropdownMenu(expanded = showCatMenu, onDismissRequest = { showCatMenu = false }) {
                            availableCats.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text(c) },
                                    onClick = {
                                        category = c
                                        showCatMenu = false
                                    }
                                )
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
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.label_notes)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = ImportNormalizer.parseAmount(amountStr)?.let { kotlin.math.abs(it) } ?: draft.amount
                    onSave(
                        draft.copy(
                            title = title.trim().ifBlank { draft.title },
                            amount = amt,
                            type = type,
                            overrideAccountId = overrideAccountId,
                            overrideCategoryName = category.trim().takeIf { it.isNotBlank() },
                            overrideSubcategoryName = subcategory.trim(),
                            notes = notes.trim(),
                            isIncluded = included
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite)
            ) {
                Text(stringResource(R.string.action_save_changes), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
