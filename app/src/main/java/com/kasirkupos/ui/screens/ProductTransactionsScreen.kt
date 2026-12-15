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
import com.kasirkupos.data.repository.PurchaseLineRequest
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.formatDateTime
import com.kasirkupos.util.formatRupiah

@Composable
fun ReturPenjualanScreen(viewModel: PosViewModel) {
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val allSaleItems by viewModel.saleItems.collectAsStateWithLifecycle()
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
                        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text(rec.returnNo, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                    Text("-${formatRupiah(rec.totalRefund)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error, fontFamily = JetBrainsMonoFamily)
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
        val items = allSaleItems.filter { it.saleId == sale.id && (it.qty - it.returnedQty) > 0 }
        val qtyMap = remember(sale.id) { mutableStateMapOf<Long, Int>() }
        var reason by remember { mutableStateOf("") }
        var selectedCashboxId by remember { mutableStateOf(cashboxes.firstOrNull()?.id ?: 1L) }

        AlertDialog(
            onDismissRequest = { selectedSaleForReturn = null },
            title = { Text("Retur ${sale.invoiceNo}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { item ->
                        val maxRet = item.qty - item.returnedQty
                        val cur = qtyMap[item.id] ?: 0
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.productName, fontWeight = FontWeight.SemiBold)
                                Text("Sisa bisa retur: $maxRet @ ${formatRupiah(item.unitPrice)}", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { qtyMap[item.id] = (cur - 1).coerceAtLeast(0) }) {
                                    Icon(Icons.Default.Remove, contentDescription = "Kurangi")
                                }
                                Text("$cur", fontWeight = FontWeight.Bold)
                                IconButton(onClick = { qtyMap[item.id] = (cur + 1).coerceAtMost(maxRet) }) {
                                    Icon(Icons.Default.Add, contentDescription = "Tambah")
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Alasan Retur") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Sumber Dana Refund:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cashboxes.forEach { box ->
                            FilterChip(selected = selectedCashboxId == box.id, onClick = { selectedCashboxId = box.id }, label = { Text(box.name) })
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
                        viewModel.processSaleReturn(sale, map, selectedCashboxId, reason)
                        selectedSaleForReturn = null
                    }
                }) { Text("Proses Retur") }
            },
            dismissButton = {
                TextButton(onClick = { selectedSaleForReturn = null }) { Text("Batal") }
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
