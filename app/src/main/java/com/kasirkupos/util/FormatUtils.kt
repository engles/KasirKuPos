package com.kasirkupos.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val idLocale = Locale("in", "ID")
private val currencyFormat = NumberFormat.getNumberInstance(idLocale)

fun formatRupiah(amount: Long): String {
    val prefix = if (amount < 0) "-Rp " else "Rp "
    return prefix + currencyFormat.format(kotlin.math.abs(amount))
}

fun formatDateTime(timestamp: Long): String {
    if (timestamp <= 0L) return "-"
    return SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale).format(Date(timestamp))
}

fun formatReceiptFooterTimestamp(timestamp: Long): String {
    val effective = if (timestamp > 0L) timestamp else System.currentTimeMillis()
    return "Di Cetak: ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(effective))}"
}

fun formatDateOnly(timestamp: Long): String {
    if (timestamp <= 0L) return "-"
    return SimpleDateFormat("dd MMM yyyy", idLocale).format(Date(timestamp))
}

fun formatDayKey(timestamp: Long): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestamp))
}

fun formatMonthKey(timestamp: Long): String {
    return SimpleDateFormat("yyyy-MM", Locale.US).format(Date(timestamp))
}

fun formatYearKey(timestamp: Long): String {
    return SimpleDateFormat("yyyy", Locale.US).format(Date(timestamp))
}

fun normalizePhoneForWhatsApp(rawPhone: String): String {
    val digits = rawPhone.filter { it.isDigit() }
    if (digits.isEmpty()) return ""
    return when {
        digits.startsWith("0") -> "62" + digits.drop(1)
        digits.startsWith("8") -> "62$digits"
        else -> digits
    }
}
