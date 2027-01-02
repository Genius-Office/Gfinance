package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AccountEntity
import com.example.data.local.TransactionEntity
import com.example.domain.AnalyticsPeriodKind
import com.example.domain.AppLanguage
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.ui.FinanceViewModel
import com.example.ui.components.ComprehensiveEntryDialog
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDetailScreen(
    account: AccountEntity,
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    onOpenStats: (AccountEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    DisposableEffect(Unit) {
        viewModel.setDetailedFinancialPageActive(true)
        onDispose {
            viewModel.setDetailedFinancialPageActive(false)
        }
    }

    val transactions by viewModel.transactions.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val analyticsPeriod by viewModel.analyticsPeriodState.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()
    val latestAccount = remember(accounts, account.id) {
        accounts.find { it.id == account.id } ?: account
    }

    val dateLocale = remember(currentLanguage) {
        if (currentLanguage == AppLanguage.SWAHILI) Locale.forLanguageTag("sw-TZ") else Locale.US
    }
    val dateGroupFormat = remember(dateLocale) { SimpleDateFormat("dd EEE MM.yyyy", dateLocale) }
    val detailDateFormat = remember(dateLocale) { SimpleDateFormat("dd MMM yyyy, hh:mm a", dateLocale) }

    var showAddTxDialog by remember { mutableStateOf(false) }
    var showEditAccountDialog by remember { mutableStateOf(false) }
    var selectedTxForDetail by remember { mutableStateOf<TransactionEntity?>(null) }

    val (periodStartMillis, periodEndMillis) = remember(analyticsPeriod) { analyticsPeriod.resolveBounds() }
    val periodDisplayTitle = remember(analyticsPeriod, currentLanguage) {
        when (analyticsPeriod.kind) {
            AnalyticsPeriodKind.DAY -> LanguageService.formatLocalizedDate(periodStartMillis, "d MMM yyyy", currentLanguage)
            AnalyticsPeriodKind.WEEK -> "${LanguageService.formatLocalizedDate(periodStartMillis, "d MMM yyyy", currentLanguage)} – ${LanguageService.formatLocalizedDate(periodEndMillis, "d MMM yyyy", currentLanguage)}"
            AnalyticsPeriodKind.MONTH -> LanguageService.formatLocalizedDate(periodStartMillis, "MMMM yyyy", currentLanguage)
            AnalyticsPeriodKind.LAST_3_MONTHS, AnalyticsPeriodKind.CUSTOM -> "${LanguageService.formatLocalizedDate(periodStartMillis, "d MMM yyyy", currentLanguage)} – ${LanguageService.formatLocalizedDate(periodEndMillis, "d MMM yyyy", currentLanguage)}"
            AnalyticsPeriodKind.YEAR -> LanguageService.formatLocalizedDate(periodStartMillis, "yyyy", currentLanguage)
        }
    }
    val periodBannerText = run {
        val startStr = LanguageService.formatLocalizedDate(periodStartMillis, "d MMM yyyy", currentLanguage)
        val endStr = LanguageService.formatLocalizedDate(periodEndMillis, "d MMM yyyy", currentLanguage)
        when (analyticsPeriod.kind) {
            AnalyticsPeriodKind.DAY -> "${stringResource(R.string.label_daily)}: $startStr"
            AnalyticsPeriodKind.WEEK -> "${stringResource(R.string.label_weekly)}: $startStr – $endStr"
            AnalyticsPeriodKind.MONTH -> "${LanguageService.formatLocalizedDate(periodStartMillis, "MMMM yyyy", currentLanguage)}: $startStr – $endStr"
            AnalyticsPeriodKind.LAST_3_MONTHS -> "3M: $startStr – $endStr"
            AnalyticsPeriodKind.YEAR -> "${stringResource(R.string.label_year)} ${LanguageService.formatLocalizedDate(periodStartMillis, "yyyy", currentLanguage)}: $startStr – $endStr"
            AnalyticsPeriodKind.CUSTOM -> "${stringResource(R.string.label_custom)}: $startStr – $endStr"
        }
    }

    // Filter transactions associated with this account using shared analyticsPeriod (never switches periods when empty!)
    val accountTransactions = remember(transactions, latestAccount, analyticsPeriod) {
        analyticsPeriod.filterTransactions(
            transactions = transactions,
            overrideAccountId = latestAccount.id,
            overrideTypeFilter = null
        ).sortedByDescending { it.dateMillis }
    }

    // Metrics for statement (converted to latestAccount.currency)
    val depositTotal = remember(accountTransactions, latestAccount) {
        accountTransactions.filter {
            (it.type.equals("INCOME", ignoreCase = true) && (it.toAccountId == latestAccount.id || (it.toAccountId == null && it.fromAccountId == latestAccount.id))) ||
            (it.type.equals("TRANSFER", ignoreCase = true) && it.toAccountId == latestAccount.id)
        }.sumOf { CurrencyService.convert(it.amount, it.currency, latestAccount.currency) }
    }
    val withdrawalTotal = remember(accountTransactions, latestAccount) {
        accountTransactions.filter {
            (it.type.equals("EXPENSE", ignoreCase = true) && (it.fromAccountId == latestAccount.id || (it.fromAccountId == null && it.toAccountId == latestAccount.id))) ||
            (it.type.equals("TRANSFER", ignoreCase = true) && it.fromAccountId == latestAccount.id)
        }.sumOf {
            val rawOutflow = it.amount + (if (it.fromAccountId == latestAccount.id) it.transferRateOrFee else 0.0)
            CurrencyService.convert(rawOutflow, it.currency, latestAccount.currency)
        }
    }
    val netTotal = depositTotal - withdrawalTotal

    // Group transactions by date
    val groupedByDate = remember(accountTransactions, dateGroupFormat) {
        accountTransactions.groupBy { tx ->
            dateGroupFormat.format(Date(tx.dateMillis))
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0.dp),
                title = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = latestAccount.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        )

                        // Period switcher synced with shared analyticsPeriodState
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.stepAnalyticsPeriod(-1) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = stringResource(R.string.acc_detail_prev_period), tint = Color.LightGray)
                            }
                            Text(
                                text = periodDisplayTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                            IconButton(
                                onClick = { viewModel.stepAnalyticsPeriod(1) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.acc_detail_next_period), tint = Color.LightGray)
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkNavyBackground
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddTxDialog = true },
                containerColor = Color(0xFFEF5350), // Coral Red '+' matching Page 5 screenshot
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.testTag("account_add_tx_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.acc_detail_add_tx), modifier = Modifier.size(28.dp))
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(DarkNavyBackground)
                .testTag("account_detail_screen"),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Active Period Banner + Period Switcher synced with shared analyticsPeriodState
            item(key = "account_detail_period_banner") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = Color(0xFF1F2A38),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("account_detail_period_banner")
                    ) {
                        Text(
                            text = periodBannerText,
                            color = MintAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        listOf(
                            AnalyticsPeriodKind.DAY to stringResource(R.string.label_daily),
                            AnalyticsPeriodKind.WEEK to stringResource(R.string.label_weekly),
                            AnalyticsPeriodKind.MONTH to stringResource(R.string.label_month),
                            AnalyticsPeriodKind.LAST_3_MONTHS to "3M",
                            AnalyticsPeriodKind.YEAR to stringResource(R.string.label_year)
                        ).forEach { (kind, label) ->
                            val isSelected = analyticsPeriod.kind == kind
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clickable { viewModel.setAnalyticsPeriodKind(kind) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else SlateGrey400,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 12.5.sp
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .width(28.dp)
                                            .height(2.5.dp)
                                            .background(Color(0xFFEF5350), RoundedCornerShape(2.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Account Overview & Status Header Card
            item {
                Surface(
                    color = DarkNavySurface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = latestAccount.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = ForestGreenPrimary.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = latestAccount.group,
                                            color = MintAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .widthIn(max = 110.dp)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.acc_detail_current_balance),
                                    fontSize = 11.5.sp,
                                    color = SlateGrey400
                                )
                                Text(
                                    text = CurrencyService.formatDisplayAmount(latestAccount.currentBalance, latestAccount.currency, withSuffixSlashEquals = true),
                                    color = if (latestAccount.currentBalance > 0) Color(0xFF64B5F6) else if (latestAccount.currentBalance < 0) Color(0xFFEF9A9A) else Color.White,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(onClick = { onOpenStats(latestAccount) }) {
                                    Icon(Icons.Default.BarChart, contentDescription = stringResource(R.string.acc_detail_stats_cd), tint = MintAccent)
                                }
                                IconButton(onClick = { showEditAccountDialog = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.acc_detail_edit_cd), tint = Color.LightGray)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.8.dp)
                        Spacer(modifier = Modifier.height(10.dp))

                        // Quick Toggles for Asset Contribution & Visibility (Requirements 9 & 10)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.accounts_include_assets),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                Text(
                                    text = stringResource(
                                        if (!latestAccount.isExcludedFromWealth) R.string.accounts_include_assets_sub
                                        else R.string.accounts_excluded_badge
                                    ),
                                    fontSize = 10.5.sp,
                                    color = SlateGrey400
                                )
                            }
                            Switch(
                                checked = !latestAccount.isExcludedFromWealth,
                                onCheckedChange = { isIncluded ->
                                    viewModel.updateAccount(latestAccount.copy(isExcludedFromWealth = !isIncluded))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = PureWhite,
                                    checkedTrackColor = ForestGreenPrimary
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(
                                        if (!latestAccount.isHidden) R.string.acc_detail_show_overview
                                        else R.string.accounts_is_hidden
                                    ),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                Text(
                                    text = stringResource(
                                        if (!latestAccount.isHidden) R.string.acc_detail_visible_sub
                                        else R.string.accounts_tap_unhide
                                    ),
                                    fontSize = 10.5.sp,
                                    color = SlateGrey400
                                )
                            }
                            Switch(
                                checked = !latestAccount.isHidden,
                                onCheckedChange = { isVisible ->
                                    viewModel.updateAccount(latestAccount.copy(isHidden = !isVisible))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = PureWhite,
                                    checkedTrackColor = ForestGreenPrimary
                                )
                            )
                        }
                    }
                }
            }

            // Statement Date Range + Action Icons
            item {
                Surface(
                    color = DarkNavySurface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(stringResource(R.string.acc_detail_activity_statement), fontSize = 11.sp, color = SlateGrey400)
                                Text(stringResource(R.string.acc_detail_horizon_breakdown), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 2)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 4 Metrics: Inflows (Deposit) | Outflows (Withdrawal) | Net | Balance
                        val useSlashSuffix = CurrencyService.isTshCurrency(latestAccount.currency)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.acc_detail_inflows), color = SlateGrey400, fontSize = 10.5.sp, maxLines = 2, textAlign = TextAlign.Center)
                                Text(
                                    CurrencyService.formatDisplayAmount(depositTotal, latestAccount.currency, withSuffixSlashEquals = useSlashSuffix),
                                    color = Color(0xFF90CAF9),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.acc_detail_outflows), color = SlateGrey400, fontSize = 10.5.sp, maxLines = 2, textAlign = TextAlign.Center)
                                Text(
                                    CurrencyService.formatDisplayAmount(withdrawalTotal, latestAccount.currency, withSuffixSlashEquals = useSlashSuffix),
                                    color = Color(0xFFEF9A9A),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.label_net_cash_flow), color = SlateGrey400, fontSize = 10.5.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${if (netTotal < 0) "-" else ""}${CurrencyService.formatDisplayAmount(Math.abs(netTotal), latestAccount.currency, withSuffixSlashEquals = useSlashSuffix)}",
                                    color = if (netTotal >= 0) Color(0xFF90CAF9) else Color(0xFFEF9A9A),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.label_balance), color = SlateGrey400, fontSize = 10.5.sp, maxLines = 2, textAlign = TextAlign.Center)
                                Text(
                                    CurrencyService.formatDisplayAmount(latestAccount.currentBalance, latestAccount.currency, withSuffixSlashEquals = useSlashSuffix),
                                    color = if (latestAccount.currentBalance > 0) Color(0xFF64B5F6) else Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Grouped Transactions List
            if (groupedByDate.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(stringResource(R.string.acc_detail_no_entries), color = SlateGrey400, fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                }
            } else {
                groupedByDate.forEach { (dateStr, entries) ->
                    item(key = "acc_date_header_$dateStr") {
                        // Date Header bar: Day | Date | Total Income / Expense (converted)
                        val dayDeposit = entries.filter {
                            (it.type.equals("INCOME", ignoreCase = true) && (it.toAccountId == latestAccount.id || (it.toAccountId == null && it.fromAccountId == latestAccount.id))) ||
                            (it.type.equals("TRANSFER", ignoreCase = true) && it.toAccountId == latestAccount.id)
                        }.sumOf { CurrencyService.convert(it.amount, it.currency, latestAccount.currency) }
                        val dayWithdrawal = entries.filter {
                            (it.type.equals("EXPENSE", ignoreCase = true) && (it.fromAccountId == latestAccount.id || (it.fromAccountId == null && it.toAccountId == latestAccount.id))) ||
                            (it.type.equals("TRANSFER", ignoreCase = true) && it.fromAccountId == latestAccount.id)
                        }.sumOf {
                            val raw = it.amount + (if (it.fromAccountId == latestAccount.id) it.transferRateOrFee else 0.0)
                            CurrencyService.convert(raw, it.currency, latestAccount.currency)
                        }
                        val useSlashSuffix = CurrencyService.isTshCurrency(latestAccount.currency)

                        Surface(
                            color = DarkNavySurface,
                            shape = RoundedCornerShape(8.dp),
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
                                    text = dateStr,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        CurrencyService.formatDisplayAmount(dayDeposit, latestAccount.currency, withSuffixSlashEquals = useSlashSuffix),
                                        color = Color(0xFF90CAF9),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        CurrencyService.formatDisplayAmount(dayWithdrawal, latestAccount.currency, withSuffixSlashEquals = useSlashSuffix),
                                        color = Color(0xFFEF9A9A),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    items(entries, key = { it.id }) { tx ->
                        Surface(
                            color = DarkNavyCard,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clickable { selectedTxForDetail = tx }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = tx.category,
                                            color = Color.LightGray,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (tx.notes.contains("Balance", ignoreCase = true)) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = tx.notes.substringAfter("(").substringBefore(")").let { if (it.isNotBlank()) "($it)" else "" },
                                                color = Color(0xFF81C784),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    val rowTitle = if (
                                        tx.type.equals("TRANSFER", ignoreCase = true) &&
                                        (tx.title.startsWith("Transfer:", ignoreCase = true) || tx.title.startsWith("Hamisha", ignoreCase = true))
                                    ) {
                                        val fromA = tx.fromAccountId?.let { id -> accounts.find { it.id == id } }
                                        val toA = tx.toAccountId?.let { id -> accounts.find { it.id == id } }
                                        if (fromA != null && toA != null) stringResource(R.string.label_transfer_title, fromA.name, toA.name)
                                        else tx.title
                                    } else {
                                        tx.title
                                    }
                                    Text(
                                        text = rowTitle,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                val isDeposit = (tx.type.equals("INCOME", ignoreCase = true) && (tx.toAccountId == latestAccount.id || (tx.toAccountId == null && tx.fromAccountId == latestAccount.id))) ||
                                        (tx.type.equals("TRANSFER", ignoreCase = true) && tx.toAccountId == latestAccount.id)
                                val amountPrefix = if (isDeposit) "+" else "-"
                                Text(
                                    text = "$amountPrefix${CurrencyService.formatDisplayAmount(tx.amount, tx.currency, withSuffixSlashEquals = CurrencyService.isTshCurrency(tx.currency))}",
                                    color = if (isDeposit) Color(0xFF90CAF9) else Color(0xFFEF9A9A),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddTxDialog) {
        ComprehensiveEntryDialog(
            viewModel = viewModel,
            initialType = "EXPENSE",
            initialAccountId = latestAccount.id,
            onDismiss = { showAddTxDialog = false }
        )
    }

    // Transaction Detail Dialog when tapping a statement row
    selectedTxForDetail?.let { tx ->
        val fromAccName = accounts.find { it.id == tx.fromAccountId }?.name
        val toAccName = accounts.find { it.id == tx.toAccountId }?.name
        val detailDisplayTitle = if (
            tx.type.equals("TRANSFER", ignoreCase = true) &&
            fromAccName != null && toAccName != null &&
            (tx.title.startsWith("Transfer:", ignoreCase = true) || tx.title.startsWith("Hamisha", ignoreCase = true))
        ) {
            stringResource(R.string.label_transfer_title, fromAccName, toAccName)
        } else {
            tx.title.ifBlank { tx.category }
        }
        val txTypeLabel = when {
            tx.type.equals("INCOME", ignoreCase = true) -> stringResource(R.string.type_income)
            tx.type.equals("TRANSFER", ignoreCase = true) -> stringResource(R.string.type_transfer)
            else -> stringResource(R.string.type_expense)
        }
        AlertDialog(
            onDismissRequest = { selectedTxForDetail = null },
            title = {
                Text(
                    text = detailDisplayTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "$txTypeLabel • ${CurrencyService.format(tx.amount, tx.currency)}",
                        fontWeight = FontWeight.Bold,
                        color = if (tx.type.equals("INCOME", ignoreCase = true)) ForestGreenPrimary else ExpenseRed,
                        fontSize = 15.sp
                    )
                    HorizontalDivider()
                    Text(
                        stringResource(
                            R.string.acc_detail_category_val,
                            if (tx.subcategory.isNotBlank()) "${tx.category} • ${tx.subcategory}" else tx.category
                        ),
                        fontSize = 13.sp
                    )
                    Text(stringResource(R.string.acc_detail_date_val, detailDateFormat.format(Date(tx.dateMillis))), fontSize = 13.sp)
                    if (fromAccName != null) Text("${stringResource(R.string.label_from)}: $fromAccName", fontSize = 13.sp)
                    if (toAccName != null) Text(stringResource(R.string.acc_detail_to_acc_val, toAccName), fontSize = 13.sp)
                    if (tx.transferRateOrFee > 0.0) {
                        Text(stringResource(R.string.label_fee_amount, CurrencyService.format(tx.transferRateOrFee, tx.currency)), fontSize = 13.sp)
                    }
                    if (tx.notes.isNotBlank()) {
                        Text(stringResource(R.string.acc_detail_notes_val, tx.notes), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedTxForDetail = null }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (showEditAccountDialog) {
        var editName by remember { mutableStateOf(latestAccount.name) }
        var editBalance by remember {
            mutableStateOf(
                if (latestAccount.currentBalance % 1.0 == 0.0) {
                    String.format(Locale.US, "%.0f", latestAccount.currentBalance)
                } else {
                    String.format(Locale.US, "%.2f", latestAccount.currentBalance).trimEnd('0').trimEnd('.')
                }
            )
        }
        var isHidden by remember { mutableStateOf(latestAccount.isHidden) }
        var isExcluded by remember { mutableStateOf(latestAccount.isExcludedFromWealth) }
        var phoneNumbersCsv by remember { mutableStateOf(latestAccount.phoneNumbersCsv) }
        var accountNumbersCsv by remember { mutableStateOf(latestAccount.accountNumbersCsv) }
        var smsSenderIdsCsv by remember { mutableStateOf(latestAccount.smsSenderIdsCsv) }

        AlertDialog(
            onDismissRequest = { showEditAccountDialog = false },
            title = { Text(stringResource(R.string.acc_detail_prefs_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text(stringResource(R.string.accounts_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editBalance,
                        onValueChange = { input ->
                            val isNeg = input.startsWith("-")
                            val stripped = input.filter { it.isDigit() || it == '.' }
                            val dotIdx = stripped.indexOf('.')
                            val sanitized = if (dotIdx >= 0) {
                                stripped.substring(0, dotIdx + 1) + stripped.substring(dotIdx + 1).replace(".", "")
                            } else stripped
                            editBalance = if (isNeg) "-$sanitized" else sanitized
                        },
                        label = { Text(stringResource(R.string.acc_detail_current_balance)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider()
                    Text(stringResource(R.string.acc_detail_sms_links), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = phoneNumbersCsv,
                        onValueChange = { phoneNumbersCsv = it },
                        label = { Text(stringResource(R.string.acc_detail_phone_numbers)) },
                        placeholder = { Text(stringResource(R.string.acc_detail_phone_hint), fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = accountNumbersCsv,
                        onValueChange = { accountNumbersCsv = it },
                        label = { Text(stringResource(R.string.acc_detail_acc_numbers)) },
                        placeholder = { Text(stringResource(R.string.acc_detail_acc_numbers_hint), fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = smsSenderIdsCsv,
                        onValueChange = { smsSenderIdsCsv = it },
                        label = { Text(stringResource(R.string.acc_detail_sms_senders)) },
                        placeholder = { Text(stringResource(R.string.acc_detail_sms_senders_hint), fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.accounts_is_hidden), fontSize = 13.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Switch(checked = isHidden, onCheckedChange = { isHidden = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.accounts_include_assets), fontSize = 13.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Switch(checked = !isExcluded, onCheckedChange = { isExcluded = !it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val bal = editBalance.toDoubleOrNull() ?: latestAccount.currentBalance
                    viewModel.updateAccount(
                        latestAccount.copy(
                            name = editName.trim().ifBlank { latestAccount.name },
                            currentBalance = bal,
                            isHidden = isHidden,
                            isExcludedFromWealth = isExcluded,
                            phoneNumbersCsv = phoneNumbersCsv.trim(),
                            accountNumbersCsv = accountNumbersCsv.trim(),
                            smsSenderIdsCsv = smsSenderIdsCsv.trim()
                        )
                    )
                    showEditAccountDialog = false
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditAccountDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
