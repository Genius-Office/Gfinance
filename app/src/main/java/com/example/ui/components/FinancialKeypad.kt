package com.example.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.LanguageService
import com.example.ui.theme.ForestGreenPrimary
import com.example.ui.theme.LocalAnimationsEnabled
import com.example.ui.theme.PureWhite
import java.text.NumberFormat
import java.util.Locale

/**
 * Formats a raw numeric string with thousands commas automatically as digits proceed.
 * E.g. "1234567" -> "1,234,567", "1234.50" -> "1,234.50", "-5000" -> "-5,000"
 */
fun formatAmountWithCommas(raw: String): String {
    if (raw.isBlank()) return ""
    val isNegative = raw.startsWith("-")
    val stripped = raw.removePrefix("-").replace(",", "").filter { it.isDigit() || it == '.' }
    if (stripped.isEmpty()) return if (isNegative) "-" else ""

    // Sanitize to at most a single decimal point
    val firstDot = stripped.indexOf('.')
    val clean = if (firstDot >= 0) {
        stripped.substring(0, firstDot + 1) + stripped.substring(firstDot + 1).replace(".", "")
    } else {
        stripped
    }

    val hasDecimal = clean.contains(".")
    val intStr = if (hasDecimal) clean.substringBefore(".") else clean
    val decStr = if (hasDecimal) clean.substringAfter(".") else null

    val formattedInt = if (intStr.isNotEmpty()) {
        try {
            val num = intStr.toLong()
            NumberFormat.getIntegerInstance(Locale.US).format(num)
        } catch (_: Exception) {
            intStr.reversed().chunked(3).joinToString(",").reversed()
        }
    } else {
        "0"
    }

    return buildString {
        if (isNegative) append("-")
        append(formattedInt)
        if (hasDecimal) {
            append(".")
            if (decStr != null) append(decStr)
        }
    }
}

/**
 * Strips commas to get raw numeric value for calculations/database persistence.
 */
fun parseFormattedAmount(formatted: String): Double {
    val clean = formatted.replace(",", "").trim()
    return clean.toDoubleOrNull() ?: 0.0
}

/**
 * Custom 4x4 financial keypad:
 * Row 1: [ 1 ]  [ 2 ] [ 3 ] [ ⌫ ] (long-press clears all)
 * Row 2: [ 4 ]  [ 5 ] [ 6 ] [ C ]
 * Row 3: [ 7 ]  [ 8 ] [ 9 ] [ Paste ]
 * Row 4: [ 00 ] [ 0 ] [ . ] [ Done ] (ForestGreenPrimary)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FinancialKeypad(
    currentAmount: String,
    onAmountChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dividerColor = Color(0xFF2C3240)
    val cellBgColor = Color(0xFF20242E)
    val doneBgColor = ForestGreenPrimary

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        keyboardController?.hide()
    }

    fun handleDigitAppend(chars: String) {
        keyboardController?.hide()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val raw = currentAmount.replace(",", "")
        // Prevent exceeding sensible length
        if (raw.length > 15) return
        if (chars == ".") {
            if (raw.contains(".")) return
            val newRaw = if (raw.isEmpty()) "0." else "$raw."
            onAmountChange(formatAmountWithCommas(newRaw))
            return
        }
        val newRaw = if (raw == "0") chars else raw + chars
        onAmountChange(formatAmountWithCommas(newRaw))
    }

    fun handleBackspace() {
        keyboardController?.hide()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val raw = currentAmount.replace(",", "")
        if (raw.isNotEmpty()) {
            val shortened = raw.dropLast(1)
            onAmountChange(formatAmountWithCommas(shortened))
        }
    }

    fun handleClearAll() {
        keyboardController?.hide()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onAmountChange("")
    }

    fun handlePaste() {
        keyboardController?.hide()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val item = clipboard?.primaryClip?.getItemAt(0)
            val text = item?.text?.toString() ?: ""
            val stripped = text.replace(",", "").replace(Regex("[^0-9.]"), "")
            val firstDot = stripped.indexOf('.')
            val cleaned = if (firstDot >= 0) {
                stripped.substring(0, firstDot + 1) + stripped.substring(firstDot + 1).replace(".", "")
            } else {
                stripped
            }
            if (cleaned.isNotBlank() && cleaned != ".") {
                val formatted = formatAmountWithCommas(cleaned)
                onAmountChange(formatted)
                Toast.makeText(
                    context,
                    LanguageService.getLocalizedString(context, R.string.keypad_pasted, formatted),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    context,
                    LanguageService.getLocalizedString(context, R.string.keypad_no_amount),
                    Toast.LENGTH_SHORT
                ).show()
            }
        } catch (_: Exception) {
            // Graceful fallback
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(cellBgColor)
            .navigationBarsPadding()
            .border(width = 0.5.dp, color = dividerColor)
            .testTag("financial_keypad")
    ) {
        // ROW 1: 1, 2, 3, Backspace (long-press clears all)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            KeypadButton(
                text = "1",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("1") }
            )
            KeypadButton(
                text = "2",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("2") }
            )
            KeypadButton(
                text = "3",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("3") }
            )
            KeypadIconButton(
                icon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = stringResource(R.string.keypad_backspace_cd),
                        tint = PureWhite,
                        modifier = Modifier.size(24.dp)
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleBackspace() },
                onLongClick = { handleClearAll() }
            )
        }

        // ROW 2: 4, 5, 6, C
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            KeypadButton(
                text = "4",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("4") }
            )
            KeypadButton(
                text = "5",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("5") }
            )
            KeypadButton(
                text = "6",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("6") }
            )
            KeypadButton(
                text = "C",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("keypad_clear_button"),
                borderColor = dividerColor,
                textColor = Color(0xFFF87171),
                onClick = { handleClearAll() }
            )
        }

        // ROW 3: 7, 8, 9, Paste
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            KeypadButton(
                text = "7",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("7") }
            )
            KeypadButton(
                text = "8",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("8") }
            )
            KeypadButton(
                text = "9",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("9") }
            )
            KeypadIconButton(
                icon = {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = stringResource(R.string.keypad_paste_cd),
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(24.dp)
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("keypad_paste_button"),
                borderColor = dividerColor,
                onClick = { handlePaste() }
            )
        }

        // ROW 4: 00, 0, ., Done
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            KeypadButton(
                text = "00",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("00") }
            )
            KeypadButton(
                text = "0",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("0") }
            )
            KeypadButton(
                text = ".",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .testTag("keypad_decimal_button"),
                borderColor = dividerColor,
                onClick = { handleDigitAppend(".") }
            )
            // Done Button: ForestGreenPrimary with PureWhite ink
            val doneInteraction = remember { MutableInteractionSource() }
            val isDonePressed by doneInteraction.collectIsPressedAsState()
            val animationsEnabled = LocalAnimationsEnabled.current
            val doneScale by animateFloatAsState(
                targetValue = if (isDonePressed && animationsEnabled) 0.95f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "keypad_done_scale"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(doneBgColor)
                    .border(width = 0.5.dp, color = dividerColor)
                    .combinedClickable(
                        interactionSource = doneInteraction,
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDone()
                        }
                    )
                    .graphicsLayer {
                        scaleX = doneScale
                        scaleY = doneScale
                    }
                    .testTag("keypad_done_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.action_done),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = PureWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeypadButton(
    text: String,
    modifier: Modifier = Modifier,
    borderColor: Color,
    textColor: Color = PureWhite,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val animationsEnabled = LocalAnimationsEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && animationsEnabled) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "keypad_btn_scale"
    )
    Box(
        modifier = modifier
            .border(width = 0.5.dp, color = borderColor)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 22.sp,
            fontWeight = FontWeight.Medium,
            color = textColor
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeypadIconButton(
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val animationsEnabled = LocalAnimationsEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && animationsEnabled) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "keypad_icon_scale"
    )
    Box(
        modifier = modifier
            .border(width = 0.5.dp, color = borderColor)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center
    ) {
        icon()
    }
}
