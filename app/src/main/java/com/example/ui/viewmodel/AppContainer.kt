package com.example.ui.viewmodel

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.domain.backup.UnifiedBackupManager

/**
 * Process-wide singleton container for long-lived managers so multiple ViewModels
 * or configuration changes never spawn duplicate coroutine scopes or storage providers.
 */
object AppContainer {

    @Volatile
    private var unifiedBackupManagerInstance: UnifiedBackupManager? = null

    fun getUnifiedBackupManager(context: Context): UnifiedBackupManager {
        return unifiedBackupManagerInstance ?: synchronized(this) {
            unifiedBackupManagerInstance ?: UnifiedBackupManager(context.applicationContext).also {
                unifiedBackupManagerInstance = it
            }
        }
    }

    fun getDatabase(context: Context): AppDatabase {
        return AppDatabase.getDatabase(context.applicationContext)
    }
}
