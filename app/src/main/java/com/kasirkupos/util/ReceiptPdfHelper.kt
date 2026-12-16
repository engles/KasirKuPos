package com.kasirkupos.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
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
import com.kasirkupos.data.local.SaleEntity
import com.kasirkupos.data.local.SaleItemEntity
import com.kasirkupos.data.local.StoreSettingsEntity
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil

object ReceiptPdfHelper {

    data class GeneratedPdfResult(
        val file: File,
        val pageWidthPt: Int,
        val pageHeightPt: Int
    )

    fun generateReceiptPdfFile(
        context: Context,
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ): File = generateReceiptPdf(context, settings, sale, items, targetMediaSize = null).file

    private class ReceiptRenderPlan(
        val basePageWidth: Int,
        val measuredHeight: Int,
        val drawContent: (Canvas?) -> Float
    )

    private fun buildReceiptRenderPlan(
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ): ReceiptRenderPlan {
        val is80mm = settings.paperWidthMm >= 80
        // 1 inch = 25.4 mm = 72 pt -> 58mm ≈ 164 pt, 80mm ≈ 227 pt
        val basePageWidth = if (is80mm) 227 else 164
        // Keep left & right margin ratio identical (~6.17% of width) between 58mm and 80mm
        val margin = if (is80mm) 14f else 10.1f
        val contentWidth = basePageWidth - margin * 2f

        val titleSize = if (is80mm) 10.0f else 7.4f
        val smallSize = if (is80mm) 7.0f else 5.0f
        val bodySize = if (is80mm) 7.5f else 5.4f
        val boldTotalSize = if (is80mm) 8.2f else 6.0f
        val lineStep = if (is80mm) 10.8f else 7.5f

        val receiptLogo = loadBitmap(settings.receiptLogoPath)
        val signatureBmp = loadBitmap(settings.signaturePath)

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

        val drawContent: (Canvas?) -> Float = { canvas ->
            var y = margin + (if (is80mm) 4f else 3f)
            val leftX = margin
            val rightX = basePageWidth - margin
            val centerX = basePageWidth / 2f

            fun drawCenteredWrapped(text: String, paint: Paint, stepMultiplier: Float = 0.9f) {
                text.lines().forEach { rawLine ->
                    val wrapped = wrapText(rawLine, paint, contentWidth)
                    wrapped.forEach { line ->
                        canvas?.drawText(line, centerX, y, paint)
                        y += lineStep * stepMultiplier
                    }
                }
            }

            fun drawLeftWrapped(text: String, paint: Paint, stepMultiplier: Float = 0.9f) {
                val wrapped = wrapText(text, paint, contentWidth)
                wrapped.forEach { line ->
                    canvas?.drawText(line, leftX, y, paint)
                    y += lineStep * stepMultiplier
                }
            }

            fun drawDivider() {
                y += 2f
                canvas?.drawLine(leftX, y, rightX, y, dashPaint)
                y += lineStep
            }

            fun drawTwoCol(left: String, right: String, bold: Boolean = false) {
                val lPaint = if (bold) leftBoldPaint else leftPaint
                val rPaint = if (bold) rightBoldPaint else rightPaint
                val gap = 6f
                val rightW = rPaint.measureText(right)
                val maxLeftW = (contentWidth - rightW - gap).coerceAtLeast(24f)

                if (lPaint.measureText(left) <= maxLeftW) {
                    canvas?.drawText(left, leftX, y, lPaint)
                    canvas?.drawText(right, rightX, y, rPaint)
                    y += lineStep
                } else {
                    val lines = wrapText(left, lPaint, maxLeftW)
                    lines.forEachIndexed { idx, part ->
                        canvas?.drawText(part, leftX, y, lPaint)
                        if (idx == lines.lastIndex) {
                            canvas?.drawText(right, rightX, y, rPaint)
                        }
                        y += lineStep
                    }
                }
            }

            // Receipt Logo
            if (receiptLogo != null) {
                val maxH = if (is80mm) 38f else 26f
                val maxW = contentWidth * 0.6f
                val ratio = (maxH / receiptLogo.height.coerceAtLeast(1))
                    .coerceAtMost(maxW / receiptLogo.width.coerceAtLeast(1))
                val w = receiptLogo.width * ratio
                val h = receiptLogo.height * ratio
                if (canvas != null) {
                    val dest = RectF(centerX - w / 2f, y - 3f, centerX + w / 2f, y - 3f + h)
                    canvas.drawBitmap(receiptLogo, null, dest, null)
                }
                y += h + 5f
            }

            // Store Header: Nama Toko -> Tagline/Slogan -> Alamat -> Telepon
            drawCenteredWrapped(settings.storeName.uppercase(), centerBoldPaint, stepMultiplier = 1.0f)
            if (settings.tagline.isNotBlank()) {
                drawCenteredWrapped(settings.tagline, centerSmallPaint, stepMultiplier = 0.88f)
            }
            if (settings.address.isNotBlank()) {
                val fullAddr = listOf(settings.address, settings.city).filter { it.isNotBlank() }.joinToString(", ")
                drawCenteredWrapped(fullAddr, centerSmallPaint, stepMultiplier = 0.88f)
            }
            if (settings.phone.isNotBlank()) {
                drawCenteredWrapped("Telp: ${settings.phone}", centerSmallPaint, stepMultiplier = 0.88f)
            }

            drawDivider()

            drawTwoCol("No. Nota", sale.invoiceNo)
            drawTwoCol("Tanggal", formatDateTime(sale.timestamp))
            drawTwoCol("Kasir", sale.operatorName)
            drawTwoCol("Pelanggan", sale.customerName)

            drawDivider()

            // Line items
            items.forEach { item ->
                drawLeftWrapped(item.productName, leftBoldPaint, stepMultiplier = 0.9f)
                drawTwoCol("  ${item.qty} x ${formatRupiah(item.unitPrice)}", formatRupiah(item.subtotal))
            }

            drawDivider()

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
                y += 4f
                val maxH = if (is80mm) 34f else 22f
                val maxW = contentWidth * 0.55f
                val ratio = (maxH / signatureBmp.height.coerceAtLeast(1))
                    .coerceAtMost(maxW / signatureBmp.width.coerceAtLeast(1))
                val w = signatureBmp.width * ratio
                val h = signatureBmp.height * ratio
                if (canvas != null) {
                    val dest = RectF(centerX - w / 2f, y, centerX + w / 2f, y + h)
                    canvas.drawBitmap(signatureBmp, null, dest, null)
                }
                y += h + 5f
            }

            // Footer + Timestamp
            drawDivider()
            if (settings.receiptFooter.isNotBlank()) {
                drawCenteredWrapped(settings.receiptFooter, centerSmallPaint, stepMultiplier = 0.9f)
                y += 2f
            }
            drawCenteredWrapped(formatReceiptFooterTimestamp(sale.timestamp), centerSmallPaint, stepMultiplier = 0.9f)

            y + margin
        }

        val measuredHeight = ceil(drawContent(null)).toInt().coerceAtLeast(if (is80mm) 240 else 190)
        return ReceiptRenderPlan(
            basePageWidth = basePageWidth,
            measuredHeight = measuredHeight,
            drawContent = drawContent
        )
    }

    private fun generateReceiptPdf(
        context: Context,
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>,
        targetMediaSize: PrintAttributes.MediaSize?
    ): GeneratedPdfResult {
        val plan = buildReceiptRenderPlan(settings, sale, items)
        val basePageWidth = plan.basePageWidth
        val measuredHeight = plan.measuredHeight

        // Adapt page dimensions to active print media size so left & right margins stay symmetrical
        val mediaWidthPt = targetMediaSize?.let { (it.widthMils * 72f / 1000f).toInt() } ?: basePageWidth
        val mediaHeightPt = targetMediaSize?.let { (it.heightMils * 72f / 1000f).toInt() } ?: measuredHeight

        val finalPageWidth: Int
        val finalPageHeight: Int
        val drawScale: Float
        val translateX: Float

        if (targetMediaSize != null && mediaWidthPt > basePageWidth + 20 && mediaHeightPt > 0) {
            finalPageWidth = mediaWidthPt
            finalPageHeight = mediaHeightPt
            drawScale = (mediaHeightPt.toFloat() / measuredHeight.toFloat())
                .coerceAtMost(mediaWidthPt.toFloat() / basePageWidth.toFloat())
            translateX = (finalPageWidth - basePageWidth * drawScale) / 2f
        } else {
            finalPageWidth = if (targetMediaSize != null && mediaWidthPt > 0) mediaWidthPt else basePageWidth
            finalPageHeight = measuredHeight
            drawScale = 1f
            translateX = (finalPageWidth - basePageWidth) / 2f
        }

        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(finalPageWidth, finalPageHeight, 1).create()
        val page = pdf.startPage(pageInfo)
        page.canvas.save()
        page.canvas.translate(translateX, 0f)
        page.canvas.scale(drawScale, drawScale)
        plan.drawContent(page.canvas)
        page.canvas.restore()
        pdf.finishPage(page)

        val safeInvoice = sale.invoiceNo.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(context.cacheDir, "nota_${safeInvoice}_${settings.paperWidthMm}mm.pdf")
        FileOutputStream(outFile).use { fos ->
            pdf.writeTo(fos)
        }
        pdf.close()
        return GeneratedPdfResult(file = outFile, pageWidthPt = finalPageWidth, pageHeightPt = finalPageHeight)
    }

    fun generateReceiptImageFile(
        context: Context,
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ): File {
        val plan = buildReceiptRenderPlan(settings, sale, items)
        val is80mm = settings.paperWidthMm >= 80
        val targetWidthPx = if (is80mm) 900 else 720
        val scale = targetWidthPx.toFloat() / plan.basePageWidth.toFloat()
        val targetHeightPx = ceil(plan.measuredHeight * scale).toInt().coerceAtLeast(100)

        val bitmap = Bitmap.createBitmap(targetWidthPx, targetHeightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Warm paper background matching ReceiptPreviewDialog
        canvas.drawColor(Color.rgb(255, 253, 247))
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(214, 211, 205)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(1.5f, 1.5f, targetWidthPx - 1.5f, targetHeightPx - 1.5f, borderPaint)
        canvas.save()
        canvas.scale(scale, scale)
        plan.drawContent(canvas)
        canvas.restore()

        val safeInvoice = sale.invoiceNo.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(context.cacheDir, "nota_${safeInvoice}_${settings.paperWidthMm}mm.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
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
            val baseGenerated = generateReceiptPdf(context, settings, sale, items, targetMediaSize = null)
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            if (printManager == null) {
                Toast.makeText(context, "Layanan cetak sistem tidak tersedia", Toast.LENGTH_SHORT).show()
                return
            }

            val is80mm = settings.paperWidthMm >= 80
            val widthMils = if (is80mm) 3150 else 2283
            val heightMils = ((baseGenerated.pageHeightPt / 72f) * 1000f).toInt().coerceAtLeast(widthMils + 500)
            val mediaSize = PrintAttributes.MediaSize(
                if (is80mm) "THERMAL_80MM" else "THERMAL_58MM",
                if (is80mm) "Thermal 80mm" else "Thermal 58mm",
                widthMils,
                heightMils
            )
            val printAttributes = PrintAttributes.Builder()
                .setMediaSize(mediaSize)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()

            val jobName = "Nota_${sale.invoiceNo}_${settings.paperWidthMm}mm"
            val adapter = object : PrintDocumentAdapter() {
                private var activeMediaSize: PrintAttributes.MediaSize? = null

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
                    activeMediaSize = newAttributes.mediaSize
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
                        val pdfFile = generateReceiptPdf(
                            context = context,
                            settings = settings,
                            sale = sale,
                            items = items,
                            targetMediaSize = activeMediaSize
                        ).file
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

    fun shareReceiptImage(
        context: Context,
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ) {
        try {
            val imgFile = generateReceiptImageFile(context, settings, sale, items)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", imgFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Nota ${sale.invoiceNo} - ${settings.storeName}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Bagikan Nota Gambar"))
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membuat gambar nota: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        return wrapTextByWidth(text, maxWidth) { paint.measureText(it) }
    }

    internal fun wrapTextByWidth(
        text: String,
        maxWidth: Float,
        measureWidth: (String) -> Float
    ): List<String> {
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return listOf("")
        if (measureWidth(trimmed) <= maxWidth) return listOf(trimmed)

        val result = mutableListOf<String>()
        val leadingSpaces = text.takeWhile { it == ' ' }
        val words = trimmed.trimStart().split(Regex("\\s+"))
        var current = leadingSpaces

        for (word in words) {
            val candidate = if (current.trim().isEmpty()) "$current$word" else "$current $word"
            if (measureWidth(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotBlank()) {
                    result.add(current)
                    current = leadingSpaces
                }
                if (measureWidth("$current$word") <= maxWidth) {
                    current = "$current$word"
                } else {
                    // Break oversized single word by characters
                    var chunk = current
                    for (ch in word) {
                        val next = "$chunk$ch"
                        if (measureWidth(next) <= maxWidth || chunk == leadingSpaces) {
                            chunk = next
                        } else {
                            result.add(chunk)
                            chunk = "$leadingSpaces$ch"
                        }
                    }
                    current = chunk
                }
            }
        }
        if (current.isNotBlank() || result.isEmpty()) {
            result.add(current)
        }
        return result
    }

    private fun loadBitmap(path: String): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }
}
