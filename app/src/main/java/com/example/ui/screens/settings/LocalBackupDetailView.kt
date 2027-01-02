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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.R
import com.example.domain.BackupFrequency
import com.example.domain.LanguageService
import com.example.domain.backup.BackupDestination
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
                        LanguageService.getLocalizedString(context, R.string.backup_signin_error, "")
                    )
                }
            } catch (e: ApiException) {
                isAuthorizingDrive = false
                if (e.statusCode == CommonStatusCodes.CANCELED || e.statusCode == 12501) {
                    Toast.makeText(context, LanguageService.getLocalizedString(context, R.string.action_cancel), Toast.LENGTH_SHORT).show()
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
            Toast.makeText(context, LanguageService.getLocalizedString(context, R.string.action_cancel), Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(
                        context,
                        LanguageService.getLocalizedString(context, R.string.backup_exported_toast, res.fileName),
                        Toast.LENGTH_LONG
                    ).show()
                } else if (res is CustomExportResult.Failure) {
                    Toast.makeText(
                        context,
                        LanguageService.getLocalizedString(context, R.string.backup_export_failed, res.errorMessage),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } else {
            Toast.makeText(
                context,
                LanguageService.getLocalizedString(context, R.string.backup_export_cancelled),
                Toast.LENGTH_SHORT
            ).show()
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
                            val importedLabel = LanguageService.getLocalizedString(context, R.string.backup_import_file_btn)
                            backupToInspect = BackupItem(
                                id = uri.toString(),
                                fileName = fileName,
                                destination = BackupDestination.LOCAL,
                                timestamp = if (validation.timestamp > 0L) validation.timestamp else System.currentTimeMillis(),
                                formattedDateTime = validation.formattedDate.ifBlank { importedLabel },
                                fileSizeBytes = payload.toByteArray(Charsets.UTF_8).size.toLong(),
                                counts = validation.counts,
                                baseCurrency = validation.baseCurrency,
                                appMode = validation.appMode,
                                folderName = importedLabel,
                                isValid = validation.isValid,
                                integrityVerified = validation.integrityVerified,
                                rawJson = payload
                            )
                        } else {
                            Toast.makeText(
                                context,
                                LanguageService.getLocalizedString(context, R.string.backup_read_error),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        Toast.makeText(
                            context,
                            LanguageService.getLocalizedString(
                                context,
                                R.string.backup_incompatible,
                                validation.errorMessage ?: ""
                            ),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(
                        context,
                        LanguageService.getLocalizedString(
                            context,
                            R.string.backup_import_error,
                            e.localizedMessage ?: ""
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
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
                                        text = stringResource(
                                            if (isCloudAuthorized) R.string.backup_badge_cloud_protected else R.string.backup_badge_local_only
                                        ),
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
                                            text = stringResource(R.string.backup_badge_e2e_locked),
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
                                text = stringResource(R.string.backup_drive_title),
                                color = PureWhite,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = if (isCloudAuthorized) {
                                    config.googleAccountEmail.ifBlank { stringResource(R.string.backup_drive_connected) }
                                } else {
                                    stringResource(R.string.backup_drive_disconnected)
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
                            Text(stringResource(R.string.backup_last_sync), color = SlateGrey400, fontSize = 11.sp)
                            Text(
                                text = if (config.lastBackupTimestamp > 0L) {
                                    LanguageService.formatLocalizedDate(config.lastBackupTimestamp, "dd MMM yyyy, HH:mm")
                                } else {
                                    config.lastBackupFormatted
                                },
                                color = PureWhite,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.backup_cloud_label), color = SlateGrey400, fontSize = 11.sp)
                            Text(
                                text = "$cloudCount",
                                color = MintAccent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(stringResource(R.string.backup_device_label), color = SlateGrey400, fontSize = 11.sp)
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
                                                            LanguageService.getLocalizedString(
                                                                context,
                                                                R.string.backup_signin_error,
                                                                e.localizedMessage ?: ""
                                                            )
                                                        )
                                                    }
                                                } else {
                                                    isAuthorizingDrive = false
                                                    viewModel.reportGoogleDriveAuthError(
                                                        LanguageService.getLocalizedString(context, R.string.backup_signin_error, "")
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
                                                        LanguageService.getLocalizedString(context, R.string.backup_signin_error, "")
                                                    )
                                                }
                                            }
                                        }
                                        .addOnFailureListener { e ->
                                            isAuthorizingDrive = false
                                            if (e is ApiException &&
                                                (e.statusCode == CommonStatusCodes.CANCELED || e.statusCode == 12501)
                                            ) {
                                                Toast.makeText(
                                                    context,
                                                    LanguageService.getLocalizedString(context, R.string.action_cancel),
                                                    Toast.LENGTH_SHORT
                                                ).show()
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
                                Text(stringResource(R.string.backup_working), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            } else {
                                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.backup_signin_btn), fontWeight = FontWeight.Bold, fontSize = 14.sp)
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
                                Text(stringResource(R.string.backup_syncing), fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.backup_sync_now_btn), fontWeight = FontWeight.Bold, fontSize = 14.sp)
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
                                Text(stringResource(R.string.backup_scan_cloud_btn), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = { viewModel.disconnectGoogleDriveAccount() },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ExpenseRedDarkSurface.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRedDarkSurface),
                                modifier = Modifier.testTag("disconnect_cloud_button")
                            ) {
                                Text(stringResource(R.string.backup_disconnect_btn), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                                        text = stringResource(R.string.backup_oauth_title),
                                        color = SlateGrey200,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Icon(
                                    imageVector = if (showAdvancedOAuth) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = stringResource(R.string.backup_oauth_toggle_cd),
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
                                        text = stringResource(R.string.backup_oauth_hint),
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
                                            Toast.makeText(
                                                context,
                                                LanguageService.getLocalizedString(context, R.string.backup_oauth_saved),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ForestGreenPrimary,
                                            contentColor = PureWhite
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Text(stringResource(R.string.backup_oauth_save_btn), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                                    text = stringResource(R.string.backup_e2e_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(
                                        if (hasBackupPassphrase) R.string.backup_e2e_custom_active else R.string.backup_e2e_default_active
                                    ),
                                    fontSize = 11.5.sp,
                                    color = if (hasBackupPassphrase) financeColors.positive else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(
                            if (hasBackupPassphrase) R.string.backup_e2e_custom_desc else R.string.backup_e2e_default_desc
                        ),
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
                                text = stringResource(
                                    if (hasBackupPassphrase) R.string.backup_change_passphrase else R.string.backup_set_passphrase
                                ),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (hasBackupPassphrase) {
                            TextButton(
                                onClick = {
                                    viewModel.setBackupPassphrase(null)
                                    Toast.makeText(
                                        context,
                                        LanguageService.getLocalizedString(context, R.string.backup_passphrase_removed),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = financeColors.expense)
                            ) {
                                Text(stringResource(R.string.next_exp_remove), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                                    text = stringResource(R.string.backup_schedule_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (config.isAutoBackupEnabled) {
                                    "${localizedBackupFrequencyLabel(config.autoFrequency)} • ${localizedBackupDestinationLabel(config.preferredDestination)}"
                                } else {
                                    stringResource(R.string.backup_schedule_paused)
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
                            text = stringResource(R.string.backup_destination_label),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                BackupDestination.LOCAL to stringResource(R.string.backup_device_label),
                                BackupDestination.GOOGLE_DRIVE to stringResource(R.string.backup_cloud_label),
                                BackupDestination.BOTH to stringResource(R.string.backup_dest_both)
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
                            text = stringResource(R.string.backup_schedule_freq_label),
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
                                            text = localizedBackupFrequencyLabel(freq),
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
                                    text = stringResource(R.string.backup_import_card_title),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.backup_import_card_sub),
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
                                    text = stringResource(R.string.backup_batches_badge, importBatches.size),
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
                            Text(stringResource(R.string.backup_import_wizard_btn), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        viewModel.shareOfficialExcelTemplate(context)
                                    }
                                    if (ok) {
                                        Toast.makeText(
                                            context,
                                            LanguageService.getLocalizedString(context, R.string.backup_template_ready),
                                            Toast.LENGTH_SHORT
                                        ).show()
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
                            Text(stringResource(R.string.backup_template_btn), fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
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
                        text = stringResource(R.string.backup_manual_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = colorScheme.onSurface
                    )

                    Button(
                        onClick = {
                            viewModel.triggerLocalBackup(isAuto = false) { ok ->
                                if (ok) {
                                    Toast.makeText(
                                        context,
                                        LanguageService.getLocalizedString(context, R.string.backup_local_created),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        context,
                                        LanguageService.getLocalizedString(context, R.string.backup_local_failed),
                                        Toast.LENGTH_SHORT
                                    ).show()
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
                            Text(stringResource(R.string.backup_working), fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.backup_create_local_btn), fontWeight = FontWeight.Bold, fontSize = 14.sp)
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
                                    Toast.makeText(
                                        context,
                                        LanguageService.getLocalizedString(context, R.string.backup_no_doc_app),
                                        Toast.LENGTH_LONG
                                    ).show()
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
                            Text(stringResource(R.string.backup_export_file_btn), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                try {
                                    importLauncher.launch(arrayOf("application/json", "application/zip", "application/octet-stream", "*/*"))
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(
                                        context,
                                        LanguageService.getLocalizedString(context, R.string.backup_no_picker_app),
                                        Toast.LENGTH_LONG
                                    ).show()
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
                            Text(stringResource(R.string.backup_import_file_btn), fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                    text = stringResource(R.string.backup_snapshots_header, allSnapshots.size),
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
                        contentDescription = stringResource(R.string.backup_refresh_cd),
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
                                text = stringResource(R.string.backup_no_snapshots_title),
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.backup_no_snapshots_sub),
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
                                Toast.makeText(
                                    context,
                                    LanguageService.getLocalizedString(context, R.string.backup_load_error),
                                    Toast.LENGTH_SHORT
                                ).show()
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
                                    val shareTitle = LanguageService.getLocalizedString(context, R.string.backup_share_title)
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_STREAM, shareUri)
                                        putExtra(Intent.EXTRA_SUBJECT, "$shareTitle - ${item.fileName}")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, shareTitle))
                                } catch (e: Exception) {
                                    Toast.makeText(
                                        context,
                                        LanguageService.getLocalizedString(
                                            context,
                                            R.string.backup_share_error,
                                            e.localizedMessage ?: ""
                                        ),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    LanguageService.getLocalizedString(context, R.string.backup_file_missing),
                                    Toast.LENGTH_SHORT
                                ).show()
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
                            text = stringResource(R.string.backup_safety_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.backup_safety_desc),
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
                        text = stringResource(
                            if (hasBackupPassphrase) R.string.backup_update_passphrase_title else R.string.backup_set_passphrase
                        ),
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.backup_e2e_custom_desc),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newPassphraseInput,
                        onValueChange = { newPassphraseInput = it },
                        label = { Text(stringResource(R.string.backup_passphrase_label)) },
                        singleLine = true,
                        visualTransformation = if (showPassphraseChars) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassphraseChars = !showPassphraseChars }) {
                                Icon(
                                    imageVector = if (showPassphraseChars) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = stringResource(R.string.backup_toggle_visibility_cd)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPassphraseInput,
                        onValueChange = { confirmPassphraseInput = it },
                        label = { Text(stringResource(R.string.backup_confirm_passphrase_label)) },
                        singleLine = true,
                        isError = mismatch,
                        supportingText = if (mismatch) {
                            { Text(stringResource(R.string.backup_passphrase_mismatch), color = colorScheme.error) }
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
                        Toast.makeText(
                            context,
                            LanguageService.getLocalizedString(context, R.string.backup_passphrase_enabled),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    enabled = newPassphraseInput.trim().length >= 4 && newPassphraseInput == confirmPassphraseInput,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ForestGreenPrimary,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.backup_save_passphrase_btn), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPassphraseDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // ================= INSPECTION & RESTORE DIALOG =================
    if (backupToInspect != null && inspectedValidationResult != null && rawJsonToRestore != null) {
        val targetItem = backupToInspect!!
        val validation = inspectedValidationResult!!
        val currentJson = rawJsonToRestore!!
        val createdDateText = when {
            validation.timestamp > 0L -> LanguageService.formatLocalizedDate(validation.timestamp, "dd MMM yyyy, HH:mm")
            targetItem.timestamp > 0L -> LanguageService.formatLocalizedDate(targetItem.timestamp, "dd MMM yyyy, HH:mm")
            else -> validation.formattedDate.ifBlank { targetItem.formattedDateTime }
        }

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
                        text = stringResource(
                            if (restoreIsCloudItem) R.string.backup_restore_cloud_title else R.string.backup_restore_title
                        ),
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
                                text = stringResource(R.string.backup_created_val, createdDateText),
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
                                        text = stringResource(R.string.backup_checksum_verified),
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
                                        text = stringResource(R.string.backup_checksum_legacy),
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
                        text = stringResource(R.string.backup_records_contained),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.backup_count_tx, validation.counts.transactionsCount), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.backup_count_acc, validation.counts.accountsCount), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.backup_count_bgt, validation.counts.budgetsCount), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.backup_count_goal, validation.counts.goalsCount), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.backup_count_hab, validation.counts.habitsCount), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.backup_currency_val, validation.baseCurrency), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    }

                    // Optional Recovery Passphrase Input
                    if (showRestorePassphraseField) {
                        OutlinedTextField(
                            value = restorePassphrase,
                            onValueChange = { restorePassphrase = it },
                            label = { Text(stringResource(R.string.backup_passphrase_if_enc)) },
                            singleLine = true,
                            visualTransformation = if (showRestorePassphraseChars) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showRestorePassphraseChars = !showRestorePassphraseChars }) {
                                    Icon(
                                        imageVector = if (showRestorePassphraseChars) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = stringResource(R.string.backup_toggle_visibility_cd)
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
                            Text(stringResource(R.string.backup_passphrase_prompt), fontSize = 11.5.sp)
                        }
                    }

                    HorizontalDivider(color = financeColors.cardBorder)

                    // Restoration Mode Selector
                    Text(
                        text = stringResource(R.string.backup_restore_mode_label),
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
                                    text = stringResource(R.string.backup_mode_replace),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (restoreReplaceMode) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.backup_mode_clean),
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
                                    text = stringResource(R.string.backup_mode_merge),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (!restoreReplaceMode) colorScheme.onPrimaryContainer else colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.backup_mode_append),
                                    fontSize = 10.sp,
                                    color = if (!restoreReplaceMode) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.backup_pre_restore_note),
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
                        Text(stringResource(R.string.backup_restoring), fontWeight = FontWeight.Bold)
                    } else {
                        Text(stringResource(R.string.backup_restore_title), fontWeight = FontWeight.Bold)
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
                    Text(stringResource(R.string.action_cancel))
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
                Text(stringResource(R.string.backup_delete_title), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = colorScheme.onSurface)
            },
            text = {
                Text(
                    text = stringResource(R.string.backup_delete_body, target.fileName),
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            val ok = viewModel.unifiedBackupManager.deleteBackup(target)
                            if (ok) {
                                Toast.makeText(
                                    context,
                                    LanguageService.getLocalizedString(context, R.string.backup_deleted_toast),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            backupToDelete = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonExpense,
                        contentColor = PureWhite
                    )
                ) {
                    Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { backupToDelete = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = colorScheme.onSurfaceVariant)
                ) {
                    Text(stringResource(R.string.action_cancel))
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

@Composable
private fun localizedBackupFrequencyLabel(freq: BackupFrequency): String = when (freq) {
    BackupFrequency.DAILY -> stringResource(R.string.label_daily)
    BackupFrequency.WEEKLY -> stringResource(R.string.label_weekly)
    BackupFrequency.MONTHLY -> stringResource(R.string.label_monthly)
}

@Composable
private fun localizedBackupDestinationLabel(dest: BackupDestination): String = when (dest) {
    BackupDestination.LOCAL -> stringResource(R.string.backup_device_label)
    BackupDestination.GOOGLE_DRIVE -> stringResource(R.string.backup_cloud_label)
    BackupDestination.BOTH -> stringResource(R.string.backup_dest_both)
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
    val displayDate = if (item.timestamp > 0L) {
        LanguageService.formatLocalizedDate(item.timestamp, "dd MMM yyyy, HH:mm")
    } else {
        item.formattedDateTime
    }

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
                            text = "$displayDate • ${formatFileSize(item.fileSizeBytes)}",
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
                                isBoth -> stringResource(R.string.backup_cloud_and_device)
                                isCloud -> stringResource(R.string.backup_cloud_label)
                                else -> stringResource(R.string.backup_device_label)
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
                                text = stringResource(R.string.backup_latest_badge),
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
                        text = stringResource(R.string.backup_tx_count, item.counts.transactionsCount),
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
                        text = stringResource(R.string.backup_acc_count, item.counts.accountsCount),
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
                        text = stringResource(R.string.backup_bgt_count, item.counts.budgetsCount),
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
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.backup_share_btn), modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.backup_share_btn), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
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
                    Text(stringResource(R.string.backup_restore_btn), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
