package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.TransactionEntity
import com.example.domain.CurrencyService
import com.example.ui.theme.*
import java.util.Locale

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
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    // Calculate total
    val totalSum = transactions.sumOf {
        CurrencyService.convert(it.amount, it.currency, baseCurrency)
    }

    // Group by category and subcategory
    val categoryGroups = remember(transactions, baseCurrency, totalSum) {
        if (totalSum <= 0.0) emptyList()
        else {
            val byCategory = transactions.groupBy {
                val cat = it.category.trim()
                if (cat.isBlank()) "Other" else cat
            }

            byCategory.map { (catName, catItems) ->
                val catTotal = catItems.sumOf { CurrencyService.convert(it.amount, it.currency, baseCurrency) }
                val catPct = (catTotal / totalSum) * 100.0

                // Subcategories
                val subMap = catItems.groupBy {
                    val sub = it.subcategory.trim()
                    if (sub.isBlank()) "General" else sub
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

    val isIncome = tabTitle.contains("Income", ignoreCase = true)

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
                Column {
                    Text(
                        text = "$tabTitle Distribution",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Touch any group to drill into sub-categories",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateGrey500
                    )
                }

                Surface(
                    color = when (tabTitle) {
                        "Income" -> PaleGreenContainer
                        "Expenses" -> ExpenseRed.copy(alpha = 0.12f)
                        else -> NavyLightContainer
                    },
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "$currencySymbol${String.format(Locale.US, "%,.2f", totalSum)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = when (tabTitle) {
                            "Income" -> ForestGreenPrimary
                            "Expenses" -> ExpenseRed
                            else -> NavyPrimary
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
                        text = "No $tabTitle records found in this time period",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateGrey400
                    )
                }
            } else {
                // Complete Full Circular Pie Canvas (PDF Page 1)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val canvasSizeDp = 170.dp
                    Canvas(
                        modifier = Modifier
                            .size(canvasSizeDp)
                            .clickable {
                                // clicking chart cycles or clears selection
                                selectedCategory = null
                                onCategorySelected?.invoke(null)
                            }
                    ) {
                        val diameter = size.minDimension
                        var startAngle = -90f

                        categoryGroups.forEachIndexed { idx, group ->
                            val sweepAngle = ((group.totalAmount / totalSum) * 360f).toFloat()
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

                            if (isSelected) {
                                drawArc(
                                    color = Color.White,
                                    startAngle = startAngle,
                                    sweepAngle = sweepAngle,
                                    useCenter = true,
                                    topLeft = Offset.Zero,
                                    size = Size(diameter, diameter),
                                    style = Stroke(width = 3.dp.toPx())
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
                            color = if (isExpanded) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            else SlateGrey100.copy(alpha = 0.5f),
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
                                        color = groupColor.copy(alpha = 0.15f),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = String.format(Locale.US, "%.1f%%", group.percentage),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = groupColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = "Expand Subcategories",
                                        tint = SlateGrey500,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                // Expanded Sub-categories breakdown!
                                AnimatedVisibility(visible = isExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 10.dp, start = 22.dp)
                                    ) {
                                        Text(
                                            text = "Sub-Categories Breakdown:",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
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
                                                Row(verticalAlignment = Alignment.CenterVertically) {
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
                                                        color = Color.White
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = "$currencySymbol${String.format(Locale.US, "%,.2f", sub.amount)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.White
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "(${String.format(Locale.US, "%.0f%%", sub.percentage)})",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = SlateGrey500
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
