package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.data.local.AccountEntity
import com.example.data.local.AllocationGroupEntity
import com.example.data.local.AllocationSubdivisionEntity
import com.example.data.local.CustomCategoryEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransferRateGuideEntity
import com.example.domain.AllocationStrategyFramework
import com.example.domain.AppMode
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.ExcelDataService
import com.example.domain.TransferTariffMatcher
import com.example.ui.FinanceViewModel
import com.example.ui.screens.security.SecuritySettingsDetailView
import com.example.ui.screens.settings.*
import com.example.ui.theme.*
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: FinanceViewModel,
    isActive: Boolean = true,
    onBack: () -> Unit = {},
    onNavigateToHome: () -> Unit = onBack,
    modifier: Modifier = Modifier
) {
    val accounts by viewModel.accounts.collectAsState()
    val accountGroupOrder by viewModel.accountGroupOrder.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val customCategories by viewModel.customCategories.collectAsState()
    val allocationGroupsWithSubdivisions by viewModel.allocationGroupsWithSubdivisions.collectAsState()
    val allocationGroups by viewModel.allocationGroups.collectAsState()
    val frameworks by viewModel.frameworks.collectAsState()
    val allocationPlan by viewModel.allocationPlan.collectAsState()
    val transferRateGuides by viewModel.transferRateGuides.collectAsState()
    val tariffSchedules by viewModel.tariffSchedules.collectAsState()
    val tariffFeeSettings by viewModel.tariffFeeSettings.collectAsState()
    val appMode by viewModel.appMode.collectAsState()

    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val animationsEnabled = LocalAnimationsEnabled.current

    var showFrameworkEditorDialog by remember { mutableStateOf(false) }
    var frameworkToEdit by remember { mutableStateOf<AllocationStrategyFramework?>(null) }

    // Dialog states for ADD
    var showAddAccountDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showAddAllocationDialog by remember { mutableStateOf(false) }
    var preselectedGroupIdForSubdivision by remember { mutableStateOf<Long?>(null) }
    var showAddRateGuideDialog by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }

    // Dialog states for EDIT / RENAME / DELETE
    var accountToEdit by remember { mutableStateOf<AccountEntity?>(null) }
    var groupToEdit by remember { mutableStateOf<AllocationGroupEntity?>(null) }
    var subdivisionToEdit by remember { mutableStateOf<AllocationSubdivisionEntity?>(null) }
    var groupToDelete by remember { mutableStateOf<AllocationGroupEntity?>(null) }
    var subdivisionToDelete by remember { mutableStateOf<AllocationSubdivisionEntity?>(null) }
    var categoryToEdit by remember { mutableStateOf<CustomCategoryEntity?>(null) }
    var rateGuideToEdit by remember { mutableStateOf<TransferRateGuideEntity?>(null) }

    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val totalAccountWealth = accounts.sumOf {
        CurrencyService.convert(it.currentBalance, it.currency, baseCurrency)
    }

    val currencyList = listOf("TZS", "USD", "EUR", "GBP", "KES", "UGX", "RWF", "CAD", "AUD", "INR", "NGN", "ZAR", "CHF")

    // Persist active Settings section across rotation & theme changes
    var currentSectionName by rememberSaveable { mutableStateOf<String?>(null) }
    val currentSection = remember(currentSectionName) {
        currentSectionName?.let { name -> runCatching { SettingsSection.valueOf(name) }.getOrNull() }
    }

    LaunchedEffect(currentSection) {
        viewModel.setSettingsSubPageActive(currentSection != null)
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.setSettingsSubPageActive(false)
        }
    }

    BackHandler(enabled = isActive) {
        if (currentSection != null) {
            currentSectionName = null
        } else {
            onBack()
        }
    }

    AnimatedContent(
        targetState = currentSection,
        transitionSpec = {
            if (!animationsEnabled) {
                EnterTransition.None togetherWith ExitTransition.None
            } else if (targetState != null) {
                (slideInHorizontally(animationSpec = tween(220)) { it / 3 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(animationSpec = tween(180)) { -it / 4 } + fadeOut(tween(180)))
            } else {
                (slideInHorizontally(animationSpec = tween(220)) { -it / 3 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(animationSpec = tween(180)) { it / 4 } + fadeOut(tween(180)))
            }
        },
        label = "settings_section_transition",
        modifier = modifier.fillMaxSize()
    ) { section ->
        if (section == null) {
            SettingsMenuScreen(
                baseCurrency = baseCurrency,
                accountsCount = accounts.size,
                currentLanguage = currentLanguage,
                appMode = appMode,
                onSelectSetting = { currentSectionName = it.name },
                viewModel = viewModel
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.background)
            ) {
                // Space-saving sub-page header with dark navy blue background blending with settings windows
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkNavyBackground)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { currentSectionName = null },
                        modifier = Modifier.testTag("settings_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Settings",
                            tint = PureWhite,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (section) {
                                SettingsSection.ANIMATIONS_AND_VISUAL_EFFECTS -> "Appearance, Theme & Motion"
                                SettingsSection.BACKUP_AND_RESTORE -> "Cloud Backup & Restore"
                                else -> section.title
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (appMode != AppMode.PRO || section == SettingsSection.APP_MODE) {
                            Text(
                                text = section.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey300,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                HorizontalDivider(color = DarkNavyBorder, thickness = 1.dp)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                ) {
                    when (section) {
                        SettingsSection.DEFAULT_BASE_CURRENCY -> {
                            DefaultBaseCurrencyDetailView(
                                baseCurrency = baseCurrency,
                                currencySymbol = currencySymbol,
                                currencyList = currencyList,
                                onSelectCurrency = { newCurr ->
                                    viewModel.setBaseCurrency(newCurr)
                                }
                            )
                        }
                        SettingsSection.APP_MODE -> {
                            AppModeDetailView(
                                viewModel = viewModel
                            )
                        }
                        SettingsSection.DATA_ENTRY_SETTINGS -> {
                            DataEntrySettingsDetailView(
                                viewModel = viewModel
                            )
                        }
                        SettingsSection.WIDGET_CUSTOMIZATION -> {
                            WidgetSettingsDetailView(
                                viewModel = viewModel
                            )
                        }
                        SettingsSection.AUTO_ENTRIES_SMS_SENSOR -> {
                            AutoEntriesSmsSensorDetailView(
                                viewModel = viewModel
                            )
                        }
                        SettingsSection.ACCOUNTS_AND_GROUPINGS -> {
                            AccountsGroupingsDetailView(
                                accounts = accounts,
                                baseCurrency = baseCurrency,
                                currencySymbol = currencySymbol,
                                totalAccountWealth = totalAccountWealth,
                                onAddAccount = { showAddAccountDialog = true },
                                onEditAccount = { accountToEdit = it },
                                onDeleteAccount = { viewModel.deleteAccount(it) },
                                onTransfer = { showTransferDialog = true },
                                accountGroupOrder = accountGroupOrder,
                                onMoveAccount = { id, up -> viewModel.moveAccountOrder(id, up) },
                                onMoveAccountGroup = { grp, up -> viewModel.moveAccountGroupOrder(grp, up) },
                                onResetAccountOrder = { viewModel.resetAccountOrder() },
                                onResetAccountGroupOrder = { viewModel.resetAccountGroupOrder() }
                            )
                        }
                        SettingsSection.ALLOCATION_AND_STRATEGY_FRAMEWORK -> {
                            AllocationFrameworkDetailView(
                                frameworks = frameworks,
                                allocationPlan = allocationPlan,
                                allocationGroupsWithSubdivisions = allocationGroupsWithSubdivisions,
                                baseCurrency = baseCurrency,
                                onSelectFramework = { viewModel.selectFramework(it) },
                                onCreateFramework = {
                                    frameworkToEdit = null
                                    showFrameworkEditorDialog = true
                                },
                                onEditFramework = { fw ->
                                    frameworkToEdit = fw
                                    showFrameworkEditorDialog = true
                                },
                                onDeleteFramework = { fwId ->
                                    viewModel.deleteFramework(fwId)
                                },
                                onResetFrameworks = {
                                    viewModel.resetFrameworksToDefault()
                                },
                                onAddAllocationGroup = {
                                    preselectedGroupIdForSubdivision = null
                                    showAddAllocationDialog = true
                                },
                                onAddSubdivision = { groupId ->
                                    preselectedGroupIdForSubdivision = groupId
                                    showAddAllocationDialog = true
                                },
                                onEditGroup = { groupToEdit = it },
                                onEditSubdivision = { subdivisionToEdit = it },
                                onDeleteGroup = { groupToDelete = it },
                                onDeleteSubdivision = { subdivisionToDelete = it }
                            )
                        }
                        SettingsSection.CATEGORIES_AND_SUB_CATEGORIES -> {
                            CategoriesSubcategoriesDetailView(
                                customCategories = customCategories,
                                onAddCategory = { showAddCategoryDialog = true },
                                onEditCategory = { categoryToEdit = it },
                                onAddSubcategoryToCustom = { cat, sub ->
                                    val updated = if (cat.subcategoriesCsv.isBlank()) sub else "${cat.subcategoriesCsv}, $sub"
                                    viewModel.updateCustomCategory(cat.copy(subcategoriesCsv = updated))
                                },
                                onAddSubcategoryToStandard = { standardCat, sub ->
                                    val existing = customCategories.firstOrNull { it.name.equals(standardCat, ignoreCase = true) }
                                    if (existing != null) {
                                        val currentList = existing.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                                        if (!currentList.contains(sub)) {
                                            val updatedCsv = (currentList + sub).joinToString(", ")
                                            viewModel.updateCustomCategory(existing.copy(subcategoriesCsv = updatedCsv))
                                        }
                                    } else {
                                        val presetSubs = CategoryRegistry.getDefaultSubcategories(standardCat)
                                        val allSubs = (presetSubs + sub).distinct()
                                        viewModel.addCustomCategory(
                                            name = standardCat,
                                            type = if (CategoryRegistry.incomeCategories.containsKey(standardCat)) "INCOME" else "EXPENSE",
                                            subcategories = allSubs
                                        )
                                    }
                                },
                                onMoveCategory = { isExpense, catName, up, currOrder ->
                                    viewModel.moveCategoryOrder(isExpense, catName, up, currOrder)
                                },
                                onMoveSubcategory = { catName, subName, up, currSubs ->
                                    viewModel.moveSubcategoryOrder(catName, subName, up, currSubs)
                                },
                                onResetCategoryOrder = { isExpense ->
                                    viewModel.resetCategoryOrder(isExpense)
                                },
                                onResetSubcategoryOrder = { catName ->
                                    viewModel.resetSubcategoryOrder(catName)
                                }
                            )
                        }
                        SettingsSection.TRANSFER_RATES_GUIDE_AND_AI -> {
                            TransferRatesGuideAiDetailView(
                                transferRateGuides = transferRateGuides,
                                tariffSchedules = tariffSchedules,
                                tariffFeeSettings = tariffFeeSettings,
                                onUpdateTariffFeeSettings = { update -> viewModel.updateTariffFeeSettings(update) },
                                currencySymbol = currencySymbol,
                                baseCurrency = baseCurrency,
                                onAddGuide = { showAddRateGuideDialog = true },
                                onEditGuide = { rateGuideToEdit = it },
                                onDeleteGuide = { viewModel.deleteTransferRateGuide(it) },
                                onSaveTariffTier = { schedId, tier -> viewModel.saveTariffTier(schedId, tier) },
                                onDeleteTariffTier = { schedId, tierId -> viewModel.deleteTariffTier(schedId, tierId) },
                                onResetTariffSchedules = { viewModel.resetTariffSchedulesToDefault() }
                            )
                        }
                        SettingsSection.LANGUAGE_SETTINGS -> {
                            LanguageSettingsDetailView(
                                currentLanguage = currentLanguage,
                                onSelectLanguage = { newLang ->
                                    viewModel.setAppLanguage(newLang)
                                }
                            )
                        }
                        SettingsSection.SECURITY_AND_APP_LOCK -> {
                            SecuritySettingsDetailView(
                                activity = context as? FragmentActivity
                            )
                        }
                        SettingsSection.APPEARANCE_LAYOUT -> {
                            AppearanceLayoutDetailView(
                                viewModel = viewModel
                            )
                        }
                        SettingsSection.ANIMATIONS_AND_VISUAL_EFFECTS -> {
                            AnimationsVisualEffectsDetailView(
                                viewModel = viewModel,
                                onOpenLayoutSettings = { currentSectionName = SettingsSection.APPEARANCE_LAYOUT.name }
                            )
                        }
                        SettingsSection.ENTRY_REMINDERS -> {
                            EntryRemindersDetailView()
                        }
                        SettingsSection.BACKUP_AND_RESTORE -> {
                            LocalBackupDetailView(
                                viewModel = viewModel
                            )
                        }
                        SettingsSection.RESET_AND_FRESH_START -> {
                            ResetFreshStartScreen(
                                viewModel = viewModel,
                                activity = context as? FragmentActivity,
                                onStartFreshToHome = {
                                    currentSectionName = null
                                    onNavigateToHome()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // ================= MODAL: ADD ACCOUNT WITH GROUP SUPPORT =================
    if (showAddAccountDialog) {
        AddAccountDialog(
            baseCurrency = baseCurrency,
            onDismiss = { showAddAccountDialog = false },
            onConfirm = { name, group, type, curr, initialBal ->
                viewModel.addAccountWithGroup(name, group, type, curr, initialBal)
                showAddAccountDialog = false
            }
        )
    }

    // ================= MODAL: EDIT / RENAME ACCOUNT =================
    if (accountToEdit != null) {
        val targetAccount = accountToEdit!!
        EditAccountDialog(
            account = targetAccount,
            onDismiss = { accountToEdit = null },
            onConfirm = { updated ->
                viewModel.updateAccount(updated)
                accountToEdit = null
            }
        )
    }

    // ================= MODAL: ADD CUSTOM CATEGORY =================
    if (showAddCategoryDialog) {
        AddCategoryDialog(
            onDismiss = { showAddCategoryDialog = false },
            onConfirm = { name, type, subcategories ->
                viewModel.addCustomCategory(name, type, subcategories)
                showAddCategoryDialog = false
            }
        )
    }

    // ================= MODAL: EDIT CUSTOM CATEGORY =================
    if (categoryToEdit != null) {
        val targetCat = categoryToEdit!!
        EditCategoryDialog(
            category = targetCat,
            onDismiss = { categoryToEdit = null },
            onConfirm = { updated ->
                if (targetCat.id != 0L) {
                    viewModel.updateCustomCategory(updated)
                } else {
                    viewModel.addCustomCategory(
                        name = updated.name,
                        type = updated.type,
                        subcategories = updated.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    )
                }
                categoryToEdit = null
            },
            onDelete = if (targetCat.id != 0L) {
                { catToDelete ->
                    viewModel.deleteCustomCategory(catToDelete)
                    categoryToEdit = null
                }
            } else null
        )
    }

    // ================= MODAL: CUSTOMIZE ALLOCATION FRAMEWORK =================
    if (showFrameworkEditorDialog) {
        AllocationFrameworkEditorDialog(
            initialFramework = frameworkToEdit,
            onDismiss = {
                showFrameworkEditorDialog = false
                frameworkToEdit = null
            },
            onSave = { updatedFw ->
                viewModel.saveAndSelectFramework(updatedFw)
                showFrameworkEditorDialog = false
                frameworkToEdit = null
            }
        )
    }

    // ================= MODAL: ADD ALLOCATION STRUCTURE (GROUP OR SUBDIVISION) =================
    if (showAddAllocationDialog) {
        AddAllocationStructureDialog(
            availableGroups = allocationGroups,
            preselectedGroupId = preselectedGroupIdForSubdivision,
            onDismiss = {
                showAddAllocationDialog = false
                preselectedGroupIdForSubdivision = null
            },
            onConfirmGroup = { name, pct, colorHex, notes ->
                viewModel.addAllocationGroup(name, pct, colorHex, notes)
                showAddAllocationDialog = false
                preselectedGroupIdForSubdivision = null
            },
            onConfirmSubdivision = { groupId, name, pct, flatAmt, notes ->
                viewModel.addAllocationSubdivision(groupId, name, pct, flatAmt, notes)
                showAddAllocationDialog = false
                preselectedGroupIdForSubdivision = null
            }
        )
    }

    // ================= MODAL: EDIT ALLOCATION GROUP =================
    if (groupToEdit != null) {
        val targetGroup = groupToEdit!!
        EditAllocationGroupDialog(
            group = targetGroup,
            onDismiss = { groupToEdit = null },
            onConfirm = { updated ->
                viewModel.updateAllocationGroup(updated)
                groupToEdit = null
            }
        )
    }

    // ================= MODAL: EDIT ALLOCATION SUBDIVISION =================
    if (subdivisionToEdit != null) {
        val targetSub = subdivisionToEdit!!
        EditAllocationSubdivisionDialog(
            subdivision = targetSub,
            availableGroups = allocationGroups,
            onDismiss = { subdivisionToEdit = null },
            onConfirm = { updated ->
                viewModel.updateAllocationSubdivision(updated)
                subdivisionToEdit = null
            }
        )
    }

    // ================= MODAL: CONFIRM DELETE GROUP =================
    if (groupToDelete != null) {
        val targetGroup = groupToDelete!!
        AlertDialog(
            onDismissRequest = { groupToDelete = null },
            title = { Text("Delete Allocation Group", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
            text = {
                Text(
                    text = "Are you sure you want to delete '${targetGroup.name}' and all of its subdivisions? This cannot be undone.",
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAllocationGroup(targetGroup)
                        groupToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonExpense,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Delete Group & Subdivisions", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { groupToDelete = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // ================= MODAL: CONFIRM DELETE SUBDIVISION =================
    if (subdivisionToDelete != null) {
        val targetSub = subdivisionToDelete!!
        AlertDialog(
            onDismissRequest = { subdivisionToDelete = null },
            title = { Text("Delete Subdivision", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
            text = {
                Text(
                    text = "Are you sure you want to remove the subdivision '${targetSub.name}'?",
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAllocationSubdivision(targetSub)
                        subdivisionToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonExpense,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Delete Subdivision", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { subdivisionToDelete = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // ================= MODAL: ADD TRANSFER RATE GUIDE =================
    if (showAddRateGuideDialog) {
        AddTransferRateGuideDialog(
            currencySymbol = currencySymbol,
            onDismiss = { showAddRateGuideDialog = false },
            onConfirm = { title, content, fee, pct ->
                viewModel.addTransferRateGuide(title, content, fee, pct)
                showAddRateGuideDialog = false
            }
        )
    }

    // ================= MODAL: EDIT TRANSFER RATE GUIDE =================
    if (rateGuideToEdit != null) {
        val targetGuide = rateGuideToEdit!!
        EditTransferRateGuideDialog(
            guide = targetGuide,
            currencySymbol = currencySymbol,
            onDismiss = { rateGuideToEdit = null },
            onConfirm = { updated ->
                viewModel.updateTransferRateGuide(updated)
                rateGuideToEdit = null
            }
        )
    }

    // ================= MODAL: DIRECT ACCOUNT TRANSFER =================
    if (showTransferDialog) {
        DirectTransferDialog(
            viewModel = viewModel,
            accounts = accounts,
            onDismiss = { showTransferDialog = false }
        )
    }
}

@Composable
private fun AddAccountDialog(
    baseCurrency: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, group: String, type: String, currency: String, initialBal: Double) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf("Banks") }
    var customGroup by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("CHECKING") }
    val currency by remember { mutableStateOf(baseCurrency) }
    var initialBalStr by remember { mutableStateOf("") }

    val presetGroups = listOf("Banks", "Investments", "Cash", "Mobile Money", "Savings")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Financial Account", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Account Name *") },
                    placeholder = { Text("e.g. CRDB Bank, NMB Vault, M-Pesa") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_account_name_input")
                )

                Text("Account Group (Optional Grouping)", fontSize = 12.sp, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetGroups.forEach { g ->
                        FilterChip(
                            selected = selectedGroup == g && customGroup.isBlank(),
                            onClick = {
                                selectedGroup = g
                                customGroup = ""
                            },
                            label = { Text(g, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colorScheme.surfaceVariant,
                                labelColor = colorScheme.onSurface,
                                selectedContainerColor = colorScheme.primaryContainer,
                                selectedLabelColor = colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = customGroup,
                    onValueChange = { customGroup = it },
                    label = { Text("Custom Group (e.g. Saccos, Crypto)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Account Classification", fontSize = 12.sp, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("CHECKING", "SAVINGS", "INVESTMENT", "CASH").forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colorScheme.surfaceVariant,
                                labelColor = colorScheme.onSurface,
                                selectedContainerColor = colorScheme.primaryContainer,
                                selectedLabelColor = colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = initialBalStr,
                    onValueChange = { initialBalStr = it },
                    label = { Text("Starting Balance") },
                    placeholder = { Text("0.00") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_account_balance_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bal = initialBalStr.toDoubleOrNull() ?: 0.0
                    val finalGroup = customGroup.ifBlank { selectedGroup }
                    if (name.isNotBlank()) {
                        onConfirm(name, finalGroup, type, currency, bal)
                    }
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Add Account", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditAccountDialog(
    account: AccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (AccountEntity) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(account.name) }
    var group by remember { mutableStateOf(account.group) }
    val type by remember { mutableStateOf(account.type) }
    var balanceStr by remember { mutableStateOf(String.format(Locale.US, "%.2f", account.currentBalance)) }
    var phoneNumbersCsv by remember { mutableStateOf(account.phoneNumbersCsv) }
    var accountNumbersCsv by remember { mutableStateOf(account.accountNumbersCsv) }
    var smsSenderIdsCsv by remember { mutableStateOf(account.smsSenderIdsCsv) }

    val presetGroups = listOf("Banks", "Investments", "Cash", "Mobile Money", "Savings")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit / Rename Account", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Account Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Group:", fontSize = 12.sp, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetGroups.forEach { g ->
                        FilterChip(
                            selected = group == g,
                            onClick = { group = g },
                            label = { Text(g, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colorScheme.surfaceVariant,
                                labelColor = colorScheme.onSurface,
                                selectedContainerColor = colorScheme.primaryContainer,
                                selectedLabelColor = colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text("Account Group (Custom)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = balanceStr,
                    onValueChange = { balanceStr = it },
                    label = { Text("Adjust Current Balance") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider()
                Text("SMS Auto-Detection Links (comma-separated)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.primary)
                OutlinedTextField(
                    value = phoneNumbersCsv,
                    onValueChange = { phoneNumbersCsv = it },
                    label = { Text("Phone Numbers") },
                    placeholder = { Text("e.g. 0712345678, 255712345678", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = accountNumbersCsv,
                    onValueChange = { accountNumbersCsv = it },
                    label = { Text("Account Numbers / Last 4") },
                    placeholder = { Text("e.g. 0152345678900, 4829", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = smsSenderIdsCsv,
                    onValueChange = { smsSenderIdsCsv = it },
                    label = { Text("SMS Sender IDs") },
                    placeholder = { Text("e.g. M-PESA, MPESA, CRDB", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bal = balanceStr.toDoubleOrNull() ?: account.currentBalance
                    val updated = account.copy(
                        name = name.ifBlank { account.name },
                        group = group.ifBlank { "General" },
                        type = type,
                        currentBalance = bal,
                        phoneNumbersCsv = phoneNumbersCsv.trim(),
                        accountNumbersCsv = accountNumbersCsv.trim(),
                        smsSenderIdsCsv = smsSenderIdsCsv.trim()
                    )
                    onConfirm(updated)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Save Changes", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun AddCategoryDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, type: String, subcategories: List<String>) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("EXPENSE") }
    var subcategoriesInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Custom Category", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == "EXPENSE",
                        onClick = { type = "EXPENSE" },
                        label = { Text("Expense") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colorScheme.surfaceVariant,
                            labelColor = colorScheme.onSurface,
                            selectedContainerColor = financeColors.expenseContainer,
                            selectedLabelColor = financeColors.expense
                        )
                    )
                    FilterChip(
                        selected = type == "INCOME",
                        onClick = { type = "INCOME" },
                        label = { Text("Income") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colorScheme.surfaceVariant,
                            labelColor = colorScheme.onSurface,
                            selectedContainerColor = financeColors.incomeContainer,
                            selectedLabelColor = financeColors.income
                        )
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Category Name *") },
                    placeholder = { Text("e.g. Software Subscriptions") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = subcategoriesInput,
                    onValueChange = { subcategoriesInput = it },
                    label = { Text("Subcategories (Comma separated)") },
                    placeholder = { Text("e.g. Cloud Hosting, AI Tools, VPN") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        val subs = subcategoriesInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        onConfirm(name, type, subs)
                    }
                },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Add Category", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditCategoryDialog(
    category: CustomCategoryEntity,
    onDismiss: () -> Unit,
    onConfirm: (CustomCategoryEntity) -> Unit,
    onDelete: ((CustomCategoryEntity) -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var name by remember { mutableStateOf(category.name) }
    var type by remember { mutableStateOf(category.type) }
    var subcategoriesInput by remember { mutableStateOf(category.subcategoriesCsv) }
    var newSubcategoryText by remember { mutableStateOf("") }

    val currentSubcategories = remember(subcategoriesInput) {
        subcategoriesInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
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
                    text = "Edit / Rename Category",
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                if (onDelete != null) {
                    IconButton(
                        onClick = { onDelete(category) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Delete Category",
                            tint = financeColors.expense,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = type == "EXPENSE",
                        onClick = { type = "EXPENSE" },
                        label = { Text("Expense") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colorScheme.surfaceVariant,
                            labelColor = colorScheme.onSurface,
                            selectedContainerColor = financeColors.expenseContainer,
                            selectedLabelColor = financeColors.expense
                        )
                    )
                    FilterChip(
                        selected = type == "INCOME",
                        onClick = { type = "INCOME" },
                        label = { Text("Income") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colorScheme.surfaceVariant,
                            labelColor = colorScheme.onSurface,
                            selectedContainerColor = financeColors.incomeContainer,
                            selectedLabelColor = financeColors.income
                        )
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Category Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Subcategories (${currentSubcategories.size}):",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                if (currentSubcategories.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        currentSubcategories.forEach { sub ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, financeColors.cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(sub, fontSize = 12.sp, color = colorScheme.onSurface)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    IconButton(
                                        onClick = {
                                            val updated = currentSubcategories.filter { it != sub }
                                            subcategoriesInput = updated.joinToString(", ")
                                        },
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove $sub",
                                            tint = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newSubcategoryText,
                        onValueChange = { newSubcategoryText = it },
                        placeholder = { Text("Add subcategory...", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val trimmed = newSubcategoryText.trim()
                            if (trimmed.isNotBlank() && !currentSubcategories.contains(trimmed)) {
                                val updated = currentSubcategories + trimmed
                                subcategoriesInput = updated.joinToString(", ")
                                newSubcategoryText = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NavyPrimary,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("Add", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedTextField(
                    value = subcategoriesInput,
                    onValueChange = { subcategoriesInput = it },
                    label = { Text("All Subcategories (Comma separated)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updated = category.copy(
                        name = name.ifBlank { category.name },
                        type = type,
                        subcategoriesCsv = subcategoriesInput
                    )
                    onConfirm(updated)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Save Changes", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun AddAllocationStructureDialog(
    availableGroups: List<AllocationGroupEntity>,
    preselectedGroupId: Long?,
    onDismiss: () -> Unit,
    onConfirmGroup: (name: String, percentage: Double, colorHex: String, notes: String) -> Unit,
    onConfirmSubdivision: (groupId: Long, name: String, percentageOfGroup: Double, flatAmount: Double, notes: String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var selectedTab by remember {
        mutableIntStateOf(if (preselectedGroupId != null) 1 else 0)
    }

    var groupName by remember { mutableStateOf("") }
    var groupPercentageStr by remember { mutableStateOf("") }
    var groupNotes by remember { mutableStateOf("") }
    var groupColorHex by remember { mutableStateOf("#047857") }

    var selectedGroupId by remember {
        mutableStateOf(preselectedGroupId ?: (availableGroups.firstOrNull()?.id ?: 0L))
    }
    var subName by remember { mutableStateOf("") }
    var subPercentageStr by remember { mutableStateOf("") }
    var subNotes by remember { mutableStateOf("") }
    var groupDropdownExpanded by remember { mutableStateOf(false) }

    val presetColors = listOf(
        "#047857" to "Green",
        "#1E3A8A" to "Blue",
        "#D97706" to "Amber",
        "#DC2626" to "Red",
        "#7C3AED" to "Purple",
        "#475569" to "Slate"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (selectedTab == 0) "Add Allocation Group" else "Add Subdivision within Group",
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = { selectedTab = 0 },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selectedTab == 0) colorScheme.surface else Color.Transparent,
                        shadowElevation = if (selectedTab == 0) 1.dp else 0.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "New Group",
                            fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == 0) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    Surface(
                        onClick = {
                            if (availableGroups.isNotEmpty()) {
                                selectedTab = 1
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                        color = if (selectedTab == 1) colorScheme.surface else Color.Transparent,
                        shadowElevation = if (selectedTab == 1) 1.dp else 0.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "New Subdivision",
                            fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                            color = if (availableGroups.isEmpty()) {
                                colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            } else if (selectedTab == 1) {
                                colorScheme.onSurface
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }

                if (selectedTab == 0) {
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it },
                        label = { Text("Group Name *") },
                        placeholder = { Text("e.g. Needs, Wants, Tithe, Family Support") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = groupPercentageStr,
                        onValueChange = { groupPercentageStr = it },
                        label = { Text("Target % of Total Income (e.g. 50) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Accent Theme Color", fontSize = 12.sp, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        presetColors.forEach { (hex, _) ->
                            val color = try { Color(android.graphics.Color.parseColor(hex)) } catch (_: Exception) { ForestGreenPrimary }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .clickable { groupColorHex = hex }
                                    .then(
                                        if (groupColorHex == hex) Modifier.border(2.5.dp, colorScheme.onSurface, CircleShape) else Modifier
                                    )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = groupNotes,
                        onValueChange = { groupNotes = it },
                        label = { Text("Group Purpose / Notes") },
                        placeholder = { Text("e.g. Mandatory monthly essentials") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    if (availableGroups.isEmpty()) {
                        Text("Please create at least one allocation group first.", color = financeColors.expense, fontSize = 12.sp)
                    } else {
                        val currentGroup = availableGroups.find { it.id == selectedGroupId } ?: availableGroups.first()

                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = "${currentGroup.name} (${currentGroup.targetPercentage.toInt()}%)",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Parent Group *") },
                                trailingIcon = {
                                    IconButton(onClick = { groupDropdownExpanded = true }) {
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Group")
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            DropdownMenu(
                                expanded = groupDropdownExpanded,
                                onDismissRequest = { groupDropdownExpanded = false }
                            ) {
                                availableGroups.forEach { grp ->
                                    DropdownMenuItem(
                                        text = { Text("${grp.name} (${grp.targetPercentage.toInt()}% of income)") },
                                        onClick = {
                                            selectedGroupId = grp.id
                                            groupDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = subName,
                            onValueChange = { subName = it },
                            label = { Text("Subdivision Name *") },
                            placeholder = { Text("e.g. Rent, Groceries, Electricity, Fitness") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = subPercentageStr,
                            onValueChange = { subPercentageStr = it },
                            label = { Text("Share of this Group % (e.g. 50) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        val parsedSubPct = subPercentageStr.toDoubleOrNull() ?: 0.0
                        if (parsedSubPct > 0) {
                            val totalShare = (currentGroup.targetPercentage * parsedSubPct) / 100.0
                            Text(
                                text = "Equivalent to ${String.format(Locale.US, "%.1f", totalShare)}% of your total income.",
                                fontSize = 11.sp,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedTextField(
                            value = subNotes,
                            onValueChange = { subNotes = it },
                            label = { Text("Subdivision Notes") },
                            placeholder = { Text("e.g. Weekly supermarket shopping") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (selectedTab == 0) {
                Button(
                    onClick = {
                        val parsed = groupPercentageStr.toDoubleOrNull() ?: 0.0
                        if (groupName.isNotBlank() && parsed > 0) {
                            onConfirmGroup(groupName.trim(), parsed, groupColorHex, groupNotes.trim())
                        }
                    },
                    enabled = groupName.isNotBlank() && (groupPercentageStr.toDoubleOrNull() ?: 0.0) > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Save Group", fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = {
                        val parsed = subPercentageStr.toDoubleOrNull() ?: 0.0
                        if (subName.isNotBlank() && parsed > 0 && selectedGroupId > 0) {
                            onConfirmSubdivision(selectedGroupId, subName.trim(), parsed, 0.0, subNotes.trim())
                        }
                    },
                    enabled = subName.isNotBlank() && (subPercentageStr.toDoubleOrNull() ?: 0.0) > 0 && selectedGroupId > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Save Subdivision", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditAllocationGroupDialog(
    group: AllocationGroupEntity,
    onDismiss: () -> Unit,
    onConfirm: (AllocationGroupEntity) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(group.name) }
    var percentageStr by remember { mutableStateOf(group.targetPercentage.toString()) }
    var notes by remember { mutableStateOf(group.notes) }
    var colorHex by remember { mutableStateOf(group.colorHex) }

    val presetColors = listOf(
        "#047857" to "Green",
        "#1E3A8A" to "Blue",
        "#D97706" to "Amber",
        "#DC2626" to "Red",
        "#7C3AED" to "Purple",
        "#475569" to "Slate"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Allocation Group", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = percentageStr,
                    onValueChange = { percentageStr = it },
                    label = { Text("Target % of Total Income *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Theme Color", fontSize = 12.sp, color = colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    presetColors.forEach { (hex, _) ->
                        val color = try { Color(android.graphics.Color.parseColor(hex)) } catch (_: Exception) { ForestGreenPrimary }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(color)
                                .clickable { colorHex = hex }
                                .then(
                                    if (colorHex == hex) Modifier.border(2.5.dp, colorScheme.onSurface, CircleShape) else Modifier
                                )
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Group Notes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = percentageStr.toDoubleOrNull() ?: group.targetPercentage
                    if (name.isNotBlank()) {
                        onConfirm(group.copy(name = name.trim(), targetPercentage = parsed, colorHex = colorHex, notes = notes.trim()))
                    }
                },
                enabled = name.isNotBlank() && (percentageStr.toDoubleOrNull() ?: 0.0) > 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Save Changes", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditAllocationSubdivisionDialog(
    subdivision: AllocationSubdivisionEntity,
    availableGroups: List<AllocationGroupEntity>,
    onDismiss: () -> Unit,
    onConfirm: (AllocationSubdivisionEntity) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(subdivision.name) }
    var percentageStr by remember { mutableStateOf(subdivision.percentageOfGroup.toString()) }
    var notes by remember { mutableStateOf(subdivision.notes) }
    var selectedGroupId by remember { mutableStateOf(subdivision.groupId) }
    var groupDropdownExpanded by remember { mutableStateOf(false) }

    val currentGroup = availableGroups.find { it.id == selectedGroupId } ?: availableGroups.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Subdivision", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (availableGroups.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = "${currentGroup?.name ?: "Group"} (${currentGroup?.targetPercentage?.toInt() ?: 0}%)",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Parent Group") },
                            trailingIcon = {
                                IconButton(onClick = { groupDropdownExpanded = true }) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Group")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        DropdownMenu(
                            expanded = groupDropdownExpanded,
                            onDismissRequest = { groupDropdownExpanded = false }
                        ) {
                            availableGroups.forEach { grp ->
                                DropdownMenuItem(
                                    text = { Text("${grp.name} (${grp.targetPercentage.toInt()}%)") },
                                    onClick = {
                                        selectedGroupId = grp.id
                                        groupDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subdivision Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = percentageStr,
                    onValueChange = { percentageStr = it },
                    label = { Text("Share of this Group % *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                val parsedSubPct = percentageStr.toDoubleOrNull() ?: 0.0
                if (parsedSubPct > 0 && currentGroup != null) {
                    val totalShare = (currentGroup.targetPercentage * parsedSubPct) / 100.0
                    Text(
                        text = "Equivalent to ${String.format(Locale.US, "%.1f", totalShare)}% of total income.",
                        fontSize = 11.sp,
                        color = colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Purpose") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = percentageStr.toDoubleOrNull() ?: subdivision.percentageOfGroup
                    if (name.isNotBlank()) {
                        onConfirm(subdivision.copy(name = name.trim(), groupId = selectedGroupId, percentageOfGroup = parsed, notes = notes.trim()))
                    }
                },
                enabled = name.isNotBlank() && (percentageStr.toDoubleOrNull() ?: 0.0) > 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Save Changes", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun AddTransferRateGuideDialog(
    currencySymbol: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, content: String, defaultFee: Double, percentageRate: Double) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var defaultFeeStr by remember { mutableStateOf("") }
    var percentageRateStr by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transfer Rates Guide & AI", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Input or paste your transfer fees schedule. AI will use these rules to suggest fees during data entry.",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Guide Title *") },
                    placeholder = { Text("e.g. Bank Wire / Mobile Money Tariff") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Paste Rates Sheet / Tariff Guide") },
                    placeholder = { Text("e.g. Free up to 10k, 1,500 TSh for 10k-50k, 2% thereafter") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = defaultFeeStr,
                        onValueChange = { defaultFeeStr = it },
                        label = { Text("Base Fee ($currencySymbol)") },
                        placeholder = { Text("1500") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = percentageRateStr,
                        onValueChange = { percentageRateStr = it },
                        label = { Text("Rate (%)") },
                        placeholder = { Text("1.5") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val fee = defaultFeeStr.toDoubleOrNull() ?: 0.0
                    val pct = percentageRateStr.toDoubleOrNull() ?: 0.0
                    if (title.isNotBlank()) {
                        onConfirm(title, content, fee, pct)
                    }
                },
                enabled = title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Save Guide", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditTransferRateGuideDialog(
    guide: TransferRateGuideEntity,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onConfirm: (TransferRateGuideEntity) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var title by remember { mutableStateOf(guide.title) }
    var content by remember { mutableStateOf(guide.rawContent) }
    var defaultFeeStr by remember { mutableStateOf(guide.defaultFee.toString()) }
    var percentageRateStr by remember { mutableStateOf(guide.percentageRate.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit / Update Rate Guide", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Guide Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Rates Sheet / Tariff Content") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = defaultFeeStr,
                        onValueChange = { defaultFeeStr = it },
                        label = { Text("Base Fee ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = percentageRateStr,
                        onValueChange = { percentageRateStr = it },
                        label = { Text("Rate (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val fee = defaultFeeStr.toDoubleOrNull() ?: guide.defaultFee
                    val pct = percentageRateStr.toDoubleOrNull() ?: guide.percentageRate
                    val updated = guide.copy(
                        title = title.ifBlank { guide.title },
                        rawContent = content,
                        defaultFee = fee,
                        percentageRate = pct
                    )
                    onConfirm(updated)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Save Changes", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun DirectTransferDialog(
    viewModel: FinanceViewModel,
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    var fromAccountId by remember { mutableStateOf<Long?>(accounts.firstOrNull()?.id) }
    var toAccountId by remember {
        mutableStateOf<Long?>(accounts.firstOrNull { it.id != accounts.firstOrNull()?.id }?.id)
    }
    var fromExpanded by remember { mutableStateOf(false) }
    var toExpanded by remember { mutableStateOf(false) }
    var amountStr by remember { mutableStateOf("") }
    var feeStr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val fromAccount = accounts.find { it.id == fromAccountId }
    val toAccount = accounts.find { it.id == toAccountId }
    val sameAccountError = fromAccountId != null && fromAccountId == toAccountId
    val tariffSchedules by viewModel.tariffSchedules.collectAsState()
    val parsedAmount = amountStr.replace(",", "").toDoubleOrNull() ?: 0.0
    val suggestedFees = remember(tariffSchedules, fromAccount, toAccount, parsedAmount) {
        if (parsedAmount > 0.0) {
            TransferTariffMatcher.suggestForTransfer(tariffSchedules, fromAccount, toAccount, parsedAmount)
        } else emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transfer Between Accounts", fontWeight = FontWeight.Bold, color = colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (accounts.size < 2) {
                    Text(
                        text = "You need at least two accounts to perform an inter-account transfer.",
                        fontSize = 12.5.sp,
                        color = financeColors.warning
                    )
                } else {
                    // FROM Account Dropdown Selector
                    Text("From Account *", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, financeColors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { fromExpanded = true }
                                .testTag("transfer_from_account_selector")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = fromAccount?.name ?: "Select source account",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    fromAccount?.let { acc ->
                                        Text(
                                            text = "Balance: ${acc.currency} ${String.format(Locale.US, "%,.2f", acc.currentBalance)}",
                                            fontSize = 11.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Select From Account", tint = colorScheme.onSurfaceVariant)
                            }
                        }
                        DropdownMenu(
                            expanded = fromExpanded,
                            onDismissRequest = { fromExpanded = false }
                        ) {
                            accounts.forEach { acc ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${acc.currency} ${String.format(Locale.US, "%,.2f", acc.currentBalance)}",
                                                fontSize = 11.sp,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        fromAccountId = acc.id
                                        if (toAccountId == acc.id) {
                                            toAccountId = accounts.firstOrNull { it.id != acc.id }?.id
                                        }
                                        fromExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // TO Account Dropdown Selector (excludes currently chosen From Account)
                    Text("To Account *", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (sameAccountError) colorScheme.error else financeColors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { toExpanded = true }
                                .testTag("transfer_to_account_selector")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = toAccount?.name ?: "Select destination account",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    toAccount?.let { acc ->
                                        Text(
                                            text = "Balance: ${acc.currency} ${String.format(Locale.US, "%,.2f", acc.currentBalance)}",
                                            fontSize = 11.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Select To Account", tint = colorScheme.onSurfaceVariant)
                            }
                        }
                        DropdownMenu(
                            expanded = toExpanded,
                            onDismissRequest = { toExpanded = false }
                        ) {
                            accounts.filter { it.id != fromAccountId }.forEach { acc ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(acc.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${acc.currency} ${String.format(Locale.US, "%,.2f", acc.currentBalance)}",
                                                fontSize = 11.sp,
                                                color = colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        toAccountId = acc.id
                                        toExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    if (sameAccountError) {
                        Text(
                            text = "Source and destination accounts must be different.",
                            fontSize = 11.5.sp,
                            color = colorScheme.error
                        )
                    }

                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text("Transfer Amount *") },
                        placeholder = { Text("0.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = feeStr,
                        onValueChange = { feeStr = it },
                        label = { Text("Transfer Fee (Optional)") },
                        placeholder = { Text("0.00") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (suggestedFees.isNotEmpty()) {
                        val currencySym = CurrencyService.getSymbol(fromAccount?.currency ?: "TZS")
                        Text(
                            text = "Suggested Tariff Fees (tap to apply for this entry only)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            suggestedFees.take(5).forEach { match ->
                                val feeFormatted = if (match.totalFee == 0.0) "Free"
                                else "$currencySym${String.format(Locale.US, "%,.0f", match.totalFee)}"
                                AssistChip(
                                    onClick = {
                                        feeStr = if (match.totalFee % 1.0 == 0.0) {
                                            match.totalFee.toLong().toString()
                                        } else {
                                            match.totalFee.toString()
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = "${match.schedule.rail.shortTitle}: $feeFormatted",
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    border = if (match.isRecommendedRoute) {
                                        BorderStroke(1.dp, colorScheme.primary)
                                    } else {
                                        BorderStroke(1.dp, financeColors.cardBorder)
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Transfer Note") },
                        placeholder = { Text("e.g. Monthly Savings Sweep") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            val amt = amountStr.toDoubleOrNull() ?: 0.0
            val fee = feeStr.toDoubleOrNull() ?: 0.0
            Button(
                onClick = {
                    if (fromAccountId != null && toAccountId != null && fromAccountId != toAccountId && amt > 0) {
                        viewModel.recordComprehensiveTransaction(
                            title = "Transfer: ${fromAccount?.name} → ${toAccount?.name}",
                            amount = amt,
                            currency = fromAccount?.currency ?: "TZS",
                            type = "TRANSFER",
                            category = "Transfers & Movements",
                            subcategory = "Inter-Account Sweep",
                            notes = note,
                            fromAccountId = fromAccountId,
                            toAccountId = toAccountId,
                            transferRateOrFee = fee
                        )
                        onDismiss()
                    }
                },
                enabled = accounts.size >= 2 && fromAccountId != null && toAccountId != null && !sameAccountError && amt > 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                )
            ) {
                Text("Execute Transfer", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ImportPreviewDialog(
    parseResult: ExcelDataService.ImportParseResult,
    accounts: List<AccountEntity>,
    baseCurrency: String,
    onDismiss: () -> Unit,
    onConfirmImport: (List<TransactionEntity>) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    var selectedTargetAccountId by remember { mutableStateOf<Long?>(null) }
    val transactions = parseResult.transactions

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.TableChart,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Extract Entries into Personal Info",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = parseResult.fileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${transactions.size} Records Detected",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${parseResult.detectedCategories.size} Categories • ${parseResult.detectedAccounts.size} Accounts",
                                fontSize = 12.sp,
                                color = colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        Text(
                            text = "✓ Any missing categories, subcategories, or accounts from this file will be automatically added to your database.",
                            fontSize = 11.sp,
                            color = colorScheme.onPrimaryContainer,
                            lineHeight = 15.sp
                        )
                    }
                }

                if (parseResult.warningMessages.isNotEmpty()) {
                    Text(
                        text = parseResult.warningMessages.first(),
                        fontSize = 11.sp,
                        color = financeColors.warning
                    )
                }

                if (accounts.isNotEmpty()) {
                    var showAccountDropdown by remember { mutableStateOf(false) }
                    val targetAccount = accounts.find { it.id == selectedTargetAccountId }

                    Column {
                        Text(
                            text = "Link to Account (Optional)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box {
                            OutlinedButton(
                                onClick = { showAccountDropdown = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, financeColors.cardBorder),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.onSurface)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = targetAccount?.let { "${it.name} (${it.currency})" } ?: "Keep Original / Standard",
                                        fontSize = 13.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                    )
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = colorScheme.onSurfaceVariant)
                                }
                            }
                            DropdownMenu(
                                expanded = showAccountDropdown,
                                onDismissRequest = { showAccountDropdown = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Keep Original / Standard") },
                                    onClick = {
                                        selectedTargetAccountId = null
                                        showAccountDropdown = false
                                    }
                                )
                                accounts.forEach { acc ->
                                    DropdownMenuItem(
                                        text = { Text("${acc.name} (${acc.currency})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        onClick = {
                                            selectedTargetAccountId = acc.id
                                            showAccountDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Preview of Attached Records:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, financeColors.cardBorder, RoundedCornerShape(8.dp))
                        .padding(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(transactions.take(20)) { tx ->
                        val isIncome = tx.type.equals("INCOME", ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tx.title,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${tx.category}${if (tx.subcategory.isNotBlank()) " • ${tx.subcategory}" else ""}",
                                        fontSize = 10.sp,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = String.format(Locale.US, "%,.2f", tx.amount),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isIncome) financeColors.income else financeColors.expense
                                )
                            }
                        }
                    }

                    if (transactions.size > 20) {
                        item {
                            Text(
                                text = "+ ${transactions.size - 20} more records in attached sheet",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalTransactions = if (selectedTargetAccountId != null) {
                        transactions.map { it.copy(fromAccountId = selectedTargetAccountId) }
                    } else {
                        transactions
                    }
                    onConfirmImport(finalTransactions)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ForestGreenPrimary,
                    contentColor = PureWhite
                ),
                shape = RoundedCornerShape(8.dp),
                enabled = transactions.isNotEmpty(),
                modifier = Modifier.testTag("confirm_import_button")
            ) {
                Text("Add to Personal Info (${transactions.size})", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
            ) {
                Text("Cancel")
            }
        }
    )
}
