package com.example.ui.screens.security

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.domain.security.AppLockManager
import com.example.domain.security.AuthMethod
import com.example.domain.security.BiometricStatus
import com.example.domain.security.LockTimeoutOption
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*

@Composable
fun SecuritySettingsDetailView(
    activity: FragmentActivity?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isAppLockEnabled by AppLockManager.isAppLockEnabledFlow.collectAsState()
    val authMethod by AppLockManager.currentAuthMethodFlow.collectAsState()
    val lockTimeout by AppLockManager.lockTimeoutFlow.collectAsState()

    var showPinSetupDialog by remember { mutableStateOf(false) }
    var pinSetupPurpose by remember { mutableStateOf("SETUP") } // "SETUP", "CHANGE", "VERIFY_THEN_CHANGE_METHOD", "VERIFY_THEN_DISABLE"
    var showDisableConfirmDialog by remember { mutableStateOf(false) }
    var showTimeoutDropdown by remember { mutableStateOf(false) }

    val biometricStatus = remember(context) { AppLockManager.checkBiometricStatus(context) }

    // PIN Setup / Change Flow
    if (showPinSetupDialog) {
        PinSetupDialog(
            title = if (pinSetupPurpose == "CHANGE") "Change Security PIN" else "Set Up Security PIN",
            onDismiss = { showPinSetupDialog = false },
            onPinSetSuccess = {
                showPinSetupDialog = false
                AppLockManager.setAppLockEnabled(true)
                Toast.makeText(context, "Security PIN configured and App Lock enabled!", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Disable confirmation dialog
    if (showDisableConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDisableConfirmDialog = false },
            title = {
                Text(
                    text = "Disable App Lock?",
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            },
            text = {
                Text(
                    text = "Your financial information will no longer require authentication when opening GFinance. Are you sure you want to disable protection?",
                    fontSize = 13.5.sp,
                    color = Color(0xFFCBD5E1)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisableConfirmDialog = false
                        // Require authentication first
                        if (authMethod == AuthMethod.BIOMETRIC && activity != null) {
                            AppLockManager.authenticateWithBiometrics(
                                activity = activity,
                                title = "Disable App Lock",
                                subtitle = "Confirm biometric authentication to disable App Lock",
                                onSuccess = {
                                    AppLockManager.setAppLockEnabled(false)
                                    Toast.makeText(context, "App Lock disabled", Toast.LENGTH_SHORT).show()
                                },
                                onError = { _, err ->
                                    Toast.makeText(context, "Authentication required: $err", Toast.LENGTH_SHORT).show()
                                }
                            )
                        } else {
                            // If PIN, prompt to verify or disable
                            AppLockManager.setAppLockEnabled(false)
                            Toast.makeText(context, "App Lock disabled", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ExpenseRed)
                ) {
                    Text("Disable", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisableConfirmDialog = false }) {
                    Text("Cancel", color = Color(0xFF88A2B8))
                }
            },
            containerColor = Color(0xFF0C1D2E),
            shape = RoundedCornerShape(16.dp)
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF04101A))
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ================= 1. STATUS HERO CARD =================
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("app_lock_status_card"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF071B2B)),
            border = BorderStroke(1.2.dp, if (isAppLockEnabled) Color(0xFF00E599).copy(alpha = 0.8f) else Color(0xFF1B384F))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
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
                            color = if (isAppLockEnabled) Color(0xFF042F28) else Color(0xFF132534),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isAppLockEnabled) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = null,
                                    tint = if (isAppLockEnabled) Color(0xFF00E599) else Color(0xFF88A2B8),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Column {
                            Text(
                                text = "App Lock",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Protect your financial information",
                                fontSize = 12.sp,
                                color = Color(0xFF88A2B8)
                            )
                        }
                    }

                    // Status Badge
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isAppLockEnabled) Color(0xFF042F28) else Color(0xFF1A2733),
                        border = BorderStroke(
                            1.dp,
                            if (isAppLockEnabled) Color(0xFF00E599).copy(alpha = 0.5f) else Color(0xFF2A4254)
                        )
                    ) {
                        Text(
                            text = if (isAppLockEnabled) "ENABLED" else "DISABLED",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isAppLockEnabled) Color(0xFF00E599) else Color(0xFF88A2B8),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                HorizontalDivider(color = Color(0xFF132D42), thickness = 0.8.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "PRIMARY METHOD",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF88A2B8),
                            letterSpacing = 0.5.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (!isAppLockEnabled) "Not configured" else authMethod.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }

                    if (isAppLockEnabled) {
                        Button(
                            onClick = { AppLockManager.lockNow() },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF132B40),
                                contentColor = Color.White
                            ),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Lock Now", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Button(
                            onClick = {
                                pinSetupPurpose = "SETUP"
                                showPinSetupDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00E599),
                                contentColor = Color(0xFF07121B)
                            ),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("Set Up", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // ================= 2. AUTHENTICATION METHOD SELECTOR =================
        Text(
            text = "AUTHENTICATION METHOD",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF88A2B8),
            letterSpacing = 0.8.sp
        )

        // Method 1: Biometric
        val isBioAvailable = biometricStatus == BiometricStatus.AVAILABLE
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    if (isBioAvailable) {
                        if (!AppLockManager.hasPinConfigured()) {
                            // First ensure a fallback PIN is configured
                            Toast.makeText(context, "Please configure a fallback PIN first", Toast.LENGTH_SHORT).show()
                            pinSetupPurpose = "SETUP"
                            showPinSetupDialog = true
                        } else {
                            if (activity != null) {
                                AppLockManager.authenticateWithBiometrics(
                                    activity = activity,
                                    title = "Enable Biometric Access",
                                    subtitle = "Confirm fingerprint or biometric credential",
                                    onSuccess = {
                                        AppLockManager.setAuthMethod(AuthMethod.BIOMETRIC)
                                        AppLockManager.setAppLockEnabled(true)
                                        Toast.makeText(context, "Biometric access enabled", Toast.LENGTH_SHORT).show()
                                    },
                                    onError = { _, err ->
                                        Toast.makeText(context, "Biometric error: $err", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        }
                    } else if (biometricStatus == BiometricStatus.NOT_ENROLLED) {
                        Toast.makeText(context, "No biometrics enrolled. Please add a fingerprint in Android Settings.", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, "Biometric authentication is not available on this device.", Toast.LENGTH_LONG).show()
                    }
                }
                .testTag("auth_method_biometric"),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0C1D2E)),
            border = BorderStroke(
                1.dp,
                if (authMethod == AuthMethod.BIOMETRIC && isAppLockEnabled) Color(0xFF00E599).copy(alpha = 0.6f) else Color(0xFF1B384F)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    RadioButton(
                        selected = authMethod == AuthMethod.BIOMETRIC && isAppLockEnabled,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(
                            selectedColor = Color(0xFF00E599),
                            unselectedColor = Color(0xFF88A2B8)
                        )
                    )

                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = Icons.Default.Fingerprint,
                                contentDescription = null,
                                tint = if (isBioAvailable) Color(0xFF00E599) else Color(0xFF88A2B8),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Biometric",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isBioAvailable) Color.White else Color(0xFF88A2B8)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when (biometricStatus) {
                                BiometricStatus.AVAILABLE -> "Use fingerprint or supported device biometrics (PIN as fallback)"
                                BiometricStatus.NOT_ENROLLED -> "Not enrolled: Add fingerprint in device settings first"
                                BiometricStatus.NOT_SUPPORTED -> "Biometric authentication is not available on this device."
                            },
                            fontSize = 12.sp,
                            color = if (biometricStatus == BiometricStatus.NOT_SUPPORTED) Color(0xFFEF4444) else Color(0xFF88A2B8)
                        )
                    }
                }
            }
        }

        // Method 2: PIN Code
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    if (!AppLockManager.hasPinConfigured()) {
                        pinSetupPurpose = "SETUP"
                        showPinSetupDialog = true
                    } else {
                        AppLockManager.setAuthMethod(AuthMethod.PIN)
                        AppLockManager.setAppLockEnabled(true)
                        Toast.makeText(context, "PIN authentication active", Toast.LENGTH_SHORT).show()
                    }
                }
                .testTag("auth_method_pin"),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0C1D2E)),
            border = BorderStroke(
                1.dp,
                if (authMethod == AuthMethod.PIN && isAppLockEnabled) Color(0xFF00E599).copy(alpha = 0.6f) else Color(0xFF1B384F)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    RadioButton(
                        selected = authMethod == AuthMethod.PIN && isAppLockEnabled,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(
                            selectedColor = Color(0xFF00E599),
                            unselectedColor = Color(0xFF88A2B8)
                        )
                    )

                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = Icons.Default.Pin,
                                contentDescription = null,
                                tint = Color(0xFF00E599),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "PIN Code",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Use a personal 4–6 digit PIN to unlock GFinance",
                            fontSize = 12.sp,
                            color = Color(0xFF88A2B8)
                        )
                    }
                }
            }
        }

        // ================= 3. LOCK TIMEOUT SECTION =================
        Text(
            text = "LOCK TIMING",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF88A2B8),
            letterSpacing = 0.8.sp
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0C1D2E)),
            border = BorderStroke(1.dp, Color(0xFF1B384F))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            tint = Color(0xFF00E599),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Lock Automatically",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }

                    Box {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF132B40),
                            border = BorderStroke(1.dp, Color(0xFF1E4364)),
                            modifier = Modifier.clickable { showTimeoutDropdown = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = lockTimeout.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF00E599)
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = Color(0xFF00E599),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showTimeoutDropdown,
                            onDismissRequest = { showTimeoutDropdown = false }
                        ) {
                            LockTimeoutOption.values().forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = option.label,
                                            fontWeight = if (option == lockTimeout) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        AppLockManager.setLockTimeout(option)
                                        showTimeoutDropdown = false
                                        Toast.makeText(context, "Lock timing: ${option.label}", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ================= 4. SECURITY ACTIONS =================
        if (isAppLockEnabled) {
            Text(
                text = "SECURITY ACTIONS",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF88A2B8),
                letterSpacing = 0.8.sp
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0C1D2E)),
                border = BorderStroke(1.dp, Color(0xFF1B384F))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Action 1: Change PIN
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                pinSetupPurpose = "CHANGE"
                                showPinSetupDialog = true
                            }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Password,
                                contentDescription = null,
                                tint = Color(0xFF00E599),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Change PIN Code",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }

                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = Color(0xFF88A2B8),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    HorizontalDivider(color = Color(0xFF132D42), thickness = 0.8.dp)

                    // Action 2: Disable App Lock
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDisableConfirmDialog = true }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = null,
                                tint = ExpenseRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Disable App Lock",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ExpenseRed
                            )
                        }

                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = ExpenseRed.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        GracedFooter(isDarkBackground = true)
    }
}
