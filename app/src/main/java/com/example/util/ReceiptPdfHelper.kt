package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.local.SaleEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.StoreSettingsEntity
import java.io.File
import java.io.FileOutputStream

object ReceiptPdfHelper {

    fun generateReceiptPdfFile(
        context: Context,
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ): File {
        val pageWidth = 320
        val margin = 18f
        val contentWidth = pageWidth - margin * 2

        val receiptLogo = loadBitmap(settings.receiptLogoPath)
        val signatureBmp = loadBitmap(settings.signaturePath)
        val footerLines = if (settings.receiptFooter.isNotBlank()) settings.receiptFooter.lines() else emptyList()

        // Estimate required page height dynamically
        var estimatedHeight = 250
        if (receiptLogo != null) estimatedHeight += 64
        if (settings.address.isNotBlank()) estimatedHeight += 16
        if (settings.phone.isNotBlank()) estimatedHeight += 14
        estimatedHeight += items.size * 30
        if (sale.discountAmount > 0L) estimatedHeight += 14
        if (sale.taxAmount > 0L) estimatedHeight += 14
        if (signatureBmp != null) estimatedHeight += 62
        estimatedHeight += footerLines.size * 14 + 40
        val pageHeight = estimatedHeight.coerceAtLeast(420)

        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        val centerBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerSmallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 8.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 8.8f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val leftBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 9.2f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 8.8f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 9.8f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            strokeWidth = 0.8f
            pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
        }

        var y = 22f
        val centerX = pageWidth / 2f

        // Receipt Logo
        if (receiptLogo != null) {
            val maxH = 48f
            val ratio = (maxH / receiptLogo.height.coerceAtLeast(1)).coerceAtMost(140f / receiptLogo.width.coerceAtLeast(1))
            val w = receiptLogo.width * ratio
            val h = receiptLogo.height * ratio
            val dest = RectF(centerX - w / 2f, y, centerX + w / 2f, y + h)
            canvas.drawBitmap(receiptLogo, null, dest, null)
            y += h + 10f
        }

        // Store Header
        canvas.drawText(settings.storeName.uppercase(), centerX, y, centerBoldPaint)
        y += 13f
        if (settings.address.isNotBlank()) {
            canvas.drawText("${settings.address}, ${settings.city}".take(42), centerX, y, centerSmallPaint)
            y += 11f
        }
        if (settings.phone.isNotBlank()) {
            canvas.drawText("Telp: ${settings.phone}", centerX, y, centerSmallPaint)
            y += 11f
        }

        y += 4f
        canvas.drawLine(margin, y, margin + contentWidth, y, dashPaint)
        y += 12f

        // Queue Badge
        val badgeRect = RectF(centerX - 80f, y - 4f, centerX + 80f, y + 18f)
        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B6E4F") }
        val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawRoundRect(badgeRect, 5f, 5f, badgeBg)
        canvas.drawText("ANTRIAN: ${sale.queueNumber}", centerX, y + 10.5f, badgeText)
        y += 28f

        fun drawTwoCol(left: String, right: String, bold: Boolean = false) {
            canvas.drawText(left, margin, y, if (bold) leftBoldPaint else leftPaint)
            canvas.drawText(right, margin + contentWidth, y, if (bold) rightBoldPaint else rightPaint)
            y += 13f
        }

        drawTwoCol("No. Nota", sale.invoiceNo)
        drawTwoCol("Tanggal", formatDateTime(sale.timestamp))
        drawTwoCol("Kasir", sale.operatorName)
        drawTwoCol("Pelanggan", "${sale.customerName} (${sale.priceLevelName})".take(30))

        y += 2f
        canvas.drawLine(margin, y, margin + contentWidth, y, dashPaint)
        y += 12f

        // Line items
        items.forEach { item ->
            canvas.drawText(item.productName.take(36), margin, y, leftBoldPaint)
            y += 12f
            drawTwoCol("  ${item.qty} x ${formatRupiah(item.unitPrice)}", formatRupiah(item.subtotal))
        }

        y += 2f
        canvas.drawLine(margin, y, margin + contentWidth, y, dashPaint)
        y += 13f

        drawTwoCol("Subtotal", formatRupiah(sale.subtotal))
        if (sale.discountAmount > 0L) {
            drawTwoCol("Diskon", "-${formatRupiah(sale.discountAmount)}")
        }
        if (sale.taxAmount > 0L) {
            drawTwoCol("Pajak", formatRupiah(sale.taxAmount))
        }
        y += 2f
        drawTwoCol("TOTAL", formatRupiah(sale.total), bold = true)
        drawTwoCol("Bayar (${sale.paymentMethod})", formatRupiah(sale.paidAmount))
        drawTwoCol("Kembali", formatRupiah(sale.changeAmount))
        drawTwoCol("Status", sale.status)

        // Signature
        if (signatureBmp != null) {
            y += 6f
            val maxH = 42f
            val ratio = (maxH / signatureBmp.height.coerceAtLeast(1)).coerceAtMost(120f / signatureBmp.width.coerceAtLeast(1))
            val w = signatureBmp.width * ratio
            val h = signatureBmp.height * ratio
            val dest = RectF(centerX - w / 2f, y, centerX + w / 2f, y + h)
            canvas.drawBitmap(signatureBmp, null, dest, null)
            y += h + 8f
        }

        if (footerLines.isNotEmpty()) {
            y += 4f
            canvas.drawLine(margin, y, margin + contentWidth, y, dashPaint)
            y += 13f
            footerLines.forEach { line ->
                canvas.drawText(line.take(44), centerX, y, centerSmallPaint)
                y += 12f
            }
        }

        pdf.finishPage(page)

        val outFile = File(context.cacheDir, "nota_${sale.invoiceNo}.pdf")
        FileOutputStream(outFile).use { fos ->
            pdf.writeTo(fos)
        }
        pdf.close()
        return outFile
    }

    fun printReceiptPdf(
        context: Context,
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ) {
        try {
            val pdfFile = generateReceiptPdfFile(context, settings, sale, items)
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            if (printManager == null) {
                Toast.makeText(context, "Layanan cetak sistem tidak tersedia", Toast.LENGTH_SHORT).show()
                return
            }

            val jobName = "Nota_${sale.invoiceNo}"
            val adapter = object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes,
                    cancellationSignal: CancellationSignal?,
                    callback: LayoutResultCallback,
                    extras: Bundle?
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onLayoutCancelled()
                        return
                    }
                    val info = PrintDocumentInfo.Builder("nota_${sale.invoiceNo}.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(1)
                        .build()
                    callback.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback
                ) {
                    try {
                        pdfFile.inputStream().use { input ->
                            FileOutputStream(destination.fileDescriptor).use { output ->
                                input.copyTo(output)
                            }
                        }
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback.onWriteFailed(e.message)
                    }
                }
            }

            printManager.print(jobName, adapter, PrintAttributes.Builder().build())
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal mencetak PDF: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareReceiptPdf(
        context: Context,
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ) {
        try {
            val pdfFile = generateReceiptPdfFile(context, settings, sale, items)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Nota ${sale.invoiceNo} - ${settings.storeName}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Bagikan Nota PDF"))
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membuat PDF: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadBitmap(path: String): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }
}
