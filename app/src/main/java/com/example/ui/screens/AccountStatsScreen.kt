package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AccountEntity
import com.example.domain.CurrencyService
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

data class MonthFinanceStat(
    val monthLabel: String,
    val monthIndex: Int,
    val income: Double,
    val expenses: Double,
    val netBalance: Double
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountStatsScreen(
    account: AccountEntity?,
    viewModel: FinanceViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }
    val coroutineScope = rememberCoroutineScope()
    val transactions by viewModel.transactions.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val isAnimationsEnabled by viewModel.isAnimationsEnabled.collectAsState()
    val density = LocalDensity.current
    val pxPerMonth = with(density) { 76.dp.toPx() }
    val leadOffsetPx = with(density) { 60.dp.toPx() }

    val liveAccount = remember(accounts, account?.id) {
        account?.let { target -> accounts.find { it.id == target.id } ?: target }
    }

    val calendar = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
    var selectedMonthYear by remember { mutableStateOf(calendar.clone() as Calendar) }
    val monthYearFormat = remember { SimpleDateFormat("MMM yyyy", Locale.US) }
    val selectedYear = selectedMonthYear.get(Calendar.YEAR)
    val nowMonthIndex = remember { Calendar.getInstance().get(Calendar.MONTH) }

    // Multi-month data: Jan to Dec for selectedYear (12 months timeline for comprehensive x-axis analysis)
    val monthsConfig = remember {
        listOf(
            0 to "Jan",
            1 to "Feb",
            2 to "Mar",
            3 to "Apr",
            4 to "May",
            5 to "Jun",
            6 to "Jul",
            7 to "Aug",
            8 to "Sept",
            9 to "Oct",
            10 to "Nov",
            11 to "Dec"
        )
    }

    val statsList = remember(transactions, liveAccount, baseCurrency, selectedYear) {
        val txCal = Calendar.getInstance()
        monthsConfig.map { (mIdx, mName) ->
            val monthTx = transactions.filter { tx ->
                txCal.timeInMillis = tx.dateMillis
                val matchMonth = txCal.get(Calendar.YEAR) == selectedYear && txCal.get(Calendar.MONTH) == mIdx
                val matchAcc = if (liveAccount == null) true
                else tx.fromAccountId == liveAccount.id || tx.toAccountId == liveAccount.id
                matchMonth && matchAcc
            }

            val inc = monthTx.filter {
                (it.type.equals("INCOME", ignoreCase = true) && (liveAccount == null || it.toAccountId == liveAccount.id || (it.toAccountId == null && it.fromAccountId == liveAccount.id))) ||
                        (liveAccount != null && it.type.equals("TRANSFER", ignoreCase = true) && it.toAccountId == liveAccount.id)
            }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }

            val exp = monthTx.filter {
                (it.type.equals("EXPENSE", ignoreCase = true) && (liveAccount == null || it.fromAccountId == liveAccount.id || (it.fromAccountId == null && it.toAccountId == liveAccount.id))) ||
                        (liveAccount != null && it.type.equals("TRANSFER", ignoreCase = true) && it.fromAccountId == liveAccount.id) ||
                        (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true) && !it.type.equals("EXPENSE", ignoreCase = true))
            }.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }

            MonthFinanceStat(
                monthLabel = mName,
                monthIndex = mIdx,
                income = inc,
                expenses = exp,
                netBalance = inc - exp
            )
        }
    }

    val totalBalance = remember(liveAccount, accounts, baseCurrency, statsList) {
        if (liveAccount != null) {
            CurrencyService.convert(liveAccount.currentBalance, liveAccount.currency, baseCurrency)
        } else {
            accounts.filter { !it.isExcludedFromWealth }
                .sumOf { CurrencyService.convert(it.currentBalance, it.currency, baseCurrency) }
        }
    }
    val maxBarValue = remember(statsList) {
        val peak = statsList.maxOfOrNull { maxOf(it.income, it.expenses) } ?: 0.0
        if (peak <= 0.0) 10_000.0 else peak * 1.15
    }

    // Synchronized scroll state and selected point index (Requirement 13)
    val sharedScrollState = rememberScrollState()
    var selectedPointIndex by remember { mutableStateOf<Int?>(nowMonthIndex) }

    // Scroll to initial current month on mount (DP converted to pixels)
    LaunchedEffect(Unit) {
        val targetPx = (nowMonthIndex * pxPerMonth - leadOffsetPx).roundToInt().coerceAtLeast(0)
        sharedScrollState.scrollTo(targetPx)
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
                            text = if (liveAccount != null) "${liveAccount.name} Stats" else "Total Stats",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 6.dp)
                        )

                        // Month switcher: < Sept 2026 > (Synchronized context - Requirement 13)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val c = selectedMonthYear.clone() as Calendar
                                    c.add(Calendar.MONTH, -1)
                                    selectedMonthYear = c
                                    val newMonth = c.get(Calendar.MONTH)
                                    selectedPointIndex = newMonth
                                    coroutineScope.launch {
                                        val targetPx = (newMonth * pxPerMonth - leadOffsetPx).roundToInt().coerceAtLeast(0)
                                        sharedScrollState.animateScrollTo(targetPx)
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous", tint = Color.LightGray)
                            }
                            Text(
                                text = monthYearFormat.format(selectedMonthYear.time),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                            IconButton(
                                onClick = {
                                    val c = selectedMonthYear.clone() as Calendar
                                    c.add(Calendar.MONTH, 1)
                                    selectedMonthYear = c
                                    val newMonth = c.get(Calendar.MONTH)
                                    selectedPointIndex = newMonth
                                    coroutineScope.launch {
                                        val targetPx = (newMonth * pxPerMonth - leadOffsetPx).roundToInt().coerceAtLeast(0)
                                        sharedScrollState.animateScrollTo(targetPx)
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Next", tint = Color.LightGray)
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkNavyBackground
                )
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(DarkNavyBackground)
                .testTag("account_stats_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Balance Header
            item {
                Column {
                    Text(
                        text = "Balance",
                        color = SlateGrey400,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = CurrencyService.formatDisplayAmount(totalBalance, baseCurrency),
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Upper Chart: Balance Tracker Line Chart with Exact Numbers Below
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkNavySurface, RoundedCornerShape(12.dp))
                        .padding(14.dp)
                ) {
                    Text(
                        text = "Monthly Net Cash Flow Tracker ($selectedYear)",
                        color = SlateGrey300,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    MonthlyBalanceTrendChart(
                        stats = statsList,
                        baseCurrency = baseCurrency,
                        isAnimationsEnabled = isAnimationsEnabled,
                        sharedScrollState = sharedScrollState,
                        selectedPointIndex = selectedPointIndex,
                        onSelectPoint = { selectedPointIndex = it },
                        displayYear = selectedYear,
                        currentMonthIndex = nowMonthIndex,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(245.dp)
                    )
                }
            }

            // Lower Chart: Income vs Expenses Comparison Dual Bar Chart (Synchronized - Requirement 13)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkNavySurface, RoundedCornerShape(12.dp))
                        .padding(14.dp)
                ) {
                    // Legend Row
                    val activeStat = selectedPointIndex?.let { statsList.getOrNull(it) } ?: statsList.getOrNull(nowMonthIndex)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Income Legend
                        Box(modifier = Modifier.size(10.dp).background(Color(0xFF2196F3), CircleShape))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Income ${CurrencyService.formatDisplayAmount(activeStat?.income ?: 0.0, baseCurrency, withSuffixSlashEquals = true)}",
                            color = Color(0xFF90CAF9),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.width(16.dp))

                        // Expenses Legend
                        Box(modifier = Modifier.size(10.dp).background(Color(0xFFEF5350), CircleShape))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Expenses ${CurrencyService.formatDisplayAmount(activeStat?.expenses ?: 0.0, baseCurrency, withSuffixSlashEquals = true)}",
                            color = Color(0xFFEF9A9A),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    MonthlyComparisonDualBarChart(
                        stats = statsList,
                        maxVal = maxBarValue,
                        sharedScrollState = sharedScrollState,
                        selectedPointIndex = selectedPointIndex,
                        onSelectPoint = { selectedPointIndex = it },
                        isAnimationsEnabled = isAnimationsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MonthlyBalanceTrendChart(
    stats: List<MonthFinanceStat>,
    baseCurrency: String = "TZS",
    isAnimationsEnabled: Boolean = true,
    sharedScrollState: ScrollState,
    selectedPointIndex: Int?,
    onSelectPoint: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    displayYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    currentMonthIndex: Int = Calendar.getInstance().get(Calendar.MONTH)
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pxPerMonth = with(density) { 76.dp.toPx() }
    val leadOffsetPx = with(density) { 60.dp.toPx() }
    val stepScrollPx = with(density) { 220.dp.toPx() }
    val currentMonthLabel = stats.getOrNull(currentMonthIndex)?.monthLabel ?: "Now"

    val latestStats by rememberUpdatedState(stats)
    val latestSelectedPointIndex by rememberUpdatedState(selectedPointIndex)
    val latestOnSelectPoint by rememberUpdatedState(onSelectPoint)

    // Hoisted native Paints to avoid per-frame allocations inside Canvas
    val yAxisPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = with(density) { 8.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.RIGHT
            isAntiAlias = true
        }
    }
    val monthPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.LTGRAY
            textSize = with(density) { 9.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }
    val activeMonthPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 10.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }
    val valuePaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 8.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }

    val animProgress = remember { Animatable(if (isAnimationsEnabled) 0f else 1f) }
    LaunchedEffect(stats, isAnimationsEnabled) {
        if (isAnimationsEnabled) {
            animProgress.snapTo(0f)
            animProgress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        } else {
            animProgress.snapTo(1f)
        }
    }

    val peakAbs = remember(stats) {
        val maxAbs = stats.maxOfOrNull { abs(it.netBalance) } ?: 0.0
        if (maxAbs <= 0.0) 10_000.0 else maxAbs * 1.2
    }
    val minVal = -peakAbs
    val maxVal = peakAbs
    val range = (maxVal - minVal).coerceAtLeast(1.0)

    // Month horizontal spacing: 76dp per month for clear readable values without overlapping (Requirement 14)
    val totalCanvasWidth = (stats.size * 76).dp.coerceAtLeast(360.dp)

    fun formatAxisTick(value: Double): String {
        val absVal = abs(value)
        val prefix = if (value < 0) "-" else ""
        return when {
            absVal >= 1_000_000 -> "${prefix}${String.format(Locale.US, "%.1fM", absVal / 1_000_000.0)}"
            absVal >= 1_000 -> "${prefix}${(absVal / 1_000.0).toInt()}k"
            absVal == 0.0 -> "0"
            else -> "${prefix}${absVal.toInt()}"
        }
    }

    Column(modifier = modifier) {
        // X-Axis Navigation Controls Bar (Synchronized with bar chart, fits 360dp cleanly)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF1E2430),
                modifier = Modifier
                    .clickable {
                        coroutineScope.launch {
                            sharedScrollState.animateScrollBy(-stepScrollPx)
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ChevronLeft,
                        contentDescription = "Scroll backward months",
                        tint = Color.LightGray,
                        modifier = Modifier.size(15.dp)
                    )
                    Text("Back", fontSize = 10.5.sp, color = Color.LightGray, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (selectedPointIndex == currentMonthIndex)
                    ForestGreenPrimary.copy(alpha = 0.25f) else Color(0xFF1E2430),
                border = BorderStroke(0.8.dp, if (selectedPointIndex == currentMonthIndex) ForestGreenPrimary else Color.Transparent),
                modifier = Modifier
                    .clickable {
                        coroutineScope.launch {
                            val targetPx = (currentMonthIndex * pxPerMonth - leadOffsetPx).roundToInt().coerceAtLeast(0)
                            sharedScrollState.animateScrollTo(targetPx)
                        }
                        onSelectPoint(currentMonthIndex)
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("Today ($currentMonthLabel)", fontSize = 10.5.sp, color = PureWhite, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF1E2430),
                modifier = Modifier
                    .clickable {
                        coroutineScope.launch {
                            sharedScrollState.animateScrollBy(stepScrollPx)
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Next", fontSize = 10.5.sp, color = Color.LightGray, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Scroll forward months",
                        tint = Color.LightGray,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(
                text = "Swipe ↔",
                fontSize = 10.sp,
                color = SlateGrey400,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }

        // Chart Area: Sticky Y-Axis + Scrollable X-Axis Canvas
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Sticky Y-Axis column
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .fillMaxHeight()
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val paddingTop = 14.dp.toPx()
                        val paddingBottom = 40.dp.toPx()
                        val chartHeight = size.height - paddingTop - paddingBottom
                        val gridSteps = listOf(peakAbs * 0.85, 0.0, -peakAbs * 0.85)
                        gridSteps.forEach { stepVal ->
                            val ratio = ((stepVal - minVal) / range).toFloat()
                            val y = paddingTop + chartHeight * (1f - ratio)
                            val label = formatAxisTick(stepVal)
                            drawContext.canvas.nativeCanvas.drawText(
                                label,
                                size.width - 4.dp.toPx(),
                                y + 3.dp.toPx(),
                                yAxisPaint
                            )
                        }
                    }
                }

                // Scrollable X-Axis Canvas sharing sharedScrollState (Requirement 13)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .horizontalScroll(sharedScrollState)
                ) {
                    Canvas(
                        modifier = Modifier
                            .width(totalCanvasWidth)
                            .fillMaxHeight()
                            .pointerInput(Unit) {
                                detectTapGestures { tapOffset ->
                                    val currentStats = latestStats
                                    val paddingLeft = 24.dp.toPx()
                                    val paddingRight = 24.dp.toPx()
                                    val chartWidth = size.width - paddingLeft - paddingRight
                                    if (currentStats.isNotEmpty()) {
                                        val xSpacing = chartWidth / (currentStats.size - 1).coerceAtLeast(1)
                                        var bestIdx = -1
                                        var bestDist = Float.MAX_VALUE
                                        currentStats.forEachIndexed { idx, _ ->
                                            val ptX = paddingLeft + idx * xSpacing
                                            val dist = abs(tapOffset.x - ptX)
                                            if (dist < bestDist) {
                                                bestDist = dist
                                                bestIdx = idx
                                            }
                                        }
                                        if (bestIdx >= 0 && bestDist <= xSpacing * 0.65f) {
                                            if (latestSelectedPointIndex == bestIdx) {
                                                latestOnSelectPoint(null)
                                            } else {
                                                latestOnSelectPoint(bestIdx)
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        val paddingLeft = 24.dp.toPx()
                        val paddingRight = 24.dp.toPx()
                        val paddingTop = 14.dp.toPx()
                        val paddingBottom = 40.dp.toPx()

                        val chartWidth = size.width - paddingLeft - paddingRight
                        val chartHeight = size.height - paddingTop - paddingBottom

                        // Grid lines
                        val gridSteps = listOf(peakAbs * 0.85, 0.0, -peakAbs * 0.85)
                        gridSteps.forEach { stepVal ->
                            val ratio = ((stepVal - minVal) / range).toFloat()
                            val y = paddingTop + chartHeight * (1f - ratio)
                            drawLine(
                                color = Color.White.copy(alpha = 0.08f),
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1f
                            )
                        }

                        if (stats.isEmpty()) return@Canvas

                        val xSpacing = chartWidth / (stats.size - 1).coerceAtLeast(1)
                        val points = stats.mapIndexed { idx, item ->
                            val x = paddingLeft + idx * xSpacing
                            val ratio = ((item.netBalance - minVal) / range).toFloat().coerceIn(0f, 1f)
                            val y = paddingTop + chartHeight * (1f - ratio)
                            Offset(x, y)
                        }

                        val progress = animProgress.value
                        val lineAccent = Color(0xFFEF5350)
                        val baselineY = paddingTop + chartHeight

                        // Smooth left-to-right clip reveal of full curve + gradient area fill
                        if (points.size >= 2) {
                            val curvePath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                for (i in 1 until points.size) {
                                    val prev = points[i - 1]
                                    val curr = points[i]
                                    val midX = (prev.x + curr.x) / 2f
                                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                                }
                            }
                            val areaPath = Path().apply {
                                addPath(curvePath)
                                lineTo(points.last().x, baselineY)
                                lineTo(points.first().x, baselineY)
                                close()
                            }
                            val revealRight = paddingLeft + chartWidth * progress
                            clipRect(right = revealRight) {
                                drawPath(
                                    path = areaPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            lineAccent.copy(alpha = 0.22f),
                                            Color.Transparent
                                        ),
                                        startY = paddingTop,
                                        endY = baselineY
                                    )
                                )
                                drawPath(
                                    path = curvePath,
                                    color = lineAccent,
                                    style = Stroke(
                                        width = 2.5.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }

                        // Selected point vertical guide line (Subtle highlight - Requirement 16)
                        selectedPointIndex?.let { selIdx ->
                            if (selIdx in points.indices) {
                                val selPt = points[selIdx]
                                drawLine(
                                    color = Color(0xFFEF5350).copy(alpha = 0.6f),
                                    start = Offset(selPt.x, paddingTop),
                                    end = Offset(selPt.x, size.height - paddingBottom),
                                    strokeWidth = 1.5.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                                )
                            }
                        }

                        points.forEachIndexed { idx, pt ->
                            val isSelected = idx == selectedPointIndex
                            val isCurrent = idx == currentMonthIndex

                            if (isSelected || isCurrent) {
                                drawCircle(
                                    color = Color(0xFFEF5350).copy(alpha = 0.35f),
                                    radius = 8.5.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = 4.5.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = Color(0xFFEF5350),
                                    radius = 3.dp.toPx(),
                                    center = pt
                                )
                            } else {
                                drawCircle(
                                    color = Color.White,
                                    radius = 3.5.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = Color(0xFFEF5350),
                                    radius = 2.dp.toPx(),
                                    center = pt
                                )
                            }

                            // Month text below (Improved spacing - Requirement 14)
                            drawContext.canvas.nativeCanvas.drawText(
                                stats[idx].monthLabel,
                                pt.x,
                                size.height - 20.dp.toPx(),
                                if (isSelected || isCurrent) activeMonthPaint else monthPaint
                            )

                            // Exact balance text below month (Distinct, readable - Requirement 14)
                            val balText = String.format(Locale.US, "%,.0f", stats[idx].netBalance)
                            drawContext.canvas.nativeCanvas.drawText(
                                balText,
                                pt.x,
                                size.height - 6.dp.toPx(),
                                valuePaint
                            )
                        }
                    }
                }
            }

            // Redesigned Compact Chart Detail Popup (Requirements 15 & 16)
            // Reduced to ~40% scale, showing strictly: Month Year, Income (+), Expenses (-)
            val activeStat = selectedPointIndex?.let { stats.getOrNull(it) }
            if (activeStat != null) {
                Surface(
                    color = Color(0xFF141923).copy(alpha = 0.96f),
                    shape = RoundedCornerShape(8.dp),
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, Color(0xFFEF5350).copy(alpha = 0.7f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 6.dp)
                        .widthIn(min = 125.dp, max = 155.dp)
                        .testTag("chart_detail_tooltip")
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${activeStat.monthLabel} $displayYear",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            IconButton(
                                onClick = { onSelectPoint(null) },
                                modifier = Modifier.size(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close Tooltip",
                                    tint = SlateGrey400,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Text(
                            text = "Income: +${CurrencyService.formatDisplayAmount(activeStat.income, baseCurrency, withSuffixSlashEquals = true)}",
                            color = Color(0xFF90CAF9),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Expenses: -${CurrencyService.formatDisplayAmount(activeStat.expenses, baseCurrency, withSuffixSlashEquals = true)}",
                            color = Color(0xFFEF9A9A),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MonthlyComparisonDualBarChart(
    stats: List<MonthFinanceStat>,
    maxVal: Double,
    sharedScrollState: ScrollState,
    selectedPointIndex: Int?,
    onSelectPoint: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    isAnimationsEnabled: Boolean = LocalAnimationsEnabled.current
) {
    val density = LocalDensity.current
    val totalCanvasWidth = (stats.size * 76).dp.coerceAtLeast(360.dp)
    val effMax = maxVal.coerceAtLeast(1_000.0)
    val ySteps = remember(effMax) {
        listOf(1.0, 0.8, 0.6, 0.4, 0.2, 0.0).map { effMax * it }
    }

    val latestStats by rememberUpdatedState(stats)
    val latestSelectedPointIndex by rememberUpdatedState(selectedPointIndex)
    val latestOnSelectPoint by rememberUpdatedState(onSelectPoint)

    // Hoisted native Paints
    val barYAxisPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = with(density) { 8.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.RIGHT
            isAntiAlias = true
        }
    }
    val barMonthPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.LTGRAY
            textSize = with(density) { 9.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }
    val barActiveMonthPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 9.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }
    val tableIncPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#90CAF9")
            textSize = with(density) { 7.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }
    val tableExpPaint = remember(density) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#EF9A9A")
            textSize = with(density) { 7.5.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }

    var playBars by remember(stats) { mutableStateOf(!isAnimationsEnabled) }
    LaunchedEffect(stats, isAnimationsEnabled) {
        playBars = true
    }
    val barProgress by animateFloatAsState(
        targetValue = if (playBars) 1f else 0f,
        animationSpec = if (isAnimationsEnabled) tween(durationMillis = 650, easing = FastOutSlowInEasing) else tween(0),
        label = "dual_bar_entry"
    )

    fun formatBarTick(stepVal: Double): String {
        return when {
            stepVal >= 1_000_000 -> String.format(Locale.US, "%.1fM", stepVal / 1_000_000.0)
            stepVal >= 1_000 -> "${(stepVal / 1_000.0).toInt()}k"
            else -> "${stepVal.toInt()}"
        }
    }

    Row(modifier = modifier) {
        // Sticky Y-axis dynamically scaled to actual maxVal
        Box(
            modifier = Modifier
                .width(42.dp)
                .fillMaxHeight()
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val paddingTop = 16.dp.toPx()
                val paddingBottom = 48.dp.toPx()
                val chartHeight = size.height - paddingTop - paddingBottom

                ySteps.forEach { stepVal ->
                    val ratio = (stepVal / effMax).toFloat()
                    val y = paddingTop + chartHeight * (1f - ratio)
                    drawContext.canvas.nativeCanvas.drawText(
                        formatBarTick(stepVal),
                        size.width - 4.dp.toPx(),
                        y + 3.dp.toPx(),
                        barYAxisPaint
                    )
                }
            }
        }

        // Scrollable dual bar chart sharing the same timeline scroll (Requirement 13)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .horizontalScroll(sharedScrollState)
        ) {
            Canvas(
                modifier = Modifier
                    .width(totalCanvasWidth)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        detectTapGestures { tapOffset ->
                            val currentStats = latestStats
                            val paddingLeft = 24.dp.toPx()
                            val paddingRight = 24.dp.toPx()
                            val chartWidth = size.width - paddingLeft - paddingRight
                            if (currentStats.isNotEmpty()) {
                                val xSpacing = chartWidth / (currentStats.size - 1).coerceAtLeast(1)
                                var bestIdx = -1
                                var bestDist = Float.MAX_VALUE
                                currentStats.forEachIndexed { idx, _ ->
                                    val ptX = paddingLeft + idx * xSpacing
                                    val dist = abs(tapOffset.x - ptX)
                                    if (dist < bestDist) {
                                        bestDist = dist
                                        bestIdx = idx
                                    }
                                }
                                if (bestIdx >= 0 && bestDist <= xSpacing * 0.65f) {
                                    latestOnSelectPoint(if (latestSelectedPointIndex == bestIdx) null else bestIdx)
                                }
                            }
                        }
                    }
            ) {
                val paddingLeft = 24.dp.toPx()
                val paddingRight = 24.dp.toPx()
                val paddingTop = 16.dp.toPx()
                val paddingBottom = 48.dp.toPx()

                val chartWidth = size.width - paddingLeft - paddingRight
                val chartHeight = size.height - paddingTop - paddingBottom

                ySteps.forEach { stepVal ->
                    val ratio = (stepVal / effMax).toFloat()
                    val y = paddingTop + chartHeight * (1f - ratio)

                    drawLine(
                        color = Color.White.copy(alpha = 0.08f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                }

                if (stats.isEmpty()) return@Canvas

                val xSpacing = chartWidth / (stats.size - 1).coerceAtLeast(1)
                val barWidth = 11.dp.toPx()
                val barSpacing = 3.dp.toPx()
                val cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                stats.forEachIndexed { idx, item ->
                    val isSelected = idx == selectedPointIndex
                    val slotCenterX = paddingLeft + idx * xSpacing

                    // Left Bar: Income (Blue, rounded, animated entry)
                    val incRatio = (item.income / effMax).toFloat().coerceIn(0f, 1f) * barProgress
                    val incHeight = chartHeight * incRatio
                    val incLeft = slotCenterX - barWidth - barSpacing / 2f
                    val incTop = paddingTop + chartHeight - incHeight

                    if (incHeight > 0.5f) {
                        drawRoundRect(
                            color = if (isSelected) Color(0xFF42A5F5) else Color(0xFF2196F3),
                            topLeft = Offset(incLeft, incTop),
                            size = Size(barWidth, incHeight),
                            cornerRadius = cornerRadius
                        )
                    }

                    // Right Bar: Expense (Coral / Red, rounded, animated entry)
                    val expRatio = (item.expenses / effMax).toFloat().coerceIn(0f, 1f) * barProgress
                    val expHeight = chartHeight * expRatio
                    val expLeft = slotCenterX + barSpacing / 2f
                    val expTop = paddingTop + chartHeight - expHeight

                    if (expHeight > 0.5f) {
                        drawRoundRect(
                            color = if (isSelected) Color(0xFFEF5350) else Color(0xFFE53935),
                            topLeft = Offset(expLeft, expTop),
                            size = Size(barWidth, expHeight),
                            cornerRadius = cornerRadius
                        )
                    }

                    // Month Label
                    drawContext.canvas.nativeCanvas.drawText(
                        item.monthLabel,
                        slotCenterX,
                        size.height - 30.dp.toPx(),
                        if (isSelected) barActiveMonthPaint else barMonthPaint
                    )

                    // Table row 1: Income
                    drawContext.canvas.nativeCanvas.drawText(
                        String.format(Locale.US, "%,.0f", item.income),
                        slotCenterX,
                        size.height - 18.dp.toPx(),
                        tableIncPaint
                    )

                    // Table row 2: Expenses
                    drawContext.canvas.nativeCanvas.drawText(
                        String.format(Locale.US, "%,.0f", item.expenses),
                        slotCenterX,
                        size.height - 6.dp.toPx(),
                        tableExpPaint
                    )
                }
            }
        }
    }
}
