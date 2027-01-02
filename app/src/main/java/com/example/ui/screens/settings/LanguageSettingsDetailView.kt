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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.AppLanguage
import com.example.domain.LanguageService
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*

/**
 * Detailed view for Language Settings backed by Android string resources.
 * Supports Option 1: English (Default), Option 2: Swahili (Kiswahili), and 7 additional languages.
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

    val allLanguages = AppLanguage.entries.toList()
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

    fun selectLang(lang: AppLanguage) {
        onSelectLanguage(lang)
        val msg = if (lang == AppLanguage.SWAHILI) {
            LanguageService.getLocalizedString(context, R.string.lang_changed_sw_toast, language = lang)
        } else {
            LanguageService.getLocalizedString(context, R.string.lang_changed_toast, "${lang.title} (${lang.nativeName})", language = lang)
        }
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = colorScheme.surface,
            contentColor = colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.lang_tab_languages), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                icon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.testTag("tab_language_selection")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.lang_tab_glossary), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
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
                                            Text(text = currentLanguage.flag, fontSize = 22.sp)
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = stringResource(R.string.lang_active_label),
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
                                            text = stringResource(R.string.lang_active_badge),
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
                                text = stringResource(R.string.lang_region_label, currentLanguage.regionLabel),
                                style = MaterialTheme.typography.labelSmall,
                                color = MintAccent,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("language_search_input"),
                        placeholder = { Text(stringResource(R.string.lang_search_placeholder)) },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search), tint = colorScheme.onSurfaceVariant)
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.action_clear_search), tint = colorScheme.onSurfaceVariant)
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

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.lang_available_header, filteredLanguages.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = stringResource(R.string.lang_swahili_priority),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                items(filteredLanguages) { lang ->
                    val isSelected = currentLanguage == lang
                    val isSwahili = lang == AppLanguage.SWAHILI

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectLang(lang) }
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
                                    Text(text = lang.flag, fontSize = 24.sp)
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
                                        Surface(shape = RoundedCornerShape(6.dp), color = ForestGreenPrimary) {
                                            Text(
                                                text = stringResource(R.string.lang_option2_badge),
                                                color = PureWhite,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else if (lang == AppLanguage.ENGLISH) {
                                        Surface(shape = RoundedCornerShape(6.dp), color = SlateGrey700) {
                                            Text(
                                                text = stringResource(R.string.lang_option1_badge),
                                                color = PureWhite,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else {
                                        Surface(shape = RoundedCornerShape(6.dp), color = colorScheme.surfaceVariant) {
                                            Text(
                                                text = stringResource(R.string.lang_option_n_badge, lang.orderIndex),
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
                                            contentDescription = stringResource(R.string.label_selected),
                                            tint = PureWhite,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { selectLang(lang) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, colorScheme.primary),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary)
                                ) {
                                    Text(stringResource(R.string.action_select), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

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
                                    text = stringResource(R.string.lang_wisdom_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = colorScheme.onPrimaryContainer
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.lang_wisdom_body),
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
                                text = stringResource(R.string.lang_glossary_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.lang_glossary_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey300
                            )
                        }
                    }
                }

                items(LanguageService.financialGlossary) { item ->
                    val isSwahili = currentLanguage == AppLanguage.SWAHILI
                    val displayTerm = if (isSwahili) item.swahiliTerm else item.englishTerm
                    val displayExplanation = if (isSwahili) item.swahiliExplanation else item.englishExplanation
                    Card(
                        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("glossary_item_${item.termKey}")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = displayTerm,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = colorScheme.primary
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = displayExplanation,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurface,
                                fontSize = 13.sp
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
