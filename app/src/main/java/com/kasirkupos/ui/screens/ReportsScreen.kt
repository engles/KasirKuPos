package com.kasirkupos.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.data.local.SaleEntity
import com.kasirkupos.data.local.SaleItemEntity
import com.kasirkupos.ui.components.DayFilterBar
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.MonthFilterBar
import com.kasirkupos.ui.components.ReportDateFilterUtils
import com.kasirkupos.ui.components.ReportInvoiceHistoryToggleRow
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.components.StatSummaryCard
import com.kasirkupos.ui.components.YearFilterBar
import com.kasirkupos.ui.theme.DangerRed
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LaporanHarianScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val allSaleItems by viewModel.saleItems.collectAsStateWithLifecycle()
    val returns by viewModel.returns.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val debtsReceivables by viewModel.debtsReceivables.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val showCostAndProfit = PosViewModel.canRoleViewProfit(currentOperator?.role)
    val operatorName = currentOperator?.name ?: "Kasir"
    var selectedDayMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val selectedDayKey = remember(selectedDayMillis) { formatDayKey(selectedDayMillis) }
    val selectedDayLabel = remember(selectedDayMillis) { ReportDateFilterUtils.formatDayDisplay(selectedDayMillis) }
    val isToday = remember(selectedDayKey) { selectedDayKey == formatDayKey(System.currentTimeMillis()) }

    val daySales = remember(sales, selectedDayKey) {
        SalesReportAggregator.sortByQueueNumberDesc(
            sales.filter { formatDayKey(it.timestamp) == selectedDayKey }
        )
    }
    val itemsBySale = remember(allSaleItems, returns) {
        SalesReportAggregator.effectiveSaleItemsForReport(allSaleItems, returns).groupBy { it.saleId }
    }
    val dayExpenses = remember(cashFlows, selectedDayKey) {
        cashFlows.filter {
            formatDayKey(it.timestamp) == selectedDayKey &&
                (it.category == "PENGELUARAN_UMUM" || it.category == "PENGELUARAN_PENGIRIMAN")
        }.sumOf { it.amount }
    }
    val totalOmzet = daySales.sumOf { it.total }
    val totalHutang = remember(debtsReceivables) {
        debtsReceivables.filter { it.type == "HUTANG" }.sumOf { (it.totalAmount - it.paidAmount).coerceAtLeast(0L) }
    }
    val totalPiutang = remember(debtsReceivables) {
        debtsReceivables.filter { it.type == "PIUTANG" }.sumOf { (it.totalAmount - it.paidAmount).coerceAtLeast(0L) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionHeader(
                title = "Laporan Harian",
                subtitle = if (isToday) "Ringkasan hari ini ($selectedDayLabel)" else "Ringkasan tanggal $selectedDayLabel"
            )
        }
        item {
            DayFilterBar(
                selectedDayMillis = selectedDayMillis,
                onSelectDayMillis = { selectedDayMillis = it },
                testTagPrefix = "daily_report_day_filter"
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = {
                        ReportPdfHelper.printDailyReportPdf(
                            context = context,
                            settings = settings,
                            operatorName = operatorName,
                            todayKey = selectedDayKey,
                            todaySales = daySales,
                            itemsBySale = itemsBySale,
                            totalOmzet = totalOmzet,
                            todayExpenses = dayExpenses,
                            totalHutang = totalHutang,
                            totalPiutang = totalPiutang,
                            showCostAndProfit = showCostAndProfit
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("daily_report_print_pdf_btn")
                ) {
                    Icon(Icons.Default.Print, contentDescription = "Print Laporan Harian PDF")
                }
                FilledTonalIconButton(
                    onClick = {
                        ReportPdfHelper.shareDailyReportPdf(
                            context = context,
                            settings = settings,
                            operatorName = operatorName,
                            todayKey = selectedDayKey,
                            todaySales = daySales,
                            itemsBySale = itemsBySale,
                            totalOmzet = totalOmzet,
                            todayExpenses = dayExpenses,
                            totalHutang = totalHutang,
                            totalPiutang = totalPiutang,
                            showCostAndProfit = showCostAndProfit
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("daily_report_share_pdf_btn")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Bagikan PDF Laporan Harian")
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatSummaryCard(if (isToday) "Omzet Hari Ini" else "Omzet Tanggal Ini", formatRupiah(totalOmzet), Icons.Default.TrendingUp, SuccessGreen, Modifier.weight(1f))
                StatSummaryCard("Pengeluaran", formatRupiah(dayExpenses), Icons.Default.TrendingDown, DangerRed, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatSummaryCard("Jumlah Transaksi", "${daySales.size} Nota", Icons.Default.ReceiptLong, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatSummaryCard("Estimasi Bersih", formatRupiah(totalOmzet - dayExpenses), Icons.Default.AccountBalanceWallet, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatSummaryCard("Hutang", formatRupiah(totalHutang), Icons.Default.CallMade, DangerRed, Modifier.weight(1f))
                StatSummaryCard("Piutang", formatRupiah(totalPiutang), Icons.Default.CallReceived, SuccessGreen, Modifier.weight(1f))
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            SectionHeader("Riwayat Transaksi ($selectedDayLabel)", "Klik nota untuk cetak Bluetooth / PDF / WhatsApp")
        }
        if (daySales.isEmpty()) {
            item {
                EmptyStateView(Icons.Default.ReceiptLong, "Belum Ada Transaksi", "Tidak ada transaksi penjualan pada tanggal $selectedDayLabel.")
            }
        } else {
            items(daySales, key = { it.id }) { s ->
                SaleHistoryCard(
                    sale = s,
                    items = itemsBySale[s.id].orEmpty(),
                    showCostAndProfit = showCostAndProfit,
                    onOpenReceipt = { viewModel.showReceiptForSale(s) }
                )
            }
        }
    }
}

@Composable
fun LaporanBulananScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val allSaleItems by viewModel.saleItems.collectAsStateWithLifecycle()
    val returns by viewModel.returns.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val showCostAndProfit = PosViewModel.canRoleViewProfit(currentOperator?.role)
    val operatorName = currentOperator?.name ?: "Kasir"

    var selectedMonthMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showInvoiceHistory by remember { mutableStateOf(false) }
    val monthKey = remember(selectedMonthMillis) { formatMonthKey(selectedMonthMillis) }
    val monthLabel = remember(selectedMonthMillis) { ReportDateFilterUtils.formatMonthDisplay(selectedMonthMillis) }

    val monthSales = remember(sales, monthKey) {
        SalesReportAggregator.sortByQueueNumberDesc(sales.filter { formatMonthKey(it.timestamp) == monthKey })
    }
    val itemsBySale = remember(allSaleItems, returns) {
        SalesReportAggregator.effectiveSaleItemsForReport(allSaleItems, returns).groupBy { it.saleId }
    }
    val monthPurchases = remember(purchases, monthKey) { purchases.filter { formatMonthKey(it.timestamp) == monthKey } }
    val monthExpenses = remember(cashFlows, monthKey) {
        cashFlows.filter {
            formatMonthKey(it.timestamp) == monthKey &&
                (it.category == "PENGELUARAN_UMUM" || it.category == "PENGELUARAN_PENGIRIMAN")
        }.sumOf { it.amount }
    }

    val totalOmzet = monthSales.sumOf { it.total }
    val totalBeli = monthPurchases.sumOf { it.total }

    // Group by day of month for chart
    val dailyBars = remember(monthSales) {
        val grouped = monthSales.groupBy {
            SimpleDateFormat("dd", Locale.US).format(Date(it.timestamp))
        }.mapValues { entry -> entry.value.sumOf { it.total } }
        grouped.toSortedMap().entries.toList().takeLast(10).map { it.key to it.value }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("Laporan Bulanan", "Periode $monthLabel")
        }
        item {
            MonthFilterBar(
                selectedMonthMillis = selectedMonthMillis,
                onSelectMonthMillis = { selectedMonthMillis = it },
                testTagPrefix = "monthly_report_month_filter"
            )
        }
        item {
            ReportInvoiceHistoryToggleRow(
                checked = showInvoiceHistory,
                onCheckedChange = { showInvoiceHistory = it },
                invoiceCount = monthSales.size,
                testTag = "monthly_report_invoice_history_toggle"
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = {
                        ReportPdfHelper.printMonthlyReportPdf(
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
                            includeInvoiceHistory = showInvoiceHistory
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("monthly_report_print_pdf_btn")
                ) {
                    Icon(Icons.Default.Print, contentDescription = "Print Laporan Bulanan PDF")
                }
                FilledTonalIconButton(
                    onClick = {
                        ReportPdfHelper.shareMonthlyReportPdf(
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
                            includeInvoiceHistory = showInvoiceHistory
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("monthly_report_share_pdf_btn")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Bagikan PDF Laporan Bulanan")
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatSummaryCard("Penjualan Bulan", formatRupiah(totalOmzet), Icons.Default.TrendingUp, SuccessGreen, Modifier.weight(1f))
                StatSummaryCard("Pembelian Stok", formatRupiah(totalBeli), Icons.Default.ShoppingCart, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatSummaryCard("Beban Operasional", formatRupiah(monthExpenses), Icons.Default.TrendingDown, DangerRed, Modifier.weight(1f))
                StatSummaryCard("Arus Bersih", formatRupiah(totalOmzet - totalBeli - monthExpenses), Icons.Default.Analytics, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }
        }
        item {
            Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                Column(Modifier.padding(16.dp)) {
                    Text("Grafik Omzet Harian ($monthLabel)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    if (dailyBars.isEmpty()) {
                        Text("Belum ada data penjualan pada $monthLabel.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        SimpleBarChart(bars = dailyBars, modifier = Modifier.fillMaxWidth().height(170.dp))
                    }
                }
            }
        }
        if (showInvoiceHistory) {
            item {
                SectionHeader("Riwayat Transaksi ($monthLabel • ${monthSales.size})", "Lengkap dengan rincian item per nota")
            }
            if (monthSales.isEmpty()) {
                item {
                    EmptyStateView(Icons.Default.ReceiptLong, "Belum Ada Transaksi", "Tidak ada nota penjualan pada bulan $monthLabel.")
                }
            } else {
                items(monthSales, key = { it.id }) { s ->
                    SaleHistoryCard(
                        sale = s,
                        items = itemsBySale[s.id].orEmpty(),
                        showCostAndProfit = showCostAndProfit,
                        onOpenReceipt = { viewModel.showReceiptForSale(s) }
                    )
                }
            }
        }
    }
}

@Composable
fun LaporanTahunanScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val allSaleItems by viewModel.saleItems.collectAsStateWithLifecycle()
    val returns by viewModel.returns.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val showCostAndProfit = PosViewModel.canRoleViewProfit(currentOperator?.role)
    val operatorName = currentOperator?.name ?: "Kasir"
    var selectedYearMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showInvoiceHistory by remember { mutableStateOf(false) }
    val yearKey = remember(selectedYearMillis) { formatYearKey(selectedYearMillis) }

    val yearSales = remember(sales, yearKey) {
        SalesReportAggregator.sortByQueueNumberDesc(sales.filter { formatYearKey(it.timestamp) == yearKey })
    }
    val itemsBySale = remember(allSaleItems, returns) {
        SalesReportAggregator.effectiveSaleItemsForReport(allSaleItems, returns).groupBy { it.saleId }
    }
    val yearPurchases = remember(purchases, yearKey) { purchases.filter { formatYearKey(it.timestamp) == yearKey } }
    val totalOmzet = yearSales.sumOf { it.total }
    val totalBeli = yearPurchases.sumOf { it.total }

    val monthlyBars = remember(yearSales) {
        val names = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
        val byMonth = yearSales.groupBy {
            SimpleDateFormat("MM", Locale.US).format(Date(it.timestamp)).toIntOrNull() ?: 1
        }
        (1..12).map { m ->
            val sum = byMonth[m]?.sumOf { it.total } ?: 0L
            names[m - 1] to sum
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("Laporan Tahunan", "Tahun $yearKey")
        }
        item {
            YearFilterBar(
                selectedYearMillis = selectedYearMillis,
                onSelectYearMillis = { selectedYearMillis = it },
                testTagPrefix = "annual_report_year_filter"
            )
        }
        item {
            ReportInvoiceHistoryToggleRow(
                checked = showInvoiceHistory,
                onCheckedChange = { showInvoiceHistory = it },
                invoiceCount = yearSales.size,
                testTag = "annual_report_invoice_history_toggle"
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = {
                        ReportPdfHelper.printAnnualReportPdf(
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
                            includeInvoiceHistory = showInvoiceHistory
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("annual_report_print_pdf_btn")
                ) {
                    Icon(Icons.Default.Print, contentDescription = "Print Laporan Tahunan PDF")
                }
                FilledTonalIconButton(
                    onClick = {
                        ReportPdfHelper.shareAnnualReportPdf(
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
                            includeInvoiceHistory = showInvoiceHistory
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("annual_report_share_pdf_btn")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Bagikan PDF Laporan Tahunan")
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatSummaryCard("Omzet ($yearKey)", formatRupiah(totalOmzet), Icons.Default.Assessment, SuccessGreen, Modifier.weight(1f))
                StatSummaryCard("Pembelian ($yearKey)", formatRupiah(totalBeli), Icons.Default.LocalShipping, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            }
        }
        item {
            Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                Column(Modifier.padding(16.dp)) {
                    Text("Performa Penjualan 12 Bulan ($yearKey)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    SimpleBarChart(bars = monthlyBars, modifier = Modifier.fillMaxWidth().height(180.dp))
                }
            }
        }
        if (showInvoiceHistory) {
            item {
                SectionHeader("Riwayat Transaksi ($yearKey • ${yearSales.size})", "Lengkap dengan rincian item per nota")
            }
            if (yearSales.isEmpty()) {
                item {
                    EmptyStateView(Icons.Default.ReceiptLong, "Belum Ada Transaksi", "Tidak ada nota penjualan pada tahun $yearKey.")
                }
            } else {
                items(yearSales, key = { it.id }) { s ->
                    SaleHistoryCard(
                        sale = s,
                        items = itemsBySale[s.id].orEmpty(),
                        showCostAndProfit = showCostAndProfit,
                        onOpenReceipt = { viewModel.showReceiptForSale(s) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SaleHistoryCard(
    sale: SaleEntity,
    items: List<SaleItemEntity>,
    showCostAndProfit: Boolean = false,
    onOpenReceipt: () -> Unit
) {
    Card(
        onClick = onOpenReceipt,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(sale.invoiceNo, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                sale.queueNumber,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        "${sale.customerName} (${sale.priceLevelName}) • Kasir: ${sale.operatorName}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "${sale.paymentMethod} • ${sale.status} • ${formatDateTime(sale.timestamp)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    formatRupiah(sale.total),
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (items.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Rincian Item Nota (${items.sumOf { it.qty }} pcs):",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        items.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "• ${item.productName} (${item.qty} x ${formatRupiah(item.unitPrice)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    formatRupiah(item.subtotal),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            if (showCostAndProfit) {
                                val netQty = (item.qty - item.returnedQty).coerceAtLeast(0)
                                val itemProfit = (item.unitPrice - item.costPrice) * netQty
                                Text(
                                    "   Beli: ${formatRupiah(item.costPrice)} • Jual: ${formatRupiah(item.unitPrice)} • Laba: ${formatRupiah(itemProfit)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = if (itemProfit >= 0L) SuccessGreen else DangerRed
                                )
                            }
                            if (item.returnedQty > 0) {
                                Text(
                                    "   ↳ Diretur: ${item.returnedQty} pcs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DangerRed
                                )
                            }
                        }
                        if (sale.discountAmount > 0L || sale.taxAmount > 0L) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            if (sale.discountAmount > 0L) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text("Diskon", style = MaterialTheme.typography.labelSmall)
                                    Text("-${formatRupiah(sale.discountAmount)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily), color = DangerRed)
                                }
                            }
                            if (sale.taxAmount > 0L) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text("Pajak", style = MaterialTheme.typography.labelSmall)
                                    Text(formatRupiah(sale.taxAmount), style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FilledTonalButton(onClick = onOpenReceipt) {
                    Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Lihat / Cetak Nota")
                }
            }
        }
    }
}

@Composable
fun LaporanSaldoScreen(viewModel: PosViewModel) {
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val debtsReceivables by viewModel.debtsReceivables.collectAsStateWithLifecycle()

    val totalCash = cashboxes.sumOf { it.balance }
    val totalPiutang = debtsReceivables.filter { it.type == "PIUTANG" }.sumOf { (it.totalAmount - it.paidAmount).coerceAtLeast(0L) }
    val totalHutang = debtsReceivables.filter { it.type == "HUTANG" }.sumOf { (it.totalAmount - it.paidAmount).coerceAtLeast(0L) }
    val netPosition = totalCash + totalPiutang - totalHutang

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Laporan Saldo & Posisi Kas", "Rekap seluruh kas, piutang, dan hutang")
        StatSummaryCard("Posisi Kekayaan Kas Bersih", formatRupiah(netPosition), Icons.Default.AccountBalance, MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatSummaryCard("Total Piutang (+)", formatRupiah(totalPiutang), Icons.Default.CallReceived, SuccessGreen, Modifier.weight(1f))
            StatSummaryCard("Total Hutang (-)", formatRupiah(totalHutang), Icons.Default.CallMade, DangerRed, Modifier.weight(1f))
        }
        SectionHeader("Rincian Saldo Cashbox")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cashboxes, key = { it.id }) { box ->
                Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column {
                            Text(box.name, fontWeight = FontWeight.Bold)
                            Text("${box.type} • ${box.accountNumber}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(formatRupiah(box.balance), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
fun UploadLaporanScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()

    val csvReport = remember(sales, cashFlows, cashboxes) {
        buildString {
            appendLine("LAPORAN PENJUALAN KASIRKU POS")
            appendLine("No Nota,Antrian,Tanggal,Pelanggan,Metode,Total,Status")
            sales.forEach { s ->
                appendLine("${s.invoiceNo},${s.queueNumber},${formatDateTime(s.timestamp)},\"${s.customerName}\",${s.paymentMethod},${s.total},${s.status}")
            }
            appendLine()
            appendLine("SALDO CASHBOX")
            appendLine("Nama,Tipe,Saldo")
            cashboxes.forEach { b ->
                appendLine("\"${b.name}\",${b.type},${b.balance}")
            }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(csvReport.toByteArray(Charsets.UTF_8)) }
                viewModel.emitMessage("Laporan CSV berhasil disimpan")
            }.onFailure {
                viewModel.emitMessage("Gagal menyimpan: ${it.message}")
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Upload & Ekspor Laporan", "Kirim laporan penjualan dan keuangan ke Drive, Email, atau simpan ke perangkat")
        Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ringkasan Siap Upload", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Total Nota Penjualan: ${sales.size}")
                Text("Total Mutasi Arus Uang: ${cashFlows.size}")
                Text("Total Akun Cashbox: ${cashboxes.size}")

                Button(
                    onClick = {
                        val fileName = "laporan_kasirku_${formatDayKey(System.currentTimeMillis())}.csv"
                        ReceiptShareHelper.shareReportFile(context, fileName, "text/csv", csvReport)
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload / Kirim Laporan (Drive / WA / Email)")
                }

                OutlinedButton(
                    onClick = {
                        saveCsvLauncher.launch("laporan_kasirku_${formatDayKey(System.currentTimeMillis())}.csv")
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Simpan File CSV ke Penyimpanan")
                }
            }
        }
    }
}

@Composable
private fun SimpleBarChart(bars: List<Pair<String, Long>>, modifier: Modifier = Modifier) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val maxVal = (bars.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1L)

    Column(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val count = bars.size.coerceAtLeast(1)
            val slotW = size.width / count
            val barW = (slotW * 0.56f).coerceAtLeast(8f)
            bars.forEachIndexed { idx, (_, value) ->
                val ratio = value.toFloat() / maxVal.toFloat()
                val barH = (size.height * ratio).coerceAtLeast(if (value > 0) 6f else 2f)
                val x = idx * slotW + (slotW - barW) / 2f
                drawRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barW, size.height)
                )
                drawRect(
                    color = primaryColor,
                    topLeft = Offset(x, size.height - barH),
                    size = Size(barW, barH)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            bars.forEach { (label, _) ->
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
