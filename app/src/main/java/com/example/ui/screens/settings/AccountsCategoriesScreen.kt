package com.example.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.local.AccountEntity
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.domain.catalog.AccountSortMode
import com.example.domain.catalog.AccountsCategoriesManager
import com.example.domain.catalog.AffectedLinkPolicy
import com.example.domain.catalog.CatalogCategoryItem
import com.example.domain.catalog.CatalogIconOption
import com.example.domain.catalog.CatalogPalette
import com.example.domain.catalog.CatalogSubcategoryItem
import com.example.domain.catalog.DeletionImpactPreview
import com.example.domain.catalog.MergePreview
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountsCategoriesScreen(
    viewModel: FinanceViewModel,
    initialTab: Int = 0, // 0 = Accounts, 1 = Expense Categories, 2 = Income Categories
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val accounts by viewModel.accounts.collectAsState()
    val accountSortMode by viewModel.accountSortMode.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val expenseCategories by viewModel.expenseCatalogCategories.collectAsState()
    val incomeCategories by viewModel.incomeCatalogCategories.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var expandedCategories by remember { mutableStateOf(setOf<String>()) }

    // Multi-select state
    var isMultiSelectMode by remember { mutableStateOf(false) }
    var selectedAccountIds by remember { mutableStateOf(setOf<Long>()) }
    var selectedCategoryNames by remember { mutableStateOf(setOf<String>()) }

    // Dialog states
    var showAddDialog by remember { mutableStateOf(false) }
    var accountToEdit by remember { mutableStateOf<AccountEntity?>(null) }
    var categoryToEdit by remember { mutableStateOf<CatalogCategoryItem?>(null) }
    var subToEdit by remember { mutableStateOf<CatalogSubcategoryItem?>(null) }
    var addSubParentCategory by remember { mutableStateOf<CatalogCategoryItem?>(null) }
    var subToMove by remember { mutableStateOf<CatalogSubcategoryItem?>(null) }

    // Delete preview dialog state
    var pendingAccountDelete by remember { mutableStateOf<Pair<AccountEntity, DeletionImpactPreview>?>(null) }
    var pendingCategoryDelete by remember { mutableStateOf<Pair<CatalogCategoryItem, DeletionImpactPreview>?>(null) }
    var pendingSubDelete by remember { mutableStateOf<Pair<CatalogSubcategoryItem, DeletionImpactPreview>?>(null) }

    // Merge dialog state
    var accountToMergeSource by remember { mutableStateOf<AccountEntity?>(null) }
    var categoryToMergeSource by remember { mutableStateOf<CatalogCategoryItem?>(null) }

    // Reset selection when switching tabs
    LaunchedEffect(selectedTab) {
        isMultiSelectMode = false
        selectedAccountIds = emptySet()
        selectedCategoryNames = emptySet()
    }

    // Entry count per account
    val accountEntryCounts = remember(transactions) {
        val counts = HashMap<Long, Int>()
        transactions.forEach { tx ->
            val touched = buildSet {
                tx.fromAccountId?.let { add(it) }
                tx.toAccountId?.let { add(it) }
                if (tx.fromAccountId == null && tx.toAccountId == null) {
                    tx.accountId?.let { add(it) }
                }
            }
            touched.forEach { id -> counts[id] = (counts[id] ?: 0) + 1 }
        }
        counts
    }

    val queryLower = searchQuery.trim().lowercase(Locale.ROOT)
    val isDragEnabled = queryLower.isBlank() && !isMultiSelectMode &&
        (selectedTab != 0 || accountSortMode == AccountSortMode.MY_ORDER)

    val displayedAccounts = remember(accounts, queryLower) {
        if (queryLower.isBlank()) accounts
        else accounts.filter {
            it.name.lowercase(Locale.ROOT).contains(queryLower) ||
                it.group.lowercase(Locale.ROOT).contains(queryLower) ||
                it.currency.lowercase(Locale.ROOT).contains(queryLower)
        }
    }

    val activeCategories = if (selectedTab == 1) expenseCategories else incomeCategories
    val activeCategoryType = if (selectedTab == 1) "EXPENSE" else "INCOME"

    val displayedCategories = remember(activeCategories, queryLower) {
        if (queryLower.isBlank()) activeCategories
        else activeCategories.filter { cat ->
            cat.name.lowercase(Locale.ROOT).contains(queryLower) ||
                cat.subcategories.any { it.name.lowercase(Locale.ROOT).contains(queryLower) }
        }
    }

    // Unused items (0 entries, not hidden, not protected)
    val unusedAccounts = remember(accounts, accountEntryCounts) {
        accounts.filter {
            !it.isHidden &&
                !AccountsCategoriesManager.isProtectedOthersAccount(it) &&
                (accountEntryCounts[it.id] ?: 0) == 0
        }
    }
    val unusedCategories = remember(activeCategories) {
        activeCategories.filter {
            !it.isHidden && !it.isProtectedOthers && !it.isProtectedFees && it.entryCount == 0
        }
    }

    val listState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .testTag("accounts_categories_screen")
    ) {
        // 3 Tabs: Accounts | Expense Categories | Income Categories
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.surface,
            contentColor = colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.testTag("catalog_tab_accounts"),
                text = {
                    Text(
                        stringResource(R.string.label_accounts),
                        fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 13.sp
                    )
                }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.testTag("catalog_tab_expense"),
                text = {
                    Text(
                        stringResource(R.string.type_expense),
                        fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 13.sp
                    )
                }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                modifier = Modifier.testTag("catalog_tab_income"),
                text = {
                    Text(
                        stringResource(R.string.type_income),
                        fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 13.sp
                    )
                }
            )
        }

        // Top Search + Add + Multi-select Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("catalog_search_input"),
                    placeholder = {
                        Text(
                            when (selectedTab) {
                                0 -> stringResource(R.string.ac_search_accounts)
                                1 -> stringResource(R.string.ac_search_expense_cats)
                                else -> stringResource(R.string.ac_search_income_cats)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 13.sp
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.action_clear_search), modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                FilledTonalIconButton(
                    onClick = {
                        isMultiSelectMode = !isMultiSelectMode
                        if (!isMultiSelectMode) {
                            selectedAccountIds = emptySet()
                            selectedCategoryNames = emptySet()
                        }
                    },
                    modifier = Modifier.testTag("catalog_multiselect_toggle")
                ) {
                    Icon(
                        imageVector = if (isMultiSelectMode) Icons.Default.Close else Icons.Default.Checklist,
                        contentDescription = stringResource(if (isMultiSelectMode) R.string.ac_exit_multiselect else R.string.action_select)
                    )
                }

                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier.testTag("catalog_add_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_add), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            // Multi-select batch action bar
            AnimatedVisibility(visible = isMultiSelectMode) {
                val count = if (selectedTab == 0) selectedAccountIds.size else selectedCategoryNames.size
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.ac_selected_count, count),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            color = colorScheme.onPrimaryContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                enabled = count > 0,
                                onClick = {
                                    if (selectedTab == 0) {
                                        viewModel.bulkSetAccountsHidden(selectedAccountIds, hidden = true)
                                        selectedAccountIds = emptySet()
                                    } else {
                                        viewModel.bulkSetCategoriesHidden(activeCategoryType, selectedCategoryNames, hidden = true)
                                        selectedCategoryNames = emptySet()
                                    }
                                    isMultiSelectMode = false
                                }
                            ) {
                                Text(stringResource(R.string.action_hide), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                enabled = count > 0,
                                onClick = {
                                    if (selectedTab == 0) {
                                        viewModel.bulkSetAccountsHidden(selectedAccountIds, hidden = false)
                                        selectedAccountIds = emptySet()
                                    } else {
                                        viewModel.bulkSetCategoriesHidden(activeCategoryType, selectedCategoryNames, hidden = false)
                                        selectedCategoryNames = emptySet()
                                    }
                                    isMultiSelectMode = false
                                }
                            ) {
                                Text(stringResource(R.string.action_unhide), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                enabled = count > 0,
                                colors = ButtonDefaults.textButtonColors(contentColor = CrimsonExpense),
                                onClick = {
                                    if (selectedTab == 0) {
                                        selectedAccountIds.forEach { id ->
                                            viewModel.deleteCatalogAccount(id, AffectedLinkPolicy.REASSIGN)
                                        }
                                        selectedAccountIds = emptySet()
                                    } else {
                                        selectedCategoryNames.forEach { name ->
                                            viewModel.deleteCatalogCategory(name, activeCategoryType, AffectedLinkPolicy.REASSIGN)
                                        }
                                        selectedCategoryNames = emptySet()
                                    }
                                    isMultiSelectMode = false
                                }
                            ) {
                                Text(stringResource(R.string.action_delete), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Account Sorting selector (My order, Name A to Z, Most used, Last used, Highest balance)
            if (selectedTab == 0 && !isMultiSelectMode) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.ac_sort_accounts_by),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("account_sort_mode_row"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AccountSortMode.entries.forEach { mode ->
                            val isSelected = accountSortMode == mode
                            val sortChipLabel = when (mode) {
                                AccountSortMode.MY_ORDER -> stringResource(R.string.ac_sort_my_order)
                                AccountSortMode.NAME_AZ -> stringResource(R.string.ac_sort_name_az)
                                AccountSortMode.MOST_USED -> stringResource(R.string.entry_most_used)
                                AccountSortMode.LAST_USED -> stringResource(R.string.ac_sort_last_used)
                                AccountSortMode.HIGHEST_BALANCE -> stringResource(R.string.ac_sort_highest_balance)
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.setAccountSortMode(mode) },
                                label = {
                                    Text(
                                        text = sortChipLabel,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("account_sort_chip_${mode.id.lowercase(Locale.ROOT)}")
                            )
                        }
                    }
                    if (accountSortMode != AccountSortMode.MY_ORDER) {
                        Text(
                            text = stringResource(R.string.ac_sort_accounts_desc),
                            fontSize = 10.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Unused items quick banner (0 entries -> 1-tap Hide Unused)
            val unusedCount = if (selectedTab == 0) unusedAccounts.size else unusedCategories.size
            if (unusedCount > 0 && !isMultiSelectMode) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.VisibilityOff,
                                contentDescription = null,
                                tint = colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.ac_unused_banner, unusedCount),
                                fontSize = 12.sp,
                                color = colorScheme.onSecondaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = {
                                if (selectedTab == 0) {
                                    viewModel.bulkSetAccountsHidden(unusedAccounts.map { it.id }.toSet(), hidden = true)
                                } else {
                                    viewModel.bulkSetCategoriesHidden(
                                        activeCategoryType,
                                        unusedCategories.map { it.name }.toSet(),
                                        hidden = true
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("catalog_hide_unused_button")
                        ) {
                            Text(stringResource(R.string.ac_hide_unused), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (isDragEnabled) {
                Text(
                    text = stringResource(R.string.ac_reorder_tip),
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
        }
        HorizontalDivider(color = financeColors.cardBorder)

        // MAIN CONTENT LIST (Drag-to-reorder enabled when not filtering/multi-selecting)
        if (selectedTab == 0) {
            AccountsDraggableList(
                accounts = displayedAccounts,
                entryCounts = accountEntryCounts,
                baseCurrency = baseCurrency,
                listState = listState,
                isDragEnabled = isDragEnabled,
                isMultiSelectMode = isMultiSelectMode,
                selectedIds = selectedAccountIds,
                onToggleSelect = { id ->
                    selectedAccountIds = if (id in selectedAccountIds) selectedAccountIds - id else selectedAccountIds + id
                },
                onReorderCommit = { newOrder ->
                    viewModel.reorderAccounts(newOrder)
                },
                onMoveUp = { acc -> viewModel.moveAccountOrder(acc.id, moveUp = true) },
                onMoveDown = { acc -> viewModel.moveAccountOrder(acc.id, moveUp = false) },
                onEdit = { acc -> accountToEdit = acc },
                onToggleHidden = { acc ->
                    if (AccountsCategoriesManager.isProtectedOthersAccount(acc) && !acc.isHidden) {
                        viewModel.showMessage(LanguageService.getLocalizedString(context, R.string.ac_others_cannot_hide))
                    } else {
                        viewModel.toggleAccountHidden(acc)
                    }
                },
                onMerge = { acc -> accountToMergeSource = acc },
                onRequestDelete = { acc ->
                    scope.launch {
                        val preview = viewModel.previewAccountDeletion(acc.id)
                        if (preview != null) {
                            pendingAccountDelete = acc to preview
                        }
                    }
                },
                haptic = haptic
            )
        } else {
            CategoriesDraggableList(
                categories = displayedCategories,
                listState = listState,
                isDragEnabled = isDragEnabled,
                isMultiSelectMode = isMultiSelectMode,
                selectedNames = selectedCategoryNames,
                expandedCategories = expandedCategories,
                onToggleExpand = { name ->
                    expandedCategories = if (name in expandedCategories) expandedCategories - name else expandedCategories + name
                },
                onToggleSelect = { name ->
                    selectedCategoryNames = if (name in selectedCategoryNames) selectedCategoryNames - name else selectedCategoryNames + name
                },
                onReorderCommit = { newNames ->
                    viewModel.reorderCategories(activeCategoryType, newNames)
                },
                onMoveCategory = { name, up ->
                    viewModel.moveCategoryInCatalog(activeCategoryType, name, up)
                },
                onEditCategory = { cat -> categoryToEdit = cat },
                onToggleCategoryHidden = { cat ->
                    viewModel.setCategoryHidden(activeCategoryType, cat.name, !cat.isHidden)
                },
                onMergeCategory = { cat -> categoryToMergeSource = cat },
                onRequestDeleteCategory = { cat ->
                    scope.launch {
                        val preview = viewModel.previewCategoryDeletion(cat.name, activeCategoryType)
                        pendingCategoryDelete = cat to preview
                    }
                },
                onAddSubcategory = { parent -> addSubParentCategory = parent },
                onEditSubcategory = { sub -> subToEdit = sub },
                onToggleSubcategoryHidden = { sub ->
                    viewModel.setSubcategoryHidden(sub.type, sub.parentCategory, sub.name, !sub.isHidden)
                },
                onMoveSubcategoryOrder = { sub, up ->
                    viewModel.moveSubcategoryInCatalog(sub.type, sub.parentCategory, sub.name, up)
                },
                onMoveSubcategoryToAnother = { sub -> subToMove = sub },
                onRequestDeleteSubcategory = { sub ->
                    scope.launch {
                        val preview = viewModel.previewSubcategoryDeletion(sub.parentCategory, sub.type, sub.name)
                        pendingSubDelete = sub to preview
                    }
                },
                haptic = haptic
            )
        }
    }

    // ==================== DIALOGS ====================

    // 1. Add Account or Category
    if (showAddDialog) {
        if (selectedTab == 0) {
            CatalogAccountEditorDialog(
                existingAccount = null,
                baseCurrency = baseCurrency,
                existingAccounts = accounts,
                onDismiss = { showAddDialog = false },
                onSave = { name, group, type, currency, initialBal, iconKey, colorHex ->
                    viewModel.createCatalogAccount(name, type, group, currency, initialBal, iconKey, colorHex) { res ->
                        if (res.success) showAddDialog = false
                    }
                }
            )
        } else {
            CatalogCategoryEditorDialog(
                title = stringResource(if (selectedTab == 1) R.string.ac_add_expense_cat else R.string.ac_add_income_cat),
                initialName = "",
                initialIconKey = if (selectedTab == 1) "other" else "salary",
                initialColorHex = if (selectedTab == 1) "#EA580C" else "#059669",
                isNameLocked = false,
                existingNames = activeCategories.map { it.name },
                showSubcategoriesInput = true,
                onDismiss = { showAddDialog = false },
                onSave = { name, iconKey, colorHex, subsList ->
                    viewModel.createCatalogCategory(name, activeCategoryType, iconKey, colorHex, subsList) { res ->
                        if (res.success) showAddDialog = false
                    }
                }
            )
        }
    }

    // 2. Edit Account
    accountToEdit?.let { acc ->
        CatalogAccountEditorDialog(
            existingAccount = acc,
            baseCurrency = baseCurrency,
            existingAccounts = accounts,
            onDismiss = { accountToEdit = null },
            onSave = { name, group, type, _, _, iconKey, colorHex ->
                viewModel.editCatalogAccount(acc.id, name, iconKey, colorHex, group, type) { res ->
                    if (res.success) accountToEdit = null
                }
            }
        )
    }

    // 3. Edit Category
    categoryToEdit?.let { cat ->
        CatalogCategoryEditorDialog(
            title = stringResource(R.string.ac_edit_cat),
            initialName = cat.name,
            initialIconKey = cat.iconKey,
            initialColorHex = cat.colorHex,
            isNameLocked = cat.isProtectedOthers || cat.isProtectedFees,
            lockedNameReason = when {
                cat.isProtectedOthers -> stringResource(R.string.ac_others_cannot_rename)
                cat.isProtectedFees -> stringResource(R.string.ac_fees_cannot_rename)
                else -> null
            },
            existingNames = activeCategories.filterNot { it.name.equals(cat.name, ignoreCase = true) }.map { it.name },
            showSubcategoriesInput = false,
            onDismiss = { categoryToEdit = null },
            onSave = { name, iconKey, colorHex, _ ->
                viewModel.editCatalogCategory(cat.name, cat.type, name, iconKey, colorHex) { res ->
                    if (res.success) categoryToEdit = null
                }
            }
        )
    }

    // 4. Add Sub-category
    addSubParentCategory?.let { parent ->
        CatalogCategoryEditorDialog(
            title = stringResource(R.string.ac_add_sub_to, parent.name),
            initialName = "",
            initialIconKey = parent.iconKey,
            initialColorHex = parent.colorHex,
            isNameLocked = false,
            existingNames = parent.subcategories.map { it.name },
            showSubcategoriesInput = false,
            onDismiss = { addSubParentCategory = null },
            onSave = { name, iconKey, colorHex, _ ->
                viewModel.addCatalogSubcategory(parent.name, parent.type, name, iconKey, colorHex) { res ->
                    if (res.success) addSubParentCategory = null
                }
            }
        )
    }

    // 5. Edit Sub-category
    subToEdit?.let { sub ->
        val parentSubs = activeCategories
            .firstOrNull { it.name.equals(sub.parentCategory, ignoreCase = true) }
            ?.subcategories?.filterNot { it.name.equals(sub.name, ignoreCase = true) }?.map { it.name }
            .orEmpty()
        CatalogCategoryEditorDialog(
            title = stringResource(R.string.ac_edit_sub),
            initialName = sub.name,
            initialIconKey = sub.iconKey,
            initialColorHex = sub.colorHex,
            isNameLocked = false,
            existingNames = parentSubs,
            showSubcategoriesInput = false,
            onDismiss = { subToEdit = null },
            onSave = { name, iconKey, colorHex, _ ->
                viewModel.editCatalogSubcategory(sub.parentCategory, sub.type, sub.name, name, iconKey, colorHex) { res ->
                    if (res.success) subToEdit = null
                }
            }
        )
    }

    // 6. Move Sub-category to another category (with confirmation)
    subToMove?.let { sub ->
        val candidateParents = activeCategories.filter {
            !it.name.equals(sub.parentCategory, ignoreCase = true)
        }
        MoveSubcategoryDialog(
            subcategory = sub,
            targetCategories = candidateParents,
            onDismiss = { subToMove = null },
            onConfirmMove = { targetParentName ->
                viewModel.moveCatalogSubcategory(sub.parentCategory, targetParentName, sub.type, sub.name) { res ->
                    if (res.success) subToMove = null
                }
            }
        )
    }

    // 7. Delete Account Confirmation (exact counts + Reassign/Remove policy)
    pendingAccountDelete?.let { (acc, preview) ->
        DeleteImpactConfirmDialog(
            preview = preview,
            onDismiss = { pendingAccountDelete = null },
            onConfirmDelete = { policy ->
                viewModel.deleteCatalogAccount(acc.id, policy) {
                    pendingAccountDelete = null
                }
            }
        )
    }

    // 8. Delete Category Confirmation
    pendingCategoryDelete?.let { (cat, preview) ->
        DeleteImpactConfirmDialog(
            preview = preview,
            onDismiss = { pendingCategoryDelete = null },
            onConfirmDelete = { policy ->
                viewModel.deleteCatalogCategory(cat.name, cat.type, policy) {
                    pendingCategoryDelete = null
                }
            }
        )
    }

    // 9. Delete Sub-category Confirmation
    pendingSubDelete?.let { (sub, preview) ->
        DeleteImpactConfirmDialog(
            preview = preview,
            onDismiss = { pendingSubDelete = null },
            onConfirmDelete = { policy ->
                viewModel.deleteCatalogSubcategory(sub.parentCategory, sub.type, sub.name, policy) {
                    pendingSubDelete = null
                }
            }
        )
    }

    // 10. Merge Account Dialog with Live Preview
    accountToMergeSource?.let { source ->
        val targets = accounts.filter { it.id != source.id }
        MergeAccountDialog(
            source = source,
            targets = targets,
            loadPreview = { targetId -> viewModel.previewAccountMerge(source.id, targetId) },
            onDismiss = { accountToMergeSource = null },
            onConfirmMerge = { targetId ->
                viewModel.mergeCatalogAccounts(source.id, targetId) {
                    accountToMergeSource = null
                }
            }
        )
    }

    // 11. Merge Category Dialog with Live Preview
    categoryToMergeSource?.let { source ->
        val targets = activeCategories.filter { !it.name.equals(source.name, ignoreCase = true) }
        MergeCategoryDialog(
            source = source,
            targets = targets,
            loadPreview = { targetName -> viewModel.previewCategoryMerge(source.name, targetName, source.type) },
            onDismiss = { categoryToMergeSource = null },
            onConfirmMerge = { targetName ->
                viewModel.mergeCatalogCategories(source.name, targetName, source.type) {
                    categoryToMergeSource = null
                }
            }
        )
    }
}

// =============================================================================
// DRAGGABLE ACCOUNTS LIST
// =============================================================================

@Composable
private fun AccountsDraggableList(
    accounts: List<AccountEntity>,
    entryCounts: Map<Long, Int>,
    baseCurrency: String,
    listState: LazyListState,
    isDragEnabled: Boolean,
    isMultiSelectMode: Boolean,
    selectedIds: Set<Long>,
    onToggleSelect: (Long) -> Unit,
    onReorderCommit: (List<AccountEntity>) -> Unit,
    onMoveUp: (AccountEntity) -> Unit,
    onMoveDown: (AccountEntity) -> Unit,
    onEdit: (AccountEntity) -> Unit,
    onToggleHidden: (AccountEntity) -> Unit,
    onMerge: (AccountEntity) -> Unit,
    onRequestDelete: (AccountEntity) -> Unit,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val scope = rememberCoroutineScope()

    var workingList by remember(accounts) { mutableStateOf(accounts) }
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    fun handleDragDelta(deltaY: Float) {
        val currentIdx = draggedIndex ?: return
        dragOffsetY += deltaY
        val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == currentIdx }
        val itemHeight = (itemInfo?.size ?: 140).coerceAtLeast(80)

        // Swap smoothly when dragged past half a row
        if (dragOffsetY > itemHeight * 0.55f && currentIdx < workingList.lastIndex) {
            val mutable = workingList.toMutableList()
            val moved = mutable.removeAt(currentIdx)
            mutable.add(currentIdx + 1, moved)
            workingList = mutable
            draggedIndex = currentIdx + 1
            dragOffsetY -= itemHeight
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else if (dragOffsetY < -itemHeight * 0.55f && currentIdx > 0) {
            val mutable = workingList.toMutableList()
            val moved = mutable.removeAt(currentIdx)
            mutable.add(currentIdx - 1, moved)
            workingList = mutable
            draggedIndex = currentIdx - 1
            dragOffsetY += itemHeight
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }

        // Auto-scroll near top/bottom viewport edges
        if (itemInfo != null) {
            val viewportHeight = listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
            val itemCenter = itemInfo.offset + dragOffsetY + itemInfo.size / 2f
            val edgeZone = 140f
            if (itemCenter < edgeZone) {
                scope.launch { listState.scrollBy(-18f) }
            } else if (itemCenter > viewportHeight - edgeZone) {
                scope.launch { listState.scrollBy(18f) }
            }
        }
    }

    fun finishDrag() {
        if (draggedIndex != null) {
            val committed = workingList.toList()
            draggedIndex = null
            dragOffsetY = 0f
            onReorderCommit(committed)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("catalog_accounts_list"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (workingList.isEmpty()) {
            item {
                EmptyCatalogState(stringResource(R.string.ac_no_matching_accounts))
            }
        } else {
            itemsIndexed(workingList, key = { _, item -> item.id }) { index, acc ->
                val isDragging = draggedIndex == index
                val elevation by animateDpAsState(if (isDragging) 12.dp else 1.dp, label = "acc_drag_elev")
                val scale by animateFloatAsState(if (isDragging) 1.02f else 1f, label = "acc_drag_scale")
                val isProtectedOthers = AccountsCategoriesManager.isProtectedOthersAccount(acc)
                val count = entryCounts[acc.id] ?: 0
                val iconKey = CatalogPalette.defaultAccountIconKey(acc)
                val badgeColor = CatalogPalette.parseColor(acc.colorHex)
                var menuExpanded by remember { mutableStateOf(false) }

                val rowModifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragging) 10f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffsetY else 0f
                        scaleX = scale
                        scaleY = scale
                    }
                    .shadow(elevation, RoundedCornerShape(14.dp))
                    .then(
                        if (isDragEnabled) {
                            Modifier.pointerInput(acc.id, workingList.size) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        val idx = workingList.indexOfFirst { it.id == acc.id }
                                        if (idx >= 0) {
                                            draggedIndex = idx
                                            dragOffsetY = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        handleDragDelta(dragAmount.y)
                                    },
                                    onDragEnd = { finishDrag() },
                                    onDragCancel = { finishDrag() }
                                )
                            }
                        } else Modifier
                    )

                Surface(
                    modifier = rowModifier.testTag("catalog_account_row_${acc.id}"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDragging) colorScheme.primaryContainer.copy(alpha = 0.25f) else colorScheme.surface,
                    border = BorderStroke(
                        if (isDragging) 1.5.dp else 1.dp,
                        if (isDragging) colorScheme.primary else financeColors.cardBorder
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (acc.isHidden) 0.58f else 1f)
                            .clickable(enabled = isMultiSelectMode) { onToggleSelect(acc.id) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isMultiSelectMode) {
                            Checkbox(
                                checked = acc.id in selectedIds,
                                onCheckedChange = { onToggleSelect(acc.id) }
                            )
                        } else if (isDragEnabled) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .pointerInput(acc.id, workingList.size) {
                                        detectDragGestures(
                                            onDragStart = {
                                                val idx = workingList.indexOfFirst { it.id == acc.id }
                                                if (idx >= 0) {
                                                    draggedIndex = idx
                                                    dragOffsetY = 0f
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                }
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                handleDragDelta(dragAmount.y)
                                            },
                                            onDragEnd = { finishDrag() },
                                            onDragCancel = { finishDrag() }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = stringResource(R.string.ac_drag_reorder_cd, acc.name),
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Icon + Colour Badge
                        Surface(
                            shape = CircleShape,
                            color = badgeColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.5.dp, badgeColor),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = CatalogPalette.iconForKey(iconKey),
                                    contentDescription = null,
                                    tint = badgeColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        // Name, Entry count & badges
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = acc.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (acc.isHidden) {
                                    CompactPill(stringResource(R.string.label_hidden), colorScheme.surfaceVariant, colorScheme.onSurfaceVariant)
                                }
                                if (isProtectedOthers) {
                                    CompactPill(stringResource(R.string.label_protected), colorScheme.secondaryContainer, colorScheme.onSecondaryContainer)
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${pluralStringResource(R.plurals.count_entries, count, count)} · ${acc.group}",
                                    fontSize = 11.5.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (count == 0 && !acc.isHidden && !isProtectedOthers) {
                                    CompactPill(stringResource(R.string.label_unused), Color(0xFFFEF3C7), Color(0xFF92400E))
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Formatted Balance
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = CurrencyService.format(acc.currentBalance, acc.currency),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = if (acc.currentBalance >= 0) ForestGreenPrimary else CrimsonExpense,
                                maxLines = 1
                            )
                            if (!acc.currency.equals(baseCurrency, ignoreCase = true)) {
                                Text(
                                    text = acc.currency,
                                    fontSize = 10.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Row Overflow Menu
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("catalog_account_menu_${acc.id}")
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.ac_options_for_cd, acc.name))
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_edit)) },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onEdit(acc)
                                    }
                                )
                                if (!isProtectedOthers) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(if (acc.isHidden) R.string.action_unhide else R.string.action_hide)) },
                                        leadingIcon = {
                                            Icon(
                                                if (acc.isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onToggleHidden(acc)
                                        }
                                    )
                                }
                                if (!isProtectedOthers && workingList.size > 1) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ac_merge_into)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onMerge(acc)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_move_up)) },
                                    enabled = index > 0,
                                    leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onMoveUp(acc)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_move_down)) },
                                    enabled = index < workingList.lastIndex,
                                    leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onMoveDown(acc)
                                    }
                                )
                                if (!isProtectedOthers) {
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_delete), color = CrimsonExpense) },
                                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = CrimsonExpense) },
                                        onClick = {
                                            menuExpanded = false
                                            onRequestDelete(acc)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// DRAGGABLE CATEGORIES & EXPANDABLE SUB-CATEGORIES LIST
// =============================================================================

@Composable
private fun CategoriesDraggableList(
    categories: List<CatalogCategoryItem>,
    listState: LazyListState,
    isDragEnabled: Boolean,
    isMultiSelectMode: Boolean,
    selectedNames: Set<String>,
    expandedCategories: Set<String>,
    onToggleExpand: (String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onReorderCommit: (List<String>) -> Unit,
    onMoveCategory: (String, Boolean) -> Unit,
    onEditCategory: (CatalogCategoryItem) -> Unit,
    onToggleCategoryHidden: (CatalogCategoryItem) -> Unit,
    onMergeCategory: (CatalogCategoryItem) -> Unit,
    onRequestDeleteCategory: (CatalogCategoryItem) -> Unit,
    onAddSubcategory: (CatalogCategoryItem) -> Unit,
    onEditSubcategory: (CatalogSubcategoryItem) -> Unit,
    onToggleSubcategoryHidden: (CatalogSubcategoryItem) -> Unit,
    onMoveSubcategoryOrder: (CatalogSubcategoryItem, Boolean) -> Unit,
    onMoveSubcategoryToAnother: (CatalogSubcategoryItem) -> Unit,
    onRequestDeleteSubcategory: (CatalogSubcategoryItem) -> Unit,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val scope = rememberCoroutineScope()

    var workingList by remember(categories) { mutableStateOf(categories) }
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    fun handleDragDelta(deltaY: Float) {
        val currentIdx = draggedIndex ?: return
        dragOffsetY += deltaY
        val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == currentIdx }
        val itemHeight = (itemInfo?.size ?: 140).coerceAtLeast(80)

        if (dragOffsetY > itemHeight * 0.55f && currentIdx < workingList.lastIndex) {
            val mutable = workingList.toMutableList()
            val moved = mutable.removeAt(currentIdx)
            mutable.add(currentIdx + 1, moved)
            workingList = mutable
            draggedIndex = currentIdx + 1
            dragOffsetY -= itemHeight
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else if (dragOffsetY < -itemHeight * 0.55f && currentIdx > 0) {
            val mutable = workingList.toMutableList()
            val moved = mutable.removeAt(currentIdx)
            mutable.add(currentIdx - 1, moved)
            workingList = mutable
            draggedIndex = currentIdx - 1
            dragOffsetY += itemHeight
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }

        if (itemInfo != null) {
            val viewportHeight = listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
            val itemCenter = itemInfo.offset + dragOffsetY + itemInfo.size / 2f
            val edgeZone = 140f
            if (itemCenter < edgeZone) {
                scope.launch { listState.scrollBy(-18f) }
            } else if (itemCenter > viewportHeight - edgeZone) {
                scope.launch { listState.scrollBy(18f) }
            }
        }
    }

    fun finishDrag() {
        if (draggedIndex != null) {
            val committed = workingList.map { it.name }
            draggedIndex = null
            dragOffsetY = 0f
            onReorderCommit(committed)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("catalog_categories_list"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (workingList.isEmpty()) {
            item {
                EmptyCatalogState(stringResource(R.string.ac_no_matching_categories))
            }
        } else {
            itemsIndexed(workingList, key = { _, item -> "${item.type}_${item.name}" }) { index, cat ->
                val isDragging = draggedIndex == index
                val elevation by animateDpAsState(if (isDragging) 12.dp else 1.dp, label = "cat_drag_elev")
                val scale by animateFloatAsState(if (isDragging) 1.02f else 1f, label = "cat_drag_scale")
                val isExpanded = cat.name in expandedCategories
                val badgeColor = CatalogPalette.parseColor(cat.colorHex)
                var menuExpanded by remember { mutableStateOf(false) }

                val rowModifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDragging) 10f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffsetY else 0f
                        scaleX = scale
                        scaleY = scale
                    }
                    .shadow(elevation, RoundedCornerShape(14.dp))
                    .then(
                        if (isDragEnabled) {
                            Modifier.pointerInput(cat.name, workingList.size) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        val idx = workingList.indexOfFirst { it.name == cat.name }
                                        if (idx >= 0) {
                                            draggedIndex = idx
                                            dragOffsetY = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        handleDragDelta(dragAmount.y)
                                    },
                                    onDragEnd = { finishDrag() },
                                    onDragCancel = { finishDrag() }
                                )
                            }
                        } else Modifier
                    )

                Surface(
                    modifier = rowModifier.testTag("catalog_category_row_${cat.name}"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isDragging) colorScheme.primaryContainer.copy(alpha = 0.25f) else colorScheme.surface,
                    border = BorderStroke(
                        if (isDragging) 1.5.dp else 1.dp,
                        if (isDragging) colorScheme.primary else financeColors.cardBorder
                    )
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (cat.isHidden) 0.58f else 1f)
                                .clickable {
                                    if (isMultiSelectMode) onToggleSelect(cat.name)
                                    else onToggleExpand(cat.name)
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isMultiSelectMode) {
                                Checkbox(
                                    checked = cat.name in selectedNames,
                                    onCheckedChange = { onToggleSelect(cat.name) }
                                )
                            } else if (isDragEnabled) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .pointerInput(cat.name, workingList.size) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    val idx = workingList.indexOfFirst { it.name == cat.name }
                                                    if (idx >= 0) {
                                                        draggedIndex = idx
                                                        dragOffsetY = 0f
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    }
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    handleDragDelta(dragAmount.y)
                                                },
                                                onDragEnd = { finishDrag() },
                                                onDragCancel = { finishDrag() }
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DragHandle,
                                        contentDescription = stringResource(R.string.ac_drag_reorder_cd, cat.name),
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = badgeColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.5.dp, badgeColor),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = CatalogPalette.iconForKey(cat.iconKey),
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = cat.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (cat.isHidden) {
                                        CompactPill(stringResource(R.string.label_hidden), colorScheme.surfaceVariant, colorScheme.onSurfaceVariant)
                                    }
                                    if (cat.isProtectedOthers || cat.isProtectedFees) {
                                        CompactPill(stringResource(R.string.label_protected), colorScheme.secondaryContainer, colorScheme.onSecondaryContainer)
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${pluralStringResource(R.plurals.count_entries, cat.entryCount, cat.entryCount)} · ${pluralStringResource(R.plurals.count_subcategories, cat.subcategories.size, cat.subcategories.size)}",
                                        fontSize = 11.5.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (cat.entryCount == 0 && !cat.isHidden && !cat.isProtectedOthers && !cat.isProtectedFees) {
                                        CompactPill(stringResource(R.string.label_unused), Color(0xFFFEF3C7), Color(0xFF92400E))
                                    }
                                }
                            }

                            IconButton(
                                onClick = { onToggleExpand(cat.name) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = stringResource(if (isExpanded) R.string.ac_collapse_subs else R.string.ac_expand_subs),
                                    tint = colorScheme.onSurfaceVariant
                                )
                            }

                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier.testTag("catalog_category_menu_${cat.name}")
                                ) {
                                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.ac_options_for_cd, cat.name))
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_edit)) },
                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onEditCategory(cat)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.ac_add_sub)) },
                                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onAddSubcategory(cat)
                                        }
                                    )
                                    if (!cat.isProtectedOthers) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(if (cat.isHidden) R.string.action_unhide else R.string.action_hide)) },
                                            leadingIcon = {
                                                Icon(
                                                    if (cat.isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                                    contentDescription = null
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onToggleCategoryHidden(cat)
                                            }
                                        )
                                    }
                                    if (!cat.isProtectedOthers && !cat.isProtectedFees && workingList.size > 1) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.ac_merge_into)) },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                onMergeCategory(cat)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_move_up)) },
                                        enabled = index > 0,
                                        leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onMoveCategory(cat.name, true)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_move_down)) },
                                        enabled = index < workingList.lastIndex,
                                        leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onMoveCategory(cat.name, false)
                                        }
                                    )
                                    if (!cat.isProtectedOthers && !cat.isProtectedFees) {
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.action_delete), color = CrimsonExpense) },
                                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = CrimsonExpense) },
                                            onClick = {
                                                menuExpanded = false
                                                onRequestDeleteCategory(cat)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Expandable Sub-categories section
                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colorScheme.surfaceVariant.copy(alpha = 0.25f))
                                    .padding(start = 16.dp, end = 10.dp, top = 6.dp, bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                HorizontalDivider(color = financeColors.cardBorder.copy(alpha = 0.6f))
                                if (cat.subcategories.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.ac_no_subcategories_yet),
                                        fontSize = 12.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                } else {
                                    cat.subcategories.forEachIndexed { subIdx, sub ->
                                        SubcategoryRow(
                                            sub = sub,
                                            canMoveUp = subIdx > 0,
                                            canMoveDown = subIdx < cat.subcategories.lastIndex,
                                            onEdit = { onEditSubcategory(sub) },
                                            onToggleHidden = { onToggleSubcategoryHidden(sub) },
                                            onMoveUp = { onMoveSubcategoryOrder(sub, true) },
                                            onMoveDown = { onMoveSubcategoryOrder(sub, false) },
                                            onMoveToCategory = { onMoveSubcategoryToAnother(sub) },
                                            onDelete = { onRequestDeleteSubcategory(sub) }
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { onAddSubcategory(cat) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.ac_add_sub), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubcategoryRow(
    sub: CatalogSubcategoryItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onToggleHidden: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToCategory: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val subColor = CatalogPalette.parseColor(sub.colorHex)
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (sub.isHidden) 0.55f else 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(subColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = CatalogPalette.iconForKey(sub.iconKey),
                    contentDescription = null,
                    tint = subColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = sub.name,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (sub.isHidden) {
                        CompactPill(stringResource(R.string.label_hidden), colorScheme.surfaceVariant, colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    text = pluralStringResource(R.plurals.count_entries, sub.entryCount, sub.entryCount),
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.action_move_up), modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.action_move_down), modifier = Modifier.size(18.dp))
            }

            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.ac_sub_options_cd), modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_edit)) },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = { menuExpanded = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (sub.isHidden) R.string.action_unhide else R.string.action_hide)) },
                        leadingIcon = {
                            Icon(
                                if (sub.isHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = null
                            )
                        },
                        onClick = { menuExpanded = false; onToggleHidden() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.ac_move_another_cat)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                        onClick = { menuExpanded = false; onMoveToCategory() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_move_up)) },
                        enabled = canMoveUp,
                        leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null) },
                        onClick = { menuExpanded = false; onMoveUp() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_move_down)) },
                        enabled = canMoveDown,
                        leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null) },
                        onClick = { menuExpanded = false; onMoveDown() }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete), color = CrimsonExpense) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = CrimsonExpense) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

// =============================================================================
// REUSABLE DIALOGS: EDIT / ADD / MOVE / DELETE IMPACT / MERGE PREVIEW
// =============================================================================

@Composable
private fun CompactPill(text: String, bg: Color, fg: Color) {
    Surface(shape = RoundedCornerShape(4.dp), color = bg) {
        Text(
            text = text,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun EmptyCatalogState(message: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Default.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun IconAndColorPickerSection(
    icons: List<CatalogIconOption>,
    selectedIconKey: String,
    onSelectIcon: (String) -> Unit,
    selectedColorHex: String,
    onSelectColor: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val activeColor = CatalogPalette.parseColor(selectedColorHex)

    Text(stringResource(R.string.ac_colour), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CatalogPalette.colorOptions.forEach { hex ->
            val col = CatalogPalette.parseColor(hex)
            val isSelected = selectedColorHex.equals(hex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(col)
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) colorScheme.onSurface else Color.Transparent,
                        shape = CircleShape
                    )
                    .clickable { onSelectColor(hex) },
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(Icons.Default.Check, contentDescription = stringResource(R.string.ac_selected_colour), tint = PureWhite, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(6.dp))
    Text(stringResource(R.string.ac_icon), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        icons.forEach { opt ->
            val isSelected = selectedIconKey.equals(opt.key, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) activeColor.copy(alpha = 0.2f) else colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) activeColor else Color.Transparent
                ),
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectIcon(opt.key) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = opt.icon,
                        contentDescription = opt.label,
                        tint = if (isSelected) activeColor else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogAccountEditorDialog(
    existingAccount: AccountEntity?,
    baseCurrency: String,
    existingAccounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onSave: (name: String, group: String, type: String, currency: String, initialBal: Double, iconKey: String, colorHex: String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isEdit = existingAccount != null
    val isProtectedOthers = existingAccount?.let { AccountsCategoriesManager.isProtectedOthersAccount(it) } == true

    var name by remember { mutableStateOf(existingAccount?.name ?: "") }
    var group by remember { mutableStateOf(existingAccount?.group ?: "Banks") }
    var type by remember { mutableStateOf(existingAccount?.type ?: "CHECKING") }
    var initialBalStr by remember { mutableStateOf(existingAccount?.initialBalance?.toString() ?: "") }
    var iconKey by remember {
        mutableStateOf(existingAccount?.let { CatalogPalette.defaultAccountIconKey(it) } ?: "wallet")
    }
    var colorHex by remember { mutableStateOf(existingAccount?.colorHex ?: "#1E3A8A") }

    val errAccEmpty = stringResource(R.string.ac_err_acc_empty)
    val errAccDuplicate = stringResource(R.string.ac_err_acc_duplicate)
    val validationError = remember(name, existingAccounts, existingAccount, errAccEmpty, errAccDuplicate) {
        val cleaned = AccountsCategoriesManager.cleanName(name)
        when {
            cleaned.isBlank() -> errAccEmpty
            existingAccounts.any {
                it.id != existingAccount?.id &&
                    AccountsCategoriesManager.normalize(it.name) == AccountsCategoriesManager.normalize(cleaned)
            } -> errAccDuplicate
            else -> null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(if (isEdit) R.string.ac_edit_account else R.string.ac_add_account),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (!isProtectedOthers) name = it },
                    enabled = !isProtectedOthers,
                    label = { Text(stringResource(R.string.ac_acc_name_req)) },
                    isError = name.isNotEmpty() && validationError != null,
                    supportingText = {
                        when {
                            isProtectedOthers -> Text(stringResource(R.string.ac_others_cannot_rename))
                            validationError != null && name.isNotEmpty() -> Text(validationError, color = CrimsonExpense)
                            isEdit -> Text(stringResource(R.string.ac_rename_sync_hint))
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_account_name_input")
                )

                Text(stringResource(R.string.label_group), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Banks", "Mobile Money", "Cash", "Savings", "Investments", "Other").forEach { g ->
                        FilterChip(
                            selected = group.equals(g, ignoreCase = true),
                            onClick = { group = g },
                            label = { Text(g, fontSize = 11.5.sp) }
                        )
                    }
                }

                if (!isEdit) {
                    OutlinedTextField(
                        value = initialBalStr,
                        onValueChange = { initialBalStr = it },
                        label = { Text(stringResource(R.string.ac_opening_balance, baseCurrency)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                IconAndColorPickerSection(
                    icons = CatalogPalette.accountIcons,
                    selectedIconKey = iconKey,
                    onSelectIcon = { iconKey = it },
                    selectedColorHex = colorHex,
                    onSelectColor = { colorHex = it }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = validationError == null,
                onClick = {
                    onSave(
                        name,
                        group,
                        type,
                        existingAccount?.currency ?: baseCurrency,
                        initialBalStr.replace(",", "").toDoubleOrNull() ?: 0.0,
                        iconKey,
                        colorHex
                    )
                },
                modifier = Modifier.testTag("catalog_editor_save_button")
            ) {
                Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun CatalogCategoryEditorDialog(
    title: String,
    initialName: String,
    initialIconKey: String,
    initialColorHex: String,
    isNameLocked: Boolean,
    lockedNameReason: String? = null,
    existingNames: List<String>,
    showSubcategoriesInput: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, iconKey: String, colorHex: String, subcategories: List<String>) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var iconKey by remember { mutableStateOf(initialIconKey) }
    var colorHex by remember { mutableStateOf(initialColorHex) }
    var subsInput by remember { mutableStateOf("") }

    val errNameEmpty = stringResource(R.string.ac_err_name_empty)
    val errNameDuplicate = stringResource(R.string.ac_err_name_duplicate)
    val validationError = remember(name, existingNames, errNameEmpty, errNameDuplicate) {
        val cleaned = AccountsCategoriesManager.cleanName(name)
        when {
            cleaned.isBlank() -> errNameEmpty
            existingNames.any {
                AccountsCategoriesManager.normalize(it) == AccountsCategoriesManager.normalize(cleaned)
            } -> errNameDuplicate
            else -> null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (!isNameLocked) name = it },
                    enabled = !isNameLocked,
                    label = { Text(stringResource(R.string.ac_name_req)) },
                    isError = name.isNotEmpty() && validationError != null,
                    supportingText = {
                        when {
                            isNameLocked && lockedNameReason != null -> Text(lockedNameReason)
                            validationError != null && name.isNotEmpty() -> Text(validationError, color = CrimsonExpense)
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_category_name_input")
                )

                if (showSubcategoriesInput) {
                    OutlinedTextField(
                        value = subsInput,
                        onValueChange = { subsInput = it },
                        label = { Text(stringResource(R.string.ac_subs_optional)) },
                        placeholder = { Text(stringResource(R.string.ac_subs_placeholder)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                IconAndColorPickerSection(
                    icons = CatalogPalette.categoryIcons,
                    selectedIconKey = iconKey,
                    onSelectIcon = { iconKey = it },
                    selectedColorHex = colorHex,
                    onSelectColor = { colorHex = it }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = validationError == null,
                onClick = {
                    val subs = subsInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    onSave(name, iconKey, colorHex, subs)
                },
                modifier = Modifier.testTag("catalog_editor_save_button")
            ) {
                Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun MoveSubcategoryDialog(
    subcategory: CatalogSubcategoryItem,
    targetCategories: List<CatalogCategoryItem>,
    onDismiss: () -> Unit,
    onConfirmMove: (String) -> Unit
) {
    var selectedTarget by remember { mutableStateOf(targetCategories.firstOrNull()?.name ?: "") }
    var confirmStep by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (confirmStep) stringResource(R.string.ac_confirm_sub_move) else stringResource(R.string.ac_move_sub_title, subcategory.name),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!confirmStep) {
                    Text(
                        text = stringResource(R.string.ac_move_sub_desc, subcategory.name, subcategory.entryCount),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    targetCategories.forEach { cat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedTarget = cat.name }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedTarget == cat.name,
                                onClick = { selectedTarget = cat.name }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(cat.name, fontWeight = FontWeight.Medium)
                        }
                    }
                } else {
                    Text(
                        text = "${stringResource(R.string.ac_move_sub_desc, subcategory.name, subcategory.entryCount)} ${subcategory.parentCategory} → $selectedTarget",
                        fontSize = 13.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedTarget.isNotBlank(),
                onClick = {
                    if (!confirmStep) confirmStep = true
                    else onConfirmMove(selectedTarget)
                }
            ) {
                Text(stringResource(if (confirmStep) R.string.ac_confirm_move_btn else R.string.action_continue), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (confirmStep) confirmStep = false else onDismiss()
            }) {
                Text(stringResource(if (confirmStep) R.string.action_back else R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun DeleteImpactConfirmDialog(
    preview: DeletionImpactPreview,
    onDismiss: () -> Unit,
    onConfirmDelete: (AffectedLinkPolicy) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var selectedPolicy by remember { mutableStateOf(AffectedLinkPolicy.REASSIGN) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.ac_delete_title, preview.targetLabel), fontWeight = FontWeight.Bold, color = CrimsonExpense)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.ac_delete_safe_desc, preview.destinationLabel),
                    fontSize = 13.sp,
                    color = colorScheme.onSurface
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(stringResource(R.string.ac_delete_entries_move, preview.entriesCount), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        if (preview.transfersCount > 0) {
                            Text(
                                stringResource(R.string.ac_delete_transfers_inc, preview.transfersCount) +
                                    if (preview.selfTransfersWithDestinationCount > 0)
                                        " " + stringResource(R.string.ac_delete_self_transfers, preview.selfTransfersWithDestinationCount)
                                    else "",
                                fontSize = 12.sp
                            )
                        }
                        if (preview.openingBalanceToMove != 0.0) {
                            Text(
                                stringResource(R.string.ac_delete_opening_bal, CurrencyService.format(preview.openingBalanceToMove, preview.currency)),
                                fontSize = 12.sp
                            )
                        }
                        if (preview.affectedSubcategoriesCount > 0) {
                            Text(stringResource(R.string.ac_delete_subs_removed, preview.affectedSubcategoriesCount), fontSize = 12.sp)
                        }
                        if (preview.budgetsCount > 0) {
                            Text(stringResource(R.string.ac_delete_budgets, preview.budgetsCount), fontSize = 12.sp)
                        }
                        if (preview.goalsCount > 0) {
                            Text(stringResource(R.string.ac_delete_goals, preview.goalsCount), fontSize = 12.sp)
                        }
                        if (preview.recurringCount > 0) {
                            Text(stringResource(R.string.ac_delete_recurring, preview.recurringCount), fontSize = 12.sp)
                        }
                        if (preview.smsMappingsCount > 0) {
                            Text(stringResource(R.string.ac_delete_sms, preview.smsMappingsCount), fontSize = 12.sp)
                        }
                    }
                }

                if (preview.hasSecondaryLinks) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.ac_delete_rules_question),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedPolicy = AffectedLinkPolicy.REASSIGN }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedPolicy == AffectedLinkPolicy.REASSIGN,
                            onClick = { selectedPolicy = AffectedLinkPolicy.REASSIGN }
                        )
                        Text(stringResource(R.string.ac_reassign_to, preview.destinationLabel), fontSize = 12.5.sp)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedPolicy = AffectedLinkPolicy.REMOVE }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedPolicy == AffectedLinkPolicy.REMOVE,
                            onClick = { selectedPolicy = AffectedLinkPolicy.REMOVE }
                        )
                        Text(stringResource(R.string.ac_remove_linked_rules), fontSize = 12.5.sp)
                    }
                }

                Text(
                    text = stringResource(R.string.ac_undo_hint),
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(selectedPolicy) },
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonExpense, contentColor = PureWhite),
                modifier = Modifier.testTag("catalog_confirm_delete_button")
            ) {
                Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun MergeAccountDialog(
    source: AccountEntity,
    targets: List<AccountEntity>,
    loadPreview: suspend (Long) -> MergePreview?,
    onDismiss: () -> Unit,
    onConfirmMerge: (Long) -> Unit
) {
    var selectedTargetId by remember { mutableStateOf(targets.firstOrNull()?.id ?: 0L) }
    val preview by produceState<MergePreview?>(initialValue = null, key1 = selectedTargetId) {
        value = if (selectedTargetId > 0L) loadPreview(selectedTargetId) else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ac_merge_title, source.name), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.ac_merge_acc_pick), fontSize = 13.sp)
                targets.forEach { t ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedTargetId = t.id }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedTargetId == t.id, onClick = { selectedTargetId = t.id })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(t.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            Text(CurrencyService.format(t.currentBalance, t.currency), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                preview?.let { p ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(stringResource(R.string.ac_merge_preview), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(stringResource(R.string.ac_merge_entries_move, p.entriesCount, p.targetLabel), fontSize = 12.sp)
                            Text(stringResource(R.string.ac_merge_balance_move, CurrencyService.format(p.balanceToMove, p.currency)), fontSize = 12.sp)
                            if (p.transfersBetweenCount > 0) {
                                Text(stringResource(R.string.ac_merge_transfers_between, p.transfersBetweenCount), fontSize = 12.sp)
                            }
                            if (p.goalsCount > 0) {
                                Text(stringResource(R.string.ac_merge_goals_reassigned, p.goalsCount), fontSize = 12.sp)
                            }
                            Text(stringResource(R.string.ac_merge_undo_hint), fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedTargetId > 0L,
                onClick = { onConfirmMerge(selectedTargetId) }
            ) {
                Text(stringResource(R.string.ac_merge_accounts_btn), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun MergeCategoryDialog(
    source: CatalogCategoryItem,
    targets: List<CatalogCategoryItem>,
    loadPreview: suspend (String) -> MergePreview?,
    onDismiss: () -> Unit,
    onConfirmMerge: (String) -> Unit
) {
    var selectedTargetName by remember { mutableStateOf(targets.firstOrNull()?.name ?: "") }
    val preview by produceState<MergePreview?>(initialValue = null, key1 = selectedTargetName) {
        value = if (selectedTargetName.isNotBlank()) loadPreview(selectedTargetName) else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ac_merge_title, source.name), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.ac_merge_cat_pick), fontSize = 13.sp)
                targets.forEach { t ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedTargetName = t.name }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedTargetName == t.name, onClick = { selectedTargetName = t.name })
                        Text(t.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    }
                }
                preview?.let { p ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(stringResource(R.string.ac_merge_preview), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(stringResource(R.string.ac_merge_entries_move, p.entriesCount, p.targetLabel), fontSize = 12.sp)
                            if (p.subcategoriesToMergeCount > 0) {
                                Text(stringResource(R.string.ac_merge_subs_merged, p.subcategoriesToMergeCount), fontSize = 12.sp)
                            }
                            if (p.budgetsCount > 0) Text(stringResource(R.string.ac_merge_budgets_reassigned, p.budgetsCount), fontSize = 12.sp)
                            if (p.recurringCount > 0) Text(stringResource(R.string.ac_merge_recurring_reassigned, p.recurringCount), fontSize = 12.sp)
                            Text(stringResource(R.string.ac_merge_undo_hint), fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedTargetName.isNotBlank(),
                onClick = { onConfirmMerge(selectedTargetName) }
            ) {
                Text(stringResource(R.string.ac_merge_categories_btn), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
