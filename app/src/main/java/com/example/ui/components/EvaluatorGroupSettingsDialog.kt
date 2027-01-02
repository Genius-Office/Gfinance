package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.domain.CategoryRegistry
import com.example.ui.FinanceViewModel
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey300
import com.example.ui.theme.SlateGrey400
import com.example.ui.theme.ensureDarkSurfaceReadable

fun parseHexColor(hex: String, fallback: Color = Color(0xFFFB8C00)): Color {
    return try {
        val clean = hex.removePrefix("#")
        val colorLong = clean.toLong(16)
        if (clean.length == 6) {
            Color(colorLong or 0x00000000FF000000)
        } else {
            Color(colorLong)
        }
    } catch (e: Exception) {
        fallback
    }
}

private val PRESET_GROUP_COLORS = listOf(
    "#E53935", // Red
    "#FB8C00", // Orange
    "#00897B", // Emerald Teal
    "#1E88E5", // Sky Blue
    "#8E24AA", // Purple
    "#3949AB", // Indigo
    "#D81B60", // Pink
    "#43A047"  // Green
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EvaluatorGroupSettingsDialog(
    viewModel: FinanceViewModel,
    onDismiss: () -> Unit
) {
    val expenseGroups by viewModel.expenseGroups.collectAsState()
    val categoryGroupMap by viewModel.expenseCategoryGroupMap.collectAsState()
    val transactions by viewModel.transactions.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Distribute Expenses, 1: Manage Groups
    var searchQuery by remember { mutableStateOf("") }
    var showResetConfirmDialog by remember { mutableStateOf(false) }

    // New group creation state
    var newGroupName by remember { mutableStateOf("") }
    var newGroupDesc by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf(PRESET_GROUP_COLORS[0]) }

    // New custom expense mapping state
    var showAddCategoryField by remember { mutableStateOf(false) }
    var newCategoryInput by remember { mutableStateOf("") }
    var newCategorySelectedGroup by remember { mutableStateOf(expenseGroups.firstOrNull()?.name ?: "Essentials") }
    var newCategoryGroupMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(expenseGroups) {
        if (expenseGroups.isNotEmpty() && expenseGroups.none { it.name.equals(newCategorySelectedGroup, ignoreCase = true) }) {
            newCategorySelectedGroup = expenseGroups.first().name
        }
    }

    // Extract all known expense categories
    val allExpenseCategories = remember(transactions, categoryGroupMap) {
        val fromTx = transactions.filter {
            it.type.equals("EXPENSE", ignoreCase = true) ||
                    (!it.type.equals("INCOME", ignoreCase = true) && !it.type.equals("TRANSFER", ignoreCase = true))
        }.map { it.category.trim() }.filter { it.isNotBlank() }

        val fromRegistry = CategoryRegistry.expenseCategories.keys + CategoryRegistry.expenseCategories.values.flatten()
        val fromMap = categoryGroupMap.keys

        (fromTx + fromRegistry + fromMap).distinct().sorted()
    }

    val filteredCategories = remember(allExpenseCategories, searchQuery) {
        if (searchQuery.isBlank()) allExpenseCategories
        else allExpenseCategories.filter { it.contains(searchQuery, ignoreCase = true) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
                .imePadding()
                .clip(RoundedCornerShape(16.dp))
                .testTag("evaluator_group_settings_dialog"),
            color = Color(0xFF1E1E24)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = null,
                            tint = Color(0xFFA78BFA),
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.eval_groups_title),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )
                            Text(
                                text = stringResource(R.string.eval_groups_subtitle),
                                color = SlateGrey400,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_evaluator_settings_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close), tint = SlateGrey300)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Tabs: [ Distribute Expenses ] [ Manage Groups ]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF2A2A35))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedTab = 0 }
                            .testTag("evaluator_tab_distribute"),
                        color = if (selectedTab == 0) Color(0xFF8B5CF6).copy(alpha = 0.35f) else Color.Transparent,
                        border = if (selectedTab == 0) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA78BFA)) else null,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Category,
                                contentDescription = null,
                                tint = if (selectedTab == 0) Color(0xFFDDD6FE) else Color.LightGray,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.eval_groups_tab_distribute),
                                color = if (selectedTab == 0) Color.White else Color.LightGray,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedTab = 1 }
                            .testTag("evaluator_tab_groups"),
                        color = if (selectedTab == 1) Color(0xFF8B5CF6).copy(alpha = 0.35f) else Color.Transparent,
                        border = if (selectedTab == 1) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFA78BFA)) else null,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.GroupWork,
                                contentDescription = null,
                                tint = if (selectedTab == 1) Color(0xFFDDD6FE) else Color.LightGray,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.eval_groups_tab_groups, expenseGroups.size),
                                color = if (selectedTab == 1) Color.White else Color.LightGray,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Content
                if (selectedTab == 0) {
                    // TAB 0: Distribute Expenses
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.eval_groups_distribute_hint),
                            color = Color.LightGray,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )

                        // Search & Add bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(stringResource(R.string.eval_groups_filter_hint), fontSize = 12.sp, color = SlateGrey400) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("evaluator_search_expense_input"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color(0xFFA78BFA),
                                    unfocusedBorderColor = Color(0xFF3E3E4E),
                                    focusedTextColor = PureWhite,
                                    unfocusedTextColor = PureWhite,
                                    focusedContainerColor = Color(0xFF16161C),
                                    unfocusedContainerColor = Color(0xFF16161C)
                                ),
                                shape = RoundedCornerShape(8.dp),
                                textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.action_clear), tint = SlateGrey400, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            )

                            IconButton(
                                onClick = { showAddCategoryField = !showAddCategoryField },
                                modifier = Modifier
                                    .background(Color(0xFF2E2E3A), RoundedCornerShape(8.dp))
                                    .size(48.dp)
                                    .testTag("toggle_add_category_button")
                            ) {
                                Icon(
                                    imageVector = if (showAddCategoryField) Icons.Default.Close else Icons.Default.Add,
                                    contentDescription = stringResource(R.string.eval_groups_add_cat),
                                    tint = PureWhite
                                )
                            }
                        }

                        // Expandable inline form to add/map a new category
                        if (showAddCategoryField) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = Color(0xFF262632),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(stringResource(R.string.eval_groups_add_custom_title), fontSize = 12.sp, color = PureWhite, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    OutlinedTextField(
                                        value = newCategoryInput,
                                        onValueChange = { newCategoryInput = it },
                                        placeholder = { Text(stringResource(R.string.eval_groups_expense_name_hint), fontSize = 12.sp, color = SlateGrey400) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = Color(0xFFA78BFA),
                                            unfocusedBorderColor = Color(0xFF3E3E4E),
                                            focusedTextColor = PureWhite,
                                            unfocusedTextColor = PureWhite,
                                            focusedContainerColor = Color(0xFF16161C),
                                            unfocusedContainerColor = Color(0xFF16161C)
                                        ),
                                        shape = RoundedCornerShape(6.dp),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.5.sp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val selectedGroupObj = expenseGroups.find {
                                            it.name.equals(newCategorySelectedGroup, ignoreCase = true)
                                        } ?: expenseGroups.firstOrNull()
                                        val selectedGroupColor = parseHexColor(
                                            selectedGroupObj?.colorHex ?: "#FB8C00"
                                        ).ensureDarkSurfaceReadable()

                                        Box(modifier = Modifier.weight(1f)) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = selectedGroupColor.copy(alpha = 0.18f),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, selectedGroupColor),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(44.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { newCategoryGroupMenuExpanded = true }
                                                    .testTag("new_category_group_selector")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(horizontal = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .background(selectedGroupColor, CircleShape)
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = selectedGroupObj?.name ?: newCategorySelectedGroup,
                                                            color = PureWhite,
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 12.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Icon(
                                                        Icons.Default.ArrowDropDown,
                                                        contentDescription = stringResource(R.string.action_select),
                                                        tint = Color.LightGray,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }

                                            DropdownMenu(
                                                expanded = newCategoryGroupMenuExpanded,
                                                onDismissRequest = { newCategoryGroupMenuExpanded = false },
                                                modifier = Modifier.background(Color(0xFF2A2A35))
                                            ) {
                                                expenseGroups.forEach { grp ->
                                                    val grpColor = parseHexColor(grp.colorHex)
                                                    val isSel = grp.name.equals(newCategorySelectedGroup, ignoreCase = true)
                                                    DropdownMenuItem(
                                                        text = {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(8.dp)
                                                                        .background(grpColor, CircleShape)
                                                                )
                                                                Spacer(modifier = Modifier.width(8.dp))
                                                                Text(
                                                                    text = grp.name,
                                                                    color = Color.White,
                                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                                    fontSize = 12.sp
                                                                )
                                                            }
                                                        },
                                                        onClick = {
                                                            newCategorySelectedGroup = grp.name
                                                            newCategoryGroupMenuExpanded = false
                                                        },
                                                        leadingIcon = {
                                                            if (isSel) {
                                                                Icon(
                                                                    Icons.Default.Check,
                                                                    contentDescription = null,
                                                                    tint = grpColor,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        Button(
                                            onClick = {
                                                if (newCategoryInput.isNotBlank()) {
                                                    viewModel.setCategoryExpenseGroup(newCategoryInput.trim(), newCategorySelectedGroup)
                                                    newCategoryInput = ""
                                                    showAddCategoryField = false
                                                }
                                            },
                                            shape = RoundedCornerShape(6.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF7C3AED),
                                                contentColor = PureWhite
                                            ),
                                            modifier = Modifier.height(44.dp)
                                        ) {
                                            Text(stringResource(R.string.eval_groups_assign_btn), fontSize = 12.sp, color = PureWhite)
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // List of categories with group selector
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(filteredCategories, key = { idx, cat -> "${idx}_$cat" }) { _, category ->
                                val currentGroupName = categoryGroupMap[category] ?: "Essentials"
                                val currentGroup = expenseGroups.find { it.name.equals(currentGroupName, ignoreCase = true) }
                                    ?: expenseGroups.firstOrNull()
                                val groupColor = parseHexColor(currentGroup?.colorHex ?: "#FB8C00").ensureDarkSurfaceReadable()

                                var menuExpanded by remember { mutableStateOf(false) }

                                Surface(
                                    color = Color(0xFF272732),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = category,
                                                color = PureWhite,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = stringResource(R.string.eval_groups_group_val, currentGroup?.name ?: currentGroupName),
                                                color = SlateGrey400,
                                                fontSize = 10.5.sp
                                            )
                                        }

                                        // Group selector chip / dropdown
                                        Box {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = groupColor.copy(alpha = 0.2f),
                                                border = androidx.compose.foundation.BorderStroke(1.dp, groupColor),
                                                modifier = Modifier
                                                    .clickable { menuExpanded = true }
                                                    .testTag("group_select_button_$category")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .background(groupColor, CircleShape)
                                                    )
                                                    Spacer(modifier = Modifier.width(5.dp))
                                                    Text(
                                                        text = currentGroup?.name ?: currentGroupName,
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp
                                                    )
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    Icon(
                                                        Icons.Default.ArrowDropDown,
                                                        contentDescription = null,
                                                        tint = Color.LightGray,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }

                                            DropdownMenu(
                                                expanded = menuExpanded,
                                                onDismissRequest = { menuExpanded = false },
                                                modifier = Modifier.background(Color(0xFF2A2A35))
                                            ) {
                                                expenseGroups.forEach { grp ->
                                                    val grpColor = parseHexColor(grp.colorHex)
                                                    val isSelected = grp.name.equals(currentGroupName, ignoreCase = true)
                                                    DropdownMenuItem(
                                                        text = {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                Box(modifier = Modifier.size(8.dp).background(grpColor, CircleShape))
                                                                Spacer(modifier = Modifier.width(8.dp))
                                                                Text(
                                                                    text = grp.name,
                                                                    color = Color.White,
                                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                                    fontSize = 12.sp
                                                                )
                                                            }
                                                        },
                                                        onClick = {
                                                            viewModel.setCategoryExpenseGroup(category, grp.name)
                                                            menuExpanded = false
                                                        },
                                                        leadingIcon = {
                                                            if (isSelected) {
                                                                Icon(Icons.Default.Check, contentDescription = null, tint = grpColor, modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // TAB 1: Manage Groups
                    Column(
                        modifier = Modifier
                            .weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.eval_groups_manage_hint),
                            color = Color.LightGray,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )

                        // Existing groups list
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(expenseGroups, key = { idx, grp -> "${idx}_${grp.name}" }) { _, group ->
                                val color = parseHexColor(group.colorHex).ensureDarkSurfaceReadable()
                                Surface(
                                    color = Color(0xFF272732),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .background(color, CircleShape)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = group.name,
                                                        color = PureWhite,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp
                                                    )
                                                    if (group.isDefault) {
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Surface(
                                                            color = Color(0xFF383848),
                                                            shape = RoundedCornerShape(4.dp)
                                                        ) {
                                                            Text(
                                                                text = stringResource(R.string.eval_groups_default_badge),
                                                                color = SlateGrey300,
                                                                fontSize = 9.sp,
                                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                if (group.description.isNotBlank()) {
                                                    Text(
                                                        text = group.description,
                                                        color = SlateGrey400,
                                                        fontSize = 10.5.sp,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }

                                        if (!group.isDefault) {
                                            IconButton(
                                                onClick = { viewModel.deleteExpenseGroup(group.name) },
                                                modifier = Modifier.size(40.dp).testTag("delete_group_${group.name}")
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = stringResource(R.string.eval_groups_delete_cd),
                                                    tint = Color(0xFFF87171),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Card: Add New Group Form
                            item {
                                Surface(
                                    color = Color(0xFF262632),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = stringResource(R.string.eval_groups_add_new_title),
                                            color = PureWhite,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))

                                        OutlinedTextField(
                                            value = newGroupName,
                                            onValueChange = { newGroupName = it },
                                            placeholder = { Text(stringResource(R.string.eval_groups_name_hint), fontSize = 12.sp, color = SlateGrey400) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth().testTag("new_group_name_input"),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = Color(0xFFA78BFA),
                                                unfocusedBorderColor = Color(0xFF3E3E4E),
                                                focusedTextColor = PureWhite,
                                                unfocusedTextColor = PureWhite,
                                                focusedContainerColor = Color(0xFF16161C),
                                                unfocusedContainerColor = Color(0xFF16161C)
                                            ),
                                            shape = RoundedCornerShape(6.dp),
                                            textStyle = LocalTextStyle.current.copy(fontSize = 12.5.sp)
                                        )

                                        Spacer(modifier = Modifier.height(6.dp))

                                        OutlinedTextField(
                                            value = newGroupDesc,
                                            onValueChange = { newGroupDesc = it },
                                            placeholder = { Text(stringResource(R.string.eval_groups_desc_hint), fontSize = 12.sp, color = SlateGrey400) },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedBorderColor = Color(0xFFA78BFA),
                                                unfocusedBorderColor = Color(0xFF3E3E4E),
                                                focusedTextColor = PureWhite,
                                                unfocusedTextColor = PureWhite,
                                                focusedContainerColor = Color(0xFF16161C),
                                                unfocusedContainerColor = Color(0xFF16161C)
                                            ),
                                            shape = RoundedCornerShape(6.dp),
                                            textStyle = LocalTextStyle.current.copy(fontSize = 12.5.sp)
                                        )

                                        Spacer(modifier = Modifier.height(8.dp))

                                        // Color picker with 40.dp touch targets and crisp 26.dp centered swatches
                                        Text(stringResource(R.string.eval_groups_pick_color), fontSize = 11.sp, color = SlateGrey300)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            PRESET_GROUP_COLORS.forEach { hex ->
                                                val c = parseHexColor(hex)
                                                val isSelected = selectedColorHex == hex
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(CircleShape)
                                                        .clickable { selectedColorHex = hex },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .background(c)
                                                            .border(
                                                                width = if (isSelected) 2.5.dp else 0.dp,
                                                                color = if (isSelected) PureWhite else Color.Transparent,
                                                                shape = CircleShape
                                                            )
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))

                                        Button(
                                            onClick = {
                                                if (newGroupName.isNotBlank()) {
                                                    viewModel.addExpenseGroup(newGroupName.trim(), selectedColorHex, newGroupDesc.trim())
                                                    newGroupName = ""
                                                    newGroupDesc = ""
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth().height(44.dp).testTag("add_group_submit_button"),
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF7C3AED),
                                                contentColor = PureWhite
                                            )
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.eval_groups_add_btn), fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = PureWhite)
                                        }
                                    }
                                }
                            }

                            // Reset defaults button
                            item {
                                TextButton(
                                    onClick = { showResetConfirmDialog = true },
                                    modifier = Modifier.fillMaxWidth().testTag("reset_evaluator_groups_button")
                                ) {
                                    Icon(Icons.Default.Restore, contentDescription = null, tint = SlateGrey400, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.eval_groups_reset_btn), color = SlateGrey400, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bottom Action Button: Done
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("evaluator_settings_done_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2A2A35),
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_done), color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            }
        }
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            title = { Text(stringResource(R.string.eval_groups_reset_title), fontWeight = FontWeight.Bold) },
            text = {
                Text(stringResource(R.string.eval_groups_reset_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetExpenseGroupsToDefault()
                        showResetConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = PureWhite)
                ) {
                    Text(stringResource(R.string.eval_groups_reset_confirm), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
