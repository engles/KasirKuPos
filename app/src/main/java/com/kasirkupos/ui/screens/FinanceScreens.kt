package com.kasirkupos.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.data.local.CashboxEntity
import com.kasirkupos.data.local.DebtReceivableEntity
import com.kasirkupos.ui.components.DayFilterBar
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.MonthFilterBar
import com.kasirkupos.ui.components.PdfPreviewDialog
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.components.StatSummaryCard
import com.kasirkupos.ui.theme.DangerRed
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.CashFlowPdfHelper
import com.kasirkupos.util.CashFlowPeriod
import com.kasirkupos.util.ReceiptShareHelper
import com.kasirkupos.util.ReportPdfHelper
import com.kasirkupos.util.formatDateOnly
import com.kasirkupos.util.formatDateTime
import com.kasirkupos.util.formatRupiah
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CashTransactionFormScreen(
    viewModel: PosViewModel,
    title: String,
    subtitle: String,
    categoryKey: String,
    isIncome: Boolean
) {
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val isKasir = !PosViewModel.canRoleEditCashflow(currentOperator?.role)

    var selectedCashboxId by remember(cashboxes) { mutableStateOf(cashboxes.firstOrNull()?.id ?: 1L) }
    var amountText by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    val history = remember(cashFlows, categoryKey) {
        cashFlows.filter { it.category == categoryKey }
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (isKasir) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mode Baca Saja (Kasir)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(
                            "User Kasir tidak memiliki izin untuk menambah atau mengedit cashflow ($title).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        } else {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title, subtitle)
                    Text(if (isIncome) "Masuk ke Cashbox:" else "Ambil dari Cashbox:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cashboxes.forEach { box ->
                            FilterChip(
                                selected = selectedCashboxId == box.id,
                                onClick = { selectedCashboxId = box.id },
                                label = { Text("${box.name} (${formatRupiah(box.balance)})") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter { c -> c.isDigit() } },
                        label = { Text("Nominal (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Keterangan / Keperluan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val amt = amountText.toLongOrNull() ?: 0L
                            if (amt > 0L) {
                                viewModel.recordCashTransaction(
                                    cashboxId = selectedCashboxId,
                                    isIncome = isIncome,
                                    category = categoryKey,
                                    amount = amt,
                                    description = description.ifBlank { title }
                                )
                                amountText = ""
                                description = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(if (isIncome) Icons.Default.AddCircle else Icons.Default.RemoveCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Simpan $title")
                    }
                }
            }
        }

        SectionHeader("Riwayat $title (${history.size})")
        if (history.isEmpty()) {
            EmptyStateView(Icons.Default.Receipt, "Belum Ada Catatan", "Catatan $title akan tampil di sini.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(history, key = { it.id }) { cf ->
                    Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(cf.description, fontWeight = FontWeight.SemiBold)
                                Text("${cf.cashboxName} • ${formatDateTime(cf.timestamp)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                "${if (isIncome) "+" else "-"}${formatRupiah(cf.amount)}",
                                fontWeight = FontWeight.Bold,
                                fontFamily = JetBrainsMonoFamily,
                                color = if (isIncome) SuccessGreen else DangerRed
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DebtReceivableScreen(
    viewModel: PosViewModel,
    type: String // "HUTANG" or "PIUTANG"
) {
    val context = LocalContext.current
    val allRecords by viewModel.debtsReceivables.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val records = remember(allRecords, type) { allRecords.filter { it.type == type } }
    val totalOutstanding = records.sumOf { (it.totalAmount - it.paidAmount).coerceAtLeast(0L) }

    var payTarget by remember { mutableStateOf<DebtReceivableEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val isPiutang = type == "PIUTANG"
    val title = if (isPiutang) "Piutang Pelanggan" else "Hutang ke Supplier"

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Tambah $type")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            StatSummaryCard(
                title = "Total Sisa $title",
                value = formatRupiah(totalOutstanding),
                icon = if (isPiutang) Icons.Default.CallReceived else Icons.Default.CallMade,
                accentColor = if (isPiutang) SuccessGreen else DangerRed,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))

            if (records.isEmpty()) {
                EmptyStateView(Icons.Default.AccountBalanceWallet, "Tidak Ada $title", "Catatan $title otomatis muncul dari transaksi Tempo atau tambah manual.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(records, key = { it.id }) { rec ->
                        val sisa = (rec.totalAmount - rec.paidAmount).coerceAtLeast(0L)
                        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(rec.partnerName, fontWeight = FontWeight.Bold)
                                        Text("${rec.refInvoiceNo.ifBlank { "Manual" }} • Status: ${rec.status}", style = MaterialTheme.typography.bodySmall)
                                        if (rec.dueDate > 0L) {
                                            Text("Jatuh tempo: ${formatDateOnly(rec.dueDate)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Sisa: ${formatRupiah(sisa)}", fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily, color = if (sisa > 0) DangerRed else SuccessGreen)
                                        Text("Total: ${formatRupiah(rec.totalAmount)}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                if (sisa > 0L) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(onClick = { payTarget = rec }) {
                                            Text(if (isPiutang) "Terima Cicilan / Lunas" else "Bayar Hutang")
                                        }
                                        if (isPiutang && rec.partnerPhone.isNotBlank()) {
                                            OutlinedButton(onClick = {
                                                val msg = "Halo ${rec.partnerName}, pengingat tagihan ${rec.refInvoiceNo} sebesar ${formatRupiah(sisa)}. Terima kasih."
                                                ReceiptShareHelper.sendToWhatsApp(context, rec.partnerPhone, msg)
                                            }) {
                                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("WA Tagih")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    payTarget?.let { rec ->
        val sisa = (rec.totalAmount - rec.paidAmount).coerceAtLeast(0L)
        var amountText by remember(rec.id) { mutableStateOf(sisa.toString()) }
        var cashboxId by remember { mutableStateOf(cashboxes.firstOrNull()?.id ?: 1L) }

        AlertDialog(
            onDismissRequest = { payTarget = null },
            title = { Text(if (isPiutang) "Terima Pembayaran Piutang" else "Bayar Hutang") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${rec.partnerName} — Sisa: ${formatRupiah(sisa)}")
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter { c -> c.isDigit() } },
                        label = { Text("Nominal Pembayaran") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cashboxes.forEach { box ->
                            FilterChip(selected = cashboxId == box.id, onClick = { cashboxId = box.id }, label = { Text(box.name) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amountText.toLongOrNull() ?: 0L
                    if (amt > 0L) {
                        viewModel.payDebtOrReceive(rec, amt, cashboxId)
                        payTarget = null
                    }
                }) { Text("Proses") }
            },
            dismissButton = { TextButton(onClick = { payTarget = null }) { Text("Batal") } }
        )
    }

    if (showAddDialog) {
        var partnerName by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var amountText by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Catat $type Manual") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = partnerName, onValueChange = { partnerName = it }, label = { Text(if (isPiutang) "Nama Pelanggan" else "Nama Supplier") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("No. HP (Opsional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = amountText, onValueChange = { amountText = it.filter { c -> c.isDigit() } }, label = { Text("Total Nominal (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amountText.toLongOrNull() ?: 0L
                    if (partnerName.isNotBlank() && amt > 0L) {
                        scope.launch {
                            viewModel.repo.addManualDebtReceivable(
                                DebtReceivableEntity(
                                    type = type,
                                    partnerId = null,
                                    partnerName = partnerName.trim(),
                                    partnerPhone = phone.trim(),
                                    refInvoiceNo = "MAN-${System.currentTimeMillis() % 10000}",
                                    totalAmount = amt,
                                    dueDate = System.currentTimeMillis() + 7L * 24 * 3600 * 1000L,
                                    notes = notes.trim()
                                )
                            )
                        }
                        showAddDialog = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Batal") } }
        )
    }
}

@Composable
fun CashboxScreen(viewModel: PosViewModel) {
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val isKasir = !PosViewModel.canRoleEditCashflow(currentOperator?.role)
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CashboxEntity?>(null) }

    val totalBalance = cashboxes.sumOf { it.balance }

    Scaffold(
        floatingActionButton = {
            if (!isKasir) {
                FloatingActionButton(onClick = { editing = null; showForm = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Tambah Cashbox")
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            StatSummaryCard(
                title = "Total Saldo Semua Cashbox",
                value = formatRupiah(totalBalance),
                icon = Icons.Default.AccountBalance,
                modifier = Modifier.fillMaxWidth()
            )
            if (isKasir) {
                Spacer(Modifier.height(10.dp))
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            "Mode baca saja: User Kasir tidak dapat mengubah Cashbox atau saldo.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(cashboxes, key = { it.id }) { box ->
                    Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(box.name, fontWeight = FontWeight.Bold)
                                Text("${box.type} • ${box.accountNumber.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(formatRupiah(box.balance), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary)
                                if (!isKasir) {
                                    IconButton(onClick = { editing = box; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm && !isKasir) {
        var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
        var type by remember(editing) { mutableStateOf(editing?.type ?: "TUNAI") }
        var accNum by remember(editing) { mutableStateOf(editing?.accountNumber ?: "") }
        var balText by remember(editing) { mutableStateOf((editing?.balance ?: 0L).toString()) }

        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (editing == null) "Tambah Akun Cashbox" else "Edit Cashbox") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Cashbox") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("TUNAI", "BANK", "EWALLET").forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) })
                        }
                    }
                    OutlinedTextField(value = accNum, onValueChange = { accNum = it }, label = { Text("No. Rekening / ID") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = balText, onValueChange = { balText = it.filter { c -> c.isDigit() } }, label = { Text("Saldo Awal (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        viewModel.saveCashbox(
                            CashboxEntity(
                                id = editing?.id ?: 0L,
                                name = name.trim(),
                                type = type,
                                balance = balText.toLongOrNull() ?: 0L,
                                accountNumber = accNum.trim()
                            )
                        )
                        showForm = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showForm = false }) { Text("Batal") } }
        )
    }
}

@Composable
fun ArusUangScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val operatorName = currentOperator?.name ?: "Kasir"

    var selectedPeriod by remember { mutableStateOf(CashFlowPeriod.SEMUA) }
    var selectedDayMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedMonthMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var filterType by remember { mutableStateOf("ALL") }
    var filterBoxId by remember { mutableStateOf<Long?>(null) }

    var showPdfPreview by remember { mutableStateOf(false) }
    var previewPdfFile by remember { mutableStateOf<File?>(null) }
    var isGeneratingPdf by remember { mutableStateOf(false) }
    var pdfError by remember { mutableStateOf<String?>(null) }

    val referenceTimeMs = when (selectedPeriod) {
        CashFlowPeriod.HARI_INI -> selectedDayMillis
        CashFlowPeriod.BULAN_INI -> selectedMonthMillis
        CashFlowPeriod.SEMUA -> System.currentTimeMillis()
    }

    val snapshot = remember(cashFlows, cashboxes, selectedPeriod, filterType, filterBoxId, referenceTimeMs) {
        CashFlowPdfHelper.buildLedgerSnapshot(
            allCashFlows = cashFlows,
            cashboxes = cashboxes,
            period = selectedPeriod,
            filterType = filterType,
            filterBoxId = filterBoxId,
            referenceTimeMs = referenceTimeMs
        )
    }

    // Show newest entries first on screen, while keeping reconciled running balance from chronological snapshot
    val displayRows = remember(snapshot) { snapshot.rows.asReversed() }

    Column(Modifier.fillMaxSize().padding(14.dp)) {
        SectionHeader("Arus Uang", "Buku kas Debet/Kredit, mutasi masuk, keluar, dan transfer antar kas")
        Spacer(Modifier.height(8.dp))

        // Action bar: Preview PDF & Print PDF
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    showPdfPreview = true
                    isGeneratingPdf = true
                    pdfError = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                CashFlowPdfHelper.generateCashFlowPdfFile(
                                    context = context,
                                    settings = settings,
                                    operatorName = operatorName,
                                    snapshot = snapshot
                                )
                            }
                        }
                        isGeneratingPdf = false
                        result.onSuccess { previewPdfFile = it }
                            .onFailure { pdfError = it.message ?: "Gagal membuat file PDF arus kas" }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("arus_preview_pdf_btn")
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Preview PDF")
            }
            FilledTonalButton(
                onClick = {
                    CashFlowPdfHelper.printCashFlowPdf(
                        context = context,
                        settings = settings,
                        operatorName = operatorName,
                        snapshot = snapshot
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("arus_print_pdf_btn")
            ) {
                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Print PDF")
            }
        }
        Spacer(Modifier.height(8.dp))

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
                    modifier = Modifier.testTag("arus_period_${period.name.lowercase()}")
                )
            }
        }

        if (selectedPeriod == CashFlowPeriod.HARI_INI) {
            Spacer(Modifier.height(4.dp))
            DayFilterBar(
                selectedDayMillis = selectedDayMillis,
                onSelectDayMillis = { selectedDayMillis = it },
                testTagPrefix = "arus_day_filter"
            )
            Spacer(Modifier.height(4.dp))
        } else if (selectedPeriod == CashFlowPeriod.BULAN_INI) {
            Spacer(Modifier.height(4.dp))
            MonthFilterBar(
                selectedMonthMillis = selectedMonthMillis,
                onSelectMonthMillis = { selectedMonthMillis = it },
                testTagPrefix = "arus_month_filter"
            )
            Spacer(Modifier.height(4.dp))
        }

        // Type & cashbox filters
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(selected = filterType == "ALL", onClick = { filterType = "ALL" }, label = { Text("Semua") })
            FilterChip(selected = filterType == "IN", onClick = { filterType = "IN" }, label = { Text("Debet (Masuk)") })
            FilterChip(selected = filterType == "OUT", onClick = { filterType = "OUT" }, label = { Text("Kredit (Keluar)") })
            cashboxes.forEach { b ->
                FilterChip(
                    selected = filterBoxId == b.id,
                    onClick = { filterBoxId = if (filterBoxId == b.id) null else b.id },
                    label = { Text(b.name) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        // Accounting summary strip (Debet / Kredit / Saldo)
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Total Debet", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        formatRupiah(snapshot.totalDebit),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JetBrainsMonoFamily,
                        color = SuccessGreen
                    )
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Total Kredit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        formatRupiah(snapshot.totalCredit),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JetBrainsMonoFamily,
                        color = DangerRed
                    )
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text(
                        if (snapshot.isFullReconciled) "Saldo Akhir" else "Selisih (D-K)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val endValue = if (snapshot.isFullReconciled) snapshot.closingBalance else snapshot.netChange
                    Text(
                        formatRupiah(endValue),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JetBrainsMonoFamily,
                        color = if (endValue >= 0L) MaterialTheme.colorScheme.primary else DangerRed
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (displayRows.isEmpty()) {
            EmptyStateView(Icons.Default.SyncAlt, "Belum Ada Arus Kas", "Semua transaksi penjualan, pembelian, dan kas akan tercatat otomatis.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(displayRows, key = { it.entry.id }) { row ->
                    val cf = row.entry
                    val isDebit = row.debit > 0L
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            Arrangement.SpaceBetween,
                            Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isDebit) SuccessGreen.copy(alpha = 0.14f) else DangerRed.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            if (isDebit) "DEBET" else "KREDIT",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDebit) SuccessGreen else DangerRed,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(cf.description, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "${cf.cashboxName} • ${cf.category} • ${formatDateTime(cf.timestamp)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${if (isDebit) "+" else "-"}${formatRupiah(cf.amount)}",
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = if (isDebit) SuccessGreen else DangerRed
                                )
                                Text(
                                    "Saldo: ${formatRupiah(row.runningBalance)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPdfPreview) {
        PdfPreviewDialog(
            title = "Preview Laporan Arus Kas",
            subtitle = "${snapshot.periodDetailLabel.ifBlank { snapshot.period.label }} • ${snapshot.cashboxLabel}",
            pdfFile = previewPdfFile,
            isGenerating = isGeneratingPdf,
            errorMessage = pdfError,
            onDismiss = { showPdfPreview = false },
            onPrint = { file ->
                ReportPdfHelper.launchA4PdfPrintJob(
                    context = context,
                    pdfFile = file,
                    jobName = "Laporan_Arus_Kas_${snapshot.period.name}"
                )
            },
            onShare = { file ->
                val periodLabel = snapshot.periodDetailLabel.ifBlank { snapshot.period.label }
                ReportPdfHelper.sharePdfFile(
                    context = context,
                    pdfFile = file,
                    subject = "Laporan Arus Kas ($periodLabel) - ${settings.storeName}",
                    chooserTitle = "Bagikan Laporan Arus Kas PDF"
                )
            }
        )
    }
}

@Composable
fun PemindahanSaldoScreen(viewModel: PosViewModel) {
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val isKasir = !PosViewModel.canRoleEditCashflow(currentOperator?.role)

    var fromId by remember(cashboxes) { mutableStateOf(cashboxes.firstOrNull()?.id ?: 1L) }
    var toId by remember(cashboxes) { mutableStateOf(cashboxes.getOrNull(1)?.id ?: (cashboxes.firstOrNull()?.id ?: 1L)) }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val transfers = remember(cashFlows) { cashFlows.filter { it.category == "PINDAH_SALDO" } }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (isKasir) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Mode Baca Saja (Kasir)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(
                            "User Kasir tidak memiliki izin untuk memindahkan saldo atau mengedit cashflow.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        } else {
            Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Pemindahan Saldo", "Transfer dana antar akun Cashbox")
                    Text("Dari Cashbox Asal:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cashboxes.forEach { box ->
                            FilterChip(selected = fromId == box.id, onClick = { fromId = box.id }, label = { Text("${box.name} (${formatRupiah(box.balance)})") })
                        }
                    }
                    Text("Ke Cashbox Tujuan:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cashboxes.forEach { box ->
                            FilterChip(selected = toId == box.id, onClick = { toId = box.id }, label = { Text(box.name) })
                        }
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it.filter { c -> c.isDigit() } },
                        label = { Text("Nominal Transfer (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Catatan") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        enabled = fromId != toId && (amountText.toLongOrNull() ?: 0L) > 0L,
                        onClick = {
                            val amt = amountText.toLongOrNull() ?: 0L
                            viewModel.transferBalance(fromId, toId, amt, note.ifBlank { "Pemindahan saldo" })
                            amountText = ""
                            note = ""
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Pindahkan Saldo")
                    }
                }
            }
        }

        SectionHeader("Riwayat Pemindahan Saldo")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(transfers, key = { it.id }) { cf ->
                Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cf.description, fontWeight = FontWeight.SemiBold)
                            Text("${cf.cashboxName} • ${formatDateTime(cf.timestamp)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(formatRupiah(cf.amount), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                    }
                }
            }
        }
    }
}
