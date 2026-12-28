package com.kasirkupos.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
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
import com.kasirkupos.ui.screens.SalesReportPeriod
import com.kasirkupos.ui.screens.SalesReportSnapshot
import java.io.File
import java.io.FileOutputStream

object ReportPdfHelper {

    // A4 portrait at 72 dpi (595 x 842 pt)
    private const val PAGE_WIDTH_PT = 595
    private const val PAGE_HEIGHT_PT = 842
    private const val MARGIN_X = 34f
    private const val MARGIN_TOP = 34f
    private const val MARGIN_BOTTOM = 40f
    private const val CONTENT_WIDTH = PAGE_WIDTH_PT - MARGIN_X * 2f

    enum class MetricTone {
        POSITIVE,
        NEGATIVE,
        PRIMARY,
        NEUTRAL
    }

    data class SummaryMetric(
        val label: String,
        val value: String,
        val tone: MetricTone = MetricTone.NEUTRAL
    )

    fun buildDailySummaryMetrics(
        totalOmzet: Long,
        todayExpenses: Long,
        salesCount: Int,
        totalHutang: Long,
        totalPiutang: Long,
        totalCost: Long,
        totalProfit: Long,
        showCostAndProfit: Boolean
    ): List<SummaryMetric> = buildList {
        add(SummaryMetric("Omzet Hari Ini", formatRupiah(totalOmzet), MetricTone.POSITIVE))
        add(SummaryMetric("Pengeluaran", formatRupiah(todayExpenses), MetricTone.NEGATIVE))
        add(SummaryMetric("Jumlah Transaksi", "$salesCount Nota", MetricTone.PRIMARY))
        add(SummaryMetric("Estimasi Bersih", formatRupiah(totalOmzet - todayExpenses), MetricTone.NEUTRAL))
        add(SummaryMetric("Total Hutang", formatRupiah(totalHutang), MetricTone.NEGATIVE))
        add(SummaryMetric("Total Piutang", formatRupiah(totalPiutang), MetricTone.POSITIVE))
        if (showCostAndProfit) {
            add(SummaryMetric("Total Harga Beli", formatRupiah(totalCost), MetricTone.NEUTRAL))
            add(
                SummaryMetric(
                    "Total Laba Penjualan",
                    formatRupiah(totalProfit),
                    if (totalProfit >= 0L) MetricTone.POSITIVE else MetricTone.NEGATIVE
                )
            )
        }
    }

    fun buildSalesSummaryMetrics(
        snapshot: SalesReportSnapshot,
        showCostAndProfit: Boolean
    ): List<SummaryMetric> = buildList {
        add(SummaryMetric("Total Penjualan", formatRupiah(snapshot.totalRevenue), MetricTone.POSITIVE))
        add(
            SummaryMetric(
                "Item Terjual",
                "${snapshot.totalNetQty} pcs (${snapshot.filteredSales.size} Nota)",
                MetricTone.PRIMARY
            )
        )
        if (showCostAndProfit) {
            add(SummaryMetric("Total Harga Beli", formatRupiah(snapshot.totalCost), MetricTone.NEUTRAL))
            add(
                SummaryMetric(
                    "Total Laba",
                    formatRupiah(snapshot.totalProfit),
                    if (snapshot.totalProfit >= 0L) MetricTone.POSITIVE else MetricTone.NEGATIVE
                )
            )
        }
    }

    fun buildMonthlySummaryMetrics(
        totalOmzet: Long,
        totalBeli: Long,
        monthExpenses: Long,
        salesCount: Int,
        totalCost: Long,
        totalProfit: Long,
        showCostAndProfit: Boolean
    ): List<SummaryMetric> = buildList {
        add(SummaryMetric("Penjualan Bulan", formatRupiah(totalOmzet), MetricTone.POSITIVE))
        add(SummaryMetric("Pembelian Stok", formatRupiah(totalBeli), MetricTone.PRIMARY))
        add(SummaryMetric("Beban Operasional", formatRupiah(monthExpenses), MetricTone.NEGATIVE))
        val netFlow = totalOmzet - totalBeli - monthExpenses
        add(
            SummaryMetric(
                "Arus Bersih",
                formatRupiah(netFlow),
                if (netFlow >= 0L) MetricTone.POSITIVE else MetricTone.NEGATIVE
            )
        )
        add(SummaryMetric("Jumlah Transaksi", "$salesCount Nota", MetricTone.PRIMARY))
        if (showCostAndProfit) {
            add(SummaryMetric("Total Harga Beli", formatRupiah(totalCost), MetricTone.NEUTRAL))
            add(
                SummaryMetric(
                    "Total Laba Penjualan",
                    formatRupiah(totalProfit),
                    if (totalProfit >= 0L) MetricTone.POSITIVE else MetricTone.NEGATIVE
                )
            )
        }
    }

    fun buildAnnualSummaryMetrics(
        yearKey: String,
        totalOmzet: Long,
        totalBeli: Long,
        salesCount: Int,
        totalCost: Long,
        totalProfit: Long,
        showCostAndProfit: Boolean
    ): List<SummaryMetric> = buildList {
        add(SummaryMetric("Omzet ($yearKey)", formatRupiah(totalOmzet), MetricTone.POSITIVE))
        add(SummaryMetric("Pembelian ($yearKey)", formatRupiah(totalBeli), MetricTone.PRIMARY))
        add(SummaryMetric("Jumlah Transaksi", "$salesCount Nota", MetricTone.PRIMARY))
        val diff = totalOmzet - totalBeli
        add(
            SummaryMetric(
                "Selisih Omzet - Beli",
                formatRupiah(diff),
                if (diff >= 0L) MetricTone.POSITIVE else MetricTone.NEGATIVE
            )
        )
        if (showCostAndProfit) {
            add(SummaryMetric("Total Harga Beli", formatRupiah(totalCost), MetricTone.NEUTRAL))
            add(
                SummaryMetric(
                    "Total Laba Penjualan",
                    formatRupiah(totalProfit),
                    if (totalProfit >= 0L) MetricTone.POSITIVE else MetricTone.NEGATIVE
                )
            )
        }
    }

    fun generateDailyReportPdfFile(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        todayKey: String,
        todaySales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        todayExpenses: Long,
        totalHutang: Long,
        totalPiutang: Long,
        showCostAndProfit: Boolean
    ): File {
        val allTodayItems = todaySales.flatMap { itemsBySale[it.id].orEmpty() }
        var totalCost = 0L
        var totalSellFromItems = 0L
        allTodayItems.forEach { item ->
            val net = (item.qty - item.returnedQty).coerceAtLeast(0)
            totalCost += item.costPrice * net
            totalSellFromItems += if (item.returnedQty <= 0) item.subtotal else item.unitPrice * net
        }
        val totalProfit = totalSellFromItems - totalCost

        val metrics = buildDailySummaryMetrics(
            totalOmzet = totalOmzet,
            todayExpenses = todayExpenses,
            salesCount = todaySales.size,
            totalHutang = totalHutang,
            totalPiutang = totalPiutang,
            totalCost = totalCost,
            totalProfit = totalProfit,
            showCostAndProfit = showCostAndProfit
        )

        val safeDay = todayKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val outFile = File(context.cacheDir, "laporan_harian_${safeDay}.pdf")

        writePaginatedReportPdf(
            outFile = outFile,
            settings = settings,
            reportTitle = "LAPORAN HARIAN KASIR",
            reportSubtitle = "Tanggal: $todayKey • Dicetak oleh: $operatorName"
        ) { composer ->
            composer.drawSectionTitle("Ringkasan Keuangan Hari Ini")
            composer.drawMetricsGrid(metrics)

            composer.drawSectionTitle("Riwayat Transaksi Hari Ini (${todaySales.size} Nota — Urutan Antrian Terbaru)")
            if (todaySales.isEmpty()) {
                composer.drawMutedParagraph("Belum ada transaksi penjualan pada hari ini.")
            } else {
                todaySales.forEachIndexed { idx, sale ->
                    val items = itemsBySale[sale.id].orEmpty()
                    composer.drawSaleDetailBlock(
                        index = idx + 1,
                        sale = sale,
                        items = items,
                        showCostAndProfit = showCostAndProfit
                    )
                }
            }
        }
        return outFile
    }

    fun buildInvoiceHistorySubtitleSuffix(includeInvoiceHistory: Boolean): String =
        if (includeInvoiceHistory) "" else " • Tanpa Riwayat Per Nota"

    fun generateSalesReportPdfFile(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        period: SalesReportPeriod,
        searchQuery: String,
        snapshot: SalesReportSnapshot,
        showCostAndProfit: Boolean,
        periodLabelOverride: String? = null,
        includeInvoiceHistory: Boolean = true
    ): File {
        val metrics = buildSalesSummaryMetrics(snapshot = snapshot, showCostAndProfit = showCostAndProfit)
        val effectivePeriodLabel = periodLabelOverride?.takeIf { it.isNotBlank() } ?: period.label
        val subtitleParts = buildList {
            add("Periode: $effectivePeriodLabel")
            if (searchQuery.isNotBlank()) add("Filter: \"${searchQuery.trim()}\"")
            if (!includeInvoiceHistory) add("Tanpa Riwayat Per Nota")
            add("Dicetak oleh: $operatorName")
        }
        val safePeriod = effectivePeriodLabel.replace(Regex("[^A-Za-z0-9_-]"), "_").lowercase()
        val modeSuffix = if (includeInvoiceHistory) "" else "_ringkas"
        val outFile = createUniqueReportPdfFile(
            context = context,
            prefix = "laporan_penjualan_${safePeriod}${modeSuffix}"
        )

        writePaginatedReportPdf(
            outFile = outFile,
            settings = settings,
            reportTitle = "LAPORAN PENJUALAN",
            reportSubtitle = subtitleParts.joinToString(" • ")
        ) { composer ->
            composer.drawSectionTitle("Ringkasan Penjualan")
            composer.drawMetricsGrid(metrics)

            composer.drawSectionTitle("Barang Paling Banyak Terjual (Top Terlaris)")
            if (snapshot.topSellingProducts.isEmpty()) {
                composer.drawMutedParagraph("Belum ada data barang terjual pada periode ini.")
            } else {
                composer.drawTopSellingTable(
                    topProducts = snapshot.topSellingProducts,
                    showCostAndProfit = showCostAndProfit
                )
            }

            composer.drawSectionTitle("Rincian Penjualan Per Item (${snapshot.itemSummaries.size} Item)")
            if (snapshot.itemSummaries.isEmpty()) {
                composer.drawMutedParagraph("Belum ada item barang terjual pada periode ini.")
            } else {
                composer.drawItemSummaryTable(
                    rows = snapshot.itemSummaries,
                    showCostAndProfit = showCostAndProfit
                )
            }

            if (includeInvoiceHistory) {
                composer.drawSectionTitle("Riwayat Per Nota (${snapshot.filteredSales.size} Nota — Urutan Antrian Terbaru)")
                if (snapshot.filteredSales.isEmpty()) {
                    composer.drawMutedParagraph("Belum ada nota penjualan pada periode ini.")
                } else {
                    snapshot.filteredSales.forEachIndexed { idx, sale ->
                        val items = snapshot.itemsBySale[sale.id].orEmpty()
                        composer.drawSaleDetailBlock(
                            index = idx + 1,
                            sale = sale,
                            items = items,
                            showCostAndProfit = showCostAndProfit
                        )
                    }
                }
            }
        }
        return outFile
    }

    private fun computeSalesCostAndProfit(
        salesList: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>
    ): Pair<Long, Long> {
        val allItems = salesList.flatMap { itemsBySale[it.id].orEmpty() }
        var totalCost = 0L
        var totalSell = 0L
        allItems.forEach { item ->
            val net = (item.qty - item.returnedQty).coerceAtLeast(0)
            totalCost += item.costPrice * net
            totalSell += if (item.returnedQty <= 0) item.subtotal else item.unitPrice * net
        }
        return totalCost to (totalSell - totalCost)
    }

    fun generateMonthlyReportPdfFile(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        monthKey: String,
        monthLabel: String,
        monthSales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        totalBeli: Long,
        monthExpenses: Long,
        dailyBars: List<Pair<String, Long>>,
        showCostAndProfit: Boolean,
        includeInvoiceHistory: Boolean = true
    ): File {
        val (totalCost, totalProfit) = computeSalesCostAndProfit(monthSales, itemsBySale)
        val metrics = buildMonthlySummaryMetrics(
            totalOmzet = totalOmzet,
            totalBeli = totalBeli,
            monthExpenses = monthExpenses,
            salesCount = monthSales.size,
            totalCost = totalCost,
            totalProfit = totalProfit,
            showCostAndProfit = showCostAndProfit
        )

        val safeMonth = monthKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val modeSuffix = if (includeInvoiceHistory) "" else "_ringkas"
        val outFile = createUniqueReportPdfFile(
            context = context,
            prefix = "laporan_bulanan_${safeMonth}${modeSuffix}"
        )

        writePaginatedReportPdf(
            outFile = outFile,
            settings = settings,
            reportTitle = "LAPORAN BULANAN",
            reportSubtitle = "Periode: $monthLabel ($monthKey)${buildInvoiceHistorySubtitleSuffix(includeInvoiceHistory)} • Dicetak oleh: $operatorName"
        ) { composer ->
            composer.drawSectionTitle("Ringkasan Keuangan ($monthLabel)")
            composer.drawMetricsGrid(metrics)

            composer.drawSectionTitle("Rekap Omzet Harian ($monthLabel)")
            if (dailyBars.isEmpty()) {
                composer.drawMutedParagraph("Belum ada data omzet harian pada $monthLabel.")
            } else {
                composer.drawPeriodBreakdownTable(
                    periodHeader = "Tanggal",
                    rows = dailyBars.map { (day, amt) -> "Tanggal $day" to amt }
                )
            }

            if (includeInvoiceHistory) {
                composer.drawSectionTitle("Riwayat Transaksi ($monthLabel • ${monthSales.size} Nota)")
                if (monthSales.isEmpty()) {
                    composer.drawMutedParagraph("Belum ada transaksi penjualan pada bulan $monthLabel.")
                } else {
                    monthSales.forEachIndexed { idx, sale ->
                        composer.drawSaleDetailBlock(
                            index = idx + 1,
                            sale = sale,
                            items = itemsBySale[sale.id].orEmpty(),
                            showCostAndProfit = showCostAndProfit
                        )
                    }
                }
            }
        }
        return outFile
    }

    fun generateAnnualReportPdfFile(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        yearKey: String,
        yearSales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        totalBeli: Long,
        monthlyBars: List<Pair<String, Long>>,
        showCostAndProfit: Boolean,
        includeInvoiceHistory: Boolean = true
    ): File {
        val (totalCost, totalProfit) = computeSalesCostAndProfit(yearSales, itemsBySale)
        val metrics = buildAnnualSummaryMetrics(
            yearKey = yearKey,
            totalOmzet = totalOmzet,
            totalBeli = totalBeli,
            salesCount = yearSales.size,
            totalCost = totalCost,
            totalProfit = totalProfit,
            showCostAndProfit = showCostAndProfit
        )

        val safeYear = yearKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val modeSuffix = if (includeInvoiceHistory) "" else "_ringkas"
        val outFile = createUniqueReportPdfFile(
            context = context,
            prefix = "laporan_tahunan_${safeYear}${modeSuffix}"
        )

        writePaginatedReportPdf(
            outFile = outFile,
            settings = settings,
            reportTitle = "LAPORAN TAHUNAN",
            reportSubtitle = "Tahun: $yearKey${buildInvoiceHistorySubtitleSuffix(includeInvoiceHistory)} • Dicetak oleh: $operatorName"
        ) { composer ->
            composer.drawSectionTitle("Ringkasan Keuangan Tahun $yearKey")
            composer.drawMetricsGrid(metrics)

            composer.drawSectionTitle("Performa Penjualan 12 Bulan ($yearKey)")
            composer.drawPeriodBreakdownTable(
                periodHeader = "Bulan",
                rows = monthlyBars.map { (m, amt) -> "$m $yearKey" to amt }
            )

            if (includeInvoiceHistory) {
                composer.drawSectionTitle("Riwayat Transaksi Tahun $yearKey (${yearSales.size} Nota)")
                if (yearSales.isEmpty()) {
                    composer.drawMutedParagraph("Belum ada transaksi penjualan pada tahun $yearKey.")
                } else {
                    yearSales.forEachIndexed { idx, sale ->
                        composer.drawSaleDetailBlock(
                            index = idx + 1,
                            sale = sale,
                            items = itemsBySale[sale.id].orEmpty(),
                            showCostAndProfit = showCostAndProfit
                        )
                    }
                }
            }
        }
        return outFile
    }

    fun printDailyReportPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        todayKey: String,
        todaySales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        todayExpenses: Long,
        totalHutang: Long,
        totalPiutang: Long,
        showCostAndProfit: Boolean
    ) {
        try {
            val pdfFile = generateDailyReportPdfFile(
                context = context,
                settings = settings,
                operatorName = operatorName,
                todayKey = todayKey,
                todaySales = todaySales,
                itemsBySale = itemsBySale,
                totalOmzet = totalOmzet,
                todayExpenses = todayExpenses,
                totalHutang = totalHutang,
                totalPiutang = totalPiutang,
                showCostAndProfit = showCostAndProfit
            )
            launchA4PdfPrintJob(
                context = context,
                pdfFile = pdfFile,
                jobName = "Laporan_Harian_${todayKey}"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal mencetak laporan PDF: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareDailyReportPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        todayKey: String,
        todaySales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        todayExpenses: Long,
        totalHutang: Long,
        totalPiutang: Long,
        showCostAndProfit: Boolean
    ) {
        try {
            val pdfFile = generateDailyReportPdfFile(
                context = context,
                settings = settings,
                operatorName = operatorName,
                todayKey = todayKey,
                todaySales = todaySales,
                itemsBySale = itemsBySale,
                totalOmzet = totalOmzet,
                todayExpenses = todayExpenses,
                totalHutang = totalHutang,
                totalPiutang = totalPiutang,
                showCostAndProfit = showCostAndProfit
            )
            sharePdfFile(
                context = context,
                pdfFile = pdfFile,
                subject = "Laporan Harian $todayKey - ${settings.storeName}",
                chooserTitle = "Bagikan Laporan Harian PDF"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membuat PDF laporan: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun printSalesReportPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        period: SalesReportPeriod,
        searchQuery: String,
        snapshot: SalesReportSnapshot,
        showCostAndProfit: Boolean,
        periodLabelOverride: String? = null,
        includeInvoiceHistory: Boolean = true
    ) {
        try {
            val effectiveLabel = periodLabelOverride?.takeIf { it.isNotBlank() } ?: period.label
            val pdfFile = generateSalesReportPdfFile(
                context = context,
                settings = settings,
                operatorName = operatorName,
                period = period,
                searchQuery = searchQuery,
                snapshot = snapshot,
                showCostAndProfit = showCostAndProfit,
                periodLabelOverride = effectiveLabel,
                includeInvoiceHistory = includeInvoiceHistory
            )
            val modeSuffix = if (includeInvoiceHistory) "" else "_Ringkas"
            launchA4PdfPrintJob(
                context = context,
                pdfFile = pdfFile,
                jobName = "Laporan_Penjualan_${effectiveLabel.replace(Regex("[^A-Za-z0-9_-]"), "_")}$modeSuffix"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal mencetak laporan PDF: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareSalesReportPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        period: SalesReportPeriod,
        searchQuery: String,
        snapshot: SalesReportSnapshot,
        showCostAndProfit: Boolean,
        periodLabelOverride: String? = null,
        includeInvoiceHistory: Boolean = true
    ) {
        try {
            val effectiveLabel = periodLabelOverride?.takeIf { it.isNotBlank() } ?: period.label
            val pdfFile = generateSalesReportPdfFile(
                context = context,
                settings = settings,
                operatorName = operatorName,
                period = period,
                searchQuery = searchQuery,
                snapshot = snapshot,
                showCostAndProfit = showCostAndProfit,
                periodLabelOverride = effectiveLabel,
                includeInvoiceHistory = includeInvoiceHistory
            )
            sharePdfFile(
                context = context,
                pdfFile = pdfFile,
                subject = "Laporan Penjualan ($effectiveLabel) - ${settings.storeName}",
                chooserTitle = "Bagikan Laporan Penjualan PDF"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membuat PDF laporan: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun printMonthlyReportPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        monthKey: String,
        monthLabel: String,
        monthSales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        totalBeli: Long,
        monthExpenses: Long,
        dailyBars: List<Pair<String, Long>>,
        showCostAndProfit: Boolean,
        includeInvoiceHistory: Boolean = true
    ) {
        try {
            val pdfFile = generateMonthlyReportPdfFile(
                context = context,
                settings = settings,
                operatorName = operatorName,
                monthKey = monthKey,
                monthLabel = monthLabel,
                monthSales = monthSales,
                itemsBySale = itemsBySale,
                totalOmzet = totalOmzet,
                totalBeli = totalBeli,
                monthExpenses = monthExpenses,
                dailyBars = dailyBars,
                showCostAndProfit = showCostAndProfit,
                includeInvoiceHistory = includeInvoiceHistory
            )
            val modeSuffix = if (includeInvoiceHistory) "" else "_Ringkas"
            launchA4PdfPrintJob(
                context = context,
                pdfFile = pdfFile,
                jobName = "Laporan_Bulanan_${monthKey}$modeSuffix"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal mencetak laporan PDF: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareMonthlyReportPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        monthKey: String,
        monthLabel: String,
        monthSales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        totalBeli: Long,
        monthExpenses: Long,
        dailyBars: List<Pair<String, Long>>,
        showCostAndProfit: Boolean,
        includeInvoiceHistory: Boolean = true
    ) {
        try {
            val pdfFile = generateMonthlyReportPdfFile(
                context = context,
                settings = settings,
                operatorName = operatorName,
                monthKey = monthKey,
                monthLabel = monthLabel,
                monthSales = monthSales,
                itemsBySale = itemsBySale,
                totalOmzet = totalOmzet,
                totalBeli = totalBeli,
                monthExpenses = monthExpenses,
                dailyBars = dailyBars,
                showCostAndProfit = showCostAndProfit,
                includeInvoiceHistory = includeInvoiceHistory
            )
            sharePdfFile(
                context = context,
                pdfFile = pdfFile,
                subject = "Laporan Bulanan $monthLabel - ${settings.storeName}",
                chooserTitle = "Bagikan Laporan Bulanan PDF"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membuat PDF laporan: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun printAnnualReportPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        yearKey: String,
        yearSales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        totalBeli: Long,
        monthlyBars: List<Pair<String, Long>>,
        showCostAndProfit: Boolean,
        includeInvoiceHistory: Boolean = true
    ) {
        try {
            val pdfFile = generateAnnualReportPdfFile(
                context = context,
                settings = settings,
                operatorName = operatorName,
                yearKey = yearKey,
                yearSales = yearSales,
                itemsBySale = itemsBySale,
                totalOmzet = totalOmzet,
                totalBeli = totalBeli,
                monthlyBars = monthlyBars,
                showCostAndProfit = showCostAndProfit,
                includeInvoiceHistory = includeInvoiceHistory
            )
            val modeSuffix = if (includeInvoiceHistory) "" else "_Ringkas"
            launchA4PdfPrintJob(
                context = context,
                pdfFile = pdfFile,
                jobName = "Laporan_Tahunan_${yearKey}$modeSuffix"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal mencetak laporan PDF: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareAnnualReportPdf(
        context: Context,
        settings: StoreSettingsEntity,
        operatorName: String,
        yearKey: String,
        yearSales: List<SaleEntity>,
        itemsBySale: Map<Long, List<SaleItemEntity>>,
        totalOmzet: Long,
        totalBeli: Long,
        monthlyBars: List<Pair<String, Long>>,
        showCostAndProfit: Boolean,
        includeInvoiceHistory: Boolean = true
    ) {
        try {
            val pdfFile = generateAnnualReportPdfFile(
                context = context,
                settings = settings,
                operatorName = operatorName,
                yearKey = yearKey,
                yearSales = yearSales,
                itemsBySale = itemsBySale,
                totalOmzet = totalOmzet,
                totalBeli = totalBeli,
                monthlyBars = monthlyBars,
                showCostAndProfit = showCostAndProfit,
                includeInvoiceHistory = includeInvoiceHistory
            )
            sharePdfFile(
                context = context,
                pdfFile = pdfFile,
                subject = "Laporan Tahunan $yearKey - ${settings.storeName}",
                chooserTitle = "Bagikan Laporan Tahunan PDF"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Gagal membuat PDF laporan: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    internal fun createUniqueReportPdfFile(context: Context, prefix: String): File {
        val reportsDir = File(context.cacheDir, "pdf_reports").apply { mkdirs() }
        cleanupOldReportPdfFiles(reportsDir)
        val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_").trim('_').ifBlank { "laporan" }.take(64)
        val stamp = "${System.currentTimeMillis()}_${System.nanoTime() and 0xFFFFFL}"
        return File(reportsDir, "${safePrefix}_${stamp}.pdf")
    }

    internal fun writePdfDocumentAtomically(pdf: PdfDocument, outFile: File) {
        val parent = outFile.parentFile ?: error("Folder penyimpanan PDF tidak tersedia")
        parent.mkdirs()
        val tmpFile = File(parent, "${outFile.name}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                pdf.writeTo(fos)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        }
    }

    private fun cleanupOldReportPdfFiles(reportsDir: File) {
        runCatching {
            val now = System.currentTimeMillis()
            val files = reportsDir.listFiles { f ->
                f.isFile && (f.name.endsWith(".pdf") || f.name.endsWith(".tmp"))
            } ?: return@runCatching
            // Keep the 15 newest files and avoid deleting recent files still in use by Print/Share
            files.sortedByDescending { it.lastModified() }
                .drop(15)
                .forEach { file ->
                    if (now - file.lastModified() > 30L * 60L * 1000L) {
                        file.delete()
                    }
                }
        }
    }

    private tailrec fun Context.findActivityOrSelf(): Context = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext?.findActivityOrSelf() ?: this
        else -> this
    }

    internal fun sharePdfFile(
        context: Context,
        pdfFile: File,
        subject: String,
        chooserTitle: String
    ) {
        if (!pdfFile.exists() || pdfFile.length() == 0L) {
            Toast.makeText(context, "File PDF tidak ditemukan atau kosong", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    internal fun launchA4PdfPrintJob(
        context: Context,
        pdfFile: File,
        jobName: String
    ) {
        val targetFile = File(pdfFile.absolutePath)
        if (!targetFile.exists() || targetFile.length() == 0L) {
            Toast.makeText(context, "File PDF tidak ditemukan atau kosong", Toast.LENGTH_SHORT).show()
            return
        }

        val printHost = context.findActivityOrSelf()
        val printManager = printHost.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Layanan cetak sistem tidak tersedia", Toast.LENGTH_SHORT).show()
            return
        }

        val pageCount = countPdfPagesEstimate(targetFile)
        val printAttributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()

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
                if (!targetFile.exists() || targetFile.length() == 0L) {
                    callback.onLayoutFailed("File PDF tidak ditemukan atau kosong")
                    return
                }
                val info = PrintDocumentInfo.Builder(targetFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pageCount)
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
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                        return
                    }
                    if (!targetFile.exists() || targetFile.length() == 0L) {
                        callback.onWriteFailed("File PDF tidak ditemukan atau kosong")
                        return
                    }
                    targetFile.inputStream().use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                            output.flush()
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message ?: "Gagal menulis data cetak PDF")
                }
            }
        }

        runCatching {
            printManager.print(jobName, adapter, printAttributes)
        }.onFailure { err ->
            Toast.makeText(context, "Gagal membuka cetak PDF: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun countPdfPagesEstimate(pdfFile: File): Int {
        if (!pdfFile.exists() || pdfFile.length() == 0L) return PrintDocumentInfo.PAGE_COUNT_UNKNOWN
        return runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount > 0) renderer.pageCount else PrintDocumentInfo.PAGE_COUNT_UNKNOWN
                }
            }
        }.getOrElse {
            runCatching {
                val content = pdfFile.readBytes().toString(Charsets.ISO_8859_1)
                val count = Regex("/Type\\s*/Page\\b").findAll(content).count()
                if (count > 0) count else PrintDocumentInfo.PAGE_COUNT_UNKNOWN
            }.getOrDefault(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
        }
    }

    private fun writePaginatedReportPdf(
        outFile: File,
        settings: StoreSettingsEntity,
        reportTitle: String,
        reportSubtitle: String,
        render: (PdfComposer) -> Unit
    ) {
        val pdf = PdfDocument()
        val composer = PdfComposer(
            pdf = pdf,
            settings = settings,
            reportTitle = reportTitle,
            reportSubtitle = reportSubtitle
        )
        try {
            composer.startFirstPage()
            render(composer)
            composer.finishCurrentPage()
            writePdfDocumentAtomically(pdf, outFile)
        } finally {
            pdf.close()
        }
    }

    private class PdfComposer(
        private val pdf: PdfDocument,
        private val settings: StoreSettingsEntity,
        private val reportTitle: String,
        private val reportSubtitle: String
    ) {
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var pageNumber = 0
        private var y = MARGIN_TOP

        private val printedTimestampText = formatReceiptFooterTimestamp(System.currentTimeMillis())
        private val storeLogo: Bitmap? = loadBitmap(settings.storeLogoPath)

        private val storeNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 110, 79)
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        private val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 8f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        private val monoBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 8.2f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        private val tableHeaderTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(248, 250, 252)
            style = Paint.Style.FILL
        }
        private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        private val headerBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 110, 79)
            style = Paint.Style.FILL
        }
        private val zebraRowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(241, 245, 249)
            style = Paint.Style.FILL
        }
        private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(226, 232, 240)
            strokeWidth = 0.7f
        }

        fun startFirstPage() {
            newPage(fullHeader = true)
        }

        fun finishCurrentPage() {
            val page = currentPage ?: return
            val c = canvas ?: return
            val footerY = PAGE_HEIGHT_PT - 18f
            c.drawLine(MARGIN_X, footerY - 12f, PAGE_WIDTH_PT - MARGIN_X, footerY - 12f, dividerPaint)
            c.drawText(printedTimestampText, MARGIN_X, footerY, mutedPaint)
            val pageStr = "Halaman $pageNumber"
            val pageW = mutedPaint.measureText(pageStr)
            c.drawText(pageStr, PAGE_WIDTH_PT - MARGIN_X - pageW, footerY, mutedPaint)
            pdf.finishPage(page)
            currentPage = null
            canvas = null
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
                val dest = RectF(MARGIN_X, y - 2f, MARGIN_X + logoSize, y - 2f + logoSize)
                c.drawBitmap(storeLogo, null, dest, null)
                textLeftX += logoSize + 10f
            }

            c.drawText(settings.storeName.uppercase(), textLeftX, y + 10f, storeNamePaint)
            c.drawText(reportTitle, PAGE_WIDTH_PT - MARGIN_X, y + 10f, titlePaint)

            var leftY = y + 22f
            if (settings.tagline.isNotBlank()) {
                c.drawText(settings.tagline, textLeftX, leftY, subtitlePaint)
                leftY += 11f
            }
            val addrParts = listOf(settings.address, settings.city, settings.postalCode).filter { it.isNotBlank() }
            if (addrParts.isNotEmpty()) {
                c.drawText(addrParts.joinToString(", "), textLeftX, leftY, mutedPaint)
                leftY += 10.5f
            }
            if (settings.phone.isNotBlank()) {
                c.drawText("Telp: ${settings.phone}", textLeftX, leftY, mutedPaint)
                leftY += 10.5f
            }

            y = maxOf(leftY, if (storeLogo != null) y + 40f else leftY) + 4f
            val accentDivider = Paint(headerBarPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            }
            c.drawLine(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y, accentDivider)
            y += 13f
            val subLines = ReceiptPdfHelper.wrapTextByWidth(reportSubtitle, CONTENT_WIDTH) { subtitlePaint.measureText(it) }
            subLines.forEach { line ->
                c.drawText(line, MARGIN_X, y, subtitlePaint)
                y += 11f
            }
            y += 6f
        }

        private fun drawContinuationHeader() {
            val c = canvas ?: return
            c.drawText("${settings.storeName} — $reportTitle (Lanjutan)", MARGIN_X, y + 8f, subtitlePaint)
            y += 15f
            c.drawLine(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y, dividerPaint)
            y += 12f
        }

        fun drawSectionTitle(title: String) {
            ensureSpace(26f)
            val c = canvas ?: return
            y += 4f
            c.drawRect(MARGIN_X, y - 9f, MARGIN_X + 3.5f, y + 3f, headerBarPaint)
            c.drawText(title, MARGIN_X + 9f, y, sectionPaint)
            y += 10f
            c.drawLine(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y, dividerPaint)
            y += 10f
        }

        fun drawMutedParagraph(text: String) {
            val lines = ReceiptPdfHelper.wrapTextByWidth(text, CONTENT_WIDTH) { bodyPaint.measureText(it) }
            ensureSpace(lines.size * 12f + 8f)
            val c = canvas ?: return
            lines.forEach { line ->
                c.drawText(line, MARGIN_X, y, mutedPaint)
                y += 12f
            }
            y += 4f
        }

        fun drawMetricsGrid(metrics: List<SummaryMetric>) {
            val gap = 8f
            val cardW = (CONTENT_WIDTH - gap) / 2f
            val cardH = 38f
            val rows = metrics.chunked(2)
            rows.forEach { pair ->
                ensureSpace(cardH + 6f)
                val c = canvas ?: return@forEach
                pair.forEachIndexed { colIdx, metric ->
                    val left = MARGIN_X + colIdx * (cardW + gap)
                    val rect = RectF(left, y, left + cardW, y + cardH)
                    c.drawRoundRect(rect, 6f, 6f, cardBgPaint)
                    c.drawRoundRect(rect, 6f, 6f, cardBorderPaint)

                    c.drawText(metric.label, left + 10f, y + 13f, mutedPaint)
                    val resolvedColor = when (metric.tone) {
                        MetricTone.POSITIVE -> Color.rgb(11, 110, 79)
                        MetricTone.NEGATIVE -> Color.rgb(185, 28, 28)
                        MetricTone.PRIMARY -> Color.rgb(30, 64, 175)
                        MetricTone.NEUTRAL -> Color.rgb(15, 23, 42)
                    }
                    val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = resolvedColor
                        textSize = 10.5f
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    }
                    c.drawText(metric.value, left + 10f, y + 29f, valPaint)
                }
                y += cardH + 6f
            }
            y += 4f
        }

        fun drawPeriodBreakdownTable(
            periodHeader: String,
            rows: List<Pair<String, Long>>
        ) {
            val drawHeader = {
                ensureSpace(22f)
                val c = canvas
                if (c != null) {
                    c.drawRect(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y + 18f, headerBarPaint)
                    c.drawText("No", MARGIN_X + 6f, y + 12f, tableHeaderTextPaint)
                    c.drawText(periodHeader, MARGIN_X + 34f, y + 12f, tableHeaderTextPaint)
                    drawRightAlignedText(c, "Total Omzet", PAGE_WIDTH_PT - MARGIN_X - 6f, y + 12f, tableHeaderTextPaint)
                    y += 18f
                }
            }
            drawHeader()
            rows.forEachIndexed { idx, (label, amount) ->
                val rowH = 18f
                ensureSpace(rowH) { drawHeader() }
                val c = canvas ?: return@forEachIndexed
                if (idx % 2 == 1) {
                    c.drawRect(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y + rowH, zebraRowPaint)
                }
                c.drawText("${idx + 1}.", MARGIN_X + 6f, y + 12f, bodyPaint)
                c.drawText(label, MARGIN_X + 34f, y + 12f, bodyBoldPaint)
                drawRightAlignedText(c, formatRupiah(amount), PAGE_WIDTH_PT - MARGIN_X - 6f, y + 12f, monoBoldPaint)
                y += rowH
                c.drawLine(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y, dividerPaint)
            }
            y += 8f
        }

        fun drawTopSellingTable(
            topProducts: List<com.kasirkupos.ui.screens.SalesItemSummaryRow>,
            showCostAndProfit: Boolean
        ) {
            val drawHeader = {
                ensureSpace(22f)
                val c = canvas
                if (c != null) {
                    c.drawRect(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y + 18f, headerBarPaint)
                    c.drawText("#", MARGIN_X + 6f, y + 12f, tableHeaderTextPaint)
                    c.drawText("Nama Barang", MARGIN_X + 24f, y + 12f, tableHeaderTextPaint)
                    drawRightAlignedText(c, "Terjual", MARGIN_X + 305f, y + 12f, tableHeaderTextPaint)
                    if (showCostAndProfit) {
                        drawRightAlignedText(c, "Total Jual", MARGIN_X + 415f, y + 12f, tableHeaderTextPaint)
                        drawRightAlignedText(c, "Laba", PAGE_WIDTH_PT - MARGIN_X - 6f, y + 12f, tableHeaderTextPaint)
                    } else {
                        drawRightAlignedText(c, "Harga Jual", MARGIN_X + 415f, y + 12f, tableHeaderTextPaint)
                        drawRightAlignedText(c, "Total Jual", PAGE_WIDTH_PT - MARGIN_X - 6f, y + 12f, tableHeaderTextPaint)
                    }
                    y += 18f
                }
            }

            drawHeader()
            topProducts.forEachIndexed { idx, row ->
                val nameWidth = 235f
                val nameLines = ReceiptPdfHelper.wrapTextByWidth(row.productName, nameWidth) { bodyBoldPaint.measureText(it) }
                val rowH = maxOf(18f, nameLines.size * 11f + 7f)
                ensureSpace(rowH) { drawHeader() }

                val c = canvas ?: return@forEachIndexed
                if (idx % 2 == 1) {
                    c.drawRect(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y + rowH, zebraRowPaint)
                }
                c.drawText("#${idx + 1}", MARGIN_X + 6f, y + 12f, bodyBoldPaint)
                var nameY = y + 12f
                nameLines.forEach { part ->
                    c.drawText(part, MARGIN_X + 24f, nameY, bodyBoldPaint)
                    nameY += 11f
                }
                drawRightAlignedText(c, "${row.netQty} pcs", MARGIN_X + 305f, y + 12f, monoBoldPaint)
                if (showCostAndProfit) {
                    drawRightAlignedText(c, formatRupiah(row.totalSell), MARGIN_X + 415f, y + 12f, monoPaint)
                    val profitPaint = Paint(monoBoldPaint).apply {
                        color = if (row.totalProfit >= 0L) Color.rgb(11, 110, 79) else Color.rgb(185, 28, 28)
                    }
                    drawRightAlignedText(c, formatRupiah(row.totalProfit), PAGE_WIDTH_PT - MARGIN_X - 6f, y + 12f, profitPaint)
                } else {
                    drawRightAlignedText(c, formatRupiah(row.avgSellPrice), MARGIN_X + 415f, y + 12f, monoPaint)
                    drawRightAlignedText(c, formatRupiah(row.totalSell), PAGE_WIDTH_PT - MARGIN_X - 6f, y + 12f, monoBoldPaint)
                }
                y += rowH
                c.drawLine(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y, dividerPaint)
            }
            y += 8f
        }

        fun drawItemSummaryTable(
            rows: List<com.kasirkupos.ui.screens.SalesItemSummaryRow>,
            showCostAndProfit: Boolean
        ) {
            val drawHeader = {
                ensureSpace(22f)
                val c = canvas
                if (c != null) {
                    c.drawRect(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y + 18f, headerBarPaint)
                    c.drawText("No", MARGIN_X + 5f, y + 12f, tableHeaderTextPaint)
                    c.drawText("Nama Barang", MARGIN_X + 24f, y + 12f, tableHeaderTextPaint)
                    if (showCostAndProfit) {
                        drawRightAlignedText(c, "Qty", MARGIN_X + 215f, y + 12f, tableHeaderTextPaint)
                        drawRightAlignedText(c, "Harga Beli", MARGIN_X + 315f, y + 12f, tableHeaderTextPaint)
                        drawRightAlignedText(c, "Harga Jual", MARGIN_X + 420f, y + 12f, tableHeaderTextPaint)
                        drawRightAlignedText(c, "Laba", PAGE_WIDTH_PT - MARGIN_X - 5f, y + 12f, tableHeaderTextPaint)
                    } else {
                        drawRightAlignedText(c, "Qty", MARGIN_X + 290f, y + 12f, tableHeaderTextPaint)
                        drawRightAlignedText(c, "Harga Jual", MARGIN_X + 405f, y + 12f, tableHeaderTextPaint)
                        drawRightAlignedText(c, "Total Jual", PAGE_WIDTH_PT - MARGIN_X - 5f, y + 12f, tableHeaderTextPaint)
                    }
                    y += 18f
                }
            }

            drawHeader()
            rows.forEachIndexed { idx, row ->
                val maxNameW = if (showCostAndProfit) 160f else 230f
                val nameLines = ReceiptPdfHelper.wrapTextByWidth(row.productName, maxNameW) { bodyBoldPaint.measureText(it) }
                val subLinesCount = if (showCostAndProfit) 1 else 0
                val rowH = maxOf(22f, nameLines.size * 10.5f + subLinesCount * 10f + 8f)
                ensureSpace(rowH) { drawHeader() }

                val c = canvas ?: return@forEachIndexed
                if (idx % 2 == 1) {
                    c.drawRect(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y + rowH, zebraRowPaint)
                }
                c.drawText("${idx + 1}.", MARGIN_X + 5f, y + 12f, bodyPaint)
                var textY = y + 12f
                nameLines.forEach { part ->
                    c.drawText(part, MARGIN_X + 24f, textY, bodyBoldPaint)
                    textY += 10.5f
                }
                if (row.returnedQty > 0) {
                    c.drawText("Retur: ${row.returnedQty} pcs", MARGIN_X + 24f, textY, mutedPaint)
                }

                if (showCostAndProfit) {
                    drawRightAlignedText(c, "${row.netQty}", MARGIN_X + 215f, y + 12f, monoBoldPaint)
                    drawRightAlignedText(c, formatRupiah(row.avgBuyPrice), MARGIN_X + 315f, y + 12f, monoPaint)
                    drawRightAlignedText(c, "Tot ${formatRupiah(row.totalCost)}", MARGIN_X + 315f, y + 22f, mutedPaint)
                    drawRightAlignedText(c, formatRupiah(row.avgSellPrice), MARGIN_X + 420f, y + 12f, monoPaint)
                    drawRightAlignedText(c, "Tot ${formatRupiah(row.totalSell)}", MARGIN_X + 420f, y + 22f, mutedPaint)
                    val profitPaint = Paint(monoBoldPaint).apply {
                        color = if (row.totalProfit >= 0L) Color.rgb(11, 110, 79) else Color.rgb(185, 28, 28)
                    }
                    drawRightAlignedText(c, formatRupiah(row.totalProfit), PAGE_WIDTH_PT - MARGIN_X - 5f, y + 12f, profitPaint)
                    drawRightAlignedText(c, "/pcs ${formatRupiah(row.avgSellPrice - row.avgBuyPrice)}", PAGE_WIDTH_PT - MARGIN_X - 5f, y + 22f, mutedPaint)
                } else {
                    drawRightAlignedText(c, "${row.netQty} pcs", MARGIN_X + 290f, y + 12f, monoBoldPaint)
                    drawRightAlignedText(c, formatRupiah(row.avgSellPrice), MARGIN_X + 405f, y + 12f, monoPaint)
                    drawRightAlignedText(c, formatRupiah(row.totalSell), PAGE_WIDTH_PT - MARGIN_X - 5f, y + 12f, monoBoldPaint)
                }

                y += rowH
                c.drawLine(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y, dividerPaint)
            }
            y += 8f
        }

        fun drawSaleDetailBlock(
            index: Int,
            sale: SaleEntity,
            items: List<SaleItemEntity>,
            showCostAndProfit: Boolean
        ) {
            val lineStep = 10.5f
            val itemExtraLines = if (showCostAndProfit) 2 else 1
            val estimatedItemHeight = items.size.coerceAtLeast(1) * (itemExtraLines * lineStep + 3f)
            val blockPadding = 34f
            val neededFirst = minOf(blockPadding + estimatedItemHeight, 120f)
            ensureSpace(neededFirst)

            val c = canvas ?: return
            val headerTitle = "$index. ${sale.invoiceNo} • Antrian: ${sale.queueNumber.ifBlank { "-" }}"
            c.drawText(headerTitle, MARGIN_X, y + 10f, bodyBoldPaint)
            val totalColorPaint = Paint(monoBoldPaint).apply { color = Color.rgb(11, 110, 79) }
            drawRightAlignedText(c, formatRupiah(sale.total), PAGE_WIDTH_PT - MARGIN_X, y + 10f, totalColorPaint)
            y += 14f

            val meta = "${formatDateTime(sale.timestamp)} • Pelanggan: ${sale.customerName} • Kasir: ${sale.operatorName} • ${sale.paymentMethod} (${sale.status})"
            val metaLines = ReceiptPdfHelper.wrapTextByWidth(meta, CONTENT_WIDTH) { mutedPaint.measureText(it) }
            metaLines.forEach { m ->
                ensureSpace(12f)
                canvas?.drawText(m, MARGIN_X, y + 7f, mutedPaint)
                y += 10f
            }

            if (items.isEmpty()) {
                ensureSpace(14f)
                canvas?.drawText("  (Tanpa rincian item)", MARGIN_X + 6f, y + 8f, mutedPaint)
                y += 12f
            } else {
                items.forEach { item ->
                    val neededItemH = if (showCostAndProfit) 24f else 13f
                    ensureSpace(neededItemH)
                    val curCanvas = canvas ?: return@forEach
                    val itemLeft = "  • ${item.productName} (${item.qty} x ${formatRupiah(item.unitPrice)})"
                    curCanvas.drawText(itemLeft, MARGIN_X + 6f, y + 8f, bodyPaint)
                    drawRightAlignedText(curCanvas, formatRupiah(item.subtotal), PAGE_WIDTH_PT - MARGIN_X - 4f, y + 8f, monoPaint)
                    y += 11f
                    if (showCostAndProfit) {
                        val netQty = (item.qty - item.returnedQty).coerceAtLeast(0)
                        val profit = (item.unitPrice - item.costPrice) * netQty
                        val profitText = "    Beli: ${formatRupiah(item.costPrice)} | Jual: ${formatRupiah(item.unitPrice)} | Laba: ${formatRupiah(profit)}"
                        curCanvas.drawText(profitText, MARGIN_X + 10f, y + 7f, mutedPaint)
                        y += 10.5f
                    }
                    if (item.returnedQty > 0) {
                        val retPaint = Paint(mutedPaint).apply { color = Color.rgb(185, 28, 28) }
                        curCanvas.drawText("    ↳ Diretur: ${item.returnedQty} pcs", MARGIN_X + 10f, y + 7f, retPaint)
                        y += 10f
                    }
                }
            }

            if (sale.discountAmount > 0L || sale.taxAmount > 0L) {
                ensureSpace(14f)
                val extras = buildList {
                    if (sale.discountAmount > 0L) add("Diskon: -${formatRupiah(sale.discountAmount)}")
                    if (sale.taxAmount > 0L) add("Pajak: ${formatRupiah(sale.taxAmount)}")
                }.joinToString(" • ")
                canvas?.drawText("  $extras", MARGIN_X + 6f, y + 7f, mutedPaint)
                y += 11f
            }

            y += 3f
            canvas?.drawLine(MARGIN_X, y, PAGE_WIDTH_PT - MARGIN_X, y, dividerPaint)
            y += 8f
        }

        private fun drawRightAlignedText(canvas: Canvas, text: String, rightX: Float, y: Float, paint: Paint) {
            val w = paint.measureText(text)
            canvas.drawText(text, rightX - w, y, paint)
        }

        private fun loadBitmap(path: String): Bitmap? {
            if (path.isBlank()) return null
            val file = File(path)
            if (!file.exists()) return null
            return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        }
    }
}
