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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.AccountEntity
import com.example.domain.CategoryRegistry
import com.example.domain.DescriptionWordService
import com.example.domain.PastEntryRecord
import com.example.domain.TransferCategory
import com.example.domain.TransferTariffMatcher
import com.example.domain.storage.ReceiptStorageManager
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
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
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Always keep phone keyboard minimized when filling a new entry on Account, Category, Amount segments
    LaunchedEffect(Unit) {
        keyboardController?.hide()
        focusManager.clearFocus()
    }

    val accounts by viewModel.accounts.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val customCategories by viewModel.customCategories.collectAsState()
    val tariffSchedules by viewModel.tariffSchedules.collectAsState()

    var selectedType by remember { mutableStateOf(initialType) } // "INCOME", "EXPENSE", "TRANSFER"
    var amountStr by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var transferFeeStr by remember { mutableStateOf("") }
    var showFeeDialog by remember { mutableStateOf(false) }
    var activeTransferAccountTarget by remember { mutableStateOf("FROM") } // "FROM" or "TO"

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
                val savedPath = withContext(Dispatchers.IO) {
                    ReceiptStorageManager.saveReceiptFromUri(context, uri)
                }
                if (savedPath != null) {
                    attachedReceiptPath = savedPath
                } else {
                    viewModel.showMessage("Could not save receipt image")
                }
            }
        }
    }

    // Visibility toggles
    var isSelectionAreaVisible by remember { mutableStateOf(true) }
    var showKeypad by remember { mutableStateOf(false) }

    // Date
    val calendar = remember { Calendar.getInstance() }
    var selectedDateMillis by remember { mutableLongStateOf(calendar.timeInMillis) }
    val displayDateFormat = remember { SimpleDateFormat("dd/MM/yyyy (EEE)", Locale.US) }

    // Account Selection - Default entry account to preferred or first account in DB
    var selectedAccountId by remember(accounts, initialAccountId) {
        val preferred = if (initialAccountId != null) {
            accounts.find { it.id == initialAccountId }
        } else null

        val physicalCash = preferred ?: accounts.find {
            it.name.contains("Physical Cash", ignoreCase = true) ||
            it.name.contains("Cash Wallet", ignoreCase = true)
        } ?: accounts.find { it.group.contains("Cash", ignoreCase = true) || it.type.contains("Cash", ignoreCase = true) }
        ?: accounts.firstOrNull()

        mutableStateOf<Long?>(physicalCash?.id ?: initialAccountId)
    }

    // For Transfer mode: To Account
    var toAccountId by remember(accounts, selectedAccountId) {
        val dest = accounts.find {
            it.id != selectedAccountId && (
                it.name.contains("M-Pesa", ignoreCase = true) ||
                it.name.contains("Airtel", ignoreCase = true) ||
                it.group.contains("Network", ignoreCase = true) ||
                it.group.contains("Savings", ignoreCase = true) ||
                it.group.contains("Banks", ignoreCase = true)
            )
        } ?: accounts.firstOrNull { it.id != selectedAccountId }
        mutableStateOf<Long?>(dest?.id)
    }

    // Category & Subcategory Selection
    var selectedCategory by remember { mutableStateOf("") }
    var selectedSubcategory by remember { mutableStateOf("") }

    // Quick Add category & subcategory dialog states
    var showQuickAddSubcategoryDialog by remember { mutableStateOf(false) }
    var newSubcategoryInput by remember { mutableStateOf("") }
    var showQuickAddCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryNameInput by remember { mutableStateOf("") }
    var newCategorySubsInput by remember { mutableStateOf("") }

    // Active bottom picker mode: ACCOUNTS, CATEGORIES, or NOTES
    var activePickerMode by remember { mutableStateOf(PickerMode.ACCOUNTS) }

    // Selected parent groups on the left side of the picker
    var selectedAccountGroup by remember { mutableStateOf("In hand") }
    var selectedCategoryGroup by remember { mutableStateOf("") }
    var selectedNoteTimeGroup by remember { mutableStateOf("Today") }

    // Map account groups
    val canonicalAccountGroups = remember {
        listOf("In hand", "Network 💰", "Banks", "Savings Acc.", "Investments")
    }

    // Group available accounts into canonical categories
    fun mapAccountToCanonicalGroup(acc: AccountEntity): String {
        val grp = acc.group.lowercase().trim()
        val name = acc.name.lowercase().trim()
        return when {
            grp.contains("mobile") || grp.contains("network") || name.contains("pesa") || name.contains("airtel") || name.contains("lipa") -> "Network 💰"
            grp.contains("cash") || grp.contains("wallet") || name.contains("cash") || name.contains("wallet") || grp.contains("hand") -> "In hand"
            grp.contains("saving") || name.contains("saving") || name.contains("vault") -> "Savings Acc."
            grp.contains("invest") || name.contains("invest") || name.contains("portfolio") || name.contains("stock") -> "Investments"
            else -> "Banks"
        }
    }

    // Map existing accounts from database into canonical categories
    val groupedAccountsMap = remember(accounts) {
        val map = mutableMapOf<String, MutableList<AccountEntity>>()
        canonicalAccountGroups.forEach { map[it] = mutableListOf() }
        accounts.forEach { acc ->
            val mapped = mapAccountToCanonicalGroup(acc)
            map.getOrPut(mapped) { mutableListOf() }.add(acc)
        }
        map
    }

    val selectedAccount = accounts.find { it.id == selectedAccountId }
        ?: accounts.firstOrNull()

    val destinationAccount = accounts.find { it.id == toAccountId }
        ?: accounts.firstOrNull { it.id != selectedAccount?.id }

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

    val currentCategoryGroups = remember(selectedType, customCategories) {
        val map = linkedMapOf<String, List<String>>()
        if (selectedType == "INCOME") {
            map.putAll(incomeCategoryGroups)
            customCategories.filter { it.type.equals("INCOME", ignoreCase = true) }.forEach { customCat ->
                val subs = customCat.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                val matchKey = map.keys.firstOrNull { it.equals(customCat.name, ignoreCase = true) }
                if (matchKey != null) {
                    map[matchKey] = (map[matchKey].orEmpty() + subs).distinct()
                } else {
                    map[customCat.name] = if (subs.isNotEmpty()) subs else listOf("General")
                }
            }
        } else if (selectedType == "TRANSFER") {
            map.putAll(transferCategoryGroups)
        } else {
            // Expenses: Load base groups from Settings / CategoryRegistry
            CategoryRegistry.expenseCategories.forEach { (cat, defaultSubs) ->
                map[cat] = defaultSubs
            }
            // Merge with any custom category additions or subcategory extensions from Settings
            customCategories.filter { it.type.equals("EXPENSE", ignoreCase = true) }.forEach { customCat ->
                val subs = customCat.subcategoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                val matchKey = map.keys.firstOrNull { it.equals(customCat.name, ignoreCase = true) }
                if (matchKey != null) {
                    map[matchKey] = (map[matchKey].orEmpty() + subs).distinct()
                } else {
                    map[customCat.name] = if (subs.isNotEmpty()) subs else listOf("General")
                }
            }
        }
        map
    }

    // Set initial category group
    LaunchedEffect(selectedType, currentCategoryGroups) {
        if (selectedCategoryGroup.isBlank() || !currentCategoryGroups.containsKey(selectedCategoryGroup)) {
            selectedCategoryGroup = currentCategoryGroups.keys.firstOrNull() ?: ""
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

    // Real-time suggestions while typing in note field
    val noteSuggestions = remember(notes, allKnownNotes) {
        val query = notes.trim()
        if (query.isNotEmpty()) {
            allKnownNotes.filter {
                it.contains(query, ignoreCase = true) && !it.equals(query, ignoreCase = true)
            }.take(5)
        } else {
            emptyList()
        }
    }

    // Past feed entries for smart description auto-completion and note formatting copy
    val pastFeedEntries = remember(transactions) {
        transactions.mapNotNull { tx ->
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
        }.distinctBy { "${it.title.lowercase()}__${it.notes.lowercase()}" }
    }

    // Real-time suggestions based on typed letters and past feed entries
    val descriptionSuggestions = remember(title, pastFeedEntries) {
        val query = title.trim()
        if (query.isNotEmpty()) {
            pastFeedEntries.filter {
                it.title.contains(query, ignoreCase = true) || it.notes.contains(query, ignoreCase = true)
            }.take(8)
        } else {
            emptyList()
        }
    }

    // Category-grouped words and phrases
    val activeCategoryWords = remember(selectedCategory, wordCustomizationRefreshTrigger, pastFeedEntries) {
        DescriptionWordService.getWordsForCategory(context, selectedCategory, pastFeedEntries)
    }

    val parsedAmount = parseFormattedAmount(amountStr)
    val canSubmit = parsedAmount > 0

    fun commitRecord(continueAdding: Boolean) {
        if (!canSubmit) return
        val fee = transferFeeStr.replace(",", "").toDoubleOrNull() ?: 0.0

        val effectiveTitle = title.ifBlank {
            when {
                notes.isNotBlank() -> notes
                selectedSubcategory.isNotBlank() -> selectedSubcategory
                selectedCategory.isNotBlank() -> selectedCategory
                selectedType == "TRANSFER" -> "Account Transfer"
                else -> "${selectedType.lowercase().replaceFirstChar { it.uppercase() }} Record"
            }
        }

        val effectiveAccount = selectedAccount?.id ?: accounts.firstOrNull()?.id
        val targetDestination = destinationAccount?.id ?: toAccountId

        if (selectedType == "TRANSFER") {
            if (effectiveAccount == null || targetDestination == null || effectiveAccount == targetDestination) {
                viewModel.showMessage("Please select two different accounts for the transfer.")
                return
            }
        }

        viewModel.recordComprehensiveTransaction(
            title = effectiveTitle,
            amount = parsedAmount,
            currency = baseCurrency,
            type = selectedType,
            category = selectedCategory.ifBlank {
                if (selectedType == "INCOME") "Primary Salary" else "Food & Beverages"
            },
            subcategory = selectedSubcategory,
            dateMillis = selectedDateMillis,
            notes = notes,
            fromAccountId = if (selectedType == "EXPENSE" || selectedType == "TRANSFER") effectiveAccount else null,
            toAccountId = if (selectedType == "INCOME") effectiveAccount else if (selectedType == "TRANSFER") targetDestination else null,
            transferRateOrFee = fee,
            receiptPath = attachedReceiptPath
        )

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
            attachedReceiptPath = null
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }

                    Text(
                        text = if (selectedType == "INCOME") "Income" else if (selectedType == "EXPENSE") "Expense" else "Transfer",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.size(48.dp))
                }

                // ================= CLASSIFICATION TABS =================
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Income", "Expense", "Transfer").forEach { typeName ->
                        val upper = typeName.uppercase()
                        val isSelected = selectedType == upper
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clickable {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                    selectedType = upper
                                    selectedCategory = ""
                                    selectedSubcategory = ""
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
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = typeName,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else Color(0xFF94A3B8)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // ================= INTERACTIVE SEGMENT STEPPER =================
                // Accounts -> Categories -> Amount -> Notes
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
                    val segmentsList = if (selectedType == "TRANSFER") {
                        listOf(
                            Triple("Accounts", 0, selectedAccount != null && destinationAccount != null),
                            Triple("Amount", 2, parsedAmount > 0),
                            Triple("Note", 3, notes.isNotBlank())
                        )
                    } else {
                        listOf(
                            Triple("Accounts", 0, selectedAccount != null),
                            Triple("Categories", 1, selectedCategory.isNotBlank() || selectedSubcategory.isNotBlank()),
                            Triple("Amount", 2, parsedAmount > 0),
                            Triple("Note", 3, notes.isNotBlank())
                        )
                    }

                    segmentsList.forEachIndexed { index, (label, stepId, isCompleted) ->
                        val isActive = currentStepIndex == stepId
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
                                            activePickerMode = PickerMode.NOTES
                                            isSelectionAreaVisible = true
                                            showKeypad = false
                                        }
                                    }
                                }
                                .testTag("segment_step_${label.lowercase()}"),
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
                                    maxLines = 1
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
                            text = "Date",
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.width(80.dp)
                        )
                        Text(
                            text = displayDateFormat.format(Date(selectedDateMillis)),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        // Interactive Repeat Sign: Monthly, No Months, Customizable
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
                                    contentDescription = "Recurrence / Repeat Options",
                                    tint = if (selectedRecurrenceType != null) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = when (selectedRecurrenceType) {
                                        "MONTHLY" -> "Monthly"
                                        "NO_MONTHS" -> "No Months"
                                        "CUSTOMIZABLE" -> "${customIntervalDays}d"
                                        else -> "Repeat / Plan"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedRecurrenceType != null) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selectedRecurrenceType != null) Color.White else Color(0xFF94A3B8)
                                )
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
                                text = "From",
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.width(80.dp)
                            )
                            Text(
                                text = selectedAccount?.name ?: "Select Source Account",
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
                                    contentDescription = "Swap accounts",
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
                                text = "To",
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.width(80.dp)
                            )
                            Text(
                                text = destinationAccount?.name ?: "Select Destination Account",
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
                                text = "Account",
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.width(80.dp)
                            )
                            Text(
                                text = selectedAccount?.name ?: "Select Account",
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
                                text = "Category",
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.width(80.dp)
                            )
                            val catDisplay = when {
                                selectedCategory.isNotBlank() && selectedSubcategory.isNotBlank() ->
                                    "$selectedCategory • $selectedSubcategory"
                                selectedCategory.isNotBlank() -> selectedCategory
                                selectedSubcategory.isNotBlank() -> selectedSubcategory
                                else -> "Select Category"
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
                            text = "Amount",
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.width(80.dp)
                        )
                        Text(
                            text = if (amountStr.isNotBlank()) amountStr else "0.00",
                            color = if (amountStr.isNotBlank()) Color.White else Color(0xFF94A3B8),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("entry_amount_input")
                        )
                        if (selectedType == "TRANSFER") {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (transferFeeStr.isNotBlank()) Color(0xFF3B82F6).copy(alpha = 0.25f) else Color(0xFF252C3B),
                                border = BorderStroke(1.dp, if (transferFeeStr.isNotBlank()) Color(0xFF3B82F6) else Color(0xFF3B4455)),
                                modifier = Modifier.clickable { showFeeDialog = true }
                            ) {
                                Text(
                                    text = if (transferFeeStr.isNotBlank()) "Fee: $transferFeeStr" else "Fees",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (transferFeeStr.isNotBlank()) Color(0xFF90CAF9) else Color(0xFFCBD5E1),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        color = if (showKeypad) Color(0xFF3B82F6) else Color(0xFF2D3748),
                        thickness = if (showKeypad) 1.8.dp else 0.8.dp
                    )

                    // 5. NOTE ROW (typing with suggestions + selection area pop up)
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
                                text = "Note",
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8),
                                modifier = Modifier.width(80.dp)
                            )
                            BasicTextField(
                                value = notes,
                                onValueChange = { newNote ->
                                    notes = newNote
                                },
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                cursorBrush = SolidColor(Color(0xFF3B82F6)),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("entry_note_input")
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            activePickerMode = PickerMode.NOTES
                                            showKeypad = false
                                        }
                                    },
                                decorationBox = { innerTextField ->
                                    if (notes.isEmpty()) {
                                        Text("Note", color = Color(0xFF94A3B8), fontSize = 14.sp)
                                    }
                                    innerTextField()
                                }
                            )
                            // Button to pop up Notes selection zone
                            IconButton(
                                onClick = {
                                    activePickerMode = PickerMode.NOTES
                                    isSelectionAreaVisible = true
                                    showKeypad = false
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = "Recent notes",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Real-time suggestions chips following the typed characters
                        AnimatedVisibility(visible = noteSuggestions.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 80.dp, bottom = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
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
                    }
                    HorizontalDivider(
                        color = if (isSelectionAreaVisible && activePickerMode == PickerMode.NOTES && !showKeypad) Color(0xFF3B82F6) else Color(0xFF2D3748),
                        thickness = if (isSelectionAreaVisible && activePickerMode == PickerMode.NOTES && !showKeypad) 1.8.dp else 0.8.dp
                    )

                    // 6. DESCRIPTION ROW + SAVED PHRASES + RECEIPT PHOTO ATTACHMENT
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Description",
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
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("entry_description_input"),
                                decorationBox = { innerTextField ->
                                    if (title.isEmpty()) {
                                        Text("Description", color = Color(0xFF94A3B8), fontSize = 14.sp)
                                    }
                                    innerTextField()
                                }
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF252C3B),
                                border = BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showCustomizeDescriptionWordsDialog = true }
                                    .testTag("entry_saved_phrases_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = "Saved Phrases",
                                        tint = Color(0xFF93C5FD),
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Saved Phrases",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF93C5FD)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { receiptPickerLauncher.launch("image/*") },
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("entry_attach_receipt_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PhotoCamera,
                                    contentDescription = "Attach Receipt",
                                    tint = if (attachedReceiptPath != null) Color(0xFF60A5FA) else Color(0xFF94A3B8),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Quick-insert Saved Phrases & Past Entry suggestions strip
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

                        // Attached receipt preview chip/thumbnail with Remove button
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
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Receipt thumbnail",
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
                                        text = "Receipt photo attached",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White
                                    )
                                    IconButton(
                                        onClick = { attachedReceiptPath = null },
                                        modifier = Modifier
                                            .size(22.dp)
                                            .testTag("entry_remove_receipt_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove Receipt",
                                            tint = Color(0xFFF87171),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = Color(0xFF2D3748), thickness = 0.8.dp)
                }

                Spacer(modifier = Modifier.height(12.dp))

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
                            .height(44.dp)
                            .testTag("entry_save_button")
                    ) {
                        Text(
                            text = "Save",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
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
                            .height(44.dp)
                            .testTag("entry_continue_button")
                    ) {
                        Text(
                            text = "Continue",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // ================= BOTTOM CONDITIONAL VIEW: KEYPAD vs SELECTION ZONE =================
                if (showKeypad) {
                    // Custom 4x4 keypad matching Image 2
                    FinancialKeypad(
                        currentAmount = amountStr,
                        onAmountChange = { newFormatted ->
                            amountStr = newFormatted
                        },
                        onDone = {
                            showKeypad = false
                            activePickerMode = PickerMode.NOTES
                            isSelectionAreaVisible = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else if (isSelectionAreaVisible) {
                    // ================= 2-COLUMN GROUPED PICKER (Accounts / Categories / Notes) =================
                    Column(
                        modifier = Modifier
                            .weight(1f)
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
                                PickerMode.ACCOUNTS -> "Accounts"
                                PickerMode.CATEGORIES -> if (selectedType == "EXPENSE") "Expenses" else if (selectedType == "INCOME") "Income" else "Categories"
                                PickerMode.NOTES -> "Notes"
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clickable {
                                        // Cycle through Accounts -> Categories -> Notes -> Accounts
                                        activePickerMode = when (activePickerMode) {
                                            PickerMode.ACCOUNTS -> PickerMode.CATEGORIES
                                            PickerMode.CATEGORIES -> PickerMode.NOTES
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
                                    contentDescription = "Switch selection grouping",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        onDismiss()
                                        onOpenSettings?.invoke(if (activePickerMode == PickerMode.ACCOUNTS) "accounts" else "categories")
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit in Settings",
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier.size(18.dp)
                                    )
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
                                        contentDescription = "Minimize selection area",
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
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
                                                    contentDescription = "New Category",
                                                    tint = Color(0xFF60A5FA),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "New Category",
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
                                                    text = groupName,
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
                                                        text = "No accounts in $selectedAccountGroup",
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
                                                            if (selectedType == "TRANSFER") {
                                                                if (activeTransferAccountTarget == "FROM") {
                                                                    selectedAccountId = acc.id
                                                                    activeTransferAccountTarget = "TO"
                                                                } else {
                                                                    toAccountId = acc.id
                                                                    showKeypad = true
                                                                    isSelectionAreaVisible = false
                                                                }
                                                            } else {
                                                                selectedAccountId = acc.id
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
                                                            contentDescription = "Selected",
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
                                        if (subcategories.isEmpty()) {
                                            item {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(20.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "No subcategories found",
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
                                                            contentDescription = "Selected",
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
                                                    contentDescription = "Add Subcategory",
                                                    tint = Color(0xFF4ADE80),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Add Subcategory",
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
                                                        text = "No notes recorded for $selectedNoteTimeGroup",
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
                                                            contentDescription = "Selected note",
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
                                    contentDescription = "Expand Selection Area",
                                    tint = Color(0xFF60A5FA),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Tap Account, Category or Note to Expand Selection Area",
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
                    "Add Subcategory to $targetCat",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                OutlinedTextField(
                    value = newSubcategoryInput,
                    onValueChange = { newSubcategoryInput = it },
                    label = { Text("Subcategory Name") },
                    placeholder = { Text("e.g. Snacks & Coffee") },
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
                    Text("Add Subcategory", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showQuickAddSubcategoryDialog = false
                    newSubcategoryInput = ""
                }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Text(
                    "Add New $selectedType Category",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newCategoryNameInput,
                        onValueChange = { newCategoryNameInput = it },
                        label = { Text("Category Name *") },
                        placeholder = { Text("e.g. Software Subscriptions") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("quick_add_cat_name_input")
                    )
                    OutlinedTextField(
                        value = newCategorySubsInput,
                        onValueChange = { newCategorySubsInput = it },
                        label = { Text("Subcategories (comma-separated)") },
                        placeholder = { Text("e.g. Cloud, VPN, Hosting") },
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
                    Text("Create Category", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showQuickAddCategoryDialog = false
                    newCategoryNameInput = ""
                    newCategorySubsInput = ""
                }) {
                    Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // ================= TRANSFER FEE DIALOG =================
    if (showFeeDialog) {
        var tempFeeStr by remember(transferFeeStr) { mutableStateOf(transferFeeStr) }
        var selectedFeeCategory by remember { mutableStateOf<TransferCategory?>(null) }

        val fromAccountForFee = accounts.find { it.id == selectedAccountId }
        val toAccountForFee = accounts.find { it.id == toAccountId }
        val transferAmountForFee = amountStr.replace(",", "").toDoubleOrNull() ?: 0.0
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
                        text = "Transfer Fee / Charges",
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
                        text = "Enter any bank, mobile money, or transaction fee charged on this transfer ($baseCurrency). Changes here apply to this transfer only and do not modify your tariff guide in Settings.",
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
                        label = { Text("Transfer Fee ($baseCurrency)") },
                        placeholder = { Text("0.00", color = Color(0xFF94A3B8)) },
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

                    if (transferAmountForFee > 0.0 && allSuggestions.isNotEmpty()) {
                        HorizontalDivider(color = Color(0xFF334155))
                        Text(
                            text = "Suggested Fees (Vodacom M-Pesa & CRDB)",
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
                                label = { Text("Recommended", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                                    "Free"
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
                            text = "Tip: Enter a transfer amount first to see suggested Vodacom M-Pesa & CRDB Bank fees automatically.",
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
                        transferFeeStr = if (feeVal > 0.0) formatAmountWithCommas(cleaned) else ""
                        showFeeDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2563EB),
                        contentColor = PureWhite
                    ),
                    modifier = Modifier.testTag("confirm_transfer_fee_button")
                ) {
                    Text("Save Fee", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        transferFeeStr = ""
                        showFeeDialog = false
                    }
                ) {
                    Text("Clear Fee", color = ExpenseRedDarkSurface)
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
                        text = "Repeat & Next Expense Plan",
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
                        text = "Setting recurrence will automatically add this planned expense to your Planner Next Expenses portal:",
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
                                Text("Repeats Monthly", fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 14.sp)
                                Text("Repeats each month on the same day", fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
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
                                Text("No Months", fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 14.sp)
                                Text("One-off planned upcoming expense (does not repeat monthly)", fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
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
                                    Text("Customizable", fontWeight = FontWeight.Bold, color = PureWhite, fontSize = 14.sp)
                                    Text("Custom cycle (e.g. every X days)", fontSize = 11.5.sp, color = Color(0xFFCBD5E1))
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
                                    label = { Text("Interval in days") },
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
                    Text("Done", color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        selectedRecurrenceType = null
                        showRecurrenceDialog = false
                    }
                ) {
                    Text("Clear / No Repeat", color = ExpenseRedDarkSurface)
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
}
