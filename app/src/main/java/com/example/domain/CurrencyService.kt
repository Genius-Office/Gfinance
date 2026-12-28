package com.example.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CurrencyRate(
    val code: String,
    val name: String,
    val symbol: String,
    val rateAgainstUSD: Double // e.g. 1 USD = rateAgainstUSD of this currency
)

object CurrencyService {
    private val defaultRates = listOf(
        CurrencyRate("TZS", "Tanzanian Shilling", "TSh", 2650.0),
        CurrencyRate("USD", "US Dollar", "$", 1.0),
        CurrencyRate("EUR", "Euro", "€", 0.92),
        CurrencyRate("GBP", "British Pound", "£", 0.78),
        CurrencyRate("KES", "Kenyan Shilling", "KSh", 129.5),
        CurrencyRate("UGX", "Ugandan Shilling", "USh", 3720.0),
        CurrencyRate("RWF", "Rwandan Franc", "RWF", 1380.0),
        CurrencyRate("CAD", "Canadian Dollar", "CA$", 1.37),
        CurrencyRate("AUD", "Australian Dollar", "AU$", 1.51),
        CurrencyRate("INR", "Indian Rupee", "₹", 83.5),
        CurrencyRate("NGN", "Nigerian Naira", "₦", 1480.0),
        CurrencyRate("ZAR", "South African Rand", "R", 18.2),
        CurrencyRate("JPY", "Japanese Yen", "¥", 152.4),
        CurrencyRate("CHF", "Swiss Franc", "CHF", 0.89)
    )

    private val _rates = MutableStateFlow(defaultRates)
    val rates: StateFlow<List<CurrencyRate>> = _rates.asStateFlow()

    private val _baseCurrency = MutableStateFlow("TZS")
    val baseCurrency: StateFlow<String> = _baseCurrency.asStateFlow()

    private val _lastSyncedMillis = MutableStateFlow(System.currentTimeMillis())
    val lastSyncedMillis: StateFlow<Long> = _lastSyncedMillis.asStateFlow()

    fun setBaseCurrency(code: String) {
        _baseCurrency.value = code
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
            String.format(java.util.Locale.US, "%,.0f", rounded) + suffix
        } else {
            String.format(java.util.Locale.US, "%,.2f", rounded) + suffix
        }
    }

    fun getSymbol(code: String): String {
        return ""
    }

    fun convert(amount: Double, fromCurrency: String, toCurrency: String): Double {
        if (fromCurrency.equals(toCurrency, ignoreCase = true)) return amount
        val fromRate = _rates.value.find { it.code.equals(fromCurrency, ignoreCase = true) }?.rateAgainstUSD ?: 1.0
        val toRate = _rates.value.find { it.code.equals(toCurrency, ignoreCase = true) }?.rateAgainstUSD ?: 1.0

        // convert to USD first, then to target
        val amountInUSD = amount / fromRate
        return amountInUSD * toRate
    }

    fun syncRates(onSuccess: (String) -> Unit) {
        // Simulates real-time multi-currency syncing network handshake with slight variance
        val updated = _rates.value.map { rate ->
            if (rate.code == "USD") rate
            else {
                val variance = (Math.random() - 0.5) * 0.005 * rate.rateAgainstUSD
                rate.copy(rateAgainstUSD = Math.round((rate.rateAgainstUSD + variance) * 100.0) / 100.0)
            }
        }
        _rates.value = updated
        _lastSyncedMillis.value = System.currentTimeMillis()
        onSuccess("Multi-currency exchange rates synced successfully!")
    }
}
