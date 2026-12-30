package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppLanguage
import com.example.domain.AppMode
import com.example.domain.CurrencyService
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*

private data class SettingsCategoryGroup(
    val title: String,
    val sections: List<SettingsSection>
)

private val settingsCategoryGroups = listOf(
    SettingsCategoryGroup(
        title = "APPEARANCE & GENERAL",
        sections = listOf(
            SettingsSection.DEFAULT_BASE_CURRENCY,
            SettingsSection.LANGUAGE_SETTINGS,
            SettingsSection.APP_MODE,
            SettingsSection.APPEARANCE_LAYOUT,
            SettingsSection.ANIMATIONS_AND_VISUAL_EFFECTS
        )
    ),
    SettingsCategoryGroup(
        title = "ACCOUNTS & STRATEGY",
        sections = listOf(
            SettingsSection.ACCOUNTS_AND_CATEGORIES,
            SettingsSection.ALLOCATION_AND_STRATEGY_FRAMEWORK,
            SettingsSection.TRANSFER_RATES_GUIDE_AND_AI
        )
    ),
    SettingsCategoryGroup(
        title = "AUTOMATION & WIDGETS",
        sections = listOf(
            SettingsSection.DATA_ENTRY_SETTINGS,
            SettingsSection.WIDGET_CUSTOMIZATION,
            SettingsSection.AUTO_ENTRIES_SMS_SENSOR,
            SettingsSection.ENTRY_REMINDERS
        )
    ),
    SettingsCategoryGroup(
        title = "SECURITY & PRIVACY",
        sections = listOf(
            SettingsSection.SECURITY_AND_APP_LOCK
        )
    ),
    SettingsCategoryGroup(
        title = "DATA MANAGEMENT",
        sections = listOf(
            SettingsSection.BACKUP_AND_RESTORE,
            SettingsSection.RESET_AND_FRESH_START
        )
    )
)

private val settingsSearchKeywords: Map<SettingsSection, String> = mapOf(
    SettingsSection.DEFAULT_BASE_CURRENCY to "currency money tzs usd eur gbp kes fx exchange rate converter symbol",
    SettingsSection.APP_MODE to "app mode learner pro compact simple advanced tutorial",
    SettingsSection.DATA_ENTRY_SETTINGS to "data entry group recording quick amounts defaults suggestions receipt recurrence",
    SettingsSection.WIDGET_CUSTOMIZATION to "widget home screen floating button quick entry shortcut transparency",
    SettingsSection.AUTO_ENTRIES_SMS_SENSOR to "sms sensor auto detect mpesa tigo airtel crdb nmb bank mobile money messages",
    SettingsSection.ACCOUNTS_AND_CATEGORIES to "accounts categories subcategories wallets banks mobile money cash expense income reorder drag hide merge delete others fees",
    SettingsSection.ACCOUNTS_AND_GROUPINGS to "accounts wallets banks mobile money cash savings transfer balance order",
    SettingsSection.ALLOCATION_AND_STRATEGY_FRAMEWORK to "allocation strategy 50/30/20 budget rules framework groups subdivisions",
    SettingsSection.CATEGORIES_AND_SUB_CATEGORIES to "categories subcategories expense income custom rearrange order",
    SettingsSection.TRANSFER_RATES_GUIDE_AND_AI to "transfer rates fees tariffs mpesa airtel mixx bank charges guide ai",
    SettingsSection.LANGUAGE_SETTINGS to "language swahili kiswahili english locale translate",
    SettingsSection.SECURITY_AND_APP_LOCK to "security privacy app lock pin biometric fingerprint screenshot flag_secure ai privacy cloud consent gemini",
    SettingsSection.APPEARANCE_LAYOUT to "layout bottom tabs navigation dashboard cards reorder shortcuts",
    SettingsSection.ANIMATIONS_AND_VISUAL_EFFECTS to "appearance theme dark mode light mode system default animations motion effects sync",
    SettingsSection.ENTRY_REMINDERS to "daily reminders notifications schedule alarm time entry",
    SettingsSection.BACKUP_AND_RESTORE to "cloud backup google drive restore export import excel xlsx csv mmbak json migration encryption passphrase recovery",
    SettingsSection.RESET_AND_FRESH_START to "reset fresh start clear delete wipe factory clean start afresh"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsMenuScreen(
    baseCurrency: String,
    accountsCount: Int,
    currentLanguage: AppLanguage = AppLanguage.ENGLISH,
    appMode: AppMode = AppMode.LEARNER,
    onSelectSetting: (SettingsSection) -> Unit,
    viewModel: FinanceViewModel? = null,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val isPro = appMode == AppMode.PRO

    var searchQuery by remember { mutableStateOf("") }

    val filteredGroups = remember(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            settingsCategoryGroups
        } else {
            val tokens = q.split(Regex("\\s+")).filter { it.isNotBlank() }
            settingsCategoryGroups.mapNotNull { group ->
                val matchesGroupTitle = group.title.lowercase().contains(q)
                val matchedSections = if (matchesGroupTitle) {
                    group.sections
                } else {
                    group.sections.filter { s ->
                        val haystack = "${s.title} ${s.subtitle} ${settingsSearchKeywords[s].orEmpty()}".lowercase()
                        haystack.contains(q) || tokens.all { token -> haystack.contains(token) }
                    }
                }
                if (matchedSections.isEmpty()) null else group.copy(sections = matchedSections)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .testTag("settings_portal_scroll"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Portal Header Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                border = BorderStroke(1.dp, financeColors.heroCardBorder),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Settings & Configuration",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Configure appearance, accounts, automation & cloud recovery",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey300
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = ForestGreenPrimary,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = null,
                                    tint = PureWhite,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = DarkNavyBorder)
                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = DarkNavyCard
                        ) {
                            Text(
                                text = "$baseCurrency ($currencySymbol)",
                                color = MintAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = DarkNavyCard
                        ) {
                            Text(
                                text = "$accountsCount Accs",
                                color = PureWhite,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = DarkNavyCard
                        ) {
                            Text(
                                text = "${currentLanguage.flag} ${currentLanguage.title}",
                                color = MintAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isPro) NavyDarkContainer else DarkGreenContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectSetting(SettingsSection.APP_MODE) }
                        ) {
                            Text(
                                text = if (isPro) "⚡ Pro" else "🎓 Learner",
                                color = if (isPro) MintAccent else PaleGreenContainer,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Instant Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_search_input"),
                placeholder = { Text("Search settings (e.g. theme, cloud backup, SMS, currency)...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search settings",
                        tint = colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear search",
                                tint = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colorScheme.surface,
                    unfocusedContainerColor = colorScheme.surface,
                    focusedTextColor = colorScheme.onSurface,
                    unfocusedTextColor = colorScheme.onSurface,
                    focusedBorderColor = colorScheme.primary,
                    unfocusedBorderColor = financeColors.cardBorder
                )
            )
        }

        if (filteredGroups.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = "No matching settings",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Try searching for theme, currency, SMS, backup, or security.",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            filteredGroups.forEach { group ->
                item(key = "header_${group.title}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = group.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        if (isPro && group.title == "APPEARANCE & GENERAL") {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "COMPACT PRO VIEW",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                items(group.sections, key = { it.name }) { setting ->
                    SettingsMenuTile(
                        setting = setting,
                        isPro = isPro,
                        onClick = { onSelectSetting(setting) }
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(8.dp))
            GracedFooter()
        }
    }
}

@Composable
private fun SettingsMenuTile(
    setting: SettingsSection,
    isPro: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (isPro) 54.dp else 70.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(setting.testTag),
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, financeColors.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (isPro) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier.size(if (isPro) 34.dp else 40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = setting.icon,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(if (isPro) 19.dp else 22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = setting.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isPro) 14.sp else 14.5.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (setting == SettingsSection.APP_MODE) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (isPro) colorScheme.secondaryContainer else colorScheme.primaryContainer
                        ) {
                            Text(
                                text = if (isPro) "PRO" else "LEARNER",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPro) colorScheme.onSecondaryContainer else colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    } else if (setting == SettingsSection.BACKUP_AND_RESTORE) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "CLOUD",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = setting.subtitle,
                    fontSize = if (isPro) 11.sp else 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = if (isPro) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open ${setting.title}",
                tint = colorScheme.primary,
                modifier = Modifier.size(if (isPro) 18.dp else 20.dp)
            )
        }
    }
}
