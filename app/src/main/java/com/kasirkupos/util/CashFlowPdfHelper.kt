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
import com.kasirkupos.data.local.CashFlowEntity
import com.kasirkupos.data.local.CashboxEntity
import com.kasirkupos.data.local.StoreSettingsEntity
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class CashFlowPeriod(val label: String) {
    SEMUA("Semua Waktu"),
    HARI_INI("Harian"),
    BULAN_INI("Bulanan")
}

data class CashFlowLedgerRow(
    val no: Int,
    val entry: CashFlowEntity,
    val debit: Long,
    val credit: Long,
    val runningBalance: Long
)

data class CashFlowCategoryLedgerRow(
    val no: Int,
    val categoryKey: String,
    val categoryLabel: String,
    val transactionCount: Int,
    val totalDebit: Long,
    val totalCredit: Long,
    val netAmount: Long
)

data class CashFlowLedgerSnapshot(
    val period: CashFlowPeriod,
    val filterType: String,
    val cashboxLabel: String,
    val openingBalance: Long,
    val rows: List<CashFlowLedgerRow>,
    val totalDebit: Long,
    val totalCredit: Long,
    val netChange: Long,
    val closingBalance: Long,
    val isFullReconciled: Boolean,
    val searchQuery: String = "",
    val periodDetailLabel: String = ""
)

object CashFlowPdfHelper {

    // A4 portrait at 72 dpi (595 x 842 pt)
    private const val PAGE_WIDTH_PT = 595
    private const val PAGE_HEIGHT_PT = 842
    private const val MARGIN_X = 32f
    private const val MARGIN_TOP = 32f
    private const val MARGIN_BOTTOM = 40f
    private const val CONTENT_WIDTH = PAGE_WIDTH_PT - MARGIN_X * 2f // 531f

    // Column widths summing to 531pt
    private const val COL_NO = 26f
    private const val COL_DATE = 66f
    private const val COL_DESC = 184f
    private const val COL_DEBIT = 85f
    private const val COL_CREDIT = 85f
    private const val COL_BALANCE = 85f

    private val X_NO = MARGIN_X
    private val X_DATE = X_NO + COL_NO
    private val X_DESC = X_DATE + COL_DATE
    private val X_DEBIT = X_DESC + COL_DESC
    private val X_CREDIT = X_DEBIT + COL_DEBIT
    private val X_BALANCE = X_CREDIT + COL_CREDIT
    private val X_RIGHT = PAGE_WIDTH_PT - MARGIN_X

    private val idNumberFormat = NumberFormat.getNumberInstance(Locale("in", "ID"))

    fun isDebitType(type: String): Boolean = type == "IN" || type == "TRANSFER_IN"

    fun buildLedgerSnapshot(
        allCashFlows: List<CashFlowEntity>,
        cashboxes: List<CashboxEntity>,
        period: CashFlowPeriod,
        filterType: String,
        filterBoxId: Long?,
        referenceTimeMs: Long = System.currentTimeMillis(),
        searchQuery: String = ""
    ): CashFlowLedgerSnapshot {
        val normalizedQuery = searchQuery.trim()
        val queryLower = normalizedQuery.lowercase(Locale("in", "ID"))
        val dayKey = formatDayKey(referenceTimeMs)
        val monthKey = formatMonthKey(referenceTimeMs)

        val scopedByBox = if (filterBoxId == null) {
            allCashFlows
        } else {
            allCashFlows.filter { it.cashboxId == filterBoxId }
        }

        val matchingPeriod = scopedByBox.filter { cf ->
            when (period) {
                CashFlowPeriod.SEMUA -> true
                CashFlowPeriod.HARI_INI -> formatDayKey(cf.timestamp) == dayKey
                CashFlowPeriod.BULAN_INI -> formatMonthKey(cf.timestamp) == monthKey
            }
        }

        val filteredEntries = matchingPeriod.filter { cf ->
            val typeOk = when (filterType) {
                "IN" -> isDebitType(cf.type)
                "OUT" -> !isDebitType(cf.type)
                else -> true
            }
            if (!typeOk) return@filter false
            if (queryLower.isEmpty()) return@filter true
            val humanCat = humanCategory(cf.category)
            cf.description.lowercase(Locale("in", "ID")).contains(queryLower) ||
                cf.category.lowercase(Locale("in", "ID")).contains(queryLower) ||
                humanCat.lowercase(Locale("in", "ID")).contains(queryLower) ||
                cf.cashboxName.lowercase(Locale("in", "ID")).contains(queryLower) ||
                cf.referenceNo.lowercase(Locale("in", "ID")).contains(queryLower) ||
                cf.operatorName.lowercase(Locale("in", "ID")).contains(queryLower)
        }.sortedWith(compareBy<CashFlowEntity>({ it.timestamp }, { it.id }))

        val cashboxLabel = if (filterBoxId == null) {
            "Semua Akun Kas"
        } else {
            cashboxes.firstOrNull { it.id == filterBoxId }?.name ?: "Akun #$filterBoxId"
        }

        val periodDetailLabel = when (period) {
            CashFlowPeriod.SEMUA -> CashFlowPeriod.SEMUA.label
            CashFlowPeriod.HARI_INI -> "Harian (${formatDateOnly(referenceTimeMs)})"
            CashFlowPeriod.BULAN_INI -> {
                val monthFmt = SimpleDateFormat("MMMM yyyy", Locale("in", "ID")).format(Date(referenceTimeMs))
                "Bulanan ($monthFmt)"
            }
        }

        val isFullReconciled = filterType == "ALL" && normalizedQuery.isEmpty()
        val openingBalance = if (isFullReconciled) {
            val currentCashboxBalance = if (filterBoxId == null) {
                cashboxes.sumOf { it.balance }
            } else {
                cashboxes.firstOrNull { it.id == filterBoxId }?.balance ?: 0L
            }
            val periodFirstEntry = filteredEntries.firstOrNull()
            val deltaFromPeriodStartOnward = when {
                period == CashFlowPeriod.SEMUA -> {
                    scopedByBox.sumOf { if (isDebitType(it.type)) it.amount else -it.amount }
                }
                periodFirstEntry != null -> {
                    scopedByBox.filter {
                        it.timestamp > periodFirstEntry.timestamp ||
                            (it.timestamp == periodFirstEntry.timestamp && it.id >= periodFirstEntry.id)
                    }.sumOf { if (isDebitType(it.type)) it.amount else -it.amount }
                }
                period == CashFlowPeriod.HARI_INI -> {
                    scopedByBox.filter { formatDayKey(it.timestamp) > dayKey }
                        .sumOf { if (isDebitType(it.type)) it.amount else -it.amount }
                }
                else -> {
                    scopedByBox.filter { formatMonthKey(it.timestamp) > monthKey }
                        .sumOf { if (isDebitType(it.type)) it.amount else -it.amount }
                }
            }
            currentCashboxBalance - deltaFromPeriodStartOnward
        } else {
            0L
        }

        var running = openingBalance
        var totalDebit = 0L
        var totalCredit = 0L
        val rows = filteredEntries.mapIndexed { idx, cf ->
            val debit = if (isDebitType(cf.type)) cf.amount else 0L
            val credit = if (isDebitType(cf.type)) 0L else cf.amount
            totalDebit += debit
            totalCredit += credit
            running += (debit - credit)
            CashFlowLedgerRow(
                no = idx + 1,
                entry = cf,
                debit = debit,
                credit = credit,
                runningBalance = running
            )
        }

        return CashFlowLedgerSnapshot(
            period = period,
            filterType = filterType,
            cashboxLabel = cashboxLabel,
            openingBalance = openingBalance,
            rows = rows,
            totalDebit = totalDebit,
            totalCredit = totalCredit,
            netChange = totalDebit - totalCredit,
            closingBalance = running,
            isFullReconciled = isFullReconciled,
            searchQuery = normalizedQuery,
            periodDetailLabel = periodDetailLabel
        )
    }

    fun buildCategorySummaryRows(rows: List<CashFlowLedgerRow>): List<CashFlowCategoryLedgerRow> {
        return rows.groupBy { it.entry.category.ifBlank { "LAINNYA" } }
            .map { (key, grouped) ->
                val debitSum = grouped.sumOf { it.debit }
                val creditSum = grouped.sumOf { it.credit }
                CashFlowCategoryLedgerRow(
                    no = 0,
                    categoryKey = key,
                    categoryLabel = humanCategory(key),
                    transactionCount = grouped.size,
                    totalDebit = debitSum,
                    totalCredit = creditSum,
                    netAmount = debitSum - creditSum
                )
            }
            .sortedByDescending { it.totalDebit + it.totalCredit }
            .mapIndexed { idx, row -> row.copy(no = idx + 1) }
    }

    fun generateCashFlowPdfFile(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        snapshot: CashFlowLedgerSnapshot,
        summaryByCategory: Boolean = false
    ): File {
        val safePeriod = snapshot.period.name.lowercase(Locale.US)
        val safeBox = snapshot.cashboxLabel.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24)
        val modeSuffix = if (summaryByCategory) "_per_kategori" else ""
        val outFile = ReportPdfHelper.createUniqueReportPdfFile(
            context = context,
            prefix = "laporan_arus_kas_${safePeriod}${modeSuffix}_${safeBox}"
        )

        val typeLabel = when (snapshot.filterType) {
            "IN" -> "Debet / Uang Masuk Saja"
            "OUT" -> "Kredit / Uang Keluar Saja"
            else -> "Semua Mutasi (Debet & Kredit)"
        }
        val effectivePeriodLabel = snapshot.periodDetailLabel.ifBlank { snapshot.period.label }
        val subtitle = buildList {
            add("Periode: $effectivePeriodLabel")
            add("Akun: ${snapshot.cashboxLabel}")
            add("Filter: $typeLabel")
            if (summaryByCategory) add("Mode: Ringkasan Per Kategori")
            if (snapshot.searchQuery.isNotBlank()) add("Cari: \"${snapshot.searchQuery}\"")
            add("Dicetak oleh: $operatorName")
        }.joinToString(" • ")

        val pdf = PdfDocument()
        val composer = LedgerPdfComposer(
            pdf = pdf,
            settings = settings,
            operatorName = operatorName,
            subtitle = subtitle,
            snapshot = snapshot,
            summaryByCategory = summaryByCategory
        )
        try {
            composer.renderAll()
            ReportPdfHelper.writePdfDocumentAtomically(pdf, outFile)
        } finally {
            pdf.close()
            composer.releaseBitmaps()
        }
        return outFile
    }

    fun printCashFlowPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        snapshot: CashFlowLedgerSnapshot,
        summaryByCategory: Boolean = false
    ) {
        try {
            val file = generateCashFlowPdfFile(context, settings, operatorName, snapshot, summaryByCategory)
            val modeJobSuffix = if (summaryByCategory) "_Per_Kategori" else ""
            ReportPdfHelper.launchA4PdfPrintJob(
                context = context,
                pdfFile = file,
                jobName = "Laporan_Arus_Kas_${snapshot.period.name}${modeJobSuffix}"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal mencetak PDF arus kas: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareCashFlowPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        snapshot: CashFlowLedgerSnapshot,
        summaryByCategory: Boolean = false
    ) {
        try {
            val file = generateCashFlowPdfFile(context, settings, operatorName, snapshot, summaryByCategory)
            val periodLabel = snapshot.periodDetailLabel.ifBlank { snapshot.period.label }
            val modeLabel = if (summaryByCategory) " - Per Kategori" else ""
            ReportPdfHelper.sharePdfFile(
                context = context,
                pdfFile = file,
                subject = "Laporan Arus Kas ($periodLabel$modeLabel) - ${settings.storeName}",
                chooserTitle = "Bagikan Laporan Arus Kas PDF"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membagikan PDF arus kas: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun formatAccountingAmount(amount: Long): String {
        if (amount == 0L) return "-"
        val prefix = if (amount < 0L) "-" else ""
        return prefix + idNumberFormat.format(kotlin.math.abs(amount))
    }

    private fun formatBalanceAmount(amount: Long): String {
        val prefix = if (amount < 0L) "-" else ""
        return prefix + idNumberFormat.format(kotlin.math.abs(amount))
    }

    private fun formatShortDate(timestamp: Long): String {
        if (timestamp <= 0L) return "-"
        return SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(timestamp))
    }

    private fun formatShortTime(timestamp: Long): String {
        if (timestamp <= 0L) return ""
        return SimpleDateFormat("HH:mm", Locale.US).format(Date(timestamp))
    }

    private fun humanCategory(raw: String): String {
        return raw.replace("_", " ").lowercase(Locale("in", "ID"))
            .split(" ")
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    }

    private class LedgerPdfComposer(
        private val pdf: PdfDocument,
        private val settings: StoreSettingsEntity,
        private val operatorName: String,
        private val subtitle: String,
        private val snapshot: CashFlowLedgerSnapshot,
        private val summaryByCategory: Boolean
    ) {
        private val categoryRows: List<CashFlowCategoryLedgerRow> =
            if (summaryByCategory) buildCategorySummaryRows(snapshot.rows) else emptyList()

        // Category summary column widths summing to 531pt
        private val catColNo = 28f
        private val catColName = 186f
        private val catColCount = 47f
        private val catColDebit = 90f
        private val catColCredit = 90f
        private val catColNet = 90f

        private val catXNo = MARGIN_X
        private val catXName = catXNo + catColNo
        private val catXCount = catXName + catColName
        private val catXDebit = catXCount + catColCount
        private val catXCredit = catXDebit + catColDebit
        private val catXNet = catXCredit + catColCredit
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var pageNumber = 0
        private var y = MARGIN_TOP

        private val printedTimestampText = formatReceiptFooterTimestamp(System.currentTimeMillis())
        private var storeLogo: Bitmap? = loadBitmap(settings.storeLogoPath)
        private var signatureBitmap: Bitmap? = loadBitmap(settings.signaturePath)

        fun releaseBitmaps() {
            runCatching { storeLogo?.takeIf { !it.isRecycled }?.recycle() }
            runCatching { signatureBitmap?.takeIf { !it.isRecycled }?.recycle() }
            storeLogo = null
            signatureBitmap = null
        }

        // Palette matching ReportPdfHelper & accounting clarity
        private val colorPrimary = Color.rgb(11, 110, 79)     // Deep Emerald #0B6E4F
        private val colorInk = Color.rgb(15, 23, 42)          // Slate 900 #0F172A
        private val colorBody = Color.rgb(30, 41, 59)         // Slate 800
        private val colorMuted = Color.rgb(100, 116, 139)     // Slate 500
        private val colorDanger = Color.rgb(185, 28, 28)      // Crimson #B91C1C
        private val colorBorder = Color.rgb(203, 213, 225)    // Slate 300
        private val colorGrid = Color.rgb(226, 232, 240)      // Slate 200
        private val colorZebra = Color.rgb(248, 250, 252)     // Slate 50
        private val colorOpeningBg = Color.rgb(236, 253, 245) // Soft Emerald Tint
        private val colorTotalBg = Color.rgb(241, 245, 249)   // Slate 100

        private val storeNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val docTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPrimary
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        private val docSubTitleRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorBody
            textSize = 7.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInk
            textSize = 7.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 6.7f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorMuted
            textSize = 7.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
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
        private val headerBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorPrimary
            style = Paint.Style.FILL
        }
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
        private val zebraFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorZebra
            style = Paint.Style.FILL
        }
        private val openingFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorOpeningBg
            style = Paint.Style.FILL
        }
        private val totalFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorTotalBg
            style = Paint.Style.FILL
        }
        private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorZebra
            style = Paint.Style.FILL
        }

        fun renderAll() {
            newPage(fullHeader = true)
            drawSummaryStrip()

            if (summaryByCategory) {
                drawSectionLabel("Ringkasan Jurnal Per Kategori (${categoryRows.size} Kategori • ${snapshot.rows.size} Transaksi)")
                drawCategoryTableHeader()
                if (categoryRows.isEmpty()) {
                    drawEmptyTableRow(forCategory = true)
                } else {
                    categoryRows.forEachIndexed { idx, row ->
                        drawCategoryRow(row, isEven = idx % 2 == 1)
                    }
                }
                drawCategoryTotalsAndClosingRows()
            } else {
                drawSectionLabel("Buku Kas Umum / Mutasi Arus Kas (${snapshot.rows.size} Transaksi)")
                drawTableHeader()

                if (snapshot.isFullReconciled) {
                    drawOpeningBalanceRow()
                }

                if (snapshot.rows.isEmpty()) {
                    drawEmptyTableRow(forCategory = false)
                } else {
                    snapshot.rows.forEachIndexed { idx, row ->
                        drawLedgerRow(row, isEven = idx % 2 == 1)
                    }
                }

                drawTotalsAndClosingRows()
            }

            drawAccountingNotes()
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
            if (fullHeader) {
                drawFullHeader()
            } else {
                drawContinuationHeader()
            }
        }

        private fun finishCurrentPage() {
            val page = currentPage ?: return
            val c = canvas ?: return
            val footerY = PAGE_HEIGHT_PT - 18f
            c.drawLine(MARGIN_X, footerY - 12f, X_RIGHT, footerY - 12f, gridLinePaint)
            c.drawText(printedTimestampText, MARGIN_X, footerY, mutedPaint)
            val footerTitle = if (summaryByCategory) "Laporan Arus Kas (Per Kategori)" else "Laporan Arus Kas"
            drawRightText(c, "$footerTitle • Halaman $pageNumber", X_RIGHT, footerY, mutedPaint)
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
            val logo = storeLogo
            if (logo != null && !logo.isRecycled) {
                val logoSize = 36f
                c.drawBitmap(logo, null, RectF(MARGIN_X, y - 2f, MARGIN_X + logoSize, y - 2f + logoSize), null)
                textLeftX += logoSize + 10f
            }

            c.drawText(settings.storeName.uppercase(Locale.getDefault()), textLeftX, y + 10f, storeNamePaint)
            c.drawText("LAPORAN ARUS KAS", X_RIGHT, y + 10f, docTitlePaint)
            val docSubtitle = if (summaryByCategory) {
                "Ringkasan Jurnal Per Kategori (Debet & Kredit)"
            } else {
                "Buku Kas Umum (Debet & Kredit)"
            }
            c.drawText(docSubtitle, X_RIGHT, y + 21f, docSubTitleRightPaint)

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
            val contLabel = if (summaryByCategory) {
                "LAPORAN ARUS KAS - PER KATEGORI (Lanjutan)"
            } else {
                "LAPORAN ARUS KAS (Lanjutan)"
            }
            c.drawText("${settings.storeName} — $contLabel", MARGIN_X, y + 8f, subtitlePaint)
            drawRightText(c, snapshot.periodDetailLabel.ifBlank { snapshot.period.label }, X_RIGHT, y + 8f, mutedPaint)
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

            val items = if (snapshot.isFullReconciled) {
                listOf(
                    Triple("SALDO AWAL", formatRupiah(snapshot.openingBalance), colorInk),
                    Triple("TOTAL DEBET (MASUK)", formatRupiah(snapshot.totalDebit), colorPrimary),
                    Triple("TOTAL KREDIT (KELUAR)", formatRupiah(snapshot.totalCredit), colorDanger),
                    Triple(
                        "SALDO AKHIR",
                        formatRupiah(snapshot.closingBalance),
                        if (snapshot.closingBalance >= 0L) colorInk else colorDanger
                    )
                )
            } else {
                val firstTitle = if (summaryByCategory) "JUMLAH KATEGORI" else "JUMLAH MUTASI"
                val firstValue = if (summaryByCategory) "${categoryRows.size} Kategori" else "${snapshot.rows.size} Baris"
                listOf(
                    Triple(firstTitle, firstValue, colorInk),
                    Triple("TOTAL DEBET (MASUK)", formatRupiah(snapshot.totalDebit), colorPrimary),
                    Triple("TOTAL KREDIT (KELUAR)", formatRupiah(snapshot.totalCredit), colorDanger),
                    Triple(
                        "SELISIH (D - K)",
                        formatRupiah(snapshot.netChange),
                        if (snapshot.netChange >= 0L) colorPrimary else colorDanger
                    )
                )
            }

            items.forEachIndexed { idx, (label, value, color) ->
                val left = MARGIN_X + idx * (cardW + gap)
                val rect = RectF(left, y, left + cardW, y + cardH)
                c.drawRoundRect(rect, 5f, 5f, cardBgPaint)
                c.drawRoundRect(rect, 5f, 5f, borderStrokePaint)
                // Left accent bar
                val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    style = Paint.Style.FILL
                }
                c.drawRoundRect(RectF(left, y + 6f, left + 2.5f, y + cardH - 6f), 1.5f, 1.5f, accent)

                val lblPaint = Paint(metaPaint).apply {
                    textSize = 6.2f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                c.drawText(label, left + 8f, y + 13f, lblPaint)

                val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    textSize = 9.0f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                // Shrink slightly if long nominal
                val maxTextW = cardW - 14f
                while (valPaint.measureText(value) > maxTextW && valPaint.textSize > 6.5f) {
                    valPaint.textSize -= 0.4f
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
            c.drawText("Keterangan / Akun / Ref", X_DESC + 5f, y + 14f, thPaint)
            drawRightText(c, "Debet (Rp)", X_DEBIT + COL_DEBIT - 5f, y + 14f, thPaint)
            drawRightText(c, "Kredit (Rp)", X_CREDIT + COL_CREDIT - 5f, y + 14f, thPaint)
            drawRightText(c, "Saldo (Rp)", X_BALANCE + COL_BALANCE - 5f, y + 14f, thPaint)

            // Subtle vertical separators in header
            val headerSep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(70, 255, 255, 255)
                strokeWidth = 0.6f
            }
            listOf(X_DATE, X_DESC, X_DEBIT, X_CREDIT, X_BALANCE).forEach { sx ->
                c.drawLine(sx, y, sx, y + rowH, headerSep)
            }

            y += rowH
        }

        private fun drawVerticalGrid(c: Canvas, topY: Float, bottomY: Float) {
            listOf(X_NO, X_DATE, X_DESC, X_DEBIT, X_CREDIT, X_BALANCE, X_RIGHT).forEach { sx ->
                c.drawLine(sx, topY, sx, bottomY, gridLinePaint)
            }
        }

        private fun drawOpeningBalanceRow() {
            val rowH = 19f
            ensureSpace(rowH) { drawTableHeader() }
            val c = canvas ?: return
            c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, openingFillPaint)
            drawVerticalGrid(c, y, y + rowH)
            c.drawLine(MARGIN_X, y + rowH, X_RIGHT, y + rowH, borderStrokePaint)

            c.drawText("Saldo Awal Periode (${snapshot.cashboxLabel})", X_DESC + 5f, y + 12.5f, bodyBoldPaint)
            drawRightText(c, "-", X_DEBIT + COL_DEBIT - 5f, y + 12.5f, mutedPaint)
            drawRightText(c, "-", X_CREDIT + COL_CREDIT - 5f, y + 12.5f, mutedPaint)
            val balPaint = Paint(monoBoldPaint).apply {
                color = if (snapshot.openingBalance >= 0L) colorInk else colorDanger
            }
            drawRightText(c, formatBalanceAmount(snapshot.openingBalance), X_BALANCE + COL_BALANCE - 5f, y + 12.5f, balPaint)
            y += rowH
        }

        private fun drawEmptyTableRow(forCategory: Boolean) {
            val rowH = 34f
            ensureSpace(rowH) {
                if (forCategory) drawCategoryTableHeader() else drawTableHeader()
            }
            val c = canvas ?: return
            c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, zebraFillPaint)
            c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, borderStrokePaint)
            val emptyMessage = if (forCategory) {
                "Belum ada ringkasan kategori arus kas pada filter dan periode yang dipilih."
            } else {
                "Belum ada mutasi arus kas pada filter dan periode yang dipilih."
            }
            drawCenteredText(
                c,
                emptyMessage,
                MARGIN_X + CONTENT_WIDTH / 2f,
                y + 20f,
                mutedPaint
            )
            y += rowH
        }

        private fun drawCategoryTableHeader() {
            ensureSpace(24f)
            val c = canvas ?: return
            val rowH = 22f
            c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, headerBarPaint)

            drawCenteredText(c, "No", catXNo + catColNo / 2f, y + 14f, thPaint)
            c.drawText("Kategori Transaksi", catXName + 6f, y + 14f, thPaint)
            drawCenteredText(c, "Jml", catXCount + catColCount / 2f, y + 14f, thPaint)
            drawRightText(c, "Debet (Rp)", catXDebit + catColDebit - 6f, y + 14f, thPaint)
            drawRightText(c, "Kredit (Rp)", catXCredit + catColCredit - 6f, y + 14f, thPaint)
            drawRightText(c, "Selisih (Rp)", catXNet + catColNet - 6f, y + 14f, thPaint)

            val headerSep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(70, 255, 255, 255)
                strokeWidth = 0.6f
            }
            listOf(catXName, catXCount, catXDebit, catXCredit, catXNet).forEach { sx ->
                c.drawLine(sx, y, sx, y + rowH, headerSep)
            }
            y += rowH
        }

        private fun drawCategoryVerticalGrid(c: Canvas, topY: Float, bottomY: Float) {
            listOf(catXNo, catXName, catXCount, catXDebit, catXCredit, catXNet, X_RIGHT).forEach { sx ->
                c.drawLine(sx, topY, sx, bottomY, gridLinePaint)
            }
        }

        private fun drawCategoryRow(row: CashFlowCategoryLedgerRow, isEven: Boolean) {
            val nameMaxW = catColName - 12f
            val nameLines = ReceiptPdfHelper.wrapTextByWidth(row.categoryLabel.ifBlank { "Lainnya" }, nameMaxW) {
                bodyBoldPaint.measureText(it)
            }
            val rowH = maxOf(22f, nameLines.size * 10f + 10f)
            ensureSpace(rowH) { drawCategoryTableHeader() }

            val c = canvas ?: return
            if (isEven) {
                c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, zebraFillPaint)
            }
            drawCategoryVerticalGrid(c, y, y + rowH)
            c.drawLine(MARGIN_X, y + rowH, X_RIGHT, y + rowH, gridLinePaint)

            drawCenteredText(c, row.no.toString(), catXNo + catColNo / 2f, y + 13f, bodyPaint)

            var ty = y + 13f
            nameLines.forEach { line ->
                c.drawText(line, catXName + 6f, ty, bodyBoldPaint)
                ty += 10f
            }

            drawCenteredText(c, row.transactionCount.toString(), catXCount + catColCount / 2f, y + 13f, monoPaint)

            val debitPaint = if (row.totalDebit > 0L) {
                Paint(monoPaint).apply { color = colorPrimary }
            } else {
                mutedPaint
            }
            drawRightText(c, formatAccountingAmount(row.totalDebit), catXDebit + catColDebit - 6f, y + 13f, debitPaint)

            val creditPaint = if (row.totalCredit > 0L) {
                Paint(monoPaint).apply { color = colorDanger }
            } else {
                mutedPaint
            }
            drawRightText(c, formatAccountingAmount(row.totalCredit), catXCredit + catColCredit - 6f, y + 13f, creditPaint)

            val netPaint = Paint(monoBoldPaint).apply {
                color = if (row.netAmount >= 0L) colorPrimary else colorDanger
            }
            drawRightText(c, formatBalanceAmount(row.netAmount), catXNet + catColNet - 6f, y + 13f, netPaint)

            y += rowH
        }

        private fun drawCategoryTotalsAndClosingRows() {
            val totalRowH = 22f
            val closingRowH = 22f
            ensureSpace(totalRowH + closingRowH + 8f) { drawCategoryTableHeader() }
            val c = canvas ?: return

            // Total row
            c.drawRect(MARGIN_X, y, X_RIGHT, y + totalRowH, totalFillPaint)
            c.drawLine(MARGIN_X, y, X_RIGHT, y, doubleLinePaint)
            drawCategoryVerticalGrid(c, y, y + totalRowH)
            c.drawLine(MARGIN_X, y + totalRowH, X_RIGHT, y + totalRowH, borderStrokePaint)

            c.drawText("TOTAL KESELURUHAN", catXName + 6f, y + 14f, bodyBoldPaint)
            drawCenteredText(c, snapshot.rows.size.toString(), catXCount + catColCount / 2f, y + 14f, monoBoldPaint)
            val totalDebPaint = Paint(monoBoldPaint).apply { color = colorPrimary }
            val totalCredPaint = Paint(monoBoldPaint).apply { color = colorDanger }
            val totalNetPaint = Paint(monoBoldPaint).apply {
                color = if (snapshot.netChange >= 0L) colorPrimary else colorDanger
            }
            drawRightText(c, formatBalanceAmount(snapshot.totalDebit), catXDebit + catColDebit - 6f, y + 14f, totalDebPaint)
            drawRightText(c, formatBalanceAmount(snapshot.totalCredit), catXCredit + catColCredit - 6f, y + 14f, totalCredPaint)
            drawRightText(c, formatBalanceAmount(snapshot.netChange), catXNet + catColNet - 6f, y + 14f, totalNetPaint)
            y += totalRowH

            // Closing balance / net change row
            val closingLabel = if (snapshot.isFullReconciled) {
                "SALDO AKHIR KAS (${snapshot.cashboxLabel})"
            } else {
                "SELISIH BERSIH (DEBET - KREDIT)"
            }
            val closingValue = if (snapshot.isFullReconciled) snapshot.closingBalance else snapshot.netChange
            c.drawRect(MARGIN_X, y, X_RIGHT, y + closingRowH, openingFillPaint)
            drawCategoryVerticalGrid(c, y, y + closingRowH)

            c.drawText(closingLabel, catXName + 6f, y + 14f, bodyBoldPaint)
            val closingPaint = Paint(monoBoldPaint).apply {
                color = if (closingValue >= 0L) colorPrimary else colorDanger
                textSize = 8.2f
            }
            drawRightText(c, formatRupiah(closingValue), catXNet + catColNet - 6f, y + 14f, closingPaint)

            c.drawLine(MARGIN_X, y + closingRowH, X_RIGHT, y + closingRowH, doubleLinePaint)
            c.drawLine(MARGIN_X, y + closingRowH + 2.2f, X_RIGHT, y + closingRowH + 2.2f, doubleLinePaint)
            y += closingRowH + 10f
        }

        private fun drawLedgerRow(row: CashFlowLedgerRow, isEven: Boolean) {
            val cf = row.entry
            val descMaxW = COL_DESC - 10f
            val descLines = ReceiptPdfHelper.wrapTextByWidth(cf.description.ifBlank { "-" }, descMaxW) {
                bodyBoldPaint.measureText(it)
            }
            val metaParts = buildList {
                add(cf.cashboxName.ifBlank { "Kas" })
                add(humanCategory(cf.category))
                if (cf.referenceNo.isNotBlank()) add("Ref: ${cf.referenceNo}")
                if (cf.operatorName.isNotBlank()) add(cf.operatorName)
            }.joinToString(" • ")
            val metaLines = ReceiptPdfHelper.wrapTextByWidth(metaParts, descMaxW) { metaPaint.measureText(it) }

            val textBlockH = descLines.size * 9.5f + metaLines.size * 8.5f + 9f
            val rowH = maxOf(24f, textBlockH)
            ensureSpace(rowH) { drawTableHeader() }

            val c = canvas ?: return
            if (isEven) {
                c.drawRect(MARGIN_X, y, X_RIGHT, y + rowH, zebraFillPaint)
            }
            drawVerticalGrid(c, y, y + rowH)
            c.drawLine(MARGIN_X, y + rowH, X_RIGHT, y + rowH, gridLinePaint)

            // No
            drawCenteredText(c, row.no.toString(), X_NO + COL_NO / 2f, y + 12f, bodyPaint)

            // Date & time
            c.drawText(formatShortDate(cf.timestamp), X_DATE + 5f, y + 11.5f, bodyPaint)
            val timeStr = formatShortTime(cf.timestamp)
            if (timeStr.isNotEmpty()) {
                c.drawText(timeStr, X_DATE + 5f, y + 20f, metaPaint)
            }

            // Description + metadata
            var ty = y + 10.5f
            descLines.forEach { line ->
                c.drawText(line, X_DESC + 5f, ty, bodyBoldPaint)
                ty += 9.5f
            }
            metaLines.forEach { line ->
                c.drawText(line, X_DESC + 5f, ty, metaPaint)
                ty += 8.5f
            }

            // Debet
            val debitPaint = if (row.debit > 0L) {
                Paint(monoPaint).apply { color = colorPrimary }
            } else {
                mutedPaint
            }
            drawRightText(c, formatAccountingAmount(row.debit), X_DEBIT + COL_DEBIT - 5f, y + 12f, debitPaint)

            // Kredit
            val creditPaint = if (row.credit > 0L) {
                Paint(monoPaint).apply { color = colorDanger }
            } else {
                mutedPaint
            }
            drawRightText(c, formatAccountingAmount(row.credit), X_CREDIT + COL_CREDIT - 5f, y + 12f, creditPaint)

            // Saldo
            val balPaint = Paint(monoBoldPaint).apply {
                color = if (row.runningBalance >= 0L) colorInk else colorDanger
            }
            drawRightText(c, formatBalanceAmount(row.runningBalance), X_BALANCE + COL_BALANCE - 5f, y + 12f, balPaint)

            y += rowH
        }

        private fun drawTotalsAndClosingRows() {
            val totalRowH = 22f
            val closingRowH = 22f
            ensureSpace(totalRowH + closingRowH + 8f) { drawTableHeader() }
            val c = canvas ?: return

            // Total Mutasi Row
            c.drawRect(MARGIN_X, y, X_RIGHT, y + totalRowH, totalFillPaint)
            c.drawLine(MARGIN_X, y, X_RIGHT, y, doubleLinePaint)
            drawVerticalGrid(c, y, y + totalRowH)
            c.drawLine(MARGIN_X, y + totalRowH, X_RIGHT, y + totalRowH, borderStrokePaint)

            c.drawText("JUMLAH MUTASI (DEBET / KREDIT)", X_DESC + 5f, y + 14f, bodyBoldPaint)
            val totalDebPaint = Paint(monoBoldPaint).apply { color = colorPrimary }
            val totalCredPaint = Paint(monoBoldPaint).apply { color = colorDanger }
            drawRightText(c, formatBalanceAmount(snapshot.totalDebit), X_DEBIT + COL_DEBIT - 5f, y + 14f, totalDebPaint)
            drawRightText(c, formatBalanceAmount(snapshot.totalCredit), X_CREDIT + COL_CREDIT - 5f, y + 14f, totalCredPaint)
            drawRightText(c, formatBalanceAmount(snapshot.netChange), X_BALANCE + COL_BALANCE - 5f, y + 14f, monoBoldPaint)
            y += totalRowH

            // Saldo Akhir Row (double bottom accounting rule)
            val closingLabel = if (snapshot.isFullReconciled) {
                "SALDO AKHIR KAS (${snapshot.cashboxLabel})"
            } else {
                "SELISIH BERSIH (DEBET - KREDIT)"
            }
            val closingValue = if (snapshot.isFullReconciled) snapshot.closingBalance else snapshot.netChange
            c.drawRect(MARGIN_X, y, X_RIGHT, y + closingRowH, openingFillPaint)
            drawVerticalGrid(c, y, y + closingRowH)

            c.drawText(closingLabel, X_DESC + 5f, y + 14f, bodyBoldPaint)
            val closingPaint = Paint(monoBoldPaint).apply {
                color = if (closingValue >= 0L) colorPrimary else colorDanger
                textSize = 8.2f
            }
            drawRightText(c, formatRupiah(closingValue), X_BALANCE + COL_BALANCE - 5f, y + 14f, closingPaint)

            // Classic double underline under closing row
            c.drawLine(MARGIN_X, y + closingRowH, X_RIGHT, y + closingRowH, doubleLinePaint)
            c.drawLine(MARGIN_X, y + closingRowH + 2.2f, X_RIGHT, y + closingRowH + 2.2f, doubleLinePaint)
            y += closingRowH + 10f
        }

        private fun drawAccountingNotes() {
            ensureSpace(26f)
            val c = canvas ?: return
            if (summaryByCategory) {
                c.drawText(
                    "Catatan: Jurnal diperingkas per kategori transaksi. Kolom Debet mencatat uang masuk, kolom Kredit mencatat uang keluar.",
                    MARGIN_X,
                    y + 8f,
                    metaPaint
                )
                c.drawText(
                    "Urutan kategori disusun berdasarkan total volume transaksi terbesar (Debet + Kredit) pada periode yang dipilih.",
                    MARGIN_X,
                    y + 17f,
                    metaPaint
                )
            } else {
                c.drawText(
                    "Catatan: Kolom Debet mencatat uang masuk / penambahan kas, kolom Kredit mencatat uang keluar / pengurangan kas.",
                    MARGIN_X,
                    y + 8f,
                    metaPaint
                )
                c.drawText(
                    "Urutan transaksi disusun kronologis (terlama ke terbaru) untuk perhitungan saldo berjalan seperti buku kas akuntansi.",
                    MARGIN_X,
                    y + 17f,
                    metaPaint
                )
            }
            y += 28f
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

            val sig = signatureBitmap
            if (sig != null && !sig.isRecycled) {
                val sigW = 86f
                val sigH = 30f
                c.drawBitmap(
                    sig,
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
