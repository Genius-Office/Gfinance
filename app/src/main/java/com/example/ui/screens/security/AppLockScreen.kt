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
import androidx.fragment.app.FragmentActivity
import com.example.domain.security.AppLockManager
import com.example.domain.security.AuthMethod
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun AppLockScreen(
    activity: FragmentActivity?,
    onUnlocked: () -> Unit
) {
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLockoutActive by remember { mutableStateOf(AppLockManager.isLockoutActive()) }
    var lockoutSeconds by remember { mutableIntStateOf(AppLockManager.getRemainingLockoutSeconds()) }
    val currentAuthMethod by AppLockManager.currentAuthMethodFlow.collectAsState()
    val failedAttempts by AppLockManager.failedAttemptsFlow.collectAsState()

    // Countdown timer for lockout
    LaunchedEffect(isLockoutActive, lockoutSeconds) {
        if (isLockoutActive && lockoutSeconds > 0) {
            delay(1000L)
            lockoutSeconds = AppLockManager.getRemainingLockoutSeconds()
            if (lockoutSeconds <= 0) {
                isLockoutActive = false
                errorMessage = null
            }
        }
    }

    // Auto-launch biometric prompt when lock screen appears if biometric is the configured method
    LaunchedEffect(Unit) {
        if (currentAuthMethod == AuthMethod.BIOMETRIC && activity != null && !isLockoutActive) {
            delay(300L)
            AppLockManager.authenticateWithBiometrics(
                activity = activity,
                title = "Unlock GFinance",
                subtitle = "Confirm biometric credential to access your financial records",
                negativeButtonText = "Use PIN",
                onSuccess = {
                    onUnlocked()
                },
                onError = { _, _ -> },
                onFailed = {
                    errorMessage = "Biometric authentication failed. Use PIN."
                }
            )
        }
    }

    fun handlePinKey(key: String) {
        if (isLockoutActive) return
        errorMessage = null
        if (enteredPin.length < 6) {
            val newPin = enteredPin + key
            enteredPin = newPin

            // Check if matches
            if (newPin.length >= 4) {
                val matches = AppLockManager.verifyPin(newPin)
                if (matches) {
                    onUnlocked()
                } else if (newPin.length == 6) {
                    // Maximum digits reached and not matched
                    if (AppLockManager.isLockoutActive()) {
                        isLockoutActive = true
                        lockoutSeconds = AppLockManager.getRemainingLockoutSeconds()
                        errorMessage = "Too many failed attempts. Locked for $lockoutSeconds s."
                    } else {
                        val attemptsLeft = 5 - AppLockManager.getFailedAttempts()
                        errorMessage = if (attemptsLeft > 0) {
                            "Incorrect PIN. Attempts remaining: $attemptsLeft"
                        } else {
                            "Incorrect PIN. Please try again."
                        }
                    }
                    enteredPin = ""
                }
            }
        }
    }

    fun handleBackspace() {
        if (enteredPin.isNotEmpty()) {
            enteredPin = enteredPin.dropLast(1)
            errorMessage = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04101A))
            .clickable(enabled = false) {}
            .testTag("app_lock_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 380.dp)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // App Icon & Lock Badge
            Box(contentAlignment = Alignment.BottomEnd) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF072421),
                    modifier = Modifier.size(68.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = Color(0xFF00E599),
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xFF04101A),
                    modifier = Modifier.size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFF00E599),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "GFinance",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isLockoutActive) {
                        "Locked due to failed attempts"
                    } else if (currentAuthMethod == AuthMethod.BIOMETRIC) {
                        "Touch fingerprint sensor or enter PIN"
                    } else {
                        "Enter PIN to unlock your financial data"
                    },
                    fontSize = 13.sp,
                    color = if (isLockoutActive) ExpenseRed else Color(0xFF88A2B8),
                    textAlign = TextAlign.Center
                )
            }

            // Masked PIN dots
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 12.dp)
            ) {
                val length = enteredPin.length
                val dotCount = if (length < 4) 4 else length
                for (i in 0 until dotCount) {
                    val isFilled = i < length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(
                                if (isFilled) Color(0xFF00E599)
                                else Color(0xFF132B40)
                            )
                            .border(
                                1.dp,
                                if (isFilled) Color(0xFF00E599) else Color(0xFF224460),
                                CircleShape
                            )
                    )
                }
            }

            // Error or lockout message
            if (errorMessage != null || isLockoutActive) {
                Text(
                    text = if (isLockoutActive) {
                        "Temporary lockout active: wait $lockoutSeconds seconds"
                    } else {
                        errorMessage ?: ""
                    },
                    color = ExpenseRed,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }

            // Keypad
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("BIO", "0", "DEL")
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
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = !isLockoutActive) {
                                        when (key) {
                                            "BIO" -> {
                                                if (activity != null) {
                                                    AppLockManager.authenticateWithBiometrics(
                                                        activity = activity,
                                                        title = "Unlock GFinance",
                                                        subtitle = "Confirm biometric credential",
                                                        negativeButtonText = "Use PIN",
                                                        onSuccess = { onUnlocked() },
                                                        onError = { _, _ -> },
                                                        onFailed = {
                                                            errorMessage = "Biometric authentication failed"
                                                        }
                                                    )
                                                }
                                            }
                                            "DEL" -> handleBackspace()
                                            else -> handlePinKey(key)
                                        }
                                    }
                                    .testTag("app_lock_key_$key"),
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF0C1D2E),
                                border = BorderStroke(1.dp, Color(0xFF183850))
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    when (key) {
                                        "DEL" -> {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                                contentDescription = "Backspace",
                                                tint = Color(0xFF88A2B8),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        "BIO" -> {
                                            Icon(
                                                imageVector = Icons.Default.Fingerprint,
                                                contentDescription = "Biometric Unlock",
                                                tint = Color(0xFF00E599),
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        else -> {
                                            Text(
                                                text = key,
                                                fontSize = 20.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick unlock button if PIN entered is >= 4
            if (enteredPin.length in 4..5 && !isLockoutActive) {
                Button(
                    onClick = {
                        val matches = AppLockManager.verifyPin(enteredPin)
                        if (matches) {
                            onUnlocked()
                        } else {
                            if (AppLockManager.isLockoutActive()) {
                                isLockoutActive = true
                                lockoutSeconds = AppLockManager.getRemainingLockoutSeconds()
                                errorMessage = "Too many failed attempts. Locked for $lockoutSeconds s."
                            } else {
                                val attemptsLeft = 5 - AppLockManager.getFailedAttempts()
                                errorMessage = if (attemptsLeft > 0) {
                                    "Incorrect PIN. Attempts remaining: $attemptsLeft"
                                } else {
                                    "Incorrect PIN. Please try again."
                                }
                            }
                            enteredPin = ""
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00E599),
                        contentColor = Color(0xFF07121B)
                    )
                ) {
                    Text(
                        text = "Unlock GFinance",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
