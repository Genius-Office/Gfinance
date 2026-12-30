package com.example.domain

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.local.AccountEntity
import com.example.data.local.AllocationGroupEntity
import com.example.data.local.BudgetEntity
import com.example.data.local.GoalEntity
import com.example.data.local.JournalNoteEntity
import com.example.data.local.TransactionEntity
import com.example.ui.AllocationGroupWithSubdivisions
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object ExcelDataService {

    enum class ExcelDateRangeFilter(val displayName: String) {
        ALL_TIME("All Time"),
        THIS_MONTH("This Month"),
        LAST_MONTH("Last Month"),
        YEAR_TO_DATE("Year to Date (YTD)"),
        CUSTOM_RANGE("Custom Range")
    }

    fun filterTransactions(
        transactions: List<TransactionEntity>,
        rangeFilter: ExcelDateRangeFilter,
        customStartMillis: Long = 0L,
        customEndMillis: Long = Long.MAX_VALUE,
        selectedAccountId: Long? = null,
        selectedCategory: String? = null
    ): List<TransactionEntity> {
        val now = Calendar.getInstance()
        val startOfMonth = (now.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val startOfLastMonth = (now.clone() as Calendar).apply {
            add(Calendar.MONTH, -1)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val endOfLastMonth = startOfMonth - 1L

        val startOfYear = (now.clone() as Calendar).apply {
            set(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        return transactions.filter { tx ->
            val dateMatch = when (rangeFilter) {
                ExcelDateRangeFilter.ALL_TIME -> true
                ExcelDateRangeFilter.THIS_MONTH -> tx.dateMillis >= startOfMonth
                ExcelDateRangeFilter.LAST_MONTH -> tx.dateMillis in startOfLastMonth..endOfLastMonth
                ExcelDateRangeFilter.YEAR_TO_DATE -> tx.dateMillis >= startOfYear
                ExcelDateRangeFilter.CUSTOM_RANGE -> tx.dateMillis in customStartMillis..customEndMillis
            }
            val accountMatch = selectedAccountId == null || selectedAccountId <= 0L ||
                    tx.fromAccountId == selectedAccountId || tx.toAccountId == selectedAccountId
            val categoryMatch = selectedCategory.isNullOrBlank() || selectedCategory == "All Categories" ||
                    tx.category.equals(selectedCategory, ignoreCase = true)
            dateMatch && accountMatch && categoryMatch
        }
    }

    data class ImportParseResult(
        val transactions: List<TransactionEntity>,
        val fileName: String,
        val totalLinesRead: Int,
        val detectedAccounts: List<String>,
        val detectedCategories: List<String>,
        val warningMessages: List<String>,
        val itemAccountNames: List<String> = emptyList(),
        val detectedSubcategories: Map<String, List<String>> = emptyMap()
    )

    private const val MAX_IMPORT_BYTES = 25 * 1024 * 1024 // 25 MB safety cap
    private const val MAX_DECOMPRESSED_BYTES = 50 * 1024 * 1024 // 50 MB ZIP decompression cap
    private const val MAX_XLSX_COLUMNS = 256

    private fun threadLocalDateFormat(pattern: String): ThreadLocal<SimpleDateFormat> =
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat = SimpleDateFormat(pattern, Locale.US)
        }

    private val isoDateFormat = threadLocalDateFormat("yyyy-MM-dd HH:mm:ss")
    private val shortDateFormat = threadLocalDateFormat("yyyy-MM-dd")
    private val slashDateFormat = threadLocalDateFormat("dd/MM/yyyy")
    private val altSlashDateFormat = threadLocalDateFormat("MM/dd/yyyy")
    private val timeOnlyFormat = threadLocalDateFormat("HH:mm:ss")
    private val dashDateFormat = threadLocalDateFormat("dd-MM-yyyy")
    private val yearSlashDateFormat = threadLocalDateFormat("yyyy/MM/dd")
    private val dayMonYearFormat = threadLocalDateFormat("dd MMM yyyy")
    private val monDayYearFormat = threadLocalDateFormat("MMM dd, yyyy")

    /**
     * Generates a full-featured Excel XML Spreadsheet 2003 (.xls) workbook.
     * Microsoft Excel natively opens XML Spreadsheet 2003 with multiple worksheets, styled headers, and data types.
     */
    fun buildExcelWorkbookXml(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        budgets: List<BudgetEntity>,
        goals: List<GoalEntity>,
        allocationGroups: List<AllocationGroupWithSubdivisions>,
        notes: List<JournalNoteEntity>,
        baseCurrency: String
    ): String {
        val accountMap = accounts.associateBy { it.id }
        val sb = StringBuilder()

        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append("\n")
        sb.append("""<?mso-application progid="Excel.Sheet"?>""").append("\n")
        sb.append("""<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet"""").append("\n")
        sb.append(""" xmlns:o="urn:schemas-microsoft-com:office:office"""").append("\n")
        sb.append(""" xmlns:x="urn:schemas-microsoft-com:office:excel"""").append("\n")
        sb.append(""" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet"""").append("\n")
        sb.append(""" xmlns:html="http://www.w3.org/TR/REC-html40">""").append("\n")

        // Styles definition
        sb.append("""  <Styles>""").append("\n")
        sb.append("""    <Style ss:ID="Default" ss:Name="Normal">""").append("\n")
        sb.append("""      <Alignment ss:Vertical="Center"/>""").append("\n")
        sb.append("""      <Font ss:FontName="Segoe UI" ss:Size="11" ss:Color="#1E293B"/>""").append("\n")
        sb.append("""    </Style>""").append("\n")

        // Header style: Navy with bold white font
        sb.append("""    <Style ss:ID="HeaderStyle">""").append("\n")
        sb.append("""      <Alignment ss:Horizontal="Center" ss:Vertical="Center"/>""").append("\n")
        sb.append("""      <Borders>""").append("\n")
        sb.append("""        <Border ss:Position="Bottom" ss:LineStyle="Continuous" ss:Weight="1" ss:Color="#0F172A"/>""").append("\n")
        sb.append("""      </Borders>""").append("\n")
        sb.append("""      <Font ss:FontName="Segoe UI" ss:Size="11" ss:Color="#FFFFFF" ss:Bold="1"/>""").append("\n")
        sb.append("""      <Interior ss:Color="#0A2540" ss:Pattern="Solid"/>""").append("\n")
        sb.append("""    </Style>""").append("\n")

        // Income amount style: Blue text
        sb.append("""    <Style ss:ID="IncomeAmountStyle">""").append("\n")
        sb.append("""      <Font ss:FontName="Segoe UI" ss:Size="11" ss:Color="#2563EB" ss:Bold="1"/>""").append("\n")
        sb.append("""      <NumberFormat ss:Format="#,##0.00"/>""").append("\n")
        sb.append("""    </Style>""").append("\n")

        // Expense amount style: Red text (without negative sign)
        sb.append("""    <Style ss:ID="ExpenseAmountStyle">""").append("\n")
        sb.append("""      <Font ss:FontName="Segoe UI" ss:Size="11" ss:Color="#DC2626" ss:Bold="1"/>""").append("\n")
        sb.append("""      <NumberFormat ss:Format="#,##0.00"/>""").append("\n")
        sb.append("""    </Style>""").append("\n")

        // Neutral amount style
        sb.append("""    <Style ss:ID="NeutralAmountStyle">""").append("\n")
        sb.append("""      <Font ss:FontName="Segoe UI" ss:Size="11" ss:Color="#1E293B"/>""").append("\n")
        sb.append("""      <NumberFormat ss:Format="#,##0.00"/>""").append("\n")
        sb.append("""    </Style>""").append("\n")

        // Date style
        sb.append("""    <Style ss:ID="DateStyle">""").append("\n")
        sb.append("""      <NumberFormat ss:Format="yyyy-mm-dd hh:mm"/>""").append("\n")
        sb.append("""    </Style>""").append("\n")

        // Subtitle style
        sb.append("""    <Style ss:ID="SubHeaderStyle">""").append("\n")
        sb.append("""      <Alignment ss:Horizontal="Left" ss:Vertical="Center"/>""").append("\n")
        sb.append("""      <Font ss:FontName="Segoe UI" ss:Size="11" ss:Color="#0F172A" ss:Bold="1"/>""").append("\n")
        sb.append("""      <Interior ss:Color="#E2E8F0" ss:Pattern="Solid"/>""").append("\n")
        sb.append("""    </Style>""").append("\n")

        sb.append("""  </Styles>""").append("\n")

        // -------------------------------------------------------------
        // Worksheet 1: Overview & Financial Summary
        // -------------------------------------------------------------
        val totalIncome = transactions.filter { it.type.equals("INCOME", ignoreCase = true) }.sumOf { it.amount }
        val totalExpense = transactions.filter { it.type.equals("EXPENSE", ignoreCase = true) }.sumOf { it.amount }
        val netSurplus = totalIncome - totalExpense
        val totalAccountBalance = accounts.sumOf { it.currentBalance }

        sb.append("""  <Worksheet ss:Name="Overview &amp; Summary">""").append("\n")
        sb.append("""    <Table ss:DefaultColumnWidth="140">""").append("\n")
        sb.append("""      <Column ss:Width="200"/>""").append("\n")
        sb.append("""      <Column ss:Width="160"/>""").append("\n")
        sb.append("""      <Column ss:Width="120"/>""").append("\n")

        appendHeaderRow(sb, listOf("Financial Metric", "Value ($baseCurrency)", "Notes / Status"))

        sb.append("""      <Row>""").append("\n")
        appendCell(sb, "Total Income", "String")
        appendCell(sb, String.format(Locale.US, "%.2f", totalIncome), "Number", "IncomeAmountStyle")
        appendCell(sb, "All recorded inflows", "String")
        sb.append("""      </Row>""").append("\n")

        sb.append("""      <Row>""").append("\n")
        appendCell(sb, "Total Expenses", "String")
        appendCell(sb, String.format(Locale.US, "%.2f", totalExpense), "Number", "ExpenseAmountStyle")
        appendCell(sb, "All recorded outflows", "String")
        sb.append("""      </Row>""").append("\n")

        sb.append("""      <Row>""").append("\n")
        appendCell(sb, "Net Monthly / Period Surplus", "String")
        appendCell(sb, String.format(Locale.US, "%.2f", netSurplus), "Number", if (netSurplus >= 0) "IncomeAmountStyle" else "ExpenseAmountStyle")
        appendCell(sb, if (netSurplus >= 0) "SURPLUS POSITIVE" else "DEFICIT", "String")
        sb.append("""      </Row>""").append("\n")

        sb.append("""      <Row>""").append("\n")
        appendCell(sb, "Total Accounts Balance", "String")
        appendCell(sb, String.format(Locale.US, "%.2f", totalAccountBalance), "Number", "NeutralAmountStyle")
        appendCell(sb, "${accounts.size} active accounts", "String")
        sb.append("""      </Row>""").append("\n")

        sb.append("""      <Row>""").append("\n")
        appendCell(sb, "Total Transactions Count", "String")
        appendCell(sb, transactions.size.toString(), "Number")
        appendCell(sb, "Exported records", "String")
        sb.append("""      </Row>""").append("\n")

        // Spacing row
        sb.append("""      <Row ss:Height="12"></Row>""").append("\n")

        // Category Expense Breakdown
        appendHeaderRow(sb, listOf("Expense Category", "Total Spent ($baseCurrency)", "% of Total Expenses"))
        val expenseByCategory = transactions.filter { it.type.equals("EXPENSE", ignoreCase = true) }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
            .toList().sortedByDescending { it.second }

        expenseByCategory.forEach { (cat, amt) ->
            val pct = if (totalExpense > 0) (amt / totalExpense * 100) else 0.0
            sb.append("""      <Row>""").append("\n")
            appendCell(sb, cat, "String")
            appendCell(sb, String.format(Locale.US, "%.2f", amt), "Number", "ExpenseAmountStyle")
            appendCell(sb, String.format(Locale.US, "%.1f%%", pct), "String")
            sb.append("""      </Row>""").append("\n")
        }

        sb.append("""    </Table>""").append("\n")
        sb.append("""  </Worksheet>""").append("\n")

        // -------------------------------------------------------------
        // Worksheet 2: Transactions
        // -------------------------------------------------------------
        sb.append("""  <Worksheet ss:Name="Transactions">""").append("\n")
        sb.append("""    <Table ss:DefaultColumnWidth="120">""").append("\n")
        sb.append("""      <Column ss:Width="70"/>""").append("\n")
        sb.append("""      <Column ss:Width="130"/>""").append("\n")
        sb.append("""      <Column ss:Width="160"/>""").append("\n")
        sb.append("""      <Column ss:Width="90"/>""").append("\n")
        sb.append("""      <Column ss:Width="100"/>""").append("\n")
        sb.append("""      <Column ss:Width="70"/>""").append("\n")
        sb.append("""      <Column ss:Width="130"/>""").append("\n")
        sb.append("""      <Column ss:Width="130"/>""").append("\n")
        sb.append("""      <Column ss:Width="120"/>""").append("\n")
        sb.append("""      <Column ss:Width="90"/>""").append("\n")
        sb.append("""      <Column ss:Width="180"/>""").append("\n")
        sb.append("""      <Column ss:Width="80"/>""").append("\n")

        // Header Row
        val txHeaders = listOf(
            "Tx ID", "Date Time", "Title / Merchant", "Type", "Amount",
            "Currency", "Category", "Subcategory", "Account", "Transfer Fee",
            "Notes", "Auto Parsed", "Group ID"
        )
        appendHeaderRow(sb, txHeaders)

        // Data Rows
        transactions.forEach { tx ->
            val isIncome = tx.type.equals("INCOME", ignoreCase = true)
            val isTransfer = tx.type.equals("TRANSFER", ignoreCase = true)
            val amountStyle = when {
                isIncome -> "IncomeAmountStyle"
                isTransfer -> "NeutralAmountStyle"
                else -> "ExpenseAmountStyle"
            }
            val accountName = tx.fromAccountId?.let { accountMap[it]?.name }
                ?: tx.toAccountId?.let { accountMap[it]?.name }
                ?: "Standard"

            sb.append("""      <Row>""").append("\n")
            appendCell(sb, tx.id.toString(), "Number")
            appendCell(sb, isoDateFormat.get()!!.format(Date(tx.dateMillis)), "String")
            appendCell(sb, tx.title, "String")
            appendCell(sb, tx.type, "String")
            appendCell(sb, String.format(Locale.US, "%.2f", tx.amount), "Number", amountStyle)
            appendCell(sb, tx.currency, "String")
            appendCell(sb, tx.category, "String")
            appendCell(sb, tx.subcategory, "String")
            appendCell(sb, accountName, "String")
            appendCell(sb, String.format(Locale.US, "%.2f", tx.transferRateOrFee), "Number")
            appendCell(sb, tx.notes, "String")
            appendCell(sb, if (tx.isAutoParsed) "YES" else "NO", "String")
            appendCell(sb, tx.groupId ?: "", "String")
            sb.append("""      </Row>""").append("\n")
        }
        sb.append("""    </Table>""").append("\n")
        sb.append("""  </Worksheet>""").append("\n")

        // -------------------------------------------------------------
        // Worksheet 2: Accounts & Balances
        // -------------------------------------------------------------
        sb.append("""  <Worksheet ss:Name="Accounts">""").append("\n")
        sb.append("""    <Table ss:DefaultColumnWidth="140">""").append("\n")
        appendHeaderRow(sb, listOf("Account ID", "Account Name", "Group", "Account Type", "Currency", "Current Balance"))
        accounts.forEach { acc ->
            sb.append("""      <Row>""").append("\n")
            appendCell(sb, acc.id.toString(), "Number")
            appendCell(sb, acc.name, "String")
            appendCell(sb, acc.group, "String")
            appendCell(sb, acc.type, "String")
            appendCell(sb, acc.currency, "String")
            appendCell(sb, String.format(Locale.US, "%.2f", acc.currentBalance), "Number", "NeutralAmountStyle")
            sb.append("""      </Row>""").append("\n")
        }
        sb.append("""    </Table>""").append("\n")
        sb.append("""  </Worksheet>""").append("\n")

        // -------------------------------------------------------------
        // Worksheet 3: Budgets
        // -------------------------------------------------------------
        sb.append("""  <Worksheet ss:Name="Budgets">""").append("\n")
        sb.append("""    <Table ss:DefaultColumnWidth="140">""").append("\n")
        appendHeaderRow(sb, listOf("Budget ID", "Category", "Monthly Limit ($baseCurrency)", "Month-Year", "Alert Threshold %"))
        budgets.forEach { b ->
            sb.append("""      <Row>""").append("\n")
            appendCell(sb, b.id.toString(), "Number")
            appendCell(sb, b.category, "String")
            appendCell(sb, String.format(Locale.US, "%.2f", b.monthlyLimit), "Number", "NeutralAmountStyle")
            appendCell(sb, b.monthYearKey, "String")
            appendCell(sb, "${b.alertThresholdPercent}%", "String")
            sb.append("""      </Row>""").append("\n")
        }
        sb.append("""    </Table>""").append("\n")
        sb.append("""  </Worksheet>""").append("\n")

        // -------------------------------------------------------------
        // Worksheet 4: Goals & Milestones
        // -------------------------------------------------------------
        sb.append("""  <Worksheet ss:Name="Goals">""").append("\n")
        sb.append("""    <Table ss:DefaultColumnWidth="140">""").append("\n")
        appendHeaderRow(sb, listOf("Goal ID", "Title", "Type", "Target Amount", "Current Amount", "Target Date", "Achieved"))
        goals.forEach { g ->
            sb.append("""      <Row>""").append("\n")
            appendCell(sb, g.id.toString(), "Number")
            appendCell(sb, g.title, "String")
            appendCell(sb, g.type, "String")
            appendCell(sb, String.format(Locale.US, "%.2f", g.targetAmount), "Number", "NeutralAmountStyle")
            appendCell(sb, String.format(Locale.US, "%.2f", g.currentAmount), "Number", "IncomeAmountStyle")
            appendCell(sb, shortDateFormat.get()!!.format(Date(g.targetDateMillis)), "String")
            appendCell(sb, if (g.isAchieved) "COMPLETED" else "IN PROGRESS", "String")
            sb.append("""      </Row>""").append("\n")
        }
        sb.append("""    </Table>""").append("\n")
        sb.append("""  </Worksheet>""").append("\n")

        // -------------------------------------------------------------
        // Worksheet 5: Allocation Strategy
        // -------------------------------------------------------------
        sb.append("""  <Worksheet ss:Name="Allocation Strategy">""").append("\n")
        sb.append("""    <Table ss:DefaultColumnWidth="150">""").append("\n")
        appendHeaderRow(sb, listOf("Parent Group", "Target Group %", "Subdivision Name", "Subdivision %", "Flat Amount", "Notes"))
        allocationGroups.forEach { ag ->
            if (ag.subdivisions.isEmpty()) {
                sb.append("""      <Row>""").append("\n")
                appendCell(sb, ag.group.name, "String")
                appendCell(sb, "${ag.group.targetPercentage}%", "String")
                appendCell(sb, "-", "String")
                appendCell(sb, "-", "String")
                appendCell(sb, "0.00", "Number")
                appendCell(sb, ag.group.notes, "String")
                sb.append("""      </Row>""").append("\n")
            } else {
                ag.subdivisions.forEach { sub ->
                    sb.append("""      <Row>""").append("\n")
                    appendCell(sb, ag.group.name, "String")
                    appendCell(sb, "${ag.group.targetPercentage}%", "String")
                    appendCell(sb, sub.name, "String")
                    appendCell(sb, "${sub.percentageOfGroup}%", "String")
                    appendCell(sb, String.format(Locale.US, "%.2f", sub.flatAmount), "Number")
                    appendCell(sb, sub.notes, "String")
                    sb.append("""      </Row>""").append("\n")
                }
            }
        }
        sb.append("""    </Table>""").append("\n")
        sb.append("""  </Worksheet>""").append("\n")

        // -------------------------------------------------------------
        // Worksheet 6: Journal & Reminders
        // -------------------------------------------------------------
        sb.append("""  <Worksheet ss:Name="Journal &amp; Reminders">""").append("\n")
        sb.append("""    <Table ss:DefaultColumnWidth="140">""").append("\n")
        appendHeaderRow(sb, listOf("ID", "Title", "Tag", "Activity", "Reminder Amount", "Due Date", "Status", "Content"))
        notes.forEach { n ->
            sb.append("""      <Row>""").append("\n")
            appendCell(sb, n.id.toString(), "Number")
            appendCell(sb, n.title, "String")
            appendCell(sb, n.tag, "String")
            appendCell(sb, n.activityType, "String")
            appendCell(sb, n.reminderAmount?.let { String.format(Locale.US, "%.2f", it) } ?: "-", "String")
            appendCell(sb, n.dueDateMillis?.let { shortDateFormat.get()!!.format(Date(it)) } ?: "-", "String")
            appendCell(sb, if (n.isCompleted) "COMPLETED" else "PENDING", "String")
            appendCell(sb, n.content, "String")
            sb.append("""      </Row>""").append("\n")
        }
        sb.append("""    </Table>""").append("\n")
        sb.append("""  </Worksheet>""").append("\n")

        sb.append("""</Workbook>""").append("\n")
        return sb.toString()
    }

    private fun appendHeaderRow(sb: StringBuilder, headers: List<String>) {
        sb.append("""      <Row ss:Height="24">""").append("\n")
        headers.forEach { h ->
            sb.append("""        <Cell ss:StyleID="HeaderStyle"><Data ss:Type="String">""")
                .append(escapeXml(h))
                .append("""</Data></Cell>""").append("\n")
        }
        sb.append("""      </Row>""").append("\n")
    }

    private fun appendCell(sb: StringBuilder, value: String, type: String, styleId: String? = null) {
        sb.append("""        <Cell""")
        if (styleId != null) {
            sb.append(""" ss:StyleID="$styleId"""")
        }
        sb.append("""><Data ss:Type="$type">""")
            .append(escapeXml(value))
            .append("""</Data></Cell>""").append("\n")
    }

    private fun escapeXml(str: String): String {
        return str.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    /**
     * Builds standard CSV format for universal Excel import/export.
     */
    fun buildCsvData(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>
    ): String {
        val accountMap = accounts.associateBy { it.id }
        val sb = StringBuilder()
        sb.append("Date,Time,Transaction ID,Title,Amount,Currency,Type,Category,Subcategory,Account,Transfer Fee,Notes,Auto Parsed,Group ID\n")
        transactions.forEach { tx ->
            val dateStr = shortDateFormat.get()!!.format(Date(tx.dateMillis))
            val timeStr = timeOnlyFormat.get()!!.format(Date(tx.dateMillis))
            val accName = tx.fromAccountId?.let { accountMap[it]?.name }
                ?: tx.toAccountId?.let { accountMap[it]?.name }
                ?: "Standard"

            val row = listOf(
                dateStr,
                timeStr,
                tx.id.toString(),
                escapeCsv(tx.title),
                String.format(Locale.US, "%.2f", tx.amount),
                tx.currency,
                tx.type,
                escapeCsv(tx.category),
                escapeCsv(tx.subcategory),
                escapeCsv(accName),
                String.format(Locale.US, "%.2f", tx.transferRateOrFee),
                escapeCsv(tx.notes),
                if (tx.isAutoParsed) "YES" else "NO",
                escapeCsv(tx.groupId ?: "")
            )
            sb.append(row.joinToString(",")).append("\n")
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }

    /**
     * Writes the Excel workbook to the cache directory and launches an Intent to send/share it.
     */
    fun exportAndShareExcel(
        context: Context,
        content: String,
        isXmlWorkbook: Boolean = true
    ): Boolean {
        return try {
            val extension = if (isXmlWorkbook) "xls" else "csv"
            val mimeType = if (isXmlWorkbook) "application/vnd.ms-excel" else "text/csv"
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "GFinance_Financial_Export_$timestamp.$extension"

            val cacheDir = context.cacheDir
            cleanupStaleExportCacheFiles(cacheDir)
            val file = File(cacheDir, fileName)
            file.writeText(content, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "GFinance - Financial Records Excel Export")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Attached is your complete GFinance financial workbook ($fileName) including Overview Summary, Transactions, Accounts, Budgets, Goals, and Allocation Strategy."
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(sendIntent, "Send All Data to Excel Sheet")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun cleanupStaleExportCacheFiles(cacheDir: File) {
        try {
            val oneHourAgo = System.currentTimeMillis() - 60L * 60L * 1000L
            cacheDir.listFiles { f ->
                f.isFile && f.name.startsWith("GFinance_Financial_Export_") && f.lastModified() < oneHourAgo
            }?.forEach { it.delete() }
        } catch (_: Exception) {}
    }

    private fun readBytesWithCap(inputStream: InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        var read: Int
        while (inputStream.read(buf).also { read = it } != -1) {
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    /**
     * Parses an imported file from InputStream (handles CSV, TSV, or XML Spreadsheet).
     */
    fun parseImportFile(
        inputStream: InputStream,
        fileName: String,
        defaultCurrency: String = "TZS",
        existingAccounts: List<AccountEntity> = emptyList()
    ): ImportParseResult {
        val accountLookup = existingAccounts.associateBy { it.name.lowercase(Locale.ROOT) }
        val bytes = readBytesWithCap(inputStream, MAX_IMPORT_BYTES)
            ?: return ImportParseResult(
                emptyList(), fileName, 0, emptyList(), emptyList(),
                listOf("File exceeds the 25 MB safety limit and cannot be imported.")
            )
        if (bytes.isEmpty()) {
            return ImportParseResult(
                emptyList(), fileName, 0, emptyList(), emptyList(), listOf("File is empty.")
            )
        }

        // 1. Check for XLSX (ZIP container starting with PK..)
        val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())
        if (isZip || fileName.endsWith(".xlsx", ignoreCase = true)) {
            return parseXlsxWorkbook(bytes, fileName, defaultCurrency, accountLookup)
        }

        val reader = BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8))
        val firstLine = reader.readLine() ?: return ImportParseResult(
            emptyList(), fileName, 0, emptyList(), emptyList(), listOf("File is empty.")
        )

        val transactions = mutableListOf<TransactionEntity>()
        val detectedAccounts = mutableSetOf<String>()
        val detectedCategories = mutableSetOf<String>()
        val warnings = mutableListOf<String>()
        var lineCount = 1

        // Check if XML Spreadsheet format
        if (firstLine.trim().startsWith("<?xml") || firstLine.contains("<Workbook")) {
            val fullContent = StringBuilder().append(firstLine).append("\n")
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                fullContent.append(line).append("\n")
                lineCount++
            }
            return parseXmlSpreadsheet(fullContent.toString(), fileName, defaultCurrency, accountLookup)
        }

        // CSV or Delimited format
        val delimiter = when {
            firstLine.contains("\t") -> '\t'
            firstLine.contains(";") -> ';'
            else -> ','
        }

        val headerTokens = parseCsvRow(firstLine, delimiter).map { it.trim().lowercase(Locale.ROOT) }

        // Find column indices
        var dateIdx = headerTokens.indexOfFirst { it.contains("date") || it.contains("tarehe") || it.contains("time") }
        var titleIdx = headerTokens.indexOfFirst { it.contains("title") || it.contains("desc") || it.contains("merchant") || it.contains("particular") || it.contains("narrat") || it.contains("name") || it.contains("payee") || it.contains("maelezo") || it.contains("item") }
        var amountIdx = headerTokens.indexOfFirst { it.contains("amount") || it.contains("total") || it.contains("sum") || it.contains("value") || it.contains("kiasi") }
        var debitIdx = headerTokens.indexOfFirst { it.contains("debit") || it.contains("withdraw") || it.contains("outflow") || it.contains("paid out") || it == "dr" }
        var creditIdx = headerTokens.indexOfFirst { it.contains("credit") || it.contains("deposit") || it.contains("inflow") || it.contains("paid in") || it == "cr" }
        var currencyIdx = headerTokens.indexOfFirst { it.contains("currency") || it.contains("curr") }
        var typeIdx = headerTokens.indexOfFirst { it.contains("type") || it.contains("aina") }
        var categoryIdx = headerTokens.indexOfFirst { (it.contains("category") || it.contains("kundi") || it.contains("group") || it.contains("class")) && !it.contains("sub") }
        var subcategoryIdx = headerTokens.indexOfFirst { it.contains("subcategory") || it.contains("sub-category") || it.contains("sub category") || it.contains("item category") }
        var accountIdx = headerTokens.indexOfFirst { it.contains("account") || it.contains("bank") || it.contains("wallet") || it.contains("channel") || it.contains("method") || it.contains("akaunti") }
        var feeIdx = headerTokens.indexOfFirst { it.contains("fee") || it.contains("rate") || it.contains("charge") }
        var notesIdx = headerTokens.indexOfFirst { it.contains("note") || it.contains("memo") || it.contains("remark") || it.contains("ref") }

        val itemAccountNames = mutableListOf<String>()
        val detectedSubcategoriesMap = mutableMapOf<String, MutableList<String>>()

        // If no recognizable headers, use positional heuristics
        val isFirstLineHeader = amountIdx >= 0 || titleIdx >= 0 || dateIdx >= 0 || debitIdx >= 0 || creditIdx >= 0
        if (!isFirstLineHeader) {
            // Treat firstLine as a data line
            processCsvDataLine(
                parseCsvRow(firstLine, delimiter),
                0, 1, 2, -1, -1, 3, 4, 5, -1, -1, -1, -1,
                defaultCurrency, accountLookup, transactions, detectedAccounts, detectedCategories, itemAccountNames, detectedSubcategoriesMap
            )
        }

        var dataLine: String?
        while (reader.readLine().also { dataLine = it } != null) {
            lineCount++
            val row = dataLine?.trim() ?: continue
            if (row.isEmpty()) continue

            val tokens = parseCsvRow(row, delimiter)
            if (tokens.isEmpty()) continue

            processCsvDataLine(
                tokens,
                dateIdx, titleIdx, amountIdx, debitIdx, creditIdx, currencyIdx, typeIdx, categoryIdx, subcategoryIdx, accountIdx, feeIdx, notesIdx,
                defaultCurrency, accountLookup, transactions, detectedAccounts, detectedCategories, itemAccountNames, detectedSubcategoriesMap
            )
        }

        return ImportParseResult(
            transactions = transactions,
            fileName = fileName,
            totalLinesRead = lineCount,
            detectedAccounts = detectedAccounts.toList(),
            detectedCategories = detectedCategories.toList(),
            warningMessages = warnings,
            itemAccountNames = itemAccountNames,
            detectedSubcategories = detectedSubcategoriesMap
        )
    }

    private fun processCsvDataLine(
        tokens: List<String>,
        dateIdx: Int, titleIdx: Int, amountIdx: Int, debitIdx: Int, creditIdx: Int,
        currencyIdx: Int, typeIdx: Int,
        categoryIdx: Int, subcategoryIdx: Int, accountIdx: Int, feeIdx: Int, notesIdx: Int,
        defaultCurrency: String,
        accountLookup: Map<String, AccountEntity>,
        transactions: MutableList<TransactionEntity>,
        detectedAccounts: MutableSet<String>,
        detectedCategories: MutableSet<String>,
        itemAccountNames: MutableList<String>,
        detectedSubcategoriesMap: MutableMap<String, MutableList<String>>
    ) {
        // Resolve Title
        val title = when {
            titleIdx in tokens.indices -> tokens[titleIdx].trim()
            tokens.size > 1 -> tokens[1].trim()
            tokens.isNotEmpty() -> tokens[0].trim()
            else -> "Imported Record"
        }.ifBlank { "Imported Record" }

        // Resolve Amount and Type (handling separate Debit / Credit columns if present)
        var absAmount = 0.0
        var inferredType = "EXPENSE"

        if (amountIdx in tokens.indices) {
            val rawAmountStr = tokens[amountIdx]
            val cleanAmount = rawAmountStr.replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0
            absAmount = kotlin.math.abs(cleanAmount)
            if (cleanAmount < 0) {
                inferredType = "EXPENSE"
            }
        } else if (debitIdx in tokens.indices || creditIdx in tokens.indices) {
            val creditVal = if (creditIdx in tokens.indices) tokens[creditIdx].replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0 else 0.0
            val debitVal = if (debitIdx in tokens.indices) tokens[debitIdx].replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0 else 0.0
            if (creditVal > 0.0) {
                absAmount = creditVal
                inferredType = "INCOME"
            } else if (debitVal > 0.0) {
                absAmount = debitVal
                inferredType = "EXPENSE"
            }
        } else if (tokens.size > 2) {
            val cleanAmount = tokens[2].replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0
            absAmount = kotlin.math.abs(cleanAmount)
        }

        if (absAmount <= 0.0) return // Skip zero or invalid rows

        // Explicit Type override if type column exists
        val rawType = if (typeIdx in tokens.indices) tokens[typeIdx].trim().uppercase(Locale.ROOT) else ""
        val type = when {
            rawType.contains("INC") || rawType == "CREDIT" || rawType == "DEPOSIT" || rawType == "CR" -> "INCOME"
            rawType.contains("TRANS") -> "TRANSFER"
            rawType.contains("EXP") || rawType == "DEBIT" || rawType == "DR" -> "EXPENSE"
            else -> inferredType
        }

        // Resolve Category & Subcategory (supporting split by > or / or - or :)
        var rawCategory = if (categoryIdx in tokens.indices && tokens[categoryIdx].isNotBlank()) tokens[categoryIdx].trim() else ""
        var rawSubcategory = if (subcategoryIdx in tokens.indices) tokens[subcategoryIdx].trim() else ""

        if (rawCategory.isNotBlank() && rawSubcategory.isBlank()) {
            when {
                rawCategory.contains(" > ") -> {
                    val parts = rawCategory.split(" > ", limit = 2)
                    rawCategory = parts[0].trim()
                    rawSubcategory = parts[1].trim()
                }
                rawCategory.contains(" / ") -> {
                    val parts = rawCategory.split(" / ", limit = 2)
                    rawCategory = parts[0].trim()
                    rawSubcategory = parts[1].trim()
                }
                rawCategory.contains(" - ") -> {
                    val parts = rawCategory.split(" - ", limit = 2)
                    rawCategory = parts[0].trim()
                    rawSubcategory = parts[1].trim()
                }
                rawCategory.contains(":") -> {
                    val parts = rawCategory.split(":", limit = 2)
                    rawCategory = parts[0].trim()
                    rawSubcategory = parts[1].trim()
                }
            }
        }

        val category = when {
            rawCategory.isNotBlank() -> rawCategory
            type == "INCOME" -> "Income"
            type == "TRANSFER" -> "Transfers & Movements"
            else -> "Other"
        }
        detectedCategories.add(category)

        val subcategory = rawSubcategory
        if (subcategory.isNotBlank()) {
            val list = detectedSubcategoriesMap.getOrPut(category) { mutableListOf() }
            if (!list.contains(subcategory)) list.add(subcategory)
        }

        // Resolve Currency
        val currency = if (currencyIdx in tokens.indices && tokens[currencyIdx].isNotBlank()) {
            tokens[currencyIdx].trim().uppercase(Locale.ROOT)
        } else defaultCurrency

        // Resolve Date
        val dateMillis = if (dateIdx in tokens.indices) {
            parseDateToMillis(tokens[dateIdx])
        } else System.currentTimeMillis()

        // Resolve Account
        val rawAccount = if (accountIdx in tokens.indices) tokens[accountIdx].trim() else ""
        var accountId: Long? = null
        if (rawAccount.isNotBlank()) {
            detectedAccounts.add(rawAccount)
            accountId = accountLookup[rawAccount.lowercase(Locale.ROOT)]?.id
        }
        itemAccountNames.add(rawAccount)

        // Resolve Fee
        val fee = if (feeIdx in tokens.indices) {
            tokens[feeIdx].replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
        } else 0.0

        // Resolve Notes
        val notes = if (notesIdx in tokens.indices) tokens[notesIdx].trim() else ""

        transactions.add(
            TransactionEntity(
                title = title,
                amount = absAmount,
                currency = currency,
                type = type,
                category = category,
                subcategory = subcategory,
                dateMillis = dateMillis,
                notes = notes,
                rawSharedText = if (rawAccount.isNotBlank()) "Account:$rawAccount | $title" else "Imported from attached sheet: $title",
                isAutoParsed = true,
                fromAccountId = accountId,
                transferRateOrFee = fee
            )
        )
    }

    /**
     * Parses OpenXML Excel workbook (.xlsx).
     * Extracts shared strings and worksheet cells into columns and transactions.
     */
    private fun parseXlsxWorkbook(
        bytes: ByteArray,
        fileName: String,
        defaultCurrency: String,
        accountLookup: Map<String, AccountEntity>
    ): ImportParseResult {
        val sharedStrings = mutableListOf<String>()
        var sheetContent: String? = null

        // 1. Extract sharedStrings and first sheet XML from ZIP with 50 MB decompression cap
        try {
            var remainingBudget = MAX_DECOMPRESSED_BYTES
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val entryName = entry.name.lowercase(Locale.ROOT)
                    if (!entry.isDirectory && entryName.endsWith("sharedstrings.xml")) {
                        val entryBytes = readBytesWithCap(zis, remainingBudget)
                            ?: throw IllegalArgumentException("Excel workbook exceeds 50 MB decompressed safety limit.")
                        remainingBudget -= entryBytes.size
                        val xml = String(entryBytes, Charsets.UTF_8)
                        val siRegex = Regex("<si[^>]*>(.*?)</si>", RegexOption.DOT_MATCHES_ALL)
                        val tRegex = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                        siRegex.findAll(xml).forEach { siMatch ->
                            val text = tRegex.findAll(siMatch.groupValues[1])
                                .map { unescapeXml(it.groupValues[1]) }
                                .joinToString("")
                            sharedStrings.add(text)
                        }
                    } else if (!entry.isDirectory && sheetContent == null && entryName.contains("sheet") && entryName.endsWith(".xml")) {
                        val entryBytes = readBytesWithCap(zis, remainingBudget)
                            ?: throw IllegalArgumentException("Excel workbook exceeds 50 MB decompressed safety limit.")
                        remainingBudget -= entryBytes.size
                        sheetContent = String(entryBytes, Charsets.UTF_8)
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            return ImportParseResult(
                transactions = emptyList(),
                fileName = fileName,
                totalLinesRead = 0,
                detectedAccounts = emptyList(),
                detectedCategories = emptyList(),
                warningMessages = listOf("Failed to read Excel workbook: ${e.localizedMessage}")
            )
        }

        if (sheetContent == null) {
            return ImportParseResult(
                transactions = emptyList(),
                fileName = fileName,
                totalLinesRead = 0,
                detectedAccounts = emptyList(),
                detectedCategories = emptyList(),
                warningMessages = listOf("No worksheet found inside Excel workbook.")
            )
        }

        val transactions = mutableListOf<TransactionEntity>()
        val detectedAccounts = mutableSetOf<String>()
        val detectedCategories = mutableSetOf<String>()
        val warnings = mutableListOf<String>()
        val itemAccountNames = mutableListOf<String>()
        val detectedSubcategoriesMap = mutableMapOf<String, MutableList<String>>()

        val rowRegex = Regex("<row\\b[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
        val cellRegex = Regex("<c\\b([^>]*?)>(.*?)</c>|<c\\b([^>]*?)/>", RegexOption.DOT_MATCHES_ALL)
        val parsedRows = mutableListOf<List<String>>()

        rowRegex.findAll(sheetContent).forEach { rowMatch ->
            val rowInner = rowMatch.groupValues[1]
            val cellMap = mutableMapOf<Int, String>()
            var nextColIdx = 0
            var maxColIdx = -1

            cellRegex.findAll(rowInner).forEach { cMatch ->
                val attrs = if (cMatch.groupValues[1].isNotBlank()) cMatch.groupValues[1] else cMatch.groupValues[3]
                val content = cMatch.groupValues[2]

                val rMatch = Regex("""r="([A-Z]+)\d+"""").find(attrs)
                val colIdx = if (rMatch != null) {
                    val letters = rMatch.groupValues[1]
                    letters.fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) } - 1
                } else {
                    nextColIdx
                }
                nextColIdx = colIdx + 1

                val isSharedString = attrs.contains("""t="s"""")
                val isInlineString = attrs.contains("""t="inlineStr"""") || attrs.contains("""t="str"""")

                val value = when {
                    isSharedString -> {
                        val vVal = Regex("<v>(.*?)</v>").find(content)?.groupValues?.get(1)?.trim()
                        val sIdx = vVal?.toIntOrNull() ?: -1
                        if (sIdx in sharedStrings.indices) sharedStrings[sIdx] else vVal ?: ""
                    }
                    isInlineString -> {
                        Regex("<t[^>]*>(.*?)</t>").findAll(content).map { unescapeXml(it.groupValues[1]) }.joinToString("")
                    }
                    else -> {
                        val vVal = Regex("<v>(.*?)</v>").find(content)?.groupValues?.get(1)?.trim()
                        if (vVal != null) unescapeXml(vVal) else ""
                    }
                }.trim()
                if (colIdx in 0 until MAX_XLSX_COLUMNS && value.isNotBlank()) {
                    cellMap[colIdx] = value
                    if (colIdx > maxColIdx) maxColIdx = colIdx
                }
            }

            if (maxColIdx >= 0) {
                val rowCells = ArrayList<String>(maxColIdx + 1)
                for (c in 0..maxColIdx) {
                    rowCells.add(cellMap[c] ?: "")
                }
                parsedRows.add(rowCells)
            }
        }

        if (parsedRows.isEmpty()) {
            return ImportParseResult(
                transactions = emptyList(),
                fileName = fileName,
                totalLinesRead = 0,
                detectedAccounts = emptyList(),
                detectedCategories = emptyList(),
                warningMessages = listOf("Worksheet contains no data rows.")
            )
        }

        val firstRow = parsedRows.first()
        val headerTokens = firstRow.map { it.trim().lowercase(Locale.ROOT) }

        var dateIdx = headerTokens.indexOfFirst { it.contains("date") || it.contains("tarehe") || it.contains("time") }
        var titleIdx = headerTokens.indexOfFirst { it.contains("title") || it.contains("desc") || it.contains("merchant") || it.contains("particular") || it.contains("narrat") || it.contains("name") || it.contains("payee") || it.contains("maelezo") || it.contains("item") }
        var amountIdx = headerTokens.indexOfFirst { it.contains("amount") || it.contains("total") || it.contains("sum") || it.contains("value") || it.contains("kiasi") }
        var debitIdx = headerTokens.indexOfFirst { it.contains("debit") || it.contains("withdraw") || it.contains("outflow") || it.contains("paid out") || it == "dr" }
        var creditIdx = headerTokens.indexOfFirst { it.contains("credit") || it.contains("deposit") || it.contains("inflow") || it.contains("paid in") || it == "cr" }
        var currencyIdx = headerTokens.indexOfFirst { it.contains("currency") || it.contains("curr") }
        var typeIdx = headerTokens.indexOfFirst { it.contains("type") || it.contains("aina") }
        var categoryIdx = headerTokens.indexOfFirst { (it.contains("category") || it.contains("kundi") || it.contains("group") || it.contains("class")) && !it.contains("sub") }
        var subcategoryIdx = headerTokens.indexOfFirst { it.contains("subcategory") || it.contains("sub-category") || it.contains("sub category") || it.contains("item category") }
        var accountIdx = headerTokens.indexOfFirst { it.contains("account") || it.contains("bank") || it.contains("wallet") || it.contains("channel") || it.contains("method") || it.contains("akaunti") }
        var feeIdx = headerTokens.indexOfFirst { it.contains("fee") || it.contains("rate") || it.contains("charge") }
        var notesIdx = headerTokens.indexOfFirst { it.contains("note") || it.contains("memo") || it.contains("remark") || it.contains("ref") }

        val isFirstRowHeader = amountIdx >= 0 || titleIdx >= 0 || dateIdx >= 0 || debitIdx >= 0 || creditIdx >= 0
        val dataRows = if (isFirstRowHeader) parsedRows.drop(1) else parsedRows

        if (!isFirstRowHeader) {
            dateIdx = 0
            titleIdx = 1
            amountIdx = 2
            currencyIdx = 3
            typeIdx = 4
            categoryIdx = 5
        }

        dataRows.forEach { rowTokens ->
            processCsvDataLine(
                rowTokens,
                dateIdx, titleIdx, amountIdx, debitIdx, creditIdx, currencyIdx, typeIdx, categoryIdx, subcategoryIdx, accountIdx, feeIdx, notesIdx,
                defaultCurrency, accountLookup, transactions, detectedAccounts, detectedCategories, itemAccountNames, detectedSubcategoriesMap
            )
        }

        return ImportParseResult(
            transactions = transactions,
            fileName = fileName,
            totalLinesRead = parsedRows.size,
            detectedAccounts = detectedAccounts.toList(),
            detectedCategories = detectedCategories.toList(),
            warningMessages = warnings,
            itemAccountNames = itemAccountNames,
            detectedSubcategories = detectedSubcategoriesMap
        )
    }

    private fun parseXmlSpreadsheet(
        xmlContent: String,
        fileName: String,
        defaultCurrency: String,
        accountLookup: Map<String, AccountEntity>
    ): ImportParseResult {
        val transactions = mutableListOf<TransactionEntity>()
        val detectedAccounts = mutableSetOf<String>()
        val detectedCategories = mutableSetOf<String>()
        val itemAccountNames = mutableListOf<String>()
        val detectedSubcategoriesMap = mutableMapOf<String, MutableList<String>>()
        val warnings = mutableListOf<String>()

        try {
            // Scope strictly to <Worksheet ss:Name="Transactions"> (fallback to first worksheet only if absent)
            val worksheetRegex = Regex(
                """<Worksheet\b([^>]*)>(.*?)</Worksheet>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            )
            val allWorksheets = worksheetRegex.findAll(xmlContent).toList()
            val targetSheetXml = allWorksheets.firstOrNull { match ->
                val attrs = match.groupValues[1]
                Regex("""ss:Name\s*=\s*"Transactions"""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            }?.groupValues?.get(2)
                ?: allWorksheets.firstOrNull()?.groupValues?.get(2)
                ?: xmlContent

            val rowRegex = Regex("<Row[^>]*>(.*?)</Row>", RegexOption.DOT_MATCHES_ALL)
            val cellRegex = Regex("<Cell[^>]*>.*?<Data[^>]*>(.*?)</Data>.*?</Cell>", RegexOption.DOT_MATCHES_ALL)

            val rows = rowRegex.findAll(targetSheetXml).map { it.groupValues[1] }.toList()
            if (rows.isEmpty()) {
                return ImportParseResult(emptyList(), fileName, 0, emptyList(), emptyList(), listOf("No rows found in Excel sheet."))
            }

            var isHeader = true
            var dateIdx = -1
            var titleIdx = -1
            var typeIdx = -1
            var amountIdx = -1
            var debitIdx = -1
            var creditIdx = -1
            var currIdx = -1
            var catIdx = -1
            var subcatIdx = -1
            var accIdx = -1

            rows.forEach { rowXml ->
                val cells = cellRegex.findAll(rowXml).map { unescapeXml(it.groupValues[1].trim()) }.toList()
                if (cells.isEmpty()) return@forEach

                if (isHeader) {
                    isHeader = false
                    val lower = cells.map { it.lowercase(Locale.ROOT) }
                    dateIdx = lower.indexOfFirst { it.contains("date") || it.contains("tarehe") || it.contains("time") }
                    titleIdx = lower.indexOfFirst { it.contains("title") || it.contains("merchant") || it.contains("desc") || it.contains("particular") || it.contains("narrat") || it.contains("name") || it.contains("item") }
                    amountIdx = lower.indexOfFirst { it.contains("amount") || it.contains("total") || it.contains("sum") || it.contains("value") || it.contains("kiasi") }
                    debitIdx = lower.indexOfFirst { it.contains("debit") || it.contains("withdraw") || it.contains("outflow") || it == "dr" }
                    creditIdx = lower.indexOfFirst { it.contains("credit") || it.contains("deposit") || it.contains("inflow") || it == "cr" }
                    typeIdx = lower.indexOfFirst { it.contains("type") || it.contains("aina") }
                    currIdx = lower.indexOfFirst { it.contains("currency") || it.contains("curr") }
                    catIdx = lower.indexOfFirst { (it.contains("category") || it.contains("kundi") || it.contains("group")) && !it.contains("sub") }
                    subcatIdx = lower.indexOfFirst { it.contains("subcategory") || it.contains("sub-category") || it.contains("sub category") }
                    accIdx = lower.indexOfFirst { it.contains("account") || it.contains("bank") || it.contains("wallet") || it.contains("channel") || it.contains("akaunti") }

                    // If default positional
                    if (amountIdx < 0 && debitIdx < 0 && creditIdx < 0 && cells.size >= 5) {
                        dateIdx = 1
                        titleIdx = 2
                        typeIdx = 3
                        amountIdx = 4
                        currIdx = 5
                        catIdx = 6
                        subcatIdx = 7
                        accIdx = 8
                    }
                    return@forEach
                }

                // Data line
                val title = if (titleIdx in cells.indices) cells[titleIdx].trim() else "Imported Item"
                var amount = 0.0
                var inferredType = "EXPENSE"

                if (amountIdx in cells.indices) {
                    val rawAmount = cells[amountIdx].replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0
                    amount = kotlin.math.abs(rawAmount)
                    if (rawAmount < 0) inferredType = "EXPENSE"
                } else if (debitIdx in cells.indices || creditIdx in cells.indices) {
                    val crVal = if (creditIdx in cells.indices) cells[creditIdx].replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0 else 0.0
                    val drVal = if (debitIdx in cells.indices) cells[debitIdx].replace(Regex("[^0-9.-]"), "").toDoubleOrNull() ?: 0.0 else 0.0
                    if (crVal > 0.0) {
                        amount = crVal
                        inferredType = "INCOME"
                    } else if (drVal > 0.0) {
                        amount = drVal
                        inferredType = "EXPENSE"
                    }
                }

                if (amount <= 0.0) return@forEach

                val rawType = if (typeIdx in cells.indices) cells[typeIdx].uppercase(Locale.ROOT) else ""
                val type = when {
                    rawType.contains("INC") || rawType == "CREDIT" || rawType == "DEPOSIT" -> "INCOME"
                    rawType.contains("TRANS") -> "TRANSFER"
                    rawType.contains("EXP") || rawType == "DEBIT" -> "EXPENSE"
                    else -> inferredType
                }

                val currency = if (currIdx in cells.indices && cells[currIdx].isNotBlank()) cells[currIdx] else defaultCurrency

                var rawCategory = if (catIdx in cells.indices && cells[catIdx].isNotBlank()) cells[catIdx].trim() else ""
                var rawSubcat = if (subcatIdx in cells.indices) cells[subcatIdx].trim() else ""

                if (rawCategory.isNotBlank() && rawSubcat.isBlank()) {
                    when {
                        rawCategory.contains(" > ") -> {
                            val parts = rawCategory.split(" > ", limit = 2)
                            rawCategory = parts[0].trim()
                            rawSubcat = parts[1].trim()
                        }
                        rawCategory.contains(" / ") -> {
                            val parts = rawCategory.split(" / ", limit = 2)
                            rawCategory = parts[0].trim()
                            rawSubcat = parts[1].trim()
                        }
                        rawCategory.contains(" - ") -> {
                            val parts = rawCategory.split(" - ", limit = 2)
                            rawCategory = parts[0].trim()
                            rawSubcat = parts[1].trim()
                        }
                    }
                }

                val category = if (rawCategory.isNotBlank()) rawCategory else if (type == "INCOME") "Income" else "Other"
                val subcat = rawSubcat
                detectedCategories.add(category)
                if (subcat.isNotBlank()) {
                    val list = detectedSubcategoriesMap.getOrPut(category) { mutableListOf() }
                    if (!list.contains(subcat)) list.add(subcat)
                }

                val accName = if (accIdx in cells.indices) cells[accIdx].trim() else ""
                val dateMillis = if (dateIdx in cells.indices) parseDateToMillis(cells[dateIdx]) else System.currentTimeMillis()

                var accId: Long? = null
                if (accName.isNotBlank()) {
                    detectedAccounts.add(accName)
                    accId = accountLookup[accName.lowercase(Locale.ROOT)]?.id
                }
                itemAccountNames.add(accName)

                transactions.add(
                    TransactionEntity(
                        title = title,
                        amount = amount,
                        currency = currency,
                        type = type,
                        category = category,
                        subcategory = subcat,
                        dateMillis = dateMillis,
                        notes = "Imported from Excel Workbook ($fileName)",
                        rawSharedText = if (accName.isNotBlank()) "Account:$accName | $title" else "Imported Excel record: $title",
                        isAutoParsed = true,
                        fromAccountId = accId
                    )
                )
            }
        } catch (e: Exception) {
            warnings.add("Parsing error: ${e.localizedMessage}")
        }

        return ImportParseResult(
            transactions = transactions,
            fileName = fileName,
            totalLinesRead = transactions.size,
            detectedAccounts = detectedAccounts.toList(),
            detectedCategories = detectedCategories.toList(),
            warningMessages = warnings,
            itemAccountNames = itemAccountNames,
            detectedSubcategories = detectedSubcategoriesMap
        )
    }

    private fun unescapeXml(str: String): String {
        return str.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
    }

    private fun parseCsvRow(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '\"') {
                        current.append('\"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.setLength(0)
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString().trim())
        return result
    }

    private fun parseDateToMillis(dateStr: String): Long {
        val clean = dateStr.trim()
        if (clean.isBlank()) return System.currentTimeMillis()
        val epoch = clean.toLongOrNull()
        if (epoch != null && clean.length >= 10) {
            return if (epoch < 10_000_000_000L) epoch * 1000L else epoch
        }
        // Excel serial date number (e.g. 45123)
        val serialDays = clean.toDoubleOrNull()
        if (serialDays != null && serialDays in 20000.0..60000.0) {
            return ((serialDays - 25569.0) * 86400000.0).toLong()
        }
        val formatters = listOf(
            isoDateFormat,
            shortDateFormat,
            slashDateFormat,
            altSlashDateFormat,
            dashDateFormat,
            yearSlashDateFormat,
            dayMonYearFormat,
            monDayYearFormat
        )
        for (fmt in formatters) {
            val parsed = try {
                fmt.get()?.parse(clean)?.time
            } catch (_: Exception) {
                null
            }
            if (parsed != null) return parsed
        }
        return System.currentTimeMillis()
    }
}
