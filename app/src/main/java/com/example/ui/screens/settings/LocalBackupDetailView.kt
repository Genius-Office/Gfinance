package com.example.ui.screens.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.domain.BackupFrequency
import com.example.domain.backup.BackupDestination
import com.example.domain.backup.BackupEngine
import com.example.domain.backup.BackupItem
import com.example.domain.backup.BackupValidationResult
import com.example.domain.backup.GoogleDriveAuthManager
import com.example.domain.backup.export.CustomExportResult
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Complete Cloud Backup & Lost-Device Recovery Hub.
 * Combines Google Drive OAuth Cloud Sync, AES-256-GCM Recovery Passphrase encryption,
 * Automatic Backup Scheduling, Local Snapshots, and SAF File Export/Import.
 */
@Composable
fun LocalBackupDetailView(
    viewModel: FinanceViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    val availableBackups by viewModel.availableBackups.collectAsState()
    val isBusy by viewModel.isBackupBusy.collectAsState()
    val config by viewModel.backupSystemConfig.collectAsState()

    val isCloudAuthorized by viewModel.isCloudAuthorized.collectAsState()
    val cloudSyncError by viewModel.cloudSyncError.collectAsState()
    val backupOAuthClientId by viewModel.backupOAuthClientId.collectAsState()
    val hasBackupPassphrase by viewModel.hasBackupPassphrase.collectAsState()
    val importBatches by viewModel.importBatches.collectAsState()
    var showIntelligentImportWizard by remember { mutableStateOf(false) }

    // Pure in-memory sort of ALL snapshots (Cloud + Device) — zero File.exists() on Main thread
    val allSnapshots = remember(availableBackups) {
        availableBackups.sortedByDescending { it.timestamp }
    }
    val cloudCount = remember(allSnapshots) {
        allSnapshots.count { it.destination == BackupDestination.GOOGLE_DRIVE || it.destination == BackupDestination.BOTH }
    }
    val localCount = remember(allSnapshots) {
        allSnapshots.count { it.destination == BackupDestination.LOCAL || it.destination == BackupDestination.BOTH }
    }

    // OAuth Client ID expandable setup state
    var showAdvancedOAuth by remember { mutableStateOf(false) }
    var oauthClientIdInput by remember(backupOAuthClientId) { mutableStateOf(backupOAuthClientId) }
    var isAuthorizingDrive by remember { mutableStateOf(false) }

    // Native Google Play Services AuthorizationClient launcher (no custom URI scheme / browser redirect)
    val driveAuthorizationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK && activityResult.data != null) {
            try {
                val authorizationResult = Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(activityResult.data)
                val accessToken = authorizationResult.accessToken
                if (!accessToken.isNullOrBlank()) {
                    viewModel.completeNativeGoogleDriveAuth(accessToken) {
                        isAuthorizingDrive = false
                    }
                } else {
                    isAuthorizingDrive = false
                    viewModel.reportGoogleDriveAuthError(
                        "Google did not grant a Drive access token. Please try again and approve Drive access."
                    )
                }
            } catch (e: ApiException) {
                isAuthorizingDrive = false
                if (e.statusCode == CommonStatusCodes.CANCELED || e.statusCode == 12501) {
                    Toast.makeText(context, "Google Drive sign-in cancelled", Toast.LENGTH_SHORT).show()
                } else {
                    viewModel.reportGoogleDriveAuthError(
                        GoogleDriveAuthManager.describeAuthorizationFailure(e)
                    )
                }
            } catch (e: Exception) {
                isAuthorizingDrive = false
                viewModel.reportGoogleDriveAuthError(
                    GoogleDriveAuthManager.describeAuthorizationFailure(e)
                )
            }
        } else {
            isAuthorizingDrive = false
            Toast.makeText(context, "Google Drive sign-in cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    // Encryption passphrase dialog state
    var showPassphraseDialog by remember { mutableStateOf(false) }
    var newPassphraseInput by remember { mutableStateOf("") }
    var confirmPassphraseInput by remember { mutableStateOf("") }
    var showPassphraseChars by remember { mutableStateOf(false) }

    // Inspection & Restore dialog state
    var backupToInspect by remember { mutableStateOf<BackupItem?>(null) }
    var inspectedValidationResult by remember { mutableStateOf<BackupValidationResult?>(null) }
    var rawJsonToRestore by remember { mutableStateOf<String?>(null) }
    var restoreIsCloudItem by remember { mutableStateOf(false) }
    var restoreReplaceMode by remember { mutableStateOf(true) }
    var restorePassphrase by remember { mutableStateOf("") }
    var showRestorePassphraseField by remember { mutableStateOf(false) }
    var showRestorePassphraseChars by remember { mutableStateOf(false) }
    var isRestoring by remember { mutableStateOf(false) }

    var backupToDelete by remember { mutableStateOf<BackupItem?>(null) }

    // SAF CreateDocument Launcher (Export backup to user-chosen location)
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            val suggestedFileName = "GFinance_Backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.json"
            viewModel.exportBackupToCustomLocation(uri, suggestedFileName) { res ->
                if (res is CustomExportResult.Success) {
                    Toast.makeText(context, "Data exported successfully to ${res.fileName}!", Toast.LENGTH_LONG).show()
                } else if (res is CustomExportResult.Failure) {
                    Toast.makeText(context, "Export failed: ${res.errorMessage}", Toast.LENGTH_LONG).show()
                }
            }
        } else {
            Toast.makeText(context, "Export cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    // SAF OpenDocument Launcher (Import .json, .gfenc, or ZIP backup via UnifiedBackupManager.validateBackupFile)
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    val validation = withContext(Dispatchers.IO) {
                        viewModel.unifiedBackupManager.validateBackupFile(uri)
                    }
                    val fileName = uri.lastPathSegment?.substringAfterLast("/") ?: "Imported_Backup.json"
                    val looksEncrypted = fileName.endsWith(".gfenc", ignoreCase = true) ||
                        validation.rawJson.contains("\"ciphertext\"", ignoreCase = true) ||
                        validation.rawJson.contains("\"encrypted\"", ignoreCase = true) ||
                        (validation.errorMessage?.contains("passphrase", ignoreCase = true) == true) ||
                        (validation.errorMessage?.contains("encrypt", ignoreCase = true) == true)

                    if (validation.isValid || looksEncrypted) {
                        val payload = validation.rawJson.ifBlank {
                            withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)?.use { stream ->
                                    stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                                } ?: ""
                            }
                        }
                        if (payload.isNotBlank()) {
                            rawJsonToRestore = payload
                            inspectedValidationResult = validation
                            restoreIsCloudItem = false
                            restorePassphrase = ""
                            showRestorePassphraseField = looksEncrypted || hasBackupPassphrase
                            backupToInspect = BackupItem(
                                id = uri.toString(),
                                fileName = fileName,
                                destination = BackupDestination.LOCAL,
                                timestamp = if (validation.timestamp > 0L) validation.timestamp else System.currentTimeMillis(),
                                formattedDateTime = validation.formattedDate.ifBlank { "Imported File" },
                                fileSizeBytes = payload.toByteArray(Charsets.UTF_8).size.toLong(),
                                counts = validation.counts,
                                baseCurrency = validation.baseCurrency,
                                appMode = validation.appMode,
                                folderName = "Imported File",
                                isValid = validation.isValid,
                                integrityVerified = validation.integrityVerified,
                                rawJson = payload
                            )
                        } else {
                            Toast.makeText(context, "Could not read backup file content", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(
                            context,
                            "Incompatible backup file: ${validation.errorMessage ?: "Format unreadable"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Error importing file: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.unifiedBackupManager.refreshBackups()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .testTag("local_backup_scroll"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. GOOGLE DRIVE CLOUD PROTECTION & LOST-DEVICE RECOVERY CARD
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = financeColors.heroCardContainer),
                border = BorderStroke(
                    width = 1.2.dp,
                    color = if (isCloudAuthorized) MintAccent.copy(alpha = 0.55f) else financeColors.heroCardBorder
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cloud_backup_status_card")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isCloudAuthorized) DarkGreenContainer else WarningAmber.copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = if (isCloudAuthorized) "CLOUD PROTECTED" else "LOCAL-ONLY",
                                        color = if (isCloudAuthorized) MintAccent else WarningAmberLightText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                if (hasBackupPassphrase) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = DarkNavyCard
                                    ) {
                                        Text(
                                            text = "E2E LOCKED",
                                            color = PaleGreenContainer,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Google Drive Cloud Recovery",
                                color = PureWhite,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = if (isCloudAuthorized) {
                                    config.googleAccountEmail.ifBlank { "Google Drive account connected" }
                                } else {
                                    "Connect Google Drive to recover data if your phone is lost or replaced"
                                },
                                color = SlateGrey300,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = CircleShape,
                            color = if (isCloudAuthorized) ForestGreenPrimary else DarkNavyCard,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isCloudAuthorized) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                    contentDescription = null,
                                    tint = if (isCloudAuthorized) PureWhite else WarningAmberLightText,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    // Honest Cloud Sync Error Banner (if any)
                    if (!cloudSyncError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.errorContainer,
                            border = BorderStroke(1.dp, ExpenseRedDarkSurface.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = cloudSyncError!!,
                                    color = colorScheme.onErrorContainer,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = DarkNavyBorder)

                    // Metrics Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Last Sync", color = SlateGrey400, fontSize = 11.sp)
                            Text(
                                text = config.lastBackupFormatted,
                                color = PureWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Cloud", color = SlateGrey400, fontSize = 11.sp)
                            Text(
                                text = "$cloudCount",
                                color = MintAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Device", color = SlateGrey400, fontSize = 11.sp)
                            Text(
                                text = "$localCount",
                                color = PaleGreenContainer,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    // Cloud Action Buttons
                    if (!isCloudAuthorized) {
                        Button(
                            onClick = {
                                if (isAuthorizingDrive) return@Button
                                isAuthorizingDrive = true
                                viewModel.unifiedBackupManager.setCloudSyncError(null)
                                try {
                                    val hostActivity = context.findHostActivity()
                                    val client = if (hostActivity != null) {
                                        Identity.getAuthorizationClient(hostActivity)
                                    } else {
                                        Identity.getAuthorizationClient(context)
                                    }
                                    val authRequest = GoogleDriveAuthManager.buildNativeAuthorizationRequest()
                                    client.authorize(authRequest)
                                        .addOnSuccessListener { result ->
                                            if (result.hasResolution()) {
                                                val pendingIntent = result.pendingIntent
                                                if (pendingIntent != null) {
                                                    try {
                                                        driveAuthorizationLauncher.launch(
                                                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                                                        )
                                                    } catch (e: Exception) {
                                                        isAuthorizingDrive = false
                                                        viewModel.reportGoogleDriveAuthError(
                                                            "Could not open Google consent prompt: ${e.localizedMessage}"
                                                        )
                                                    }
                                                } else {
                                                    isAuthorizingDrive = false
                                                    viewModel.reportGoogleDriveAuthError(
                                                        "Google authorization requires consent, but no prompt was returned."
                                                    )
                                                }
                                            } else {
                                                val accessToken = result.accessToken
                                                if (!accessToken.isNullOrBlank()) {
                                                    viewModel.completeNativeGoogleDriveAuth(accessToken) {
                                                        isAuthorizingDrive = false
                                                    }
                                                } else {
                                                    isAuthorizingDrive = false
                                                    viewModel.reportGoogleDriveAuthError(
                                                        "Google did not return a Drive access token."
                                                    )
                                                }
                                            }
                                        }
                                        .addOnFailureListener { e ->
                                            isAuthorizingDrive = false
                                            if (e is ApiException &&
                                                (e.statusCode == CommonStatusCodes.CANCELED || e.statusCode == 12501)
                                            ) {
                                                Toast.makeText(context, "Google Drive sign-in cancelled", Toast.LENGTH_SHORT).show()
                                            } else {
                                                viewModel.reportGoogleDriveAuthError(
                                                    GoogleDriveAuthManager.describeAuthorizationFailure(e)
                                                )
                                            }
                                        }
                                } catch (e: Exception) {
                                    isAuthorizingDrive = false
                                    viewModel.reportGoogleDriveAuthError(
                                        GoogleDriveAuthManager.describeAuthorizationFailure(e)
                                    )
                                }
                            },
                            enabled = !isAuthorizingDrive,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("google_drive_signin_button")
                        ) {
                            if (isAuthorizingDrive) {
                                CircularProgressIndicator(
                                    color = PureWhite,
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Connecting to Google Drive...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            } else {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sign In with Google Drive", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    } else {
                        Button(
                            onClick = { viewModel.performCloudBackupNow() },
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sync_to_cloud_now_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Syncing to Google Drive...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sync to Cloud Now", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.discoverRemoteCloudBackups() },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MintAccent.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MintAccent),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("scan_cloud_backups_button")
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan Cloud Backups", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = { viewModel.disconnectGoogleDriveAccount() },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ExpenseRedDarkSurface.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRedDarkSurface),
                                modifier = Modifier.testTag("disconnect_cloud_button")
                            ) {
                                Text("Disconnect", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Expandable Advanced OAuth Client ID Setup Row
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DarkNavyCard,
                        border = BorderStroke(1.dp, DarkNavyBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showAdvancedOAuth = !showAdvancedOAuth },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Key, contentDescription = null, tint = SlateGrey300, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Advanced OAuth Setup (Client ID)",
                                        color = SlateGrey200,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Icon(
                                    imageVector = if (showAdvancedOAuth) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = "Toggle OAuth setup",
                                    tint = SlateGrey300,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            AnimatedVisibility(visible = showAdvancedOAuth) {
                                Column(
                                    modifier = Modifier.padding(top = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Google Drive now signs in natively via Google Play Services (no browser redirect or custom URI scheme needed). Use this field only if you want a custom Android OAuth 2.0 Client ID override.",
                                        fontSize = 11.sp,
                                        color = SlateGrey300
                                    )
                                    OutlinedTextField(
                                        value = oauthClientIdInput,
                                        onValueChange = { oauthClientIdInput = it },
                                        placeholder = { Text("xxxx.apps.googleusercontent.com", color = SlateGrey400, fontSize = 12.sp) },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = PureWhite,
                                            unfocusedTextColor = PureWhite,
                                            focusedBorderColor = MintAccent,
                                            unfocusedBorderColor = DarkNavyBorder,
                                            focusedContainerColor = DarkNavyInputBg,
                                            unfocusedContainerColor = DarkNavyInputBg
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            viewModel.setBackupOAuthClientId(oauthClientIdInput.trim())
                                            Toast.makeText(context, "OAuth Client ID saved", Toast.LENGTH_SHORT).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ForestGreenPrimary,
                                            contentColor = PureWhite
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Text("Save Client ID", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. END-TO-END ENCRYPTION CARD (AES-256-GCM RECOVERY PASSPHRASE)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backup_encryption_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.primary.copy(alpha = 0.14f),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.EnhancedEncryption,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "End-to-End Encryption (AES-256-GCM)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = if (hasBackupPassphrase) {
                                        "Zero-knowledge custom recovery passphrase active"
                                    } else {
                                        "Using default account-linked encryption"
                                    },
                                    fontSize = 11.5.sp,
                                    color = if (hasBackupPassphrase) financeColors.positive else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = if (hasBackupPassphrase) {
                            "Your cloud backups are locked with your personal recovery passphrase before leaving this device. Remember this passphrase — you will need it when restoring on a new phone."
                        } else {
                            "Backups are automatically protected with account-linked encryption. Optionally set a custom zero-knowledge passphrase so only you can decrypt cloud backups."
                        },
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                newPassphraseInput = ""
                                confirmPassphraseInput = ""
                                showPassphraseDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, colorScheme.primary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("set_backup_passphrase_button")
                        ) {
                            Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (hasBackupPassphrase) "Change Passphrase" else "Set Recovery Passphrase",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (hasBackupPassphrase) {
                            TextButton(
                                onClick = {
                                    viewModel.setBackupPassphrase(null)
                                    Toast.makeText(context, "Custom passphrase removed (reverted to account-linked encryption)", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = financeColors.expense)
                            ) {
                                Text("Remove", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        // 3. AUTOMATIC BACKUP SCHEDULE CARD (Toggle + Destination + Frequency)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.EventRepeat,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Automatic Backup Schedule",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (config.isAutoBackupEnabled) {
                                    "${config.autoFrequency.displayName} • ${config.preferredDestination.displayName}"
                                } else {
                                    "Automatic scheduled backups are paused"
                                },
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = config.isAutoBackupEnabled,
                            onCheckedChange = { checked ->
                                viewModel.unifiedBackupManager.updateConfig(isAutoBackupEnabled = checked)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PureWhite,
                                checkedTrackColor = ForestGreenPrimary
                            ),
                            modifier = Modifier.testTag("daily_auto_backup_switch")
                        )
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Backup Destination Picker
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Backup Destination",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                BackupDestination.LOCAL to "Device",
                                BackupDestination.GOOGLE_DRIVE to "Cloud",
                                BackupDestination.BOTH to "Both"
                            ).forEach { (dest, label) ->
                                val selected = config.preferredDestination == dest
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) colorScheme.primary else financeColors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            viewModel.unifiedBackupManager.updateConfig(preferredDestination = dest)
                                        }
                                        .testTag("backup_dest_${dest.name.lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Backup Frequency Picker
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Schedule Frequency",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BackupFrequency.values().forEach { freq ->
                                val selected = config.autoFrequency == freq
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) colorScheme.primary else financeColors.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            viewModel.unifiedBackupManager.updateConfig(autoFrequency = freq)
                                        }
                                        .testTag("backup_freq_${freq.name.lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = freq.displayName,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3B. INTELLIGENT FINANCIAL DATA IMPORT & MIGRATION (.MMBAK, .XLSX, .XLS, .CSV, .JSON)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("intelligent_import_hub_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.primaryContainer,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesomeMotion,
                                        contentDescription = null,
                                        tint = colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Intelligent Financial Data Import",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "Import .mmbak, Excel (.xlsx/.xls), CSV & JSON with interactive account & category reconciliation",
                                    fontSize = 11.5.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (importBatches.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "${importBatches.size} Batches",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showIntelligentImportWizard = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreenPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.3f)
                                .height(46.dp)
                                .testTag("launch_intelligent_import_button")
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import Wizard", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        viewModel.shareOfficialExcelTemplate(context)
                                    }
                                    if (ok) {
                                        Toast.makeText(context, "Excel template (.xlsx) ready to share or save", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, colorScheme.primary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("backup_download_template_button")
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Template", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        // 4. LOCAL & MANUAL FILE ACTIONS (Create Local Snapshot, SAF Export, SAF Import)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Manual Device Backup & File Transfer",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colorScheme.onSurface
                    )

                    Button(
                        onClick = {
                            viewModel.triggerLocalBackup(isAuto = false) { ok ->
                                if (ok) {
                                    Toast.makeText(context, "Local backup created successfully!", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Failed to create local backup", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("create_local_backup_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ForestGreenPrimary,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(12.dp),
                        enabled = !isBusy
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                color = PureWhite,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Working...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Create Local Backup Now", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val defaultName = "GFinance_Backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.json"
                                try {
                                    exportLauncher.launch(defaultName)
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(context, "No document manager app found to save files.", Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("export_data_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NavyPrimary,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export File", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                try {
                                    importLauncher.launch(arrayOf("application/json", "application/zip", "application/octet-stream", "*/*"))
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(context, "No file picker app found on this device.", Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("import_data_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.2.dp, colorScheme.primary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.primary)
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import File", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // 5. CLOUD & LOCAL SNAPSHOTS LIST HEADER
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CLOUD & DEVICE SNAPSHOTS (${allSnapshots.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                IconButton(
                    onClick = {
                        viewModel.unifiedBackupManager.refreshBackups()
                        if (isCloudAuthorized) {
                            viewModel.discoverRemoteCloudBackups()
                        }
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh snapshots",
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 6. SNAPSHOTS LIST
        if (allSnapshots.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.CloudQueue,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No cloud or device backups yet",
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Sign in to Google Drive or create a local backup above to protect your financial ledger.",
                                color = colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        } else {
            items(allSnapshots, key = { "${it.destination.name}_${it.id}" }) { item ->
                BackupSnapshotCard(
                    item = item,
                    onRestore = {
                        coroutineScope.launch {
                            val isCloud = item.destination == BackupDestination.GOOGLE_DRIVE
                            val content = viewModel.unifiedBackupManager.getBackupContent(item)
                            if (!content.isNullOrBlank()) {
                                val validation = withContext(Dispatchers.IO) {
                                    viewModel.unifiedBackupManager.validateBackup(content)
                                }
                                rawJsonToRestore = content
                                inspectedValidationResult = validation
                                restoreIsCloudItem = isCloud
                                restorePassphrase = ""
                                showRestorePassphraseField = item.fileName.endsWith(".gfenc", ignoreCase = true) ||
                                    content.contains("\"ciphertext\"", ignoreCase = true) ||
                                    hasBackupPassphrase
                                backupToInspect = item
                            } else if (isCloud) {
                                // Remote-only Google Drive snapshot (will be downloaded & decrypted by ViewModel on confirm)
                                rawJsonToRestore = ""
                                inspectedValidationResult = BackupValidationResult(
                                    isValid = item.isValid,
                                    formattedDate = item.formattedDateTime,
                                    timestamp = item.timestamp,
                                    baseCurrency = item.baseCurrency,
                                    appMode = item.appMode,
                                    counts = item.counts,
                                    integrityVerified = item.integrityVerified
                                )
                                restoreIsCloudItem = true
                                restorePassphrase = ""
                                showRestorePassphraseField = item.fileName.endsWith(".gfenc", ignoreCase = true) || hasBackupPassphrase
                                backupToInspect = item
                            } else {
                                Toast.makeText(context, "Could not load backup content", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onShare = {
                        coroutineScope.launch {
                            val shareUri = withContext(Dispatchers.IO) {
                                resolveLocalBackupShareUri(context, item)
                            }
                            if (shareUri != null) {
                                try {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_STREAM, shareUri)
                                        putExtra(Intent.EXTRA_SUBJECT, "GFinance Local Backup - ${item.fileName}")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share GFinance Backup"))
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Error sharing backup: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, "Backup file not found on disk", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onDelete = {
                        backupToDelete = item
                    }
                )
            }
        }

        // 7. SAFETY SNAPSHOT INFORMATION BOX
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surfaceVariant),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Automatic Pre-Restore Safety Snapshot",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Before restoring any cloud or local backup, GFinance automatically archives a local safety snapshot so you can never lose your current ledger by mistake.",
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }
        }
    }

    // ================= SET / CHANGE RECOVERY PASSPHRASE DIALOG =================
    if (showPassphraseDialog) {
        val mismatch = confirmPassphraseInput.isNotEmpty() && newPassphraseInput != confirmPassphraseInput
        AlertDialog(
            onDismissRequest = { showPassphraseDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.EnhancedEncryption, contentDescription = null, tint = colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (hasBackupPassphrase) "Update Recovery Passphrase" else "Set Recovery Passphrase",
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Encrypts cloud backups with AES-256-GCM using a key derived from your passphrase. Keep it somewhere safe — GFinance cannot reset a forgotten passphrase.",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newPassphraseInput,
                        onValueChange = { newPassphraseInput = it },
                        label = { Text("Recovery Passphrase") },
                        singleLine = true,
                        visualTransformation = if (showPassphraseChars) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassphraseChars = !showPassphraseChars }) {
                                Icon(
                                    imageVector = if (showPassphraseChars) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPassphraseInput,
                        onValueChange = { confirmPassphraseInput = it },
                        label = { Text("Confirm Passphrase") },
                        singleLine = true,
                        isError = mismatch,
                        supportingText = if (mismatch) {
                            { Text("Passphrases do not match", color = colorScheme.error) }
                        } else null,
                        visualTransformation = if (showPassphraseChars) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setBackupPassphrase(newPassphraseInput.trim())
                        showPassphraseDialog = false
                        Toast.makeText(context, "AES-256 recovery passphrase enabled!", Toast.LENGTH_SHORT).show()
                    },
                    enabled = newPassphraseInput.trim().length >= 4 && newPassphraseInput == confirmPassphraseInput,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Save Passphrase", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPassphraseDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // ================= INSPECTION & RESTORE DIALOG =================
    if (backupToInspect != null && inspectedValidationResult != null && rawJsonToRestore != null) {
        val targetItem = backupToInspect!!
        val validation = inspectedValidationResult!!
        val currentJson = rawJsonToRestore!!

        AlertDialog(
            onDismissRequest = {
                if (!isRestoring) {
                    backupToInspect = null
                    inspectedValidationResult = null
                    rawJsonToRestore = null
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (restoreIsCloudItem) Icons.Default.CloudDownload else Icons.Default.Restore,
                        contentDescription = null,
                        tint = colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (restoreIsCloudItem) "Restore Cloud Backup" else "Restore Backup",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = colorScheme.onSurface
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Backup Identity Box
                    Surface(
                        color = colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = targetItem.fileName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Created: ${validation.formattedDate.ifBlank { targetItem.formattedDateTime }}",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )

                            // HONEST SHA-256 Checksum Badge
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 5.dp)
                            ) {
                                if (validation.integrityVerified) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = financeColors.positive,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Verified SHA-256 Checksum",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = financeColors.positive
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = financeColors.warning,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Legacy / Unverified Checksum",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = financeColors.warning
                                    )
                                }
                            }
                        }
                    }

                    // Content Breakdown Stats (with high-contrast semantic ink)
                    Text(
                        text = "Records contained in backup:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("• Transactions: ${validation.counts.transactionsCount}", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        Text("• Accounts: ${validation.counts.accountsCount}", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("• Budgets: ${validation.counts.budgetsCount}", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        Text("• Goals: ${validation.counts.goalsCount}", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("• Habits: ${validation.counts.habitsCount}", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        Text("• Currency: ${validation.baseCurrency}", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    }

                    // Optional Recovery Passphrase Input
                    if (showRestorePassphraseField) {
                        OutlinedTextField(
                            value = restorePassphrase,
                            onValueChange = { restorePassphrase = it },
                            label = { Text("Recovery Passphrase (if encrypted)") },
                            singleLine = true,
                            visualTransformation = if (showRestorePassphraseChars) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showRestorePassphraseChars = !showRestorePassphraseChars }) {
                                    Icon(
                                        imageVector = if (showRestorePassphraseChars) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = "Toggle passphrase visibility"
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restore_passphrase_input")
                        )
                    } else {
                        TextButton(
                            onClick = { showRestorePassphraseField = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.primary),
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Backup encrypted? Enter recovery passphrase", fontSize = 11.5.sp)
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Restoration Mode Selector
                    Text(
                        text = "Restoration Mode:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { restoreReplaceMode = true },
                            color = if (restoreReplaceMode) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                            border = if (restoreReplaceMode) BorderStroke(1.2.dp, colorScheme.primary) else BorderStroke(1.dp, financeColors.cardBorder),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Replace All",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (restoreReplaceMode) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                                Text(
                                    text = "Clean State",
                                    fontSize = 10.sp,
                                    color = if (restoreReplaceMode) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { restoreReplaceMode = false },
                            color = if (!restoreReplaceMode) colorScheme.primaryContainer else colorScheme.surfaceVariant,
                            border = if (!restoreReplaceMode) BorderStroke(1.2.dp, colorScheme.primary) else BorderStroke(1.dp, financeColors.cardBorder),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Merge Data",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (!restoreReplaceMode) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                                Text(
                                    text = "Append Records",
                                    fontSize = 10.sp,
                                    color = if (!restoreReplaceMode) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = "A pre-restore safety snapshot will be archived before proceeding.",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isRestoring = true
                        val pass = restorePassphrase.trim().ifBlank { null }
                        val finishRestore: (Boolean, String) -> Unit = { success, msg ->
                            coroutineScope.launch {
                                isRestoring = false
                                if (success) {
                                    backupToInspect = null
                                    inspectedValidationResult = null
                                    rawJsonToRestore = null
                                }
                                if (msg.isNotBlank()) {
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                        if (restoreIsCloudItem || currentJson.isBlank()) {
                            viewModel.restoreFromCloudItem(
                                item = targetItem,
                                replaceMode = restoreReplaceMode,
                                passphrase = pass,
                                onComplete = finishRestore
                            )
                        } else {
                            viewModel.restoreFromUnifiedBackup(
                                backupJson = currentJson,
                                replaceMode = restoreReplaceMode,
                                passphrase = pass,
                                onComplete = finishRestore
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    enabled = !isRestoring,
                    modifier = Modifier.testTag("confirm_restore_backup_button")
                ) {
                    if (isRestoring) {
                        CircularProgressIndicator(color = PureWhite, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restoring...", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Restore Backup", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        backupToInspect = null
                        inspectedValidationResult = null
                        rawJsonToRestore = null
                    },
                    enabled = !isRestoring,
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // ================= DELETE CONFIRMATION DIALOG =================
    if (backupToDelete != null) {
        val target = backupToDelete!!
        AlertDialog(
            onDismissRequest = { backupToDelete = null },
            title = {
                Text("Delete Backup Snapshot?", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
            },
            text = {
                Text(
                    text = "Are you sure you want to permanently delete '${target.fileName}'?",
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            val ok = viewModel.unifiedBackupManager.deleteBackup(target)
                            if (ok) {
                                Toast.makeText(context, "Backup deleted", Toast.LENGTH_SHORT).show()
                            }
                            backupToDelete = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonExpense,
                        contentColor = PureWhite
                    )
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { backupToDelete = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showIntelligentImportWizard) {
        com.example.ui.screens.importer.FinancialImportWizardDialog(
            viewModel = viewModel,
            onDismiss = { showIntelligentImportWizard = false }
        )
    }
}

/**
 * Individual Card representing either a Cloud (Google Drive) or Device (Local) backup snapshot.
 */
@Composable
private fun BackupSnapshotCard(
    item: BackupItem,
    onRestore: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val isCloud = item.destination == BackupDestination.GOOGLE_DRIVE
    val isBoth = item.destination == BackupDestination.BOTH

    Card(
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, financeColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("local_backup_item_${item.fileName}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isCloud) colorScheme.secondaryContainer else colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isCloud) Icons.Default.Cloud else Icons.Default.Description,
                                contentDescription = null,
                                tint = if (isCloud) colorScheme.onSecondaryContainer else colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.fileName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${item.formattedDateTime} • ${formatFileSize(item.fileSizeBytes)}",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Source Badge: Cloud vs Device
                    Surface(
                        color = if (isCloud || isBoth) colorScheme.secondaryContainer else colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(5.dp)
                    ) {
                        Text(
                            text = when {
                                isBoth -> "Cloud + Device"
                                isCloud -> "Cloud"
                                else -> "Device"
                            },
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isCloud || isBoth) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    if (item.isLatest) {
                        Surface(
                            color = colorScheme.primaryContainer,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "LATEST",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Counts Summary Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.8.dp, financeColors.cardBorder)
                ) {
                    Text(
                        text = "${item.counts.transactionsCount} Transactions",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Surface(
                    color = colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.8.dp, financeColors.cardBorder)
                ) {
                    Text(
                        text = "${item.counts.accountsCount} Accounts",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Surface(
                    color = colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.8.dp, financeColors.cardBorder)
                ) {
                    Text(
                        text = "${item.counts.budgetsCount} Budgets",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = financeColors.cardBorder)
            Spacer(modifier = Modifier.height(8.dp))

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!isCloud) {
                        OutlinedButton(
                            onClick = onShare,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, financeColors.cardBorder),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = colorScheme.onSurface),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Share", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete",
                            tint = financeColors.expense,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Button(
                    onClick = onRestore,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(
                        imageVector = if (isCloud) Icons.Default.CloudDownload else Icons.Default.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restore", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext?.findHostActivity()
    else -> null
}

/**
 * Resolves a FileProvider URI for a local backup file off the Main thread.
 */
private fun resolveLocalBackupShareUri(context: Context, item: BackupItem): Uri? {
    return try {
        val path = item.sourceFilePath ?: item.id
        val file = File(path)
        if (file.exists() && file.isFile) {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024 * 1024))
        bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes.toDouble() / 1024)
        else -> "$bytes B"
    }
}
