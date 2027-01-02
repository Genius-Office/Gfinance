package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.TransactionEntity
import com.example.domain.CategoryRegistry
import com.example.domain.CurrencyService
import com.example.domain.LanguageService
import com.example.ui.SplitExpenseItem
import java.util.UUID
import kotlin.math.abs

private data class SplitRowDraft(
    val id: String = UUID.randomUUID().toString(),
    val amountStr: String = "",
    val description: String = "",
    val category: String = ""
)

@Composable
fun SplitDetectedExpenseDialog(
    transaction: TransactionEntity,
    onDismiss: () -> Unit,
    onConfirmSplit: (List<SplitExpenseItem>) -> Unit
) {
    val context = LocalContext.current
    val expenseCategories = remember { CategoryRegistry.getOrderedExpenseCategories(context) }
    val halfAmount = remember(transaction.amount) {
        val h = transaction.amount / 2.0
        if (h % 1.0 == 0.0) h.toLong().toString() else h.toString()
    }
    var rows by remember(transaction.id) {
        mutableStateOf(
            listOf(
                SplitRowDraft(
                    amountStr = halfAmount,
                    description = transaction.title,
                    category = transaction.category.ifBlank { expenseCategories.firstOrNull() ?: "Others" }
                ),
                SplitRowDraft(
                    amountStr = halfAmount,
                    description = "",
                    category = transaction.category.ifBlank { expenseCategories.firstOrNull() ?: "Others" }
                )
            )
        )
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val sum = remember(rows) {
        rows.sumOf { parseFormattedAmount(it.amountStr).coerceAtLeast(0.0) }
    }
    val remaining = transaction.amount - sum
    val isBalanced = abs(remaining) <= 0.01 && rows.size >= 2 && rows.all { parseFormattedAmount(it.amountStr) > 0.0 }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .testTag("split_detected_expense_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.CallSplit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.split_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.split_total_info, CurrencyService.format(transaction.amount, transaction.currency)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rows.forEachIndexed { index, row ->
                        key(row.id) {
                        var catExpanded by remember(row.id) { mutableStateOf(false) }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = row.amountStr,
                                        onValueChange = { raw ->
                                            val formatted = formatAmountWithCommas(raw)
                                            rows = rows.toMutableList().also {
                                                it[index] = row.copy(amountStr = formatted)
                                            }
                                            errorMessage = null
                                        },
                                        label = { Text(stringResource(R.string.label_amount)) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier
                                            .weight(0.42f)
                                            .testTag("split_row_amount_$index")
                                    )
                                    OutlinedTextField(
                                        value = row.description,
                                        onValueChange = { text ->
                                            rows = rows.toMutableList().also {
                                                it[index] = row.copy(description = text)
                                            }
                                        },
                                        label = { Text(stringResource(R.string.label_description)) },
                                        singleLine = true,
                                        modifier = Modifier
                                            .weight(0.58f)
                                            .testTag("split_row_desc_$index")
                                    )
                                    if (rows.size > 2) {
                                        IconButton(
                                            onClick = {
                                                rows = rows.filterNot { it.id == row.id }
                                            },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = stringResource(R.string.split_remove_cd, index + 1),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { catExpanded = true },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = row.category.ifBlank { stringResource(R.string.split_pick_category) },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.split_pick_category))
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = catExpanded,
                                        onDismissRequest = { catExpanded = false }
                                    ) {
                                        expenseCategories.forEach { cat ->
                                            DropdownMenuItem(
                                                text = { Text(cat, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                onClick = {
                                                    rows = rows.toMutableList().also {
                                                        it[index] = row.copy(category = cat)
                                                    }
                                                    catExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val remStr = if (remaining > 0.0) {
                                if (remaining % 1.0 == 0.0) remaining.toLong().toString() else remaining.toString()
                            } else ""
                            rows = rows + SplitRowDraft(
                                amountStr = remStr,
                                category = transaction.category.ifBlank { expenseCategories.firstOrNull() ?: "Others" }
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("split_add_row_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.split_add_item), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }

                // Remaining balance indicator
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isBalanced) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBalanced) stringResource(R.string.split_balanced) else stringResource(R.string.split_remaining),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isBalanced) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = CurrencyService.format(remaining, transaction.currency),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isBalanced) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            if (!isBalanced) {
                                errorMessage = LanguageService.getLocalizedString(
                                    context,
                                    R.string.split_validation_err,
                                    CurrencyService.format(transaction.amount, transaction.currency)
                                )
                                return@Button
                            }
                            onConfirmSplit(
                                rows.map {
                                    SplitExpenseItem(
                                        amount = parseFormattedAmount(it.amountStr),
                                        description = it.description.trim(),
                                        category = it.category.ifBlank { "Others" }
                                    )
                                }
                            )
                        },
                        enabled = isBalanced,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("split_confirm_button")
                    ) {
                        Text(stringResource(R.string.split_save_btn), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
