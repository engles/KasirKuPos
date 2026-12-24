package com.kasirkupos.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import com.kasirkupos.data.local.ProductEntity
import com.kasirkupos.data.local.StockMovementEntity
import com.kasirkupos.data.local.StoreSettingsEntity
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class StockMutationPeriod(val label: String) {
    SEMUA("Semua Waktu"),
    HARI_INI("Harian"),
    BULAN_INI("Bulanan"),
    TAHUN_INI("Tahunan")
}

enum class StockMutationFilterType(val label: String) {
    ALL("Semua"),
    MASUK("Masuk (+)"),
    KELUAR("Keluar (-)"),
    PENJUALAN("Penjualan"),
    PEMBELIAN("Pembelian"),
    PENYESUAIAN("Opname / Manual")
}

data class StockMutationRow(
    val no: Int,
    val entry: StockMovementEntity,
    val typeLabel: String,
    val qtyIn: Int,
    val qtyOut: Int,
    val stockBefore: Int
)

data class StockMutationProductSummary(
    val productId: Long,
    val productName: String,
    val unit: String,
    val sku: String,
    val currentStock: Int,
    val totalIn: Int,
    val totalOut: Int,
    val netChange: Int,
    val movementCount: Int
)

data class StockMutationReportSnapshot(
    val period: StockMutationPeriod,
    val periodDetailLabel: String,
    val filterType: StockMutationFilterType,
    val searchQuery: String,
    val productFilterLabel: String,
    val rows: List<StockMutationRow>,
    val productSummaries: List<StockMutationProductSummary>,
    val totalIn: Int,
    val totalOut: Int,
    val netChange: Int
)

object StockMutationPdfHelper {
    private const val PAGE_WIDTH_PT = 595
    private const val PAGE_HEIGHT_PT = 842
    private const val MARGIN_X = 32f
    private const val MARGIN_TOP = 32f
    private const val MARGIN_BOTTOM = 40f
    private const val CONTENT_WIDTH = PAGE_WIDTH_PT - MARGIN_X * 2f // 531f

    // Column widths summing to 531pt
    private const val COL_NO = 24f
    private const val COL_DATE = 66f
    private const val COL_PRODUCT = 237f
    private const val COL_BEFORE = 48f
    private const val COL_IN = 52f
    private const val COL_OUT = 52f
    private const val COL_AFTER = 52f

    private val X_NO = MARGIN_X
    private val X_DATE = X_NO + COL_NO
    private val X_PRODUCT = X_DATE + COL_DATE
    private val X_BEFORE = X_PRODUCT + COL_PRODUCT
    private val X_IN = X_BEFORE + COL_BEFORE
    private val X_OUT = X_IN + COL_IN
    private val X_AFTER = X_OUT + COL_OUT
    private val X_RIGHT = PAGE_WIDTH_PT - MARGIN_X

    private val idNumberFormat = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID"))

    fun humanTypeLabel(rawType: String): String = when (rawType.uppercase(Locale.US)) {
        "IN" -> "Stok Masuk"
        "OUT" -> "Stok Keluar"
        "ADJUST" -> "Stok Opname"
        "SALE" -> "Penjualan"
        "SALE_RETURN" -> "Retur Penjualan"
        "PURCHASE" -> "Pembelian"
        "PURCHASE_RETURN" -> "Retur Pembelian"
        else -> rawType.replace("_", " ")
    }

    fun buildSnapshot(
        allMovements: List<StockMovementEntity>,
        products: List<ProductEntity>,
        period: StockMutationPeriod,
        filterType: StockMutationFilterType,
        referenceTimeMs: Long = System.currentTimeMillis(),
        searchQuery: String = "",
        selectedProductId: Long? = null
    ): StockMutationReportSnapshot {
        val idLocale = Locale.forLanguageTag("id-ID")
        val dayKey = formatDayKey(referenceTimeMs)
        val monthKey = formatMonthKey(referenceTimeMs)
        val yearKey = formatYearKey(referenceTimeMs)
        val normalizedQuery = searchQuery.trim()
        val queryLower = normalizedQuery.lowercase(idLocale)
        val productsById = products.associateBy { it.id }

        val periodDetailLabel = when (period) {
            StockMutationPeriod.SEMUA -> StockMutationPeriod.SEMUA.label
            StockMutationPeriod.HARI_INI -> "Harian (${formatDateOnly(referenceTimeMs)})"
            StockMutationPeriod.BULAN_INI -> {
                val monthFmt = SimpleDateFormat("MMMM yyyy", idLocale).format(Date(referenceTimeMs))
                "Bulanan ($monthFmt)"
            }
            StockMutationPeriod.TAHUN_INI -> "Tahunan ($yearKey)"
        }

        val productFilterLabel = if (selectedProductId == null) {
            "Semua Produk"
        } else {
            productsById[selectedProductId]?.name
                ?: allMovements.firstOrNull { it.productId == selectedProductId }?.productName
                ?: "Produk #$selectedProductId"
        }

        val filtered = allMovements.filter { mv ->
            if (selectedProductId != null && mv.productId != selectedProductId) return@filter false

            val periodOk = when (period) {
                StockMutationPeriod.SEMUA -> true
                StockMutationPeriod.HARI_INI -> formatDayKey(mv.timestamp) == dayKey
                StockMutationPeriod.BULAN_INI -> formatMonthKey(mv.timestamp) == monthKey
                StockMutationPeriod.TAHUN_INI -> formatYearKey(mv.timestamp) == yearKey
            }
            if (!periodOk) return@filter false

            val typeUpper = mv.type.uppercase(Locale.US)
            val typeOk = when (filterType) {
                StockMutationFilterType.ALL -> true
                StockMutationFilterType.MASUK -> mv.qtyChange > 0
                StockMutationFilterType.KELUAR -> mv.qtyChange < 0
                StockMutationFilterType.PENJUALAN -> typeUpper == "SALE" || typeUpper == "SALE_RETURN"
                StockMutationFilterType.PEMBELIAN -> typeUpper == "PURCHASE" || typeUpper == "PURCHASE_RETURN"
                StockMutationFilterType.PENYESUAIAN -> typeUpper == "IN" || typeUpper == "OUT" || typeUpper == "ADJUST"
            }
            if (!typeOk) return@filter false

            if (queryLower.isEmpty()) return@filter true
            val prod = productsById[mv.productId]
            val typeLbl = humanTypeLabel(mv.type).lowercase(idLocale)
            mv.productName.lowercase(idLocale).contains(queryLower) ||
                mv.note.lowercase(idLocale).contains(queryLower) ||
                mv.type.lowercase(idLocale).contains(queryLower) ||
                typeLbl.contains(queryLower) ||
                (prod?.sku?.lowercase(idLocale)?.contains(queryLower) == true) ||
                (prod?.barcode?.lowercase(idLocale)?.contains(queryLower) == true)
        }.sortedWith(compareBy<StockMovementEntity>({ it.timestamp }, { it.id }))

        var totalIn = 0
        var totalOut = 0
        val rows = filtered.mapIndexed { idx, mv ->
            val qIn = if (mv.qtyChange > 0) mv.qtyChange else 0
            val qOut = if (mv.qtyChange < 0) -mv.qtyChange else 0
            totalIn += qIn
            totalOut += qOut
            StockMutationRow(
                no = idx + 1,
                entry = mv,
                typeLabel = humanTypeLabel(mv.type),
                qtyIn = qIn,
                qtyOut = qOut,
                stockBefore = mv.stockAfter - mv.qtyChange
            )
        }

        val summaries = rows.groupBy { it.entry.productId }
            .map { (productId, prodRows) ->
                val prod = productsById[productId]
                val latestEntry = prodRows.last().entry
                val pIn = prodRows.sumOf { it.qtyIn }
                val pOut = prodRows.sumOf { it.qtyOut }
                StockMutationProductSummary(
                    productId = productId,
                    productName = prod?.name ?: latestEntry.productName,
                    unit = prod?.unit ?: "Pcs",
                    sku = prod?.sku ?: "",
                    currentStock = prod?.stock ?: latestEntry.stockAfter,
                    totalIn = pIn,
                    totalOut = pOut,
                    netChange = pIn - pOut,
                    movementCount = prodRows.size
                )
            }
            .sortedWith(
                compareByDescending<StockMutationProductSummary> { it.totalIn + it.totalOut }
                    .thenBy { it.productName.lowercase(idLocale) }
            )

        return StockMutationReportSnapshot(
            period = period,
            periodDetailLabel = periodDetailLabel,
            filterType = filterType,
            searchQuery = normalizedQuery,
            productFilterLabel = productFilterLabel,
            rows = rows,
            productSummaries = summaries,
            totalIn = totalIn,
            totalOut = totalOut,
            netChange = totalIn - totalOut
        )
    }

    fun generateStockMutationPdfFile(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        snapshot: StockMutationReportSnapshot
    ): File {
        val safePeriod = snapshot.periodDetailLabel.replace(Regex("[^A-Za-z0-9_-]"), "_").lowercase(Locale.US).take(32)
        val outFile = File(
            context.cacheDir,
            "laporan_mutasi_stok_${safePeriod}_${formatDayKey(System.currentTimeMillis())}.pdf"
        )

        val subtitle = buildList {
            add("Periode: ${snapshot.periodDetailLabel}")
            add("Produk: ${snapshot.productFilterLabel}")
            add("Jenis: ${snapshot.filterType.label}")
            if (snapshot.searchQuery.isNotBlank()) add("Cari: \"${snapshot.searchQuery}\"")
            add("Dicetak oleh: $operatorName")
        }.joinToString(" • ")

        val pdf = PdfDocument()
        val composer = StockMutationPdfComposer(
            pdf = pdf,
            settings = settings,
            operatorName = operatorName,
            subtitle = subtitle,
            snapshot = snapshot
        )
        try {
            composer.renderAll()
            FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
        } finally {
            pdf.close()
        }
        return outFile
    }

    fun printStockMutationPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        snapshot: StockMutationReportSnapshot
    ) {
        try {
            val file = generateStockMutationPdfFile(context, settings, operatorName, snapshot)
            ReportPdfHelper.launchA4PdfPrintJob(
                context = context,
                pdfFile = file,
                jobName = "Laporan_Mutasi_Stok_${snapshot.period.name}"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal mencetak PDF mutasi stok: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareStockMutationPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        snapshot: StockMutationReportSnapshot
    ) {
        try {
            val file = generateStockMutationPdfFile(context, settings, operatorName, snapshot)
            ReportPdfHelper.sharePdfFile(
                context = context,
                pdfFile = file,
                subject = "Laporan Mutasi Stok (${snapshot.periodDetailLabel}) - ${settings.storeName}",
                chooserTitle = "Bagikan Laporan Mutasi Stok PDF"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membagikan PDF mutasi stok: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatQtyCell(qty: Int): String = if (qty == 0) "-" else idNumberFormat.format(qty)
    private fun formatStockCount(qty: Int): String = idNumberFormat.format(qty)

    private fun formatShortDate(timestamp: Long): String {
        if (timestamp <= 0L) return "-"
        return SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(timestamp))
    }

    private fun formatShortTime(timestamp: Long): String {
        if (timestamp <= 0L) return ""
        return SimpleDateFormat("HH:mm", Locale.US).format(Date(timestamp))
    }

    private class StockMutationPdfComposer(
        private val pdf: PdfDocument,
        private val settings: StoreSettingsEntity,
        private val operatorName: String,
        private val subtitle: String,
        private val snapshot: StockMutationReportSnapshot
    ) {
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var pageNumber = 0
        private var y = MARGIN_TOP

        private val printedTimestampText = formatReceiptFooterTimestamp(System.currentTimeMillis())
        private val storeLogo: Bitmap? = loadBitmap(settings.storeLogoPath)
        private val signatureBitmap: Bitmap? = loadBitmap(settings.signaturePath)

        private val colorPrimary = Color.rgb(11, 110, 79)
        private val colorInk = Color.rgb(15, 23, 42)
        private val colorBody = Color.rgb(30, 41, 59)
        private val colorMuted = Color.rgb(100, 116, 139)
        private val colorDanger = Color.rgb(185, 28, 28)
        private val colorBorder = Color.rgb(203, 213, 225)
        private val colorGrid = Color.rgb(226, 232, 240)
        private val colorZebra = Color.rgb(248, 250, 252)
        private val colorHighlightBg = Color.rgb(236, 253, 245)
        private val colorTotalBg = Color.rgb(241, 245, 249)

        private val storeNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val docTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPrimary
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        private val docSubTitleRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 7.8f
            textAlign = Paint.Align.RIGHT
        }
        private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 7.8f
        }
        private val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 7.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorBody
            textSize = 7.6f
        }
        private val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 7.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 6.7f
        }
        private val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 7.4f
        }
        private val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 7.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        private val monoBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 7.6f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        private val headerBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorPrimary }
        private val accentStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPrimary
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
        }
        private val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGrid
            style = Paint.Style.STROKE
            strokeWidth = 0.6f
        }
        private val borderStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorBorder
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        private val doubleLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        private val zebraFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorZebra }
        private val highlightFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorHighlightBg }
        private val totalFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorTotalBg }
        private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorZebra }

        fun renderAll() {
            newPage(fullHeader = true)
            drawSummaryStrip()
            drawSectionLabel("Riwayat Mutasi Stok (${snapshot.rows.size} Aktivitas • ${snapshot.productSummaries.size} Produk)")
            drawTableHeader()

            if (snapshot.rows.isEmpty()) {
                drawEmptyTableRow()
            } else {
                snapshot.rows.forEachIndexed { idx, row ->
                    drawRow(row, isEven = idx % 2 == 1)
                }
            }

            drawTotalsRow()
            drawSignatureFooter()
            finishCurrentPage()
        }

        private fun newPage(fullHeader: Boolean) {
            finishCurrentPage()
            pageNumber += 1
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH_PT, PAGE_HEIGHT_PT, pageNumber).create()
            val page = pdf.startPage(info)
            currentPage = page
            canvas = page.canvas
            y = MARGIN_TOP
            if (fullHeader) drawFullHeader() else drawContinuationHeader()
        }

        private fun finishCurrentPage() {
            val page = currentPage ?: return
            val c = canvas ?: return
            val footerY = PAGE_HEIGHT_PT - 18f
            c.drawLine(MARGIN_X, footerY - 12f, X_RIGHT, footerY - 12f, gridLinePaint)
            c.drawText(printedTimestampText, MARGIN_X, footerY, mutedPaint)
            drawRightText(c, "Laporan Mutasi Stok • Halaman $pageNumber", X_RIGHT, footerY, mutedPaint)
            pdf.finishPage(page)
            currentPage = null
            canvas = null
        }

        private fun ensureSpace(neededHeight: Float, onNewPage: (() -> Unit)? = null) {
            val maxContentY = PAGE_HEIGHT_PT - MARGIN_BOTTOM
            if (y + neededHeight > maxContentY) {
                newPage(fullHeader = false)
                onNewPage?.invoke()
            }
        }

        private fun drawFullHeader() {
            val c = canvas ?: return
            var textLeftX = MARGIN_X
            if (storeLogo != null) {
                val logoSize = 36f
                c.drawBitmap(storeLogo, null, RectF(MARGIN_X, y - 2f, MARGIN_X + logoSize, y - 2f + logoSize), null)
                textLeftX += logoSize + 10f
            }

            c.drawText(settings.storeName.uppercase(Locale.getDefault()), textLeftX, y + 10f, storeNamePaint)
            c.drawText("LAPORAN MUTASI STOK", X_RIGHT, y + 10f, docTitlePaint)
            c.drawText("Kartu Stok & Rekap Pergerakan Barang", X_RIGHT, y + 21f, docSubTitleRightPaint)

            var leftY = y + 21f
            if (settings.tagline.isNotBlank()) {
                c.drawText(settings.tagline, textLeftX, leftY, subtitlePaint)
                leftY += 10.5f
            }
            val addrParts = listOf(settings.address, settings.city, settings.postalCode).filter { it.isNotBlank() }
            if (addrParts.isNotEmpty()) {
                c.drawText(addrParts.joinToString(", "), textLeftX, leftY, mutedPaint)
                leftY += 10f
            }
            if (settings.phone.isNotBlank()) {
                c.drawText("Telp: ${settings.phone}", textLeftX, leftY, mutedPaint)
                leftY += 10f
            }

            y = maxOf(leftY, if (storeLogo != null) y + 40f else leftY) + 4f
            c.drawLine(MARGIN_X, y, X_RIGHT, y, accentStrokePaint)
            y += 12f
            val subLines = ReceiptPdfHelper.wrapTextByWidth(subtitle, CONTENT_WIDTH) { subtitlePaint.measureText(it) }
            subLines.forEach { line ->
                c.drawText(line, MARGIN_X, y, subtitlePaint)
                y += 10.5f
            }
            y += 6f
        }

        private fun drawContinuationHeader() {
            val c = canvas ?: return
            c.drawText("${settings.storeName} — LAPORAN MUTASI STOK (Lanjutan)", MARGIN_X, y + 8f, subtitlePaint)
            drawRightText(c, snapshot.periodDetailLabel, X_RIGHT, y + 8f, mutedPaint)
            y += 14f
            c.drawLine(MARGIN_X, y, X_RIGHT, y, borderStrokePaint)
            y += 10f
        }

        private fun drawSummaryStrip() {
            val c = canvas ?: return
            val gap = 6f
            val cardCount = 4
            val cardW = (CONTENT_WIDTH - gap * (cardCount - 1)) / cardCount
            val cardH = 38f

            val netPrefix = if (snapshot.netChange > 0) "+" else ""
            val items = listOf(
                Triple("TOTAL STOK MASUK", "+${formatStockCount(snapshot.totalIn)}", colorPrimary),
                Triple("TOTAL STOK KELUAR", "-${formatStockCount(snapshot.totalOut)}", colorDanger),
                Triple(
                    "SELISIH MUTASI",
                    "$netPrefix${formatStockCount(snapshot.netChange)}",
                    if (snapshot.netChange >= 0) colorPrimary else colorDanger
                ),
                Triple("JUMLAH AKTIVITAS", "${snapshot.rows.size} Baris", colorInk)
            )

            items.forEachIndexed { idx, (label, value, color) ->
                val left = MARGIN_X + idx * (cardW + gap)
                val rect = RectF(left, y, left + cardW, y + cardH)
                c.drawRoundRect(rect, 5f, 5f, cardBgPaint)
                c.drawRoundRect(rect, 5f, 5f, borderStrokePaint)
                val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
                c.drawRoundRect(RectF(left, y + 6f, left + 2.5f, y + cardH - 6f), 1.5f, 1.5f, accent)

                val lblPaint = Paint(metaPaint).apply {
                    textSize = 6.2f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                c.drawText(label, left + 8f, y + 13f, lblPaint)

                val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    textSize = 9.2f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                c.drawText(value, left + 8f, y + 29f, valPaint)
            }
            y += cardH + 12f
        }

        private fun drawSectionLabel(title: String) {
            ensureSpace(22f)
            val c = canvas ?: return
            c.drawRect(MARGIN_X, y - 8f, MARGIN_X + 3f, y + 2.5f, headerBarPaint)
            c.drawText(title, MARGIN_X + 8f, y, sectionPaint)
            y += 8f
        }

        private fun drawTableHeader() {
            ensureSpace(24f)
            val c = canvas ?: return
            val rowH = 22f
            c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, headerBarPaint)

            drawCenteredText(c, "No", X_NO + COL_NO / 2f, y + 14f, thPaint)
            c.drawText("Tanggal", X_DATE + 5f, y + 14f, thPaint)
            c.drawText("Produk / Jenis / Keterangan", X_PRODUCT + 5f, y + 14f, thPaint)
            drawRightText(c, "Awal", X_BEFORE + COL_BEFORE - 5f, y + 14f, thPaint)
            drawRightText(c, "Masuk", X_IN + COL_IN - 5f, y + 14f, thPaint)
            drawRightText(c, "Keluar", X_OUT + COL_OUT - 5f, y + 14f, thPaint)
            drawRightText(c, "Akhir", X_AFTER + COL_AFTER - 5f, y + 14f, thPaint)

            val headerSep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(70, 255, 255, 255)
                strokeWidth = 0.6f
            }
            listOf(X_DATE, X_PRODUCT, X_BEFORE, X_IN, X_OUT, X_AFTER).forEach { sx ->
                c.drawLine(sx, y, sx, y + rowH, headerSep)
            }
            y += rowH
        }

        private fun drawVerticalGrid(c: Canvas, topY: Float, bottomY: Float) {
            listOf(X_NO, X_DATE, X_PRODUCT, X_BEFORE, X_IN, X_OUT, X_AFTER, X_RIGHT).forEach { sx ->
                c.drawLine(sx, topY, sx, bottomY, gridLinePaint)
            }
        }

        private fun drawEmptyTableRow() {
            val rowH = 34f
            ensureSpace(rowH) { drawTableHeader() }
            val c = canvas ?: return
            c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, zebraFillPaint)
            c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, borderStrokePaint)
            drawCenteredText(
                c,
                "Belum ada mutasi stok pada periode dan filter yang dipilih.",
                MARGIN_X + CONTENT_WIDTH / 2f,
                y + 20f,
                mutedPaint
            )
            y += rowH
        }

        private fun drawRow(row: StockMutationRow, isEven: Boolean) {
            val mv = row.entry
            val maxW = COL_PRODUCT - 10f
            val prodLines = ReceiptPdfHelper.wrapTextByWidth(mv.productName.ifBlank { "-" }, maxW) {
                bodyBoldPaint.measureText(it)
            }
            val metaText = buildList {
                add(row.typeLabel)
                if (mv.note.isNotBlank()) add(mv.note)
            }.joinToString(" • ")
            val metaLines = ReceiptPdfHelper.wrapTextByWidth(metaText, maxW) { metaPaint.measureText(it) }

            val textBlockH = prodLines.size * 9.5f + metaLines.size * 8.5f + 9f
            val rowH = maxOf(24f, textBlockH)
            ensureSpace(rowH) { drawTableHeader() }

            val c = canvas ?: return
            if (isEven) c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, zebraFillPaint)
            drawVerticalGrid(c, y, y + rowH)
            c.drawLine(MARGIN_X, y + rowH, X_RIGHT, y + rowH, gridLinePaint)

            drawCenteredText(c, row.no.toString(), X_NO + COL_NO / 2f, y + 12f, bodyPaint)
            c.drawText(formatShortDate(mv.timestamp), X_DATE + 5f, y + 11.5f, bodyPaint)
            val timeStr = formatShortTime(mv.timestamp)
            if (timeStr.isNotEmpty()) c.drawText(timeStr, X_DATE + 5f, y + 20f, metaPaint)

            var ty = y + 10.5f
            prodLines.forEach { line ->
                c.drawText(line, X_PRODUCT + 5f, ty, bodyBoldPaint)
                ty += 9.5f
            }
            metaLines.forEach { line ->
                c.drawText(line, X_PRODUCT + 5f, ty, metaPaint)
                ty += 8.5f
            }

            drawRightText(c, formatStockCount(row.stockBefore), X_BEFORE + COL_BEFORE - 5f, y + 12f, mutedPaint)

            val inPaint = if (row.qtyIn > 0) Paint(monoBoldPaint).apply { color = colorPrimary } else mutedPaint
            drawRightText(c, formatQtyCell(row.qtyIn), X_IN + COL_IN - 5f, y + 12f, inPaint)

            val outPaint = if (row.qtyOut > 0) Paint(monoBoldPaint).apply { color = colorDanger } else mutedPaint
            drawRightText(c, formatQtyCell(row.qtyOut), X_OUT + COL_OUT - 5f, y + 12f, outPaint)

            drawRightText(c, formatStockCount(mv.stockAfter), X_AFTER + COL_AFTER - 5f, y + 12f, monoBoldPaint)
            y += rowH
        }

        private fun drawTotalsRow() {
            val rowH = 22f
            ensureSpace(rowH + 10f) { drawTableHeader() }
            val c = canvas ?: return
            c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, totalFillPaint)
            c.drawLine(MARGIN_X, y, X_RIGHT, y, doubleLinePaint)
            drawVerticalGrid(c, y, y + rowH)

            c.drawText("TOTAL PERGERAKAN STOK", X_PRODUCT + 5f, y + 14f, bodyBoldPaint)
            val inPaint = Paint(monoBoldPaint).apply { color = colorPrimary }
            val outPaint = Paint(monoBoldPaint).apply { color = colorDanger }
            drawRightText(c, "+${formatStockCount(snapshot.totalIn)}", X_IN + COL_IN - 5f, y + 14f, inPaint)
            drawRightText(c, "-${formatStockCount(snapshot.totalOut)}", X_OUT + COL_OUT - 5f, y + 14f, outPaint)
            val netSign = if (snapshot.netChange > 0) "+" else ""
            val netPaint = Paint(monoBoldPaint).apply {
                color = if (snapshot.netChange >= 0) colorPrimary else colorDanger
            }
            drawRightText(c, "$netSign${formatStockCount(snapshot.netChange)}", X_AFTER + COL_AFTER - 5f, y + 14f, netPaint)

            c.drawLine(MARGIN_X, y + rowH, X_RIGHT, y + rowH, doubleLinePaint)
            c.drawLine(MARGIN_X, y + rowH + 2.2f, X_RIGHT, y + rowH + 2.2f, doubleLinePaint)
            y += rowH + 14f
        }

        private fun drawSignatureFooter() {
            val blockH = 74f
            ensureSpace(blockH)
            val c = canvas ?: return

            val dateCity = buildList {
                if (settings.city.isNotBlank()) add(settings.city)
                add(formatDateOnly(System.currentTimeMillis()))
            }.joinToString(", ")

            val leftCenterX = MARGIN_X + 95f
            val rightCenterX = X_RIGHT - 95f

            drawCenteredText(c, dateCity, rightCenterX, y + 8f, mutedPaint)
            drawCenteredText(c, "Dibuat Oleh,", leftCenterX, y + 20f, bodyPaint)
            drawCenteredText(c, "Mengetahui / Pemilik,", rightCenterX, y + 20f, bodyPaint)

            if (signatureBitmap != null) {
                val sigW = 86f
                val sigH = 30f
                c.drawBitmap(
                    signatureBitmap,
                    null,
                    RectF(rightCenterX - sigW / 2f, y + 24f, rightCenterX + sigW / 2f, y + 24f + sigH),
                    null
                )
            }

            c.drawLine(leftCenterX - 64f, y + 56f, leftCenterX + 64f, y + 56f, borderStrokePaint)
            c.drawLine(rightCenterX - 64f, y + 56f, rightCenterX + 64f, y + 56f, borderStrokePaint)

            drawCenteredText(c, operatorName.ifBlank { "Kasir / Admin" }, leftCenterX, y + 66f, bodyBoldPaint)
            drawCenteredText(c, settings.storeName, rightCenterX, y + 66f, bodyBoldPaint)
            y += blockH
        }

        private fun drawRightText(c: Canvas, text: String, rightX: Float, y: Float, paint: Paint) {
            c.drawText(text, rightX - paint.measureText(text), y, paint)
        }

        private fun drawCenteredText(c: Canvas, text: String, centerX: Float, y: Float, paint: Paint) {
            c.drawText(text, centerX - paint.measureText(text) / 2f, y, paint)
        }

        private fun loadBitmap(path: String): Bitmap? {
            if (path.isBlank()) return null
            val file = File(path)
            if (!file.exists()) return null
            return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        }
    }
}
