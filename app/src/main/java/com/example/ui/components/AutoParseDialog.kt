package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.domain.ParsedTransactionResult
import com.example.domain.SmartExpenseParser
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoParseDialog(
    initialText: String = "",
    onDismiss: () -> Unit,
    onConfirm: (title: String, amount: Double, currency: String, type: String, category: String, subcategory: String, notes: String, rawText: String) -> Unit
) {
    val financeColors = LocalFinanceColors.current
    var rawInputText by remember { mutableStateOf(initialText) }
    var parsedResult by remember { mutableStateOf<ParsedTransactionResult?>(null) }

    // Editable fields initialized from parse result
    var title by remember { mutableStateOf("") }
    var amountStr by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("USD") }
    var type by remember { mutableStateOf("EXPENSE") }
    var category by remember { mutableStateOf("Food & Beverages") }
    var subcategory by remember { mutableStateOf("Groceries") }
    var notes by remember { mutableStateOf("") }

    val categories = listOf(
        "Food & Beverages", "Home Utilities", "Personal Care", "Transportation",
        "Entertainment & Leisure", "Primary Salary", "Bonuses", "Side Hustle",
        "Investments", "Goals & Milestones", "Other Expenses"
    )
    val types = listOf("EXPENSE", "INCOME", "SAVINGS_TRANSFER", "INVESTMENT")

    // Automatically parse when initial text is provided
    LaunchedEffect(initialText) {
        if (initialText.isNotBlank()) {
            val res = SmartExpenseParser.parse(initialText)
            parsedResult = res
            title = res.title
            amountStr = if (res.amount > 0) String.format("%.2f", res.amount) else ""
            currency = res.currency
            type = res.type
            category = res.category
            notes = "Auto-parsed from shared/copied text"
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .testTag("auto_parse_dialog"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Smart Auto-Parser",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = "Paste any SMS alert, receipt, or transaction notification. Information will be automatically detected and categorized.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                OutlinedTextField(
                    value = rawInputText,
                    onValueChange = {
                        rawInputText = it
                        if (it.length > 5) {
                            val res = SmartExpenseParser.parse(it)
                            parsedResult = res
                            title = res.title
                            amountStr = if (res.amount > 0) String.format("%.2f", res.amount) else ""
                            currency = res.currency
                            type = res.type
                            category = res.category
                        }
                    },
                    label = { Text("Pasted/Shared Text or SMS") },
                    placeholder = { Text("e.g. Paid $45.50 at Starbucks on Sep 22") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .testTag("auto_parse_input"),
                    shape = RoundedCornerShape(10.dp)
                )

                // Quick sample buttons for testing
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = {
                            val sample = "Debit Alert: USD 52.80 spent at Starbucks on Sep 23"
                            rawInputText = sample
                            val res = SmartExpenseParser.parse(sample)
                            parsedResult = res
                            title = res.title
                            amountStr = String.format("%.2f", res.amount)
                            currency = res.currency
                            type = res.type
                            category = res.category
                        },
                        label = { Text("Coffee SMS", fontSize = 11.sp) },
                        leadingIcon = { Icon(Icons.Default.LocalCafe, null, modifier = Modifier.size(14.dp)) }
                    )
                    AssistChip(
                        onClick = {
                            val sample = "Received $3,200 salary deposit from Employer Corp"
                            rawInputText = sample
                            val res = SmartExpenseParser.parse(sample)
                            parsedResult = res
                            title = res.title
                            amountStr = String.format("%.2f", res.amount)
                            currency = res.currency
                            type = res.type
                            category = res.category
                        },
                        label = { Text("Salary SMS", fontSize = 11.sp) },
                        leadingIcon = { Icon(Icons.Default.AttachMoney, null, modifier = Modifier.size(14.dp)) }
                    )
                }

                if (parsedResult != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Fields auto-extracted! Review & confirm below:",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title / Merchant") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auto_parse_title"),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = amountStr,
                            onValueChange = { input ->
                                val filtered = input.filter { ch -> ch.isDigit() || ch == '.' }
                                val dotIdx = filtered.indexOf('.')
                                amountStr = if (dotIdx >= 0) {
                                    filtered.substring(0, dotIdx + 1) + filtered.substring(dotIdx + 1).replace(".", "")
                                } else filtered
                            },
                            label = { Text("Amount") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("auto_parse_amount"),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = currency,
                            onValueChange = { currency = it.uppercase() },
                            label = { Text("Currency") },
                            modifier = Modifier
                                .width(95.dp)
                                .testTag("auto_parse_currency"),
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Type selection with adaptive light/dark color coding
                    Text(
                        text = "Transaction Type",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        types.forEach { t ->
                            val isSel = type == t
                            val (chipBg, chipContent, chipBorder) = when (t) {
                                "INCOME" -> Triple(
                                    if (isSel) ClassificationIncomeBlue else financeColors.incomeContainer,
                                    if (isSel) PureWhite else financeColors.income,
                                    financeColors.income
                                )
                                "EXPENSE" -> Triple(
                                    if (isSel) ClassificationExpenseRed else financeColors.expenseContainer,
                                    if (isSel) PureWhite else financeColors.expense,
                                    financeColors.expense
                                )
                                else -> Triple(
                                    if (isSel) SlateGrey700 else MaterialTheme.colorScheme.surfaceVariant,
                                    if (isSel) PureWhite else MaterialTheme.colorScheme.onSurfaceVariant,
                                    if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = chipBg,
                                border = BorderStroke(if (isSel) 2.dp else 1.dp, chipBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { type = t }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                ) {
                                    Text(
                                        text = t.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = chipContent
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Category selection
                    Text(
                        text = "Category: $category",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ScrollableTabRow(
                        selectedTabIndex = categories.indexOf(category).coerceAtLeast(0),
                        edgePadding = 0.dp,
                        divider = {}
                    ) {
                        categories.forEachIndexed { _, cat ->
                            Tab(
                                selected = category == cat,
                                onClick = { category = cat },
                                text = { Text(cat, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val parsedAmt = amountStr.toDoubleOrNull() ?: 0.0
                            if (parsedAmt > 0) {
                                onConfirm(
                                    title,
                                    parsedAmt,
                                    currency,
                                    type,
                                    category,
                                    subcategory,
                                    notes,
                                    rawInputText
                                )
                            }
                        },
                        enabled = (amountStr.toDoubleOrNull() ?: 0.0) > 0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier.testTag("auto_parse_confirm_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Transaction")
                    }
                }
            }
        }
    }
}
