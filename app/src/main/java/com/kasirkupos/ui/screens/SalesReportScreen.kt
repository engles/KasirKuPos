package com.kasirkupos.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.data.local.ReturnRecordEntity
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
import com.kasirkupos.util.ReportPdfHelper
import com.kasirkupos.util.formatDayKey
import com.kasirkupos.util.formatMonthKey
import com.kasirkupos.util.formatRupiah
import com.kasirkupos.util.formatYearKey

enum class SalesReportPeriod(val label: String) {
    HARI_INI("Harian"),
    BULAN_INI("Bulanan"),
    TAHUN_INI("Tahunan"),
    SEMUA("Semua")
}

data class SalesItemSummaryRow(
    val productId: Long,
    val productName: String,
    val barcode: String,
    val qtySold: Int,
    val returnedQty: Int,
    val netQty: Int,
    val totalSell: Long,
    val totalCost: Long,
    val totalProfit: Long,
    val avgSellPrice: Long,
    val avgBuyPrice: Long
)

data class SalesReportSnapshot(
    val filteredSales: List<SaleEntity>,
    val itemsBySale: Map<Long, List<SaleItemEntity>>,
    val itemSummaries: List<SalesItemSummaryRow>,
    val topSellingProducts: List<SalesItemSummaryRow>,
    val totalRevenue: Long,
    val totalCost: Long,
    val totalProfit: Long,
    val totalNetQty: Int
)

object SalesReportAggregator {
    fun extractQueueSequenceNumber(queueNumber: String): Long {
        val trimmed = queueNumber.trim()
        if (trimmed.isEmpty()) return -1L
        val afterDashDigits = trimmed.substringAfterLast('-', trimmed).filter { it.isDigit() }
        if (afterDashDigits.isNotEmpty()) {
            return afterDashDigits.toLongOrNull() ?: -1L
        }
        val allDigits = trimmed.filter { it.isDigit() }
        return allDigits.toLongOrNull() ?: -1L
    }

    val queueNumberDescComparator: Comparator<SaleEntity> =
        compareByDescending<SaleEntity> { extractQueueSequenceNumber(it.queueNumber) }
            .thenByDescending { it.queueNumber.trim().uppercase() }
            .thenByDescending { it.timestamp }
            .thenByDescending { it.id }

    fun sortByQueueNumberDesc(sales: List<SaleEntity>): List<SaleEntity> =
        sales.sortedWith(queueNumberDescComparator)

    fun isItemExchangeReturn(record: ReturnRecordEntity): Boolean =
        record.type == "SALE_RETURN" &&
            (record.reason.startsWith("[Retur Barang]") || record.totalRefund == 0L)

    fun itemExchangeOnlySaleIds(returns: List<ReturnRecordEntity>): Set<Long> {
        val saleReturns = returns.filter { it.type == "SALE_RETURN" }
        val exchangeIds = saleReturns.filter { isItemExchangeReturn(it) }.map { it.refId }.toSet()
        val refundIds = saleReturns.filter { !isItemExchangeReturn(it) }.map { it.refId }.toSet()
        return exchangeIds - refundIds
    }

    fun effectiveSaleItemsForReport(
        saleItems: List<SaleItemEntity>,
        returns: List<ReturnRecordEntity>
    ): List<SaleItemEntity> {
        val exchangeOnlyIds = itemExchangeOnlySaleIds(returns)
        if (exchangeOnlyIds.isEmpty()) return saleItems
        return saleItems.map { item ->
            if (item.saleId in exchangeOnlyIds && item.returnedQty > 0) {
                item.copy(returnedQty = 0)
            } else {
                item
            }
        }
    }

    fun build(
        sales: List<SaleEntity>,
        saleItems: List<SaleItemEntity>,
        period: SalesReportPeriod,
        query: String,
        referenceTimeMs: Long = System.currentTimeMillis(),
        returns: List<ReturnRecordEntity> = emptyList()
    ): SalesReportSnapshot {
        val effectiveItems = effectiveSaleItemsForReport(saleItems, returns)
        val dayKey = formatDayKey(referenceTimeMs)
        val monthKey = formatMonthKey(referenceTimeMs)
        val yearKey = formatYearKey(referenceTimeMs)

        val periodSales = sales.filter { sale ->
            when (period) {
                SalesReportPeriod.HARI_INI -> formatDayKey(sale.timestamp) == dayKey
                SalesReportPeriod.BULAN_INI -> formatMonthKey(sale.timestamp) == monthKey
                SalesReportPeriod.TAHUN_INI -> formatYearKey(sale.timestamp) == yearKey
                SalesReportPeriod.SEMUA -> true
            }
        }
        val itemsBySaleAll = effectiveItems.groupBy { it.saleId }
        val q = query.trim().lowercase()

        val filteredUnsorted = if (q.isEmpty()) {
            periodSales
        } else {
            periodSales.filter { sale ->
                val saleMatches = sale.invoiceNo.lowercase().contains(q) ||
                    sale.queueNumber.lowercase().contains(q) ||
                    sale.customerName.lowercase().contains(q) ||
                    sale.operatorName.lowercase().contains(q)
                val itemMatches = itemsBySaleAll[sale.id].orEmpty().any {
                    it.productName.lowercase().contains(q) || it.barcode.lowercase().contains(q)
                }
                saleMatches || itemMatches
            }
        }
        val filteredSales = sortByQueueNumberDesc(filteredUnsorted)

        val filteredSaleIds = filteredSales.map { it.id }.toHashSet()
        val matchingItems = effectiveItems.filter { item ->
            if (item.saleId !in filteredSaleIds) return@filter false
            if (q.isEmpty()) return@filter true
            val sale = filteredSales.firstOrNull { it.id == item.saleId }
            val saleMatches = sale != null && (
                sale.invoiceNo.lowercase().contains(q) ||
                    sale.queueNumber.lowercase().contains(q) ||
                    sale.customerName.lowercase().contains(q) ||
                    sale.operatorName.lowercase().contains(q)
                )
            saleMatches || item.productName.lowercase().contains(q) || item.barcode.lowercase().contains(q)
        }

        val grouped = matchingItems.groupBy { item ->
            if (item.productId > 0L) "ID:${item.productId}" else "NAME:${item.productName.lowercase()}"
        }

        val itemSummaries = grouped.values.map { group ->
            val first = group.first()
            var qtySold = 0
            var returnedQty = 0
            var netQty = 0
            var totalSell = 0L
            var totalCost = 0L

            group.forEach { it ->
                val net = (it.qty - it.returnedQty).coerceAtLeast(0)
                qtySold += it.qty
                returnedQty += it.returnedQty
                netQty += net
                totalSell += if (it.returnedQty <= 0) it.subtotal else it.unitPrice * net
                totalCost += it.costPrice * net
            }
            val totalProfit = totalSell - totalCost
            val avgSell = if (netQty > 0) totalSell / netQty else first.unitPrice
            val avgBuy = if (netQty > 0) totalCost / netQty else first.costPrice
            SalesItemSummaryRow(
                productId = first.productId,
                productName = first.productName,
                barcode = first.barcode,
                qtySold = qtySold,
                returnedQty = returnedQty,
                netQty = netQty,
                totalSell = totalSell,
                totalCost = totalCost,
                totalProfit = totalProfit,
                avgSellPrice = avgSell,
                avgBuyPrice = avgBuy
            )
        }.sortedWith(
            compareByDescending<SalesItemSummaryRow> { it.netQty }
                .thenByDescending { it.totalSell }
                .thenBy { it.productName.lowercase() }
        )

        val totalRevenue = itemSummaries.sumOf { it.totalSell }
        val totalCost = itemSummaries.sumOf { it.totalCost }
        val totalProfit = totalRevenue - totalCost
        val totalNetQty = itemSummaries.sumOf { it.netQty }
        val topSelling = itemSummaries.filter { it.netQty > 0 }.take(5)

        return SalesReportSnapshot(
            filteredSales = filteredSales,
            itemsBySale = itemsBySaleAll,
            itemSummaries = itemSummaries,
            topSellingProducts = topSelling,
            totalRevenue = totalRevenue,
            totalCost = totalCost,
            totalProfit = totalProfit,
            totalNetQty = totalNetQty
        )
    }
}

@Composable
fun LaporanPenjualanScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val allSaleItems by viewModel.saleItems.collectAsStateWithLifecycle()
    val returns by viewModel.returns.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()

    val showCostAndProfit = PosViewModel.canRoleViewProfit(currentOperator?.role)
    val operatorName = currentOperator?.name ?: "Kasir"

    var selectedPeriod by remember { mutableStateOf(SalesReportPeriod.HARI_INI) }
    var selectedDayMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedMonthMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedYearMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showInvoiceHistoryMonthYear by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Per Item Barang, 1 = Per Transaksi

    val isMonthOrYearPeriod = selectedPeriod == SalesReportPeriod.BULAN_INI ||
        selectedPeriod == SalesReportPeriod.TAHUN_INI
    val effectiveIncludeInvoiceHistory = if (isMonthOrYearPeriod) showInvoiceHistoryMonthYear else true

    LaunchedEffect(effectiveIncludeInvoiceHistory) {
        if (!effectiveIncludeInvoiceHistory && selectedTab == 1) {
            selectedTab = 0
        }
    }

    val referenceTimeMs = when (selectedPeriod) {
        SalesReportPeriod.HARI_INI -> selectedDayMillis
        SalesReportPeriod.BULAN_INI -> selectedMonthMillis
        SalesReportPeriod.TAHUN_INI -> selectedYearMillis
        SalesReportPeriod.SEMUA -> System.currentTimeMillis()
    }

    val effectivePeriodLabel = remember(selectedPeriod, selectedDayMillis, selectedMonthMillis, selectedYearMillis) {
        when (selectedPeriod) {
            SalesReportPeriod.HARI_INI -> "Harian (${ReportDateFilterUtils.formatDayDisplay(selectedDayMillis)})"
            SalesReportPeriod.BULAN_INI -> "Bulanan (${ReportDateFilterUtils.formatMonthDisplay(selectedMonthMillis)})"
            SalesReportPeriod.TAHUN_INI -> "Tahunan (${formatYearKey(selectedYearMillis)})"
            SalesReportPeriod.SEMUA -> selectedPeriod.label
        }
    }

    val snapshot = remember(sales, allSaleItems, returns, selectedPeriod, searchQuery, referenceTimeMs) {
        SalesReportAggregator.build(
            sales = sales,
            saleItems = allSaleItems,
            period = selectedPeriod,
            query = searchQuery,
            referenceTimeMs = referenceTimeMs,
            returns = returns
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp)
            .testTag("laporan_penjualan_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            SectionHeader(
                title = "Laporan Penjualan",
                subtitle = if (showCostAndProfit) {
                    "Rincian item terjual, harga beli, harga jual, laba & produk terlaris"
                } else {
                    "Rincian penjualan per item & produk paling banyak terjual"
                }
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
                        ReportPdfHelper.printSalesReportPdf(
                            context = context,
                            settings = settings,
                            operatorName = operatorName,
                            period = selectedPeriod,
                            searchQuery = searchQuery,
                            snapshot = snapshot,
                            showCostAndProfit = showCostAndProfit,
                            periodLabelOverride = effectivePeriodLabel,
                            includeInvoiceHistory = effectiveIncludeInvoiceHistory
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sales_report_print_pdf_btn")
                ) {
                    Icon(Icons.Default.Print, contentDescription = "Print Laporan Penjualan PDF")
                }
                FilledTonalIconButton(
                    onClick = {
                        ReportPdfHelper.shareSalesReportPdf(
                            context = context,
                            settings = settings,
                            operatorName = operatorName,
                            period = selectedPeriod,
                            searchQuery = searchQuery,
                            snapshot = snapshot,
                            showCostAndProfit = showCostAndProfit,
                            periodLabelOverride = effectivePeriodLabel,
                            includeInvoiceHistory = effectiveIncludeInvoiceHistory
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sales_report_share_pdf_btn")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Bagikan PDF Laporan Penjualan")
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SalesReportPeriod.entries.forEach { period ->
                    FilterChip(
                        selected = selectedPeriod == period,
                        onClick = { selectedPeriod = period },
                        label = { Text(period.label) },
                        shape = CircleShape,
                        modifier = Modifier.testTag("sales_period_${period.name.lowercase()}")
                    )
                }
            }
        }

        if (selectedPeriod == SalesReportPeriod.HARI_INI) {
            item {
                DayFilterBar(
                    selectedDayMillis = selectedDayMillis,
                    onSelectDayMillis = { selectedDayMillis = it },
                    testTagPrefix = "sales_report_day_filter"
                )
            }
        } else if (selectedPeriod == SalesReportPeriod.BULAN_INI) {
            item {
                MonthFilterBar(
                    selectedMonthMillis = selectedMonthMillis,
                    onSelectMonthMillis = { selectedMonthMillis = it },
                    testTagPrefix = "sales_report_month_filter"
                )
            }
        } else if (selectedPeriod == SalesReportPeriod.TAHUN_INI) {
            item {
                YearFilterBar(
                    selectedYearMillis = selectedYearMillis,
                    onSelectYearMillis = { selectedYearMillis = it },
                    testTagPrefix = "sales_report_year_filter"
                )
            }
        }

        if (isMonthOrYearPeriod) {
            item {
                ReportInvoiceHistoryToggleRow(
                    checked = showInvoiceHistoryMonthYear,
                    onCheckedChange = { showInvoiceHistoryMonthYear = it },
                    invoiceCount = snapshot.filteredSales.size,
                    testTag = "sales_report_invoice_history_toggle"
                )
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari nama barang, no nota, atau kasir...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Hapus pencarian")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatSummaryCard(
                    title = "Total Penjualan",
                    value = formatRupiah(snapshot.totalRevenue),
                    icon = Icons.Default.TrendingUp,
                    accentColor = SuccessGreen,
                    modifier = Modifier.weight(1f)
                )
                StatSummaryCard(
                    title = "Item Terjual",
                    value = "${snapshot.totalNetQty} pcs (${snapshot.filteredSales.size} Nota)",
                    icon = Icons.Default.ShoppingBag,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (showCostAndProfit) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatSummaryCard(
                        title = "Total Harga Beli",
                        value = formatRupiah(snapshot.totalCost),
                        icon = Icons.Default.ShoppingCart,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    StatSummaryCard(
                        title = "Total Laba",
                        value = formatRupiah(snapshot.totalProfit),
                        icon = Icons.Default.AccountBalanceWallet,
                        accentColor = if (snapshot.totalProfit >= 0L) SuccessGreen else DangerRed,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Top Selling Products Card
        item {
            TopSellingProductsCard(
                topProducts = snapshot.topSellingProducts,
                showCostAndProfit = showCostAndProfit
            )
        }

        // Mode Tabs: Per Item vs Per Transaksi (Per Nota hidden when toggle off for Bulanan/Tahunan)
        if (effectiveIncludeInvoiceHistory) {
            item {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Per Item (${snapshot.itemSummaries.size})", fontWeight = FontWeight.SemiBold) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Per Nota (${snapshot.filteredSales.size})", fontWeight = FontWeight.SemiBold) }
                    )
                }
            }
        } else {
            item {
                SectionHeader(
                    title = "Rincian Penjualan Per Item (${snapshot.itemSummaries.size})",
                    subtitle = "Aktifkan opsi di atas untuk melihat riwayat per nota"
                )
            }
        }

        if (!effectiveIncludeInvoiceHistory || selectedTab == 0) {
            if (snapshot.itemSummaries.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Default.Inventory2,
                        title = "Belum Ada Penjualan Item",
                        subtitle = "Item barang yang terjual pada periode ini akan tampil di sini."
                    )
                }
            } else {
                itemsIndexed(snapshot.itemSummaries, key = { idx, row -> "${row.productId}_${row.productName}_$idx" }) { index, row ->
                    SalesItemSummaryCard(
                        rank = index + 1,
                        row = row,
                        showCostAndProfit = showCostAndProfit
                    )
                }
            }
        } else {
            if (snapshot.filteredSales.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Default.ReceiptLong,
                        title = "Belum Ada Nota Penjualan",
                        subtitle = "Riwayat nota penjualan pada periode ini akan tampil di sini."
                    )
                }
            } else {
                items(snapshot.filteredSales, key = { it.id }) { sale ->
                    SaleHistoryCard(
                        sale = sale,
                        items = snapshot.itemsBySale[sale.id].orEmpty(),
                        showCostAndProfit = showCostAndProfit,
                        onOpenReceipt = { viewModel.showReceiptForSale(sale) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TopSellingProductsCard(
    topProducts: List<SalesItemSummaryRow>,
    showCostAndProfit: Boolean
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.EmojiEvents,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Barang Paling Banyak Terjual",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            if (topProducts.isEmpty()) {
                Text(
                    "Belum ada data barang terjual pada periode ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val best = topProducts.first()
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                shape = CircleShape
                            ) {
                                Text(
                                    "#1 TERLARIS",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                "${best.netQty} pcs terjual",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            best.productName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (showCostAndProfit) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("Beli: ${formatRupiah(best.avgBuyPrice)}", style = MaterialTheme.typography.labelSmall)
                                Text("Jual: ${formatRupiah(best.avgSellPrice)}", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    "Laba: ${formatRupiah(best.totalProfit)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = if (best.totalProfit >= 0L) SuccessGreen else DangerRed
                                )
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("Harga Jual: ${formatRupiah(best.avgSellPrice)}", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    "Total Jual: ${formatRupiah(best.totalSell)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                if (topProducts.size > 1) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    topProducts.drop(1).forEachIndexed { idx, row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "#${idx + 2} ${row.productName}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${row.netQty} pcs • ${formatRupiah(if (showCostAndProfit) row.totalProfit else row.totalSell)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.SemiBold,
                                color = if (showCostAndProfit) SuccessGreen else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SalesItemSummaryCard(
    rank: Int,
    row: SalesItemSummaryRow,
    showCostAndProfit: Boolean
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "$rank. ${row.productName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (row.barcode.isNotBlank()) {
                        Text(
                            row.barcode,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        "${row.netQty} pcs",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (row.returnedQty > 0) {
                Text(
                    "Terjual kotor: ${row.qtySold} pcs • Diretur: ${row.returnedQty} pcs",
                    style = MaterialTheme.typography.labelSmall,
                    color = DangerRed
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (showCostAndProfit) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Harga Beli", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatRupiah(row.avgBuyPrice),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Tot: ${formatRupiah(row.totalCost)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Harga Jual", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatRupiah(row.avgSellPrice),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Tot: ${formatRupiah(row.totalSell)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("Laba", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatRupiah(row.totalProfit),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Bold,
                                color = if (row.totalProfit >= 0L) SuccessGreen else DangerRed
                            )
                            Text(
                                "/pcs: ${formatRupiah(row.avgSellPrice - row.avgBuyPrice)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Harga Jual", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatRupiah(row.avgSellPrice),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Total Penjualan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatRupiah(row.totalSell),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
