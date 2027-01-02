package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.DescriptionWordService
import com.example.domain.PastEntryRecord

@Composable
fun CustomizeDescriptionWordsDialog(
    initialCategory: String,
    pastFeedEntries: List<PastEntryRecord>,
    onDismiss: () -> Unit,
    onWordUpdated: () -> Unit
) {
    val context = LocalContext.current
    val allCategories = remember { DescriptionWordService.getAllCategoryGroups(context) }
    var selectedCategory by remember {
        mutableStateOf(
            if (initialCategory.isNotBlank() && allCategories.contains(initialCategory)) initialCategory
            else allCategories.firstOrNull() ?: "Food & Beverages"
        )
    }
    var newWordInput by remember { mutableStateOf("") }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    val currentWords = remember(selectedCategory, refreshTrigger) {
        DescriptionWordService.getWordsForCategory(context, selectedCategory, pastFeedEntries)
    }
    val customWords = remember(selectedCategory, refreshTrigger) {
        DescriptionWordService.getCustomWords(context)[selectedCategory].orEmpty()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E2430),
        titleContentColor = Color.White,
        textContentColor = Color(0xFFCBD5E1),
        shape = RoundedCornerShape(14.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.desc_words_title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close), tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.desc_words_subtitle),
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8)
                )

                // Category Selector horizontal chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allCategories.forEach { cat ->
                        val isSelected = cat == selectedCategory
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) Color(0xFF3B82F6) else Color(0xFF262D3D),
                            border = BorderStroke(1.dp, if (isSelected) Color(0xFF60A5FA) else Color(0xFF334155)),
                            modifier = Modifier.clickable { selectedCategory = cat }
                        ) {
                            Text(
                                text = cat,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) Color.White else Color(0xFFCBD5E1),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Add new word input bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newWordInput,
                        onValueChange = { newWordInput = it },
                        placeholder = { Text(stringResource(R.string.desc_words_hint), fontSize = 12.sp, color = Color(0xFF94A3B8)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (newWordInput.isNotBlank()) {
                                DescriptionWordService.addCustomWord(context, selectedCategory, newWordInput)
                                newWordInput = ""
                                refreshTrigger++
                                onWordUpdated()
                            }
                        }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF3B82F6),
                            unfocusedBorderColor = Color(0xFF334155),
                            focusedContainerColor = Color(0xFF131822),
                            unfocusedContainerColor = Color(0xFF131822)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_custom_word_input")
                    )

                    Button(
                        onClick = {
                            if (newWordInput.isNotBlank()) {
                                DescriptionWordService.addCustomWord(context, selectedCategory, newWordInput)
                                newWordInput = ""
                                refreshTrigger++
                                onWordUpdated()
                            }
                        },
                        enabled = newWordInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF3B82F6),
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFF262D3D),
                            disabledContentColor = Color(0xFF94A3B8)
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("add_custom_word_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.action_add), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_add), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Words list header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.desc_words_header, selectedCategory, currentWords.size),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF60A5FA)
                    )
                }

                // Words list
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(currentWords, key = { it }) { word ->
                        val isCustom = customWords.contains(word)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF161B26),
                            border = BorderStroke(0.8.dp, if (isCustom) Color(0xFF3B82F6).copy(alpha = 0.5f) else Color(0xFF2D3748)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = word,
                                        fontSize = 13.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (isCustom) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xFF3B82F6).copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.label_custom),
                                                fontSize = 9.sp,
                                                color = Color(0xFF93C5FD),
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }

                                if (isCustom) {
                                    IconButton(
                                        onClick = {
                                            DescriptionWordService.removeCustomWord(context, selectedCategory, word)
                                            refreshTrigger++
                                            onWordUpdated()
                                        },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.desc_words_remove_cd, word),
                                            tint = Color(0xFFF87171),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF3B82F6),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(stringResource(R.string.action_done), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    )
}
