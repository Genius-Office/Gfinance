package com.example.domain

import android.content.Context
import android.content.SharedPreferences
import com.example.domain.backup.NetworkClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale

data class CurrencyRate(
    val code: String,
    val name: String,
    val symbol: String,
    val rateAgainstUSD: Double // e.g. 1 USD = rateAgainstUSD of this currency
)

object CurrencyService {
    private const val PREFS_NAME = "gfinance_currency_prefs"
    private const val KEY_BASE_CURRENCY = "base_currency"
    private const val KEY_LAST_SYNCED = "last_synced_timestamp"
    private const val KEY_CACHED_RATES_JSON = "cached_rates_json"
    private const val LIVE_RATES_URL = "https://open.er-api.com/v6/latest/USD"

    private val zeroDecimalCurrencies = setOf("TZS", "UGX", "RWF", "JPY", "KRW")

    private val defaultRates = listOf(
        CurrencyRate("TZS", "Tanzanian Shilling", "TZS ", 2650.0),
        CurrencyRate("USD", "US Dollar", "$", 1.0),
        CurrencyRate("EUR", "Euro", "€", 0.92),
        CurrencyRate("GBP", "British Pound", "£", 0.78),
        CurrencyRate("KES", "Kenyan Shilling", "KES ", 129.5),
        CurrencyRate("UGX", "Ugandan Shilling", "UGX ", 3720.0),
        CurrencyRate("RWF", "Rwandan Franc", "RWF ", 1380.0),
        CurrencyRate("CAD", "Canadian Dollar", "CA$", 1.37),
        CurrencyRate("AUD", "Australian Dollar", "AU$", 1.51),
        CurrencyRate("INR", "Indian Rupee", "₹", 83.5),
        CurrencyRate("NGN", "Nigerian Naira", "₦", 1480.0),
        CurrencyRate("ZAR", "South African Rand", "R ", 18.2),
        CurrencyRate("JPY", "Japanese Yen", "¥", 152.4),
        CurrencyRate("CHF", "Swiss Franc", "CHF ", 0.89)
    )

    private val httpClient = NetworkClient.newClient(
        connectTimeoutSec = 10,
        readTimeoutSec = 15,
        writeTimeoutSec = 15
    )

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initLock = Any()

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _rates = MutableStateFlow(defaultRates)
    val rates: StateFlow<List<CurrencyRate>> = _rates.asStateFlow()

    private val _baseCurrency = MutableStateFlow("TZS")
    val baseCurrency: StateFlow<String> = _baseCurrency.asStateFlow()

    private val _lastSyncedMillis = MutableStateFlow(0L)
    val lastSyncedMillis: StateFlow<Long> = _lastSyncedMillis.asStateFlow()
    val lastSyncedTimestamp: StateFlow<Long> = _lastSyncedMillis.asStateFlow()

    fun initialize(context: Context) {
        if (prefs != null) return
        synchronized(initLock) {
            if (prefs != null) return
            val appCtx = context.applicationContext ?: context
            val sharedPrefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sharedPrefs

            val savedBase = sharedPrefs.getString(KEY_BASE_CURRENCY, null)
            if (!savedBase.isNullOrBlank()) {
                _baseCurrency.value = savedBase.uppercase(Locale.US)
            }

            val savedTimestamp = sharedPrefs.getLong(KEY_LAST_SYNCED, 0L)
            if (savedTimestamp > 0L) {
                _lastSyncedMillis.value = savedTimestamp
            }

            val cachedRatesJson = sharedPrefs.getString(KEY_CACHED_RATES_JSON, null)
            if (!cachedRatesJson.isNullOrBlank()) {
                applyCachedRatesJson(cachedRatesJson)
            }
        }
    }

    fun setBaseCurrency(code: String) {
        val normalized = code.trim().uppercase(Locale.US).ifBlank { "TZS" }
        _baseCurrency.value = normalized
        prefs?.edit()?.putString(KEY_BASE_CURRENCY, normalized)?.apply()
    }

    fun isTshCurrency(code: String): Boolean {
        return code.equals("TZS", ignoreCase = true) || code.equals("TSH", ignoreCase = true)
    }

    fun approximateAmount(amount: Double, currency: String): Double {
        if (isTshCurrency(currency)) {
            // Approximate into hundreds (e.g. 1,022 -> 1,000; 1,078 -> 1,100)
            return Math.round(amount / 100.0) * 100.0
        }
        return amount
    }

    fun formatDisplayAmount(amount: Double, currency: String, withSuffixSlashEquals: Boolean = false): String {
        val rounded = approximateAmount(amount, currency)
        val suffix = if (withSuffixSlashEquals) "/=" else ""
        return if (isTshCurrency(currency)) {
            String.format(Locale.US, "%,.0f", rounded) + suffix
        } else {
            String.format(Locale.US, "%,.2f", rounded) + suffix
        }
    }

    fun getSymbol(code: String): String {
        val upper = code.trim().uppercase(Locale.US)
        return when (upper) {
            "TZS", "TSH" -> "TZS "
            "USD" -> "$"
            "EUR" -> "€"
            "GBP" -> "£"
            "KES", "KSH" -> "KES "
            "UGX", "USH" -> "UGX "
            "RWF" -> "RWF "
            "CAD" -> "CA$"
            "AUD" -> "AU$"
            "INR" -> "₹"
            "NGN" -> "₦"
            "ZAR" -> "R "
            "JPY" -> "¥"
            "CHF" -> "CHF "
            "KRW" -> "₩"
            else -> {
                _rates.value.find { it.code.equals(upper, ignoreCase = true) }?.symbol
                    ?: if (upper.isNotBlank()) "$upper " else ""
            }
        }
    }

    fun format(
        amount: Double,
        currencyCode: String = baseCurrency.value,
        decimals: Int = if (currencyCode.uppercase(Locale.US) in zeroDecimalCurrencies) 0 else 2
    ): String {
        val symbol = getSymbol(currencyCode)
        val isNegative = amount < 0.0
        val absAmount = kotlin.math.abs(amount)
        val formattedNumber = String.format(Locale.US, "%,.${decimals.coerceAtLeast(0)}f", absAmount)
        return if (isNegative) "-$symbol$formattedNumber" else "$symbol$formattedNumber"
    }

    fun convert(amount: Double, fromCurrency: String, toCurrency: String): Double {
        if (amount.isNaN() || amount.isInfinite()) return amount
        if (fromCurrency.equals(toCurrency, ignoreCase = true)) return amount
        val fromRate = _rates.value.find { it.code.equals(fromCurrency, ignoreCase = true) }?.rateAgainstUSD ?: 1.0
        val toRate = _rates.value.find { it.code.equals(toCurrency, ignoreCase = true) }?.rateAgainstUSD ?: 1.0

        if (fromRate <= 0.0 || toRate <= 0.0) return amount
        val amountInUSD = amount / fromRate
        return amountInUSD * toRate
    }

    fun syncRates(onSuccess: (String) -> Unit) {
        ioScope.launch {
            val message = fetchLiveRatesInternal()
            withContext(Dispatchers.Main) {
                onSuccess(message)
            }
        }
    }

    suspend fun syncRatesSuspend(): Boolean = withContext(Dispatchers.IO) {
        val prev = _lastSyncedMillis.value
        fetchLiveRatesInternal()
        _lastSyncedMillis.value > prev
    }

    private fun fetchLiveRatesInternal(): String {
        return try {
            val request = Request.Builder()
                .url(LIVE_RATES_URL)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return "Offline — using cached exchange rates (HTTP ${response.code})."
                }
                val bodyStr = response.body?.string()
                if (bodyStr.isNullOrBlank()) {
                    return "Offline — empty exchange rate response, keeping cached rates."
                }

                val root = JSONObject(bodyStr)
                val ratesJson = root.optJSONObject("rates")
                    ?: return "Unable to parse live rates — keeping cached rates."

                val updated = _rates.value.map { rate ->
                    if (rate.code == "USD") {
                        rate.copy(rateAgainstUSD = 1.0)
                    } else {
                        val liveVal = ratesJson.optDouble(rate.code, Double.NaN)
                        if (!liveVal.isNaN() && liveVal > 0.0) {
                            rate.copy(rateAgainstUSD = Math.round(liveVal * 100.0) / 100.0)
                        } else {
                            rate
                        }
                    }
                }

                val now = System.currentTimeMillis()
                _rates.value = updated
                _lastSyncedMillis.value = now

                val cacheObj = JSONObject()
                updated.forEach { cacheObj.put(it.code, it.rateAgainstUSD) }
                prefs?.edit()
                    ?.putLong(KEY_LAST_SYNCED, now)
                    ?.putString(KEY_CACHED_RATES_JSON, cacheObj.toString())
                    ?.apply()

                "Live exchange rates synced successfully!"
            }
        } catch (_: Exception) {
            "Offline — unable to reach exchange rate server. Using cached rates."
        }
    }

    private fun applyCachedRatesJson(jsonStr: String) {
        try {
            val obj = JSONObject(jsonStr)
            val restored = _rates.value.map { rate ->
                val savedVal = obj.optDouble(rate.code, Double.NaN)
                if (!savedVal.isNaN() && savedVal > 0.0) {
                    rate.copy(rateAgainstUSD = savedVal)
                } else {
                    rate
                }
            }
            _rates.value = restored
        } catch (_: Exception) {
            // Keep default rates if cached JSON is malformed
        }
    }
}
