package com.kasirkupos.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.data.local.*
import com.kasirkupos.data.repository.PosRepository
import com.kasirkupos.data.repository.PurchaseLineRequest
import com.kasirkupos.data.repository.SaleReturnType
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.theme.DangerRed
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.formatDateTime
import com.kasirkupos.util.formatRupiah

@Composable
fun ReturPenjualanScreen(viewModel: PosViewModel) {
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val allSaleItems by viewModel.saleItems.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val returns by viewModel.returns.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()

    var selectedSaleForReturn by remember { mutableStateOf<SaleEntity?>(null) }
    var activeTab by remember { mutableStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        TabRow(selectedTabIndex = activeTab) {
            Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Pilih Nota Penjualan") })
            Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Riwayat Retur (${returns.count { it.type == "SALE_RETURN" }})") })
        }
        Spacer(Modifier.height(12.dp))

        if (activeTab == 0) {
            if (sales.isEmpty()) {
                EmptyStateView(Icons.Default.ReceiptLong, "Belum Ada Penjualan", "Transaksi penjualan akan muncul di sini.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sales, key = { it.id }) { sale ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(sale.invoiceNo, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                        AssistChip(onClick = {}, label = { Text(sale.queueNumber) })
                                    }
                                    Text("${sale.customerName} • ${formatDateTime(sale.timestamp)}", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "${formatRupiah(sale.total)} • ${sale.status}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { viewModel.showReceiptForSale(sale) }) {
                                        Text("Lihat Nota")
                                    }
                                    if (sale.status != "RETUR_PENUH") {
                                        FilledTonalButton(
                                            onClick = { selectedSaleForReturn = sale },
                                            modifier = Modifier.testTag("retur_sale_btn_${sale.id}")
                                        ) {
                                            Text("Retur")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val saleReturns = returns.filter { it.type == "SALE_RETURN" }
            if (saleReturns.isEmpty()) {
                EmptyStateView(Icons.Default.AssignmentReturn, "Belum Ada Retur Penjualan", "Riwayat pengembalian barang pelanggan akan tampil di sini.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(saleReturns, key = { it.id }) { rec ->
                        val isItemExchange = rec.totalRefund == 0L || rec.reason.startsWith("[Retur Barang]")
                        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(rec.returnNo, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isItemExchange) MaterialTheme.colorScheme.primaryContainer else DangerRed.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                if (isItemExchange) "Retur Barang" else "Refund Uang",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isItemExchange) MaterialTheme.colorScheme.onPrimaryContainer else DangerRed,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        if (isItemExchange) "Stok Dikurangi" else "-${formatRupiah(rec.totalRefund)}",
                                        fontWeight = FontWeight.Bold,
                                        color = if (isItemExchange) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                        fontFamily = JetBrainsMonoFamily
                                    )
                                }
                                Text("Ref: ${rec.refInvoiceNo} • ${rec.partnerName}", style = MaterialTheme.typography.bodySmall)
                                Text("Alasan: ${rec.reason} • ${formatDateTime(rec.timestamp)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedSaleForReturn?.let { sale ->
        val items = remember(allSaleItems, sale.id) {
            allSaleItems.filter { it.saleId == sale.id && (it.qty - it.returnedQty) > 0 }
        }
        val productsById = remember(products) { products.associateBy { it.id } }
        val qtyMap = remember(sale.id) { mutableStateMapOf<Long, Int>() }
        var returnType by remember(sale.id) { mutableStateOf(SaleReturnType.RETUR_BARANG) }
        var reason by remember(sale.id) { mutableStateOf("") }
        var selectedCashboxId by remember(sale.id) { mutableStateOf(cashboxes.firstOrNull()?.id ?: 1L) }
        var validationError by remember(sale.id) { mutableStateOf<String?>(null) }

        val selectedLines = items.mapNotNull { item ->
            val q = qtyMap[item.id] ?: 0
            if (q > 0) item to q else null
        }
        val estimatedRefund = selectedLines.sumOf { (item, q) -> item.unitPrice * q }
        val liveStockError = remember(selectedLines, productsById, returnType) {
            if (returnType == SaleReturnType.RETUR_BARANG && selectedLines.isNotEmpty()) {
                PosRepository.validateSaleReturnStock(selectedLines, productsById)
            } else {
                null
            }
        }

        AlertDialog(
            onDismissRequest = { selectedSaleForReturn = null },
            title = { Text("Retur ${sale.invoiceNo}") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Jenis Retur:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = returnType == SaleReturnType.RETUR_BARANG,
                            onClick = {
                                returnType = SaleReturnType.RETUR_BARANG
                                validationError = null
                            },
                            leadingIcon = {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            label = { Text("Retur Barang") },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("retur_type_barang_chip")
                        )
                        FilterChip(
                            selected = returnType == SaleReturnType.REFUND_UANG,
                            onClick = {
                                returnType = SaleReturnType.REFUND_UANG
                                validationError = null
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            label = { Text("Refund Uang") },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("retur_type_refund_chip")
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (returnType == SaleReturnType.RETUR_BARANG) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = if (returnType == SaleReturnType.RETUR_BARANG) {
                                "Tukar barang dari stok tersedia. Sistem memvalidasi stok dan otomatis mengurangi stok produk tanpa memotong saldo kas serta tidak mengurangi laporan penjualan."
                            } else {
                                "Pengembalian dana tunai/transfer ke pelanggan. Stok barang dikembalikan ke inventori, saldo kas dipotong, dan laporan penjualan berkurang sesuai nilai refund."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    items.forEach { item ->
                        val maxRet = item.qty - item.returnedQty
                        val cur = qtyMap[item.id] ?: 0
                        val prod = productsById[item.productId]
                        val availableStock = prod?.stock ?: 0
                        val itemStockInsufficient = returnType == SaleReturnType.RETUR_BARANG &&
                            (prod == null || cur > availableStock)

                        Card(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (itemStockInsufficient) DangerRed else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            )
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                Arrangement.SpaceBetween,
                                Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(end = 6.dp)) {
                                    Text(item.productName, fontWeight = FontWeight.SemiBold)
                                    Text("Sisa bisa retur: $maxRet @ ${formatRupiah(item.unitPrice)}", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = if (prod == null) "Produk tidak ditemukan" else "Stok tersedia: $availableStock",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            itemStockInsufficient -> DangerRed
                                            returnType == SaleReturnType.RETUR_BARANG && availableStock <= 0 -> DangerRed
                                            returnType == SaleReturnType.RETUR_BARANG -> SuccessGreen
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = {
                                        qtyMap[item.id] = (cur - 1).coerceAtLeast(0)
                                        validationError = null
                                    }) {
                                        Icon(Icons.Default.Remove, contentDescription = "Kurangi")
                                    }
                                    Text("$cur", fontWeight = FontWeight.Bold)
                                    IconButton(onClick = {
                                        qtyMap[item.id] = (cur + 1).coerceAtMost(maxRet)
                                        validationError = null
                                    }) {
                                        Icon(Icons.Default.Add, contentDescription = "Tambah")
                                    }
                                }
                            }
                        }
                    }

                    val activeError = validationError ?: liveStockError
                    if (activeError != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = DangerRed.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth().testTag("retur_validation_error")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                                Text(activeError, style = MaterialTheme.typography.bodySmall, color = DangerRed)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Alasan Retur") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("retur_reason_input")
                    )

                    if (returnType == SaleReturnType.REFUND_UANG) {
                        Text("Sumber Dana Refund:", style = MaterialTheme.typography.labelMedium)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            cashboxes.forEach { box ->
                                FilterChip(
                                    selected = selectedCashboxId == box.id,
                                    onClick = { selectedCashboxId = box.id },
                                    label = { Text(box.name) }
                                )
                            }
                        }
                        Text(
                            "Total Refund Kas: ${formatRupiah(estimatedRefund)}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFamily,
                            color = DangerRed
                        )
                    } else {
                        Text(
                            "Saldo Kas Tidak Dipotong (Tukar Barang)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = SuccessGreen
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedLines.isNotEmpty() && liveStockError == null,
                    onClick = {
                        if (selectedLines.isEmpty()) {
                            validationError = "Pilih minimal 1 item untuk diretur"
                            return@Button
                        }
                        if (returnType == SaleReturnType.RETUR_BARANG) {
                            val err = PosRepository.validateSaleReturnStock(selectedLines, productsById)
                            if (err != null) {
                                validationError = err
                                return@Button
                            }
                        }
                        viewModel.processSaleReturn(
                            sale = sale,
                            returnMap = selectedLines.toMap(),
                            cashboxId = selectedCashboxId,
                            reason = reason,
                            returnType = returnType
                        )
                        selectedSaleForReturn = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("retur_confirm_btn")
                ) {
                    Text(if (returnType == SaleReturnType.RETUR_BARANG) "Proses Retur Barang" else "Proses Refund Uang")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { selectedSaleForReturn = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Batal") }
            }
        )
    }
}

@Composable
fun PembelianScreen(viewModel: PosViewModel) {
    val products by viewModel.products.collectAsStateWithLifecycle()
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()

    var showNewPurchaseDialog by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewPurchaseDialog = true },
                icon = { Icon(Icons.Default.AddShoppingCart, contentDescription = null) },
                text = { Text("Pembelian Baru") },
                modifier = Modifier.testTag("new_purchase_fab")
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            SectionHeader("Riwayat Pembelian Stok", "Penambahan stok dari supplier & pencatatan hutang")
            Spacer(Modifier.height(8.dp))
            if (purchases.isEmpty()) {
                EmptyStateView(Icons.Default.LocalShipping, "Belum Ada Pembelian", "Tekan Pembelian Baru untuk kulakan stok dari supplier.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(purchases, key = { it.id }) { p ->
                        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.invoiceNo, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                    Text("${p.supplierName} • ${formatDateTime(p.timestamp)}", style = MaterialTheme.typography.bodySmall)
                                    Text("Metode: ${p.paymentMethod} • Status: ${p.status}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(formatRupiah(p.total), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewPurchaseDialog) {
        var selectedSupplierId by remember { mutableStateOf(suppliers.firstOrNull()?.id) }
        var selectedProductId by remember { mutableStateOf(products.firstOrNull()?.id) }
        var qtyText by remember { mutableStateOf("10") }
        var buyPriceText by remember(selectedProductId) {
            mutableStateOf((products.firstOrNull { it.id == selectedProductId }?.buyPrice ?: 0L).toString())
        }
        val lines = remember { mutableStateListOf<PurchaseLineRequest>() }
        var paymentMethod by remember { mutableStateOf("TUNAI") }
        var cashboxId by remember { mutableStateOf(cashboxes.firstOrNull()?.id ?: 1L) }
        var paidText by remember { mutableStateOf("0") }
        var notes by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showNewPurchaseDialog = false },
            title = { Text("Input Pembelian Baru") },
            text = {
                Column(modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Supplier:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        suppliers.forEach { sup ->
                            FilterChip(selected = selectedSupplierId == sup.id, onClick = { selectedSupplierId = sup.id }, label = { Text(sup.name) })
                        }
                    }
                    Text("Pilih Produk:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        products.forEach { prod ->
                            FilterChip(
                                selected = selectedProductId == prod.id,
                                onClick = {
                                    selectedProductId = prod.id
                                    buyPriceText = prod.buyPrice.toString()
                                },
                                label = { Text(prod.name) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = qtyText,
                            onValueChange = { qtyText = it.filter { c -> c.isDigit() } },
                            label = { Text("Qty") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = buyPriceText,
                            onValueChange = { buyPriceText = it.filter { c -> c.isDigit() } },
                            label = { Text("Harga Beli") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1.5f)
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val prod = products.firstOrNull { it.id == selectedProductId }
                            val q = qtyText.toIntOrNull() ?: 0
                            val bp = buyPriceText.toLongOrNull() ?: 0L
                            if (prod != null && q > 0) {
                                lines.add(PurchaseLineRequest(prod, q, bp))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("+ Tambah ke Daftar Pembelian") }

                    lines.forEachIndexed { idx, line ->
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("${line.product.name} (${line.qty} x ${formatRupiah(line.buyPrice)})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { lines.removeAt(idx) }) { Icon(Icons.Default.Delete, contentDescription = "Hapus") }
                        }
                    }

                    val total = lines.sumOf { it.buyPrice * it.qty }
                    Text("Total Pembelian: ${formatRupiah(total)}", fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)

                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("TUNAI", "TRANSFER", "TEMPO").forEach { m ->
                            FilterChip(selected = paymentMethod == m, onClick = { paymentMethod = m }, label = { Text(m) })
                        }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cashboxes.forEach { box ->
                            FilterChip(selected = cashboxId == box.id, onClick = { cashboxId = box.id }, label = { Text(box.name) })
                        }
                    }
                    if (paymentMethod == "TEMPO") {
                        OutlinedTextField(
                            value = paidText,
                            onValueChange = { paidText = it.filter { c -> c.isDigit() } },
                            label = { Text("DP Awal (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    enabled = lines.isNotEmpty(),
                    onClick = {
                        val sup = suppliers.firstOrNull { it.id == selectedSupplierId }
                        val total = lines.sumOf { it.buyPrice * it.qty }
                        val paid = if (paymentMethod == "TEMPO") (paidText.toLongOrNull() ?: 0L) else total
                        viewModel.processPurchase(lines.toList(), sup, paymentMethod, cashboxId, paid, notes)
                        showNewPurchaseDialog = false
                    }
                ) { Text("Simpan Pembelian") }
            },
            dismissButton = {
                TextButton(onClick = { showNewPurchaseDialog = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
fun ReturPembelianScreen(viewModel: PosViewModel) {
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val allPurchaseItems by viewModel.purchaseItems.collectAsStateWithLifecycle()
    val returns by viewModel.returns.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()

    var selectedPurchase by remember { mutableStateOf<PurchaseEntity?>(null) }
    var activeTab by remember { mutableStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        TabRow(selectedTabIndex = activeTab) {
            Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Pilih Faktur Pembelian") })
            Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Riwayat Retur (${returns.count { it.type == "PURCHASE_RETURN" }})") })
        }
        Spacer(Modifier.height(12.dp))

        if (activeTab == 0) {
            if (purchases.isEmpty()) {
                EmptyStateView(Icons.Default.LocalShipping, "Belum Ada Pembelian", "Buat transaksi pembelian terlebih dahulu untuk melakukan retur ke supplier.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(purchases, key = { it.id }) { p ->
                        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.invoiceNo, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                    Text("${p.supplierName} • ${formatDateTime(p.timestamp)}", style = MaterialTheme.typography.bodySmall)
                                    Text(formatRupiah(p.total), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMonoFamily)
                                }
                                FilledTonalButton(onClick = { selectedPurchase = p }) { Text("Retur") }
                            }
                        }
                    }
                }
            }
        } else {
            val purReturns = returns.filter { it.type == "PURCHASE_RETURN" }
            if (purReturns.isEmpty()) {
                EmptyStateView(Icons.Default.AssignmentReturn, "Belum Ada Retur Pembelian", "Riwayat retur ke supplier akan muncul di sini.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(purReturns, key = { it.id }) { rec ->
                        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text(rec.returnNo, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                    Text("+${formatRupiah(rec.totalRefund)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMonoFamily)
                                }
                                Text("Ref: ${rec.refInvoiceNo} • ${rec.partnerName}", style = MaterialTheme.typography.bodySmall)
                                Text("Alasan: ${rec.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    selectedPurchase?.let { pur ->
        val items = allPurchaseItems.filter { it.purchaseId == pur.id && (it.qty - it.returnedQty) > 0 }
        val qtyMap = remember(pur.id) { mutableStateMapOf<Long, Int>() }
        var reason by remember { mutableStateOf("") }
        var cashboxId by remember { mutableStateOf(cashboxes.firstOrNull()?.id ?: 1L) }

        AlertDialog(
            onDismissRequest = { selectedPurchase = null },
            title = { Text("Retur Pembelian ${pur.invoiceNo}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { item ->
                        val maxRet = item.qty - item.returnedQty
                        val cur = qtyMap[item.id] ?: 0
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.productName, fontWeight = FontWeight.SemiBold)
                                Text("Maks retur: $maxRet @ ${formatRupiah(item.buyPrice)}", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { qtyMap[item.id] = (cur - 1).coerceAtLeast(0) }) { Icon(Icons.Default.Remove, contentDescription = null) }
                                Text("$cur", fontWeight = FontWeight.Bold)
                                IconButton(onClick = { qtyMap[item.id] = (cur + 1).coerceAtMost(maxRet) }) { Icon(Icons.Default.Add, contentDescription = null) }
                            }
                        }
                    }
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Alasan Retur") }, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cashboxes.forEach { box ->
                            FilterChip(selected = cashboxId == box.id, onClick = { cashboxId = box.id }, label = { Text(box.name) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val map = items.mapNotNull { item ->
                        val q = qtyMap[item.id] ?: 0
                        if (q > 0) item to q else null
                    }.toMap()
                    if (map.isNotEmpty()) {
                        viewModel.processPurchaseReturn(pur, map, cashboxId, reason)
                        selectedPurchase = null
                    }
                }) { Text("Proses Retur") }
            },
            dismissButton = { TextButton(onClick = { selectedPurchase = null }) { Text("Batal") } }
        )
    }
}
