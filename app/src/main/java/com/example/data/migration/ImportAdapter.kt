package com.example.data.migration

import android.content.Context
import android.net.Uri

data class ImportAnalysisResult(
    val formatName: String,
    val isSupported: Boolean,
    val accountsCount: Int = 0,
    val categoriesCount: Int = 0,
    val transactionsCount: Int = 0,
    val transfersCount: Int = 0,
    val currenciesCount: Int = 0,
    val settingsCount: Int = 0,
    val estimatedDuplicates: Int = 0,
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null
)

interface ImportAdapter {
    fun detect(context: Context, uri: Uri): Boolean
    fun analyze(context: Context, uri: Uri): ImportAnalysisResult
    suspend fun extract(context: Context, uri: Uri): NormalizedFinancialPackage
}
