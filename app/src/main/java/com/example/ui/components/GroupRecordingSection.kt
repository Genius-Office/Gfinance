package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.CurrencyService
import com.example.ui.GroupExpenseItem
import java.util.UUID

/**
 * Editable row state for Group Recording mode.
 */
data class GroupRowDraft(
    val id: String = UUID.randomUUID().toString(),
    val amountStr: String = "",
    val description: String = "",
    val hasAmountError: Boolean = false
) {
    val parsedAmount: Double get() = parseFormattedAmount(amountStr)
    val isCompletelyEmpty: Boolean get() = amountStr.isBlank() && description.isBlank()
    val isInvalidMissingAmount: Boolean get() = description.isNotBlank() && parsedAmount <= 0.0
}

/**
 * Validates rows before saving Group Recording expenses.
 * - Ignores completely empty rows.
 * - Highlights & blocks save if any row has a description without a valid positive amount.
 * - Allows blank description when amount > 0.
 */
fun validateGroupRows(rows: List<GroupRowDraft>): Pair<List<GroupRowDraft>, List<GroupExpenseItem>?> {
    var hasError = false
    val marked = rows.map { row ->
        if (row.isInvalidMissingAmount) {
            hasError = true
            row.copy(hasAmountError = true)
        } else {
            row.copy(hasAmountError = false)
        }
    }
    if (hasError) return marked to null
    val valid = marked
        .filter { !it.isCompletelyEmpty && it.parsedAmount > 0.0 }
        .map { GroupExpenseItem(amount = it.parsedAmount, description = it.description.trim()) }
    return marked to valid
}

@Composable
fun GroupRecordingTotalBar(
    activeItemCount: Int,
    totalAmount: Double,
    currency: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("group_total_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val entriesLabel = pluralStringResource(R.plurals.count_entries, activeItemCount, activeItemCount)
            Text(
                text = stringResource(R.string.group_total_header, entriesLabel),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = CurrencyService.format(totalAmount, currency),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("group_total_amount_text")
            )
        }
    }
}

@Composable
fun GroupRecordingSection(
    rows: List<GroupRowDraft>,
    currency: String,
    onRowsChange: (List<GroupRowDraft>) -> Unit,
    onExitGroupMode: () -> Unit,
    modifier: Modifier = Modifier,
    embeddedInPageScroll: Boolean = false,
    showInlineTotalBar: Boolean = !embeddedInPageScroll,
    sharedContextLabel: String = "",
    onTapSharedContext: (() -> Unit)? = null,
    onRowAdded: (() -> Unit)? = null,
    belowAddButtonContent: (@Composable () -> Unit)? = null
) {
    var lastRemovedRow by remember { mutableStateOf<Pair<Int, GroupRowDraft>?>(null) }
    var pendingFocusRowId by remember { mutableStateOf<String?>(null) }
    var standaloneAddScrollTrigger by remember { mutableIntStateOf(0) }
    val amountRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val descriptionRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val listState = rememberLazyListState()

    LaunchedEffect(pendingFocusRowId, rows.size) {
        val target = pendingFocusRowId ?: return@LaunchedEffect
        val req = amountRequesters[target]
        if (req != null) {
            runCatching { req.requestFocus() }
            pendingFocusRowId = null
        }
    }

    LaunchedEffect(standaloneAddScrollTrigger) {
        if (!embeddedInPageScroll && standaloneAddScrollTrigger > 0) {
            withFrameNanos { }
            runCatching {
                listState.animateScrollToItem(rows.size) // scrolls to include last row + Add Item Row button
            }
        }
    }

    val totalAmount = remember(rows) {
        rows.sumOf { if (it.parsedAmount > 0.0) it.parsedAmount else 0.0 }
    }
    val activeItemCount = remember(rows) {
        rows.count { it.parsedAmount > 0.0 }
    }

    fun addNewRow() {
        val added = GroupRowDraft()
        onRowsChange(rows + added)
        pendingFocusRowId = added.id
        standaloneAddScrollTrigger++
        onRowAdded?.invoke()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("group_recording_section")
    ) {
        // Header strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    val itemsLabel = pluralStringResource(R.plurals.count_items, activeItemCount, activeItemCount)
                    Text(
                        text = stringResource(R.string.group_header_count, itemsLabel),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (sharedContextLabel.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clipSafeClickable(onTapSharedContext)
                                .testTag("group_shared_context_link")
                        ) {
                            Text(
                                text = sharedContextLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (onTapSharedContext != null) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.group_scroll_shared),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
            TextButton(
                onClick = onExitGroupMode,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("group_exit_mode_button")
            ) {
                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.group_single_entry), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }

        // Column headers
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.group_amount_label, currency),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(0.40f)
            )
            Text(
                text = stringResource(R.string.group_desc_optional),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(0.60f)
            )
            Spacer(modifier = Modifier.width(48.dp))
        }

        // Undo deleted row banner
        AnimatedVisibility(visible = lastRemovedRow != null) {
            val removed = lastRemovedRow
            if (removed != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("group_row_undo_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val fallbackRowLabel = pluralStringResource(R.plurals.count_items, 1, 1)
                        Text(
                            text = stringResource(
                                R.string.group_removed_item,
                                removed.second.description.ifBlank { removed.second.amountStr.ifBlank { fallbackRowLabel } }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val next = rows.toMutableList()
                                val insertIdx = removed.first.coerceIn(0, next.size)
                                next.add(insertIdx, removed.second)
                                onRowsChange(next)
                                lastRemovedRow = null
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("group_row_undo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_undo))
                        }
                    }
                }
            }
        }

        if (embeddedInPageScroll) {
            // Render directly inside parent page's verticalScroll so there is NO nested scroll trap
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rows.forEachIndexed { index, row ->
                    key(row.id) {
                        GroupRowCard(
                            index = index,
                            row = row,
                            rows = rows,
                            amountRequesters = amountRequesters,
                            descriptionRequesters = descriptionRequesters,
                            onRowsChange = onRowsChange,
                            onRemoveRow = { idx, removed ->
                                lastRemovedRow = idx to removed
                                val next = rows.filterNot { it.id == removed.id }
                                onRowsChange(if (next.isEmpty()) listOf(GroupRowDraft()) else next)
                            },
                            onAddRowFromKeyboard = { addNewRow() }
                        )
                    }
                }

                AddGroupItemRowButton(onClick = { addNewRow() })
                if (belowAddButtonContent != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    belowAddButtonContent()
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        } else {
            // Standalone scrollable rows (keeps backwards compatibility when not embedded)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(rows, key = { _, item -> item.id }) { index, row ->
                    GroupRowCard(
                        index = index,
                        row = row,
                        rows = rows,
                        amountRequesters = amountRequesters,
                        descriptionRequesters = descriptionRequesters,
                        onRowsChange = onRowsChange,
                        onRemoveRow = { idx, removed ->
                            lastRemovedRow = idx to removed
                            val next = rows.filterNot { it.id == removed.id }
                            onRowsChange(if (next.isEmpty()) listOf(GroupRowDraft()) else next)
                        },
                        onAddRowFromKeyboard = { addNewRow() }
                    )
                }

                item {
                    AddGroupItemRowButton(onClick = { addNewRow() })
                    if (belowAddButtonContent != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        belowAddButtonContent()
                    }
                }
            }
        }

        if (showInlineTotalBar) {
            GroupRecordingTotalBar(
                activeItemCount = activeItemCount,
                totalAmount = totalAmount,
                currency = currency
            )
        }
    }
}

private fun Modifier.clipSafeClickable(onClick: (() -> Unit)?): Modifier {
    return if (onClick != null) this.clickable(onClick = onClick) else this
}

@Composable
private fun AddGroupItemRowButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("group_add_row_button")
    ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.group_add_item_row))
    }
}

@Composable
private fun GroupRowCard(
    index: Int,
    row: GroupRowDraft,
    rows: List<GroupRowDraft>,
    amountRequesters: MutableMap<String, FocusRequester>,
    descriptionRequesters: MutableMap<String, FocusRequester>,
    onRowsChange: (List<GroupRowDraft>) -> Unit,
    onRemoveRow: (Int, GroupRowDraft) -> Unit,
    onAddRowFromKeyboard: () -> Unit
) {
    val amountReq = remember(row.id) {
        FocusRequester().also { amountRequesters[row.id] = it }
    }
    val descReq = remember(row.id) {
        FocusRequester().also { descriptionRequesters[row.id] = it }
    }
    DisposableEffect(row.id) {
        onDispose {
            amountRequesters.remove(row.id)
            descriptionRequesters.remove(row.id)
        }
    }

    val isError = row.hasAmountError
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (isError) 1.5.dp else 1.dp,
            color = if (isError) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("group_row_$index")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, top = 5.dp, bottom = 5.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = row.amountStr,
                    onValueChange = { raw ->
                        val formatted = formatAmountWithCommas(raw)
                        val next = rows.toMutableList()
                        val cur = next.getOrNull(index) ?: return@OutlinedTextField
                        next[index] = cur.copy(
                            amountStr = formatted,
                            hasAmountError = if (parseFormattedAmount(formatted) > 0.0) false else cur.hasAmountError
                        )
                        onRowsChange(next)
                    },
                    placeholder = { Text("0", fontSize = 14.sp) },
                    isError = isError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { runCatching { descReq.requestFocus() } }
                    ),
                    modifier = Modifier
                        .weight(0.40f)
                        .focusRequester(amountReq)
                        .testTag("group_row_amount_$index")
                )
                OutlinedTextField(
                    value = row.description,
                    onValueChange = { text ->
                        val next = rows.toMutableList()
                        val cur = next.getOrNull(index) ?: return@OutlinedTextField
                        next[index] = cur.copy(description = text)
                        onRowsChange(next)
                    },
                    placeholder = {
                        Text(
                            stringResource(R.string.group_item_name),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = {
                            val nextRow = rows.getOrNull(index + 1)
                            if (nextRow != null) {
                                amountRequesters[nextRow.id]?.let { runCatching { it.requestFocus() } }
                            } else {
                                onAddRowFromKeyboard()
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(0.60f)
                        .focusRequester(descReq)
                        .testTag("group_row_desc_$index")
                )
                IconButton(
                    onClick = { onRemoveRow(index, row) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("group_row_delete_$index")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.group_remove_item_cd, index + 1),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            if (isError) {
                Text(
                    text = stringResource(R.string.group_item_amount_err),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 12.dp, bottom = 6.dp)
                )
            }
        }
    }
}
