package com.example.ui.screens.settings

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AccountEntity
import com.example.domain.*
import com.example.ui.FinanceViewModel
import com.example.ui.screens.QuickEntryDialog
import com.example.ui.theme.*
import com.example.widget.QuickEntryWidgetProvider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetSettingsDetailView(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val widgetConfig by viewModel.widgetConfig.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val appMode by viewModel.appMode.collectAsState()
    val isPro = appMode == AppMode.PRO

    var selectedIconTab by remember { mutableIntStateOf(0) }
    var showTestQuickEntryDialog by remember { mutableStateOf(false) }

    val currentIconItem = remember(widgetConfig.selectedIconId) {
        WidgetIconRegistry.getIconById(widgetConfig.selectedIconId)
    }
    val currentThemeColor = remember(widgetConfig.colorTheme) {
        Color(widgetConfig.colorTheme.hexColor)
    }

    val financeIcons = remember {
        WidgetIconRegistry.allIcons.filter { it.category == WidgetIconCategory.FINANCE }
    }
    val lifestyleIcons = remember {
        WidgetIconRegistry.allIcons.filter { it.category == WidgetIconCategory.LIFESTYLE }
    }

    val expenseCategories = remember {
        CategoryRegistry.getOrderedExpenseCategories(context)
    }
    val incomeCategories = remember {
        CategoryRegistry.getOrderedIncomeCategories(context)
    }

    // Quick Entry Dialog test simulation
    if (showTestQuickEntryDialog) {
        QuickEntryDialog(
            widgetConfig = widgetConfig,
            accounts = accounts,
            baseCurrency = baseCurrency,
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
                        "Transfer: ${fromAcc.name} → ${toAcc.name}"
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
                showTestQuickEntryDialog = false
                Toast.makeText(context, "Entry recorded via Quick Entry!", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showTestQuickEntryDialog = false }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SlateGrey50),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. LIVE INTERACTIVE WIDGET SIMULATOR & PREVIEW CARD
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.2.dp, ForestGreenPrimary.copy(alpha = 0.35f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("widget_live_preview_card")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Screen Floating Widget",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = SlateGrey900
                            )
                            if (!isPro) {
                                Text(
                                    text = "Tap button to test instant transaction entry popup",
                                    fontSize = 11.5.sp,
                                    color = SlateGrey600
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PaleGreenContainer
                        ) {
                            Text(
                                text = "${widgetConfig.transparencyPercent}% OPAQUE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = ForestGreenPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Interactive Mock Phone Screen Simulator
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1E293B),
                        border = BorderStroke(1.dp, SlateGrey700),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                            // Simulated App screen background elements
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .align(Alignment.TopStart),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.2f), modifier = Modifier.size(16.dp)) {}
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("GFinance Screen", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.1f),
                                    modifier = Modifier.fillMaxWidth().height(36.dp)
                                ) {}
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.08f),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {}
                            }

                            // The Floating Green Button on Screen
                            Surface(
                                shape = CircleShape,
                                color = currentThemeColor.copy(alpha = widgetConfig.alphaFloat),
                                shadowElevation = 10.dp,
                                border = BorderStroke(2.dp, Color.White.copy(alpha = 0.85f)),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(widgetConfig.buttonSize.sizeDp.dp)
                                    .clickable { showTestQuickEntryDialog = true }
                                    .testTag("preview_floating_widget_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = currentIconItem.icon,
                                        contentDescription = "Test Quick Entry",
                                        tint = PureWhite,
                                        modifier = Modifier.size((widgetConfig.buttonSize.sizeDp * 0.45).dp)
                                    )
                                }
                            }
                        }
                    }

                    // Test and Pin actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showTestQuickEntryDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = currentThemeColor),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).testTag("test_quick_entry_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Test Quick Entry Popup", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            OutlinedButton(
                                onClick = {
                                    val appWidgetManager = context.getSystemService(AppWidgetManager::class.java)
                                    val myProvider = ComponentName(context, QuickEntryWidgetProvider::class.java)
                                    if (appWidgetManager != null && appWidgetManager.isRequestPinAppWidgetSupported) {
                                        appWidgetManager.requestPinAppWidget(myProvider, null, null)
                                        Toast.makeText(context, "Pinning GFinance Quick Entry Widget to Home Screen...", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Add widget via your home screen launcher menu", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ForestGreenPrimary),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreenPrimary),
                                modifier = Modifier.weight(1f).testTag("pin_widget_home_button")
                            ) {
                                Icon(Icons.Default.AddHome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pin to Home Screen", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 2. TRANSPARENCY & GREEN PALETTE CUSTOMIZATION
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, SlateGrey200),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Structure & Transparency",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = SlateGrey900
                    )

                    // Transparency Slider
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Widget Transparency",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = SlateGrey800
                            )
                            Text(
                                text = "${widgetConfig.transparencyPercent}% Opacity (${100 - widgetConfig.transparencyPercent}% Transparent)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = currentThemeColor
                            )
                        }

                        Slider(
                            value = widgetConfig.transparencyPercent.toFloat(),
                            onValueChange = { viewModel.setWidgetTransparency(it.toInt()) },
                            valueRange = 20f..100f,
                            steps = 15,
                            colors = SliderDefaults.colors(
                                thumbColor = currentThemeColor,
                                activeTrackColor = currentThemeColor,
                                inactiveTrackColor = PaleGreenContainer
                            ),
                            modifier = Modifier.testTag("widget_transparency_slider")
                        )

                        if (!isPro) {
                            Text(
                                text = "Adjust the slider to make the green floating button semi-transparent or fully solid on your screen.",
                                fontSize = 11.sp,
                                color = SlateGrey500
                            )
                        }
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Green Palette Selector
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Green Tone & Style",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = SlateGrey800
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WidgetGreenColor.values().forEach { greenColor ->
                                val isSelected = widgetConfig.colorTheme == greenColor
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(greenColor.hexColor),
                                    border = BorderStroke(
                                        2.5.dp,
                                        if (isSelected) SlateGrey900 else Color.Transparent
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clickable { viewModel.setWidgetColorTheme(greenColor) }
                                        .testTag("color_pill_${greenColor.id}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = PureWhite,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Button Size
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Button Size",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = SlateGrey800
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WidgetButtonSize.values().forEach { size ->
                                val isSelected = widgetConfig.buttonSize == size
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) PaleGreenContainer else SlateGrey50,
                                    border = BorderStroke(
                                        1.5.dp,
                                        if (isSelected) ForestGreenPrimary else SlateGrey200
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { viewModel.setWidgetButtonSize(size) }
                                        .testTag("size_button_${size.id}")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = size.displayName,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) ForestGreenPrimary else SlateGrey800
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Toggle: Floating Button On Screen in App
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Show Floating Widget on Screen",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = SlateGrey900
                            )
                            if (!isPro) {
                                Text(
                                    text = "Keeps this quick entry button floating on the screen across the app",
                                    fontSize = 11.sp,
                                    color = SlateGrey600
                                )
                            }
                        }
                        Switch(
                            checked = widgetConfig.showInAppFloatingButton,
                            onCheckedChange = { viewModel.setWidgetInAppFloatingButton(it) },
                            modifier = Modifier.testTag("toggle_in_app_floating_widget")
                        )
                    }
                }
            }
        }

        // 3. ICON SELECTION (FINANCE VS LIFESTYLE ICONS)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, SlateGrey200),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Widget Icon Structure",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = SlateGrey900
                        )
                        Text(
                            text = currentIconItem.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = currentThemeColor
                        )
                    }

                    if (!isPro) {
                        Text(
                            text = "Select an icon representing your primary usage structure — Finance or Lifestyle:",
                            fontSize = 11.5.sp,
                            color = SlateGrey600
                        )
                    }

                    // Tabs: Finance Icons vs Lifestyle Icons
                    TabRow(
                        selectedTabIndex = selectedIconTab,
                        containerColor = SlateGrey100,
                        contentColor = currentThemeColor,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).height(42.dp)
                    ) {
                        Tab(
                            selected = selectedIconTab == 0,
                            onClick = { selectedIconTab = 0 },
                            text = { Text("💰 Finance (${financeIcons.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                        )
                        Tab(
                            selected = selectedIconTab == 1,
                            onClick = { selectedIconTab = 1 },
                            text = { Text("🌟 Lifestyle (${lifestyleIcons.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                        )
                    }

                    val activeIconList = if (selectedIconTab == 0) financeIcons else lifestyleIcons

                    // Grid of icons
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeIconList.chunked(3).forEach { rowIcons ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowIcons.forEach { iconItem ->
                                    val isSelected = widgetConfig.selectedIconId.equals(iconItem.id, ignoreCase = true)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) PaleGreenContainer else SlateGrey50,
                                        border = BorderStroke(
                                            1.5.dp,
                                            if (isSelected) currentThemeColor else SlateGrey200
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { viewModel.setWidgetIcon(iconItem.id) }
                                            .testTag("widget_icon_${iconItem.id}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = if (isSelected) currentThemeColor else SlateGrey200,
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = iconItem.icon,
                                                        contentDescription = iconItem.name,
                                                        tint = if (isSelected) PureWhite else SlateGrey700,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = iconItem.name,
                                                fontSize = 10.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) currentThemeColor else SlateGrey800,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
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

        // 4. DEFAULT ACCOUNT & CATEGORY PRE-SELECTION
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, SlateGrey200),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Default Pre-selections",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = SlateGrey900
                    )

                    if (!isPro) {
                        Text(
                            text = "Set what is automatically pre-selected when you tap the floating widget for fastest 1-second entry:",
                            fontSize = 11.5.sp,
                            color = SlateGrey600
                        )
                    }

                    // Default Entry Type (Expense vs Income)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Default Entry Type:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SlateGrey700)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("EXPENSE" to "Expense", "INCOME" to "Income").forEach { (typeKey, typeLabel) ->
                                val isSelected = widgetConfig.defaultEntryType == typeKey
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) (if (typeKey == "EXPENSE") CrimsonExpense.copy(alpha = 0.15f) else PaleGreenContainer) else SlateGrey50,
                                    border = BorderStroke(1.5.dp, if (isSelected) (if (typeKey == "EXPENSE") CrimsonExpense else ForestGreenPrimary) else SlateGrey200),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { viewModel.setWidgetDefaultEntryType(typeKey) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = typeLabel,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) (if (typeKey == "EXPENSE") CrimsonExpense else ForestGreenPrimary) else SlateGrey700,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Default Account Selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Default Account:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SlateGrey700)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            accounts.forEach { acc ->
                                val isSelected = widgetConfig.defaultAccountId == acc.id
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.setWidgetDefaultAccount(acc.id, acc.name) },
                                    label = { Text("${acc.name} (${acc.currency})", fontSize = 11.5.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                                    leadingIcon = if (isSelected) {
                                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PaleGreenContainer,
                                        selectedLabelColor = ForestGreenPrimary
                                    )
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Default Category Selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Default Category:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SlateGrey700)
                        val categoriesForType = if (widgetConfig.defaultEntryType == "EXPENSE") expenseCategories else incomeCategories
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            categoriesForType.forEach { cat ->
                                val isSelected = widgetConfig.defaultCategoryName.equals(cat, ignoreCase = true)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.setWidgetDefaultCategory(0L, cat) },
                                    label = { Text(cat, fontSize = 11.5.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) },
                                    leadingIcon = if (isSelected) {
                                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PaleGreenContainer,
                                        selectedLabelColor = ForestGreenPrimary
                                    )
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Toggle: Show Quick Amount Presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Quick Amount Presets",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = SlateGrey900
                            )
                            if (!isPro) {
                                Text(
                                    text = "Show +1,000, +5,000, +10,000 preset chips inside the popup",
                                    fontSize = 11.sp,
                                    color = SlateGrey600
                                )
                            }
                        }
                        Switch(
                            checked = widgetConfig.showQuickAmountPresets,
                            onCheckedChange = { show ->
                                viewModel.updateWidgetConfig { copy(showQuickAmountPresets = show) }
                            }
                        )
                    }

                    HorizontalDivider(color = SlateGrey100)

                    // Setting: Quick Entry Default Note
                    Column(
                        modifier = Modifier.fillMaxWidth().testTag("quick_entry_default_note_section"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Default Note",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    color = SlateGrey900
                                )
                                Text(
                                    text = "Automatically appear in every new Quick Entry transaction",
                                    fontSize = 11.sp,
                                    color = SlateGrey600
                                )
                            }
                            Switch(
                                checked = widgetConfig.useDefaultNote,
                                onCheckedChange = { enable ->
                                    viewModel.updateWidgetConfig { copy(useDefaultNote = enable) }
                                },
                                modifier = Modifier.testTag("use_default_note_switch")
                            )
                        }

                        if (widgetConfig.useDefaultNote) {
                            OutlinedTextField(
                                value = widgetConfig.defaultNote,
                                onValueChange = { newNote ->
                                    viewModel.updateWidgetConfig { copy(defaultNote = newNote) }
                                },
                                placeholder = { Text("e.g. Daily Expense") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("default_note_input_field"),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ForestGreenPrimary,
                                    unfocusedBorderColor = SlateGrey300
                                )
                            )
                            Text(
                                text = "☑ Uses this default note for new entries (editable per entry)",
                                fontSize = 11.sp,
                                color = ForestGreenPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // 5. HOME SCREEN WIDGET ADDITION GUIDE
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, SlateGrey200),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Widgets, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "How to add on your Phone's Home Screen",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = SlateGrey900
                        )
                    }

                    Text(
                        text = "1. Long press on any empty space on your Android home screen launcher.\n" +
                                "2. Tap 'Widgets' from the popup menu.\n" +
                                "3. Scroll to 'GFinance' and drag the green floating button onto your screen.\n" +
                                "4. Whenever you tap the floating widget on your home screen, it pops up the quick entry dialog instantly without opening the full application!",
                        fontSize = 12.sp,
                        color = SlateGrey700,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}
