package com.example.ui.screens.settings

import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.AppLanguage
import com.example.domain.AppMode
import com.example.domain.CurrencyService
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*

private data class SettingsCategoryGroup(
    val id: String,
    @param:StringRes val titleRes: Int,
    val searchAliases: String,
    val sections: List<SettingsSection>
)

private val settingsCategoryGroups = listOf(
    SettingsCategoryGroup(
        id = "appearance",
        titleRes = R.string.settings_group_appearance,
        searchAliases = "appearance general mwonekano jumla",
        sections = listOf(
            SettingsSection.DEFAULT_BASE_CURRENCY,
            SettingsSection.LANGUAGE_SETTINGS,
            SettingsSection.APP_MODE,
            SettingsSection.APPEARANCE_LAYOUT,
            SettingsSection.ANIMATIONS_AND_VISUAL_EFFECTS
        )
    ),
    SettingsCategoryGroup(
        id = "accounts",
        titleRes = R.string.settings_group_accounts,
        searchAliases = "accounts strategy akaunti mikakati",
        sections = listOf(
            SettingsSection.ACCOUNTS_AND_CATEGORIES,
            SettingsSection.ALLOCATION_AND_STRATEGY_FRAMEWORK,
            SettingsSection.TRANSFER_RATES_GUIDE_AND_AI
        )
    ),
    SettingsCategoryGroup(
        id = "automation",
        titleRes = R.string.settings_group_automation,
        searchAliases = "automation widgets otomatiki wijeti",
        sections = listOf(
            SettingsSection.DATA_ENTRY_SETTINGS,
            SettingsSection.WIDGET_CUSTOMIZATION,
            SettingsSection.AUTO_ENTRIES_SMS_SENSOR,
            SettingsSection.ENTRY_REMINDERS
        )
    ),
    SettingsCategoryGroup(
        id = "security",
        titleRes = R.string.settings_group_security,
        searchAliases = "security privacy usalama faragha",
        sections = listOf(
            SettingsSection.SECURITY_AND_APP_LOCK
        )
    ),
    SettingsCategoryGroup(
        id = "data",
        titleRes = R.string.settings_group_data,
        searchAliases = "data management usimamizi taarifa",
        sections = listOf(
            SettingsSection.BACKUP_AND_RESTORE,
            SettingsSection.RESET_AND_FRESH_START
        )
    )
)

/**
 * Bilingual English + Swahili search index so Settings search always matches both languages
 * regardless of the active app language.
 */
internal val settingsBilingualSearchKeywords: Map<SettingsSection, String> = mapOf(
    SettingsSection.DEFAULT_BASE_CURRENCY to "currency money tzs usd eur gbp kes fx exchange rate converter symbol sarafu pesa fedha shilingi dola",
    SettingsSection.APP_MODE to "app mode learner pro compact simple advanced tutorial ninajifunza mzoefu hali ya programu mwongozo",
    SettingsSection.DATA_ENTRY_SETTINGS to "data entry group recording quick amounts defaults suggestions receipt recurrence kuandika andika vitu vingi risiti mapendekezo",
    SettingsSection.WIDGET_CUSTOMIZATION to "widget home screen floating button quick entry shortcut transparency wijeti andika haraka kitufe mkato",
    SettingsSection.AUTO_ENTRIES_SMS_SENSOR to "sms sensor auto detect mpesa tigo airtel mixx halopesa crdb nmb bank mobile money messages andika kutoka sms ujumbe makato",
    SettingsSection.ACCOUNTS_AND_CATEGORIES to "accounts categories subcategories wallets banks mobile money cash expense income reorder drag hide merge delete others fees akaunti makundi makundi madogo pesa mkononi panga upya ficha unganisha futa nyingine makato",
    SettingsSection.ACCOUNTS_AND_GROUPINGS to "accounts wallets banks mobile money cash savings transfer balance order akaunti benki pesa mkononi akiba salio hamisha",
    SettingsSection.ALLOCATION_AND_STRATEGY_FRAMEWORK to "allocation strategy 50/30/20 80/10/10 budget rules framework groups subdivisions bajeti mgawanyo mapato sheria",
    SettingsSection.CATEGORIES_AND_SUB_CATEGORIES to "categories subcategories expense income custom rearrange order makundi makundi madogo matumizi mapato",
    SettingsSection.TRANSFER_RATES_GUIDE_AND_AI to "transfer rates fees tariffs mpesa airtel mixx bank charges guide ai viwango vya makato ada tozo jedwali",
    SettingsSection.LANGUAGE_SETTINGS to "language swahili kiswahili english locale translate lugha tafsiri kamusi kiingereza",
    SettingsSection.SECURITY_AND_APP_LOCK to "security privacy app lock pin biometric fingerprint screenshot flag_secure ai privacy cloud consent gemini usalama funga programu alama ya kidole faragha siri",
    SettingsSection.APPEARANCE_LAYOUT to "layout bottom tabs navigation dashboard cards reorder shortcuts mpangilio skrini vichupo nyumbani kadi",
    SettingsSection.ANIMATIONS_AND_VISUAL_EFFECTS to "appearance theme dark mode light mode system default animations motion effects sync mwonekano giza mwanga mwendo",
    SettingsSection.ENTRY_REMINDERS to "daily reminders notifications schedule alarm time entry kikumbusho vikumbusho arifa ratiba kila siku",
    SettingsSection.BACKUP_AND_RESTORE to "cloud backup google drive restore export import excel xlsx csv mmbak json migration encryption passphrase recovery hifadhi nakala rudisha taarifa ingiza faili toa faili wingu",
    SettingsSection.RESET_AND_FRESH_START to "reset fresh start clear delete wipe factory clean start afresh anza upya futa taarifa safisha"
)

internal fun matchesSettingsSearchQuery(
    section: SettingsSection,
    query: String,
    localizedTitle: String = section.title,
    localizedSubtitle: String = section.subtitle
): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    val tokens = q.split(Regex("\\s+")).filter { it.isNotBlank() }
    val haystack = "${section.title} ${section.subtitle} $localizedTitle $localizedSubtitle ${settingsBilingualSearchKeywords[section].orEmpty()}".lowercase()
    return haystack.contains(q) || tokens.all { token -> haystack.contains(token) }
}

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
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val isPro = appMode == AppMode.PRO

    var searchQuery by remember { mutableStateOf("") }

    val filteredGroups = remember(searchQuery, currentLanguage) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            settingsCategoryGroups
        } else {
            settingsCategoryGroups.mapNotNull { group ->
                val groupTitle = runCatching { context.getString(group.titleRes) }.getOrDefault("")
                val groupHaystack = "$groupTitle ${group.searchAliases}".lowercase()
                val matchesGroupTitle = groupHaystack.contains(q)
                val matchedSections = if (matchesGroupTitle) {
                    group.sections
                } else {
                    group.sections.filter { s ->
                        val locTitle = runCatching { context.getString(s.titleRes) }.getOrDefault(s.title)
                        val locSub = runCatching { context.getString(s.subtitleRes) }.getOrDefault(s.subtitle)
                        matchesSettingsSearchQuery(s, q, locTitle, locSub)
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
                                text = stringResource(R.string.settings_portal_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.settings_portal_subtitle),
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
                                text = stringResource(R.string.settings_accounts_pill, accountsCount),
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
                                text = "${currentLanguage.flag} ${currentLanguage.nativeName}",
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
                                text = stringResource(if (isPro) R.string.settings_mode_pro else R.string.settings_mode_learner),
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

        // Instant Bilingual Search Bar (accepts both English & Kiswahili)
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_search_input"),
                placeholder = { Text(stringResource(R.string.settings_search_placeholder)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = stringResource(R.string.settings_search_cd),
                        tint = colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.action_clear_search),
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
                            text = stringResource(R.string.settings_no_matches, searchQuery),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_no_matches_sub),
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            filteredGroups.forEach { group ->
                item(key = "header_${group.id}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(group.titleRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        if (isPro && group.id == "appearance") {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_compact_pro_view),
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
    val localizedTitle = stringResource(setting.titleRes)
    val localizedSubtitle = stringResource(setting.subtitleRes)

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
                        text = localizedTitle,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isPro) 14.sp else 14.5.sp,
                        color = colorScheme.onSurface,
                        maxLines = 2,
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
                                text = stringResource(if (isPro) R.string.settings_badge_pro else R.string.settings_badge_learner),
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
                                text = stringResource(R.string.settings_badge_cloud),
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
                    text = localizedSubtitle,
                    fontSize = if (isPro) 11.sp else 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = if (isPro) 2 else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = stringResource(R.string.home_open_shortcut, localizedTitle),
                tint = colorScheme.primary,
                modifier = Modifier.size(if (isPro) 18.dp else 20.dp)
            )
        }
    }
}
