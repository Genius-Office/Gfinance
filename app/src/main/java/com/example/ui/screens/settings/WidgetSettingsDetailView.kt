package com.example.ui.screens.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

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
    val currentThemeColor = remember(widgetConfig.colorTheme, widgetConfig.customColorHex) {
        Color(widgetConfig.resolvedColorHex)
    }
    var showCustomColorPicker by remember {
        mutableStateOf(widgetConfig.colorTheme == WidgetGreenColor.CUSTOM)
    }
    LaunchedEffect(widgetConfig.colorTheme) {
        if (widgetConfig.colorTheme == WidgetGreenColor.CUSTOM) {
            showCustomColorPicker = true
        }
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

    val dataEntryConfig by viewModel.dataEntryConfig.collectAsState()

    // Quick Entry Dialog test simulation (synced live with Quick Entry settings & catalog)
    if (showTestQuickEntryDialog) {
        val qeAccounts by viewModel.quickEntryAccounts.collectAsState()
        val qeExpCats by viewModel.quickEntryExpenseCategories.collectAsState()
        val qeIncCats by viewModel.quickEntryIncomeCategories.collectAsState()
        val allTxs by viewModel.transactions.collectAsState()
        val qeConfig by viewModel.quickEntryConfig.collectAsState()
        QuickEntryDialog(
            widgetConfig = widgetConfig,
            accounts = qeAccounts,
            baseCurrency = baseCurrency,
            dataEntryConfig = dataEntryConfig,
            expenseCategories = qeExpCats,
            incomeCategories = qeIncCats,
            transactions = allTxs,
            quickEntryConfig = qeConfig,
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
            .background(colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. LIVE INTERACTIVE WIDGET SIMULATOR & PREVIEW CARD
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.4f)),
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Screen Floating Widget",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = colorScheme.onSurface
                            )
                            if (!isPro) {
                                Text(
                                    text = "Tap button to test instant transaction entry popup",
                                    fontSize = 11.5.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${widgetConfig.transparencyPercent}% OPAQUE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Interactive Mock Phone Screen Simulator
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = financeColors.heroCardContainer,
                        border = BorderStroke(1.dp, financeColors.heroCardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .align(Alignment.TopStart),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = CircleShape, color = PureWhite.copy(alpha = 0.2f), modifier = Modifier.size(16.dp)) {}
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("GFinance Screen", color = PureWhite.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = PureWhite.copy(alpha = 0.1f),
                                    modifier = Modifier.fillMaxWidth().height(36.dp)
                                ) {}
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = PureWhite.copy(alpha = 0.08f),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {}
                            }

                            // The Floating Green Button on Screen
                            Surface(
                                shape = CircleShape,
                                color = currentThemeColor.copy(alpha = widgetConfig.alphaFloat),
                                shadowElevation = 10.dp,
                                border = BorderStroke(2.dp, PureWhite.copy(alpha = 0.85f)),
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
                                        tint = currentThemeColor.contrastingInk(),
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = currentThemeColor,
                                contentColor = currentThemeColor.contrastingInk()
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_quick_entry_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Test Quick Entry", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val appWidgetManager = context.getSystemService(AppWidgetManager::class.java)
                                        val myProvider = ComponentName(context, QuickEntryWidgetProvider::class.java)
                                        if (appWidgetManager != null && appWidgetManager.isRequestPinAppWidgetSupported) {
                                            appWidgetManager.requestPinAppWidget(myProvider, null, null)
                                            Toast.makeText(context, "Pinning GFinance Quick Entry Widget to Home Screen...", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Add widget via your home screen launcher menu", Toast.LENGTH_SHORT).show()
                                        }
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Add widget via your home screen launcher menu", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, colorScheme.primary),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pin_widget_home_button")
                            ) {
                                Icon(Icons.Default.AddHome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pin to Home", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // 2. TRANSPARENCY & GREEN PALETTE CUSTOMIZATION
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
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
                        color = colorScheme.onSurface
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
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "${widgetConfig.transparencyPercent}% Opacity (${100 - widgetConfig.transparencyPercent}% Transparent)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary
                            )
                        }

                        Slider(
                            value = widgetConfig.transparencyPercent.toFloat(),
                            onValueChange = { viewModel.setWidgetTransparency(it.toInt()) },
                            valueRange = 20f..100f,
                            steps = 15,
                            colors = SliderDefaults.colors(
                                thumbColor = colorScheme.primary,
                                activeTrackColor = colorScheme.primary,
                                inactiveTrackColor = colorScheme.surfaceVariant
                            ),
                            modifier = Modifier.testTag("widget_transparency_slider")
                        )

                        if (!isPro) {
                            Text(
                                text = "Adjust the slider to make the floating button semi-transparent or fully solid on your screen.",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Widget Color Palette Selector (Dark Navy, Dark Green, Classics & Custom Color)
                    val activeHexString = remember(widgetConfig.resolvedColorHex) {
                        String.format("#%06X", (widgetConfig.resolvedColorHex and 0x00FFFFFFL))
                    }
                    val activeColorLabel = remember(widgetConfig.colorTheme, activeHexString) {
                        if (widgetConfig.colorTheme == WidgetGreenColor.CUSTOM) {
                            "Custom ($activeHexString)"
                        } else {
                            "${widgetConfig.colorTheme.displayName} • $activeHexString"
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Widget Color & Style",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                color = colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = currentThemeColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, currentThemeColor.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = activeHexString,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        // Preset theme rows (including Dark Navy & Dark Green)
                        val presetThemes = remember {
                            listOf(
                                WidgetGreenColor.DARK_NAVY,
                                WidgetGreenColor.DARK_GREEN,
                                WidgetGreenColor.FOREST_GREEN,
                                WidgetGreenColor.EMERALD,
                                WidgetGreenColor.DEEP_JADE,
                                WidgetGreenColor.NEON_MINT
                            )
                        }

                        presetThemes.chunked(3).forEach { rowColors ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowColors.forEach { preset ->
                                    val isSelected = widgetConfig.colorTheme == preset
                                    val swatchColor = Color(preset.hexColor)
                                    val shortLabel = when (preset) {
                                        WidgetGreenColor.DARK_NAVY -> "Dark Navy"
                                        WidgetGreenColor.DARK_GREEN -> "Dark Green"
                                        WidgetGreenColor.FOREST_GREEN -> "Forest"
                                        WidgetGreenColor.EMERALD -> "Emerald"
                                        WidgetGreenColor.DEEP_JADE -> "Deep Jade"
                                        WidgetGreenColor.NEON_MINT -> "Mint"
                                        WidgetGreenColor.CUSTOM -> "Custom"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) swatchColor else financeColors.cardBorder
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                viewModel.setWidgetColorTheme(preset)
                                                showCustomColorPicker = false
                                            }
                                            .testTag("color_pill_${preset.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(swatchColor)
                                                    .border(1.dp, PureWhite.copy(alpha = 0.6f), CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = "Selected $shortLabel",
                                                        tint = swatchColor.contrastingInk(),
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = shortLabel,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Custom Favorite Color trigger button
                        val isCustomSelected = widgetConfig.colorTheme == WidgetGreenColor.CUSTOM
                        val customSwatchColor = Color(widgetConfig.customColorHex)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCustomSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = if (isCustomSelected || showCustomColorPicker) 2.dp else 1.dp,
                                color = if (isCustomSelected) customSwatchColor else if (showCustomColorPicker) colorScheme.primary else financeColors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (!isCustomSelected) {
                                        viewModel.setWidgetCustomColor(widgetConfig.customColorHex)
                                        showCustomColorPicker = true
                                    } else {
                                        showCustomColorPicker = !showCustomColorPicker
                                    }
                                }
                                .testTag("color_pill_custom")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(customSwatchColor)
                                            .border(1.dp, PureWhite.copy(alpha = 0.7f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isCustomSelected) Icons.Default.Check else Icons.Default.Palette,
                                            contentDescription = "Custom Color",
                                            tint = customSwatchColor.contrastingInk(),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "Customize Favorite Color",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCustomSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                        )
                                        Text(
                                            text = activeColorLabel,
                                            fontSize = 10.5.sp,
                                            color = if (isCustomSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (showCustomColorPicker) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (showCustomColorPicker) "Hide custom color picker" else "Show custom color picker",
                                    tint = if (isCustomSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Inline Custom Color Picker (Quick Swatches + RGB Sliders + Hex Input)
                        AnimatedVisibility(visible = showCustomColorPicker) {
                            WidgetCustomColorPicker(
                                currentColorHex = widgetConfig.customColorHex,
                                iconVector = currentIconItem.icon,
                                onColorSelected = { newHex ->
                                    viewModel.setWidgetCustomColor(newHex)
                                }
                            )
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Button Size
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Button Size",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            color = colorScheme.onSurface
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WidgetButtonSize.values().forEach { size ->
                                val isSelected = widgetConfig.buttonSize == size
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        1.5.dp,
                                        if (isSelected) colorScheme.primary else financeColors.cardBorder
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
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
                                            color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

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
                                color = colorScheme.onSurface
                            )
                            if (!isPro) {
                                Text(
                                    text = "Keeps this quick entry button floating on the screen across the app",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = widgetConfig.showInAppFloatingButton,
                            onCheckedChange = { viewModel.setWidgetInAppFloatingButton(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary),
                            modifier = Modifier.testTag("toggle_in_app_floating_widget")
                        )
                    }
                }
            }
        }

        // 3. ICON SELECTION (FINANCE VS LIFESTYLE ICONS)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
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
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = currentIconItem.name,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                    }

                    if (!isPro) {
                        Text(
                            text = "Select an icon representing your primary usage structure — Finance or Lifestyle:",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }

                    // Tabs: Finance Icons vs Lifestyle Icons
                    TabRow(
                        selectedTabIndex = selectedIconTab,
                        containerColor = colorScheme.surfaceVariant,
                        contentColor = colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .height(42.dp)
                    ) {
                        Tab(
                            selected = selectedIconTab == 0,
                            onClick = { selectedIconTab = 0 },
                            text = { Text("💰 Finance (${financeIcons.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) }
                        )
                        Tab(
                            selected = selectedIconTab == 1,
                            onClick = { selectedIconTab = 1 },
                            text = { Text("🌟 Lifestyle (${lifestyleIcons.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) }
                        )
                    }

                    val activeIconList = if (selectedIconTab == 0) financeIcons else lifestyleIcons

                    // Grid of icons (with balanced spacers for trailing 1-2 item rows)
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
                                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            1.5.dp,
                                            if (isSelected) colorScheme.primary else financeColors.cardBorder
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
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
                                                color = if (isSelected) currentThemeColor else colorScheme.surface,
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = iconItem.icon,
                                                        contentDescription = iconItem.name,
                                                        tint = if (isSelected) currentThemeColor.contrastingInk() else colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = iconItem.name,
                                                fontSize = 10.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                                repeat(3 - rowIcons.size) {
                                    Spacer(modifier = Modifier.weight(1f))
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
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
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
                        color = colorScheme.onSurface
                    )

                    if (!isPro) {
                        Text(
                            text = "Set what is automatically pre-selected when you tap the floating widget for fastest 1-second entry:",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }

                    // Default Entry Type (Expense vs Income)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Default Entry Type:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("EXPENSE" to "Expense", "INCOME" to "Income").forEach { (typeKey, typeLabel) ->
                                val isSelected = widgetConfig.defaultEntryType == typeKey
                                val activeBg = if (typeKey == "EXPENSE") financeColors.expenseContainer else financeColors.positiveContainer
                                val activeColor = if (typeKey == "EXPENSE") financeColors.expense else financeColors.positive
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) activeBg else colorScheme.surfaceVariant,
                                    border = BorderStroke(1.5.dp, if (isSelected) activeColor else financeColors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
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
                                            color = if (isSelected) activeColor else colorScheme.onSurface,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Default Account Selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Default Account:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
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
                                    label = {
                                        Text(
                                            "${acc.name} (${acc.currency})",
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 180.dp)
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = colorScheme.surfaceVariant,
                                        labelColor = colorScheme.onSurface,
                                        selectedContainerColor = colorScheme.primaryContainer,
                                        selectedLabelColor = colorScheme.onPrimaryContainer,
                                        selectedLeadingIconColor = colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Default Category Selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Default Category:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurfaceVariant)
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
                                    label = {
                                        Text(
                                            cat,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 160.dp)
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = colorScheme.surfaceVariant,
                                        labelColor = colorScheme.onSurface,
                                        selectedContainerColor = colorScheme.primaryContainer,
                                        selectedLabelColor = colorScheme.onPrimaryContainer,
                                        selectedLeadingIconColor = colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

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
                                color = colorScheme.onSurface
                            )
                            if (!isPro) {
                                Text(
                                    text = "Show +1,000, +5,000, +10,000 preset chips inside the popup",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = widgetConfig.showQuickAmountPresets,
                            onCheckedChange = { show ->
                                viewModel.updateWidgetConfig { copy(showQuickAmountPresets = show) }
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary)
                        )
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Setting: Quick Entry Default Note
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_entry_default_note_section"),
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
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "Automatically appear in every new Quick Entry transaction",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = widgetConfig.useDefaultNote,
                                onCheckedChange = { enable ->
                                    viewModel.updateWidgetConfig { copy(useDefaultNote = enable) }
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = PureWhite, checkedTrackColor = ForestGreenPrimary),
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
                                    focusedBorderColor = colorScheme.primary,
                                    unfocusedBorderColor = financeColors.cardBorder,
                                    focusedTextColor = colorScheme.onSurface,
                                    unfocusedTextColor = colorScheme.onSurface
                                )
                            )
                            Text(
                                text = "☑ Uses this default note for new entries (editable per entry)",
                                fontSize = 11.sp,
                                color = colorScheme.primary,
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
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Widgets, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "How to add on your Phone's Home Screen",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colorScheme.onSurface
                        )
                    }

                    Text(
                        text = "1. Long press on any empty space on your Android home screen launcher.\n" +
                            "2. Tap 'Widgets' from the popup menu.\n" +
                            "3. Scroll to 'GFinance' and drag the floating button onto your screen.\n" +
                            "4. Whenever you tap the floating widget on your home screen, it pops up the quick entry dialog instantly without opening the full application!",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetCustomColorPicker(
    currentColorHex: Long,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector,
    onColorSelected: (Long) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    val opaqueHex = (currentColorHex and 0x00FFFFFFL) or 0xFF000000L
    val red = ((opaqueHex shr 16) and 0xFFL).toInt()
    val green = ((opaqueHex shr 8) and 0xFFL).toInt()
    val blue = (opaqueHex and 0xFFL).toInt()
    val previewColor = Color(opaqueHex)

    var hexText by remember(opaqueHex) {
        mutableStateOf(String.format("#%06X", opaqueHex and 0x00FFFFFFL))
    }
    var hexError by remember { mutableStateOf(false) }

    val favoriteSwatches = remember {
        listOf(
            0xFF0F2540L to "Navy",
            0xFF1E3A8AL to "Royal Blue",
            0xFF4338CAL to "Indigo",
            0xFF0F766EL to "Teal",
            0xFF0B3B24L to "Dark Green",
            0xFF7F1D1DL to "Burgundy",
            0xFFBE123CL to "Crimson",
            0xFFB45309L to "Amber",
            0xFF6D28D9L to "Violet",
            0xFF334155L to "Slate"
        )
    }

    fun emitRgb(r: Int, g: Int, b: Int) {
        val next = 0xFF000000L or
            ((r.coerceIn(0, 255).toLong()) shl 16) or
            ((g.coerceIn(0, 255).toLong()) shl 8) or
            (b.coerceIn(0, 255).toLong())
        onColorSelected(next)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, financeColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("widget_custom_color_picker")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Live preview row + Hex code entry
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = previewColor,
                    border = BorderStroke(2.dp, PureWhite.copy(alpha = 0.85f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = iconVector,
                            contentDescription = "Custom color preview",
                            tint = previewColor.contrastingInk(),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = hexText,
                    onValueChange = { raw ->
                        val cleaned = raw.uppercase().filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }
                        val normalized = if (cleaned.startsWith("#")) cleaned.take(7) else "#${cleaned.take(6)}"
                        hexText = normalized
                        val digits = normalized.removePrefix("#")
                        if (digits.length == 6) {
                            val parsed = digits.toLongOrNull(16)
                            if (parsed != null) {
                                hexError = false
                                onColorSelected(0xFF000000L or parsed)
                            } else {
                                hexError = true
                            }
                        } else {
                            hexError = digits.isNotEmpty()
                        }
                    },
                    label = { Text("Hex Color") },
                    placeholder = { Text("#0F2540") },
                    isError = hexError,
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("widget_custom_hex_input")
                )
            }

            // Quick favorite color swatches
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Favorite Colors",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    favoriteSwatches.forEach { (hex, label) ->
                        val swatch = Color(hex)
                        val isMatch = (opaqueHex and 0x00FFFFFFL) == (hex and 0x00FFFFFFL)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable {
                                    hexError = false
                                    onColorSelected(hex)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (isMatch) 2.5.dp else 1.dp,
                                        color = if (isMatch) colorScheme.onSurface else PureWhite.copy(alpha = 0.55f),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isMatch) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected $label",
                                        tint = swatch.contrastingInk(),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // RGB Sliders for fine-tuning any favorite color
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RgbColorSliderRow(
                    label = "R",
                    value = red,
                    activeColor = Color(0xFFEF4444),
                    testTag = "widget_color_slider_r",
                    onValueChange = { emitRgb(it, green, blue) }
                )
                RgbColorSliderRow(
                    label = "G",
                    value = green,
                    activeColor = Color(0xFF10B981),
                    testTag = "widget_color_slider_g",
                    onValueChange = { emitRgb(red, it, blue) }
                )
                RgbColorSliderRow(
                    label = "B",
                    value = blue,
                    activeColor = Color(0xFF3B82F6),
                    testTag = "widget_color_slider_b",
                    onValueChange = { emitRgb(red, green, it) }
                )
            }
        }
    }
}

@Composable
private fun RgbColorSliderRow(
    label: String,
    value: Int,
    activeColor: Color,
    testTag: String,
    onValueChange: (Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = activeColor,
            modifier = Modifier.width(14.dp),
            textAlign = TextAlign.Center
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt()) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = activeColor,
                activeTrackColor = activeColor,
                inactiveTrackColor = colorScheme.outlineVariant
            ),
            modifier = Modifier
                .weight(1f)
                .testTag(testTag)
        )
        Text(
            text = value.toString(),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.width(28.dp),
            textAlign = TextAlign.End
        )
    }
}

