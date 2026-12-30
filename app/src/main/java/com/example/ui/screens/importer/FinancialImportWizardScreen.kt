package com.example.ui.screens.importer

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.ImportBatchEntity
import com.example.domain.CurrencyService
import com.example.domain.importer.*
import com.example.ui.FinanceViewModel
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen 8-Stage Intelligent Financial Data Import & Migration Wizard:
 * 1. Upload & Template / History -> 2. Analyse -> 3. Map Fields ->
 * 4. Reconcile Accounts/Categories/Subcategories -> 5. Validate & Deduplicate ->
 * 6. Preview & Inline Edit -> 7. Confirm Summary -> 8. Completion Report
 *
 * Non-negotiable invariant: NO records are written to the live ledger until Stage 7 confirmation.
 */
@Composable
fun FinancialImportWizardDialog(
    viewModel: FinanceViewModel,
    onDismiss: () -> Unit,
    onImportFinishedNavigateToRecords: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    val existingAccounts by viewModel.accounts.collectAsState()
    val existingCustomCategories by viewModel.customCategories.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val importBatches by viewModel.importBatches.collectAsState()
    val savedProfiles by viewModel.importMappingProfiles.collectAsState()

    var currentStage by remember { mutableStateOf(ImportStage.UPLOAD) }
    var isProcessing by remember { mutableStateOf(false) }
    var errorBanner by remember { mutableStateOf<String?>(null) }

    // Pipeline state preserved across Back / Next navigation
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var pastedContentBytes by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }
    var parsedDoc by remember { mutableStateOf<ParsedImportDocument?>(null) }
    var reconciliation by remember { mutableStateOf(ReconciliationState()) }
    var drafts by remember { mutableStateOf<List<ImportTransactionDraft>>(emptyList()) }
    var executionReport by remember { mutableStateOf<ImportExecutionReport?>(null) }

    // Passphrase unlock state for encrypted .gfenc files
    var decryptPassphrase by remember { mutableStateOf("") }

    // Paste CSV / JSON toggle on Stage 1
    var showPasteInput by remember { mutableStateOf(false) }
    var pastedText by remember { mutableStateOf("") }

    // Save mapping profile dialog on Stage 3
    var showSaveProfileDialog by remember { mutableStateOf(false) }
    var newProfileName by remember { mutableStateOf("") }

    // Rollback confirmation dialog
    var batchToRollback by remember { mutableStateOf<ImportBatchEntity?>(null) }
    var pendingCompleteRollbackUuid by remember { mutableStateOf<String?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedUri = uri
            pastedContentBytes = null
            errorBanner = null
            isProcessing = true
            viewModel.analyzeFinancialImportUri(context, uri) { doc, err ->
                isProcessing = false
                if (doc != null) {
                    parsedDoc = doc
                    drafts = doc.drafts
                    currentStage = ImportStage.ANALYSE
                } else {
                    errorBanner = err ?: "Could not inspect file."
                }
            }
        }
    }

    fun recomputeTabularDoc(
        doc: ParsedImportDocument,
        newSheetId: String = doc.selectedSheetId,
        newMappings: List<ColumnMappingEntry>? = doc.columnMappings,
        newDateOrder: DateOrderPreference = doc.detectedDateOrder
    ) {
        isProcessing = true
        coroutineScope.launch {
            try {
                val updated = withContext(Dispatchers.Default) {
                    FinancialImportParsers.buildTabularDocument(
                        metadata = doc.metadata,
                        sheets = doc.sheets,
                        selectedSheetId = newSheetId,
                        defaultCurrency = baseCurrency,
                        overrideMappings = if (newSheetId == doc.selectedSheetId) newMappings else null,
                        overrideDateOrder = newDateOrder
                    )
                }
                parsedDoc = updated
                drafts = updated.drafts
            } finally {
                isProcessing = false
            }
        }
    }

    fun advanceFromStage() {
        val doc = parsedDoc
        errorBanner = null
        when (currentStage) {
            ImportStage.ANALYSE -> {
                if (doc == null) return
                if (doc.requiresPassphrase) {
                    errorBanner = "Please unlock this encrypted file with your recovery passphrase first."
                    return
                }
                if (doc.isStructuredNative) {
                    // Structured native formats (.mmbak / GFinance .json) go straight to Stage 4 Reconcile
                    isProcessing = true
                    viewModel.buildImportReconciliation(doc) { rec ->
                        reconciliation = rec
                        isProcessing = false
                        currentStage = ImportStage.RECONCILE
                    }
                } else {
                    currentStage = ImportStage.MAP_FIELDS
                }
            }
            ImportStage.MAP_FIELDS -> {
                if (doc == null) return
                isProcessing = true
                viewModel.buildImportReconciliation(doc) { rec ->
                    reconciliation = rec
                    isProcessing = false
                    currentStage = ImportStage.RECONCILE
                }
            }
            ImportStage.RECONCILE -> {
                if (doc == null) return
                isProcessing = true
                viewModel.validateImportDrafts(drafts, reconciliation) { validated ->
                    drafts = validated
                    isProcessing = false
                    currentStage = ImportStage.VALIDATE
                }
            }
            ImportStage.VALIDATE -> {
                currentStage = ImportStage.PREVIEW
            }
            ImportStage.PREVIEW -> {
                currentStage = ImportStage.CONFIRM
            }
            ImportStage.CONFIRM -> {
                if (doc == null) return
                isProcessing = true
                viewModel.commitIntelligentImport(
                    metadata = doc.metadata,
                    drafts = drafts,
                    reconciliation = reconciliation,
                    onComplete = { report ->
                        executionReport = report
                        isProcessing = false
                        currentStage = ImportStage.COMPLETE
                    },
                    onError = { err ->
                        errorBanner = err
                        isProcessing = false
                    }
                )
            }
            else -> {}
        }
    }

    fun goBackStage() {
        errorBanner = null
        val doc = parsedDoc
        currentStage = when (currentStage) {
            ImportStage.ANALYSE -> ImportStage.UPLOAD
            ImportStage.MAP_FIELDS -> ImportStage.ANALYSE
            ImportStage.RECONCILE -> if (doc?.isStructuredNative == true) ImportStage.ANALYSE else ImportStage.MAP_FIELDS
            ImportStage.VALIDATE -> ImportStage.RECONCILE
            ImportStage.PREVIEW -> ImportStage.VALIDATE
            ImportStage.CONFIRM -> ImportStage.PREVIEW
            else -> ImportStage.UPLOAD
        }
    }

    Dialog(
        onDismissRequest = {
            if (!isProcessing) {
                if (currentStage == ImportStage.UPLOAD || currentStage == ImportStage.COMPLETE) {
                    onDismiss()
                } else {
                    goBackStage()
                }
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = !isProcessing)
    ) {
        BackHandler(enabled = !isProcessing && currentStage != ImportStage.UPLOAD && currentStage != ImportStage.COMPLETE) {
            goBackStage()
        }
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .testTag("intelligent_import_wizard"),
            color = colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // TOP HEADER BAR
                Surface(
                    color = financeColors.heroCardContainer,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                IconButton(
                                    onClick = {
                                        if (currentStage == ImportStage.UPLOAD || currentStage == ImportStage.COMPLETE) {
                                            onDismiss()
                                        } else {
                                            goBackStage()
                                        }
                                    },
                                    enabled = !isProcessing
                                ) {
                                    Icon(
                                        imageVector = if (currentStage == ImportStage.UPLOAD || currentStage == ImportStage.COMPLETE) {
                                            Icons.Default.Close
                                        } else {
                                            Icons.AutoMirrored.Filled.ArrowBack
                                        },
                                        contentDescription = "Back",
                                        tint = PureWhite
                                    )
                                }
                                Column {
                                    Text(
                                        text = currentStage.title,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = PureWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Step ${currentStage.stepIndex + 1} of ${ImportStage.values().size} • Intelligent Import",
                                        fontSize = 11.sp,
                                        color = SlateGrey300
                                    )
                                }
                            }
                            if (currentStage != ImportStage.UPLOAD && currentStage != ImportStage.COMPLETE) {
                                TextButton(
                                    onClick = onDismiss,
                                    enabled = !isProcessing
                                ) {
                                    Text("Close", color = SlateGrey200, fontSize = 12.sp)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // 8-Step Progress Stepper
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ImportStage.values().forEach { stage ->
                                val isCurrent = stage == currentStage
                                val isPast = stage.stepIndex < currentStage.stepIndex
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = when {
                                        isCurrent -> ForestGreenPrimary
                                        isPast -> MintAccent.copy(alpha = 0.25f)
                                        else -> DarkNavyCard
                                    }
                                ) {
                                    Text(
                                        text = "${stage.stepIndex + 1}. ${stage.shortLabel}",
                                        fontSize = 10.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            isCurrent -> PureWhite
                                            isPast -> MintAccent
                                            else -> SlateGrey400
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Error Banner
                errorBanner?.let { err ->
                    Surface(
                        color = colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                            Text(text = err, color = colorScheme.onErrorContainer, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }

                // MAIN STAGE BODY
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    if (isProcessing) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = colorScheme.primary)
                            Text(
                                text = if (currentStage == ImportStage.CONFIRM) "Importing & verifying balances..." else "Analyzing financial data...",
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                        }
                    } else {
                        when (currentStage) {
                            ImportStage.UPLOAD -> UploadStageContent(
                                importBatches = importBatches,
                                showPasteInput = showPasteInput,
                                pastedText = pastedText,
                                onTogglePaste = { showPasteInput = !showPasteInput },
                                onPastedTextChange = { pastedText = it },
                                onPickFile = {
                                    try {
                                        filePickerLauncher.launch(arrayOf("*/*"))
                                    } catch (_: ActivityNotFoundException) {
                                        errorBanner = "No file picker app is installed on this device. You can paste CSV or JSON data below instead."
                                        Toast.makeText(context, "No file picker available on this device.", Toast.LENGTH_LONG).show()
                                    }
                                },
                                onParsePasted = {
                                    val bytes = pastedText.toByteArray(Charsets.UTF_8)
                                    val fname = if (pastedText.trimStart().startsWith("{") || pastedText.trimStart().startsWith("[")) {
                                        "Pasted_Data.json"
                                    } else {
                                        "Pasted_Spreadsheet.csv"
                                    }
                                    pastedContentBytes = fname to bytes
                                    selectedUri = null
                                    isProcessing = true
                                    viewModel.analyzeFinancialImportBytes(context, fname, bytes) { doc, err ->
                                        isProcessing = false
                                        if (doc != null) {
                                            parsedDoc = doc
                                            drafts = doc.drafts
                                            currentStage = ImportStage.ANALYSE
                                        } else {
                                            errorBanner = err ?: "Could not parse pasted text."
                                        }
                                    }
                                },
                                onDownloadTemplate = {
                                    val ok = viewModel.shareOfficialExcelTemplate(context)
                                    if (ok) {
                                        Toast.makeText(context, "GFinance Excel Template (.xlsx) ready to save or share", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onRequestRollback = { batchToRollback = it }
                            )

                            ImportStage.ANALYSE -> parsedDoc?.let { doc ->
                                AnalyseStageContent(
                                    document = doc,
                                    decryptPassphrase = decryptPassphrase,
                                    onDecryptPassphraseChange = { decryptPassphrase = it },
                                    onUnlockEncrypted = {
                                        isProcessing = true
                                        errorBanner = null
                                        val uri = selectedUri
                                        val pasted = pastedContentBytes
                                        if (uri != null) {
                                            viewModel.analyzeFinancialImportUri(context, uri, decryptPassphrase) { unlocked, err ->
                                                isProcessing = false
                                                if (unlocked != null) {
                                                    parsedDoc = unlocked
                                                    drafts = unlocked.drafts
                                                } else {
                                                    errorBanner = err
                                                }
                                            }
                                        } else if (pasted != null) {
                                            viewModel.analyzeFinancialImportBytes(context, pasted.first, pasted.second, decryptPassphrase) { unlocked, err ->
                                                isProcessing = false
                                                if (unlocked != null) {
                                                    parsedDoc = unlocked
                                                    drafts = unlocked.drafts
                                                } else {
                                                    errorBanner = err
                                                }
                                            }
                                        } else {
                                            isProcessing = false
                                        }
                                    },
                                    onSelectSheet = { sheetId -> recomputeTabularDoc(doc, newSheetId = sheetId) },
                                    onSelectDateOrder = { order -> recomputeTabularDoc(doc, newDateOrder = order) }
                                )
                            }

                            ImportStage.MAP_FIELDS -> parsedDoc?.let { doc ->
                                MapFieldsStageContent(
                                    document = doc,
                                    savedProfiles = savedProfiles,
                                    onUpdateColumnField = { colIndex, newField ->
                                        val updatedMappings = doc.columnMappings.map { entry ->
                                            if (entry.columnIndex == colIndex) {
                                                entry.copy(mappedField = newField, confidence = MappingConfidence.HIGH, reason = "Confirmed by user")
                                            } else if (newField != CanonicalField.IGNORE && entry.mappedField == newField) {
                                                entry.copy(mappedField = CanonicalField.IGNORE, reason = "Reassigned to another column")
                                            } else entry
                                        }
                                        recomputeTabularDoc(doc, newMappings = updatedMappings)
                                    },
                                    onApplyProfile = { profile ->
                                        val updatedMappings = doc.columnMappings.map { entry ->
                                            val mapped = profile.fieldByColumnIndex[entry.columnIndex] ?: CanonicalField.IGNORE
                                            entry.copy(mappedField = mapped, confidence = MappingConfidence.HIGH, reason = "Profile: ${profile.name}")
                                        }
                                        recomputeTabularDoc(doc, newMappings = updatedMappings, newDateOrder = profile.dateOrder)
                                        Toast.makeText(context, "Applied profile '${profile.name}'", Toast.LENGTH_SHORT).show()
                                    },
                                    onOpenSaveProfile = {
                                        newProfileName = doc.metadata.fileName.substringBeforeLast(".")
                                        showSaveProfileDialog = true
                                    }
                                )
                            }

                            ImportStage.RECONCILE -> ImportReconcileStageContent(
                                reconciliation = reconciliation,
                                existingAccounts = existingAccounts,
                                existingCustomCategories = existingCustomCategories,
                                onUpdateReconciliation = { reconciliation = it }
                            )

                            ImportStage.VALIDATE -> ImportValidateStageContent(
                                drafts = drafts,
                                onUpdateDrafts = { drafts = it }
                            )

                            ImportStage.PREVIEW -> ImportPreviewStageContent(
                                drafts = drafts,
                                reconciliation = reconciliation,
                                existingAccounts = existingAccounts,
                                existingCustomCategories = existingCustomCategories,
                                onUpdateDrafts = { updated ->
                                    drafts = updated
                                    viewModel.validateImportDrafts(updated, reconciliation) { validated ->
                                        drafts = validated
                                    }
                                }
                            )

                            ImportStage.CONFIRM -> {
                                val preview = remember(drafts, reconciliation, existingAccounts) {
                                    ImportReconciliationEngine.computeCommitPreview(drafts, reconciliation, existingAccounts)
                                }
                                ConfirmStageContent(
                                    fileName = parsedDoc?.metadata?.fileName.orEmpty(),
                                    preview = preview
                                )
                            }

                            ImportStage.COMPLETE -> executionReport?.let { rep ->
                                CompleteStageContent(
                                    report = rep,
                                    onRollback = {
                                        pendingCompleteRollbackUuid = rep.batchUuid
                                    },
                                    onDone = {
                                        onDismiss()
                                        onImportFinishedNavigateToRecords?.invoke()
                                    }
                                )
                            }
                        }
                    }
                }

                // BOTTOM NAVIGATION BAR (Stages 2..7)
                if (currentStage != ImportStage.UPLOAD && currentStage != ImportStage.COMPLETE) {
                    val includedCount = drafts.count { it.isIncluded && !it.hasBlockingError }
                    Surface(
                        color = colorScheme.surface,
                        tonalElevation = 3.dp,
                        border = BorderStroke(1.dp, financeColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { goBackStage() },
                                enabled = !isProcessing,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Back", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            val nextEnabled = !isProcessing && when (currentStage) {
                                ImportStage.ANALYSE -> parsedDoc != null && !parsedDoc!!.requiresPassphrase && drafts.isNotEmpty()
                                ImportStage.CONFIRM -> includedCount > 0
                                else -> parsedDoc != null
                            }

                            val nextLabel = when (currentStage) {
                                ImportStage.ANALYSE -> if (parsedDoc?.isStructuredNative == true) "Reconcile" else "Map Fields"
                                ImportStage.MAP_FIELDS -> "Reconcile"
                                ImportStage.RECONCILE -> "Validate"
                                ImportStage.VALIDATE -> "Preview ($includedCount)"
                                ImportStage.PREVIEW -> "Review Summary"
                                ImportStage.CONFIRM -> "Import ($includedCount)"
                                else -> "Next"
                            }

                            Button(
                                onClick = { advanceFromStage() },
                                enabled = nextEnabled,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ForestGreenPrimary,
                                    contentColor = PureWhite
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("import_wizard_next_button")
                            ) {
                                Text(
                                    text = nextLabel,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (currentStage != ImportStage.CONFIRM) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Save Mapping Profile Dialog
    if (showSaveProfileDialog) {
        val doc = parsedDoc
        AlertDialog(
            onDismissRequest = { showSaveProfileDialog = false },
            title = { Text("Save Import Mapping Profile", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newProfileName,
                    onValueChange = { newProfileName = it },
                    label = { Text("Profile Name (e.g. Money Manager Excel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (doc != null && newProfileName.isNotBlank()) {
                            val sheet = doc.sheets.firstOrNull { it.id == doc.selectedSheetId }
                            viewModel.saveImportMappingProfile(
                                ImportMappingProfile(
                                    name = newProfileName.trim(),
                                    format = doc.metadata.detectedFormat,
                                    headerSignature = sheet?.headers.orEmpty(),
                                    fieldByColumnIndex = doc.columnMappings.associate { it.columnIndex to it.mappedField },
                                    dateOrder = doc.detectedDateOrder,
                                    defaultCurrency = baseCurrency
                                )
                            )
                            showSaveProfileDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite)
                ) {
                    Text("Save Profile")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveProfileDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Rollback Stage 8 Completed Batch Confirmation
    pendingCompleteRollbackUuid?.let { batchUuid ->
        AlertDialog(
            onDismissRequest = { pendingCompleteRollbackUuid = null },
            title = { Text("Rollback Completed Import?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This will permanently remove every record imported in this batch and restore your prior account balances. Continue?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingCompleteRollbackUuid = null
                        viewModel.rollbackImportBatch(batchUuid) {
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonExpense, contentColor = PureWhite)
                ) {
                    Text("Confirm Rollback", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCompleteRollbackUuid = null }) { Text("Cancel") }
            }
        )
    }

    // Rollback Import Batch Confirmation
    batchToRollback?.let { batch ->
        AlertDialog(
            onDismissRequest = { batchToRollback = null },
            title = { Text("Rollback Import Batch?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This will permanently remove all ${batch.importedCount} transactions imported from '${batch.fileName}' and reverse their exact account balance effects."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.rollbackImportBatch(batch.batchUuid)
                        batchToRollback = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonExpense, contentColor = PureWhite)
                ) {
                    Text("Rollback Batch", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { batchToRollback = null }) { Text("Cancel") }
            }
        )
    }
}

// =============================================================================
// STAGE 1: UPLOAD, TEMPLATE & IMPORT HISTORY
// =============================================================================

@Composable
private fun UploadStageContent(
    importBatches: List<ImportBatchEntity>,
    showPasteInput: Boolean,
    pastedText: String,
    onTogglePaste: () -> Unit,
    onPastedTextChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onParsePasted: () -> Unit,
    onDownloadTemplate: () -> Unit,
    onRequestRollback: (ImportBatchEntity) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.2.dp, colorScheme.primary.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primaryContainer,
                        modifier = Modifier.size(54.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(28.dp))
                        }
                    }

                    Text(
                        text = "Import Financial Records Safely",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "Supports Money Manager (.mmbak), Excel (.xlsx / .xls), CSV, and GFinance JSON backups. Nothing is saved until you reconcile accounts, categories, and confirm.",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(".mmbak", ".xlsx", ".xls", ".csv", ".json").forEach { ext ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colorScheme.surfaceVariant,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 5.dp)) {
                                    Text(ext, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onPickFile,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pick_import_file_button")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Select File (.mmbak / Excel / JSON)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDownloadTemplate,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_excel_template_button")
                        ) {
                            Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Template", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = onTogglePaste,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (showPasteInput) "Hide Paste" else "Paste Data",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (showPasteInput) {
                        OutlinedTextField(
                            value = pastedText,
                            onValueChange = onPastedTextChange,
                            label = { Text("Paste CSV or JSON rows") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            textStyle = LocalTextStyle.current.copy(fontSize = 11.5.sp)
                        )
                        Button(
                            onClick = onParsePasted,
                            enabled = pastedText.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = NavyPrimary, contentColor = PureWhite),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Analyse Pasted Data", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Import History Section
        item {
            Text(
                text = "RECENT IMPORT HISTORY (${importBatches.size})",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (importBatches.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No previous import batches yet. Completed imports will appear here with full counts and safe rollback support.",
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(importBatches, key = { it.batchUuid }) { batch ->
                val isRolledBack = batch.status == "ROLLED_BACK"
                Card(
                    colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = batch.fileName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${batch.fileFormat} • ${dateFmt.format(Date(batch.importedAtMillis))}",
                                fontSize = 11.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${batch.importedCount} imported (${batch.expensesCount} exp, ${batch.incomeCount} inc, ${batch.transfersCount} trf) • ${batch.skippedCount} skipped",
                                fontSize = 11.sp,
                                color = if (isRolledBack) colorScheme.onSurfaceVariant else financeColors.positive
                            )
                        }
                        if (isRolledBack) {
                            Surface(shape = RoundedCornerShape(6.dp), color = colorScheme.surfaceVariant) {
                                Text(
                                    text = "ROLLED BACK",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            TextButton(
                                onClick = { onRequestRollback(batch) },
                                colors = ButtonDefaults.textButtonColors(contentColor = financeColors.expense)
                            ) {
                                Text("Rollback", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// STAGE 2: ANALYSE DETECTED FILE & SHEETS
// =============================================================================

@Composable
private fun AnalyseStageContent(
    document: ParsedImportDocument,
    decryptPassphrase: String,
    onDecryptPassphraseChange: (String) -> Unit,
    onUnlockEncrypted: () -> Unit,
    onSelectSheet: (String) -> Unit,
    onSelectDateOrder: (DateOrderPreference) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current
    val selectedSheet = document.sheets.firstOrNull { it.id == document.selectedSheetId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // File Metadata Summary Card
        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(1.dp, financeColors.cardBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = document.metadata.fileName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(shape = RoundedCornerShape(6.dp), color = colorScheme.primaryContainer) {
                        Text(
                            text = document.metadata.detectedFormat.displayName,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = "Size: ${document.metadata.fileSizeBytes / 1024} KB • ${document.drafts.size} logical records detected",
                    fontSize = 12.sp,
                    color = colorScheme.onSurfaceVariant
                )

                // Repeated file fingerprint warning
                document.metadata.previouslyImportedBatch?.let { prev ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = financeColors.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = financeColors.warning, modifier = Modifier.size(18.dp))
                            Text(
                                text = "This exact file was previously imported (${prev.importedCount} entries). Duplicate detection will protect your ledger.",
                                fontSize = 11.5.sp,
                                color = financeColors.warning
                            )
                        }
                    }
                }
            }
        }

        // Encrypted passphrase prompt (if .gfenc)
        if (document.requiresPassphrase) {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, colorScheme.primary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Encrypted Backup Detected", fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    OutlinedTextField(
                        value = decryptPassphrase,
                        onValueChange = onDecryptPassphraseChange,
                        label = { Text("Recovery Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = onUnlockEncrypted,
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Unlock & Analyse", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Multi-Sheet Picker (for multi-sheet Excel files)
        if (document.sheets.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Select Worksheet to Import", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    document.sheets.forEach { sheet ->
                        FilterChip(
                            selected = sheet.id == document.selectedSheetId,
                            onClick = { onSelectSheet(sheet.id) },
                            label = { Text("${sheet.name} (${sheet.totalRowCount})", fontSize = 11.5.sp) }
                        )
                    }
                }
            }
        }

        // Structured summary metrics (for .mmbak / .json)
        if (selectedSheet != null && selectedSheet.summaryStats.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Detected Dataset Breakdown", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface)
                    selectedSheet.summaryStats.entries.chunked(3).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { (k, v) ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.surfaceVariant,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(v.toString(), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = colorScheme.primary)
                                        Text(k, fontSize = 10.5.sp, color = colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Date Order Confirmation (when tabular dates could be DMY or MDY)
        if (!document.isStructuredNative) {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, if (document.dateAmbiguityDetected) financeColors.warning else financeColors.cardBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (document.dateAmbiguityDetected) "Confirm Date Order (Ambiguous Dates Detected)" else "Date Parsing Order",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DateOrderPreference.values().forEach { pref ->
                            FilterChip(
                                selected = document.detectedDateOrder == pref,
                                onClick = { onSelectDateOrder(pref) },
                                label = { Text("${pref.label} (${pref.example})", fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        }

        // Parser Warnings
        document.parserWarnings.forEach { warn ->
            Surface(shape = RoundedCornerShape(8.dp), color = colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(warn, fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
                }
            }
        }

        // Sample Data Preview Table
        if (selectedSheet != null && selectedSheet.sampleRows.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sample Rows Preview", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = colorScheme.onSurface)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            selectedSheet.headers.take(8).forEach { h ->
                                Text(
                                    text = h,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(105.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = financeColors.cardBorder)
                        selectedSheet.sampleRows.take(5).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                selectedSheet.headers.indices.take(8).forEach { idx ->
                                    Text(
                                        text = row.getOrNull(idx).orEmpty().replace("\n", " "),
                                        fontSize = 11.sp,
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(105.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// STAGE 3: MAP FIELDS + SAVED MAPPING PROFILES
// =============================================================================

@Composable
private fun MapFieldsStageContent(
    document: ParsedImportDocument,
    savedProfiles: List<ImportMappingProfile>,
    onUpdateColumnField: (Int, CanonicalField) -> Unit,
    onApplyProfile: (ImportMappingProfile) -> Unit,
    onOpenSaveProfile: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Confirm Auto-Detected Columns",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = colorScheme.onSurface
                )
                TextButton(onClick = onOpenSaveProfile) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save Profile", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (savedProfiles.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    savedProfiles.forEach { profile ->
                        AssistChip(
                            onClick = { onApplyProfile(profile) },
                            label = { Text("Load: ${profile.name}", fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        )
                    }
                }
            }
        }

        items(document.columnMappings, key = { it.columnIndex }) { entry ->
            var showDropdown by remember { mutableStateOf(false) }
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Col ${entry.columnIndex + 1}: ${entry.headerName}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = colorScheme.onSurface
                            )
                            if (entry.sampleValues.isNotEmpty()) {
                                Text(
                                    text = "Samples: ${entry.sampleValues.joinToString(" | ").take(70)}",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (entry.reason.isNotBlank()) {
                                Text(
                                    text = entry.reason,
                                    fontSize = 10.5.sp,
                                    color = colorScheme.primary
                                )
                            }
                        }
                        Box {
                            OutlinedButton(
                                onClick = { showDropdown = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(entry.mappedField.displayName, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            DropdownMenu(expanded = showDropdown, onDismissRequest = { showDropdown = false }) {
                                CanonicalField.values().forEach { field ->
                                    DropdownMenuItem(
                                        text = { Text(field.displayName, fontSize = 12.5.sp) },
                                        onClick = {
                                            onUpdateColumnField(entry.columnIndex, field)
                                            showDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// STAGE 7: FINAL PRE-COMMIT CONFIRMATION SUMMARY
// =============================================================================

@Composable
private fun ConfirmStageContent(
    fileName: String,
    preview: ImportCommitPreview
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = colorScheme.onPrimaryContainer)
                Column {
                    Text(
                        text = "Ready for Atomic Import",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Source: $fileName — All changes run in a single database transaction. Existing records will never be overwritten.",
                        fontSize = 11.5.sp,
                        color = colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(1.dp, financeColors.cardBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Records to Import", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = colorScheme.onSurface)
                SummaryLine("Total Entries to Commit", "${preview.totalIncluded} / ${preview.totalRead}")
                SummaryLine("Expenses", "${preview.expenseCount}")
                SummaryLine("Income", "${preview.incomeCount}")
                SummaryLine("Transfers", "${preview.transferCount}")
                SummaryLine("Skipped (including ${preview.duplicatesSkippedCount} duplicates)", "${preview.skippedCount}")
                HorizontalDivider(color = financeColors.cardBorder)
                SummaryLine("Existing Accounts Linked", "${preview.accountsToLink}")
                SummaryLine("New Accounts to Create", "${preview.accountsToCreate.size}")
                SummaryLine("New Categories to Create", "${preview.categoriesToCreate.size}")
                SummaryLine("New Sub-categories to Create", "${preview.subcategoriesToCreate.size}")
            }
        }

        if (preview.netBalanceImpactByAccount.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Projected Net Balance Impact by Account", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = colorScheme.onSurface)
                    preview.netBalanceImpactByAccount.forEach { (accName, pair) ->
                        val (delta, curr) = pair
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(accName, fontSize = 12.sp, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(
                                text = (if (delta >= 0) "+" else "") + CurrencyService.format(delta, curr),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (delta >= 0) financeColors.positive else financeColors.expense
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    val colorScheme = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.5.sp, color = colorScheme.onSurfaceVariant)
        Text(value, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
    }
}

// =============================================================================
// STAGE 8: VERIFICATION & COMPLETION REPORT
// =============================================================================

@Composable
private fun CompleteStageContent(
    report: ImportExecutionReport,
    onRollback: () -> Unit,
    onDone: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val financeColors = LocalFinanceColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
            shape = CircleShape,
            color = financeColors.positiveContainer,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = financeColors.positive, modifier = Modifier.size(38.dp))
            }
        }
        Text(
            text = "Import Completed Successfully!",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 19.sp,
            color = colorScheme.onSurface
        )
        Text(
            text = "Batch ID: ${report.batchUuid} • ${report.fileName}",
            fontSize = 11.5.sp,
            color = colorScheme.onSurfaceVariant
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
            border = BorderStroke(1.dp, financeColors.cardBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryLine("Total Records Imported", "${report.importedCount}")
                SummaryLine("Expenses / Income / Transfers", "${report.expensesCount} / ${report.incomeCount} / ${report.transfersCount}")
                SummaryLine("Skipped / Duplicates Excluded", "${report.skippedCount} (${report.duplicatesSkippedCount} duplicates)")
                HorizontalDivider(color = financeColors.cardBorder)
                SummaryLine("Accounts Linked / Created", "${report.accountsLinked} linked • ${report.accountsCreated} created")
                SummaryLine("Categories Linked / Created", "${report.categoriesLinked} linked • ${report.categoriesCreated} created")
                SummaryLine("Sub-categories Added", "${report.subcategoriesCreated}")
            }
        }

        Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("import_complete_done_button")
        ) {
            Text("Done & View Records", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }

        OutlinedButton(
            onClick = onRollback,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = financeColors.expense),
            border = BorderStroke(1.dp, financeColors.expense.copy(alpha = 0.6f)),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Rollback This Import Batch", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
        }
    }
}
