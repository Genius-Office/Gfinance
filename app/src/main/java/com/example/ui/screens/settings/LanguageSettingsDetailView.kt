package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppLanguage
import com.example.domain.LanguageService
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*

/**
 * Detailed view for Language Changing Settings.
 * Supports:
 * - Option 1: English (Default)
 * - Option 2: Swahili (Kiswahili) - specifically highlighted as requested
 * - Followed by French, Spanish, Arabic, German, Portuguese, Hindi, Chinese.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSettingsDetailView(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }

    val allLanguages = AppLanguage.values().toList()
    val filteredLanguages = remember(searchQuery) {
        if (searchQuery.isBlank()) {
            allLanguages
        } else {
            val q = searchQuery.trim().lowercase()
            allLanguages.filter {
                it.title.lowercase().contains(q) ||
                    it.nativeName.lowercase().contains(q) ||
                    it.code.lowercase().contains(q) ||
                    it.subtitle.lowercase().contains(q) ||
                    it.regionLabel.lowercase().contains(q)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        // Top navigation tabs
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.surface,
            contentColor = colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Language Selection", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("tab_language_selection")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Financial Terms & Glossary", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("tab_language_glossary")
            )
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("language_selection_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Active Language Banner
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, financeColors.heroCardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("active_language_card")
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = ForestGreenPrimary,
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = currentLanguage.flag,
                                                fontSize = 22.sp
                                            )
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = "Active App Language",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SlateGrey300,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.5.sp
                                        )
                                        Text(
                                            text = "${currentLanguage.title} (${currentLanguage.nativeName})",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = PureWhite
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MintAccent.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, MintAccent)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = MintAccent,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "ACTIVE",
                                            color = MintAccent,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = SlateGrey700)
                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "“${currentLanguage.sampleGreeting}”",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateGrey200,
                                fontSize = 13.sp
                            )

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Region: ${currentLanguage.regionLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MintAccent,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }

                // Search box
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("language_search_input"),
                        placeholder = { Text("Search language, e.g. Swahili, French, Kiswahili...") },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = "Search", tint = colorScheme.onSurfaceVariant)
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = colorScheme.onSurfaceVariant)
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

                // Section title
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AVAILABLE LANGUAGES (${filteredLanguages.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "Option 2: Swahili prioritized",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Language list
                items(filteredLanguages) { lang ->
                    val isSelected = currentLanguage == lang
                    val isSwahili = lang == AppLanguage.SWAHILI

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectLanguage(lang)
                                val msg = if (lang == AppLanguage.SWAHILI) {
                                    "Lugha imebadilishwa kuwa Kiswahili kwa mafanikio! (Option 2 activated)"
                                } else {
                                    "Language changed to ${lang.title} (${lang.nativeName})"
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                            .testTag("language_item_${lang.code}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) colorScheme.primaryContainer else colorScheme.surface,
                        border = BorderStroke(
                            width = if (isSelected || isSwahili) 1.5.dp else 1.dp,
                            color = if (isSelected) colorScheme.primary else if (isSwahili) financeColors.positive else financeColors.cardBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) colorScheme.primary.copy(alpha = 0.2f) else colorScheme.surfaceVariant,
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = lang.flag,
                                        fontSize = 24.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = lang.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                    )

                                    if (isSwahili) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = ForestGreenPrimary
                                        ) {
                                            Text(
                                                text = "OPTION 2: SWAHILI",
                                                color = PureWhite,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else if (lang == AppLanguage.ENGLISH) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = SlateGrey700
                                        ) {
                                            Text(
                                                text = "OPTION 1: DEFAULT",
                                                color = PureWhite,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = colorScheme.surfaceVariant
                                        ) {
                                            Text(
                                                text = "Option ${lang.orderIndex}",
                                                color = colorScheme.onSurfaceVariant,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(3.dp))

                                Text(
                                    text = "${lang.nativeName} • ${lang.regionLabel}",
                                    fontSize = 12.sp,
                                    color = if (isSelected) colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(2.dp))

                                Text(
                                    text = lang.sampleGreeting,
                                    fontSize = 11.5.sp,
                                    color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            if (isSelected) {
                                Surface(
                                    shape = CircleShape,
                                    color = ForestGreenPrimary,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = PureWhite,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        onSelectLanguage(lang)
                                        val msg = if (lang == AppLanguage.SWAHILI) {
                                            "Lugha imebadilishwa kuwa Kiswahili kwa mafanikio!"
                                        } else {
                                            "Language changed to ${lang.title}"
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, colorScheme.primary),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary)
                                ) {
                                    Text("Select", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Swahili Cultural Wisdom Card
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = colorScheme.primaryContainer.copy(alpha = 0.65f)),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lightbulb,
                                    contentDescription = null,
                                    tint = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Methali na Hekima za Kifedha (Financial Wisdom)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = colorScheme.onPrimaryContainer
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "• \"Akiba haiozi\" — Fedha unayoweka akiba inakukinga wakati wa dharura na kukuza mtaji wako.\n" +
                                    "• \"Haba na haba hujaza kibaba\" — Kila kiasi kidogo unachotunza kinahesabika kuelekea malengo yako makuu.\n" +
                                    "• \"Uchumi bora huanzia kwenye bajeti madhubuti\" — Tambua matumizi yako kabla ya pesa kuingia mkononi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                                lineHeight = 18.sp
                            )
                        }
                    }
                }

                item {
                    GracedFooter()
                }
            }
        } else {
            // Tab 1: Financial Glossary & Swahili Vocabulary
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("language_glossary_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, financeColors.heroCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                text = "Kamusi ya Maneno ya Kifedha (Financial Glossary)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Jifunze maana ya kila kipengele cha kifedha kilichopo kwenye GFinance kwa Kiswahili na Kiingereza.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey300
                            )
                        }
                    }
                }

                items(LanguageService.financialGlossary) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("glossary_item_${item.termKey}")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.swahiliTerm,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = colorScheme.primary
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = item.englishTerm,
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = item.swahiliExplanation,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurface,
                                fontSize = 13.sp
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "EN: ${item.englishExplanation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }

                item {
                    GracedFooter()
                }
            }
        }
    }
}
