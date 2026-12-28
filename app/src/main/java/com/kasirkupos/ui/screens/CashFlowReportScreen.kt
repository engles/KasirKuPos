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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.ui.components.DayFilterBar
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.MonthFilterBar
import com.kasirkupos.ui.components.PdfPreviewDialog
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.theme.DangerRed
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.CashFlowLedgerRow
import com.kasirkupos.util.CashFlowLedgerSnapshot
import com.kasirkupos.util.CashFlowPdfHelper
import com.kasirkupos.util.CashFlowPeriod
import com.kasirkupos.util.ReportPdfHelper
import com.kasirkupos.util.formatRupiah
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CashFlowCategorySummary(
    val categoryKey: String,
    val categoryLabel: String,
    val transactionCount: Int,
    val totalDebit: Long,
    val totalCredit: Long
) {
    val netAmount: Long get() = totalDebit - totalCredit
}

object CashFlowReportAggregator {
    fun humanizeCategory(raw: String): String {
        if (raw.isBlank()) return "Lainnya"
        return raw.replace("_", " ")
            .lowercase(Locale("in", "ID"))
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }

    fun summarizeByCategory(rows: List<CashFlowLedgerRow>): List<CashFlowCategorySummary> {
        return rows.groupBy { it.entry.category.ifBlank { "LAINNYA" } }
            .map { (key, grouped) ->
                CashFlowCategorySummary(
                    categoryKey = key,
                    categoryLabel = humanizeCategory(key),
                    transactionCount = grouped.size,
                    totalDebit = grouped.sumOf { it.debit },
                    totalCredit = grouped.sumOf { it.credit }
                )
            }
            .sortedByDescending { it.totalDebit + it.totalCredit }
    }
}

private val idNumberFormatter = NumberFormat.getNumberInstance(Locale("in", "ID"))

private fun formatLedgerCellAmount(amount: Long): String {
    if (amount == 0L) return "-"
    val prefix = if (amount < 0L) "-" else ""
    return prefix + idNumberFormatter.format(kotlin.math.abs(amount))
}

private fun formatLedgerBalance(amount: Long): String {
    val prefix = if (amount < 0L) "-" else ""
    return prefix + idNumberFormatter.format(kotlin.math.abs(amount))
}

private fun formatJournalDate(timestamp: Long): String {
    if (timestamp <= 0L) return "-"
    return SimpleDateFormat("dd/MM/yy", Locale.US).format(Date(timestamp))
}

private fun formatJournalTime(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.US).format(Date(timestamp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaporanArusKasScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val operatorName = currentOperator?.name ?: "Kasir"

    var selectedPeriod by remember { mutableStateOf(CashFlowPeriod.BULAN_INI) }
    var selectedDayMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedMonthMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var filterType by remember { mutableStateOf("ALL") }
    var filterBoxId by remember { mutableStateOf<Long?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Jurnal / Buku Kas, 1 = Per Kategori

    var showPdfPreview by remember { mutableStateOf(false) }
    var previewPdfFile by remember { mutableStateOf<File?>(null) }
    var isGeneratingPdf by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var pdfError by remember { mutableStateOf<String?>(null) }
    var previewRequestId by remember { mutableIntStateOf(0) }
    var previewCategoryMode by remember { mutableStateOf(false) }
    var showFilterPanel by remember { mutableStateOf(false) }

    val referenceTimeMs = when (selectedPeriod) {
        CashFlowPeriod.HARI_INI -> selectedDayMillis
        CashFlowPeriod.BULAN_INI -> selectedMonthMillis
        CashFlowPeriod.SEMUA -> System.currentTimeMillis()
    }

    val snapshot = remember(cashFlows, cashboxes, selectedPeriod, filterType, filterBoxId, searchQuery, referenceTimeMs) {
        CashFlowPdfHelper.buildLedgerSnapshot(
            allCashFlows = cashFlows,
            cashboxes = cashboxes,
            period = selectedPeriod,
            filterType = filterType,
            filterBoxId = filterBoxId,
            referenceTimeMs = referenceTimeMs,
            searchQuery = searchQuery
        )
    }

    val categorySummaries = remember(snapshot) {
        CashFlowReportAggregator.summarizeByCategory(snapshot.rows)
    }

    val hasActiveExtraFilter = searchQuery.isNotBlank() || filterType != "ALL" || filterBoxId != null
    val activeScopeSubtitle = remember(snapshot, filterType, searchQuery) {
        buildList {
            add(snapshot.periodDetailLabel.ifBlank { snapshot.period.label })
            add(snapshot.cashboxLabel)
            if (filterType == "IN") add("Debet")
            else if (filterType == "OUT") add("Kredit")
            if (searchQuery.isNotBlank()) add("Cari: \"${searchQuery.trim()}\"")
        }.joinToString(" • ")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp)
    ) {
        SectionHeader(
            title = "Laporan Arus Kas & Jurnal",
            subtitle = activeScopeSubtitle
        )
        Spacer(Modifier.height(8.dp))

        val isCategoryTab = selectedTab == 1

        // Action bar: Icon-only Preview PDF, Print PDF, Share PDF, and Filter (Search)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledIconButton(
                onClick = {
                    val reqId = previewRequestId + 1
                    previewRequestId = reqId
                    val categoryMode = isCategoryTab
                    previewCategoryMode = categoryMode
                    previewPdfFile = null
                    pdfError = null
                    isGeneratingPdf = true
                    showPdfPreview = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                CashFlowPdfHelper.generateCashFlowPdfFile(
                                    context = context,
                                    settings = settings,
                                    operatorName = operatorName,
                                    snapshot = snapshot,
                                    summaryByCategory = categoryMode
                                )
                            }
                        }
                        if (previewRequestId == reqId && showPdfPreview) {
                            isGeneratingPdf = false
                            result.onSuccess { previewPdfFile = it }
                                .onFailure { pdfError = it.message ?: "Gagal membuat file PDF arus kas" }
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("jurnal_preview_pdf_btn")
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = "Preview PDF")
            }
            FilledTonalIconButton(
                onClick = {
                    if (isExportingPdf) return@FilledTonalIconButton
                    isExportingPdf = true
                    val categoryMode = isCategoryTab
                    val snap = snapshot
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                CashFlowPdfHelper.generateCashFlowPdfFile(
                                    context = context,
                                    settings = settings,
                                    operatorName = operatorName,
                                    snapshot = snap,
                                    summaryByCategory = categoryMode
                                )
                            }
                        }
                        isExportingPdf = false
                        result.onSuccess { file ->
                            val modeJobSuffix = if (categoryMode) "_Per_Kategori" else ""
                            ReportPdfHelper.launchA4PdfPrintJob(
                                context = context,
                                pdfFile = file,
                                jobName = "Laporan_Arus_Kas_${snap.period.name}$modeJobSuffix"
                            )
                        }.onFailure { err ->
                            viewModel.emitMessage("Gagal mencetak PDF arus kas: ${err.message}")
                        }
                    }
                },
                enabled = !isExportingPdf,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("jurnal_print_pdf_btn")
            ) {
                Icon(Icons.Default.Print, contentDescription = "Print PDF")
            }
            FilledTonalIconButton(
                onClick = {
                    if (isExportingPdf) return@FilledTonalIconButton
                    isExportingPdf = true
                    val categoryMode = isCategoryTab
                    val snap = snapshot
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                CashFlowPdfHelper.generateCashFlowPdfFile(
                                    context = context,
                                    settings = settings,
                                    operatorName = operatorName,
                                    snapshot = snap,
                                    summaryByCategory = categoryMode
                                )
                            }
                        }
                        isExportingPdf = false
                        result.onSuccess { file ->
                            val periodLabel = snap.periodDetailLabel.ifBlank { snap.period.label }
                            val modeLabel = if (categoryMode) " - Per Kategori" else ""
                            ReportPdfHelper.sharePdfFile(
                                context = context,
                                pdfFile = file,
                                subject = "Laporan Arus Kas ($periodLabel$modeLabel) - ${settings.storeName}",
                                chooserTitle = "Bagikan Laporan Arus Kas PDF"
                            )
                        }.onFailure { err ->
                            viewModel.emitMessage("Gagal membagikan PDF arus kas: ${err.message}")
                        }
                    }
                },
                enabled = !isExportingPdf,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("jurnal_share_pdf_btn")
            ) {
                Icon(Icons.Default.Share, contentDescription = "Bagikan PDF Laporan Arus Kas")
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
                    .testTag("jurnal_filter_toggle_btn")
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
                    .testTag("jurnal_filter_panel")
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
                        placeholder = { Text("Cari keterangan, kategori, akun, ref, kasir...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("jurnal_search_clear_btn")
                                ) {
                                    Icon(Icons.Default.Clear, contentDescription = "Hapus pencarian")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("jurnal_search_input")
                    )

                    // Period filters
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CashFlowPeriod.entries.forEach { period ->
                            FilterChip(
                                selected = selectedPeriod == period,
                                onClick = { selectedPeriod = period },
                                label = { Text(period.label) },
                                modifier = Modifier.testTag("jurnal_period_${period.name.lowercase()}")
                            )
                        }
                    }

                    if (selectedPeriod == CashFlowPeriod.HARI_INI) {
                        DayFilterBar(
                            selectedDayMillis = selectedDayMillis,
                            onSelectDayMillis = { selectedDayMillis = it },
                            testTagPrefix = "jurnal_day_filter"
                        )
                    } else if (selectedPeriod == CashFlowPeriod.BULAN_INI) {
                        MonthFilterBar(
                            selectedMonthMillis = selectedMonthMillis,
                            onSelectMonthMillis = { selectedMonthMillis = it },
                            testTagPrefix = "jurnal_month_filter"
                        )
                    }

                    // Type & cashbox filters
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = filterType == "ALL",
                            onClick = { filterType = "ALL" },
                            label = { Text("Semua") },
                            modifier = Modifier.testTag("jurnal_type_all")
                        )
                        FilterChip(
                            selected = filterType == "IN",
                            onClick = { filterType = "IN" },
                            label = { Text("Debet (Masuk)") },
                            modifier = Modifier.testTag("jurnal_type_in")
                        )
                        FilterChip(
                            selected = filterType == "OUT",
                            onClick = { filterType = "OUT" },
                            label = { Text("Kredit (Keluar)") },
                            modifier = Modifier.testTag("jurnal_type_out")
                        )
                        FilterChip(
                            selected = filterBoxId == null,
                            onClick = { filterBoxId = null },
                            label = { Text("Semua Kas") },
                            modifier = Modifier.testTag("jurnal_box_all")
                        )
                        cashboxes.forEach { box ->
                            FilterChip(
                                selected = filterBoxId == box.id,
                                onClick = { filterBoxId = if (filterBoxId == box.id) null else box.id },
                                label = { Text(box.name) },
                                modifier = Modifier.testTag("jurnal_box_${box.id}")
                            )
                        }
                    }
                }
            }
        }

        // 2x2 Accounting KPI Summary Grid
        AccountingSummaryGrid(snapshot = snapshot)
        Spacer(Modifier.height(10.dp))

        // Tabs: Jurnal / Buku Kas vs Per Kategori
        PrimaryTabRow(
            selectedTabIndex = selectedTab,
            modifier = Modifier.fillMaxWidth()
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Jurnal / Buku Kas (${snapshot.rows.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("jurnal_tab_ledger")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Per Kategori (${categorySummaries.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("jurnal_tab_category")
            )
        }
        Spacer(Modifier.height(8.dp))

        when (selectedTab) {
            0 -> JournalLedgerTab(
                snapshot = snapshot,
                modifier = Modifier.weight(1f)
            )
            else -> CategorySummaryTab(
                summaries = categorySummaries,
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showPdfPreview) {
        val modeSubtitle = if (previewCategoryMode) " • Per Kategori" else ""
        val modeJobSuffix = if (previewCategoryMode) "_Per_Kategori" else ""
        val modeSubjectSuffix = if (previewCategoryMode) " - Per Kategori" else ""
        PdfPreviewDialog(
            title = if (previewCategoryMode) "Arus Kas & Jurnal (Per Kategori)" else "Laporan Arus Kas & Jurnal",
            subtitle = "${snapshot.periodDetailLabel.ifBlank { snapshot.period.label }} • ${snapshot.cashboxLabel}$modeSubtitle",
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
                    jobName = "Laporan_Arus_Kas_${snapshot.period.name}$modeJobSuffix"
                )
            },
            onShare = { file ->
                ReportPdfHelper.sharePdfFile(
                    context = context,
                    pdfFile = file,
                    subject = "Laporan Arus Kas (${snapshot.periodDetailLabel.ifBlank { snapshot.period.label }}$modeSubjectSuffix) - ${settings.storeName}",
                    chooserTitle = "Bagikan Laporan Arus Kas PDF"
                )
            }
        )
    }
}

@Composable
private fun AccountingSummaryGrid(snapshot: CashFlowLedgerSnapshot) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val firstLabel = if (snapshot.isFullReconciled) "Saldo Awal" else "Jumlah Mutasi"
            val firstValue = if (snapshot.isFullReconciled) {
                formatRupiah(snapshot.openingBalance)
            } else {
                "${snapshot.rows.size} Baris"
            }
            AccountingKpiCard(
                label = firstLabel,
                value = firstValue,
                accentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            AccountingKpiCard(
                label = "Total Debet (Masuk)",
                value = formatRupiah(snapshot.totalDebit),
                accentColor = SuccessGreen,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AccountingKpiCard(
                label = "Total Kredit (Keluar)",
                value = formatRupiah(snapshot.totalCredit),
                accentColor = DangerRed,
                modifier = Modifier.weight(1f)
            )
            val endLabel = if (snapshot.isFullReconciled) "Saldo Akhir Kas" else "Selisih (D - K)"
            val endValue = if (snapshot.isFullReconciled) snapshot.closingBalance else snapshot.netChange
            AccountingKpiCard(
                label = endLabel,
                value = formatRupiah(endValue),
                accentColor = if (endValue >= 0L) MaterialTheme.colorScheme.primary else DangerRed,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun AccountingKpiCard(
    label: String,
    value: String,
    accentColor: androidx.compose.ui.graphics.Color,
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

private val COL_NO_W = 34.dp
private val COL_DATE_W = 68.dp
private val COL_DESC_W = 200.dp
private val COL_DEBIT_W = 94.dp
private val COL_CREDIT_W = 94.dp
private val COL_BALANCE_W = 102.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun JournalLedgerTab(
    snapshot: CashFlowLedgerSnapshot,
    modifier: Modifier = Modifier
) {
    if (snapshot.rows.isEmpty() && !snapshot.isFullReconciled) {
        Box(modifier = modifier.fillMaxWidth()) {
            EmptyStateView(
                Icons.AutoMirrored.Filled.MenuBook,
                "Tidak Ada Mutasi Jurnal",
                "Belum ada catatan arus kas yang cocok dengan filter dan pencarian ini."
            )
        }
        return
    }

    val horizontalScrollState = rememberScrollState()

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
                text = "Geser tabel ke samping untuk melihat seluruh kolom Debet, Kredit & Saldo",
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
                LazyColumn(
                    modifier = Modifier
                        .width(COL_NO_W + COL_DATE_W + COL_DESC_W + COL_DEBIT_W + COL_CREDIT_W + COL_BALANCE_W)
                        .fillMaxHeight()
                ) {
                    // Table header
                    stickyHeader {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TableHeaderCell("No", COL_NO_W, TextAlign.Center)
                            TableHeaderCell("Tanggal", COL_DATE_W, TextAlign.Start)
                            TableHeaderCell("Keterangan / Akun / Ref", COL_DESC_W, TextAlign.Start)
                            TableHeaderCell("Debet (Rp)", COL_DEBIT_W, TextAlign.End)
                            TableHeaderCell("Kredit (Rp)", COL_CREDIT_W, TextAlign.End)
                            TableHeaderCell("Saldo (Rp)", COL_BALANCE_W, TextAlign.End)
                        }
                    }

                    // Opening balance row
                    if (snapshot.isFullReconciled) {
                        item(key = "opening_balance") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Spacer(Modifier.width(COL_NO_W + COL_DATE_W))
                                Text(
                                    text = "Saldo Awal (${snapshot.cashboxLabel})",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .width(COL_DESC_W)
                                        .padding(horizontal = 6.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                TableMoneyCell("-", COL_DEBIT_W, MaterialTheme.colorScheme.onSurfaceVariant, bold = false)
                                TableMoneyCell("-", COL_CREDIT_W, MaterialTheme.colorScheme.onSurfaceVariant, bold = false)
                                TableMoneyCell(
                                    formatLedgerBalance(snapshot.openingBalance),
                                    COL_BALANCE_W,
                                    if (snapshot.openingBalance >= 0L) MaterialTheme.colorScheme.onSurface else DangerRed,
                                    bold = true
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        }
                    }

                    if (snapshot.rows.isEmpty()) {
                        item(key = "empty_rows") {
                            Text(
                                text = "Belum ada mutasi arus kas pada periode ini.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp, horizontal = 12.dp)
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        }
                    } else {
                        itemsIndexed(
                            items = snapshot.rows,
                            key = { _, row -> "${row.entry.id}_${row.no}" }
                        ) { idx, row ->
                            JournalLedgerRowItem(row = row, isZebra = idx % 2 == 1)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        }
                    }

                    // Total mutasi row
                    item(key = "total_row") {
                        HorizontalDivider(thickness = 1.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(Modifier.width(COL_NO_W + COL_DATE_W))
                            Text(
                                text = "JUMLAH MUTASI",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .width(COL_DESC_W)
                                    .padding(horizontal = 6.dp)
                            )
                            TableMoneyCell(
                                formatLedgerBalance(snapshot.totalDebit),
                                COL_DEBIT_W,
                                SuccessGreen,
                                bold = true
                            )
                            TableMoneyCell(
                                formatLedgerBalance(snapshot.totalCredit),
                                COL_CREDIT_W,
                                DangerRed,
                                bold = true
                            )
                            TableMoneyCell(
                                formatLedgerBalance(snapshot.netChange),
                                COL_BALANCE_W,
                                MaterialTheme.colorScheme.onSurface,
                                bold = true
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    }

                    // Closing balance row with classic double underline
                    item(key = "closing_row") {
                        val closingLabel = if (snapshot.isFullReconciled) {
                            "SALDO AKHIR KAS"
                        } else {
                            "SELISIH (D - K)"
                        }
                        val closingVal = if (snapshot.isFullReconciled) snapshot.closingBalance else snapshot.netChange
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(Modifier.width(COL_NO_W + COL_DATE_W))
                            Text(
                                text = closingLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .width(COL_DESC_W)
                                    .padding(horizontal = 6.dp)
                            )
                            Spacer(Modifier.width(COL_DEBIT_W + COL_CREDIT_W))
                            TableMoneyCell(
                                formatLedgerBalance(closingVal),
                                COL_BALANCE_W,
                                if (closingVal >= 0L) MaterialTheme.colorScheme.primary else DangerRed,
                                bold = true
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                        Spacer(Modifier.height(2.dp))
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TableHeaderCell(text: String, width: androidx.compose.ui.unit.Dp, align: TextAlign) {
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
private fun TableMoneyCell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    color: androidx.compose.ui.graphics.Color,
    bold: Boolean
) {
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
private fun JournalLedgerRowItem(row: CashFlowLedgerRow, isZebra: Boolean) {
    val cf = row.entry
    val meta = remember(cf) {
        buildList {
            add(cf.cashboxName.ifBlank { "Kas" })
            add(CashFlowReportAggregator.humanizeCategory(cf.category))
            if (cf.referenceNo.isNotBlank()) add("Ref: ${cf.referenceNo}")
            if (cf.operatorName.isNotBlank()) add(cf.operatorName)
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
                .width(COL_NO_W)
                .padding(horizontal = 4.dp)
        )
        Column(
            modifier = Modifier
                .width(COL_DATE_W)
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = formatJournalDate(cf.timestamp),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                maxLines = 1
            )
            val timeStr = formatJournalTime(cf.timestamp)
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
                .width(COL_DESC_W)
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = cf.description.ifBlank { "-" },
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
        TableMoneyCell(
            text = formatLedgerCellAmount(row.debit),
            width = COL_DEBIT_W,
            color = if (row.debit > 0L) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            bold = row.debit > 0L
        )
        TableMoneyCell(
            text = formatLedgerCellAmount(row.credit),
            width = COL_CREDIT_W,
            color = if (row.credit > 0L) DangerRed else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            bold = row.credit > 0L
        )
        TableMoneyCell(
            text = formatLedgerBalance(row.runningBalance),
            width = COL_BALANCE_W,
            color = if (row.runningBalance >= 0L) MaterialTheme.colorScheme.onSurface else DangerRed,
            bold = true
        )
    }
}

@Composable
private fun CategorySummaryTab(
    summaries: List<CashFlowCategorySummary>,
    modifier: Modifier = Modifier
) {
    if (summaries.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth()) {
            EmptyStateView(
                Icons.Default.PieChart,
                "Belum Ada Ringkasan Kategori",
                "Mutasi arus kas akan dikelompokkan otomatis berdasarkan kategori transaksi."
            )
        }
        return
    }

    val grandVolume = remember(summaries) {
        summaries.sumOf { it.totalDebit + it.totalCredit }.coerceAtLeast(1L)
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(summaries, key = { it.categoryKey }) { item ->
            val ratio = ((item.totalDebit + item.totalCredit).toFloat() / grandVolume.toFloat()).coerceIn(0f, 1f)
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
                                text = item.categoryLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.transactionCount} transaksi",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Selisih",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatRupiah(item.netAmount),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFamily,
                                color = if (item.netAmount >= 0L) SuccessGreen else DangerRed
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Debet: ${formatRupiah(item.totalDebit)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Kredit: ${formatRupiah(item.totalCredit)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = DangerRed,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = if (item.netAmount >= 0L) SuccessGreen else DangerRed,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                }
            }
        }
    }
}
