package com.example.ui.screens

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AppLanguage
import com.example.domain.AppMode
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.domain.LocalAppMode
import com.example.domain.RecordsViewHelper
import com.example.domain.storage.ReceiptStorageManager
import com.example.ui.FinanceViewModel
import com.example.ui.components.AutoEntryCorrectionDialog
import com.example.ui.components.ComprehensiveEntryDialog
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class TimePeriodFilter(val title: String) {
    ALL_TIME("All Times"),
    TODAY("Today"),
    DAILY("Daily"),
    MONTHLY("Monthly"),
    CALENDAR("Calendar"),
    CUSTOM("Customized");

    companion object {
        fun fromConfigKey(raw: String): TimePeriodFilter = when (raw.trim().uppercase(Locale.ROOT)) {
            "ALL_TIME" -> ALL_TIME
            "TODAY" -> TODAY
            "DAILY" -> DAILY
            "MONTHLY" -> MONTHLY
            "CALENDAR" -> CALENDAR
            else -> DAILY
        }
    }
}

@Composable
private fun TimePeriodFilter.localizedTitle(): String = when (this) {
    TimePeriodFilter.ALL_TIME -> stringResource(R.string.action_view_all)
    TimePeriodFilter.TODAY -> stringResource(R.string.label_today)
    TimePeriodFilter.DAILY -> stringResource(R.string.label_daily)
    TimePeriodFilter.MONTHLY -> stringResource(R.string.label_monthly)
    TimePeriodFilter.CALENDAR -> stringResource(R.string.label_calendar)
    TimePeriodFilter.CUSTOM -> stringResource(R.string.label_customized)
}

@Composable
private fun localizedTxTitle(
    tx: TransactionEntity,
    accountMap: Map<Long, AccountEntity>
): String {
    if (tx.type.equals("TRANSFER", ignoreCase = true) &&
        (tx.title.startsWith("Transfer:", ignoreCase = true) || tx.title.startsWith("Hamisha", ignoreCase = true))
    ) {
        val fromAcc = tx.fromAccountId?.let { accountMap[it] }
        val toAcc = tx.toAccountId?.let { accountMap[it] }
        if (fromAcc != null && toAcc != null) {
            return stringResource(R.string.label_transfer_title, fromAcc.name, toAcc.name)
        }
    }
    return tx.title
}

@Composable
private fun localizedTxTypeLabel(type: String): String = when {
    type.equals("INCOME", ignoreCase = true) -> stringResource(R.string.type_income)
    type.equals("TRANSFER", ignoreCase = true) ||
        type in listOf("INVESTMENT", "SAVINGS_TRANSFER", "GOAL_CONTRIBUTION") -> stringResource(R.string.type_transfer)
    else -> stringResource(R.string.type_expense)
}

private enum class TransactionsSubpage(val depth: Int) {
    MAIN(0),
    VISUAL_BREAKDOWN(1),
    ACCOUNT_DETAIL(1),
    CATEGORY_ANALYTICS(2),
    ACCOUNT_STATS(2)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TransactionsScreen(
    viewModel: FinanceViewModel,
    onOpenHelp: () -> Unit,
    isActive: Boolean = true,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    initialTab: Int = 0,
    highlightTxId: Long = 0L,
    onNavigateToJournal: () -> Unit = {},
    onNavigateToAdvisory: () -> Unit = {}
) {
    val context = LocalContext.current
    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val transactions by viewModel.transactions.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val appearanceLayoutConfig by viewModel.appearanceLayoutConfig.collectAsState()
    val starterSampleState by viewModel.starterSampleState.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)

    // Snackbar state & coroutine scope for Swipe-to-Delete Undo & IO offloading
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    // Four Primary Top Tabs: 0 -> All Types, 1 -> Income, 2 -> Expenses, 3 -> Accounts
    // Default selection is All Types -> Weekly (Requirement 2 & 23)
    var selectedTopTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val tabHistory = remember { mutableStateListOf<Int>() }

    LaunchedEffect(initialTab) {
        val target = initialTab.coerceIn(0, 3)
        if (selectedTopTab != target) {
            selectedTopTab = target
        }
    }

    val widgetConfig by viewModel.widgetConfig.collectAsState()
    val dataEntryConfig by viewModel.dataEntryConfig.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Default Records view comes from Settings → Data Entry Settings (defaults to TODAY)
    var selectedPeriod by remember {
        mutableStateOf(TimePeriodFilter.fromConfigKey(dataEntryConfig.defaultRecordsView))
    }
    var selectedAccountIdForFilter by remember { mutableStateOf<Long?>(null) }

    // Live "Today" anchor: refreshes automatically at midnight AND whenever the app resumes
    var todayAnchorMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val todayDayKey = remember(todayAnchorMillis) { RecordsViewHelper.dayKeyOf(todayAnchorMillis) }

    LaunchedEffect(todayDayKey) {
        val waitMs = RecordsViewHelper.millisUntilNextMidnight(System.currentTimeMillis())
        delay(waitMs)
        todayAnchorMillis = System.currentTimeMillis()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = System.currentTimeMillis()
                if (RecordsViewHelper.dayKeyOf(now) != RecordsViewHelper.dayKeyOf(todayAnchorMillis)) {
                    todayAnchorMillis = now
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Anchor Calendars for Timeline Modes (Daily opens on the current month)
    var currentDailyMonthCal by remember {
        mutableStateOf(Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) })
    }
    var collapsedDailyDates by remember { mutableStateOf(setOf<Triple<Int, Int, Int>>()) }
    var currentMonthlyYear by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.YEAR)) }
    var currentCalendarMonthCal by remember { mutableStateOf(Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }) }
    var selectedCalendarDay by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.DAY_OF_MONTH)) }

    // Year Crossing Indicator Toast state
    var activeYear by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.YEAR)) }
    var yearToastValue by remember { mutableIntStateOf(activeYear) }
    var showYearToast by remember { mutableStateOf(false) }

    fun checkYearCrossing(newYear: Int) {
        if (newYear != activeYear) {
            yearToastValue = newYear
            showYearToast = true
            activeYear = newYear
        }
    }

    LaunchedEffect(showYearToast) {
        if (showYearToast) {
            delay(1000L)
            showYearToast = false
        }
    }

    // Date Navigation Row state: hidden by default, shown only when selecting Today/Daily/Monthly/Calendar
    // or when scrolling to the end of the Daily month list so the user can switch months.
    var isDateNavVisible by remember { mutableStateOf(false) }
    var dateNavInteractionNonce by remember { mutableIntStateOf(0) }
    var isDatePickerOpen by remember { mutableStateOf(false) }
    val transactionsListState = rememberLazyListState()

    val isAtEndOfDailyList by remember(selectedPeriod) {
        derivedStateOf {
            if (selectedPeriod != TimePeriodFilter.DAILY) return@derivedStateOf false
            val info = transactionsListState.layoutInfo
            val total = info.totalItemsCount
            if (total == 0) return@derivedStateOf false
            val lastVisible = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf false
            val userScrolledDown = transactionsListState.canScrollBackward ||
                (info.visibleItemsInfo.firstOrNull()?.index ?: 0) > 0
            userScrolledDown && lastVisible.index >= total - 1 && !transactionsListState.canScrollForward
        }
    }

    LaunchedEffect(isAtEndOfDailyList) {
        if (isAtEndOfDailyList) {
            isDateNavVisible = true
            dateNavInteractionNonce++
        }
    }

    LaunchedEffect(isDateNavVisible, dateNavInteractionNonce, isDatePickerOpen, selectedPeriod, isAtEndOfDailyList) {
        if (isDateNavVisible && !isDatePickerOpen &&
            selectedPeriod != TimePeriodFilter.CUSTOM &&
            !isAtEndOfDailyList
        ) {
            delay(4500L)
            isDateNavVisible = false
        }
    }

    LaunchedEffect(transactionsListState.isScrollInProgress, isDatePickerOpen, selectedPeriod, isAtEndOfDailyList) {
        if (isDateNavVisible && !isDatePickerOpen &&
            selectedPeriod != TimePeriodFilter.CUSTOM &&
            !isAtEndOfDailyList &&
            transactionsListState.isScrollInProgress
        ) {
            isDateNavVisible = false
        }
    }

    fun navigatePrev() {
        if (isDateNavVisible) dateNavInteractionNonce++
        when (selectedPeriod) {
            TimePeriodFilter.DAILY -> {
                val newCal = (currentDailyMonthCal.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
                currentDailyMonthCal = newCal
                collapsedDailyDates = emptySet()
                coroutineScope.launch { transactionsListState.scrollToItem(0) }
                checkYearCrossing(newCal.get(Calendar.YEAR))
            }
            TimePeriodFilter.MONTHLY -> {
                val newYear = currentMonthlyYear - 1
                currentMonthlyYear = newYear
                checkYearCrossing(newYear)
            }
            TimePeriodFilter.CALENDAR -> {
                val newCal = (currentCalendarMonthCal.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
                currentCalendarMonthCal = newCal
                selectedCalendarDay = selectedCalendarDay.coerceAtMost(newCal.getActualMaximum(Calendar.DAY_OF_MONTH))
                checkYearCrossing(newCal.get(Calendar.YEAR))
            }
            else -> {}
        }
    }

    fun navigateNext() {
        if (isDateNavVisible) dateNavInteractionNonce++
        when (selectedPeriod) {
            TimePeriodFilter.DAILY -> {
                val newCal = (currentDailyMonthCal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                currentDailyMonthCal = newCal
                collapsedDailyDates = emptySet()
                coroutineScope.launch { transactionsListState.scrollToItem(0) }
                checkYearCrossing(newCal.get(Calendar.YEAR))
            }
            TimePeriodFilter.MONTHLY -> {
                val newYear = currentMonthlyYear + 1
                currentMonthlyYear = newYear
                checkYearCrossing(newYear)
            }
            TimePeriodFilter.CALENDAR -> {
                val newCal = (currentCalendarMonthCal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                currentCalendarMonthCal = newCal
                selectedCalendarDay = selectedCalendarDay.coerceAtMost(newCal.getActualMaximum(Calendar.DAY_OF_MONTH))
                checkYearCrossing(newCal.get(Calendar.YEAR))
            }
            else -> {}
        }
    }

    // Quick Entry Dialog from Daily date tap / Today empty state / Calendar date tap
    var showQuickEntryDialog by remember { mutableStateOf(false) }
    var quickEntryPresetDateMillis by remember { mutableStateOf<Long?>(null) }

    // Subpage Navigation States (Full pages requested in PDF)
    var showVisualBreakdownPage by remember { mutableStateOf(false) }
    var selectedCategoryForAnalytics by remember { mutableStateOf<String?>(null) }
    var selectedAccountForDetail by remember { mutableStateOf<AccountEntity?>(null) }
    var showAccountStatsPage by remember { mutableStateOf(false) }
    var accountForStats by remember { mutableStateOf<AccountEntity?>(null) }

    // Search activation state (only appears once touched)
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var preSearchPeriod by remember { mutableStateOf<TimePeriodFilter?>(null) }
    var preSearchCustomStart by remember { mutableStateOf<Long?>(null) }
    var preSearchCustomEnd by remember { mutableStateOf<Long?>(null) }
    var preSearchDateNavVisible by remember { mutableStateOf<Boolean?>(null) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    var showCustomDateDialog by remember { mutableStateOf(false) }
    var customStartDateMillis by remember { mutableStateOf(System.currentTimeMillis() - 30L * 86400000L) }
    var customEndDateMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    fun enterSearchMode() {
        if (!isSearchActive) {
            preSearchPeriod = selectedPeriod
            preSearchCustomStart = customStartDateMillis
            preSearchCustomEnd = customEndDateMillis
            preSearchDateNavVisible = isDateNavVisible
            selectedPeriod = TimePeriodFilter.ALL_TIME
            isDateNavVisible = false
            isSearchActive = true
        }
    }

    fun exitSearchMode() {
        isSearchActive = false
        searchQuery = ""
        preSearchPeriod?.let { selectedPeriod = it }
        preSearchCustomStart?.let { customStartDateMillis = it }
        preSearchCustomEnd?.let { customEndDateMillis = it }
        preSearchDateNavVisible?.let { isDateNavVisible = it }
        preSearchPeriod = null
        preSearchCustomStart = null
        preSearchCustomEnd = null
        preSearchDateNavVisible = null
    }

    // Category filter when tapped from pie chart
    var selectedDrilldownCategory by remember { mutableStateOf<String?>(null) }
    var filterOnlyAuto by remember { mutableStateOf(false) }

    // Selected transaction for opening detail view
    var selectedTransactionForDetail by remember { mutableStateOf<TransactionEntity?>(null) }
    var lastHandledHighlightTxId by remember { mutableLongStateOf(0L) }

    // Deep-link / notification highlight support: jump to transaction date & open detail dialog
    LaunchedEffect(highlightTxId, transactions) {
        if (highlightTxId > 0L && highlightTxId != lastHandledHighlightTxId) {
            val targetTx = transactions.find { it.id == highlightTxId }
            if (targetTx != null) {
                lastHandledHighlightTxId = highlightTxId
                if (selectedTopTab == 3) selectedTopTab = 0
                val txCal = Calendar.getInstance().apply { timeInMillis = targetTx.dateMillis }
                currentDailyMonthCal = Calendar.getInstance().apply {
                    set(Calendar.YEAR, txCal.get(Calendar.YEAR))
                    set(Calendar.MONTH, txCal.get(Calendar.MONTH))
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                if (RecordsViewHelper.dayKeyOf(targetTx.dateMillis) != todayDayKey) {
                    selectedPeriod = TimePeriodFilter.DAILY
                }
                selectedTransactionForDetail = targetTx
            }
        }
    }

    BackHandler(enabled = isActive) {
        when {
            selectedTransactionForDetail != null -> selectedTransactionForDetail = null
            selectedCategoryForAnalytics != null -> selectedCategoryForAnalytics = null
            showVisualBreakdownPage -> showVisualBreakdownPage = false
            showAccountStatsPage -> {
                showAccountStatsPage = false
                accountForStats = null
            }
            selectedAccountForDetail != null -> selectedAccountForDetail = null
            selectedDrilldownCategory != null -> selectedDrilldownCategory = null
            searchQuery.isNotBlank() -> searchQuery = ""
            isSearchActive -> exitSearchMode()
            isDateNavVisible -> isDateNavVisible = false
            tabHistory.isNotEmpty() -> selectedTopTab = tabHistory.removeAt(tabHistory.size - 1)
            else -> onBack()
        }
    }

    // Dialogs
    var showManualAddDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importParseResult by remember { mutableStateOf<com.example.domain.ExcelDataService.ImportParseResult?>(null) }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val name = context.contentResolver.query(uri, null, null, null, null)?.use {
                        if (it.moveToFirst()) {
                            val nameIdx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (nameIdx >= 0) it.getString(nameIdx) else "expenses.xlsx"
                        } else "expenses.xlsx"
                    } ?: "expenses.xlsx"

                    val result = context.contentResolver.openInputStream(uri)?.use { stream ->
                        com.example.domain.ExcelDataService.parseImportFile(
                            inputStream = stream,
                            fileName = name,
                            defaultCurrency = baseCurrency,
                            existingAccounts = accounts
                        )
                    }
                    withContext(Dispatchers.Main) {
                        if (result != null) {
                            showImportDialog = false
                            importParseResult = result
                        } else {
                            Toast.makeText(
                                context,
                                LanguageService.getLocalizedString(context, R.string.records_import_unable),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            LanguageService.getLocalizedString(context, R.string.records_import_error, e.localizedMessage ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }
    var showExportDialog by remember { mutableStateOf(false) }
    var transactionToDelete by remember { mutableStateOf<TransactionEntity?>(null) }
    var transactionToEdit by remember { mutableStateOf<TransactionEntity?>(null) }
    var showClearAllConfirmation by remember { mutableStateOf(false) }
    var showHeaderOptionsMenu by remember { mutableStateOf(false) }

    val dateLocale = remember(currentLanguage) {
        if (currentLanguage == AppLanguage.SWAHILI) Locale.forLanguageTag("sw-TZ") else Locale.US
    }
    val dayNumberFormat = remember { SimpleDateFormat("d", Locale.US) }
    val dayOfWeekFormat = remember(dateLocale) { SimpleDateFormat("EEE", dateLocale) }
    val monthYearShortFormat = remember { SimpleDateFormat("MM.yyyy", Locale.US) }
    val customRangeShortFormat = remember(dateLocale) { SimpleDateFormat("dd MMM", dateLocale) }

    fun handleSwipeDelete(tx: TransactionEntity) {
        viewModel.deleteTransaction(tx)
        val displayTitleForToast = if (
            tx.type.equals("TRANSFER", ignoreCase = true) &&
            (tx.title.startsWith("Transfer:", ignoreCase = true) || tx.title.startsWith("Hamisha", ignoreCase = true))
        ) {
            val fromA = tx.fromAccountId?.let { accountMap[it] }
            val toA = tx.toAccountId?.let { accountMap[it] }
            if (fromA != null && toA != null) {
                LanguageService.getLocalizedString(context, R.string.label_transfer_title, fromA.name, toA.name)
            } else tx.title
        } else tx.title
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = LanguageService.getLocalizedString(context, R.string.records_deleted_toast, displayTitleForToast),
                actionLabel = LanguageService.getLocalizedString(context, R.string.action_undo),
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.restoreDeletedTransaction(tx)
            }
        }
    }

    // Cached subpage arguments so AnimatedContent exit transitions never observe null
    var cachedAccountForDetail by remember { mutableStateOf<AccountEntity?>(null) }
    LaunchedEffect(selectedAccountForDetail) {
        if (selectedAccountForDetail != null) cachedAccountForDetail = selectedAccountForDetail
    }
    var cachedCategoryForAnalytics by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedCategoryForAnalytics) {
        if (selectedCategoryForAnalytics != null) cachedCategoryForAnalytics = selectedCategoryForAnalytics
    }

    val activeSubpage = when {
        showAccountStatsPage -> TransactionsSubpage.ACCOUNT_STATS
        selectedAccountForDetail != null -> TransactionsSubpage.ACCOUNT_DETAIL
        selectedCategoryForAnalytics != null -> TransactionsSubpage.CATEGORY_ANALYTICS
        showVisualBreakdownPage -> TransactionsSubpage.VISUAL_BREAKDOWN
        else -> TransactionsSubpage.MAIN
    }

    // Date display titles for navigation (localized month/day names)
    val todayWord = stringResource(R.string.label_today)
    val todayTitle = remember(todayAnchorMillis, currentLanguage, todayWord) {
        "$todayWord · ${LanguageService.formatLocalizedDate(todayAnchorMillis, "EEE, dd MMM yyyy", currentLanguage)}"
    }
    val dailyMonthTitle = remember(currentDailyMonthCal, currentLanguage) {
        LanguageService.formatLocalizedDate(currentDailyMonthCal.timeInMillis, "MMMM yyyy", currentLanguage)
    }
    val calendarMonthTitle = remember(currentCalendarMonthCal, currentLanguage) {
        LanguageService.formatLocalizedDate(currentCalendarMonthCal.timeInMillis, "MMMM yyyy", currentLanguage)
    }

    // Time filter logic based on timeline state (memoized + single Calendar reuse)
    val filteredByTime = remember(
        transactions,
        selectedPeriod,
        todayDayKey,
        currentDailyMonthCal,
        currentMonthlyYear,
        currentCalendarMonthCal,
        customStartDateMillis,
        customEndDateMillis
    ) {
        val itemCal = Calendar.getInstance()
        val targetDailyYear = currentDailyMonthCal.get(Calendar.YEAR)
        val targetDailyMonth = currentDailyMonthCal.get(Calendar.MONTH)
        val targetCalYear = currentCalendarMonthCal.get(Calendar.YEAR)
        val targetCalMonth = currentCalendarMonthCal.get(Calendar.MONTH)

        when (selectedPeriod) {
            TimePeriodFilter.ALL_TIME -> transactions
            TimePeriodFilter.TODAY -> RecordsViewHelper.filterForToday(transactions, todayAnchorMillis)
            TimePeriodFilter.DAILY -> RecordsViewHelper.filterForMonth(transactions, targetDailyYear, targetDailyMonth)
            TimePeriodFilter.MONTHLY -> transactions.filter { item ->
                itemCal.timeInMillis = item.dateMillis
                itemCal.get(Calendar.YEAR) == currentMonthlyYear
            }
            TimePeriodFilter.CALENDAR -> transactions.filter { item ->
                itemCal.timeInMillis = item.dateMillis
                itemCal.get(Calendar.YEAR) == targetCalYear && itemCal.get(Calendar.MONTH) == targetCalMonth
            }
            TimePeriodFilter.CUSTOM -> transactions.filter { item ->
                item.dateMillis in customStartDateMillis..customEndDateMillis
            }
        }
    }

    // Tab filter logic: 0 -> All Types, 1 -> Income, 2 -> Expenses, 3 -> Accounts (memoized)
    val filteredByTab = remember(filteredByTime, selectedTopTab, selectedAccountIdForFilter) {
        filteredByTime.filter { item ->
            when (selectedTopTab) {
                0 -> true
                1 -> item.type.equals("INCOME", ignoreCase = true)
                2 -> item.type.equals("EXPENSE", ignoreCase = true) || (!item.type.equals("INCOME", ignoreCase = true) && !item.type.equals("TRANSFER", ignoreCase = true))
                3 -> {
                    if (selectedAccountIdForFilter != null) {
                        item.fromAccountId == selectedAccountIdForFilter || item.toAccountId == selectedAccountIdForFilter
                    } else {
                        true
                    }
                }
                else -> true
            }
        }
    }

    // Further filtered by search query, category drilldown, and Auto Feed toggle (memoized)
    val displayTransactions = remember(filteredByTab, filterOnlyAuto, selectedDrilldownCategory, searchQuery) {
        filteredByTab.filter { item ->
            val matchesAuto = !filterOnlyAuto || item.isAutoParsed
            val matchesCategory = selectedDrilldownCategory == null || item.category.equals(selectedDrilldownCategory, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() ||
                    item.title.contains(searchQuery, ignoreCase = true) ||
                    item.category.contains(searchQuery, ignoreCase = true) ||
                    item.subcategory.contains(searchQuery, ignoreCase = true) ||
                    item.notes.contains(searchQuery, ignoreCase = true)
            matchesAuto && matchesCategory && matchesSearch
        }
    }

    // Summary calculations (transfers listed, excluded from Income & Expenses)
    val periodTotals = remember(displayTransactions, baseCurrency) {
        RecordsViewHelper.computeTotals(displayTransactions, baseCurrency)
    }
    val totalIncome = periodTotals.income
    val totalExpenses = periodTotals.expense
    val netTotal = periodTotals.net

    // Today's sorted entries (newest first)
    val todaySortedEntries = remember(displayTransactions) {
        displayTransactions.sortedByDescending { it.dateMillis }
    }

    // Weekly-grouped daily buckets for the Daily (whole-month) view
    val dailyWeekSections = remember(displayTransactions, baseCurrency, selectedPeriod) {
        if (selectedPeriod == TimePeriodFilter.DAILY ||
            selectedPeriod == TimePeriodFilter.CUSTOM ||
            selectedPeriod == TimePeriodFilter.ALL_TIME
        ) {
            RecordsViewHelper.buildDailyMonthSections(displayTransactions, baseCurrency)
        } else {
            emptyList()
        }
    }

    val isAccountsTab = selectedTopTab == 3

    LaunchedEffect(isAccountsTab) {
        viewModel.setAccountsTabActive(isAccountsTab)
        if (isAccountsTab) {
            isDateNavVisible = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.setAccountsTabActive(false)
        }
    }

    AnimatedContent(
        targetState = activeSubpage,
        transitionSpec = {
            if (!animationsEnabled) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else if (targetState.depth >= initialState.depth) {
                (slideInHorizontally(tween(260)) { fullWidth -> fullWidth / 3 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(220)) { fullWidth -> -fullWidth / 5 } + fadeOut(tween(180)))
            } else {
                (slideInHorizontally(tween(260)) { fullWidth -> -fullWidth / 4 } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(220)) { fullWidth -> fullWidth / 3 } + fadeOut(tween(180)))
            }
        },
        modifier = modifier.fillMaxSize(),
        label = "transactions_subpage_transition"
    ) { subpage ->
        when (subpage) {
            TransactionsSubpage.ACCOUNT_STATS -> {
                AccountStatsScreen(
                    account = accountForStats,
                    viewModel = viewModel,
                    onBack = {
                        showAccountStatsPage = false
                        accountForStats = null
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            TransactionsSubpage.ACCOUNT_DETAIL -> {
                val accDetail = selectedAccountForDetail ?: cachedAccountForDetail
                if (accDetail != null) {
                    AccountDetailScreen(
                        account = accDetail,
                        viewModel = viewModel,
                        onBack = { selectedAccountForDetail = null },
                        onOpenStats = { acc ->
                            accountForStats = acc
                            showAccountStatsPage = true
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            TransactionsSubpage.CATEGORY_ANALYTICS -> {
                val catName = selectedCategoryForAnalytics ?: cachedCategoryForAnalytics
                if (catName != null) {
                    CategoryAnalyticsScreen(
                        categoryName = catName,
                        viewModel = viewModel,
                        onBack = { selectedCategoryForAnalytics = null },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            TransactionsSubpage.VISUAL_BREAKDOWN -> {
                val initialType = when (selectedTopTab) {
                    1 -> BreakdownViewType.INCOME
                    2 -> BreakdownViewType.EXPENSES
                    else -> BreakdownViewType.EXPENSES
                }
                VisualBreakdownScreen(
                    viewModel = viewModel,
                    onBack = { showVisualBreakdownPage = false },
                    onSelectCategory = { cat ->
                        selectedCategoryForAnalytics = cat
                    },
                    customTransactions = displayTransactions,
                    initialViewType = initialType,
                    modifier = Modifier.fillMaxSize()
                )
            }
            TransactionsSubpage.MAIN -> {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isAccountsTab) DarkNavyBackground else MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // ================= FIXED HEADER AREA (COMPACT & STREAMLINED) =================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isAccountsTab) DarkNavyBackground else MaterialTheme.colorScheme.background)
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 1. Financial Records Title & Action Icons Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                        Text(
                            text = stringResource(R.string.records_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isAccountsTab) Color.White else MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isAccountsTab) {
                                stringResource(R.string.records_accounts_subtitle, accounts.size)
                            } else {
                                stringResource(
                                    R.string.records_entries_subtitle,
                                    pluralStringResource(R.plurals.count_entries, displayTransactions.size, displayTransactions.size),
                                    selectedPeriod.localizedTitle()
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isAccountsTab) SlateGrey400 else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Show Planner & AI Advisory shortcuts when hidden from bottom bar (matching HomeScreen)
                        if (!appearanceLayoutConfig.showPlannerTab) {
                            IconButton(
                                onClick = onNavigateToJournal,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("transactions_top_nav_journal")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.EventNote,
                                    contentDescription = stringResource(R.string.nav_planner),
                                    tint = if (isAccountsTab) SlateGrey300 else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!appearanceLayoutConfig.showAdvisoryTab) {
                            IconButton(
                                onClick = onNavigateToAdvisory,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("transactions_top_nav_advisory")
                            ) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = stringResource(R.string.nav_advisory),
                                    tint = if (isAccountsTab) SlateGrey300 else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                if (isSearchActive) {
                                    exitSearchMode()
                                } else {
                                    enterSearchMode()
                                }
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("search_icon_button")
                        ) {
                            Icon(
                                imageVector = if (isSearchActive) Icons.Default.SearchOff else Icons.Default.Search,
                                contentDescription = stringResource(R.string.action_search),
                                tint = if (isAccountsTab) PureWhite else if (isSearchActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                            )
                        }

                        IconButton(
                            onClick = { showImportDialog = true },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("import_csv_button")
                        ) {
                            Icon(
                                Icons.Default.UploadFile,
                                contentDescription = stringResource(R.string.records_import_csv),
                                tint = if (isAccountsTab) MintAccent else MaterialTheme.colorScheme.secondary
                            )
                        }

                        if (LocalAppMode.current == AppMode.LEARNER) {
                            IconButton(
                                onClick = onOpenHelp,
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("top_help_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.HelpOutline,
                                    contentDescription = stringResource(R.string.cd_help_guide),
                                    tint = if (isAccountsTab) MintAccent else MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { showHeaderOptionsMenu = true },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("transactions_header_menu")
                            ) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.action_options),
                                    tint = if (isAccountsTab) PureWhite else MaterialTheme.colorScheme.onBackground
                                )
                            }

                            DropdownMenu(
                                expanded = showHeaderOptionsMenu,
                                onDismissRequest = { showHeaderOptionsMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.records_export_menu)) },
                                    leadingIcon = { Icon(Icons.Default.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = {
                                        showHeaderOptionsMenu = false
                                        showExportDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.records_custom_date_horizon)) },
                                    leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                    onClick = {
                                        showHeaderOptionsMenu = false
                                        showCustomDateDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.records_clear_all_menu), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showHeaderOptionsMenu = false
                                        showClearAllConfirmation = true
                                    }
                                )
                            }
                        }
                    }
                }

                // 2. Search Text Field (if active - explicit dark colors on Accounts tab)
                AnimatedVisibility(
                    visible = isSearchActive,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val searchColors = if (isAccountsTab) {
                        OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            focusedContainerColor = DarkNavyInputBg,
                            unfocusedContainerColor = DarkNavyInputBg,
                            focusedBorderColor = MintAccent,
                            unfocusedBorderColor = DarkNavyBorder,
                            focusedPlaceholderColor = SlateGrey400,
                            unfocusedPlaceholderColor = SlateGrey400,
                            focusedLeadingIconColor = MintAccent,
                            unfocusedLeadingIconColor = SlateGrey400,
                            focusedTrailingIconColor = SlateGrey300,
                            unfocusedTrailingIconColor = SlateGrey400,
                            cursorColor = MintAccent
                        )
                    } else {
                        OutlinedTextFieldDefaults.colors()
                    }
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.records_search_placeholder)) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = if (isAccountsTab) MintAccent else MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            Row {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.action_clear))
                                    }
                                }
                                IconButton(onClick = {
                                    exitSearchMode()
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.records_close_search))
                                }
                            }
                        },
                        colors = searchColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .testTag("active_search_text_field"),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )
                }

                // 3. TabRow (All Types, Income, Expenses, Accounts)
                val unselectedTabColor = if (isAccountsTab) SlateGrey300 else MaterialTheme.colorScheme.onSurfaceVariant
                TabRow(
                    selectedTabIndex = selectedTopTab,
                    containerColor = if (isAccountsTab) DarkNavySurface else MaterialTheme.colorScheme.surface,
                    contentColor = if (isAccountsTab) MintAccent else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .testTag("record_type_tabs")
                ) {
                    Tab(
                        selected = selectedTopTab == 0,
                        onClick = {
                            if (selectedTopTab != 0) {
                                tabHistory.add(selectedTopTab)
                                selectedTopTab = 0
                            }
                            selectedDrilldownCategory = null
                        },
                        modifier = Modifier.height(44.dp),
                        text = {
                            Text(
                                stringResource(R.string.type_all),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                                color = if (selectedTopTab == 0) (if (isAccountsTab) MintAccent else MaterialTheme.colorScheme.primary) else unselectedTabColor
                            )
                        }
                    )
                    Tab(
                        selected = selectedTopTab == 1,
                        onClick = {
                            if (selectedTopTab != 1) {
                                tabHistory.add(selectedTopTab)
                                selectedTopTab = 1
                            }
                            selectedDrilldownCategory = null
                        },
                        modifier = Modifier.height(44.dp),
                        text = {
                            Text(
                                stringResource(R.string.type_income),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                                color = if (selectedTopTab == 1) financeColors.income else unselectedTabColor
                            )
                        }
                    )
                    Tab(
                        selected = selectedTopTab == 2,
                        onClick = {
                            if (selectedTopTab != 2) {
                                tabHistory.add(selectedTopTab)
                                selectedTopTab = 2
                            }
                            selectedDrilldownCategory = null
                        },
                        modifier = Modifier.height(44.dp),
                        text = {
                            Text(
                                stringResource(R.string.type_expenses),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                                color = if (selectedTopTab == 2) financeColors.expense else unselectedTabColor
                            )
                        }
                    )
                    Tab(
                        selected = selectedTopTab == 3,
                        onClick = {
                            if (selectedTopTab != 3) {
                                tabHistory.add(selectedTopTab)
                                selectedTopTab = 3
                            }
                            selectedDrilldownCategory = null
                        },
                        modifier = Modifier.height(44.dp),
                        text = {
                            Text(
                                stringResource(R.string.label_accounts),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = false,
                                color = if (selectedTopTab == 3) MintAccent else unselectedTabColor
                            )
                        }
                    )
                }

                // Timeline filters & summary shown only for transaction tabs (All Types, Income, Expenses)
                // When Accounts is selected, these are completely removed as requested
                if (!isAccountsTab) {
                    // 4. Second Row — Timeline Filter (Today | Daily | Monthly | Calendar)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .testTag("timeline_period_tabs"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val timelinePeriods = if (isSearchActive) {
                            listOf(
                                TimePeriodFilter.ALL_TIME,
                                TimePeriodFilter.TODAY,
                                TimePeriodFilter.DAILY,
                                TimePeriodFilter.MONTHLY,
                                TimePeriodFilter.CALENDAR
                            )
                        } else {
                            listOf(
                                TimePeriodFilter.TODAY,
                                TimePeriodFilter.DAILY,
                                TimePeriodFilter.MONTHLY,
                                TimePeriodFilter.CALENDAR
                            )
                        }
                        timelinePeriods.forEach { period ->
                            val title = period.localizedTitle()
                            val isSelected = selectedPeriod == period
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSelected) ForestGreenPrimary else Color.Transparent)
                                    .clickable {
                                        selectedPeriod = period
                                        if (period == TimePeriodFilter.TODAY) {
                                            todayAnchorMillis = System.currentTimeMillis()
                                        }
                                        if (period == TimePeriodFilter.ALL_TIME) {
                                            isDateNavVisible = false
                                        } else {
                                            isDateNavVisible = true
                                            dateNavInteractionNonce++
                                        }
                                    }
                                    .padding(vertical = 5.dp)
                                    .testTag("filter_period_${period.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = title,
                                    fontSize = if (isSearchActive) 10.5.sp else 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) PureWhite else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Active Custom Date Range Pill (always visible when CUSTOM is active)
                    if (selectedPeriod == TimePeriodFilter.CUSTOM) {
                        Surface(
                            color = ForestGreenPrimary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, ForestGreenPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_range_active_pill")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showCustomDateDialog = true }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DateRange,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(
                                            R.string.records_custom_range_badge,
                                            customRangeShortFormat.format(Date(customStartDateMillis)),
                                            customRangeShortFormat.format(Date(customEndDateMillis))
                                        ),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        selectedPeriod = TimePeriodFilter.DAILY
                                        isDateNavVisible = false
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.records_clear_custom_range),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 5. Timeline Navigation Bar (< Month/Year > or Today banner)
                    // Hidden by default; appears when user taps Today/Daily/Monthly/Calendar or reaches
                    // the end of the Daily month list, then auto-hides after inactivity or scrolling.
                    AnimatedVisibility(
                        visible = isDateNavVisible && selectedPeriod == TimePeriodFilter.TODAY,
                        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(160)) + shrinkVertically(tween(180))
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("today_date_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Today,
                                        contentDescription = null,
                                        tint = ForestGreenPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = todayTitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.records_sort_newest),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = selectedPeriod == TimePeriodFilter.CUSTOM ||
                            (isDateNavVisible && selectedPeriod != TimePeriodFilter.TODAY && selectedPeriod != TimePeriodFilter.ALL_TIME),
                        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(160)) + shrinkVertically(tween(180))
                    ) {
                        var headerSwipeAccum by remember(selectedPeriod) { mutableFloatStateOf(0f) }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(selectedPeriod) {
                                    if (selectedPeriod == TimePeriodFilter.DAILY ||
                                        selectedPeriod == TimePeriodFilter.CALENDAR ||
                                        selectedPeriod == TimePeriodFilter.MONTHLY
                                    ) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { headerSwipeAccum = 0f },
                                            onHorizontalDrag = { _, dragAmount ->
                                                headerSwipeAccum += dragAmount
                                            },
                                            onDragEnd = {
                                                if (headerSwipeAccum > 90f) {
                                                    navigatePrev()
                                                } else if (headerSwipeAccum < -90f) {
                                                    navigateNext()
                                                }
                                                headerSwipeAccum = 0f
                                            },
                                            onDragCancel = { headerSwipeAccum = 0f }
                                        )
                                    }
                                }
                                .testTag("date_nav_bar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 0.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { navigatePrev() },
                                    modifier = Modifier.size(36.dp).testTag("date_nav_prev")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.action_previous),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            dateNavInteractionNonce++
                                            when (selectedPeriod) {
                                                TimePeriodFilter.DAILY -> {
                                                    val y = currentDailyMonthCal.get(Calendar.YEAR)
                                                    val m = currentDailyMonthCal.get(Calendar.MONTH)
                                                    isDatePickerOpen = true
                                                    DatePickerDialog(context, { _, py, pm, _ ->
                                                        val newC = Calendar.getInstance().apply {
                                                            set(Calendar.YEAR, py)
                                                            set(Calendar.MONTH, pm)
                                                            set(Calendar.DAY_OF_MONTH, 1)
                                                        }
                                                        currentDailyMonthCal = newC
                                                        collapsedDailyDates = emptySet()
                                                        checkYearCrossing(py)
                                                        dateNavInteractionNonce++
                                                    }, y, m, 1).apply {
                                                        setOnDismissListener {
                                                            isDatePickerOpen = false
                                                            dateNavInteractionNonce++
                                                        }
                                                    }.show()
                                                }
                                                TimePeriodFilter.CALENDAR -> {
                                                    val y = currentCalendarMonthCal.get(Calendar.YEAR)
                                                    val m = currentCalendarMonthCal.get(Calendar.MONTH)
                                                    isDatePickerOpen = true
                                                    DatePickerDialog(context, { _, py, pm, _ ->
                                                        val newC = Calendar.getInstance().apply {
                                                            set(Calendar.YEAR, py)
                                                            set(Calendar.MONTH, pm)
                                                            set(Calendar.DAY_OF_MONTH, 1)
                                                        }
                                                        currentCalendarMonthCal = newC
                                                        selectedCalendarDay = selectedCalendarDay.coerceAtMost(newC.getActualMaximum(Calendar.DAY_OF_MONTH))
                                                        checkYearCrossing(py)
                                                        dateNavInteractionNonce++
                                                    }, y, m, 1).apply {
                                                        setOnDismissListener {
                                                            isDatePickerOpen = false
                                                            dateNavInteractionNonce++
                                                        }
                                                    }.show()
                                                }
                                                TimePeriodFilter.MONTHLY -> {
                                                    val y = currentMonthlyYear
                                                    isDatePickerOpen = true
                                                    DatePickerDialog(context, { _, py, _, _ ->
                                                        currentMonthlyYear = py
                                                        checkYearCrossing(py)
                                                        dateNavInteractionNonce++
                                                    }, y, 0, 1).apply {
                                                        setOnDismissListener {
                                                            isDatePickerOpen = false
                                                            dateNavInteractionNonce++
                                                        }
                                                    }.show()
                                                }
                                                TimePeriodFilter.CUSTOM -> {
                                                    showCustomDateDialog = true
                                                }
                                                else -> {}
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                ) {
                                    val periodTitleText = when (selectedPeriod) {
                                        TimePeriodFilter.ALL_TIME -> TimePeriodFilter.ALL_TIME.localizedTitle()
                                        TimePeriodFilter.TODAY -> todayTitle
                                        TimePeriodFilter.DAILY -> dailyMonthTitle
                                        TimePeriodFilter.MONTHLY -> "$currentMonthlyYear"
                                        TimePeriodFilter.CALENDAR -> calendarMonthTitle
                                        TimePeriodFilter.CUSTOM -> {
                                            "${customRangeShortFormat.format(Date(customStartDateMillis))} – ${customRangeShortFormat.format(Date(customEndDateMillis))}"
                                        }
                                    }
                                    Text(
                                        text = periodTitleText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { navigateNext() },
                                    modifier = Modifier.size(36.dp).testTag("date_nav_next")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = stringResource(R.string.action_next),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 6. Clean 3-Column Summary Bar (Income | Expenses | Net) + Visual Breakdown Icon Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp, horizontal = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.type_income), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "$currencySymbol${String.format(Locale.US, "%,.0f", totalIncome)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = financeColors.income,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.type_expenses), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "$currencySymbol${String.format(Locale.US, "%,.0f", totalExpenses)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = financeColors.expense,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.label_net_cash_flow), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "$currencySymbol${String.format(Locale.US, "%,.0f", netTotal)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (netTotal >= 0.0) MaterialTheme.colorScheme.onSurface else financeColors.expense,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            onClick = { showVisualBreakdownPage = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("visual_breakdown_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PieChart,
                                    contentDescription = stringResource(R.string.records_visual_breakdown),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ================= SCROLLABLE TRANSACTIONS LIST / CONTENT =================
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val contentModeKey = if (isAccountsTab) "ACCOUNTS" else "${selectedTopTab}_${selectedPeriod.name}"
                AnimatedContent(
                    targetState = contentModeKey,
                    transitionSpec = {
                        if (animationsEnabled) {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                        } else {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        }
                    },
                    label = "transactions_content_transition"
                ) { _ ->
                when {
                    isAccountsTab -> {
                        AccountsTabContent(
                            viewModel = viewModel,
                            onSelectAccount = { selectedAccountForDetail = it },
                            onOpenStats = {
                                accountForStats = null
                                showAccountStatsPage = true
                            }
                        )
                    }
                    selectedPeriod == TimePeriodFilter.MONTHLY -> {
                        MonthlyBreakdownList(
                            year = currentMonthlyYear,
                            transactions = displayTransactions,
                            baseCurrency = baseCurrency,
                            currencySymbol = currencySymbol,
                            onSelectMonth = { monthIdx ->
                                currentDailyMonthCal = Calendar.getInstance().apply {
                                    set(Calendar.YEAR, currentMonthlyYear)
                                    set(Calendar.MONTH, monthIdx)
                                    set(Calendar.DAY_OF_MONTH, 1)
                                }
                                collapsedDailyDates = emptySet()
                                selectedPeriod = TimePeriodFilter.DAILY
                            }
                        )
                    }
                    selectedPeriod == TimePeriodFilter.CALENDAR -> {
                        CalendarViewContent(
                            calendarMonthCal = currentCalendarMonthCal,
                            selectedDay = selectedCalendarDay,
                            onSelectDay = { selectedCalendarDay = it },
                            monthTransactions = displayTransactions,
                            baseCurrency = baseCurrency,
                            currencySymbol = currencySymbol,
                            accountMap = accountMap,
                            onOpenDetail = { selectedTransactionForDetail = it },
                            onEdit = { transactionToEdit = it },
                            onAddForDate = { dateMillis ->
                                quickEntryPresetDateMillis = dateMillis
                                showQuickEntryDialog = true
                            },
                            onSwipeDelete = { handleSwipeDelete(it) }
                        )
                    }
                    selectedPeriod == TimePeriodFilter.TODAY -> {
                        // Today view: strictly today's entries, newest first, empty state with "No entries today" + "Add entry"
                        LazyColumn(
                            state = transactionsListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("transactions_list"),
                            contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (selectedDrilldownCategory != null) {
                                item {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = stringResource(R.string.records_filtered_category, selectedDrilldownCategory!!),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                            TextButton(onClick = { selectedDrilldownCategory = null }) {
                                                Text(stringResource(R.string.records_clear_filter), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                            }
                                        }
                                    }
                                }
                            }

                            if (todaySortedEntries.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(36.dp)
                                            .testTag("today_empty_state"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                Icons.Default.Today,
                                                contentDescription = null,
                                                modifier = Modifier.size(44.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = stringResource(R.string.records_no_entries_today),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = stringResource(R.string.records_no_entries_today_sub),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(modifier = Modifier.height(14.dp))
                                            Button(
                                                onClick = {
                                                    quickEntryPresetDateMillis = System.currentTimeMillis()
                                                    showQuickEntryDialog = true
                                                },
                                                modifier = Modifier.testTag("today_add_entry_button")
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(stringResource(R.string.records_add_entry), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(todaySortedEntries, key = { it.id }) { item ->
                                    SwipeableTransactionRow(
                                        item = item,
                                        baseCurrency = baseCurrency,
                                        currencySymbol = currencySymbol,
                                        accountMap = accountMap,
                                        onOpenDetail = { selectedTransactionForDetail = item },
                                        onEdit = { transactionToEdit = item },
                                        onSwipeDelete = { handleSwipeDelete(item) }
                                    )
                                }
                            }

                            if (starterSampleState.visibleRecords().isNotEmpty()) {
                                item(key = "sample_records_preview_today") {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    com.example.ui.components.SampleRecordsPreviewSection(
                                        sampleState = starterSampleState,
                                        language = currentLanguage,
                                        onRemoveAllSamples = { viewModel.removeAllStarterSamples() }
                                    )
                                }
                            }

                            item {
                                Spacer(modifier = Modifier.height(12.dp))
                                GracedFooter()
                            }
                        }
                    }
                    else -> {
                        // Daily (whole selected month) & Custom view:
                        // Weekly total sub-headings + collapsible sticky day headers (newest day first)
                        LazyColumn(
                            state = transactionsListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("transactions_list"),
                            contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (selectedDrilldownCategory != null) {
                                item {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = stringResource(R.string.records_filtered_category, selectedDrilldownCategory!!),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                            TextButton(onClick = { selectedDrilldownCategory = null }) {
                                                Text(stringResource(R.string.records_clear_filter), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                            }
                                        }
                                    }
                                }
                            }

                            if (dailyWeekSections.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(36.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.ReceiptLong,
                                                contentDescription = null,
                                                modifier = Modifier.size(44.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = stringResource(R.string.records_no_entries_month, dailyMonthTitle),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.height(12.dp))
                                            OutlinedButton(
                                                onClick = {
                                                    quickEntryPresetDateMillis = currentDailyMonthCal.timeInMillis
                                                    showQuickEntryDialog = true
                                                },
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(stringResource(R.string.records_add_entry), fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            } else {
                                dailyWeekSections.forEach { weekSection ->
                                    // Small weekly summary heading inside Daily so removing Weekly tab loses zero info
                                    item(key = "week_${weekSection.weekIndexInMonth}_${weekSection.label}") {
                                        val weekWord = stringResource(R.string.label_weekly)
                                        val weekHeaderLabel = remember(weekSection, currentLanguage, weekWord) {
                                            val sample = weekSection.days.firstOrNull()
                                            if (sample == null) weekSection.label
                                            else {
                                                val weekCal = Calendar.getInstance().apply {
                                                    firstDayOfWeek = Calendar.MONDAY
                                                    set(sample.year, sample.month, sample.dayOfMonth, 12, 0, 0)
                                                }
                                                val monthMaxDay = weekCal.getActualMaximum(Calendar.DAY_OF_MONTH)
                                                val mondayCal = (weekCal.clone() as Calendar).apply { set(Calendar.DAY_OF_WEEK, Calendar.MONDAY) }
                                                val sundayCal = (mondayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 6) }
                                                val startDay = if (mondayCal.get(Calendar.MONTH) == sample.month) mondayCal.get(Calendar.DAY_OF_MONTH) else 1
                                                val endDay = if (sundayCal.get(Calendar.MONTH) == sample.month) sundayCal.get(Calendar.DAY_OF_MONTH) else monthMaxDay
                                                val startMillis = Calendar.getInstance().apply { set(sample.year, sample.month, startDay, 12, 0, 0) }.timeInMillis
                                                val endMillis = Calendar.getInstance().apply { set(sample.year, sample.month, endDay, 12, 0, 0) }.timeInMillis
                                                val startStr = LanguageService.formatLocalizedDate(startMillis, "d MMM", currentLanguage)
                                                val endStr = LanguageService.formatLocalizedDate(endMillis, "d MMM", currentLanguage)
                                                if (startDay == endDay) "$weekWord ${weekSection.weekIndexInMonth} · $startStr"
                                                else "$weekWord ${weekSection.weekIndexInMonth} · $startStr – $endStr"
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 10.dp, bottom = 2.dp)
                                                .testTag("daily_week_header_${weekSection.weekIndexInMonth}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = weekHeaderLabel,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (weekSection.income > 0.0) {
                                                        Text(
                                                            text = "+$currencySymbol${String.format(Locale.US, "%,.0f", weekSection.income)}",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = financeColors.income,
                                                            maxLines = 1
                                                        )
                                                    }
                                                    if (weekSection.expense > 0.0 || weekSection.income == 0.0) {
                                                        Text(
                                                            text = "-$currencySymbol${String.format(Locale.US, "%,.0f", weekSection.expense)}",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = financeColors.expense,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    weekSection.days.forEach { dayBucket ->
                                        val dateKey = dayBucket.dateKey
                                        val isCollapsed = dateKey in collapsedDailyDates
                                        val firstDate = Date(dayBucket.firstDateMillis)
                                        val dayNumberStr = dayNumberFormat.format(firstDate)
                                        val dayOfWeekStr = dayOfWeekFormat.format(firstDate)
                                        val dayOfWeekInt = Calendar.getInstance().apply { timeInMillis = dayBucket.firstDateMillis }.get(Calendar.DAY_OF_WEEK)
                                        val monthYearStr = monthYearShortFormat.format(firstDate)

                                        // Collapsible Sticky Day Header
                                        stickyHeader(key = "sticky_day_${dateKey.first}_${dateKey.second}_${dateKey.third}") {
                                            Surface(
                                                color = MaterialTheme.colorScheme.background,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        collapsedDailyDates = if (isCollapsed) {
                                                            collapsedDailyDates - dateKey
                                                        } else {
                                                            collapsedDailyDates + dateKey
                                                        }
                                                    }
                                                    .testTag("daily_sticky_header_${dateKey.first}_${dateKey.second}_${dateKey.third}")
                                            ) {
                                                Column {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 8.dp, bottom = 6.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isCollapsed) Icons.Default.ChevronRight else Icons.Default.ExpandMore,
                                                                contentDescription = stringResource(if (isCollapsed) R.string.records_expand_day else R.string.records_collapse_day),
                                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text(
                                                                text = dayNumberStr,
                                                                fontSize = 19.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                color = MaterialTheme.colorScheme.onBackground,
                                                                maxLines = 1,
                                                                softWrap = false
                                                            )
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Surface(
                                                                shape = RoundedCornerShape(4.dp),
                                                                color = when (dayOfWeekInt) {
                                                                    Calendar.SUNDAY -> Color(0xFFDC2626)
                                                                    Calendar.SATURDAY -> Color(0xFF2563EB)
                                                                    else -> SlateGrey700
                                                                }
                                                            ) {
                                                                Text(
                                                                    text = dayOfWeekStr,
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = PureWhite,
                                                                    maxLines = 1,
                                                                    softWrap = false,
                                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Text(
                                                                text = "$monthYearStr (${dayBucket.entries.size})",
                                                                fontSize = 11.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                softWrap = false,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }

                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            if (dayBucket.income > 0.0) {
                                                                Text(
                                                                    text = "$currencySymbol${String.format(Locale.US, "%,.0f", dayBucket.income)}/=",
                                                                    fontSize = 12.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = financeColors.income,
                                                                    maxLines = 1,
                                                                    softWrap = false
                                                                )
                                                                Spacer(modifier = Modifier.width(8.dp))
                                                            }
                                                            if (dayBucket.expense > 0.0 || dayBucket.income == 0.0) {
                                                                Text(
                                                                    text = "$currencySymbol${String.format(Locale.US, "%,.0f", dayBucket.expense)}/=",
                                                                    fontSize = 12.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = financeColors.expense,
                                                                    maxLines = 1,
                                                                    softWrap = false
                                                                )
                                                            }
                                                            Spacer(modifier = Modifier.width(2.dp))
                                                            IconButton(
                                                                onClick = {
                                                                    quickEntryPresetDateMillis = dayBucket.firstDateMillis
                                                                    showQuickEntryDialog = true
                                                                },
                                                                modifier = Modifier.size(36.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.AddCircleOutline,
                                                                    contentDescription = stringResource(R.string.records_add_for_date),
                                                                    tint = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(19.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                                }
                                            }
                                        }

                                        if (!isCollapsed) {
                                            items(dayBucket.entries, key = { it.id }) { item ->
                                                SwipeableTransactionRow(
                                                    item = item,
                                                    baseCurrency = baseCurrency,
                                                    currencySymbol = currencySymbol,
                                                    accountMap = accountMap,
                                                    onOpenDetail = { selectedTransactionForDetail = item },
                                                    onEdit = { transactionToEdit = item },
                                                    onSwipeDelete = { handleSwipeDelete(item) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (starterSampleState.visibleRecords().isNotEmpty()) {
                                item(key = "sample_records_preview_today") {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    com.example.ui.components.SampleRecordsPreviewSection(
                                        sampleState = starterSampleState,
                                        language = currentLanguage,
                                        onRemoveAllSamples = { viewModel.removeAllStarterSamples() }
                                    )
                                }
                            }

                            item {
                                Spacer(modifier = Modifier.height(12.dp))
                                GracedFooter()
                            }
                        }
                    }
                }
                }
            }
        }

        // Year Crossing Floating Toast Pill
        AnimatedVisibility(
            visible = showYearToast,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ForestGreenPrimary,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = null,
                        tint = PureWhite,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.records_year_label, yearToastValue),
                        color = PureWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }
            }
        }
        // Swipe-to-Delete Undo SnackbarHost
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
            }
        }
    }

    // Selected Transaction Full Details Preview Dialog
    if (selectedTransactionForDetail != null) {
        val detailItem = selectedTransactionForDetail!!
        TransactionDetailDialog(
            transaction = detailItem,
            baseCurrency = baseCurrency,
            accountMap = accountMap,
            onDismiss = { selectedTransactionForDetail = null },
            onEdit = {
                transactionToEdit = detailItem
                selectedTransactionForDetail = null
            },
            onDelete = {
                transactionToDelete = detailItem
                selectedTransactionForDetail = null
            }
        )
    }

    // Customized Date Range Dialog (Calendar Picker for Start and End Dates)
    if (showCustomDateDialog) {
        val calendarPickerFormat = remember(dateLocale) { SimpleDateFormat("EEE, MMM dd, yyyy", dateLocale) }
        var tempStartMillis by remember { mutableLongStateOf(customStartDateMillis) }
        var tempEndMillis by remember { mutableLongStateOf(customEndDateMillis) }

        AlertDialog(
            onDismissRequest = { showCustomDateDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DateRange, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.records_custom_range_title), fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = stringResource(R.string.records_custom_date_horizon),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Start Date Selector
                    Column {
                        Text(
                            text = stringResource(R.string.records_start_date),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val current = Calendar.getInstance().apply { timeInMillis = tempStartMillis }
                                    DatePickerDialog(
                                        context,
                                        { _, y, m, d ->
                                            val c = Calendar.getInstance().apply {
                                                set(Calendar.YEAR, y)
                                                set(Calendar.MONTH, m)
                                                set(Calendar.DAY_OF_MONTH, d)
                                                set(Calendar.HOUR_OF_DAY, 0)
                                                set(Calendar.MINUTE, 0)
                                                set(Calendar.SECOND, 0)
                                                set(Calendar.MILLISECOND, 0)
                                            }
                                            tempStartMillis = c.timeInMillis
                                        },
                                        current.get(Calendar.YEAR),
                                        current.get(Calendar.MONTH),
                                        current.get(Calendar.DAY_OF_MONTH)
                                    ).show()
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = calendarPickerFormat.format(Date(tempStartMillis)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(Icons.Default.CalendarToday, contentDescription = stringResource(R.string.records_pick_start_date), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // End Date Selector
                    Column {
                        Text(
                            text = stringResource(R.string.records_end_date),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val current = Calendar.getInstance().apply { timeInMillis = tempEndMillis }
                                    DatePickerDialog(
                                        context,
                                        { _, y, m, d ->
                                            val c = Calendar.getInstance().apply {
                                                set(Calendar.YEAR, y)
                                                set(Calendar.MONTH, m)
                                                set(Calendar.DAY_OF_MONTH, d)
                                                set(Calendar.HOUR_OF_DAY, 23)
                                                set(Calendar.MINUTE, 59)
                                                set(Calendar.SECOND, 59)
                                                set(Calendar.MILLISECOND, 999)
                                            }
                                            tempEndMillis = c.timeInMillis
                                        },
                                        current.get(Calendar.YEAR),
                                        current.get(Calendar.MONTH),
                                        current.get(Calendar.DAY_OF_MONTH)
                                    ).show()
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = calendarPickerFormat.format(Date(tempEndMillis)),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(Icons.Default.CalendarToday, contentDescription = stringResource(R.string.records_pick_end_date), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalStart = tempStartMillis.coerceAtMost(tempEndMillis)
                        val finalEnd = tempEndMillis.coerceAtLeast(tempStartMillis)
                        customStartDateMillis = finalStart
                        customEndDateMillis = finalEnd
                        selectedPeriod = TimePeriodFilter.CUSTOM
                        isDateNavVisible = true
                        dateNavInteractionNonce++
                        showCustomDateDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.records_apply_range), color = PureWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDateDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    // Delete confirmation dialog
    if (transactionToDelete != null) {
        val txToDelete = transactionToDelete!!
        val deleteTitle = localizedTxTitle(txToDelete, accountMap)
        AlertDialog(
            onDismissRequest = { transactionToDelete = null },
            title = { Text(stringResource(R.string.records_delete_dialog_title)) },
            text = { Text(stringResource(R.string.records_delete_dialog_body, deleteTitle)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTransaction(txToDelete)
                        transactionToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonExpense,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_delete), color = PureWhite)
                }
            },
            dismissButton = {
                TextButton(onClick = { transactionToDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    var transactionToSplit by remember { mutableStateOf<com.example.data.local.TransactionEntity?>(null) }

    // Edit transaction dialog
    if (transactionToEdit != null) {
        val editingItem = transactionToEdit!!
        if (editingItem.isAutoParsed) {
            AutoEntryCorrectionDialog(
                transaction = editingItem,
                accounts = accounts,
                onDismiss = { transactionToEdit = null },
                onRequestSplit = if (editingItem.type.equals("EXPENSE", ignoreCase = true)) {
                    {
                        transactionToSplit = editingItem
                        transactionToEdit = null
                    }
                } else null,
                onSave = { updatedTitle, updatedAmount, updatedType, updatedCategory, updatedSubcat, fromAccId, toAccId, updatedNotes, updatedDesc ->
                    viewModel.correctAndVerifyAutoEntry(
                        transactionId = editingItem.id,
                        newTitle = updatedTitle,
                        newAmount = updatedAmount,
                        newType = updatedType,
                        newCategory = updatedCategory,
                        newSubcategory = updatedSubcat,
                        fromAccountId = fromAccId,
                        toAccountId = toAccId,
                        newNotes = updatedNotes,
                        newDescription = updatedDesc,
                        keepAutoBadge = true
                    )
                    transactionToEdit = null
                }
            )
        } else {
            val editContext = LocalContext.current
            var editTitle by remember(editingItem.id) { mutableStateOf(editingItem.title) }
            var editAmountStr by remember(editingItem.id) { mutableStateOf(editingItem.amount.toString()) }
            var editCategory by remember(editingItem.id) { mutableStateOf(editingItem.category) }
            var editSubcategory by remember(editingItem.id) { mutableStateOf(editingItem.subcategory) }
            var editNotes by remember(editingItem.id) { mutableStateOf(editingItem.notes) }
            var editDateMillis by remember(editingItem.id) { mutableLongStateOf(editingItem.dateMillis) }
            val editTariffFeeSettings by viewModel.tariffFeeSettings.collectAsState()
            val linkedFeeTx = remember(editingItem.id, transactions) {
                val key = com.example.domain.TransactionFeeHelper.linkedSourceId(editingItem.id)
                transactions.firstOrNull { it.sourceId == key }
            }
            val initialFeeVal = linkedFeeTx?.amount ?: editingItem.transferRateOrFee
            var editFeeStr by remember(editingItem.id, linkedFeeTx?.id, linkedFeeTx?.amount) {
                mutableStateOf(
                    when {
                        initialFeeVal <= 0.0 -> ""
                        initialFeeVal % 1.0 == 0.0 -> initialFeeVal.toLong().toString()
                        else -> initialFeeVal.toString()
                    }
                )
            }
            var editFeeModified by remember(editingItem.id) { mutableStateOf(false) }
            val showEditFeeField = editingItem.type.equals("TRANSFER", ignoreCase = true) ||
                (editingItem.type.equals("EXPENSE", ignoreCase = true) &&
                    (editTariffFeeSettings.expenseEntryFeesEnabled || initialFeeVal > 0.0))
            var editAccountId by remember(editingItem.id) {
                mutableStateOf(
                    if (editingItem.type.equals("INCOME", ignoreCase = true)) editingItem.toAccountId ?: editingItem.fromAccountId ?: editingItem.accountId
                    else editingItem.fromAccountId ?: editingItem.accountId ?: editingItem.toAccountId
                )
            }
            var showEditAccountMenu by remember { mutableStateOf(false) }
            var showEditCategoryMenu by remember { mutableStateOf(false) }
            val editDateFmt = remember(dateLocale) { SimpleDateFormat("dd/MM/yyyy (EEE)", dateLocale) }
            val editCategories = remember(editingItem.type) {
                if (editingItem.type.equals("INCOME", ignoreCase = true)) CategoryRegistry.getOrderedIncomeCategories(editContext)
                else CategoryRegistry.getOrderedExpenseCategories(editContext)
            }

            AlertDialog(
                onDismissRequest = { transactionToEdit = null },
                title = { Text(stringResource(R.string.records_edit_dialog_title), fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = editTitle,
                            onValueChange = { editTitle = it },
                            label = { Text(stringResource(R.string.label_description)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("edit_tx_title_input")
                        )
                        OutlinedTextField(
                            value = editAmountStr,
                            onValueChange = { editAmountStr = com.example.ui.components.formatAmountWithCommas(it) },
                            label = { Text(stringResource(R.string.records_amount_currency, editingItem.currency)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("edit_tx_amount_input")
                        )
                        if (showEditFeeField) {
                            OutlinedTextField(
                                value = editFeeStr,
                                onValueChange = { input ->
                                    editFeeStr = com.example.ui.components.formatAmountWithCommas(input)
                                    editFeeModified = true
                                },
                                label = { Text(stringResource(R.string.records_fee_currency, editingItem.currency)) },
                                placeholder = { Text("0") },
                                supportingText = {
                                    Text(
                                        stringResource(
                                            if (editFeeModified) R.string.records_fee_sync_hint
                                            else R.string.records_fee_kept_hint
                                        )
                                    )
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("edit_tx_fee_input")
                            )
                        }
                        // Account Picker
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showEditAccountMenu = true }
                                    .testTag("edit_tx_account_selector"),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.label_account), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            accounts.find { it.id == editAccountId }?.name ?: stringResource(R.string.action_select),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.action_select))
                                }
                            }
                            DropdownMenu(
                                expanded = showEditAccountMenu,
                                onDismissRequest = { showEditAccountMenu = false }
                            ) {
                                accounts.forEach { acc ->
                                    DropdownMenuItem(
                                        text = { Text("${acc.name} (${acc.currency})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        onClick = {
                                            editAccountId = acc.id
                                            showEditAccountMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        // Category Picker
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showEditCategoryMenu = true }
                                    .testTag("edit_tx_category_selector"),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(stringResource(R.string.label_category), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            editCategory.ifBlank { stringResource(R.string.action_select) },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.action_select))
                                }
                            }
                            DropdownMenu(
                                expanded = showEditCategoryMenu,
                                onDismissRequest = { showEditCategoryMenu = false }
                            ) {
                                editCategories.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(cat, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        onClick = {
                                            editCategory = cat
                                            showEditCategoryMenu = false
                                        }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = editSubcategory,
                            onValueChange = { editSubcategory = it },
                            label = { Text(stringResource(R.string.label_subcategory)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("edit_tx_subcategory_input")
                        )
                        // Date Picker
                        OutlinedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val cal = Calendar.getInstance().apply { timeInMillis = editDateMillis }
                                    android.app.DatePickerDialog(
                                        editContext,
                                        { _, y, m, d ->
                                            val c = Calendar.getInstance().apply {
                                                timeInMillis = editDateMillis
                                                set(Calendar.YEAR, y)
                                                set(Calendar.MONTH, m)
                                                set(Calendar.DAY_OF_MONTH, d)
                                            }
                                            editDateMillis = c.timeInMillis
                                        },
                                        cal.get(Calendar.YEAR),
                                        cal.get(Calendar.MONTH),
                                        cal.get(Calendar.DAY_OF_MONTH)
                                    ).show()
                                }
                                .testTag("edit_tx_date_selector"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(stringResource(R.string.label_date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(editDateFmt.format(Date(editDateMillis)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                }
                                Icon(Icons.Default.CalendarToday, contentDescription = stringResource(R.string.records_pick_date), modifier = Modifier.size(18.dp))
                            }
                        }
                        // Note: show when enabled in Settings -> Entry sections OR when editing a record that already has a note
                        val showEditNote = dataEntryConfig.isFieldVisible(com.example.domain.OptionalEntryField.NOTE) ||
                            editingItem.notes.isNotBlank()
                        if (showEditNote) {
                            OutlinedTextField(
                                value = editNotes,
                                onValueChange = { editNotes = it },
                                label = { Text(stringResource(R.string.label_note)) },
                                modifier = Modifier.fillMaxWidth().testTag("edit_tx_notes_input")
                            )
                        }
                        // Receipt: show when enabled in Settings -> Entry sections OR when editing a record that already has a receipt
                        val showEditReceipt = dataEntryConfig.isFieldVisible(com.example.domain.OptionalEntryField.RECEIPT) ||
                            !editingItem.receiptPath.isNullOrBlank()
                        if (showEditReceipt && !editingItem.receiptPath.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth().testTag("edit_tx_receipt_indicator")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.Receipt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = stringResource(R.string.records_receipt_preserved),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val parsedAmount = com.example.ui.components.parseFormattedAmount(editAmountStr).let { if (it > 0) it else editingItem.amount }
                            val isInc = editingItem.type.equals("INCOME", ignoreCase = true)
                            val updated = editingItem.copy(
                                title = editTitle.ifBlank { editingItem.title },
                                amount = parsedAmount,
                                category = editCategory.ifBlank { editingItem.category },
                                subcategory = editSubcategory,
                                notes = editNotes,
                                dateMillis = editDateMillis,
                                fromAccountId = if (isInc) editingItem.fromAccountId else editAccountId,
                                toAccountId = if (isInc) editAccountId else editingItem.toAccountId,
                                accountId = editAccountId,
                                updatedAt = System.currentTimeMillis()
                            )
                            val parsedFeeUpdate = if (editFeeModified && showEditFeeField) {
                                if (editFeeStr.isBlank()) 0.0
                                else com.example.ui.components.parseFormattedAmount(editFeeStr).coerceAtLeast(0.0)
                            } else null
                            viewModel.updateTransaction(updated, feeUpdate = parsedFeeUpdate)
                            transactionToEdit = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier.testTag("edit_tx_save_button")
                    ) {
                        Text(stringResource(R.string.action_save_changes), color = PureWhite)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { transactionToEdit = null }) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        }
    }

    if (transactionToSplit != null) {
        val itemToSplit = transactionToSplit!!
        com.example.ui.components.SplitDetectedExpenseDialog(
            transaction = itemToSplit,
            onDismiss = { transactionToSplit = null },
            onConfirmSplit = { splits ->
                viewModel.splitDetectedExpense(itemToSplit, splits) { ok, msg ->
                    viewModel.showMessage(msg)
                    if (ok) transactionToSplit = null
                }
            }
        )
    }

    // Clear all transactions confirmation dialog
    if (showClearAllConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirmation = false },
            title = { Text(stringResource(R.string.records_clear_all_title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) },
            text = {
                Text(stringResource(R.string.records_clear_all_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllTransactions(resetBalancesToInitial = true)
                        showClearAllConfirmation = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonExpense,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.records_clear_all_btn), color = PureWhite, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirmation = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    // Comprehensive Data Entry Dialog (Income/Expense/Transfer, Accounts, Rates, Subcategories, Save & Continue)
    if (showManualAddDialog) {
        val initialType = when (selectedTopTab) {
            1 -> "INCOME"
            2 -> "EXPENSE"
            else -> "EXPENSE"
        }
        ComprehensiveEntryDialog(
            viewModel = viewModel,
            initialType = initialType,
            onDismiss = { showManualAddDialog = false }
        )
    }

    // Intelligent 8-Stage Financial Data Import Wizard (.mmbak, .xlsx, .xls, .csv, .json)
    if (showImportDialog) {
        com.example.ui.screens.importer.FinancialImportWizardDialog(
            viewModel = viewModel,
            onDismiss = { showImportDialog = false }
        )
    }

    // Legacy Modal: Excel / Sheet Import Preview & Confirmation (kept for compatibility)
    importParseResult?.let { parseResult ->
        ImportPreviewDialog(
            parseResult = parseResult,
            accounts = accounts,
            baseCurrency = baseCurrency,
            onDismiss = { importParseResult = null },
            onConfirmImport = { transactionsToImport ->
                viewModel.importTransactionsWithAutoCreation(
                    transactionsToImport = transactionsToImport,
                    rowAccountNames = parseResult.itemAccountNames
                ) { count, _, _, _ ->
                    val msg = LanguageService.getLocalizedString(context, R.string.records_import_success, count)
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
                importParseResult = null
            }
        )
    }

    // CSV & Statement Export Dialog
    if (showExportDialog) {
        val statement = viewModel.getFormattedStatement()
        val csv = viewModel.getCsvContent()

        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text(stringResource(R.string.records_export_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.records_export_body),
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Button(
                        onClick = {
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, statement)
                                putExtra(Intent.EXTRA_TITLE, "GFinance Financial Statement")
                                type = "text/plain"
                            }
                            context.startActivity(
                                Intent.createChooser(
                                    sendIntent,
                                    LanguageService.getLocalizedString(context, R.string.records_export_share_btn)
                                )
                            )
                            showExportDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.records_export_share_btn), color = PureWhite)
                    }

                    OutlinedButton(
                        onClick = {
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_TEXT, csv)
                                putExtra(Intent.EXTRA_TITLE, "GFinance_Transactions.csv")
                                type = "text/comma-separated-values"
                            }
                            context.startActivity(
                                Intent.createChooser(
                                    sendIntent,
                                    LanguageService.getLocalizedString(context, R.string.records_export_csv_btn)
                                )
                            )
                            showExportDialog = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.records_export_csv_btn))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExportDialog = false }) { Text(stringResource(R.string.action_close)) }
            }
        )
    }

    // Quick Entry Dialog from date header / calendar click (synced live with Quick Entry settings & catalog)
    if (showQuickEntryDialog) {
        val qeAccounts by viewModel.quickEntryAccounts.collectAsState()
        val qeExpCats by viewModel.quickEntryExpenseCategories.collectAsState()
        val qeIncCats by viewModel.quickEntryIncomeCategories.collectAsState()
        val qeConfig by viewModel.quickEntryConfig.collectAsState()
        QuickEntryDialog(
            widgetConfig = widgetConfig,
            accounts = qeAccounts,
            baseCurrency = baseCurrency,
            dataEntryConfig = dataEntryConfig,
            expenseCategories = qeExpCats,
            incomeCategories = qeIncCats,
            transactions = transactions,
            quickEntryConfig = qeConfig,
            onSave = { amount, type, title, category, subcategory, fromAccountId, toAccountId, note, description, dateMillis ->
                val combinedNotes = when {
                    note.isNotBlank() && description.isNotBlank() -> "$note • $description"
                    note.isNotBlank() -> note
                    else -> description
                }
                val fromAcc = accounts.find { it.id == fromAccountId } ?: accounts.firstOrNull()
                val toAcc = accounts.find { it.id == toAccountId }
                val finalTitle = title.ifBlank {
                    if (type == "TRANSFER" && fromAcc != null && toAcc != null) {
                        LanguageService.getLocalizedString(context, R.string.label_transfer_title, fromAcc.name, toAcc.name)
                    } else {
                        description.ifBlank { note.ifBlank { category } }
                    }
                }
                viewModel.recordComprehensiveTransaction(
                    title = finalTitle,
                    amount = amount,
                    currency = fromAcc?.currency ?: baseCurrency,
                    type = type,
                    category = category,
                    subcategory = subcategory,
                    dateMillis = dateMillis,
                    notes = combinedNotes,
                    fromAccountId = if (type == "EXPENSE" || type == "TRANSFER") fromAccountId else null,
                    toAccountId = if (type == "INCOME") fromAccountId else if (type == "TRANSFER") toAccountId else null
                )
            },
            onDismiss = {
                showQuickEntryDialog = false
                quickEntryPresetDateMillis = null
            },
            initialDateMillis = quickEntryPresetDateMillis
        )
    }
}

@Composable
fun TransactionDetailDialog(
    transaction: TransactionEntity,
    baseCurrency: String,
    accountMap: Map<Long, AccountEntity>,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val currentLanguage by LanguageService.currentLanguage.collectAsState()
    val isIncome = transaction.type.equals("INCOME", ignoreCase = true)
    val isTransfer = transaction.type.equals("TRANSFER", ignoreCase = true) ||
            transaction.type in listOf("INVESTMENT", "SAVINGS_TRANSFER", "GOAL_CONTRIBUTION")
    val isExpense = !isIncome && !isTransfer
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val convertedAmount = CurrencyService.convert(transaction.amount, transaction.currency, baseCurrency)
    val displayTitle = localizedTxTitle(transaction, accountMap)
    val displayType = localizedTxTypeLabel(transaction.type)
    val fullDateFormatted = remember(transaction.dateMillis, currentLanguage) {
        LanguageService.formatLocalizedDate(transaction.dateMillis, "EEEE, MMMM dd, yyyy • hh:mm a", currentLanguage)
    }

    val formattedAmount = if (convertedAmount % 1.0 == 0.0) {
        "$currencySymbol${String.format(Locale.US, "%,.0f", convertedAmount)}/="
    } else {
        "$currencySymbol${String.format(Locale.US, "%,.2f", convertedAmount)}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = when {
                        isIncome -> financeColors.incomeContainer
                        isExpense -> financeColors.expenseContainer
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    },
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = displayType,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = when {
                            isIncome -> financeColors.income
                            isExpense -> financeColors.expense
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (transaction.isAutoParsed) {
                    val isRed = transaction.needsCheck
                    val badgeBg = if (isRed) financeColors.expenseContainer else financeColors.positiveContainer
                    val badgeTint = if (isRed) financeColors.expense else financeColors.positive
                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, badgeTint.copy(alpha = 0.7f))
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (isRed) Icons.Default.Flag else Icons.Default.Bolt,
                                contentDescription = stringResource(if (isRed) R.string.label_needs_check else R.string.label_auto_verified),
                                tint = badgeTint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (transaction.isAutoParsed) {
                    val isRed = transaction.needsCheck
                    val bannerBg = if (isRed) financeColors.expenseContainer else MaterialTheme.colorScheme.primaryContainer
                    val bannerTint = if (isRed) financeColors.expense else MaterialTheme.colorScheme.primary
                    val bannerTextColor = if (isRed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bannerBg,
                        border = BorderStroke(1.dp, bannerTint.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isRed) Icons.Default.Flag else Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = bannerTint,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(if (isRed) R.string.records_needs_check_sms else R.string.records_auto_detected_verified),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (isRed) bannerTint else bannerTextColor
                                )
                                Text(
                                    text = if (isRed && transaction.checkNote.isNotBlank()) transaction.checkNote
                                    else stringResource(R.string.auto_correct_remembers_merchant),
                                    fontSize = 11.sp,
                                    color = bannerTextColor.copy(alpha = 0.85f)
                                )
                                if (transaction.balanceGap != null && kotlin.math.abs(transaction.balanceGap) > 0.01) {
                                    Text(
                                        text = stringResource(
                                            R.string.records_balance_gap,
                                            transaction.currency,
                                            String.format(Locale.US, "%,.2f", transaction.balanceGap)
                                        ),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = financeColors.expense
                                    )
                                }
                                if (transaction.possibleDuplicateOf != null) {
                                    Text(
                                        text = stringResource(R.string.records_possible_duplicate, transaction.possibleDuplicateOf),
                                        fontSize = 10.5.sp,
                                        color = financeColors.expense
                                    )
                                }
                            }
                        }
                    }
                }
                // Large Amount display in adaptive semantic ink
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = formattedAmount,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = when {
                            isIncome -> financeColors.income
                            isTransfer -> MaterialTheme.colorScheme.onSurface
                            else -> financeColors.expense
                        }
                    )
                    if (transaction.currency != baseCurrency) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(
                                R.string.records_original_amount,
                                "${CurrencyService.getSymbol(transaction.currency)}${String.format(Locale.US, "%,.2f", transaction.amount)}"
                            ),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                DetailRow(label = stringResource(R.string.label_title), value = displayTitle)

                DetailRow(
                    label = stringResource(R.string.label_category),
                    value = if (transaction.subcategory.isNotBlank()) {
                        "${transaction.category} › ${transaction.subcategory}"
                    } else transaction.category
                )

                val fromAcc = transaction.fromAccountId?.let { accountMap[it]?.name }
                val toAcc = transaction.toAccountId?.let { accountMap[it]?.name }
                if (fromAcc != null || toAcc != null) {
                    DetailRow(
                        label = stringResource(R.string.label_account),
                        value = when {
                            fromAcc != null && toAcc != null -> "$fromAcc → $toAcc"
                            fromAcc != null -> fromAcc
                            else -> toAcc ?: stringResource(R.string.label_standard_account)
                        }
                    )
                }

                if (transaction.transferRateOrFee > 0) {
                    DetailRow(
                        label = stringResource(R.string.records_fee_rate_label),
                        value = "$currencySymbol${String.format(Locale.US, "%,.2f", transaction.transferRateOrFee)}"
                    )
                }

                DetailRow(label = stringResource(R.string.label_date_time), value = fullDateFormatted)

                if (transaction.notes.isNotBlank()) {
                    DetailRow(label = stringResource(R.string.label_notes), value = transaction.notes)
                }

                // Attached Receipt Preview Card (if receipt image was saved)
                if (!transaction.receiptPath.isNullOrBlank()) {
                    val receiptBitmap by produceState<Bitmap?>(initialValue = null, key1 = transaction.receiptPath) {
                        value = withContext(Dispatchers.IO) {
                            ReceiptStorageManager.loadReceiptBitmap(transaction.receiptPath, 800)
                        }
                    }
                    var isReceiptExpanded by remember { mutableStateOf(false) }
                    var showFullReceiptDialog by remember { mutableStateOf(false) }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transaction_detail_receipt_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isReceiptExpanded = !isReceiptExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PhotoCamera,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.records_attached_receipt),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = stringResource(if (isReceiptExpanded) R.string.action_collapse else R.string.action_expand),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            val bmp = receiptBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = stringResource(R.string.records_attached_receipt_photo),
                                    contentScale = if (isReceiptExpanded) ContentScale.Fit else ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (isReceiptExpanded) 280.dp else 130.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (isReceiptExpanded) {
                                                showFullReceiptDialog = true
                                            } else {
                                                isReceiptExpanded = true
                                            }
                                        }
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.records_loading_receipt),
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (showFullReceiptDialog && receiptBitmap != null) {
                        Dialog(onDismissRequest = { showFullReceiptDialog = false }) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Black,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(modifier = Modifier.padding(8.dp)) {
                                    Image(
                                        bitmap = receiptBitmap!!.asImageBitmap(),
                                        contentDescription = stringResource(R.string.records_full_receipt_photo),
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 520.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    IconButton(
                                        onClick = { showFullReceiptDialog = false },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(R.string.records_close_full_receipt),
                                            tint = PureWhite
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!transaction.rawSharedText.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            stringResource(R.string.records_original_source_text),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            transaction.rawSharedText,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = financeColors.expense)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_delete), fontSize = 12.sp)
                }
                Button(
                    onClick = onEdit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_edit), fontSize = 12.sp, color = PureWhite)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(100.dp)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.End
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeableTransactionRow(
    item: TransactionEntity,
    baseCurrency: String,
    currencySymbol: String,
    accountMap: Map<Long, AccountEntity>,
    onOpenDetail: () -> Unit,
    onEdit: () -> Unit,
    onSwipeDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnEdit by rememberUpdatedState(onEdit)
    val latestOnSwipeDelete by rememberUpdatedState(onSwipeDelete)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { targetValue ->
            when (targetValue) {
                SwipeToDismissBoxValue.EndToStart -> {
                    latestOnSwipeDelete()
                    false
                }
                SwipeToDismissBoxValue.StartToEnd -> {
                    latestOnEdit()
                    false
                }
                SwipeToDismissBoxValue.Settled -> false
            }
        }
    )

    LaunchedEffect(item.id, dismissState.currentValue) {
        if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        modifier = modifier,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val bgColor = when (direction) {
                SwipeToDismissBoxValue.EndToStart -> Color(0xFFDC2626)
                SwipeToDismissBoxValue.StartToEnd -> Color(0xFF0284C7)
                else -> Color.Transparent
            }
            val alignment = when (direction) {
                SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
                SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                else -> Alignment.Center
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(horizontal = 18.dp),
                contentAlignment = alignment
            ) {
                when (direction) {
                    SwipeToDismissBoxValue.EndToStart -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.action_delete),
                                color = PureWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.records_delete_tx_cd),
                                tint = PureWhite,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    SwipeToDismissBoxValue.StartToEnd -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.records_edit_dialog_title),
                                tint = PureWhite,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_edit),
                                color = PureWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                    else -> {}
                }
            }
        },
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                TransactionRowItem(
                    item = item,
                    baseCurrency = baseCurrency,
                    currencySymbol = currencySymbol,
                    accountMap = accountMap,
                    onOpenDetail = onOpenDetail,
                    onEdit = onEdit
                )
            }
        }
    )
}

@Composable
fun TransactionRowItem(
    item: TransactionEntity,
    baseCurrency: String,
    currencySymbol: String,
    accountMap: Map<Long, AccountEntity>,
    onOpenDetail: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val financeColors = LocalFinanceColors.current
    val isIncome = item.type.equals("INCOME", ignoreCase = true)
    val isTransfer = item.type.equals("TRANSFER", ignoreCase = true) ||
            item.type in listOf("INVESTMENT", "SAVINGS_TRANSFER", "GOAL_CONTRIBUTION")
    val convertedAmount = CurrencyService.convert(item.amount, item.currency, baseCurrency)
    val formattedAmount = if (convertedAmount % 1.0 == 0.0) {
        "$currencySymbol${String.format(Locale.US, "%,.0f", convertedAmount)}/="
    } else {
        "$currencySymbol${String.format(Locale.US, "%,.2f", convertedAmount)}"
    }

    val defaultAccountLabel = stringResource(R.string.label_account)
    val accountText = when {
        item.fromAccountId != null && item.toAccountId != null -> "${accountMap[item.fromAccountId]?.name ?: defaultAccountLabel} → ${accountMap[item.toAccountId]?.name ?: defaultAccountLabel}"
        item.toAccountId != null && item.type.equals("INCOME", ignoreCase = true) -> accountMap[item.toAccountId]?.name ?: defaultAccountLabel
        item.fromAccountId != null -> accountMap[item.fromAccountId]?.name ?: defaultAccountLabel
        item.toAccountId != null -> accountMap[item.toAccountId]?.name ?: defaultAccountLabel
        item.notes.isNotBlank() -> item.notes
        else -> defaultAccountLabel
    }
    val displayTitle = localizedTxTitle(item, accountMap)
    val displayType = localizedTxTypeLabel(item.type)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable { onOpenDetail() }
            .testTag("transaction_item_${item.id}"),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val itemColor = ChartColorPalettes.getColorForTransaction(
                category = item.category,
                subcategory = item.subcategory,
                isIncome = isIncome
            )

            // Category & Subcategory Color Accent Indicator
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(itemColor)
            )

            Spacer(modifier = Modifier.width(8.dp))

            // Column 1: Category & Subcategory
            Column(
                modifier = Modifier.widthIn(min = 84.dp, max = 104.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = item.category,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.subcategory.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .background(itemColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = if (item.subcategory.isNotBlank()) item.subcategory else displayType,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Column 2: Title & Account / Notes
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isAutoParsed) {
                        Spacer(modifier = Modifier.width(6.dp))
                        val isRed = item.needsCheck
                        val badgeBg = if (isRed) financeColors.expenseContainer else financeColors.positiveContainer
                        val badgeTint = if (isRed) financeColors.expense else financeColors.positive
                        Surface(
                            color = badgeBg,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(0.8.dp, badgeTint.copy(alpha = 0.8f)),
                            modifier = Modifier.clickable { onEdit() }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = if (isRed) Icons.Default.Flag else Icons.Default.Bolt,
                                    contentDescription = stringResource(if (isRed) R.string.label_needs_check else R.string.label_auto_verified),
                                    tint = badgeTint,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = accountText,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Column 3: Amount (Adaptive semantic colors in Light & Dark Mode)
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = formattedAmount,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        isIncome -> financeColors.income
                        isTransfer -> financeColors.transfer
                        else -> financeColors.expense
                    },
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        thickness = 0.5.dp
    )
}

@Composable
fun MonthlyBreakdownList(
    year: Int,
    transactions: List<TransactionEntity>,
    baseCurrency: String,
    currencySymbol: String,
    onSelectMonth: (Int) -> Unit
) {
    val financeColors = LocalFinanceColors.current
    val currentLanguage by LanguageService.currentLanguage.collectAsState()
    val monthNames = remember(currentLanguage) {
        val locale = if (currentLanguage == AppLanguage.SWAHILI) Locale.forLanguageTag("sw-TZ") else Locale.US
        val fmt = SimpleDateFormat("MMM", locale)
        val c = Calendar.getInstance()
        (0..11).map { mIdx ->
            c.set(2026, mIdx, 15)
            fmt.format(c.time)
        }
    }

    val monthsData = remember(year, transactions, baseCurrency, monthNames) {
        val nowCal = Calendar.getInstance()
        val currentYear = nowCal.get(Calendar.YEAR)
        val currentMonth = nowCal.get(Calendar.MONTH)

        (0..11).map { monthIdx ->
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, monthIdx)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startMillis = cal.timeInMillis
            val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
            cal.set(Calendar.DAY_OF_MONTH, maxDay)
            cal.set(Calendar.HOUR_OF_DAY, 23)
            cal.set(Calendar.MINUTE, 59)
            cal.set(Calendar.SECOND, 59)
            cal.set(Calendar.MILLISECOND, 999)
            val endMillis = cal.timeInMillis

            val monthTxs = transactions.filter { it.dateMillis in startMillis..endMillis }
            val income = monthTxs.filter { it.type.equals("INCOME", ignoreCase = true) }
                .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            val expense = monthTxs.filter {
                !it.type.equals("INCOME", ignoreCase = true) &&
                !it.type.equals("TRANSFER", ignoreCase = true) &&
                it.type !in listOf("INVESTMENT", "SAVINGS_TRANSFER", "GOAL_CONTRIBUTION")
            }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            val net = income - expense

            MonthSummaryItem(
                monthIndex = monthIdx,
                monthName = monthNames[monthIdx],
                dateRange = "",
                income = income,
                expense = expense,
                net = net,
                count = monthTxs.size
            )
        }.filter { item ->
            val isFutureMonth = (year > currentYear) || (year == currentYear && item.monthIndex > currentMonth)
            if (isFutureMonth) {
                item.count > 0
            } else {
                true
            }
        }.reversed()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(monthsData, key = { it.monthIndex }) { item ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectMonth(item.monthIndex) }
                    .testTag("month_item_${item.monthIndex}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.monthName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Column(horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$currencySymbol${String.format(Locale.US, "%,.0f", item.income)}/=",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = financeColors.income,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "$currencySymbol${String.format(Locale.US, "%,.0f", item.expense)}/=",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = financeColors.expense,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.records_cal_net, "$currencySymbol${String.format(Locale.US, "%,.0f", item.net)}/="),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (item.net >= 0) financeColors.positive else financeColors.expense,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        item {
            Spacer(modifier = Modifier.height(16.dp))
            GracedFooter()
        }
    }
}

data class MonthSummaryItem(
    val monthIndex: Int,
    val monthName: String,
    val dateRange: String,
    val income: Double,
    val expense: Double,
    val net: Double,
    val count: Int
)

@Composable
fun CalendarViewContent(
    calendarMonthCal: Calendar,
    selectedDay: Int,
    onSelectDay: (Int) -> Unit,
    monthTransactions: List<TransactionEntity>,
    baseCurrency: String,
    currencySymbol: String,
    accountMap: Map<Long, AccountEntity>,
    onOpenDetail: (TransactionEntity) -> Unit,
    onEdit: (TransactionEntity) -> Unit,
    onAddForDate: (Long) -> Unit,
    onSwipeDelete: ((TransactionEntity) -> Unit)? = null
) {
    val financeColors = LocalFinanceColors.current
    val currentLanguage by LanguageService.currentLanguage.collectAsState()
    val year = calendarMonthCal.get(Calendar.YEAR)
    val month = calendarMonthCal.get(Calendar.MONTH)
    val maxDays = calendarMonthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val firstDayOfWeek = (calendarMonthCal.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, 1)
    }.get(Calendar.DAY_OF_WEEK) // 1 = Sunday, 2 = Monday, etc.

    val emptyPrefixDays = firstDayOfWeek - 1

    val safeSelectedDay = selectedDay.coerceIn(1, maxDays)

    val dayTxsMap = remember(monthTransactions, year, month) {
        val c = Calendar.getInstance()
        monthTransactions.groupBy { tx ->
            c.timeInMillis = tx.dateMillis
            c.get(Calendar.DAY_OF_MONTH)
        }
    }

    val selectedDayTxs = dayTxsMap[safeSelectedDay] ?: emptyList()
    val selectedDayCal = remember(year, month, safeSelectedDay) {
        Calendar.getInstance().apply {
            set(year, month, safeSelectedDay, 12, 0, 0)
        }
    }
    val selectedDayTitle = remember(selectedDayCal, currentLanguage) {
        LanguageService.formatLocalizedDate(selectedDayCal.timeInMillis, "EEEE, dd MMMM yyyy", currentLanguage)
    }
    val weekdayHeaders = remember(currentLanguage) {
        val locale = if (currentLanguage == AppLanguage.SWAHILI) Locale.forLanguageTag("sw-TZ") else Locale.US
        val fmt = SimpleDateFormat("EEE", locale)
        // 2026-01-04 is a Sunday
        val c = Calendar.getInstance()
        (0..6).map { offset ->
            c.set(2026, Calendar.JANUARY, 4 + offset, 12, 0, 0)
            fmt.format(c.time).uppercase(locale)
        }
    }

    val selectedDayIncome = selectedDayTxs.filter { it.type.equals("INCOME", ignoreCase = true) }
        .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
    val selectedDayExpense = selectedDayTxs.filter {
        !it.type.equals("INCOME", ignoreCase = true) &&
        !it.type.equals("TRANSFER", ignoreCase = true) &&
        it.type !in listOf("INVESTMENT", "SAVINGS_TRANSFER", "GOAL_CONTRIBUTION")
    }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, top = 6.dp, end = 14.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Calendar Grid Surface
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    // Days of week row
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        weekdayHeaders.forEachIndexed { idx, dayName ->
                            Text(
                                text = dayName,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = when (idx) {
                                    0 -> financeColors.expense
                                    6 -> financeColors.income
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(4.dp))

                    // Grid days
                    val totalCells = emptyPrefixDays + maxDays
                    val totalRows = (totalCells + 6) / 7

                    for (row in 0 until totalRows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            for (col in 0..6) {
                                val cellIdx = row * 7 + col
                                val dayNum = cellIdx - emptyPrefixDays + 1
                                if (dayNum in 1..maxDays) {
                                    val isSelected = dayNum == safeSelectedDay
                                    val hasTxs = dayTxsMap.containsKey(dayNum)
                                    val dayTxs = dayTxsMap[dayNum] ?: emptyList()
                                    val hasIncome = dayTxs.any { it.type.equals("INCOME", ignoreCase = true) }
                                    val hasExpense = dayTxs.any { !it.type.equals("INCOME", ignoreCase = true) }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .padding(2.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isSelected) ForestGreenPrimary else Color.Transparent
                                            )
                                            .clickable { onSelectDay(dayNum) }
                                            .testTag("calendar_day_$dayNum"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = "$dayNum",
                                                fontSize = 12.sp,
                                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                                color = if (isSelected) PureWhite else when (col) {
                                                    0 -> financeColors.expense
                                                    6 -> financeColors.income
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                }
                                            )
                                            if (hasTxs) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                    modifier = Modifier.padding(top = 2.dp)
                                                ) {
                                                    if (hasIncome) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(4.dp)
                                                                .background(
                                                                    if (isSelected) PureWhite else financeColors.income,
                                                                    CircleShape
                                                                )
                                                        )
                                                    }
                                                    if (hasExpense) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(4.dp)
                                                                .background(
                                                                    if (isSelected) WarningAmberLightText else financeColors.expense,
                                                                    CircleShape
                                                                )
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f).height(44.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Selected Day Details Header (DarkNavySurface with high-contrast dark-surface ink)
        item {
            Surface(
                color = DarkNavySurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DarkNavyBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(
                            text = selectedDayTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(modifier = Modifier.padding(top = 2.dp)) {
                            Text(
                                text = stringResource(R.string.records_cal_in, "$currencySymbol${String.format(Locale.US, "%,.0f", selectedDayIncome)}/="),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = IncomeBlueDarkSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.records_cal_out, "$currencySymbol${String.format(Locale.US, "%,.0f", selectedDayExpense)}/="),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ExpenseRedDarkSurface,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = { onAddForDate(selectedDayCal.timeInMillis) },
                        modifier = Modifier.size(44.dp).testTag("calendar_add_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddCircle,
                            contentDescription = stringResource(R.string.records_add_for_day),
                            tint = MintAccent,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }

        // Transactions list on selected day
        if (selectedDayTxs.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.EventBusy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.records_no_records_date),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { onAddForDate(selectedDayCal.timeInMillis) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.records_add_record_for_day), fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            items(selectedDayTxs, key = { it.id }) { item ->
                if (onSwipeDelete != null) {
                    SwipeableTransactionRow(
                        item = item,
                        baseCurrency = baseCurrency,
                        currencySymbol = currencySymbol,
                        accountMap = accountMap,
                        onOpenDetail = { onOpenDetail(item) },
                        onEdit = { onEdit(item) },
                        onSwipeDelete = { onSwipeDelete(item) }
                    )
                } else {
                    TransactionRowItem(
                        item = item,
                        baseCurrency = baseCurrency,
                        currencySymbol = currencySymbol,
                        accountMap = accountMap,
                        onOpenDetail = { onOpenDetail(item) },
                        onEdit = { onEdit(item) }
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(12.dp))
            GracedFooter()
        }
    }
}

@Composable
fun AccountsPeriodTransactionsContent(
    accounts: List<AccountEntity>,
    selectedAccountId: Long?,
    transactions: List<TransactionEntity>,
    baseCurrency: String,
    currencySymbol: String,
    accountMap: Map<Long, AccountEntity>,
    onOpenDetail: (TransactionEntity) -> Unit,
    onEdit: (TransactionEntity) -> Unit,
    onSelectAccountForDetail: (AccountEntity) -> Unit,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    val financeColors = LocalFinanceColors.current
    val displayAccounts = if (selectedAccountId != null) {
        accounts.filter { it.id == selectedAccountId }
    } else {
        accounts
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Quick button to open Net Worth & Stats
        item {
            Surface(
                color = DarkNavySurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DarkNavyBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenStats() }
                    .testTag("accounts_net_worth_button")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = MintAccent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(stringResource(R.string.records_net_worth_title), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = PureWhite, maxLines = 2)
                            Text(stringResource(R.string.records_net_worth_sub), fontSize = 11.sp, color = SlateGrey300, maxLines = 2)
                        }
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = SlateGrey300)
                }
            }
        }

        displayAccounts.forEach { acc ->
            val accTxs = transactions.filter { it.fromAccountId == acc.id || it.toAccountId == acc.id }
            val accInflow = accTxs.filter { it.type.equals("INCOME", ignoreCase = true) || it.toAccountId == acc.id }
                .sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
            val accOutflow = accTxs.filter {
                !it.type.equals("INCOME", ignoreCase = true) &&
                (it.fromAccountId == acc.id || it.toAccountId == null)
            }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }

            item(key = "acc_card_${acc.id}") {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectAccountForDetail(acc) }
                        .testTag("account_card_${acc.id}")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .background(
                                            runCatching {
                                                Color(android.graphics.Color.parseColor(acc.colorHex.ifBlank { "#10B981" }))
                                            }.getOrDefault(ForestGreenPrimary),
                                            CircleShape
                                        )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    acc.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = acc.type,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "$currencySymbol${String.format(Locale.US, "%,.0f", acc.currentBalance)}/=",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = if (acc.currentBalance >= 0) MaterialTheme.colorScheme.onSurface else financeColors.expense
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.records_period_inflow, "$currencySymbol${String.format(Locale.US, "%,.0f", accInflow)}/="),
                                fontSize = 11.sp,
                                color = financeColors.income,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.records_period_outflow, "$currencySymbol${String.format(Locale.US, "%,.0f", accOutflow)}/="),
                                fontSize = 11.sp,
                                color = financeColors.expense,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (accTxs.isNotEmpty()) {
                items(accTxs, key = { "acc_tx_${acc.id}_${it.id}" }) { tx ->
                    TransactionRowItem(
                        item = tx,
                        baseCurrency = baseCurrency,
                        currencySymbol = currencySymbol,
                        accountMap = accountMap,
                        onOpenDetail = { onOpenDetail(tx) },
                        onEdit = { onEdit(tx) }
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
            GracedFooter()
        }
    }
}
