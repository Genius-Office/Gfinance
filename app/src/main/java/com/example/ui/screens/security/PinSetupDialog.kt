package com.example.ui.screens.security

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.security.AppLockManager
import com.example.ui.theme.*

@Composable
fun PinSetupDialog(
    title: String = "Set Up PIN Code",
    onDismiss: () -> Unit,
    onPinSetSuccess: (String) -> Unit
) {
    var step by remember { mutableIntStateOf(1) } // 1: Enter, 2: Confirm
    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val activePin = if (step == 1) firstPin else confirmPin

    fun onNumberClick(num: String) {
        errorMessage = null
        if (step == 1) {
            if (firstPin.length < 6) {
                firstPin += num
            }
        } else {
            if (confirmPin.length < 6) {
                confirmPin += num
            }
        }
    }

    fun onBackspaceClick() {
        errorMessage = null
        if (step == 1) {
            if (firstPin.isNotEmpty()) {
                firstPin = firstPin.dropLast(1)
            }
        } else {
            if (confirmPin.isNotEmpty()) {
                confirmPin = confirmPin.dropLast(1)
            }
        }
    }

    fun onContinue() {
        if (step == 1) {
            if (firstPin.length < 4) {
                errorMessage = "PIN must be between 4 and 6 digits"
                return
            }
            step = 2
            confirmPin = ""
        } else {
            if (confirmPin != firstPin) {
                errorMessage = "PINs do not match. Please try again."
                confirmPin = ""
                step = 1
                firstPin = ""
                return
            }

            val saved = AppLockManager.savePin(firstPin)
            if (saved) {
                onPinSetSuccess(firstPin)
            } else {
                errorMessage = "Failed to save PIN. Please retry."
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(enabled = false) {},
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 380.dp)
                    .testTag("pin_setup_card"),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF07121B)),
                border = BorderStroke(1.2.dp, Color(0xFF162D42))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF042F28),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = Color(0xFF00E599),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (step == 1) "Create PIN" else "Confirm PIN",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = Color(0xFF88A2B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Text(
                        text = if (step == 1) "Enter a 4–6 digit security PIN" else "Enter your PIN again to confirm",
                        fontSize = 13.sp,
                        color = Color(0xFF88A2B8),
                        textAlign = TextAlign.Center
                    )

                    // Masked PIN dots
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 10.dp)
                    ) {
                        val length = activePin.length
                        val dotCount = if (length < 4) 4 else length
                        for (i in 0 until dotCount) {
                            val isFilled = i < length
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isFilled) Color(0xFF00E599)
                                        else Color(0xFF162D42)
                                    )
                                    .border(
                                        1.dp,
                                        if (isFilled) Color(0xFF00E599) else Color(0xFF284862),
                                        CircleShape
                                    )
                            )
                        }
                    }

                    // Error text
                    if (errorMessage != null) {
                        Text(
                            text = errorMessage!!,
                            color = ExpenseRed,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }

                    // Numeric Keypad
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val rows = listOf(
                            listOf("1", "2", "3"),
                            listOf("4", "5", "6"),
                            listOf("7", "8", "9"),
                            listOf("C", "0", "DEL")
                        )

                        for (row in rows) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (key in row) {
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                when (key) {
                                                    "C" -> {
                                                        if (step == 1) firstPin = "" else confirmPin = ""
                                                        errorMessage = null
                                                    }
                                                    "DEL" -> onBackspaceClick()
                                                    else -> onNumberClick(key)
                                                }
                                            }
                                            .testTag("pin_key_$key"),
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF0C1D2E),
                                        border = BorderStroke(1.dp, Color(0xFF1B384F))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (key == "DEL") {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                                                    contentDescription = "Backspace",
                                                    tint = Color(0xFF88A2B8),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            } else {
                                                Text(
                                                    text = key,
                                                    fontSize = if (key == "C") 14.sp else 19.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (key == "C") Color(0xFFEF4444) else Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (step == 2) {
                                    step = 1
                                    confirmPin = ""
                                } else {
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFF1B384F))
                        ) {
                            Text(
                                text = if (step == 2) "Back" else "Cancel",
                                color = Color(0xFF88A2B8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = { onContinue() },
                            enabled = activePin.length >= 4,
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00E599),
                                contentColor = Color(0xFF07121B)
                            )
                        ) {
                            Text(
                                text = if (step == 1) "Continue" else "Save PIN",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
