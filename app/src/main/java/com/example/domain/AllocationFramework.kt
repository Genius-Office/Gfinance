package com.example.domain

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class AllocationSegment(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val percentage: Double,
    val description: String = "",
    val colorHex: String = "#047857"
) {
    fun calculatedAmount(totalIncome: Double, currency: String = CurrencyService.baseCurrency.value): Double {
        val raw = totalIncome * (percentage / 100.0)
        return CurrencyService.approximateAmount(raw, currency)
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("name", name)
            put("percentage", percentage)
            put("description", description)
            put("colorHex", colorHex)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): AllocationSegment {
            return AllocationSegment(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Segment"),
                percentage = obj.optDouble("percentage", 0.0),
                description = obj.optString("description", ""),
                colorHex = obj.optString("colorHex", "#047857")
            )
        }
    }
}

data class AllocationStrategyFramework(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val segments: List<AllocationSegment>,
    val isCustom: Boolean = false
) {
    val totalPercentage: Double
        get() = segments.sumOf { it.percentage }

    val formulaString: String
        get() = segments.joinToString("/") { seg ->
            if (seg.percentage % 1.0 == 0.0) "${seg.percentage.toInt()}" else String.format(Locale.US, "%.1f", seg.percentage)
        }

    val summaryBreakdown: String
        get() = segments.joinToString(" • ") { seg ->
            val pctStr = if (seg.percentage % 1.0 == 0.0) "${seg.percentage.toInt()}" else String.format(Locale.US, "%.1f", seg.percentage)
            "$pctStr% ${seg.name}"
        }

    fun toJson(): JSONObject {
        val segsArray = JSONArray()
        segments.forEach { segsArray.put(it.toJson()) }
        return JSONObject().apply {
            put("id", id)
            put("name", name)
            put("description", description)
            put("isCustom", isCustom)
            put("segments", segsArray)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): AllocationStrategyFramework {
            val segsList = mutableListOf<AllocationSegment>()
            val segsArray = obj.optJSONArray("segments")
            if (segsArray != null) {
                for (i in 0 until segsArray.length()) {
                    segsList.add(AllocationSegment.fromJson(segsArray.getJSONObject(i)))
                }
            }
            return AllocationStrategyFramework(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Custom Framework"),
                description = obj.optString("description", ""),
                segments = segsList,
                isCustom = obj.optBoolean("isCustom", false)
            )
        }

        fun encodeList(list: List<AllocationStrategyFramework>): String {
            val array = JSONArray()
            list.forEach { array.put(it.toJson()) }
            return array.toString()
        }

        fun decodeList(jsonStr: String?): List<AllocationStrategyFramework> {
            if (jsonStr.isNullOrBlank()) return defaultFrameworks()
            return try {
                val array = JSONArray(jsonStr)
                val list = mutableListOf<AllocationStrategyFramework>()
                for (i in 0 until array.length()) {
                    list.add(fromJson(array.getJSONObject(i)))
                }
                // Prune obsolete default frameworks (70/20/10 and 60/20/20) per v1.6 requirements
                list.removeAll { it.id == "rule_70_20_10" || it.id == "rule_60_20_20" }
                if (list.isEmpty()) defaultFrameworks() else list
            } catch (e: Exception) {
                defaultFrameworks()
            }
        }

        fun defaultFrameworks(): List<AllocationStrategyFramework> = listOf(
            AllocationStrategyFramework(
                id = "rule_tz_80_10_10",
                name = "80/10/10 Starter Plan",
                description = "Practical Tanzanian starter allocation: 80% needs, 10% family, giving & personal, 10% savings.",
                segments = listOf(
                    AllocationSegment(
                        id = "seg_80_needs",
                        name = "Needs (Mahitaji)",
                        percentage = 80.0,
                        description = "Food & beverages, rent, transport, LUKU/water/gas, airtime & internet, health",
                        colorHex = "#047857"
                    ),
                    AllocationSegment(
                        id = "seg_10_family_giving_personal",
                        name = "Family, Giving & Personal",
                        percentage = 10.0,
                        description = "Family & friends support, offerings/sadaka, and personal care",
                        colorHex = "#1E3A8A"
                    ),
                    AllocationSegment(
                        id = "seg_10_savings",
                        name = "Savings & Investment (Akiba)",
                        percentage = 10.0,
                        description = "Emergency fund (Savings), Kibubu, UTT, DSE, and Mgodi transfers",
                        colorHex = "#D97706"
                    )
                ),
                isCustom = false
            ),
            AllocationStrategyFramework(
                id = "rule_50_30_20",
                name = "50/30/20 Rule",
                description = "Classic balanced rule for essential needs, discretionary spending, and future wealth.",
                segments = listOf(
                    AllocationSegment(
                        id = "seg_50_needs",
                        name = "Daily & Essential Needs",
                        percentage = 50.0,
                        description = "Housing, groceries, utility bills, transportation & minimum debt payments",
                        colorHex = "#047857"
                    ),
                    AllocationSegment(
                        id = "seg_30_wants",
                        name = "Lifestyle & Discretionary Wants",
                        percentage = 30.0,
                        description = "Dining out, entertainment, shopping, vacations, recreation & personal hobbies",
                        colorHex = "#1E3A8A"
                    ),
                    AllocationSegment(
                        id = "seg_20_savings",
                        name = "Savings & Investment Milestones",
                        percentage = 20.0,
                        description = "Emergency reserve vault, stock market DCA, retirement & long-term capital",
                        colorHex = "#D97706"
                    )
                ),
                isCustom = false
            ),
            AllocationStrategyFramework(
                id = "rule_50_20_20_10",
                name = "50/20/20/10 Four-Pillar Plan",
                description = "Expanded 4-segment framework allocating for essentials, personal lifestyle, wealth creation, and giving/growth.",
                segments = listOf(
                    AllocationSegment(
                        id = "seg_4p_needs",
                        name = "Daily & Essential Needs",
                        percentage = 50.0,
                        description = "Rent/mortgage, utilities, essential groceries, commute & core living bills",
                        colorHex = "#047857"
                    ),
                    AllocationSegment(
                        id = "seg_4p_wants",
                        name = "Lifestyle & Discretionary",
                        percentage = 20.0,
                        description = "Dining, leisure, guilt-free personal spending & entertainment",
                        colorHex = "#1E3A8A"
                    ),
                    AllocationSegment(
                        id = "seg_4p_savings",
                        name = "Savings & Investments",
                        percentage = 20.0,
                        description = "Emergency cash cushion, compounding assets & debt retirement",
                        colorHex = "#D97706"
                    ),
                    AllocationSegment(
                        id = "seg_4p_growth",
                        name = "Giving, Education & Growth",
                        percentage = 10.0,
                        description = "Charitable tithes, family support, books, certifications & personal development",
                        colorHex = "#7C3AED"
                    )
                ),
                isCustom = false
            )
        )
    }
}
