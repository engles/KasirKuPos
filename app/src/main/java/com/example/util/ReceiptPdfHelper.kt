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
        val is80mm = settings.paperWidthMm >= 80
        // 1 inch = 25.4 mm = 72 pt -> 58mm ≈ 164 pt, 80mm ≈ 227 pt
        val pageWidth = if (is80mm) 227 else 164
        val margin = if (is80mm) 11f else 8f
        val contentWidth = pageWidth - margin * 2
        val maxChars = if (is80mm) 36 else 26

        val titleSize = if (is80mm) 10.5f else 8.8f
        val smallSize = if (is80mm) 7.0f else 5.8f
        val bodySize = if (is80mm) 7.5f else 6.2f
        val boldTotalSize = if (is80mm) 8.4f else 7.0f
        val lineStep = if (is80mm) 11.0f else 9.2f

        val receiptLogo = loadBitmap(settings.receiptLogoPath)
        val signatureBmp = loadBitmap(settings.signaturePath)
        val footerLines = if (settings.receiptFooter.isNotBlank()) settings.receiptFooter.lines() else emptyList()

        // Estimate required page height dynamically
        var estimatedHeight = if (is80mm) 185 else 155
        if (receiptLogo != null) estimatedHeight += if (is80mm) 52 else 42
        if (settings.address.isNotBlank()) estimatedHeight += 12
        if (settings.phone.isNotBlank()) estimatedHeight += 12
        estimatedHeight += items.size * (if (is80mm) 24 else 20)
        if (sale.discountAmount > 0L) estimatedHeight += 12
        if (sale.taxAmount > 0L) estimatedHeight += 12
        if (signatureBmp != null) estimatedHeight += if (is80mm) 52 else 42
        estimatedHeight += footerLines.size * 11 + 30
        val pageHeight = estimatedHeight.coerceAtLeast(if (is80mm) 280 else 230)

        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        val centerBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = titleSize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerSmallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = smallSize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = bodySize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val leftBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = bodySize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = bodySize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val rightBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = boldTotalSize
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            strokeWidth = 0.7f
            pathEffect = DashPathEffect(floatArrayOf(3f, 2f), 0f)
        }

        var y = if (is80mm) 16f else 13f
        val centerX = pageWidth / 2f

        // Receipt Logo
        if (receiptLogo != null) {
            val maxH = if (is80mm) 38f else 30f
            val maxW = contentWidth * 0.6f
            val ratio = (maxH / receiptLogo.height.coerceAtLeast(1)).coerceAtMost(maxW / receiptLogo.width.coerceAtLeast(1))
            val w = receiptLogo.width * ratio
            val h = receiptLogo.height * ratio
            val dest = RectF(centerX - w / 2f, y, centerX + w / 2f, y + h)
            canvas.drawBitmap(receiptLogo, null, dest, null)
            y += h + 8f
        }

        // Store Header
        canvas.drawText(settings.storeName.uppercase().take(maxChars), centerX, y, centerBoldPaint)
        y += lineStep
        if (settings.address.isNotBlank()) {
            canvas.drawText("${settings.address}, ${settings.city}".take(maxChars + 4), centerX, y, centerSmallPaint)
            y += lineStep * 0.85f
        }
        if (settings.phone.isNotBlank()) {
            canvas.drawText("Telp: ${settings.phone}".take(maxChars), centerX, y, centerSmallPaint)
            y += lineStep * 0.85f
        }

        y += 3f
        canvas.drawLine(margin, y, margin + contentWidth, y, dashPaint)
        y += lineStep

        fun drawTwoCol(left: String, right: String, bold: Boolean = false) {
            canvas.drawText(left, margin, y, if (bold) leftBoldPaint else leftPaint)
            canvas.drawText(right, margin + contentWidth, y, if (bold) rightBoldPaint else rightPaint)
            y += lineStep
        }

        drawTwoCol("No. Nota", sale.invoiceNo)
        drawTwoCol("Tanggal", formatDateTime(sale.timestamp))
        drawTwoCol("Kasir", sale.operatorName.take(maxChars - 8))
        drawTwoCol("Pelanggan", "${sale.customerName} (${sale.priceLevelName})".take(maxChars - 10))

        y += 2f
        canvas.drawLine(margin, y, margin + contentWidth, y, dashPaint)
        y += lineStep

        // Line items
        items.forEach { item ->
            canvas.drawText(item.productName.take(maxChars), margin, y, leftBoldPaint)
            y += lineStep * 0.9f
            drawTwoCol("  ${item.qty} x ${formatRupiah(item.unitPrice)}", formatRupiah(item.subtotal))
        }

        y += 2f
        canvas.drawLine(margin, y, margin + contentWidth, y, dashPaint)
        y += lineStep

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

        // Signature
        if (signatureBmp != null) {
            y += 5f
            val maxH = if (is80mm) 34f else 26f
            val maxW = contentWidth * 0.55f
            val ratio = (maxH / signatureBmp.height.coerceAtLeast(1)).coerceAtMost(maxW / signatureBmp.width.coerceAtLeast(1))
            val w = signatureBmp.width * ratio
            val h = signatureBmp.height * ratio
            val dest = RectF(centerX - w / 2f, y, centerX + w / 2f, y + h)
            canvas.drawBitmap(signatureBmp, null, dest, null)
            y += h + 6f
        }

        if (footerLines.isNotEmpty()) {
            y += 3f
            canvas.drawLine(margin, y, margin + contentWidth, y, dashPaint)
            y += lineStep
            footerLines.forEach { line ->
                canvas.drawText(line.take(maxChars + 6), centerX, y, centerSmallPaint)
                y += lineStep * 0.85f
            }
        }

        pdf.finishPage(page)

        val outFile = File(context.cacheDir, "nota_${sale.invoiceNo}_${settings.paperWidthMm}mm.pdf")
        FileOutputStream(outFile).use { fos ->
            pdf.writeTo(fos)
        }
        pdf.close()
        return outFile
    }

    fun printTestPdf(context: Context, settings: StoreSettingsEntity) {
        val sampleSale = SaleEntity(
            id = 0L,
            invoiceNo = "TEST-${settings.paperWidthMm}MM",
            queueNumber = "",
            customerId = null,
            customerName = "Pelanggan Contoh",
            priceLevelName = "Umum",
            subtotal = 30000L,
            discountAmount = 0L,
            taxAmount = 0L,
            total = 30000L,
            paidAmount = 50000L,
            changeAmount = 20000L,
            paymentMethod = "TUNAI",
            cashboxId = 1L,
            operatorName = "Kasir",
            status = "SELESAI"
        )
        val sampleItems = listOf(
            SaleItemEntity(
                saleId = 0L,
                productId = 1L,
                productName = "Tes Cetak Nota PDF (${settings.paperWidthMm}mm)",
                barcode = "899000000001",
                qty = 1,
                unitPrice = 18000L,
                costPrice = 11000L,
                subtotal = 18000L
            ),
            SaleItemEntity(
                saleId = 0L,
                productId = 2L,
                productName = "Contoh Produk 2",
                barcode = "899000000002",
                qty = 3,
                unitPrice = 4000L,
                costPrice = 2200L,
                subtotal = 12000L
            )
        )
        printReceiptPdf(context, settings, sampleSale, sampleItems)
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

            val is80mm = settings.paperWidthMm >= 80
            val mediaSize = if (is80mm) {
                PrintAttributes.MediaSize("THERMAL_80MM", "Thermal 80mm", 3150, 11000)
            } else {
                PrintAttributes.MediaSize("THERMAL_58MM", "Thermal 58mm", 2283, 11000)
            }
            val printAttributes = PrintAttributes.Builder()
                .setMediaSize(mediaSize)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()

            val jobName = "Nota_${sale.invoiceNo}_${settings.paperWidthMm}mm"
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

            printManager.print(jobName, adapter, printAttributes)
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
