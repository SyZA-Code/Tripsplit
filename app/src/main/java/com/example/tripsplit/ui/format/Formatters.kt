package com.example.tripsplit.ui.format

import com.example.tripsplit.domain.model.Money
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

/** Formats money for display with the currency's symbol and correct decimals ("€45.00", "¥4,500"). */
fun Money.format(locale: Locale = Locale.getDefault()): String {
    val formatter = NumberFormat.getCurrencyInstance(locale).apply {
        runCatching { currency = Currency.getInstance(this@format.currency.value) }
        minimumFractionDigits = this@format.currency.fractionDigits
        maximumFractionDigits = this@format.currency.fractionDigits
    }
    return formatter.format(toMajor())
}

/** Short date like "Dec 20". */
fun formatShortDate(epochMillis: Long, zone: ZoneId, locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofPattern("MMM d", locale).withZone(zone).format(Instant.ofEpochMilli(epochMillis))

/** Date and time like "Dec 20, 14:05". */
fun formatDateTime(epochMillis: Long, zone: ZoneId, locale: Locale = Locale.getDefault()): String =
    DateTimeFormatter.ofPattern("MMM d, HH:mm", locale).withZone(zone).format(Instant.ofEpochMilli(epochMillis))
