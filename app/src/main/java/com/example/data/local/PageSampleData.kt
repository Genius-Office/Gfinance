package com.example.data.local

import java.util.Calendar

object PageSampleData {

    fun getDefaultAccounts(): List<AccountEntity> {
        return listOf(
            AccountEntity(
                name = "Cash Daily",
                type = "CASH",
                group = "In hand",
                currency = "TZS",
                initialBalance = 22900.0,
                currentBalance = 22900.0,
                colorHex = "#10B981"
            ),
            AccountEntity(
                name = "God's account",
                type = "SAVINGS",
                group = "buz & savings ✨📠",
                currency = "TZS",
                initialBalance = 0.0,
                currentBalance = 0.0,
                colorHex = "#F59E0B"
            ),
            AccountEntity(
                name = "Airtel Money - Personal Goals",
                type = "CHECKING",
                group = "Network 💰",
                currency = "TZS",
                initialBalance = 0.0,
                currentBalance = 0.0,
                colorHex = "#DC2626"
            ),
            AccountEntity(
                name = "Doctor Sales _ Airtel Lipa",
                type = "CHECKING",
                group = "Network 💰",
                currency = "TZS",
                initialBalance = 0.0,
                currentBalance = 0.0,
                colorHex = "#EF4444"
            ),
            AccountEntity(
                name = "M-PESA",
                type = "CHECKING",
                group = "Network 💰",
                currency = "TZS",
                initialBalance = 24203.0,
                currentBalance = 24203.0,
                colorHex = "#047857"
            ),
            AccountEntity(
                name = "Doctor Sales [Lipa] _Vd",
                type = "CHECKING",
                group = "Network 💰",
                currency = "TZS",
                initialBalance = 0.0,
                currentBalance = 0.0,
                colorHex = "#F59E0B"
            ),
            AccountEntity(
                name = "M-Pawa - Godly Savings",
                type = "SAVINGS",
                group = "Network 💰",
                currency = "TZS",
                initialBalance = 148800.0,
                currentBalance = 148800.0,
                colorHex = "#10B981"
            ),
            AccountEntity(
                name = "MGODI - Tempo Savings",
                type = "SAVINGS",
                group = "Network 💰",
                currency = "TZS",
                initialBalance = 0.0,
                currentBalance = 0.0,
                colorHex = "#6366F1"
            ),
            AccountEntity(
                name = "HaloPesa - Utilities Fund",
                type = "CHECKING",
                group = "Network 💰",
                currency = "TZS",
                initialBalance = 200.0,
                currentBalance = 200.0,
                colorHex = "#F97316"
            ),
            AccountEntity(
                name = "Mixx by Yas! - Emergency Fund",
                type = "SAVINGS",
                group = "Network 💰",
                currency = "TZS",
                initialBalance = 0.0,
                currentBalance = 0.0,
                colorHex = "#8B5CF6"
            ),
            AccountEntity(
                name = "Crdb Per_Scholar acc.",
                type = "SAVINGS",
                group = "Banks",
                currency = "TZS",
                initialBalance = 6700.0,
                currentBalance = 6700.0,
                colorHex = "#1E3A8A"
            ),
            AccountEntity(
                name = "Nmb Chap acc",
                type = "CHECKING",
                group = "Banks",
                currency = "TZS",
                initialBalance = 0.0,
                currentBalance = 0.0,
                colorHex = "#2563EB"
            ),
            AccountEntity(
                name = "Savings Acc",
                type = "SAVINGS",
                group = "Savings / Investments",
                currency = "TZS",
                initialBalance = 26000.0,
                currentBalance = 26000.0,
                colorHex = "#059669"
            ),
            AccountEntity(
                name = "KIBUBU CHA MALENGO",
                type = "SAVINGS",
                group = "Savings / Investments",
                currency = "TZS",
                initialBalance = 257000.0,
                currentBalance = 257000.0,
                colorHex = "#D97706"
            ),
            AccountEntity(
                name = "Azam Pesa - Goal Savings",
                type = "SAVINGS",
                group = "Savings / Investments",
                currency = "TZS",
                initialBalance = 26000.0,
                currentBalance = 26000.0,
                colorHex = "#0284C7"
            ),
            AccountEntity(
                name = "Corporate Credit / Loan",
                type = "CREDIT",
                group = "Liabilities",
                currency = "TZS",
                initialBalance = 0.0,
                currentBalance = 0.0,
                colorHex = "#DC2626"
            )
        )
    }

    private fun dateOf(year: Int, month0Indexed: Int, day: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(year, month0Indexed, day, 12, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun getSampleTransactions(): List<TransactionEntity> {
        val list = mutableListOf<TransactionEntity>()

        // ------------------ September 2026 (Month 8 in 0-indexed) ------------------
        // Income = 599,000/=
        list.add(
            TransactionEntity(
                title = "Primary Consulting Revenue & Remittance",
                amount = 599000.0,
                currency = "TZS",
                type = "INCOME",
                category = "Revenue",
                subcategory = "Consulting Remittance",
                dateMillis = dateOf(2026, 8, 1),
                notes = "Deposit to HaloPesa / M-PESA accounts"
            )
        )

        // HaloPesa specific statement entries: Deposit: 62,000 | Withdrawal: 65,500 | Balance: 95,800
        // Sept 20
        list.add(
            TransactionEntity(
                title = "Branding 26: Systems",
                amount = 13000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Godly staffs",
                subcategory = "Sunday Service",
                dateMillis = dateOf(2026, 8, 20),
                notes = "God's account"
            )
        )

        // Sept 19
        list.add(
            TransactionEntity(
                title = "Bundles (Airtime & Internet)",
                amount = 1000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Bundles (Airtime & Internet)",
                subcategory = "Airtime",
                dateMillis = dateOf(2026, 8, 19),
                notes = "HaloPesa Daily Expenses (Balance 95,800)"
            )
        )
        list.add(
            TransactionEntity(
                title = "Branding 26: Systems Utilities Savings",
                amount = 5000.0,
                currency = "TZS",
                type = "TRANSFER",
                category = "Transfers",
                subcategory = "Internal Transfer",
                dateMillis = dateOf(2026, 8, 19),
                notes = "M-PESA → HaloPesa - Utilities Fund"
            )
        )

        // Sept 18
        list.add(
            TransactionEntity(
                title = "Branding 26: Systems",
                amount = 20000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Godly staffs",
                subcategory = "Evening Glory",
                dateMillis = dateOf(2026, 8, 18),
                notes = "Received a revelation from God"
            )
        )
        list.add(
            TransactionEntity(
                title = "Branding 26: Systems",
                amount = 5000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Godly staffs",
                subcategory = "Evening Glory",
                dateMillis = dateOf(2026, 8, 18),
                notes = "Cash Daily"
            )
        )

        // Sept 17
        list.add(
            TransactionEntity(
                title = "Branding 26: Systems Utilities Savings",
                amount = 20000.0,
                currency = "TZS",
                type = "TRANSFER",
                category = "Transfers",
                subcategory = "Savings",
                dateMillis = dateOf(2026, 8, 17),
                notes = "M-PESA → HaloPesa - Utilities Fund"
            )
        )

        // Sept 14
        list.add(
            TransactionEntity(
                title = "Transportation",
                amount = 1500.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Transportation",
                subcategory = "College & Workplace",
                dateMillis = dateOf(2026, 8, 14),
                notes = "HaloPesa Daily Expenses"
            )
        )

        // Sept 11
        list.add(
            TransactionEntity(
                title = "Home Staffs",
                amount = 10000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Home Staffs",
                subcategory = "Electricity & Utility",
                dateMillis = dateOf(2026, 8, 11),
                notes = "HaloPesa Monthly Bill Payment"
            )
        )

        // Sept 10
        list.add(
            TransactionEntity(
                title = "Bundles (Airtime & Internet)",
                amount = 500.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Bundles (Airtime & Internet)",
                subcategory = "Internet Data",
                dateMillis = dateOf(2026, 8, 10),
                notes = "HaloPesa Utilities Fund"
            )
        )
        list.add(
            TransactionEntity(
                title = "Transaction Costs",
                amount = 1500.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Other",
                subcategory = "Transaction Fee",
                dateMillis = dateOf(2026, 8, 10),
                notes = "HaloPesa Daily Expenses"
            )
        )

        // Sept 8 - Additional breakdown items to match Page 1 totals exactly:
        // Godly staffs: 127,500 total (already have 13,000 + 20,000 + 5,000 = 38,000)
        // Need Offering 41,500, Evening Glory remaining 20,000, Sunday Service remaining 25,000, In need 3,000
        list.add(
            TransactionEntity(
                title = "Sunday Offering & Tithes",
                amount = 41500.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Godly staffs",
                subcategory = "Offering",
                dateMillis = dateOf(2026, 8, 7),
                notes = "Sanctuary Church Offering"
            )
        )
        list.add(
            TransactionEntity(
                title = "Evening Glory Sanctuary Prayer",
                amount = 20000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Godly staffs",
                subcategory = "Evening Glory",
                dateMillis = dateOf(2026, 8, 6),
                notes = "Worship and altar offering"
            )
        )
        list.add(
            TransactionEntity(
                title = "Sunday Service Contribution",
                amount = 25000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Godly staffs",
                subcategory = "Sunday Service",
                dateMillis = dateOf(2026, 8, 5),
                notes = "Main service partnership"
            )
        )
        list.add(
            TransactionEntity(
                title = "Charity for Brother in Need",
                amount = 3000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Godly staffs",
                subcategory = "In need",
                dateMillis = dateOf(2026, 8, 4),
                notes = "Support for brother in fellowship"
            )
        )

        // Food and beverage: 128,500/=
        list.add(
            TransactionEntity(
                title = "Weekly Fresh Market & Groceries",
                amount = 88500.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food and beverage",
                subcategory = "Groceries",
                dateMillis = dateOf(2026, 8, 12),
                notes = "Vegetables, grains and supplies"
            )
        )
        list.add(
            TransactionEntity(
                title = "Lunch & Dining",
                amount = 40000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Food and beverage",
                subcategory = "Dining Out",
                dateMillis = dateOf(2026, 8, 15),
                notes = "Meals during field work"
            )
        )

        // Transportation: 83,600/= (already have 1,500)
        list.add(
            TransactionEntity(
                title = "Vehicle Fuel & Commute",
                amount = 82100.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Transportation",
                subcategory = "Fuel & Commute",
                dateMillis = dateOf(2026, 8, 13),
                notes = "Monthly commute and transit card"
            )
        )

        // Bundles (Airtime & Internet): 67,600/= (already have 1,000 + 500 = 1,500)
        list.add(
            TransactionEntity(
                title = "Monthly Fiber & 4G Internet Bundle",
                amount = 66100.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Bundles (Airtime & Internet)",
                subcategory = "Monthly Package",
                dateMillis = dateOf(2026, 8, 3),
                notes = "Workstation internet connection"
            )
        )

        // Entertainment: 60,000/=
        list.add(
            TransactionEntity(
                title = "Recreation & Movie Night",
                amount = 60000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Entertainment",
                subcategory = "Leisure",
                dateMillis = dateOf(2026, 8, 16),
                notes = "Weekend recreation"
            )
        )

        // Corporate Loan Payment: 49,000/=
        list.add(
            TransactionEntity(
                title = "Corporate Loan Monthly Amortization",
                amount = 49000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Corporate Loan Payment",
                subcategory = "Loan Repayment",
                dateMillis = dateOf(2026, 8, 2),
                notes = "Scheduled loan installment"
            )
        )

        // Home Staffs: 17,000/= (already have 10,000)
        list.add(
            TransactionEntity(
                title = "Home Maintenance Assistant",
                amount = 7000.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Home Staffs",
                subcategory = "Domestic Help",
                dateMillis = dateOf(2026, 8, 9),
                notes = "Domestic assistance stipend"
            )
        )

        // Other: 16,700/= (already have 1,500)
        list.add(
            TransactionEntity(
                title = "Miscellaneous Operational Items",
                amount = 15200.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Other",
                subcategory = "General",
                dateMillis = dateOf(2026, 8, 21),
                notes = "Incidentals"
            )
        )

        // Personal Development: 13,200/=
        list.add(
            TransactionEntity(
                title = "Educational Book & Skills Course",
                amount = 13200.0,
                currency = "TZS",
                type = "EXPENSE",
                category = "Personal Development",
                subcategory = "Books & Learning",
                dateMillis = dateOf(2026, 8, 22),
                notes = "Mastery and financial books"
            )
        )

        // ------------------ Previous Months (Feb - Aug 2026) for Charts ------------------
        // August 2026: Inc 2,007,000 / Exp 1,252,900 / Godly staffs: 480,000
        list.add(TransactionEntity(title = "August Consulting Income", amount = 2007000.0, currency = "TZS", type = "INCOME", category = "Revenue", dateMillis = dateOf(2026, 7, 1)))
        list.add(TransactionEntity(title = "August Godly Staffs Devotion", amount = 480000.0, currency = "TZS", type = "EXPENSE", category = "Godly staffs", subcategory = "Offering", dateMillis = dateOf(2026, 7, 10)))
        list.add(TransactionEntity(title = "August General Expenses", amount = 772900.0, currency = "TZS", type = "EXPENSE", category = "Food and beverage", dateMillis = dateOf(2026, 7, 15)))

        // July 2026: Inc 4,043,000 / Exp 1,010,600 / Godly staffs: 280,000
        list.add(TransactionEntity(title = "July Major Project Payout", amount = 4043000.0, currency = "TZS", type = "INCOME", category = "Revenue", dateMillis = dateOf(2026, 6, 1)))
        list.add(TransactionEntity(title = "July Godly Staffs Seed", amount = 280000.0, currency = "TZS", type = "EXPENSE", category = "Godly staffs", subcategory = "Offering", dateMillis = dateOf(2026, 6, 12)))
        list.add(TransactionEntity(title = "July Living Expenses", amount = 730600.0, currency = "TZS", type = "EXPENSE", category = "Transportation", dateMillis = dateOf(2026, 6, 18)))

        // June 2026: Inc 1,785,000 / Exp 2,315,000 / Godly staffs: 900,000
        list.add(TransactionEntity(title = "June Revenue", amount = 1785000.0, currency = "TZS", type = "INCOME", category = "Revenue", dateMillis = dateOf(2026, 5, 1)))
        list.add(TransactionEntity(title = "June Conference Godly Staffs", amount = 900000.0, currency = "TZS", type = "EXPENSE", category = "Godly staffs", subcategory = "Offering", dateMillis = dateOf(2026, 5, 15)))
        list.add(TransactionEntity(title = "June Project Equipment", amount = 1415000.0, currency = "TZS", type = "EXPENSE", category = "Other", dateMillis = dateOf(2026, 5, 20)))

        // May 2026: Inc 1,350,000 / Exp 1,191,200 / Godly staffs: 200,000
        list.add(TransactionEntity(title = "May Revenue", amount = 1350000.0, currency = "TZS", type = "INCOME", category = "Revenue", dateMillis = dateOf(2026, 4, 1)))
        list.add(TransactionEntity(title = "May Godly Fellowship", amount = 200000.0, currency = "TZS", type = "EXPENSE", category = "Godly staffs", subcategory = "Sunday Service", dateMillis = dateOf(2026, 4, 11)))
        list.add(TransactionEntity(title = "May Operational Bills", amount = 991200.0, currency = "TZS", type = "EXPENSE", category = "Food and beverage", dateMillis = dateOf(2026, 4, 18)))

        // April 2026: Inc 1,468,000 / Exp 1,287,400 / Godly staffs: 120,000
        list.add(TransactionEntity(title = "April Revenue", amount = 1468000.0, currency = "TZS", type = "INCOME", category = "Revenue", dateMillis = dateOf(2026, 3, 1)))
        list.add(TransactionEntity(title = "April Godly Staffs Support", amount = 120000.0, currency = "TZS", type = "EXPENSE", category = "Godly staffs", subcategory = "Offering", dateMillis = dateOf(2026, 3, 14)))
        list.add(TransactionEntity(title = "April Living Costs", amount = 1167400.0, currency = "TZS", type = "EXPENSE", category = "Bundles (Airtime & Internet)", dateMillis = dateOf(2026, 3, 20)))

        // March 2026: Godly staffs: 250,000
        list.add(TransactionEntity(title = "March Fellowship Support", amount = 250000.0, currency = "TZS", type = "EXPENSE", category = "Godly staffs", subcategory = "Offering", dateMillis = dateOf(2026, 2, 15)))

        return list
    }
}
