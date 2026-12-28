package com.kasirkupos.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.ui.components.DayFilterBar
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.MonthFilterBar
import com.kasirkupos.ui.components.PdfPreviewDialog
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.components.YearFilterBar
import com.kasirkupos.ui.theme.DangerRed
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.ReportPdfHelper
import com.kasirkupos.util.StockMutationFilterType
import com.kasirkupos.util.StockMutationPdfHelper
import com.kasirkupos.util.StockMutationPeriod
import com.kasirkupos.util.StockMutationProductSummary
import com.kasirkupos.util.StockMutationReportSnapshot
import com.kasirkupos.util.StockMutationRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val stockQtyNumberFormatter = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID"))

private fun formatStockMutationDate(timestamp: Long): String {
    if (timestamp <= 0L) return "-"
    return SimpleDateFormat("dd/MM/yy", Locale.US).format(Date(timestamp))
}

private fun formatStockMutationTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.US).format(Date(timestamp))
}

private fun formatQtyOrDash(qty: Int): String = if (qty == 0) "-" else stockQtyNumberFormatter.format(qty)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaporanMutasiStokScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val movements by viewModel.stockMovements.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val operatorName = currentOperator?.name ?: "Kasir"

    var selectedPeriod by remember { mutableStateOf(StockMutationPeriod.BULAN_INI) }
    var selectedDayMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedMonthMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedYearMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var filterType by remember { mutableStateOf(StockMutationFilterType.ALL) }
    var selectedProductId by remember { mutableStateOf<Long?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Riwayat Mutasi, 1 = Rekap Per Produk

    var showFilterPanel by remember { mutableStateOf(false) }
    var showPdfPreview by remember { mutableStateOf(false) }
    var previewPdfFile by remember { mutableStateOf<File?>(null) }
    var isGeneratingPdf by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var pdfError by remember { mutableStateOf<String?>(null) }
    var previewRequestId by remember { mutableIntStateOf(0) }
    var previewProductMode by remember { mutableStateOf(false) }

    val referenceTimeMs = when (selectedPeriod) {
        StockMutationPeriod.HARI_INI -> selectedDayMillis
        StockMutationPeriod.BULAN_INI -> selectedMonthMillis
        StockMutationPeriod.TAHUN_INI -> selectedYearMillis
        StockMutationPeriod.SEMUA -> System.currentTimeMillis()
    }

    val snapshot = remember(
        movements,
        products,
        selectedPeriod,
        filterType,
        selectedProductId,
        searchQuery,
        referenceTimeMs
    ) {
        StockMutationPdfHelper.buildSnapshot(
            allMovements = movements,
            products = products,
            period = selectedPeriod,
            filterType = filterType,
            referenceTimeMs = referenceTimeMs,
            searchQuery = searchQuery,
            selectedProductId = selectedProductId
        )
    }

    val hasActiveExtraFilter = searchQuery.isNotBlank() ||
        filterType != StockMutationFilterType.ALL ||
        selectedProductId != null

    val activeScopeSubtitle = remember(snapshot) {
        buildList {
            add(snapshot.periodDetailLabel)
            add(snapshot.productFilterLabel)
            if (snapshot.filterType != StockMutationFilterType.ALL) add(snapshot.filterType.label)
            if (snapshot.searchQuery.isNotBlank()) add("Cari: \"${snapshot.searchQuery}\"")
        }.joinToString(" • ")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp)
    ) {
        SectionHeader(
            title = "Laporan Mutasi Stok",
            subtitle = activeScopeSubtitle
        )
        Spacer(Modifier.height(8.dp))

        val isProductTab = selectedTab == 1

        // Action bar: Icon-only Preview PDF, Print PDF, Share PDF, Filter (Search)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledIconButton(
                onClick = {
                    val reqId = previewRequestId + 1
                    previewRequestId = reqId
                    val productMode = isProductTab
                    previewProductMode = productMode
                    previewPdfFile = null
                    pdfError = null
                    isGeneratingPdf = true
                    showPdfPreview = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                StockMutationPdfHelper.generateStockMutationPdfFile(
                                    context = context,
                                    settings = settings,
                                    operatorName = operatorName,
                                    snapshot = snapshot,
                                    summaryByProduct = productMode
                                )
                            }
                        }
                        if (previewRequestId == reqId && showPdfPreview) {
                            isGeneratingPdf = false
                            result.onSuccess { previewPdfFile = it }
                                .onFailure { pdfError = it.message ?: "Gagal membuat PDF mutasi stok" }
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("stok_mutasi_preview_pdf_btn")
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = "Preview PDF")
            }
            FilledTonalIconButton(
                onClick = {
                    if (isExportingPdf) return@FilledTonalIconButton
                    isExportingPdf = true
                    val productMode = isProductTab
                    val snap = snapshot
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                StockMutationPdfHelper.generateStockMutationPdfFile(
                                    context = context,
                                    settings = settings,
                                    operatorName = operatorName,
                                    snapshot = snap,
                                    summaryByProduct = productMode
                                )
                            }
                        }
                        isExportingPdf = false
                        result.onSuccess { file ->
                            val modeJobSuffix = if (productMode) "_Per_Produk" else ""
                            ReportPdfHelper.launchA4PdfPrintJob(
                                context = context,
                                pdfFile = file,
                                jobName = "Laporan_Mutasi_Stok_${snap.period.name}$modeJobSuffix"
                            )
                        }.onFailure { err ->
                            viewModel.emitMessage("Gagal mencetak PDF mutasi stok: ${err.message}")
                        }
                    }
                },
                enabled = !isExportingPdf,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("stok_mutasi_print_pdf_btn")
            ) {
                Icon(Icons.Default.Print, contentDescription = "Print PDF")
            }
            FilledTonalIconButton(
                onClick = {
                    if (isExportingPdf) return@FilledTonalIconButton
                    isExportingPdf = true
                    val productMode = isProductTab
                    val snap = snapshot
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                StockMutationPdfHelper.generateStockMutationPdfFile(
                                    context = context,
                                    settings = settings,
                                    operatorName = operatorName,
                                    snapshot = snap,
                                    summaryByProduct = productMode
                                )
                            }
                        }
                        isExportingPdf = false
                        result.onSuccess { file ->
                            val modeLabel = if (productMode) " - Per Produk" else ""
                            ReportPdfHelper.sharePdfFile(
                                context = context,
                                pdfFile = file,
                                subject = "Laporan Mutasi Stok (${snap.periodDetailLabel}$modeLabel) - ${settings.storeName}",
                                chooserTitle = "Bagikan Laporan Mutasi Stok PDF"
                            )
                        }.onFailure { err ->
                            viewModel.emitMessage("Gagal membagikan PDF mutasi stok: ${err.message}")
                        }
                    }
                },
                enabled = !isExportingPdf,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("stok_mutasi_share_pdf_btn")
            ) {
                Icon(Icons.Default.Share, contentDescription = "Bagikan PDF Laporan Mutasi Stok")
            }
            val filterBtnActive = showFilterPanel || hasActiveExtraFilter
            FilledTonalIconButton(
                onClick = { showFilterPanel = !showFilterPanel },
                shape = RoundedCornerShape(12.dp),
                colors = if (filterBtnActive) {
                    IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    IconButtonDefaults.filledTonalIconButtonColors()
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("stok_mutasi_filter_toggle_btn")
            ) {
                Icon(Icons.Default.Search, contentDescription = "Filter & Pencarian")
            }
        }
        Spacer(Modifier.height(8.dp))

        AnimatedVisibility(visible = showFilterPanel) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .testTag("stok_mutasi_filter_panel")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari nama produk, SKU, barcode, catatan...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("stok_mutasi_search_clear_btn")
                                ) {
                                    Icon(Icons.Default.Clear, contentDescription = "Hapus pencarian")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stok_mutasi_search_input")
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StockMutationPeriod.entries.forEach { period ->
                            FilterChip(
                                selected = selectedPeriod == period,
                                onClick = { selectedPeriod = period },
                                label = { Text(period.label) },
                                modifier = Modifier.testTag("stok_mutasi_period_${period.name.lowercase()}")
                            )
                        }
                    }

                    when (selectedPeriod) {
                        StockMutationPeriod.HARI_INI -> DayFilterBar(
                            selectedDayMillis = selectedDayMillis,
                            onSelectDayMillis = { selectedDayMillis = it },
                            testTagPrefix = "stok_mutasi_day_filter"
                        )
                        StockMutationPeriod.BULAN_INI -> MonthFilterBar(
                            selectedMonthMillis = selectedMonthMillis,
                            onSelectMonthMillis = { selectedMonthMillis = it },
                            testTagPrefix = "stok_mutasi_month_filter"
                        )
                        StockMutationPeriod.TAHUN_INI -> YearFilterBar(
                            selectedYearMillis = selectedYearMillis,
                            onSelectYearMillis = { selectedYearMillis = it },
                            testTagPrefix = "stok_mutasi_year_filter"
                        )
                        StockMutationPeriod.SEMUA -> Unit
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StockMutationFilterType.entries.forEach { typeOpt ->
                            FilterChip(
                                selected = filterType == typeOpt,
                                onClick = { filterType = typeOpt },
                                label = { Text(typeOpt.label) },
                                modifier = Modifier.testTag("stok_mutasi_type_${typeOpt.name.lowercase()}")
                            )
                        }
                    }

                    if (products.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedProductId == null,
                                onClick = { selectedProductId = null },
                                label = { Text("Semua Produk") },
                                modifier = Modifier.testTag("stok_mutasi_prod_all")
                            )
                            products.take(25).forEach { prod ->
                                FilterChip(
                                    selected = selectedProductId == prod.id,
                                    onClick = {
                                        selectedProductId = if (selectedProductId == prod.id) null else prod.id
                                    },
                                    label = { Text(prod.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("stok_mutasi_prod_${prod.id}")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2x2 Summary KPI Grid
        StockMutationSummaryGrid(snapshot = snapshot)
        Spacer(Modifier.height(10.dp))

        PrimaryTabRow(
            selectedTabIndex = selectedTab,
            modifier = Modifier.fillMaxWidth()
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Mutasi Stok (${snapshot.rows.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("stok_mutasi_tab_ledger")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Per Produk (${snapshot.productSummaries.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("stok_mutasi_tab_products")
            )
        }
        Spacer(Modifier.height(8.dp))

        when (selectedTab) {
            0 -> StockMutationLedgerTab(
                snapshot = snapshot,
                modifier = Modifier.weight(1f)
            )
            else -> StockMutationProductTab(
                summaries = snapshot.productSummaries,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showPdfPreview) {
        val modeSubtitle = if (previewProductMode) " • Per Produk" else ""
        val modeJobSuffix = if (previewProductMode) "_Per_Produk" else ""
        val modeSubjectSuffix = if (previewProductMode) " - Per Produk" else ""
        PdfPreviewDialog(
            title = if (previewProductMode) "Mutasi Stok (Per Produk)" else "Laporan Mutasi Stok",
            subtitle = "${snapshot.periodDetailLabel} • ${snapshot.productFilterLabel}$modeSubtitle",
            pdfFile = previewPdfFile,
            isGenerating = isGeneratingPdf,
            errorMessage = pdfError,
            onDismiss = {
                previewRequestId += 1
                showPdfPreview = false
                previewPdfFile = null
                isGeneratingPdf = false
                pdfError = null
            },
            onPrint = { file ->
                ReportPdfHelper.launchA4PdfPrintJob(
                    context = context,
                    pdfFile = file,
                    jobName = "Laporan_Mutasi_Stok_${snapshot.period.name}$modeJobSuffix"
                )
            },
            onShare = { file ->
                ReportPdfHelper.sharePdfFile(
                    context = context,
                    pdfFile = file,
                    subject = "Laporan Mutasi Stok (${snapshot.periodDetailLabel}$modeSubjectSuffix) - ${settings.storeName}",
                    chooserTitle = "Bagikan Laporan Mutasi Stok PDF"
                )
            }
        )
    }
}

@Composable
private fun StockMutationSummaryGrid(snapshot: StockMutationReportSnapshot) {
    val netSign = if (snapshot.netChange > 0) "+" else ""
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StockKpiCard(
                label = "Total Stok Masuk",
                value = "+${stockQtyNumberFormatter.format(snapshot.totalIn)}",
                accentColor = SuccessGreen,
                modifier = Modifier.weight(1f)
            )
            StockKpiCard(
                label = "Total Stok Keluar",
                value = "-${stockQtyNumberFormatter.format(snapshot.totalOut)}",
                accentColor = DangerRed,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StockKpiCard(
                label = "Selisih Mutasi",
                value = "$netSign${stockQtyNumberFormatter.format(snapshot.netChange)}",
                accentColor = if (snapshot.netChange >= 0) MaterialTheme.colorScheme.primary else DangerRed,
                modifier = Modifier.weight(1f)
            )
            StockKpiCard(
                label = "Aktivitas / Produk",
                value = "${snapshot.rows.size} Mutasi • ${snapshot.productSummaries.size} Item",
                accentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StockKpiCard(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JetBrainsMonoFamily,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private val SM_COL_NO = 34.dp
private val SM_COL_DATE = 68.dp
private val SM_COL_DESC = 196.dp
private val SM_COL_BEFORE = 62.dp
private val SM_COL_IN = 66.dp
private val SM_COL_OUT = 66.dp
private val SM_COL_AFTER = 64.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StockMutationLedgerTab(
    snapshot: StockMutationReportSnapshot,
    modifier: Modifier = Modifier
) {
    if (snapshot.rows.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth()) {
            EmptyStateView(
                Icons.Default.SwapVert,
                "Belum Ada Mutasi Stok",
                "Tidak ada pergerakan stok yang sesuai dengan filter dan periode ini."
            )
        }
        return
    }

    val horizontalScrollState = rememberScrollState()
    val displayRows = remember(snapshot) { snapshot.rows.asReversed() }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 4.dp)
        ) {
            Icon(
                Icons.Default.Swipe,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Geser tabel ke samping untuk melihat kolom Awal, Masuk, Keluar & Akhir",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Card(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(horizontalScrollState)
            ) {
                val tableW = SM_COL_NO + SM_COL_DATE + SM_COL_DESC + SM_COL_BEFORE + SM_COL_IN + SM_COL_OUT + SM_COL_AFTER
                LazyColumn(
                    modifier = Modifier
                        .width(tableW)
                        .fillMaxHeight()
                ) {
                    stickyHeader {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StockTableHeaderCell("No", SM_COL_NO, TextAlign.Center)
                            StockTableHeaderCell("Tanggal", SM_COL_DATE, TextAlign.Start)
                            StockTableHeaderCell("Produk / Jenis / Catatan", SM_COL_DESC, TextAlign.Start)
                            StockTableHeaderCell("Awal", SM_COL_BEFORE, TextAlign.End)
                            StockTableHeaderCell("Masuk", SM_COL_IN, TextAlign.End)
                            StockTableHeaderCell("Keluar", SM_COL_OUT, TextAlign.End)
                            StockTableHeaderCell("Akhir", SM_COL_AFTER, TextAlign.End)
                        }
                    }

                    itemsIndexed(
                        items = displayRows,
                        key = { _, row -> "${row.entry.id}_${row.no}" }
                    ) { idx, row ->
                        StockMutationRowItem(row = row, isZebra = idx % 2 == 1)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    }

                    item(key = "total_mutasi_stok") {
                        HorizontalDivider(thickness = 1.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(Modifier.width(SM_COL_NO + SM_COL_DATE))
                            Text(
                                text = "TOTAL PERGERAKAN STOK",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .width(SM_COL_DESC + SM_COL_BEFORE)
                                    .padding(horizontal = 6.dp)
                            )
                            StockTableNumberCell(
                                text = "+${stockQtyNumberFormatter.format(snapshot.totalIn)}",
                                width = SM_COL_IN,
                                color = SuccessGreen,
                                bold = true
                            )
                            StockTableNumberCell(
                                text = "-${stockQtyNumberFormatter.format(snapshot.totalOut)}",
                                width = SM_COL_OUT,
                                color = DangerRed,
                                bold = true
                            )
                            val netSign = if (snapshot.netChange > 0) "+" else ""
                            StockTableNumberCell(
                                text = "$netSign${stockQtyNumberFormatter.format(snapshot.netChange)}",
                                width = SM_COL_AFTER,
                                color = if (snapshot.netChange >= 0) SuccessGreen else DangerRed,
                                bold = true
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                        Spacer(Modifier.height(2.dp))
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                    }
                }
            }
        }
    }
}

@Composable
private fun StockTableHeaderCell(text: String, width: Dp, align: TextAlign) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onPrimary,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        textAlign = align,
        maxLines = 1,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 6.dp)
    )
}

@Composable
private fun StockTableNumberCell(text: String, width: Dp, color: Color, bold: Boolean) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.bodySmall.copy(
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.5.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
        ),
        textAlign = TextAlign.End,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 6.dp)
    )
}

@Composable
private fun StockMutationRowItem(row: StockMutationRow, isZebra: Boolean) {
    val mv = row.entry
    val meta = remember(row) {
        buildList {
            add(row.typeLabel)
            if (mv.note.isNotBlank()) add(mv.note)
        }.joinToString(" • ")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isZebra) MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.surface
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = row.no.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .width(SM_COL_NO)
                .padding(horizontal = 4.dp)
        )
        Column(
            modifier = Modifier
                .width(SM_COL_DATE)
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = formatStockMutationDate(mv.timestamp),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                maxLines = 1
            )
            val timeStr = formatStockMutationTime(mv.timestamp)
            if (timeStr.isNotEmpty()) {
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Column(
            modifier = Modifier
                .width(SM_COL_DESC)
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = mv.productName.ifBlank { "-" },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        StockTableNumberCell(
            text = stockQtyNumberFormatter.format(row.stockBefore),
            width = SM_COL_BEFORE,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            bold = false
        )
        StockTableNumberCell(
            text = if (row.qtyIn > 0) "+${formatQtyOrDash(row.qtyIn)}" else "-",
            width = SM_COL_IN,
            color = if (row.qtyIn > 0) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            bold = row.qtyIn > 0
        )
        StockTableNumberCell(
            text = if (row.qtyOut > 0) "-${formatQtyOrDash(row.qtyOut)}" else "-",
            width = SM_COL_OUT,
            color = if (row.qtyOut > 0) DangerRed else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            bold = row.qtyOut > 0
        )
        StockTableNumberCell(
            text = stockQtyNumberFormatter.format(mv.stockAfter),
            width = SM_COL_AFTER,
            color = MaterialTheme.colorScheme.onSurface,
            bold = true
        )
    }
}

@Composable
private fun StockMutationProductTab(
    summaries: List<StockMutationProductSummary>,
    modifier: Modifier = Modifier
) {
    if (summaries.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth()) {
            EmptyStateView(
                Icons.Default.Inventory2,
                "Belum Ada Rekap Produk",
                "Mutasi stok per produk akan dirangkum otomatis di sini."
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(summaries, key = { it.productId }) { item ->
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.productName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildList {
                                if (item.sku.isNotBlank()) add("SKU: ${item.sku}")
                                add("${item.movementCount} mutasi")
                            }.joinToString(" • ")
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Stok Saat Ini",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${stockQtyNumberFormatter.format(item.currentStock)} ${item.unit}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Masuk: +${stockQtyNumberFormatter.format(item.totalIn)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = SuccessGreen
                        )
                        Text(
                            text = "Keluar: -${stockQtyNumberFormatter.format(item.totalOut)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = DangerRed
                        )
                        val sign = if (item.netChange > 0) "+" else ""
                        Text(
                            text = "Selisih: $sign${stockQtyNumberFormatter.format(item.netChange)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFamily,
                            color = if (item.netChange >= 0) SuccessGreen else DangerRed
                        )
                    }
                }
            }
        }
    }
}
