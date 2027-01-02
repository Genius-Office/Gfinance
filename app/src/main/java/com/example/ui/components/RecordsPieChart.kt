package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.TransactionEntity
import com.example.domain.CurrencyService
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

data class CategoryBreakdown(
    val categoryName: String,
    val totalAmount: Double,
    val percentage: Double,
    val subcategories: List<SubcategoryBreakdown>
)

data class SubcategoryBreakdown(
    val subcategoryName: String,
    val amount: Double,
    val percentage: Double
)

@Composable
fun RecordsPieChart(
    transactions: List<TransactionEntity>,
    baseCurrency: String,
    tabTitle: String,
    onCategorySelected: ((String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val financeColors = LocalFinanceColors.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val fallbackOther = stringResource(R.string.label_others)
    val fallbackGeneral = stringResource(R.string.label_general)
    val incomeLabel = stringResource(R.string.type_income)
    val expensesLabel = stringResource(R.string.type_expenses)
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    // Calculate total
    val totalSum = remember(transactions, baseCurrency) {
        transactions.sumOf {
            CurrencyService.convert(it.amount, it.currency, baseCurrency)
        }
    }

    // Group by category and subcategory
    val categoryGroups = remember(transactions, baseCurrency, totalSum, fallbackOther, fallbackGeneral) {
        if (totalSum <= 0.0) emptyList()
        else {
            val byCategory = transactions.groupBy {
                val cat = it.category.trim()
                if (cat.isBlank()) fallbackOther else cat
            }

            byCategory.map { (catName, catItems) ->
                val catTotal = catItems.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                val catPct = (catTotal / totalSum) * 100.0

                // Subcategories
                val subMap = catItems.groupBy {
                    val sub = it.subcategory.trim()
                    if (sub.isBlank()) fallbackGeneral else sub
                }
                val subBreakdowns = subMap.map { (subName, subItems) ->
                    val subTotal = subItems.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                    val subPct = if (catTotal > 0) (subTotal / catTotal) * 100.0 else 0.0
                    SubcategoryBreakdown(subName, subTotal, subPct)
                }.sortedByDescending { it.amount }

                CategoryBreakdown(catName, catTotal, catPct, subBreakdowns)
            }.sortedByDescending { it.totalAmount }
        }
    }

    val isIncome = tabTitle.contains("Income", ignoreCase = true) || tabTitle.equals(incomeLabel, ignoreCase = true)
    val isExpenses = tabTitle.contains("Expense", ignoreCase = true) || tabTitle.equals(expensesLabel, ignoreCase = true)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("records_pie_chart_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .animateContentSize()
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.pie_distribution_title, tabTitle),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.pie_touch_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    color = when {
                        isIncome -> financeColors.positiveContainer
                        isExpenses -> financeColors.expenseContainer
                        else -> MaterialTheme.colorScheme.secondaryContainer
                    },
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "$currencySymbol${String.format(Locale.US, "%,.2f", totalSum)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isIncome -> financeColors.positive
                            isExpenses -> financeColors.expense
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (categoryGroups.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.pie_no_records, tabTitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                // Entry sweep animation
                var playEntry by remember(tabTitle, categoryGroups.size) { mutableStateOf(!animationsEnabled) }
                LaunchedEffect(tabTitle, categoryGroups.size) {
                    playEntry = true
                }
                val sweepProgress by animateFloatAsState(
                    targetValue = if (playEntry) 1f else 0f,
                    animationSpec = if (animationsEnabled) tween(durationMillis = 650, easing = FastOutSlowInEasing) else tween(0),
                    label = "records_pie_sweep"
                )
                val separatorColor = MaterialTheme.colorScheme.surface
                val highlightStrokeColor = MaterialTheme.colorScheme.onSurface

                // Complete Full Circular Pie Canvas with atan2 slice hit-testing
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val canvasSizeDp = 176.dp
                    Canvas(
                        modifier = Modifier
                            .size(canvasSizeDp)
                            .pointerInput(categoryGroups, totalSum) {
                                detectTapGestures { offset ->
                                    val centerX = size.width / 2f
                                    val centerY = size.height / 2f
                                    val dx = offset.x - centerX
                                    val dy = offset.y - centerY
                                    val radius = minOf(size.width, size.height) / 2f
                                    if (hypot(dx, dy) > radius || totalSum <= 0.0) {
                                        selectedCategory = null
                                        onCategorySelected?.invoke(null)
                                        return@detectTapGestures
                                    }
                                    // Convert atan2 angle so -90 deg (top) maps to 0..360 clockwise
                                    var angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                                    if (angleDeg < 0f) angleDeg += 360f

                                    var accum = 0f
                                    var tappedCategory: String? = null
                                    for (group in categoryGroups) {
                                        val sweep = ((group.totalAmount / totalSum) * 360.0).toFloat()
                                        if (angleDeg >= accum && angleDeg < accum + sweep) {
                                            tappedCategory = group.categoryName
                                            break
                                        }
                                        accum += sweep
                                    }
                                    selectedCategory = if (selectedCategory == tappedCategory) null else tappedCategory
                                    onCategorySelected?.invoke(selectedCategory)
                                }
                            }
                    ) {
                        val diameter = size.minDimension
                        var startAngle = -90f

                        categoryGroups.forEachIndexed { idx, group ->
                            val rawSweep = ((group.totalAmount / totalSum) * 360f).toFloat()
                            val sweepAngle = rawSweep * sweepProgress
                            val color = if (isIncome) {
                                ChartColorPalettes.getColorForCategory(group.categoryName, isIncome = true)
                            } else {
                                ChartColorPalettes.getRankedExpenseColor(idx)
                            }
                            val isSelected = selectedCategory == group.categoryName

                            // Complete solid circular pie slice
                            drawArc(
                                color = color,
                                startAngle = startAngle,
                                sweepAngle = sweepAngle,
                                useCenter = true,
                                topLeft = Offset.Zero,
                                size = Size(diameter, diameter)
                            )

                            // Crisp 1.5dp separator stroke between adjacent slices
                            if (categoryGroups.size > 1 && sweepAngle > 0.5f) {
                                drawArc(
                                    color = separatorColor,
                                    startAngle = startAngle,
                                    sweepAngle = sweepAngle,
                                    useCenter = true,
                                    topLeft = Offset.Zero,
                                    size = Size(diameter, diameter),
                                    style = Stroke(width = 1.5.dp.toPx())
                                )
                            }

                            if (isSelected) {
                                drawArc(
                                    color = highlightStrokeColor,
                                    startAngle = startAngle,
                                    sweepAngle = sweepAngle,
                                    useCenter = true,
                                    topLeft = Offset.Zero,
                                    size = Size(diameter, diameter),
                                    style = Stroke(width = 2.5.dp.toPx())
                                )
                            }
                            startAngle += sweepAngle
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Category List with Sub-Category Expanders
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categoryGroups.forEachIndexed { idx, group ->
                        val isExpanded = selectedCategory == group.categoryName
                        val groupColor = if (isIncome) {
                            ChartColorPalettes.getColorForCategory(group.categoryName, isIncome = true)
                        } else {
                            ChartColorPalettes.getRankedExpenseColor(idx)
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isExpanded) MaterialTheme.colorScheme.surfaceVariant
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedCategory = if (isExpanded) null else group.categoryName
                                    onCategorySelected?.invoke(selectedCategory)
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .background(groupColor, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = group.categoryName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$currencySymbol${String.format(Locale.US, "%,.2f", group.totalAmount)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = groupColor,
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = String.format(Locale.US, "%.1f%%", group.percentage),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = groupColor.contrastingInk(),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = stringResource(if (isExpanded) R.string.ac_collapse_subs else R.string.pie_expand_subcategories),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                // Expanded Sub-categories breakdown (adaptive contrast for Light & Dark Mode)
                                AnimatedVisibility(visible = isExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp, start = 22.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.pie_subcategories_breakdown),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))

                                        group.subcategories.forEach { sub ->
                                            val subColor = ChartColorPalettes.getColorForSubcategory(group.categoryName, sub.subcategoryName, isIncome = isIncome)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .padding(end = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(8.dp)
                                                            .background(subColor, CircleShape)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = sub.subcategoryName,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = "$currencySymbol${String.format(Locale.US, "%,.2f", sub.amount)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "(${String.format(Locale.US, "%.0f%%", sub.percentage)})",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
            }
        }
    }
}
