package com.example.ui.components

import android.app.DatePickerDialog
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.AccountEntity
import com.example.domain.CategoryRegistry
import com.example.domain.DataEntryConfig
import com.example.domain.DescriptionWordService
import com.example.domain.LanguageService
import com.example.domain.OptionalEntryField
import com.example.domain.PastEntryRecord
import com.example.domain.TransferCategory
import com.example.domain.TransferRail
import com.example.domain.TransferTariffMatcher
import com.example.domain.storage.ReceiptStorageManager
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

private enum class PickerMode {
    ACCOUNTS,
    CATEGORIES,
    NOTES
}

@Composable
fun ComprehensiveEntryDialog(
    viewModel: FinanceViewModel,
    initialType: String = "EXPENSE",
    initialAccountId: Long? = null,
    onDismiss: () -> Unit,
    onOpenSettings: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val currentLanguage by LanguageService.currentLanguage.collectAsState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Always keep phone keyboard minimized when filling a new entry on Account, Category, Amount segments
    LaunchedEffect(Unit) {
        keyboardController?.hide()
        focusManager.clearFocus()
    }

    val allAccounts by viewModel.accounts.collectAsState()
    val visibleAccounts by viewModel.visibleAccounts.collectAsState()
    val accounts = remember(visibleAccounts, allAccounts) {
        visibleAccounts.ifEmpty { allAccounts }
    }
    val visibleExpenseCats by viewModel.visibleExpenseCatalogCategories.collectAsState()
    val visibleIncomeCats by viewModel.visibleIncomeCatalogCategories.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val customCategories by viewModel.customCategories.collectAsState()
    val tariffSchedules by viewModel.tariffSchedules.collectAsState()
    val tariffFeeSettings by viewModel.tariffFeeSettings.collectAsState()
    val dataEntryConfig by viewModel.dataEntryConfig.collectAsState()

    var selectedType by remember { mutableStateOf(initialType) } // "INCOME", "EXPENSE", "TRANSFER"
    var amountStr by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var transferFeeStr by remember { mutableStateOf("") }
    var feeManuallyEdited by remember { mutableStateOf(false) }
    var selectedFeeRailOverride by remember { mutableStateOf<TransferRail?>(null) }
    var feeStatusMessage by remember { mutableStateOf<String?>(null) }
    var feeHasNoTariffMatch by remember { mutableStateOf(false) }
    var showFeeDialog by remember { mutableStateOf(false) }
    var activeTransferAccountTarget by remember { mutableStateOf("FROM") } // "FROM" or "TO"
    var isSaving by remember { mutableStateOf(false) }
    var userExplicitlyPickedAccount by remember { mutableStateOf(initialAccountId != null) }
    var userExplicitlyPickedToAccount by remember { mutableStateOf(false) }
    var userExplicitlyPickedCategory by remember { mutableStateOf(false) }
    // Inline Settings -> Accounts & Categories overlay triggered by the picker pencil shortcut (preserves full unsaved draft!)
    var inlineSettingsTab by remember { mutableStateOf<Int?>(null) }
    var deletedOrHiddenNotice by remember { mutableStateOf<String?>(null) }

    // Group Recording mode state (expenses only, shown only when enabled in Data Entry Settings)
    var isGroupMode by remember { mutableStateOf(false) }
    var groupRows by remember { mutableStateOf(listOf(GroupRowDraft(), GroupRowDraft())) }
    var showDiscardGroupConfirm by remember { mutableStateOf(false) }
    val groupPageScrollState = rememberScrollState()
    var groupSectionTopPx by remember { mutableIntStateOf(0) }
    var groupAutoScrollTrigger by remember { mutableIntStateOf(0) }
    var groupRowAddScrollTrigger by remember { mutableIntStateOf(0) }

    // Scroll the page up automatically ONLY when the user selects the grouping icon
    LaunchedEffect(groupAutoScrollTrigger) {
        if (groupAutoScrollTrigger > 0 && isGroupMode && selectedType == "EXPENSE") {
            withFrameNanos { }
            delay(60)
            withFrameNanos { }
            val target = groupSectionTopPx.coerceIn(0, groupPageScrollState.maxValue)
            groupPageScrollState.animateScrollTo(target)
        }
    }

    // Keep scrolling smoothly as the user adds more group entry rows
    LaunchedEffect(groupRowAddScrollTrigger) {
        if (groupRowAddScrollTrigger > 0 && isGroupMode && selectedType == "EXPENSE") {
            withFrameNanos { }
            delay(80)
            withFrameNanos { }
            groupPageScrollState.animateScrollTo(groupPageScrollState.maxValue)
        }
    }

    // Reset page scroll when exiting group mode
    LaunchedEffect(isGroupMode) {
        if (!isGroupMode && groupPageScrollState.value != 0) {
            groupPageScrollState.scrollTo(0)
        }
    }

    // Recurrence / Next Expense Plan state
    var showRecurrenceDialog by remember { mutableStateOf(false) }
    var selectedRecurrenceType by remember { mutableStateOf<String?>(null) } // null, "MONTHLY", "NO_MONTHS", "CUSTOMIZABLE"
    var customIntervalDays by remember { mutableIntStateOf(30) }
    var customIntervalStr by remember { mutableStateOf("30") }

    // Custom description words dialog state
    var showCustomizeDescriptionWordsDialog by remember { mutableStateOf(false) }
    var wordCustomizationRefreshTrigger by remember { mutableIntStateOf(0) }

    // Receipt photo attachment state & image picker launcher
    val coroutineScope = rememberCoroutineScope()
    var attachedReceiptPath by remember { mutableStateOf<String?>(null) }
    var receiptCommitted by remember { mutableStateOf(false) }
    val latestReceiptPath = rememberUpdatedState(attachedReceiptPath)
    val latestReceiptCommitted = rememberUpdatedState(receiptCommitted)

    // Delete any uncommitted receipt photo if the user cancels/dismisses the dialog
    DisposableEffect(Unit) {
        onDispose {
            val orphanPath = latestReceiptPath.value
            if (!orphanPath.isNullOrBlank() && !latestReceiptCommitted.value) {
                CoroutineScope(Dispatchers.IO).launch {
                    ReceiptStorageManager.deleteReceipt(orphanPath)
                }
            }
        }
    }

    val attachedReceiptBitmap by produceState<Bitmap?>(initialValue = null, key1 = attachedReceiptPath) {
        value = if (!attachedReceiptPath.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                ReceiptStorageManager.loadReceiptBitmap(attachedReceiptPath, 320)
            }
        } else {
            null
        }
    }
    val receiptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val previousPath = attachedReceiptPath
                val savedPath = withContext(Dispatchers.IO) {
                    ReceiptStorageManager.saveReceiptFromUri(context, uri)
                }
                if (savedPath != null) {
                    attachedReceiptPath = savedPath
                    receiptCommitted = false
                    if (!previousPath.isNullOrBlank() && previousPath != savedPath) {
                        withContext(Dispatchers.IO) {
                            ReceiptStorageManager.deleteReceipt(previousPath)
                        }
                    }
                } else {
                    viewModel.showMessage(LanguageService.getLocalizedString(context, R.string.entry_err_receipt_save))
                }
            }
        }
    }

    // Open with Amount focused and keypad ready for faster entry
    var isSelectionAreaVisible by remember { mutableStateOf(false) }
    var showKeypad by remember { mutableStateOf(true) }
    // Active bottom picker mode: ACCOUNTS, CATEGORIES, or NOTES
    var activePickerMode by remember { mutableStateOf(PickerMode.ACCOUNTS) }

    // Mutually exclusive keyboard contract: numeric keypad and system typing keyboard never coexist.
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(isImeVisible) {
        if (isImeVisible && !wasImeVisible) {
            showKeypad = false
            isSelectionAreaVisible = false
        }
        wasImeVisible = isImeVisible
    }
    LaunchedEffect(showKeypad) {
        if (showKeypad) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    // Date
    val calendar = remember { Calendar.getInstance() }
    var selectedDateMillis by remember { mutableLongStateOf(calendar.timeInMillis) }

    // Account Selection — NEVER key remember on `accounts` (live balance updates would wipe user selection!)
    var selectedAccountId by remember(initialAccountId) { mutableStateOf<Long?>(initialAccountId) }
    var toAccountId by remember(initialAccountId) { mutableStateOf<Long?>(null) }
    var hadAccountSelectionBeforeSettings by remember { mutableStateOf(false) }
    var hadToAccountSelectionBeforeSettings by remember { mutableStateOf(false) }
    var hadCategorySelectionBeforeSettings by remember { mutableStateOf(false) }

    LaunchedEffect(accounts, initialAccountId, inlineSettingsTab) {
        if (accounts.isEmpty()) return@LaunchedEffect
        val currentValid = selectedAccountId != null && accounts.any { it.id == selectedAccountId }
        if (selectedAccountId != null && !currentValid && (userExplicitlyPickedAccount || hadAccountSelectionBeforeSettings)) {
            // Selected account was deleted or hidden while in Settings -> clear it and prompt for a new choice
            selectedAccountId = null
            hadAccountSelectionBeforeSettings = false
            deletedOrHiddenNotice = LanguageService.getLocalizedString(context, R.string.entry_err_account_hidden)
            activePickerMode = PickerMode.ACCOUNTS
            activeTransferAccountTarget = "FROM"
            isSelectionAreaVisible = true
            showKeypad = false
        } else if (!currentValid && !userExplicitlyPickedAccount && deletedOrHiddenNotice == null) {
            val preferred = if (initialAccountId != null) {
                accounts.find { it.id == initialAccountId }
            } else {
                val configAccId = if (dataEntryConfig.canSuggestAccounts() || dataEntryConfig.defaultAccountId > 0L) {
                    dataEntryConfig.resolvedInitialAccountId()
                } else 0L
                if (configAccId > 0L) accounts.find { it.id == configAccId } else null
            }
            selectedAccountId = (preferred ?: accounts.firstOrNull())?.id ?: initialAccountId
        }
        val destValid = toAccountId != null && toAccountId != selectedAccountId && accounts.any { it.id == toAccountId }
        if (toAccountId != null && !destValid && (userExplicitlyPickedToAccount || hadToAccountSelectionBeforeSettings)) {
            toAccountId = null
            hadToAccountSelectionBeforeSettings = false
            if (selectedType == "TRANSFER") {
                deletedOrHiddenNotice = LanguageService.getLocalizedString(context, R.string.entry_err_dest_account_hidden)
                activePickerMode = PickerMode.ACCOUNTS
                activeTransferAccountTarget = "TO"
                isSelectionAreaVisible = true
                showKeypad = false
            }
        } else if (!destValid && !userExplicitlyPickedToAccount) {
            val dest = accounts.firstOrNull { it.id != selectedAccountId }
            toAccountId = dest?.id
        }
    }

    // Category & Subcategory Selection (prefill last used / default from Data Entry Settings)
    var selectedCategory by remember { mutableStateOf(dataEntryConfig.resolvedInitialCategory()) }
    var selectedSubcategory by remember {
        mutableStateOf(
            if (dataEntryConfig.lastUsedCategory.isNotBlank() &&
                selectedCategory.equals(dataEntryConfig.lastUsedCategory, ignoreCase = true)
            ) dataEntryConfig.lastUsedSubcategory else ""
        )
    }

    // Quick Add category & subcategory dialog states
    var showQuickAddSubcategoryDialog by remember { mutableStateOf(false) }
    var newSubcategoryInput by remember { mutableStateOf("") }
    var showQuickAddCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryNameInput by remember { mutableStateOf("") }
    var newCategorySubsInput by remember { mutableStateOf("") }

    // Selected parent groups on the left side of the picker ("All" shows full Settings-sorted account order first)
    var selectedAccountGroup by remember { mutableStateOf("All") }
    var selectedCategoryGroup by remember { mutableStateOf("") }
    var selectedNoteTimeGroup by remember { mutableStateOf("Today") }

    // Map account groups ("All" first so AccountSortMode is immediately reflected in the picker)
    val canonicalAccountGroups = remember {
        listOf("All", "In hand", "Network 💰", "Banks", "Savings Acc.", "Investments")
    }

    // Group available accounts into canonical categories while preserving Settings sort order
    fun mapAccountToCanonicalGroup(acc: AccountEntity): String {
        val grp = acc.group.lowercase().trim()
        val name = acc.name.lowercase().trim()
        return when {
            grp.contains("mobile") || grp.contains("network") || grp.contains("simu") || name.contains("pesa") || name.contains("airtel") || name.contains("mixx") || name.contains("yas") || name.contains("lipa") -> "Network 💰"
            grp.contains("cash") || grp.contains("taslimu") || grp.contains("wallet") || name.contains("cash") || name.contains("mkononi") || grp.contains("hand") -> "In hand"
            grp.contains("saving") || grp.contains("akiba") || name.contains("saving") || name.contains("akiba") || name.contains("kibubu") || name.contains("vault") -> "Savings Acc."
            grp.contains("invest") || grp.contains("uwekezaji") || name.contains("utt") || name.contains("dse") || name.contains("mgodi") || name.contains("invest") || name.contains("stock") -> "Investments"
            else -> "Banks"
        }
    }

    // Map existing accounts from database into canonical categories
    val groupedAccountsMap = remember(accounts) {
        val map = mutableMapOf<String, MutableList<AccountEntity>>()
        canonicalAccountGroups.forEach { map[it] = mutableListOf() }
        map["All"] = accounts.toMutableList()
        accounts.forEach { acc ->
            val mapped = mapAccountToCanonicalGroup(acc)
            map.getOrPut(mapped) { mutableListOf() }.add(acc)
        }
        map
    }

    val selectedAccount = accounts.find { it.id == selectedAccountId }
    val destinationAccount = accounts.find { it.id == toAccountId }

    // Canonical Category structure with subcategories matching Image 1
    val incomeCategoryGroups = remember {
        linkedMapOf(
            "Primary Salary" to listOf("Fixed Monthly Wage", "Overtime Allowance", "Commission Payout", "Annual Bonus"),
            "Bonuses" to listOf("Annual Bonus", "Performance Incentive", "Holiday Stipend", "Special Achievement"),
            "Side Hustle" to listOf("Consulting Gig", "Digital Content", "Delivery Services", "Freelance Software"),
            "Business & Sales" to listOf("Direct Product Sales", "Service Contract", "Wholesale Order", "Customer Retainer"),
            "Investments & Dividends" to listOf("Dividend Yield", "Treasury Interest", "Rental Real Estate", "Capital Gains"),
            "Other Income" to listOf("Gifts & Grants", "Tax Refund", "Debt Settlement", "Casual Inflow")
        )
    }

    // Expense Categories aligned directly with Settings portal (CategoryRegistry)
    val expenseCategoryGroups = remember {
        linkedMapOf(
            "Food & Beverages" to listOf("Groceries", "Restaurants & Dining", "Coffee & Snacks", "Takeout & Delivery"),
            "Home Utilities" to listOf("Rent & Housing", "Electricity & Gas", "Water & Trash", "Internet & Mobile", "Home Maintenance"),
            "Personal Care" to listOf("Health & Fitness", "Salon & Grooming", "Apparel & Clothes", "Cosmetics & Skincare"),
            "Transportation" to listOf("Fuel & Gas", "Public Transit", "Rideshare & Taxis", "Parking & Tolls", "Auto Maintenance"),
            "Entertainment & Leisure" to listOf("Streaming & Digital", "Movies & Events", "Hobbies & Gaming", "Outings & Travel"),
            "Other Expenses" to listOf("Education & Books", "Gifts & Charity", "Medical & Pharmacy", "General Miscellaneous")
        )
    }

    val transferCategoryGroups = remember {
        linkedMapOf(
            "Internal Movement" to listOf("Vault to Wallet", "Checking to Savings", "Emergency Reserve Fund"),
            "External Remittance" to listOf("Bank Wire", "Mobile Money Transfer", "Peer to Peer Cash")
        )
    }

    val currentCategoryGroups = remember(selectedType, visibleExpenseCats, visibleIncomeCats, customCategories) {
        val map = linkedMapOf<String, List<String>>()
        if (selectedType == "INCOME") {
            if (visibleIncomeCats.isNotEmpty()) {
                visibleIncomeCats.forEach { cat ->
                    val subs = cat.subcategories.map { it.name }
                    map[cat.name] = if (subs.isNotEmpty()) subs else listOf("General")
                }
            } else {
                map.putAll(incomeCategoryGroups)
            }
        } else if (selectedType == "TRANSFER") {
            map.putAll(transferCategoryGroups)
        } else {
            if (visibleExpenseCats.isNotEmpty()) {
                visibleExpenseCats.forEach { cat ->
                    val subs = cat.subcategories.map { it.name }
                    map[cat.name] = if (subs.isNotEmpty()) subs else listOf("General")
                }
            } else {
                CategoryRegistry.expenseCategories.forEach { (cat, defaultSubs) ->
                    map[cat] = defaultSubs
                }
            }
        }
        map
    }

    // Set initial category group AND detect if selected category/sub-category was hidden/deleted while in Settings
    LaunchedEffect(selectedType, currentCategoryGroups, inlineSettingsTab) {
        if (selectedCategory.isNotBlank() && selectedType != "TRANSFER") {
            val catStillExists = currentCategoryGroups.keys.any { it.equals(selectedCategory, ignoreCase = true) }
            if (!catStillExists && (userExplicitlyPickedCategory || hadCategorySelectionBeforeSettings)) {
                selectedCategory = ""
                selectedSubcategory = ""
                hadCategorySelectionBeforeSettings = false
                deletedOrHiddenNotice = LanguageService.getLocalizedString(context, R.string.entry_err_category_hidden)
                activePickerMode = PickerMode.CATEGORIES
                isSelectionAreaVisible = true
                showKeypad = false
            } else if (catStillExists && selectedSubcategory.isNotBlank()) {
                val matchingKey = currentCategoryGroups.keys.first { it.equals(selectedCategory, ignoreCase = true) }
                val validSubs = currentCategoryGroups[matchingKey].orEmpty()
                if (validSubs.none { it.equals(selectedSubcategory, ignoreCase = true) }) {
                    selectedSubcategory = ""
                }
            }
        }
        if (selectedCategoryGroup.isBlank() || !currentCategoryGroups.containsKey(selectedCategoryGroup)) {
            selectedCategoryGroup = currentCategoryGroups.keys.firstOrNull() ?: ""
        }
    }

    // Smart Picker Rankings: Last used + Most used (90 days, max 5, never repeating last used)
    val activeAccountPickerContext = remember(selectedType, activeTransferAccountTarget) {
        when {
            selectedType == "INCOME" -> com.example.domain.AccountPickerContext.INCOME
            selectedType == "TRANSFER" && activeTransferAccountTarget == "TO" -> com.example.domain.AccountPickerContext.TRANSFER_DESTINATION
            selectedType == "TRANSFER" -> com.example.domain.AccountPickerContext.TRANSFER_SOURCE
            else -> com.example.domain.AccountPickerContext.EXPENSE
        }
    }
    val rankedAccounts = remember(accounts, transactions, activeAccountPickerContext, selectedType, activeTransferAccountTarget, selectedAccountId, dataEntryConfig.suggestionHistoryClearedAtMillis) {
        com.example.domain.PickerRankingEngine.rankAccounts(
            allowedAccounts = accounts,
            transactions = transactions,
            context = activeAccountPickerContext,
            historyCutoffMillis = dataEntryConfig.suggestionHistoryClearedAtMillis,
            excludeAccountId = if (selectedType == "TRANSFER" && activeTransferAccountTarget == "TO") selectedAccountId else null
        )
    }
    val activeCatalogCatsForPicker = remember(selectedType, visibleExpenseCats, visibleIncomeCats) {
        if (selectedType == "INCOME") visibleIncomeCats else visibleExpenseCats
    }
    val rankedCategories = remember(activeCatalogCatsForPicker, transactions, selectedType, dataEntryConfig.suggestionHistoryClearedAtMillis) {
        if (selectedType == "TRANSFER") com.example.domain.RankedPickerSections()
        else com.example.domain.PickerRankingEngine.rankCategories(
            allowedCategories = activeCatalogCatsForPicker,
            transactions = transactions,
            type = selectedType,
            historyCutoffMillis = dataEntryConfig.suggestionHistoryClearedAtMillis
        )
    }
    val rankedSubcategories = remember(selectedCategoryGroup, activeCatalogCatsForPicker, transactions, selectedType, dataEntryConfig.suggestionHistoryClearedAtMillis) {
        if (selectedType == "TRANSFER" || selectedCategoryGroup.isBlank()) com.example.domain.RankedPickerSections()
        else {
            val parentCat = activeCatalogCatsForPicker.firstOrNull { it.name.equals(selectedCategoryGroup, ignoreCase = true) }
            com.example.domain.PickerRankingEngine.rankSubcategories(
                parentCategory = selectedCategoryGroup,
                allowedSubcategories = parentCat?.subcategories.orEmpty(),
                transactions = transactions,
                type = selectedType,
                historyCutoffMillis = dataEntryConfig.suggestionHistoryClearedAtMillis
            )
        }
    }

    // ================= NOTES GROUPING BASED ON TIME LAST USED =================
    val startOfToday = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val startOfYesterday = remember(startOfToday) { startOfToday - (24L * 60 * 60 * 1000) }
    val startOfThisWeek = remember(startOfToday) { startOfToday - (6L * 24 * 60 * 60 * 1000) }

    // Map each distinct note to its most recent usage timestamp
    val noteLatestUsageMap = remember(transactions) {
        val map = mutableMapOf<String, Long>()
        transactions.forEach { tx ->
            val trimmed = tx.notes.trim()
            if (trimmed.isNotBlank()) {
                val existing = map[trimmed] ?: 0L
                if (tx.dateMillis > existing) {
                    map[trimmed] = tx.dateMillis
                }
            }
        }
        map
    }

    // Default note presets to provide rich, immediate utility
    val presetNotes = remember {
        mapOf(
            "Today" to listOf("Client invoice payment", "Grocery shopping", "Fuel top-up", "Lunch with team", "Personal goal savings"),
            "Yesterday" to listOf("Office stationery & supplies", "Electric power token", "Mobile internet recharge", "Supermarket run"),
            "This Week" to listOf("Weekly marketing campaign", "Consulting service retainer", "Internet broadband renewal", "Staff transport stipend"),
            "Earlier" to listOf("Quarterly insurance premium", "Equipment routine checkup", "Annual software license", "Warehouse bulk delivery"),
            "Frequent" to listOf("Personal allowance", "Official reimbursement", "Emergency repair", "Vendor advance payment", "Household utilities")
        )
    }

    val groupedNotesMap = remember(noteLatestUsageMap, startOfToday) {
        val todayList = mutableListOf<String>()
        val yesterdayList = mutableListOf<String>()
        val thisWeekList = mutableListOf<String>()
        val earlierList = mutableListOf<String>()

        noteLatestUsageMap.entries.sortedByDescending { it.value }.forEach { (note, time) ->
            when {
                time >= startOfToday -> todayList.add(note)
                time >= startOfYesterday -> yesterdayList.add(note)
                time >= startOfThisWeek -> thisWeekList.add(note)
                else -> earlierList.add(note)
            }
        }

        // Blend with presets so every bucket is immediately populated and helpful
        val finalToday = (todayList + presetNotes["Today"].orEmpty()).distinct()
        val finalYesterday = (yesterdayList + presetNotes["Yesterday"].orEmpty()).distinct()
        val finalThisWeek = (thisWeekList + presetNotes["This Week"].orEmpty()).distinct()
        val finalEarlier = (earlierList + presetNotes["Earlier"].orEmpty()).distinct()
        val finalFrequent = ((todayList + yesterdayList + thisWeekList).take(3) + presetNotes["Frequent"].orEmpty()).distinct()

        linkedMapOf(
            "Today" to finalToday,
            "Yesterday" to finalYesterday,
            "This Week" to finalThisWeek,
            "Earlier" to finalEarlier,
            "Frequent" to finalFrequent
        )
    }

    val allKnownNotes = remember(groupedNotesMap) {
        groupedNotesMap.values.flatten().distinct()
    }

    // Real-time suggestions while typing in note field (background filtered)
    val noteSuggestions by produceState(
        initialValue = emptyList<String>(),
        key1 = notes,
        key2 = allKnownNotes,
        key3 = dataEntryConfig.canSuggestDescriptions()
    ) {
        if (!dataEntryConfig.canSuggestDescriptions()) {
            value = emptyList()
            return@produceState
        }
        val query = notes.trim()
        value = if (query.isNotEmpty()) {
            withContext(Dispatchers.Default) {
                allKnownNotes.filter {
                    it.contains(query, ignoreCase = true) && !it.equals(query, ignoreCase = true)
                }.take(5)
            }
        } else emptyList()
    }

    // Past feed entries computed on Dispatchers.Default, respecting Clear Suggestion History
    val pastFeedEntries by produceState(
        initialValue = emptyList<PastEntryRecord>(),
        key1 = transactions,
        key2 = dataEntryConfig.suggestionHistoryClearedAtMillis
    ) {
        value = withContext(Dispatchers.Default) {
            val cutoff = dataEntryConfig.suggestionHistoryClearedAtMillis
            transactions
                .asSequence()
                .filter { it.dateMillis >= cutoff }
                .mapNotNull { tx ->
                    val t = tx.title.trim()
                    if (t.isNotBlank()) {
                        PastEntryRecord(
                            title = t,
                            notes = tx.notes.trim(),
                            category = tx.category.trim(),
                            subcategory = tx.subcategory.trim(),
                            timestamp = tx.dateMillis
                        )
                    } else null
                }
                .distinctBy { "${it.title.lowercase()}__${it.notes.lowercase()}" }
                .toList()
        }
    }

    // Real-time description suggestions computed off main thread
    val descriptionSuggestions by produceState(
        initialValue = emptyList<PastEntryRecord>(),
        key1 = title,
        key2 = pastFeedEntries,
        key3 = dataEntryConfig.canSuggestDescriptions()
    ) {
        if (!dataEntryConfig.canSuggestDescriptions()) {
            value = emptyList()
            return@produceState
        }
        val query = title.trim()
        value = if (query.isNotEmpty()) {
            withContext(Dispatchers.Default) {
                pastFeedEntries.filter {
                    it.title.contains(query, ignoreCase = true) || it.notes.contains(query, ignoreCase = true)
                }.take(8)
            }
        } else emptyList()
    }

    // Category-grouped words and phrases
    val activeCategoryWords = remember(selectedCategory, wordCustomizationRefreshTrigger, pastFeedEntries, dataEntryConfig.canSuggestDescriptions()) {
        if (!dataEntryConfig.canSuggestDescriptions()) emptyList()
        else DescriptionWordService.getWordsForCategory(context, selectedCategory, pastFeedEntries)
    }

    val parsedAmount = parseFormattedAmount(amountStr)
    val groupTotalAmount = remember(groupRows) {
        groupRows.sumOf { if (it.parsedAmount > 0.0) it.parsedAmount else 0.0 }
    }
    val hasUnsavedGroupRows = isGroupMode && groupRows.any { !it.isCompletelyEmpty }
    val canSubmit = if (isGroupMode) groupTotalAmount > 0.0 && !isSaving else parsedAmount > 0 && !isSaving

    // Format helper for auto-filled fees (preserves explicit "0")
    fun formatTariffFeeInput(value: Double): String {
        return when {
            value <= 0.0 -> "0"
            value % 1.0 == 0.0 -> formatAmountWithCommas(value.toLong().toString())
            else -> String.format(Locale.US, "%.2f", value)
        }
    }

    // Strict Tariff auto-fill (only when Auto-fill fees is ON, respects manual edits including 0, never guesses)
    val activeFeeBaseAmount = if (isGroupMode && selectedType == "EXPENSE") groupTotalAmount else parsedAmount
    LaunchedEffect(
        tariffFeeSettings.autoFillFees,
        tariffFeeSettings.expenseEntryFeesEnabled,
        selectedType,
        isGroupMode,
        selectedAccountId,
        toAccountId,
        activeFeeBaseAmount,
        selectedFeeRailOverride,
        tariffSchedules,
        feeManuallyEdited
    ) {
        val appliesHere = selectedType == "TRANSFER" ||
            (selectedType == "EXPENSE" && tariffFeeSettings.expenseEntryFeesEnabled)
        if (!appliesHere) {
            feeStatusMessage = null
            feeHasNoTariffMatch = false
            return@LaunchedEffect
        }
        if (!tariffFeeSettings.autoFillFees) {
            feeStatusMessage = null
            feeHasNoTariffMatch = false
            return@LaunchedEffect
        }
        if (feeManuallyEdited) {
            feeStatusMessage = LanguageService.getLocalizedString(context, R.string.entry_manual_fee_kept)
            feeHasNoTariffMatch = false
            return@LaunchedEffect
        }

        val fromAcc = accounts.find { it.id == selectedAccountId }
        val toAcc = if (selectedType == "TRANSFER") accounts.find { it.id == toAccountId } else null

        val readyToMatch = when (selectedType) {
            "TRANSFER" -> fromAcc != null && toAcc != null && activeFeeBaseAmount > 0.0
            "EXPENSE" -> fromAcc != null && selectedFeeRailOverride != null && activeFeeBaseAmount > 0.0
            else -> false
        }
        if (!readyToMatch) {
            feeStatusMessage = null
            feeHasNoTariffMatch = false
            return@LaunchedEffect
        }

        val match = TransferTariffMatcher.findBestTariffMatch(
            schedules = tariffSchedules,
            fromAccount = fromAcc,
            toAccount = toAcc,
            amount = activeFeeBaseAmount,
            explicitRail = selectedFeeRailOverride
        )
        if (match != null) {
            transferFeeStr = formatTariffFeeInput(match.totalFee)
            feeStatusMessage = LanguageService.getLocalizedString(context, R.string.entry_tariff_label, match.schedule.rail.shortTitle)
            feeHasNoTariffMatch = false
        } else {
            transferFeeStr = ""
            feeStatusMessage = LanguageService.getLocalizedString(context, R.string.entry_no_tariff_found)
            feeHasNoTariffMatch = true
        }
    }

    fun requestCloseDialog() {
        if (hasUnsavedGroupRows) {
            showDiscardGroupConfirm = true
        } else {
            onDismiss()
        }
    }

    fun commitRecord(continueAdding: Boolean) {
        if (isSaving) return

        // Group Recording save path (expenses only, single atomic DB transaction)
        if (isGroupMode && selectedType == "EXPENSE") {
            val (markedRows, validItems) = validateGroupRows(groupRows)
            groupRows = markedRows
            if (validItems == null) {
                viewModel.showMessage(LanguageService.getLocalizedString(context, R.string.entry_err_group_item_amount))
                return
            }
            if (validItems.isEmpty()) {
                viewModel.showMessage(LanguageService.getLocalizedString(context, R.string.entry_err_group_need_item))
                return
            }
            val effectiveAccount = selectedAccount?.id ?: accounts.firstOrNull()?.id
            val resolvedCategory = selectedCategory.ifBlank { "Food & Beverages" }
            val resolvedGroupFee = if (tariffFeeSettings.expenseEntryFeesEnabled) {
                transferFeeStr.replace(",", "").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            } else 0.0
            isSaving = true
            receiptCommitted = true
            viewModel.recordGroupExpenses(
                items = validItems,
                currency = baseCurrency,
                category = resolvedCategory,
                subcategory = selectedSubcategory,
                dateMillis = selectedDateMillis,
                notes = notes,
                fromAccountId = effectiveAccount,
                receiptPath = attachedReceiptPath,
                groupFeeAmount = resolvedGroupFee,
                onComplete = { _, _, _ ->
                    isSaving = false
                    if (continueAdding) {
                        groupRows = listOf(GroupRowDraft(), GroupRowDraft())
                        notes = ""
                        transferFeeStr = ""
                        feeManuallyEdited = false
                        selectedFeeRailOverride = null
                        feeStatusMessage = null
                        feeHasNoTariffMatch = false
                        selectedRecurrenceType = null
                        attachedReceiptPath = null
                        receiptCommitted = false
                    } else {
                        onDismiss()
                    }
                }
            )
            return
        }

        if (!canSubmit) return
        val fee = transferFeeStr.replace(",", "").toDoubleOrNull() ?: 0.0

        val effectiveTitle = title.ifBlank {
            when {
                notes.isNotBlank() -> notes
                selectedSubcategory.isNotBlank() -> selectedSubcategory
                selectedCategory.isNotBlank() -> selectedCategory
                selectedType == "TRANSFER" -> LanguageService.getLocalizedString(context, R.string.label_account_transfer)
                else -> {
                    val localizedType = LanguageService.getLocalizedString(
                        context,
                        if (selectedType == "INCOME") R.string.type_income else R.string.type_expense
                    )
                    LanguageService.getLocalizedString(context, R.string.entry_record_title, localizedType)
                }
            }
        }

        val effectiveAccount = selectedAccount?.id
        val targetDestination = destinationAccount?.id

        if (effectiveAccount == null) {
            val msg = LanguageService.getLocalizedString(context, R.string.entry_err_choose_account)
            deletedOrHiddenNotice = msg
            activePickerMode = PickerMode.ACCOUNTS
            activeTransferAccountTarget = "FROM"
            isSelectionAreaVisible = true
            showKeypad = false
            viewModel.showMessage(msg)
            return
        }

        if (selectedType == "TRANSFER") {
            if (targetDestination == null || effectiveAccount == targetDestination) {
                val errRes = if (targetDestination == null) {
                    R.string.qe_error_select_both_accounts
                } else {
                    R.string.qe_error_same_account
                }
                val msg = LanguageService.getLocalizedString(context, errRes)
                deletedOrHiddenNotice = msg
                activePickerMode = PickerMode.ACCOUNTS
                activeTransferAccountTarget = "TO"
                isSelectionAreaVisible = true
                showKeypad = false
                viewModel.showMessage(msg)
                return
            }
        } else if (selectedCategory.isBlank() && deletedOrHiddenNotice != null) {
            activePickerMode = PickerMode.CATEGORIES
            isSelectionAreaVisible = true
            showKeypad = false
            viewModel.showMessage(LanguageService.getLocalizedString(context, R.string.entry_err_category_hidden))
            return
        }

        val resolvedCategory = selectedCategory.ifBlank {
            if (selectedType == "INCOME") "Primary Income" else "Food & Beverages"
        }

        isSaving = true
        receiptCommitted = true
        viewModel.recordComprehensiveTransaction(
            title = effectiveTitle,
            amount = parsedAmount,
            currency = baseCurrency,
            type = selectedType,
            category = resolvedCategory,
            subcategory = selectedSubcategory,
            dateMillis = selectedDateMillis,
            notes = notes,
            fromAccountId = if (selectedType == "EXPENSE" || selectedType == "TRANSFER") effectiveAccount else null,
            toAccountId = if (selectedType == "INCOME") effectiveAccount else if (selectedType == "TRANSFER") targetDestination else null,
            transferRateOrFee = when (selectedType) {
                "TRANSFER" -> fee
                "EXPENSE" -> if (tariffFeeSettings.expenseEntryFeesEnabled) fee else 0.0
                else -> 0.0
            },
            receiptPath = attachedReceiptPath
        )

        viewModel.saveLastUsedEntryDefaults(effectiveAccount, resolvedCategory, selectedSubcategory)

        // If recurrence / repeat sign was selected, automatically register in Next Expenses portal
        if (selectedRecurrenceType != null && selectedType == "EXPENSE") {
            val nextDueDate = if (selectedRecurrenceType == "MONTHLY") {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = selectedDateMillis
                    add(Calendar.MONTH, 1)
                }
                cal.timeInMillis
            } else if (selectedRecurrenceType == "CUSTOMIZABLE") {
                selectedDateMillis + (customIntervalDays.toLong() * 24 * 60 * 60 * 1000L)
            } else {
                selectedDateMillis
            }

            viewModel.addNextExpense(
                title = effectiveTitle,
                amount = parsedAmount,
                currency = baseCurrency,
                category = selectedCategory.ifBlank { "Home Utilities" },
                subcategory = selectedSubcategory,
                recurrenceType = selectedRecurrenceType ?: "MONTHLY",
                customIntervalDays = customIntervalDays,
                nextDueDateMillis = nextDueDate,
                notes = notes
            )
        }

        if (continueAdding) {
            amountStr = ""
            notes = ""
            title = ""
            transferFeeStr = ""
            feeManuallyEdited = false
            selectedFeeRailOverride = null
            feeStatusMessage = null
            feeHasNoTariffMatch = false
            selectedRecurrenceType = null
            attachedReceiptPath = null
            receiptCommitted = false
            isSaving = false
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = { requestCloseDialog() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("comprehensive_entry_screen"),
            color = Color(0xFF1E2430)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                // ================= TOP HEADER =================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { requestCloseDialog() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }

                    Text(
                        text = when (selectedType) {
                            "INCOME" -> stringResource(R.string.type_income)
                            "EXPENSE" -> stringResource(R.string.type_expense)
                            else -> stringResource(R.string.type_transfer)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.size(48.dp))
                }

                val inGroupView = isGroupMode && selectedType == "EXPENSE"

                val topFormFieldsContent: @Composable () -> Unit = {
                    // ================= CLASSIFICATION TABS =================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("INCOME", "EXPENSE", "TRANSFER").forEach { upper ->
                        val typeLabel = when (upper) {
                            "INCOME" -> stringResource(R.string.type_income)
                            "EXPENSE" -> stringResource(R.string.type_expense)
                            else -> stringResource(R.string.type_transfer)
                        }
                        val isSelected = selectedType == upper
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clickable {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    selectedType = upper
                                    if (upper != "EXPENSE") isGroupMode = false
                                    selectedCategory = ""
                                    selectedSubcategory = ""
                                    userExplicitlyPickedCategory = false
                                    activePickerMode = PickerMode.ACCOUNTS
                                    isSelectionAreaVisible = true
                                    showKeypad = false
                                },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) Color(0xFF192538) else Color(0xFF252C3B),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) Color(0xFF3B82F6) else Color(0xFF333D4F)
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(
                                    text = typeLabel,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else Color(0xFF94A3B8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // ================= INTERACTIVE SEGMENT STEPPER =================
                // Accounts -> Categories -> Amount (-> Note ONLY if Note section is visible in Settings)
                val showNoteStep = dataEntryConfig.isFieldVisible(OptionalEntryField.NOTE)
                val currentStepIndex = remember(activePickerMode, showKeypad, isSelectionAreaVisible, selectedType) {
                    when {
                        showKeypad -> 2
                        isSelectionAreaVisible && activePickerMode == PickerMode.ACCOUNTS -> 0
                        isSelectionAreaVisible && activePickerMode == PickerMode.CATEGORIES -> 1
                        isSelectionAreaVisible && activePickerMode == PickerMode.NOTES -> 3
                        else -> -1
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val accountsStepLabel = stringResource(R.string.label_accounts)
                    val categoriesStepLabel = stringResource(R.string.label_categories)
                    val amountStepLabel = stringResource(R.string.label_amount)
                    val noteStepLabel = stringResource(R.string.label_note)
                    val segmentsList = buildList {
                        if (selectedType == "TRANSFER") {
                            add(Triple(accountsStepLabel, 0, selectedAccount != null && destinationAccount != null))
                            add(Triple(amountStepLabel, 2, parsedAmount > 0))
                        } else {
                            add(Triple(accountsStepLabel, 0, selectedAccount != null))
                            add(Triple(categoriesStepLabel, 1, selectedCategory.isNotBlank() || selectedSubcategory.isNotBlank()))
                            add(Triple(amountStepLabel, 2, parsedAmount > 0))
                        }
                        if (showNoteStep) {
                            add(Triple(noteStepLabel, 3, notes.isNotBlank()))
                        }
                    }

                    segmentsList.forEachIndexed { index, (label, stepId, isCompleted) ->
                        val isActive = currentStepIndex == stepId
                        val stepTagKey = when (stepId) {
                            0 -> "accounts"
                            1 -> "categories"
                            2 -> "amount"
                            else -> "note"
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clickable {
                                    when (stepId) {
                                        0 -> {
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                            activePickerMode = PickerMode.ACCOUNTS
                                            isSelectionAreaVisible = true
                                            showKeypad = false
                                        }
                                        1 -> {
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                            activePickerMode = PickerMode.CATEGORIES
                                            isSelectionAreaVisible = true
                                            showKeypad = false
                                        }
                                        2 -> {
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                            showKeypad = true
                                            isSelectionAreaVisible = false
                                        }
                                        3 -> {
                                            keyboardController?.hide()
                                            focusManager.clearFocus(force = true)
                                            activePickerMode = PickerMode.NOTES
                                            isSelectionAreaVisible = true
                                            showKeypad = false
                                        }
                                    }
                                }
                                .testTag("segment_step_$stepTagKey"),
                            shape = RoundedCornerShape(16.dp),
                            color = when {
                                isActive -> Color(0xFF2563EB)
                                isCompleted -> Color(0xFF132F24)
                                else -> Color(0xFF1E2533)
                            },
                            border = BorderStroke(
                                width = if (isActive) 1.5.dp else 1.dp,
                                color = when {
                                    isActive -> Color(0xFF60A5FA)
                                    isCompleted -> Color(0xFF22C55E)
                                    else -> Color(0xFF334155)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCompleted && !isActive) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF4ADE80),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                }
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    color = when {
                                        isActive -> Color.White
                                        isCompleted -> Color(0xFF4ADE80)
                                        else -> Color(0xFF94A3B8)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (index < segmentsList.size - 1) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = Color(0xFF475569),
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Notice banner if a selected item was hidden or deleted while editing in Settings
                AnimatedVisibility(visible = deletedOrHiddenNotice != null) {
                    Surface(
                        color = Color(0xFF451A03),
                        border = BorderStroke(1.dp, WarningAmber),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("entry_deleted_hidden_notice")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                            Text(
                                text = deletedOrHiddenNotice.orEmpty(),
                                color = Color(0xFFFEF3C7),
                                fontSize = 11.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // ================= FORM FIELDS =================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    // 1. DATE ROW
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                val cal = Calendar.getInstance().apply { timeInMillis = selectedDateMillis }
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        val c = Calendar.getInstance().apply {
                                            set(Calendar.YEAR, y)
                                            set(Calendar.MONTH, m)
                                            set(Calendar.DAY_OF_MONTH, d)
                                        }
                                        selectedDateMillis = c.timeInMillis
                                    },
                                    cal.get(Calendar.YEAR),
                                    cal.get(Calendar.MONTH),
                                    cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.label_date),
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.width(80.dp)
                        )
                        Text(
                            text = LanguageService.formatLocalizedDate(selectedDateMillis, "dd/MM/yyyy (EEE)", currentLanguage),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        // Interactive Repeat Sign (controlled by Data Entry Settings -> Recurrence)
                        if (dataEntryConfig.isFieldVisible(OptionalEntryField.RECURRENCE)) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (selectedRecurrenceType != null) Color(0xFF1E3A8A) else Color(0xFF252C3B),
                                border = BorderStroke(1.dp, if (selectedRecurrenceType != null) Color(0xFF3B82F6) else Color(0xFF333D4F)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showRecurrenceDialog = true }
                                    .testTag("entry_repeat_sign_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Repeat,
                                        contentDescription = stringResource(R.string.entry_recurrence_options),
                                        tint = if (selectedRecurrenceType != null) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = when (selectedRecurrenceType) {
                                            "MONTHLY" -> stringResource(R.string.label_monthly)
                                            "NO_MONTHS" -> stringResource(R.string.entry_no_months)
                                            "CUSTOMIZABLE" -> stringResource(R.string.home_days_short, customIntervalDays)
                                            else -> stringResource(R.string.entry_repeat_plan)
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = if (selectedRecurrenceType != null) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selectedRecurrenceType != null) Color.White else Color(0xFF94A3B8)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = Color(0xFF2D3748), thickness = 0.8.dp)

                    // 2. ACCOUNT ROWS (Transfer vs Standard Income/Expense)
                    if (selectedType == "TRANSFER") {
                        // Transfer FROM Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    activeTransferAccountTarget = "FROM"
                                    activePickerMode = PickerMode.ACCOUNTS
                                    isSelectionAreaVisible = true
                                    showKeypad = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_from),
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.width(80.dp)
                            )
                            Text(
                                text = selectedAccount?.name ?: "${stringResource(R.string.action_select)} ${stringResource(R.string.label_account)}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selectedAccount != null) Color.White else Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    val temp = selectedAccountId
                                    selectedAccountId = toAccountId
                                    toAccountId = temp
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SwapVert,
                                    contentDescription = stringResource(R.string.entry_swap_accounts),
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        HorizontalDivider(
                            color = if (isSelectionAreaVisible && activePickerMode == PickerMode.ACCOUNTS && activeTransferAccountTarget == "FROM" && !showKeypad) Color(0xFF3B82F6) else Color(0xFF2D3748),
                            thickness = if (isSelectionAreaVisible && activePickerMode == PickerMode.ACCOUNTS && activeTransferAccountTarget == "FROM" && !showKeypad) 1.8.dp else 0.8.dp
                        )

                        // Transfer TO Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    activeTransferAccountTarget = "TO"
                                    activePickerMode = PickerMode.ACCOUNTS
                                    isSelectionAreaVisible = true
                                    showKeypad = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_to_account),
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(80.dp)
                            )
                            Text(
                                text = destinationAccount?.name ?: "${stringResource(R.string.action_select)} ${stringResource(R.string.label_to_account)}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (destinationAccount != null) Color.White else Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(
                            color = if (isSelectionAreaVisible && activePickerMode == PickerMode.ACCOUNTS && activeTransferAccountTarget == "TO" && !showKeypad) Color(0xFF3B82F6) else Color(0xFF2D3748),
                            thickness = if (isSelectionAreaVisible && activePickerMode == PickerMode.ACCOUNTS && activeTransferAccountTarget == "TO" && !showKeypad) 1.8.dp else 0.8.dp
                        )
                    } else {
                        // Standard Account Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    activeTransferAccountTarget = "FROM"
                                    activePickerMode = PickerMode.ACCOUNTS
                                    isSelectionAreaVisible = true
                                    showKeypad = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_account),
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.width(80.dp)
                            )
                            Text(
                                text = selectedAccount?.name ?: "${stringResource(R.string.action_select)} ${stringResource(R.string.label_account)}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selectedAccount != null) Color.White else Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(
                            color = if (isSelectionAreaVisible && activePickerMode == PickerMode.ACCOUNTS && !showKeypad) Color(0xFF3B82F6) else Color(0xFF2D3748),
                            thickness = if (isSelectionAreaVisible && activePickerMode == PickerMode.ACCOUNTS && !showKeypad) 1.8.dp else 0.8.dp
                        )

                        // 3. CATEGORY ROW (pops up selection area in CATEGORIES mode)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    activePickerMode = PickerMode.CATEGORIES
                                    isSelectionAreaVisible = true
                                    showKeypad = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.label_category),
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.width(80.dp)
                            )
                            val catDisplay = when {
                                selectedCategory.isNotBlank() && selectedSubcategory.isNotBlank() ->
                                    "$selectedCategory • $selectedSubcategory"
                                selectedCategory.isNotBlank() -> selectedCategory
                                selectedSubcategory.isNotBlank() -> selectedSubcategory
                                else -> stringResource(R.string.split_pick_category)
                            }
                            Text(
                                text = catDisplay,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selectedCategory.isNotBlank() || selectedSubcategory.isNotBlank()) Color.White else Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(
                            color = if (isSelectionAreaVisible && activePickerMode == PickerMode.CATEGORIES && !showKeypad) Color(0xFF3B82F6) else Color(0xFF2D3748),
                            thickness = if (isSelectionAreaVisible && activePickerMode == PickerMode.CATEGORIES && !showKeypad) 1.8.dp else 0.8.dp
                        )
                    }

                    // 4. AMOUNT ROW (with Fees button in Transfer mode as shown on Page 10)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                                showKeypad = true
                                isSelectionAreaVisible = false
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.label_amount),
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.width(80.dp)
                        )
                        Text(
                            text = if (isGroupMode) {
                                com.example.domain.CurrencyService.format(groupTotalAmount, baseCurrency)
                            } else if (amountStr.isNotBlank()) amountStr else "0.00",
                            color = if (isGroupMode || amountStr.isNotBlank()) Color.White else Color(0xFF94A3B8),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("entry_amount_input")
                        )
                        // Group Recording icon next to Amount (visible ONLY when setting is ON and Expense selected)
                        if (dataEntryConfig.groupRecordingEnabled && selectedType == "EXPENSE") {
                            IconButton(
                                onClick = {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    if (!isGroupMode) {
                                        val firstRow = GroupRowDraft(
                                            amountStr = amountStr,
                                            description = title
                                        )
                                        groupRows = listOf(firstRow, GroupRowDraft())
                                        groupRowAddScrollTrigger = 0
                                        isGroupMode = true
                                        isSelectionAreaVisible = false
                                        showKeypad = false
                                        groupAutoScrollTrigger++
                                    } else {
                                        isGroupMode = false
                                        showKeypad = true
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("entry_group_mode_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Layers,
                                    contentDescription = if (isGroupMode) stringResource(R.string.entry_switch_single) else stringResource(R.string.entry_group_recording),
                                    tint = if (isGroupMode) Color(0xFF60A5FA) else Color(0xFF94A3B8),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        if (selectedType == "TRANSFER" ||
                            (selectedType == "EXPENSE" && tariffFeeSettings.expenseEntryFeesEnabled)
                        ) {
                            Spacer(modifier = Modifier.width(6.dp))
                            val feeChipLabel = when {
                                transferFeeStr.isNotBlank() && isGroupMode && selectedType == "EXPENSE" -> stringResource(R.string.entry_group_fee_short, transferFeeStr)
                                transferFeeStr.isNotBlank() -> stringResource(R.string.label_fee_amount, transferFeeStr)
                                isGroupMode && selectedType == "EXPENSE" -> stringResource(R.string.entry_group_fee_label)
                                else -> stringResource(R.string.label_fees)
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (transferFeeStr.isNotBlank()) Color(0xFF3B82F6).copy(alpha = 0.25f) else Color(0xFF252C3B),
                                border = BorderStroke(1.dp, if (transferFeeStr.isNotBlank()) Color(0xFF3B82F6) else Color(0xFF3B4455)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { showFeeDialog = true }
                                    .testTag("entry_fee_button")
                            ) {
                                Text(
                                    text = feeChipLabel,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (transferFeeStr.isNotBlank()) Color(0xFF90CAF9) else Color(0xFFCBD5E1),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        color = if (showKeypad) Color(0xFF3B82F6) else Color(0xFF2D3748),
                        thickness = if (showKeypad) 1.8.dp else 0.8.dp
                    )
                    val showFeeStatusRow = (selectedType == "TRANSFER" ||
                        (selectedType == "EXPENSE" && tariffFeeSettings.expenseEntryFeesEnabled)) &&
                        (feeStatusMessage != null || feeManuallyEdited)
                    if (showFeeStatusRow) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .testTag("entry_fee_status_row"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when {
                                    feeHasNoTariffMatch -> stringResource(R.string.entry_no_tariff_found)
                                    feeManuallyEdited -> "${stringResource(R.string.entry_manual_fee_kept)} (${transferFeeStr.ifBlank { "0" }})"
                                    else -> feeStatusMessage.orEmpty()
                                },
                                fontSize = 11.sp,
                                color = when {
                                    feeHasNoTariffMatch -> WarningAmber
                                    feeManuallyEdited -> Color(0xFFCBD5E1)
                                    else -> Color(0xFF93C5FD)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (feeManuallyEdited && tariffFeeSettings.autoFillFees) {
                                TextButton(
                                    onClick = { feeManuallyEdited = false },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .testTag("use_tariff_fee_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.entry_use_tariff_fee),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF60A5FA)
                                    )
                                }
                            }
                        }
                    }

                    // 5+6. OPTIONAL SECTIONS (Order & Visibility from Data Entry Settings)
                    val optionalOrder = remember(dataEntryConfig.fieldOrder, dataEntryConfig.visibleFields) {
                        dataEntryConfig.orderedVisibleFields()
                    }
                    optionalOrder.forEach { field ->
                        when (field) {
                            OptionalEntryField.NOTE -> {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                activePickerMode = PickerMode.NOTES
                                                isSelectionAreaVisible = true
                                                showKeypad = false
                                            }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.label_note),
                                            fontSize = 13.sp,
                                            color = Color(0xFF94A3B8),
                                            modifier = Modifier.width(80.dp)
                                        )
                                        BasicTextField(
                                            value = notes,
                                            onValueChange = { notes = it },
                                            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                            cursorBrush = SolidColor(Color(0xFF3B82F6)),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Text,
                                                capitalization = KeyboardCapitalization.Sentences,
                                                imeAction = ImeAction.Done
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onDone = {
                                                    focusManager.clearFocus()
                                                    keyboardController?.hide()
                                                }
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("entry_note_input")
                                                .onFocusChanged { focusState ->
                                                    if (focusState.isFocused) {
                                                        activePickerMode = PickerMode.NOTES
                                                        showKeypad = false
                                                        isSelectionAreaVisible = false
                                                    }
                                                },
                                            decorationBox = { innerTextField ->
                                                if (notes.isEmpty()) {
                                                    Text(stringResource(R.string.label_note), color = Color(0xFF94A3B8), fontSize = 14.sp)
                                                }
                                                innerTextField()
                                            }
                                        )
                                        IconButton(
                                            onClick = {
                                                keyboardController?.hide()
                                                focusManager.clearFocus(force = true)
                                                activePickerMode = PickerMode.NOTES
                                                isSelectionAreaVisible = true
                                                showKeypad = false
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.History,
                                                contentDescription = stringResource(R.string.entry_recent_notes),
                                                tint = Color(0xFF94A3B8),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    AnimatedVisibility(visible = noteSuggestions.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 80.dp, bottom = 6.dp)
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            noteSuggestions.forEach { suggestion ->
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = Color(0xFF1E293B),
                                                    border = BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.6f)),
                                                    modifier = Modifier.clickable {
                                                        notes = suggestion
                                                        isSelectionAreaVisible = false
                                                    }
                                                ) {
                                                    Text(
                                                        text = suggestion,
                                                        fontSize = 11.5.sp,
                                                        color = Color(0xFF93C5FD),
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(
                                    color = if (isSelectionAreaVisible && activePickerMode == PickerMode.NOTES && !showKeypad) Color(0xFF3B82F6) else Color(0xFF2D3748),
                                    thickness = if (isSelectionAreaVisible && activePickerMode == PickerMode.NOTES && !showKeypad) 1.8.dp else 0.8.dp
                                )
                            }
                            OptionalEntryField.DESCRIPTION -> if (!isGroupMode) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.label_description),
                                            fontSize = 13.sp,
                                            color = Color(0xFF94A3B8),
                                            modifier = Modifier.width(80.dp)
                                        )
                                        BasicTextField(
                                            value = title,
                                            onValueChange = { title = it },
                                            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                            cursorBrush = SolidColor(Color(0xFF3B82F6)),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Text,
                                                capitalization = KeyboardCapitalization.Sentences,
                                                imeAction = ImeAction.Done
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onDone = {
                                                    focusManager.clearFocus()
                                                    keyboardController?.hide()
                                                }
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("entry_description_input")
                                                .onFocusChanged { focusState ->
                                                    if (focusState.isFocused) {
                                                        showKeypad = false
                                                        isSelectionAreaVisible = false
                                                    }
                                                },
                                            decorationBox = { innerTextField ->
                                                if (title.isEmpty()) {
                                                    Text(stringResource(R.string.label_description), color = Color(0xFF94A3B8), fontSize = 14.sp)
                                                }
                                                innerTextField()
                                            }
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0xFF252C3B),
                                            border = BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.55f)),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { showCustomizeDescriptionWordsDialog = true }
                                                .testTag("entry_saved_phrases_button")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Tune,
                                                    contentDescription = stringResource(R.string.entry_saved_phrases),
                                                    tint = Color(0xFF93C5FD),
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = stringResource(R.string.entry_phrases_short),
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFF93C5FD)
                                                )
                                            }
                                        }
                                    }
                                    val quickPhraseChips = remember(descriptionSuggestions, activeCategoryWords) {
                                        if (descriptionSuggestions.isNotEmpty()) {
                                            descriptionSuggestions.map { it.title }.distinct().take(8)
                                        } else {
                                            activeCategoryWords.take(8)
                                        }
                                    }
                                    AnimatedVisibility(visible = quickPhraseChips.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 80.dp, bottom = 6.dp)
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            quickPhraseChips.forEach { phrase ->
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = Color(0xFF1A2333),
                                                    border = BorderStroke(0.8.dp, Color(0xFF334155)),
                                                    modifier = Modifier.clickable {
                                                        title = if (title.isBlank() || descriptionSuggestions.isNotEmpty()) {
                                                            phrase
                                                        } else if (title.contains(phrase, ignoreCase = true)) {
                                                            title
                                                        } else {
                                                            "${title.trim()} $phrase"
                                                        }
                                                        // Fill usual category ONLY if user hasn't already chosen one
                                                        if (dataEntryConfig.canSuggestCategories() && !userExplicitlyPickedCategory && selectedCategory.isBlank()) {
                                                            val match = pastFeedEntries.firstOrNull {
                                                                it.title.equals(phrase, ignoreCase = true) && it.category.isNotBlank()
                                                            }
                                                            if (match != null) {
                                                                selectedCategory = match.category
                                                                selectedSubcategory = match.subcategory
                                                            }
                                                        }
                                                    }
                                                ) {
                                                    Text(
                                                        text = phrase,
                                                        fontSize = 11.sp,
                                                        color = Color(0xFFCBD5E1),
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = Color(0xFF2D3748), thickness = 0.8.dp)
                            }
                            OptionalEntryField.RECEIPT -> {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { receiptPickerLauncher.launch("image/*") }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.label_receipt),
                                            fontSize = 13.sp,
                                            color = Color(0xFF94A3B8),
                                            modifier = Modifier.width(80.dp)
                                        )
                                        Text(
                                            text = if (attachedReceiptPath != null) stringResource(R.string.entry_photo_attached_group) else stringResource(R.string.entry_attach_receipt_photo),
                                            fontSize = 13.sp,
                                            color = if (attachedReceiptPath != null) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { receiptPickerLauncher.launch("image/*") },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("entry_attach_receipt_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PhotoCamera,
                                                contentDescription = stringResource(R.string.entry_attach_receipt),
                                                tint = if (attachedReceiptPath != null) Color(0xFF60A5FA) else Color(0xFF94A3B8),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    AnimatedVisibility(visible = attachedReceiptPath != null) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0xFF192538),
                                            border = BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.6f)),
                                            modifier = Modifier
                                                .padding(start = 80.dp, bottom = 8.dp)
                                                .testTag("entry_attached_receipt_chip")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                val bmp = attachedReceiptBitmap
                                                val receiptImageBitmap = remember(bmp) { bmp?.asImageBitmap() }
                                                if (receiptImageBitmap != null) {
                                                    Image(
                                                        bitmap = receiptImageBitmap,
                                                        contentDescription = stringResource(R.string.entry_receipt_thumbnail),
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(34.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.Receipt,
                                                        contentDescription = null,
                                                        tint = Color(0xFF60A5FA),
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                Text(
                                                    text = stringResource(R.string.entry_receipt_attached),
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = Color.White
                                                )
                                                IconButton(
                                                    onClick = {
                                                        val toDelete = attachedReceiptPath
                                                        attachedReceiptPath = null
                                                        if (!toDelete.isNullOrBlank()) {
                                                            coroutineScope.launch(Dispatchers.IO) {
                                                                ReceiptStorageManager.deleteReceipt(toDelete)
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .testTag("entry_remove_receipt_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Close,
                                                        contentDescription = stringResource(R.string.entry_remove_receipt),
                                                        tint = Color(0xFFF87171),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(color = Color(0xFF2D3748), thickness = 0.8.dp)
                            }
                            OptionalEntryField.RECURRENCE -> { /* rendered inline on Date row */ }
                        }
                    }
                }

                } // end topFormFieldsContent

                val actionButtonsContent: @Composable () -> Unit = {
                    // ================= ACTION BUTTONS (Save & Continue) =================
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { commitRecord(continueAdding = false) },
                            enabled = canSubmit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF3B82F6),
                                contentColor = PureWhite,
                                disabledContainerColor = Color(0xFF2563EB).copy(alpha = 0.30f),
                                disabledContentColor = SlateGrey400
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("entry_save_button")
                        ) {
                            Text(
                                text = if (isGroupMode) stringResource(R.string.entry_save_group) else stringResource(R.string.action_save),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = { commitRecord(continueAdding = true) },
                            enabled = canSubmit,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1E293B),
                                contentColor = PureWhite,
                                disabledContainerColor = Color(0xFF1E293B).copy(alpha = 0.35f),
                                disabledContentColor = SlateGrey400
                            ),
                            border = BorderStroke(1.dp, if (canSubmit) Color(0xFF475569) else Color(0xFF334155)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("entry_continue_button")
                        ) {
                            Text(
                                text = stringResource(R.string.entry_save_add_another),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (inGroupView) {
                    val sharedContextLabel = remember(selectedAccount, selectedCategory, selectedSubcategory) {
                        buildList {
                            selectedAccount?.name?.takeIf { it.isNotBlank() }?.let { add(it) }
                            val cat = when {
                                selectedCategory.isNotBlank() && selectedSubcategory.isNotBlank() ->
                                    "$selectedCategory • $selectedSubcategory"
                                selectedCategory.isNotBlank() -> selectedCategory
                                else -> ""
                            }
                            if (cat.isNotBlank()) add(cat)
                        }.joinToString(" · ")
                    }
                    val activeGroupItemCount = remember(groupRows) {
                        groupRows.count { it.parsedAmount > 0.0 }
                    }

                    // Single scrollable page so the upper form moves up cleanly out of the way
                    // and the group entries occupy the full visible viewport above Total + Save.
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val viewportHeight = maxHeight
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(groupPageScrollState)
                                .testTag("group_entry_scroll_container")
                        ) {
                            topFormFieldsContent()
                            Spacer(modifier = Modifier.height(10.dp))
                            GroupRecordingSection(
                                rows = groupRows,
                                currency = baseCurrency,
                                onRowsChange = { groupRows = it },
                                onExitGroupMode = {
                                    val firstNonEmpty = groupRows.firstOrNull { !it.isCompletelyEmpty }
                                    if (firstNonEmpty != null && amountStr.isBlank()) {
                                        amountStr = firstNonEmpty.amountStr
                                        title = firstNonEmpty.description
                                    }
                                    isGroupMode = false
                                    showKeypad = true
                                },
                                embeddedInPageScroll = true,
                                showInlineTotalBar = false,
                                sharedContextLabel = sharedContextLabel,
                                onTapSharedContext = {
                                    coroutineScope.launch {
                                        groupPageScrollState.animateScrollTo(0)
                                    }
                                },
                                onRowAdded = {
                                    groupRowAddScrollTrigger++
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = viewportHeight)
                                    .onGloballyPositioned { coords ->
                                        groupSectionTopPx = coords.positionInParent().y.toInt()
                                    }
                            )
                        }
                    }

                    // Sticky Total + Save pinned right above the soft keyboard
                    GroupRecordingTotalBar(
                        activeItemCount = activeGroupItemCount,
                        totalAmount = groupTotalAmount,
                        currency = baseCurrency
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    actionButtonsContent()
                    Spacer(modifier = Modifier.height(8.dp))
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                    ) {
                        topFormFieldsContent()
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    actionButtonsContent()
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // ================= BOTTOM CONDITIONAL VIEW: KEYPAD vs SELECTION ZONE =================
                if (inGroupView) {
                    // Group mode renders rows above pinned Total + Save; system keypad handles input
                } else if (showKeypad && !isImeVisible) {
                    // Custom 4x4 keypad (fixed intrinsic height so it never gets crushed on compact screens)
                    FinancialKeypad(
                        currentAmount = amountStr,
                        onAmountChange = { newFormatted ->
                            amountStr = newFormatted
                        },
                        onDone = {
                            showKeypad = false
                            if (dataEntryConfig.isFieldVisible(OptionalEntryField.NOTE)) {
                                activePickerMode = PickerMode.NOTES
                                isSelectionAreaVisible = true
                            } else {
                                isSelectionAreaVisible = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (isSelectionAreaVisible) {
                    // ================= 2-COLUMN GROUPED PICKER (Accounts / Categories / Notes) =================
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 220.dp)
                            .fillMaxWidth()
                    ) {
                        // Header of picker section: Title + Swap Icon + Actions (including "X" close/minimize button)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF252C3B))
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val pickerTitle = when (activePickerMode) {
                                PickerMode.ACCOUNTS -> stringResource(R.string.label_accounts)
                                PickerMode.CATEGORIES -> when (selectedType) {
                                    "EXPENSE" -> stringResource(R.string.type_expenses)
                                    "INCOME" -> stringResource(R.string.type_income)
                                    else -> stringResource(R.string.label_categories)
                                }
                                PickerMode.NOTES -> stringResource(R.string.label_notes)
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clickable {
                                        // Cycle through Accounts -> Categories (-> Notes only if enabled in Settings)
                                        val noteEnabled = dataEntryConfig.isFieldVisible(OptionalEntryField.NOTE)
                                        activePickerMode = when (activePickerMode) {
                                            PickerMode.ACCOUNTS -> PickerMode.CATEGORIES
                                            PickerMode.CATEGORIES -> if (noteEnabled) PickerMode.NOTES else PickerMode.ACCOUNTS
                                            PickerMode.NOTES -> PickerMode.ACCOUNTS
                                        }
                                    }
                                    .testTag("picker_mode_switch")
                            ) {
                                Text(
                                    text = pickerTitle,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Icon(
                                    imageVector = Icons.Default.SwapHoriz,
                                    contentDescription = stringResource(R.string.entry_switch_grouping),
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Pencil shortcut: opens Settings -> Accounts & Categories on the matching tab
                                // while preserving the entire unsaved entry draft underneath!
                                if (activePickerMode == PickerMode.ACCOUNTS || activePickerMode == PickerMode.CATEGORIES) {
                                    IconButton(
                                        onClick = {
                                            hadAccountSelectionBeforeSettings = selectedAccountId != null
                                            hadToAccountSelectionBeforeSettings = toAccountId != null
                                            hadCategorySelectionBeforeSettings = selectedCategory.isNotBlank()
                                            inlineSettingsTab = when {
                                                activePickerMode == PickerMode.ACCOUNTS -> 0
                                                selectedType == "INCOME" -> 2
                                                else -> 1
                                            }
                                            onOpenSettings?.invoke(
                                                when (inlineSettingsTab) {
                                                    0 -> "accounts"
                                                    2 -> "income"
                                                    else -> "expense"
                                                }
                                            )
                                        },
                                        modifier = Modifier
                                            .size(28.dp)
                                            .testTag("picker_pencil_settings_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = stringResource(R.string.entry_edit_in_settings),
                                            tint = Color(0xFF93C5FD),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                // Highlighted "X" Button from Image 1: minimizes the selection area beneath!
                                IconButton(
                                    onClick = {
                                        isSelectionAreaVisible = false
                                    },
                                    modifier = Modifier
                                        .size(24.dp)
                                        .testTag("minimize_selection_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.entry_minimize_selection),
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Smart Quick Sections: Last used first, then Most used (90 days, max 5, never repeating last used)
                        val showQuickPickerBar = dataEntryConfig.suggestionsEnabled &&
                            dataEntryConfig.showPickerQuickSuggestions &&
                            (activePickerMode == PickerMode.ACCOUNTS || (activePickerMode == PickerMode.CATEGORIES && selectedType != "TRANSFER"))
                        if (showQuickPickerBar) {
                            when (activePickerMode) {
                                PickerMode.ACCOUNTS -> {
                                    if (rankedAccounts.lastUsed != null || rankedAccounts.mostUsed.isNotEmpty()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(Color(0xFF19202C))
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                                .testTag("picker_accounts_quick_sections"),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                rankedAccounts.lastUsed?.let { lu ->
                                                    Surface(
                                                        shape = RoundedCornerShape(14.dp),
                                                        color = Color(0xFF1E3A8A),
                                                        border = BorderStroke(1.dp, Color(0xFF60A5FA)),
                                                        modifier = Modifier
                                                            .clickable {
                                                                deletedOrHiddenNotice = null
                                                                if (selectedType == "TRANSFER" && activeTransferAccountTarget == "TO") {
                                                                    toAccountId = lu.id
                                                                    userExplicitlyPickedToAccount = true
                                                                    showKeypad = true
                                                                    isSelectionAreaVisible = false
                                                                } else {
                                                                    selectedAccountId = lu.id
                                                                    userExplicitlyPickedAccount = true
                                                                    if (selectedType == "TRANSFER") {
                                                                        activeTransferAccountTarget = "TO"
                                                                    } else {
                                                                        activePickerMode = PickerMode.CATEGORIES
                                                                    }
                                                                }
                                                            }
                                                            .testTag("picker_last_used_account_${lu.id}")
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.entry_last_used, lu.name),
                                                            color = PureWhite,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                }
                                                if (rankedAccounts.mostUsed.isNotEmpty()) {
                                                    Text(
                                                        text = "${stringResource(R.string.entry_most_used)}:",
                                                        color = Color(0xFF94A3B8),
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    rankedAccounts.mostUsed.forEach { mu ->
                                                        Surface(
                                                            shape = RoundedCornerShape(14.dp),
                                                            color = Color(0xFF252C3B),
                                                            border = BorderStroke(1.dp, Color(0xFF334155)),
                                                            modifier = Modifier
                                                                .clickable {
                                                                    deletedOrHiddenNotice = null
                                                                    if (selectedType == "TRANSFER" && activeTransferAccountTarget == "TO") {
                                                                        toAccountId = mu.id
                                                                        userExplicitlyPickedToAccount = true
                                                                        showKeypad = true
                                                                        isSelectionAreaVisible = false
                                                                    } else {
                                                                        selectedAccountId = mu.id
                                                                        userExplicitlyPickedAccount = true
                                                                        if (selectedType == "TRANSFER") {
                                                                            activeTransferAccountTarget = "TO"
                                                                        } else {
                                                                            activePickerMode = PickerMode.CATEGORIES
                                                                        }
                                                                    }
                                                                }
                                                                .testTag("picker_most_used_account_${mu.id}")
                                                        ) {
                                                            Text(
                                                                text = mu.name,
                                                                color = Color(0xFFE2E8F0),
                                                                fontSize = 11.sp,
                                                                maxLines = 1,
                                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        HorizontalDivider(color = Color(0xFF2D3748), thickness = 0.8.dp)
                                    }
                                }
                                PickerMode.CATEGORIES -> {
                                    if (rankedCategories.lastUsed != null || rankedCategories.mostUsed.isNotEmpty()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(Color(0xFF19202C))
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                                .testTag("picker_categories_quick_sections"),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                rankedCategories.lastUsed?.let { lu ->
                                                    Surface(
                                                        shape = RoundedCornerShape(14.dp),
                                                        color = Color(0xFF1E3A8A),
                                                        border = BorderStroke(1.dp, Color(0xFF60A5FA)),
                                                        modifier = Modifier
                                                            .clickable {
                                                                deletedOrHiddenNotice = null
                                                                selectedCategoryGroup = lu.name
                                                                selectedCategory = lu.name
                                                                userExplicitlyPickedCategory = true
                                                                if (lu.subcategories.isEmpty()) {
                                                                    selectedSubcategory = ""
                                                                    showKeypad = true
                                                                    isSelectionAreaVisible = false
                                                                }
                                                            }
                                                            .testTag("picker_last_used_category")
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.entry_last_used, lu.name),
                                                            color = PureWhite,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                }
                                                if (rankedCategories.mostUsed.isNotEmpty()) {
                                                    Text(
                                                        text = "${stringResource(R.string.entry_most_used)}:",
                                                        color = Color(0xFF94A3B8),
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    rankedCategories.mostUsed.forEach { mu ->
                                                        Surface(
                                                            shape = RoundedCornerShape(14.dp),
                                                            color = Color(0xFF252C3B),
                                                            border = BorderStroke(1.dp, Color(0xFF334155)),
                                                            modifier = Modifier
                                                                .clickable {
                                                                    deletedOrHiddenNotice = null
                                                                    selectedCategoryGroup = mu.name
                                                                    selectedCategory = mu.name
                                                                    userExplicitlyPickedCategory = true
                                                                    if (mu.subcategories.isEmpty()) {
                                                                        selectedSubcategory = ""
                                                                        showKeypad = true
                                                                        isSelectionAreaVisible = false
                                                                    }
                                                                }
                                                        ) {
                                                            Text(
                                                                text = mu.name,
                                                                color = Color(0xFFE2E8F0),
                                                                fontSize = 11.sp,
                                                                maxLines = 1,
                                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        HorizontalDivider(color = Color(0xFF2D3748), thickness = 0.8.dp)
                                    }
                                }
                                else -> {}
                            }
                        }

                        // 2-Column Split: Left (Groups), Right (Sub-items)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(Color(0xFF131922))
                        ) {
                            // LEFT COLUMN: Groups (42% width)
                            LazyColumn(
                                modifier = Modifier
                                    .weight(0.42f)
                                    .fillMaxHeight()
                                    .background(Color(0xFF1A212D))
                            ) {
                                when (activePickerMode) {
                                    PickerMode.ACCOUNTS -> {
                                        items(canonicalAccountGroups) { groupName ->
                                            val isSelected = selectedAccountGroup == groupName
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(if (isSelected) Color(0xFF5B2329) else Color.Transparent)
                                                    .clickable { selectedAccountGroup = groupName }
                                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = groupName,
                                                    fontSize = 13.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) Color.White else Color(0xFFCBD5E1),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = if (isSelected) Color.White else Color(0xFF64748B),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                        }
                                    }
                                    PickerMode.CATEGORIES -> {
                                        val parentGroups = currentCategoryGroups.keys.toList()
                                        items(parentGroups) { groupName ->
                                            val isSelected = selectedCategoryGroup == groupName
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(if (isSelected) Color(0xFF5B2329) else Color.Transparent)
                                                    .clickable {
                                                        selectedCategoryGroup = groupName
                                                        selectedCategory = groupName
                                                        userExplicitlyPickedCategory = true
                                                        val subs = currentCategoryGroups[groupName] ?: emptyList()
                                                        if (subs.isEmpty() || (subs.size == 1 && subs.first() == "General")) {
                                                            selectedSubcategory = subs.firstOrNull() ?: ""
                                                            showKeypad = true
                                                            isSelectionAreaVisible = false
                                                        }
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = groupName,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) Color.White else Color(0xFFCBD5E1),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = if (isSelected) Color.White else Color(0xFF64748B),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                        }
                                        item {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { showQuickAddCategoryDialog = true }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Add,
                                                    contentDescription = stringResource(R.string.entry_new_category),
                                                    tint = Color(0xFF60A5FA),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(R.string.entry_new_category),
                                                    color = Color(0xFF60A5FA),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                        }
                                    }
                                    PickerMode.NOTES -> {
                                        // Left column shows time groupings: "Today", "Yesterday", "This Week", "Earlier", "Frequent"
                                        val timeGroups = groupedNotesMap.keys.toList()
                                        items(timeGroups) { groupName ->
                                            val isSelected = selectedNoteTimeGroup == groupName
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(if (isSelected) Color(0xFF5B2329) else Color.Transparent)
                                                    .clickable { selectedNoteTimeGroup = groupName }
                                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = localizedNoteTimeGroup(groupName),
                                                    fontSize = 13.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) Color.White else Color(0xFFCBD5E1),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = if (isSelected) Color.White else Color(0xFF64748B),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                        }
                                    }
                                }
                            }

                            // Vertical Divider separating left and right columns
                            VerticalDivider(color = Color(0xFF2D3748), thickness = 1.dp)

                            // RIGHT COLUMN: Items under selected group (58% width)
                            LazyColumn(
                                modifier = Modifier
                                    .weight(0.58f)
                                    .fillMaxHeight()
                                    .background(Color(0xFF131922))
                            ) {
                                when (activePickerMode) {
                                    PickerMode.ACCOUNTS -> {
                                        val accountsInGroup = groupedAccountsMap[selectedAccountGroup] ?: emptyList()
                                        if (accountsInGroup.isEmpty()) {
                                            item {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(20.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.entry_no_accounts_in_group, selectedAccountGroup),
                                                        fontSize = 12.sp,
                                                        color = Color(0xFF94A3B8)
                                                    )
                                                }
                                            }
                                        } else {
                                            items(accountsInGroup, key = { it.id }) { acc ->
                                                val isAccSelected = if (selectedType == "TRANSFER" && activeTransferAccountTarget == "TO") {
                                                    toAccountId == acc.id
                                                } else {
                                                    selectedAccountId == acc.id
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (isAccSelected) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color.Transparent)
                                                        .clickable {
                                                            deletedOrHiddenNotice = null
                                                            if (selectedType == "TRANSFER") {
                                                                if (activeTransferAccountTarget == "FROM") {
                                                                    selectedAccountId = acc.id
                                                                    userExplicitlyPickedAccount = true
                                                                    activeTransferAccountTarget = "TO"
                                                                } else {
                                                                    toAccountId = acc.id
                                                                    userExplicitlyPickedToAccount = true
                                                                    showKeypad = true
                                                                    isSelectionAreaVisible = false
                                                                }
                                                            } else {
                                                                selectedAccountId = acc.id
                                                                userExplicitlyPickedAccount = true
                                                                activePickerMode = PickerMode.CATEGORIES
                                                                isSelectionAreaVisible = true
                                                                showKeypad = false
                                                                if (selectedCategoryGroup.isBlank() || !currentCategoryGroups.containsKey(selectedCategoryGroup)) {
                                                                    selectedCategoryGroup = currentCategoryGroups.keys.firstOrNull() ?: ""
                                                                }
                                                            }
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = acc.name,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isAccSelected) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isAccSelected) Color(0xFF60A5FA) else Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    if (isAccSelected) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = stringResource(R.string.label_selected),
                                                            tint = Color(0xFF60A5FA),
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                                HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                            }
                                        }
                                    }
                                    PickerMode.CATEGORIES -> {
                                        val subcategories = currentCategoryGroups[selectedCategoryGroup] ?: emptyList()
                                        if (dataEntryConfig.suggestionsEnabled && dataEntryConfig.showPickerQuickSuggestions &&
                                            (rankedSubcategories.lastUsed != null || rankedSubcategories.mostUsed.isNotEmpty())
                                        ) {
                                            item(key = "subcat_quick_ranks") {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(Color(0xFF19202C))
                                                        .horizontalScroll(rememberScrollState())
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    rankedSubcategories.lastUsed?.let { luSub ->
                                                        Surface(
                                                            shape = RoundedCornerShape(12.dp),
                                                            color = Color(0xFF1E3A8A),
                                                            border = BorderStroke(1.dp, Color(0xFF60A5FA)),
                                                            modifier = Modifier.clickable {
                                                                deletedOrHiddenNotice = null
                                                                selectedCategory = selectedCategoryGroup
                                                                userExplicitlyPickedCategory = true
                                                                selectedSubcategory = luSub.name
                                                                showKeypad = true
                                                                isSelectionAreaVisible = false
                                                            }
                                                        ) {
                                                            Text(
                                                                text = stringResource(R.string.entry_last_short, luSub.name),
                                                                color = PureWhite,
                                                                fontSize = 10.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                            )
                                                        }
                                                    }
                                                    rankedSubcategories.mostUsed.forEach { muSub ->
                                                        Surface(
                                                            shape = RoundedCornerShape(12.dp),
                                                            color = Color(0xFF252C3B),
                                                            border = BorderStroke(1.dp, Color(0xFF334155)),
                                                            modifier = Modifier.clickable {
                                                                deletedOrHiddenNotice = null
                                                                selectedCategory = selectedCategoryGroup
                                                                userExplicitlyPickedCategory = true
                                                                selectedSubcategory = muSub.name
                                                                showKeypad = true
                                                                isSelectionAreaVisible = false
                                                            }
                                                        ) {
                                                            Text(
                                                                text = muSub.name,
                                                                color = Color(0xFFE2E8F0),
                                                                fontSize = 10.5.sp,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                            }
                                        }
                                        if (subcategories.isEmpty()) {
                                            item {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(20.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.entry_no_subcategories),
                                                        fontSize = 12.sp,
                                                        color = Color(0xFF94A3B8)
                                                    )
                                                }
                                            }
                                        } else {
                                            items(subcategories) { subcat ->
                                                val isSubSelected = selectedSubcategory == subcat
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (isSubSelected) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color.Transparent)
                                                    .clickable {
                                                        selectedCategory = selectedCategoryGroup
                                                        userExplicitlyPickedCategory = true
                                                        selectedSubcategory = subcat
                                                        showKeypad = true
                                                        isSelectionAreaVisible = false
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = subcat,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isSubSelected) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isSubSelected) Color(0xFF60A5FA) else Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    if (isSubSelected) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = stringResource(R.string.label_selected),
                                                            tint = Color(0xFF60A5FA),
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                                HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                            }
                                        }
                                        item {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { showQuickAddSubcategoryDialog = true }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.AddCircleOutline,
                                                    contentDescription = stringResource(R.string.entry_add_subcategory),
                                                    tint = Color(0xFF4ADE80),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(R.string.entry_add_subcategory),
                                                    color = Color(0xFF4ADE80),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                        }
                                    }
                                    PickerMode.NOTES -> {
                                        // Right column shows notes associated with the selected time group
                                        val notesInGroup = groupedNotesMap[selectedNoteTimeGroup] ?: emptyList()
                                        if (notesInGroup.isEmpty()) {
                                            item {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(20.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = stringResource(
                                                            R.string.entry_no_notes_for_period,
                                                            localizedNoteTimeGroup(selectedNoteTimeGroup)
                                                        ),
                                                        fontSize = 12.sp,
                                                        color = Color(0xFF94A3B8)
                                                    )
                                                }
                                            }
                                        } else {
                                            items(notesInGroup) { noteItem ->
                                                val isNoteSelected = notes.trim() == noteItem.trim()
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(if (isNoteSelected) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color.Transparent)
                                                        .clickable {
                                                            notes = noteItem
                                                            isSelectionAreaVisible = false
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = noteItem,
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isNoteSelected) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isNoteSelected) Color(0xFF60A5FA) else Color.White,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    if (isNoteSelected) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = stringResource(R.string.entry_selected_note),
                                                            tint = Color(0xFF60A5FA),
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                                HorizontalDivider(color = Color(0xFF242C3C), thickness = 0.5.dp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Minimization state: Selection area is minimized via "X" button
                    // Provide a sleek affordance pill to restore selection area
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF252C3B),
                            border = BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.4f)),
                            modifier = Modifier
                                .clickable {
                                    isSelectionAreaVisible = true
                                }
                                .testTag("restore_selection_area_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.UnfoldMore,
                                    contentDescription = stringResource(R.string.entry_expand_selection),
                                    tint = Color(0xFF60A5FA),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.entry_tap_to_expand),
                                    fontSize = 12.sp,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQuickAddSubcategoryDialog) {
        val targetCat = selectedCategoryGroup.ifBlank { if (selectedType == "INCOME") "Primary Salary" else "Food & Beverages" }
        AlertDialog(
            onDismissRequest = {
                showQuickAddSubcategoryDialog = false
                newSubcategoryInput = ""
            },
            title = {
                Text(
                    stringResource(R.string.entry_add_sub_dialog_title, targetCat),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                OutlinedTextField(
                    value = newSubcategoryInput,
                    onValueChange = { newSubcategoryInput = it },
                    label = { Text(stringResource(R.string.entry_sub_name_label)) },
                    placeholder = { Text(stringResource(R.string.entry_sub_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("quick_add_subcat_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newSubcategoryInput.trim()
                        if (trimmed.isNotBlank()) {
                            val existingCustom = customCategories.firstOrNull { it.name.equals(targetCat, ignoreCase = true) }
                            if (existingCustom != null) {
                                val curSubs = existingCustom.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                                val updated = (curSubs + trimmed).distinct().joinToString(", ")
                                viewModel.updateCustomCategory(existingCustom.copy(subcategoriesCsv = updated))
                            } else {
                                val defaultSubs = CategoryRegistry.getDefaultSubcategories(targetCat)
                                val allSubs = (defaultSubs + trimmed).distinct()
                                viewModel.addCustomCategory(
                                    name = targetCat,
                                    type = selectedType,
                                    subcategories = allSubs
                                )
                            }
                            selectedCategory = targetCat
                            selectedSubcategory = trimmed
                            showQuickAddSubcategoryDialog = false
                            newSubcategoryInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    enabled = newSubcategoryInput.isNotBlank()
                ) {
                    Text(stringResource(R.string.entry_add_subcategory), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showQuickAddSubcategoryDialog = false
                    newSubcategoryInput = ""
                }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showQuickAddCategoryDialog) {
        AlertDialog(
            onDismissRequest = {
                showQuickAddCategoryDialog = false
                newCategoryNameInput = ""
                newCategorySubsInput = ""
            },
            title = {
                val localizedSelectedType = when (selectedType) {
                    "INCOME" -> stringResource(R.string.type_income)
                    "EXPENSE" -> stringResource(R.string.type_expense)
                    else -> stringResource(R.string.type_transfer)
                }
                Text(
                    stringResource(R.string.entry_add_new_cat_title, localizedSelectedType),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newCategoryNameInput,
                        onValueChange = { newCategoryNameInput = it },
                        label = { Text(stringResource(R.string.entry_cat_name_req)) },
                        placeholder = { Text(stringResource(R.string.entry_cat_name_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("quick_add_cat_name_input")
                    )
                    OutlinedTextField(
                        value = newCategorySubsInput,
                        onValueChange = { newCategorySubsInput = it },
                        label = { Text(stringResource(R.string.entry_subs_comma)) },
                        placeholder = { Text(stringResource(R.string.ac_subs_placeholder)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val catName = newCategoryNameInput.trim()
                        if (catName.isNotBlank()) {
                            val subs = newCategorySubsInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                            val finalSubs = if (subs.isNotEmpty()) subs else listOf("General")
                            viewModel.addCustomCategory(
                                name = catName,
                                type = selectedType,
                                subcategories = finalSubs
                            )
                            selectedCategoryGroup = catName
                            selectedCategory = catName
                            selectedSubcategory = finalSubs.first()
                            showQuickAddCategoryDialog = false
                            newCategoryNameInput = ""
                            newCategorySubsInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    enabled = newCategoryNameInput.isNotBlank()
                ) {
                    Text(stringResource(R.string.entry_create_cat_btn), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showQuickAddCategoryDialog = false
                    newCategoryNameInput = ""
                    newCategorySubsInput = ""
                }) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= TRANSFER / EXPENSE / GROUP FEE DIALOG =================
    if (showFeeDialog) {
        var tempFeeStr by remember(transferFeeStr) { mutableStateOf(transferFeeStr) }
        var selectedFeeCategory by remember { mutableStateOf<TransferCategory?>(null) }

        val isExpenseFeeContext = selectedType == "EXPENSE"
        val isGroupFeeContext = isExpenseFeeContext && isGroupMode
        val fromAccountForFee = accounts.find { it.id == selectedAccountId }
        val toAccountForFee = if (selectedType == "TRANSFER") accounts.find { it.id == toAccountId } else null
        val transferAmountForFee = if (isGroupFeeContext) groupTotalAmount else (amountStr.replace(",", "").toDoubleOrNull() ?: 0.0)
        val allSuggestions = remember(tariffSchedules, fromAccountForFee, toAccountForFee, transferAmountForFee) {
            if (transferAmountForFee > 0.0) {
                TransferTariffMatcher.suggestForTransfer(
                    schedules = tariffSchedules,
                    fromAccount = fromAccountForFee,
                    toAccount = toAccountForFee,
                    amount = transferAmountForFee
                )
            } else emptyList()
        }
        val displayedSuggestions = remember(allSuggestions, selectedFeeCategory) {
            when (selectedFeeCategory) {
                null -> allSuggestions.filter { it.isRecommendedRoute }.ifEmpty { allSuggestions.take(4) }
                else -> allSuggestions.filter { it.schedule.rail.category == selectedFeeCategory }
            }
        }
        val feeDialogTitle = when {
            isGroupFeeContext -> stringResource(R.string.entry_group_payment_fee)
            isExpenseFeeContext -> stringResource(R.string.entry_payment_fee_charges)
            else -> stringResource(R.string.entry_transfer_fee_charges)
        }
        val feeDialogDescription = when {
            isGroupFeeContext -> stringResource(R.string.entry_group_fee_desc, baseCurrency)
            isExpenseFeeContext -> stringResource(R.string.entry_payment_fee_desc, baseCurrency)
            else -> stringResource(R.string.entry_transfer_fee_desc, baseCurrency)
        }
        val paymentTypeRailOptions = listOf(
            null to stringResource(R.string.entry_rail_auto),
            TransferRail.VODACOM_SAME_NETWORK to stringResource(R.string.entry_rail_same_net),
            TransferRail.VODACOM_OTHER_NETWORK to stringResource(R.string.entry_rail_other_net),
            TransferRail.VODACOM_TO_BANK to stringResource(R.string.entry_rail_to_bank),
            TransferRail.VODACOM_TO_CASH to stringResource(R.string.entry_rail_cash_out),
            TransferRail.CRDB_TO_CRDB to stringResource(R.string.entry_rail_crdb_crdb),
            TransferRail.CRDB_TO_OTHER_BANK to stringResource(R.string.entry_rail_tiss),
            TransferRail.CRDB_TO_MOBILE to stringResource(R.string.entry_rail_bank_mob)
        )

        AlertDialog(
            onDismissRequest = { showFeeDialog = false },
            containerColor = Color(0xFF192538),
            titleContentColor = PureWhite,
            textContentColor = Color(0xFFCBD5E1),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Payments,
                        contentDescription = null,
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = feeDialogTitle,
                        fontWeight = FontWeight.Bold,
                        color = PureWhite
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = feeDialogDescription,
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                    OutlinedTextField(
                        value = tempFeeStr,
                        onValueChange = { input ->
                            val filtered = input.filter { ch -> ch.isDigit() || ch == '.' }
                            val dotIdx = filtered.indexOf('.')
                            tempFeeStr = if (dotIdx >= 0) {
                                filtered.substring(0, dotIdx + 1) + filtered.substring(dotIdx + 1).replace(".", "")
                            } else filtered
                        },
                        label = {
                            Text(
                                when {
                                    isGroupFeeContext -> stringResource(R.string.entry_group_fee_input, baseCurrency)
                                    isExpenseFeeContext -> stringResource(R.string.entry_payment_fee_input, baseCurrency)
                                    else -> stringResource(R.string.entry_transfer_fee_input, baseCurrency)
                                }
                            )
                        },
                        placeholder = { Text("0", color = Color(0xFF94A3B8)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            focusedBorderColor = Color(0xFF60A5FA),
                            unfocusedBorderColor = Color(0xFF475569),
                            focusedContainerColor = Color(0xFF131922),
                            unfocusedContainerColor = Color(0xFF131922),
                            focusedLabelColor = Color(0xFF93C5FD),
                            unfocusedLabelColor = Color(0xFF94A3B8),
                            cursorColor = Color(0xFF60A5FA)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transfer_fee_input")
                    )

                    if (tariffFeeSettings.autoFillFees) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isExpenseFeeContext) stringResource(R.string.entry_payment_type_tariff) else stringResource(R.string.entry_transfer_type_tariff),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF93C5FD)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                paymentTypeRailOptions.forEach { (rail, label) ->
                                    FilterChip(
                                        selected = selectedFeeRailOverride == rail,
                                        onClick = {
                                            selectedFeeRailOverride = rail
                                            feeManuallyEdited = false
                                            if (rail != null && transferAmountForFee > 0.0) {
                                                val match = TransferTariffMatcher.findBestTariffMatch(
                                                    schedules = tariffSchedules,
                                                    fromAccount = fromAccountForFee,
                                                    toAccount = toAccountForFee,
                                                    amount = transferAmountForFee,
                                                    explicitRail = rail
                                                )
                                                tempFeeStr = if (match != null) {
                                                    if (match.totalFee % 1.0 == 0.0) match.totalFee.toLong().toString() else match.totalFee.toString()
                                                } else ""
                                            }
                                        },
                                        label = { Text(label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = Color(0xFF131922),
                                            labelColor = Color(0xFFCBD5E1),
                                            selectedContainerColor = Color(0xFF2563EB),
                                            selectedLabelColor = PureWhite
                                        ),
                                        modifier = Modifier.testTag("fee_rail_chip_${rail?.id ?: "auto"}")
                                    )
                                }
                            }
                        }

                        if (feeManuallyEdited) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.entry_manual_fee_kept),
                                    fontSize = 11.sp,
                                    color = Color(0xFFCBD5E1)
                                )
                                TextButton(
                                    onClick = {
                                        feeManuallyEdited = false
                                        val match = TransferTariffMatcher.findBestTariffMatch(
                                            schedules = tariffSchedules,
                                            fromAccount = fromAccountForFee,
                                            toAccount = toAccountForFee,
                                            amount = transferAmountForFee,
                                            explicitRail = selectedFeeRailOverride
                                        )
                                        tempFeeStr = if (match != null) {
                                            if (match.totalFee % 1.0 == 0.0) match.totalFee.toLong().toString() else match.totalFee.toString()
                                        } else ""
                                    },
                                    modifier = Modifier.testTag("dialog_use_tariff_fee_button")
                                ) {
                                    Text(stringResource(R.string.entry_use_tariff_fee), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF60A5FA))
                                }
                            }
                        } else if (transferAmountForFee > 0.0 && feeHasNoTariffMatch) {
                            Text(
                                text = stringResource(R.string.entry_no_tariff_route),
                                fontSize = 11.sp,
                                color = WarningAmber
                            )
                        }
                    }

                    if (transferAmountForFee > 0.0 && allSuggestions.isNotEmpty()) {
                        HorizontalDivider(color = Color(0xFF334155))
                        Text(
                            text = stringResource(R.string.entry_suggested_fees),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF93C5FD)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedFeeCategory == null,
                                onClick = { selectedFeeCategory = null },
                                label = { Text(stringResource(R.string.label_recommended), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color(0xFF131922),
                                    labelColor = Color(0xFFCBD5E1),
                                    selectedContainerColor = Color(0xFF2563EB),
                                    selectedLabelColor = PureWhite
                                )
                            )
                            TransferCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = selectedFeeCategory == cat,
                                    onClick = { selectedFeeCategory = cat },
                                    label = { Text(cat.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = Color(0xFF131922),
                                        labelColor = Color(0xFFCBD5E1),
                                        selectedContainerColor = Color(0xFF2563EB),
                                        selectedLabelColor = PureWhite
                                    )
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            displayedSuggestions.forEach { match ->
                                val feeText = if (match.totalFee == 0.0) {
                                    stringResource(R.string.label_free)
                                } else if (match.totalFee % 1.0 == 0.0) {
                                    String.format(Locale.US, "%,.0f", match.totalFee)
                                } else {
                                    String.format(Locale.US, "%,.2f", match.totalFee)
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (match.isRecommendedRoute) Color(0xFF1E3A5F) else Color(0xFF131922),
                                    border = BorderStroke(
                                        1.dp,
                                        if (match.isRecommendedRoute) Color(0xFF60A5FA) else Color(0xFF334155)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            tempFeeStr = if (match.totalFee % 1.0 == 0.0) {
                                                match.totalFee.toLong().toString()
                                            } else {
                                                match.totalFee.toString()
                                            }
                                            selectedFeeRailOverride = match.schedule.rail
                                        }
                                        .testTag("fee_suggestion_${match.schedule.rail.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = match.schedule.rail.shortTitle,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PureWhite,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${match.tier.rangeShortLabel()} • ${match.breakdownText}",
                                                fontSize = 10.5.sp,
                                                color = Color(0xFF94A3B8),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = feeText,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF93C5FD)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (transferAmountForFee <= 0.0) {
                        Text(
                            text = if (isExpenseFeeContext) {
                                stringResource(R.string.entry_tip_payment_tariff)
                            } else {
                                stringResource(R.string.entry_tip_transfer_tariff)
                            },
                            fontSize = 11.5.sp,
                            color = Color(0xFF93C5FD)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = tempFeeStr.trim()
                        val feeVal = cleaned.toDoubleOrNull() ?: 0.0
                        transferFeeStr = if (cleaned.isEmpty() || feeVal == 0.0) "0" else formatAmountWithCommas(cleaned)
                        feeManuallyEdited = true
                        showFeeDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2563EB),
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.testTag("confirm_transfer_fee_button")
                ) {
                    Text(stringResource(R.string.entry_save_fee), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        transferFeeStr = "0"
                        feeManuallyEdited = true
                        showFeeDialog = false
                    },
                    modifier = Modifier.testTag("set_fee_zero_button")
                ) {
                    Text(stringResource(R.string.entry_set_to_zero), color = ExpenseRedDarkSurface)
                }
            }
        )
    }

    // ================= RECURRENCE & NEXT EXPENSE DIALOG =================
    if (showRecurrenceDialog) {
        val recurrenceRadioColors = RadioButtonDefaults.colors(
            selectedColor = Color(0xFF60A5FA),
            unselectedColor = Color(0xFF94A3B8)
        )
        AlertDialog(
            onDismissRequest = { showRecurrenceDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = null,
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.entry_repeat_dialog_title),
                        fontWeight = FontWeight.Bold,
                        color = PureWhite
                    )
                }
            },
            containerColor = Color(0xFF192538),
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.entry_repeat_dialog_desc),
                        fontSize = 12.5.sp,
                        color = Color(0xFF94A3B8)
                    )

                    // Option 1: Repeats Monthly
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selectedRecurrenceType == "MONTHLY") Color(0xFF1E3A8A) else Color(0xFF252C3B),
                        border = BorderStroke(1.dp, if (selectedRecurrenceType == "MONTHLY") Color(0xFF60A5FA) else Color(0xFF333D4F)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedRecurrenceType = "MONTHLY" }
                            .padding(vertical = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedRecurrenceType == "MONTHLY",
                                onClick = { selectedRecurrenceType = "MONTHLY" },
                                colors = recurrenceRadioColors
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(stringResource(R.string.entry_repeats_monthly), fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 14.sp)
                                Text(stringResource(R.string.entry_repeats_monthly_sub), fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
                            }
                        }
                    }

                    // Option 2: No Months (One-Off / Non-monthly)
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selectedRecurrenceType == "NO_MONTHS") Color(0xFF1E3A8A) else Color(0xFF252C3B),
                        border = BorderStroke(1.dp, if (selectedRecurrenceType == "NO_MONTHS") Color(0xFF60A5FA) else Color(0xFF333D4F)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedRecurrenceType = "NO_MONTHS" }
                            .padding(vertical = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedRecurrenceType == "NO_MONTHS",
                                onClick = { selectedRecurrenceType = "NO_MONTHS" },
                                colors = recurrenceRadioColors
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(stringResource(R.string.entry_no_months), fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 14.sp)
                                Text(stringResource(R.string.entry_one_off_planned), fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
                            }
                        }
                    }

                    // Option 3: Customizable
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selectedRecurrenceType == "CUSTOMIZABLE") Color(0xFF1E3A8A) else Color(0xFF252C3B),
                        border = BorderStroke(1.dp, if (selectedRecurrenceType == "CUSTOMIZABLE") Color(0xFF60A5FA) else Color(0xFF333D4F)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedRecurrenceType = "CUSTOMIZABLE" }
                            .padding(vertical = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = selectedRecurrenceType == "CUSTOMIZABLE",
                                    onClick = { selectedRecurrenceType = "CUSTOMIZABLE" },
                                    colors = recurrenceRadioColors
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(stringResource(R.string.label_custom), fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 14.sp)
                                    Text(stringResource(R.string.entry_custom_cycle_sub), fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
                                }
                            }
                            if (selectedRecurrenceType == "CUSTOMIZABLE") {
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = customIntervalStr,
                                    onValueChange = {
                                        customIntervalStr = it.filter { ch -> ch.isDigit() }
                                        customIntervalDays = customIntervalStr.toIntOrNull() ?: 30
                                    },
                                    label = { Text(stringResource(R.string.entry_interval_days)) },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = PureWhite,
                                        unfocusedTextColor = PureWhite,
                                        focusedBorderColor = Color(0xFF60A5FA),
                                        unfocusedBorderColor = Color(0xFF475569),
                                        focusedContainerColor = Color(0xFF131922),
                                        unfocusedContainerColor = Color(0xFF131922),
                                        focusedLabelColor = Color(0xFF93C5FD),
                                        unfocusedLabelColor = Color(0xFF94A3B8),
                                        cursorColor = Color(0xFF60A5FA)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showRecurrenceDialog = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2563EB),
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_done), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        selectedRecurrenceType = null
                        showRecurrenceDialog = false
                    }
                ) {
                    Text(stringResource(R.string.entry_clear_no_repeat), color = ExpenseRedDarkSurface)
                }
            }
        )
    }

    // ================= CUSTOMIZE DESCRIPTION WORDS DIALOG =================
    if (showCustomizeDescriptionWordsDialog) {
        CustomizeDescriptionWordsDialog(
            initialCategory = selectedCategory.ifBlank { selectedCategoryGroup },
            pastFeedEntries = pastFeedEntries,
            onDismiss = { showCustomizeDescriptionWordsDialog = false },
            onWordUpdated = { wordCustomizationRefreshTrigger++ }
        )
    }

    // ================= INLINE ACCOUNTS & CATEGORIES SETTINGS OVERLAY (PENCIL SHORTCUT) =================
    // Preserves the entire unsaved entry draft while the user adds/renames/hides/sorts items!
    inlineSettingsTab?.let { targetTab ->
        Dialog(
            onDismissRequest = { inlineSettingsTab = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("inline_accounts_categories_settings_overlay"),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { inlineSettingsTab = null },
                            modifier = Modifier.testTag("inline_settings_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.entry_return_to_entry))
                        }
                        Text(
                            text = stringResource(R.string.setting_accounts_cats_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    com.example.ui.screens.settings.AccountsCategoriesScreen(
                        viewModel = viewModel,
                        initialTab = targetTab,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // ================= DISCARD UNSAVED GROUP ROWS WARNING =================
    if (showDiscardGroupConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardGroupConfirm = false },
            title = { Text(stringResource(R.string.entry_discard_title), fontWeight = FontWeight.Bold) },
            text = {
                Text(stringResource(R.string.entry_discard_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardGroupConfirm = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("group_discard_confirm_button")
                ) {
                    Text(stringResource(R.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDiscardGroupConfirm = false },
                    modifier = Modifier.testTag("group_discard_cancel_button")
                ) {
                    Text(stringResource(R.string.action_keep_editing))
                }
            }
        )
    }
}

@Composable
private fun localizedNoteTimeGroup(key: String): String = when (key) {
    "Today" -> stringResource(R.string.label_today)
    "Yesterday" -> stringResource(R.string.label_yesterday)
    "This Week" -> stringResource(R.string.label_this_week)
    "Earlier" -> stringResource(R.string.label_earlier)
    "Frequent" -> stringResource(R.string.label_frequent)
    else -> key
}
