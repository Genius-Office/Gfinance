package com.example.ui.components

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.util.Locale

/**
 * Formats a raw numeric string with thousands commas automatically as digits proceed.
 * E.g. "1234567" -> "1,234,567", "1234.50" -> "1,234.50", "-5000" -> "-5,000"
 */
fun formatAmountWithCommas(raw: String): String {
    if (raw.isBlank()) return ""
    val isNegative = raw.startsWith("-")
    val clean = raw.removePrefix("-").replace(",", "")
    if (clean.isEmpty()) return if (isNegative) "-" else ""

    val hasDecimal = clean.contains(".")
    val parts = clean.split(".")
    val intStr = parts.getOrNull(0) ?: ""
    val decStr = if (parts.size > 1) parts[1] else null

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
 * Custom 4x4 keypad matching Image 2:
 * Row 1: [ 1 ]  [ 2 ] [ 3 ]   [ ⌫ ]
 * Row 2: [ 4 ]  [ 5 ] [ 6 ]   [ - ]
 * Row 3: [ 7 ]  [ 8 ] [ 9 ]   [ 🖩 ]
 * Row 4: [ 00 ] [ 0 ] [ 000 ] [ Done ] (coral red)
 */
@Composable
fun FinancialKeypad(
    currentAmount: String,
    onAmountChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dividerColor = Color(0xFF2C3240)
    val cellBgColor = Color(0xFF20242E)
    val doneBgColor = Color(0xFFFF4D4D) // Bright coral red matching screenshot

    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        keyboardController?.hide()
    }

    fun handleDigitAppend(chars: String) {
        keyboardController?.hide()
        val raw = currentAmount.replace(",", "")
        // Prevent exceeding sensible length
        if (raw.length > 15) return
        val newRaw = if (raw == "0" && chars != ".") chars else raw + chars
        onAmountChange(formatAmountWithCommas(newRaw))
    }

    fun handleBackspace() {
        keyboardController?.hide()
        val raw = currentAmount.replace(",", "")
        if (raw.isNotEmpty()) {
            val shortened = raw.dropLast(1)
            onAmountChange(formatAmountWithCommas(shortened))
        }
    }

    fun handleClearAll() {
        keyboardController?.hide()
        onAmountChange("")
    }

    fun handlePaste() {
        keyboardController?.hide()
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val item = clipboard?.primaryClip?.getItemAt(0)
            val text = item?.text?.toString() ?: ""
            val cleaned = text.replace(",", "").replace(Regex("[^0-9.]"), "")
            if (cleaned.isNotBlank()) {
                val formatted = formatAmountWithCommas(cleaned)
                onAmountChange(formatted)
                Toast.makeText(context, "Pasted: $formatted", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "No amount found in clipboard", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            // Graceful fallback
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(cellBgColor)
            .border(width = 0.5.dp, color = dividerColor)
            .testTag("financial_keypad")
    ) {
        // ROW 1: 1, 2, 3, Backspace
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
                        contentDescription = "Backspace",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleBackspace() }
            )
        }

        // ROW 2: 4, 5, 6, -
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
                textColor = Color(0xFFFF6B6B),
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
                        contentDescription = "Paste Amount",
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

        // ROW 4: 00, 0, 000, Done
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
                text = "000",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                borderColor = dividerColor,
                onClick = { handleDigitAppend("000") }
            )
            // Done Button: Coral Red
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(doneBgColor)
                    .border(width = 0.5.dp, color = dividerColor)
                    .clickable { onDone() }
                    .testTag("keypad_done_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Done",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun KeypadButton(
    text: String,
    modifier: Modifier = Modifier,
    borderColor: Color,
    textColor: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .border(width = 0.5.dp, color = borderColor)
            .clickable { onClick() },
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

@Composable
private fun KeypadIconButton(
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .border(width = 0.5.dp, color = borderColor)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        icon()
    }
}
