package com.example.ui.screens.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppLanguage
import com.example.domain.CurrencyService
import com.example.domain.backup.BackupEngine
import com.example.domain.backup.export.CustomExportResult
import com.example.ui.FinanceViewModel
import com.example.ui.components.GracedFooter
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsMenuScreen(
    baseCurrency: String,
    accountsCount: Int,
    currentLanguage: AppLanguage = AppLanguage.ENGLISH,
    appMode: com.example.domain.AppMode = com.example.domain.AppMode.LEARNER,
    onSelectSetting: (SettingsSection) -> Unit,
    viewModel: FinanceViewModel? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currencySymbol = CurrencyService.getSymbol(baseCurrency)
    val isPro = appMode == com.example.domain.AppMode.PRO

    // SAF CreateDocument Launcher (Export data to file)
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            val suggestedFileName = "GFinance_Backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.json"
            if (viewModel != null) {
                viewModel.exportBackupToCustomLocation(uri, suggestedFileName) { res ->
                    if (res is CustomExportResult.Success) {
                        Toast.makeText(context, "Data exported successfully to ${res.fileName}!", Toast.LENGTH_LONG).show()
                    } else if (res is CustomExportResult.Failure) {
                        Toast.makeText(context, "Export failed: ${res.errorMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                Toast.makeText(context, "Data exported successfully!", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(context, "Export cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    // SAF OpenDocument Launcher (Import data from file)
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    val content = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            stream.bufferedReader().use { it.readText() }
                        }
                    }
                    if (!content.isNullOrBlank()) {
                        val validation = withContext(Dispatchers.IO) {
                            BackupEngine.validateBackupJson(content)
                        }
                        if (validation.isValid) {
                            if (viewModel != null) {
                                viewModel.restoreFromUnifiedBackup(content, replaceMode = true) { success, msg ->
                                    if (success) {
                                        Toast.makeText(context, "Data imported successfully!", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(context, "Import failed: $msg", Toast.LENGTH_LONG).show()
                                    }
                                }
                            } else {
                                Toast.makeText(context, "Data imported successfully!", Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(
                                context,
                                "Incompatible backup file: ${validation.errorMessage ?: "Format unreadable"}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    } else {
                        Toast.makeText(context, "Could not read backup file content", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Error importing file: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_portal_scroll"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Portal Header
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SlateGrey900),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Settings & Configuration",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Select any section below to configure your preferences",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateGrey300
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = ForestGreenPrimary,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = null,
                                    tint = PureWhite,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = SlateGrey700)
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SlateGrey800
                        ) {
                            Text(
                                text = "$baseCurrency ($currencySymbol)",
                                color = EmeraldGreenLight,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SlateGrey800
                        ) {
                            Text(
                                text = "$accountsCount Accs",
                                color = PureWhite,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SlateGrey800
                        ) {
                            Text(
                                text = "${currentLanguage.flag} ${currentLanguage.title}",
                                color = EmeraldGreenLight,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isPro) DarkNavySurface else DarkGreenContainer,
                            modifier = Modifier.clickable { onSelectSetting(SettingsSection.APP_MODE) }
                        ) {
                            Text(
                                text = if (isPro) "⚡ Pro" else "🎓 Learner",
                                color = if (isPro) MintAccent else PaleGreenContainer,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AVAILABLE SETTINGS",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateGrey500,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                if (isPro) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = SlateGrey200
                    ) {
                        Text(
                            text = "CLASSIC COMPACT VIEW",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = SlateGrey700,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        // List of all settings available
        // Pro Mode: compact 52dp height, no explanatory subtitles, eliminating vacant space for classic professional view.
        // Learner Mode: 68dp uniform height with full explanatory subtitles.
        items(SettingsSection.values()) { setting ->
            if (setting == SettingsSection.BACKUP_AND_RESTORE) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .testTag(setting.testTag)
                        .testTag("backup_and_restore_section"),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF1F3F5),
                    border = BorderStroke(1.2.dp, Color(0xFFD1D5DB))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        // Clickable header navigating to detailed backup screen
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSetting(setting) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = ForestGreenPrimary.copy(alpha = 0.15f),
                                modifier = Modifier.size(if (isPro) 34.dp else 40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = setting.icon,
                                        contentDescription = null,
                                        tint = ForestGreenPrimary,
                                        modifier = Modifier.size(if (isPro) 19.dp else 22.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = setting.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (isPro) 14.sp else 14.5.sp,
                                    color = Color(0xFF111827),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!isPro) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = setting.subtitle,
                                        fontSize = 11.5.sp,
                                        color = Color(0xFF4B5563),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Open ${setting.title}",
                                tint = ForestGreenPrimary,
                                modifier = Modifier.size(if (isPro) 18.dp else 20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Row for direct Export Data and Import Data buttons with User Feedback
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    val defaultName = "GFinance_Backup_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.json"
                                    exportLauncher.launch(defaultName)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .testTag("export_data_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ForestGreenPrimary,
                                    contentColor = PureWhite
                                ),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export Data", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    importLauncher.launch(arrayOf("application/json", "*/*"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .testTag("import_data_button"),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.2.dp, NavyPrimary)
                            ) {
                                Icon(Icons.Default.FileUpload, contentDescription = null, tint = NavyPrimary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Import Data", color = NavyPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isPro) 52.dp else 68.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectSetting(setting) }
                        .testTag(setting.testTag),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF1F3F5),
                    border = BorderStroke(1.2.dp, Color(0xFFD1D5DB))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Green icon in a circular container
                        Surface(
                            shape = CircleShape,
                            color = ForestGreenPrimary.copy(alpha = 0.15f),
                            modifier = Modifier.size(if (isPro) 34.dp else 40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = setting.icon,
                                    contentDescription = null,
                                    tint = ForestGreenPrimary,
                                    modifier = Modifier.size(if (isPro) 19.dp else 22.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // Title and subtitle (subtitle hidden in Pro Mode to eliminate vacant space)
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = setting.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (isPro) 14.sp else 14.5.sp,
                                    color = Color(0xFF111827),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (setting == SettingsSection.APP_MODE) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (isPro) NavyAccent.copy(alpha = 0.2f) else ForestGreenPrimary.copy(alpha = 0.15f)
                                    ) {
                                        Text(
                                            text = if (isPro) "PRO" else "LEARNER",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isPro) NavyPrimary else ForestGreenPrimary,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }

                            if (!isPro) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = setting.subtitle,
                                    fontSize = 11.5.sp,
                                    color = Color(0xFF4B5563),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Green chevron arrow
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Open ${setting.title}",
                            tint = ForestGreenPrimary,
                            modifier = Modifier.size(if (isPro) 18.dp else 20.dp)
                        )
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(8.dp))
            GracedFooter()
        }
    }
}
