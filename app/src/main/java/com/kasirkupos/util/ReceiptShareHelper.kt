package com.kasirkupos.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.kasirkupos.data.local.SaleEntity
import com.kasirkupos.data.local.SaleItemEntity
import com.kasirkupos.data.local.StoreSettingsEntity
import java.io.File

object ReceiptShareHelper {

    fun formatReceiptText(
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ): String = buildString {
        appendLine("*${settings.storeName}*")
        if (settings.tagline.isNotBlank()) appendLine(settings.tagline)
        if (settings.address.isNotBlank()) appendLine("${settings.address}, ${settings.city}")
        if (settings.phone.isNotBlank()) appendLine("Telp: ${settings.phone}")
        appendLine("--------------------------------")
        appendLine("No. Nota    : ${sale.invoiceNo}")
        appendLine("Tanggal     : ${formatDateTime(sale.timestamp)}")
        appendLine("Kasir       : ${sale.operatorName}")
        appendLine("Pelanggan   : ${sale.customerName}")
        appendLine("--------------------------------")
        items.forEach { item ->
            appendLine(item.productName)
            appendLine("  ${item.qty} x ${formatRupiah(item.unitPrice)} = ${formatRupiah(item.subtotal)}")
        }
        appendLine("--------------------------------")
        appendLine("Subtotal : ${formatRupiah(sale.subtotal)}")
        if (sale.discountAmount > 0L) appendLine("Diskon   : -${formatRupiah(sale.discountAmount)}")
        if (sale.taxAmount > 0L) appendLine("Pajak    : ${formatRupiah(sale.taxAmount)}")
        appendLine("*TOTAL   : ${formatRupiah(sale.total)}*")
        appendLine("Bayar (${sale.paymentMethod}) : ${formatRupiah(sale.paidAmount)}")
        appendLine("Kembali  : ${formatRupiah(sale.changeAmount)}")
        appendLine("--------------------------------")
        if (settings.receiptFooter.isNotBlank()) {
            appendLine(settings.receiptFooter)
        }
        appendLine(formatReceiptFooterTimestamp(sale.timestamp))
    }

    fun sendToWhatsApp(context: Context, phone: String, message: String) {
        val waPhone = normalizePhoneForWhatsApp(phone)
        try {
            if (waPhone.isNotBlank()) {
                val url = "https://wa.me/$waPhone?text=${Uri.encode(message)}"
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                context.startActivity(intent)
            } else {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                    setPackage("com.whatsapp")
                }
                if (sendIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(sendIntent)
                } else {
                    val chooser = Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, message)
                        },
                        "Kirim Nota via WhatsApp / Aplikasi Lain"
                    )
                    context.startActivity(chooser)
                }
            }
        } catch (e: Exception) {
            val fallback = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                },
                "Bagikan Nota"
            )
            context.startActivity(fallback)
        }
    }

    fun sendToSms(context: Context, phone: String, message: String) {
        try {
            val cleanPhone = phone.filter { it.isDigit() || it == '+' }
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$cleanPhone")).apply {
                putExtra("sms_body", message)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Aplikasi SMS tidak ditemukan", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareReportFile(context: Context, fileName: String, mimeType: String, content: String) {
        try {
            val file = File(context.cacheDir, fileName)
            file.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Upload Laporan - $fileName")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Upload / Bagikan Laporan"))
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal menyiapkan file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyUriToInternalFile(context: Context, uri: Uri, targetName: String): String? {
        return try {
            val destFile = File(context.filesDir, targetName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            destFile.absolutePath
        } catch (e: Exception) {
            null
        }
    }
}
