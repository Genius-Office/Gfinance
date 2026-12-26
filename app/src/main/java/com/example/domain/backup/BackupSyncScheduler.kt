package com.example.domain.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.repository.FinanceRepository
import com.example.domain.BackupFrequency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Schedules periodic and debounced automatic background backups via Android [JobScheduler].
 */
object BackupSyncScheduler {

    private const val TAG = "BackupSyncScheduler"
    const val PERIODIC_BACKUP_JOB_ID = 7401
    const val DEBOUNCED_SYNC_JOB_ID = 7402
    private const val MIN_PERIODIC_INTERVAL_MS = 15L * 60L * 1000L

    /**
     * Schedules a recurring background backup job matching [frequency].
     */
    fun schedulePeriodicBackup(
        context: Context,
        frequency: BackupFrequency,
        wifiOnly: Boolean = false
    ) {
        try {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val component = ComponentName(context, BackupSyncJobService::class.java)
            val intervalMillis = frequency.intervalMillis.coerceAtLeast(MIN_PERIODIC_INTERVAL_MS)
            val networkType = if (wifiOnly) {
                JobInfo.NETWORK_TYPE_UNMETERED
            } else {
                JobInfo.NETWORK_TYPE_ANY
            }

            val builder = JobInfo.Builder(PERIODIC_BACKUP_JOB_ID, component)
                .setPeriodic(intervalMillis)
                .setRequiredNetworkType(networkType)
                .setPersisted(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setRequiresBatteryNotLow(true)
            }
            val jobInfo = builder.build()

            val result = scheduler.schedule(jobInfo)
            if (result != JobScheduler.RESULT_SUCCESS) {
                Log.w(TAG, "Failed to schedule periodic backup job (result=$result)")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to schedule periodic backup: ${e.localizedMessage}")
        }
    }

    /**
     * Schedules a debounced one-shot sync job after local data mutations so rapid edits
     * coalesce into a single background backup.
     */
    fun scheduleDebouncedSync(
        context: Context,
        delayMillis: Long = 5L * 60L * 1000L
    ) {
        try {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val component = ComponentName(context, BackupSyncJobService::class.java)

            // Replace any pending debounced job to reset the debounce window
            scheduler.cancel(DEBOUNCED_SYNC_JOB_ID)

            val jobInfo = JobInfo.Builder(DEBOUNCED_SYNC_JOB_ID, component)
                .setMinimumLatency(delayMillis.coerceAtLeast(30_000L))
                .setOverrideDeadline((delayMillis * 3L).coerceAtLeast(15L * 60L * 1000L))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(5L * 60L * 1000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .build()

            val result = scheduler.schedule(jobInfo)
            if (result != JobScheduler.RESULT_SUCCESS) {
                Log.w(TAG, "Failed to schedule debounced backup job (result=$result)")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to schedule debounced backup: ${e.localizedMessage}")
        }
    }

    /**
     * Cancels all scheduled periodic and debounced backup jobs.
     */
    fun cancelScheduledBackups(context: Context) {
        try {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            scheduler.cancel(PERIODIC_BACKUP_JOB_ID)
            scheduler.cancel(DEBOUNCED_SYNC_JOB_ID)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to cancel scheduled backups: ${e.localizedMessage}")
        }
    }
}

/**
 * Android [JobService] that executes automatic GFinance local and/or encrypted Google Drive
 * backups in the background.
 */
class BackupSyncJobService : JobService() {

    companion object {
        private const val TAG = "BackupSyncJobService"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val jobId = params?.jobId ?: -1
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            var needsReschedule = false
            try {
                val manager = UnifiedBackupManager(applicationContext)
                val cfg = manager.loadConfig()

                if (!cfg.isAutoBackupEnabled) {
                    jobFinished(params, false)
                    return@launch
                }

                // For periodic jobs, honor configured frequency window
                if (jobId == BackupSyncScheduler.PERIODIC_BACKUP_JOB_ID && !manager.isAutoBackupDue()) {
                    jobFinished(params, false)
                    return@launch
                }

                val destination = when (cfg.preferredDestination) {
                    BackupDestination.GOOGLE_DRIVE -> {
                        if (manager.authManager.isAuthorized()) BackupDestination.GOOGLE_DRIVE else BackupDestination.LOCAL
                    }
                    BackupDestination.BOTH -> {
                        if (manager.authManager.isAuthorized()) BackupDestination.BOTH else BackupDestination.LOCAL
                    }
                    BackupDestination.LOCAL -> BackupDestination.LOCAL
                }

                val database = AppDatabase.getDatabase(applicationContext)
                val repository = FinanceRepository(database)
                val dataJson = repository.exportFullDatabaseFromDb()
                val settingsJson = buildBackgroundSettingsSnapshot()

                val result = manager.executeBackup(
                    dataJsonString = dataJson,
                    settingsJsonString = settingsJson,
                    destination = destination,
                    targetFolderName = cfg.driveFolderName,
                    isAuto = true
                )

                // Reschedule only on transient failures (not OAuth required)
                needsReschedule = !result.success &&
                    result.errorMessage != GoogleDriveBackupStorageProvider.ERROR_OAUTH_REQUIRED
            } catch (e: Exception) {
                Log.w(TAG, "Background backup job failed: ${e.localizedMessage}")
                needsReschedule = true
            } finally {
                jobFinished(params, needsReschedule)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun buildBackgroundSettingsSnapshot(): String {
        return try {
            val appModePrefs = applicationContext.getSharedPreferences("app_mode_prefs", Context.MODE_PRIVATE)
            val evaluatorPrefs = applicationContext.getSharedPreferences("visual_evaluator_prefs", Context.MODE_PRIVATE)
            val syncPrefs = applicationContext.getSharedPreferences("sync_backup_prefs", Context.MODE_PRIVATE)
            JSONObject().apply {
                put("baseCurrency", syncPrefs.getString("base_currency", "TZS") ?: "TZS")
                put("appMode", appModePrefs.getString("selected_app_mode", "LEARNER") ?: "LEARNER")
                put("incomeEvaluatorAmount", evaluatorPrefs.getFloat("evaluator_income", 0f).toDouble())
                put("backgroundJobSnapshot", true)
            }.toString()
        } catch (_: Exception) {
            "{}"
        }
    }
}
