package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.AccountEntity
import com.example.domain.CurrencyService
import com.example.domain.SmsDetectionResult
import com.example.domain.SmsParseAction
import com.example.domain.SmsSensorConfig
import com.example.domain.SmsTransactionParser
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoParseDialog(
    initialText: String = "",
    initialSender: String = "",
    initialReceivedAtMillis: Long = 0L,
    accounts: List<AccountEntity> = emptyList(),
    availableCategories: List<String> = emptyList(),
    parseFunction: (rawText: String, sender: String, receivedAtMillis: Long) -> SmsDetectionResult = { text, sender, ts ->
        SmsTransactionParser.parseSms(
            senderAddress = sender,
            smsBody = text,
            config = SmsSensorConfig(filterBySenders = sender.isNotBlank(), filterByKeywords = false),
            fallbackCurrency = "TZS",
            receivedAtMillis = if (ts > 0L) ts else System.currentTimeMillis()
        )
    },
    onDismiss: () -> Unit,
    onConfirmResult: (result: SmsDetectionResult, rawText: String) -> Unit
) {
    val financeColors = LocalFinanceColors.current
    var rawInputText by remember { mutableStateOf(initialText) }
    var senderInput by remember { mutableStateOf(initialSender) }
    var parsedResult by remember { mutableStateOf<SmsDetectionResult?>(null) }

    // Editable fields initialized from parse result
    var title by remember { mutableStateOf("") }
    var amountStr by remember { mutableStateOf("") }
    var feeStr by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("TZS") }
    var type by remember { mutableStateOf("EXPENSE") }
    var category by remember { mutableStateOf("Others") }
    var subcategory by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var fromAccountId by remember { mutableStateOf<Long?>(accounts.firstOrNull()?.id) }
    var toAccountId by remember { mutableStateOf<Long?>(accounts.getOrNull(1)?.id ?: accounts.firstOrNull()?.id) }

    val fallbackCategories = listOf(
        "Food & Beverages", "Home Utilities", "Personal Care", "Transportation",
        "Entertainment & Leisure", "Primary Salary", "Bonuses", "Side Hustle",
        "Investments", "Goals & Milestones", "Other Expenses", "Other Income", "Others"
    )
    val categories = remember(availableCategories, category) {
        (availableCategories.ifEmpty { fallbackCategories } + category).distinct()
    }
    val types = listOf("EXPENSE", "INCOME", "TRANSFER")

    fun applyParsed(res: SmsDetectionResult) {
        parsedResult = res
        title = res.cleanTitle.ifBlank { res.counterpartyName }
        amountStr = if (res.amount > 0) String.format(Locale.US, "%.2f", res.amount) else ""
        feeStr = if (res.fee > 0) String.format(Locale.US, "%.2f", res.fee) else ""
        currency = res.currency.ifBlank { "TZS" }
        type = res.type.uppercase(Locale.ROOT).let { if (it in types) it else "EXPENSE" }
        category = res.category.ifBlank { "Others" }
        subcategory = res.subcategory
        notes = res.note
        fromAccountId = res.fromAccountId ?: fromAccountId ?: accounts.firstOrNull()?.id
        toAccountId = res.toAccountId ?: toAccountId ?: accounts.getOrNull(1)?.id ?: accounts.firstOrNull()?.id
    }

    LaunchedEffect(initialText, initialSender) {
        if (initialText.isNotBlank()) {
            val res = parseFunction(initialText, initialSender, initialReceivedAtMillis)
            applyParsed(res)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .imePadding()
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
                            text = stringResource(R.string.auto_parse_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.auto_parse_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                OutlinedTextField(
                    value = senderInput,
                    onValueChange = {
                        senderInput = it
                        if (rawInputText.length > 5) {
                            applyParsed(parseFunction(rawInputText, it, initialReceivedAtMillis))
                        }
                    },
                    label = { Text(stringResource(R.string.auto_parse_sender_label)) },
                    placeholder = { Text(stringResource(R.string.auto_parse_sender_hint)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("auto_parse_sender"),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = rawInputText,
                    onValueChange = {
                        rawInputText = it
                        if (it.length > 5) {
                            applyParsed(parseFunction(it, senderInput, initialReceivedAtMillis))
                        }
                    },
                    label = { Text(stringResource(R.string.auto_parse_text_label)) },
                    placeholder = { Text(stringResource(R.string.auto_parse_text_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .testTag("auto_parse_input"),
                    shape = RoundedCornerShape(10.dp)
                )

                // Status / Flag Banner
                parsedResult?.let { res ->
                    Spacer(modifier = Modifier.height(10.dp))
                    val isIgnored = !res.isMatched || res.action == SmsParseAction.IGNORE
                    val isRed = isIgnored || res.needsCheck
                    val bannerColor = when {
                        isIgnored -> financeColors.expenseContainer
                        isRed -> financeColors.expenseContainer
                        else -> financeColors.positiveContainer
                    }
                    val bannerTint = if (isRed) financeColors.expense else financeColors.positive
                    Surface(
                        color = bannerColor,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, bannerTint.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    imageVector = if (isRed) Icons.Default.Flag else Icons.Default.CheckCircle,
                                    contentDescription = if (isRed) stringResource(R.string.label_needs_check) else stringResource(R.string.label_verified),
                                    tint = bannerTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = when {
                                        isIgnored -> stringResource(R.string.auto_parse_ignored, res.reason)
                                        res.action == SmsParseAction.MERGE -> stringResource(R.string.auto_parse_will_merge, res.mergeWithId ?: 0L)
                                        res.needsCheck -> stringResource(R.string.auto_parse_needs_check_hint)
                                        else -> stringResource(R.string.auto_parse_high_conf, (res.confidence * 100).toInt())
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = bannerTint
                                )
                            }
                            if (res.checkNote.isNotBlank()) {
                                Text(
                                    text = res.checkNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (res.balanceGap != null && abs(res.balanceGap) > 0.01) {
                                Text(
                                    text = stringResource(R.string.auto_parse_balance_gap, CurrencyService.format(res.balanceGap, res.currency)),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = bannerTint
                                )
                            }
                            if (res.possibleDuplicateOf != null) {
                                Text(
                                    text = stringResource(R.string.records_possible_duplicate, res.possibleDuplicateOf),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 11.sp,
                                    color = bannerTint
                                )
                            }
                            if (res.referenceCode.isNotBlank() || res.provider.isNotBlank()) {
                                val refDisplay = res.referenceCode.takeIf { it.isNotBlank() }?.let {
                                    stringResource(R.string.label_ref_code, it)
                                }
                                Text(
                                    text = listOfNotNull(
                                        res.provider.takeIf { it.isNotBlank() },
                                        refDisplay
                                    ).joinToString(" • "),
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.auto_parse_counterparty)) },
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
                            label = { Text(stringResource(R.string.label_amount)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("auto_parse_amount"),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = feeStr,
                            onValueChange = { input ->
                                val filtered = input.filter { ch -> ch.isDigit() || ch == '.' }
                                val dotIdx = filtered.indexOf('.')
                                feeStr = if (dotIdx >= 0) {
                                    filtered.substring(0, dotIdx + 1) + filtered.substring(dotIdx + 1).replace(".", "")
                                } else filtered
                            },
                            label = { Text(stringResource(R.string.label_fees)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(0.9f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = currency,
                            onValueChange = { currency = it.uppercase(Locale.ROOT) },
                            label = { Text(stringResource(R.string.auto_parse_curr)) },
                            modifier = Modifier
                                .width(78.dp)
                                .testTag("auto_parse_currency"),
                            singleLine = true
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = stringResource(R.string.auto_parse_tx_type),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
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
                                    .minimumInteractiveComponentSize()
                                    .clickable { type = t }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                                ) {
                                    val typeLabel = when (t) {
                                        "INCOME" -> stringResource(R.string.type_income)
                                        "EXPENSE" -> stringResource(R.string.type_expense)
                                        else -> stringResource(R.string.type_transfer)
                                    }
                                    Text(
                                        text = typeLabel,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = chipContent,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Account pickers when accounts are available
                    if (accounts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        if (type == "TRANSFER" || type == "EXPENSE") {
                            Text(
                                text = if (type == "TRANSFER") {
                                    "${stringResource(R.string.label_from)} ${stringResource(R.string.label_account)}"
                                } else {
                                    stringResource(R.string.label_paying_account)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                accounts.forEach { acc ->
                                    FilterChip(
                                        selected = fromAccountId == acc.id,
                                        onClick = { fromAccountId = acc.id },
                                        label = { Text(acc.name, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                        if (type == "TRANSFER" || type == "INCOME") {
                            Text(
                                text = if (type == "TRANSFER") {
                                    stringResource(R.string.label_to_account)
                                } else {
                                    stringResource(R.string.label_receiving_account)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                accounts.forEach { acc ->
                                    FilterChip(
                                        selected = toAccountId == acc.id,
                                        onClick = { toAccountId = acc.id },
                                        label = { Text(acc.name, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = stringResource(R.string.acc_detail_category_val, category),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat, fontSize = 11.sp) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(stringResource(R.string.auto_parse_note_service)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val parsedAmt = amountStr.toDoubleOrNull() ?: 0.0
                    Button(
                        onClick = {
                            val base = parsedResult ?: parseFunction(rawInputText, senderInput, initialReceivedAtMillis)
                            val confirmed = base.copy(
                                isMatched = true,
                                action = if (base.action == SmsParseAction.IGNORE) SmsParseAction.ADD else base.action,
                                cleanTitle = title.ifBlank { base.cleanTitle },
                                amount = parsedAmt,
                                fee = feeStr.toDoubleOrNull() ?: 0.0,
                                currency = currency.ifBlank { base.currency },
                                type = type,
                                category = category.ifBlank { "Others" },
                                subcategory = subcategory,
                                note = notes,
                                fromAccountId = if (type == "INCOME") null else fromAccountId,
                                toAccountId = if (type == "EXPENSE") null else toAccountId,
                                needsCheck = false, // User explicitly reviewed & saved
                                checkNote = ""
                            )
                            onConfirmResult(confirmed, rawInputText)
                        },
                        enabled = parsedAmt > 0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        modifier = Modifier.testTag("auto_parse_confirm_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.auto_parse_save_verify))
                    }
                }
            }
        }
    }
}
