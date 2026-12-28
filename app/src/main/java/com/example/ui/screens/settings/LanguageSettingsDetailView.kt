package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppLanguage
import com.example.domain.FinancialGlossaryItem
import com.example.domain.LanguageService
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*

/**
 * Detailed view for Language Changing Settings.
 * Supports:
 * - Option 1: English (Default)
 * - Option 2: Swahili (Kiswahili) - specifically highlighted as requested
 * - Followed by French, Spanish, Arabic, German, Portuguese, Hindi, Chinese.
 * Features an interactive language selector, preview cards, and financial glossary.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSettingsDetailView(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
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
            .background(SlateGrey50)
    ) {
        // Top navigation tabs
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = PureWhite,
            contentColor = ForestGreenPrimary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Language Selection", fontWeight = FontWeight.Bold) },
                icon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("tab_language_selection")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Financial Terms & Glossary", fontWeight = FontWeight.Bold) },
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
                        colors = CardDefaults.cardColors(containerColor = SlateGrey900),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("active_language_card")
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                                            color = SlateGrey400,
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
                                    color = EmeraldGreenLight.copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, EmeraldGreenLight)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = EmeraldGreenLight,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "ACTIVE",
                                            color = EmeraldGreenLight,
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
                                color = SlateGrey300,
                                fontSize = 13.sp
                            )

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Region: ${currentLanguage.regionLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldGreenLight,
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
                            Icon(Icons.Default.Search, contentDescription = "Search", tint = SlateGrey500)
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = SlateGrey500)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = PureWhite,
                            unfocusedContainerColor = PureWhite,
                            focusedBorderColor = ForestGreenPrimary,
                            unfocusedBorderColor = SlateGrey300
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
                            color = SlateGrey500,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "Option 2: Swahili prioritized",
                            style = MaterialTheme.typography.labelSmall,
                            color = ForestGreenPrimary,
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
                        color = if (isSelected) PaleGreenContainer.copy(alpha = 0.45f) else Color(0xFFF1F3F5),
                        border = BorderStroke(
                            width = if (isSelected || isSwahili) 1.6.dp else 1.dp,
                            color = if (isSelected) ForestGreenPrimary else if (isSwahili) EmeraldGreenLight else Color(0xFFD1D5DB)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Flag container
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) ForestGreenPrimary.copy(alpha = 0.2f) else SlateGrey200,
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
                                        color = Color(0xFF111827)
                                    )

                                    // Special badge for Option 2: Swahili or Option 1: English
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
                                            color = SlateGrey300
                                        ) {
                                            Text(
                                                text = "Option ${lang.orderIndex}",
                                                color = SlateGrey800,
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
                                    color = SlateGrey700,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Spacer(modifier = Modifier.height(2.dp))

                                Text(
                                    text = lang.sampleGreeting,
                                    fontSize = 11.5.sp,
                                    color = if (isSelected) ForestGreenPrimary else SlateGrey500,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            // Radio or selection icon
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
                                    border = BorderStroke(1.dp, ForestGreenPrimary),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ForestGreenPrimary)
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
                        colors = CardDefaults.cardColors(containerColor = ForestGreenLight.copy(alpha = 0.12f)),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, ForestGreenLight),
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
                                    tint = ForestGreenPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Methali na Hekima za Kifedha (Financial Wisdom)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = ForestGreenPrimary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "• \"Akiba haiozi\" — Fedha unayoweka akiba inakukinga wakati wa dharura na kukuza mtaji wako.\n" +
                                       "• \"Haba na haba hujaza kibaba\" — Kila kiasi kidogo unachotunza kinahesabika kuelekea malengo yako makuu.\n" +
                                       "• \"Uchumi bora huanzia kwenye bajeti madhubuti\" — Tambua matumizi yako kabla ya pesa kuingia mkononi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey800,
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
                        colors = CardDefaults.cardColors(containerColor = SlateGrey900),
                        shape = RoundedCornerShape(16.dp),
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
                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SlateGrey200),
                        modifier = Modifier.fillMaxWidth().testTag("glossary_item_${item.termKey}")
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
                                    color = ForestGreenPrimary
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = SlateGrey100
                                ) {
                                    Text(
                                        text = item.englishTerm,
                                        fontSize = 11.sp,
                                        color = SlateGrey700,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = item.swahiliExplanation,
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateGrey900,
                                fontSize = 13.sp
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "EN: ${item.englishExplanation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey500,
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
