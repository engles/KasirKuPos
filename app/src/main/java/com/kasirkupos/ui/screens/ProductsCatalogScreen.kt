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
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.BarcodeScannerDialog
import com.kasirkupos.util.formatDateTime
import com.kasirkupos.util.formatRupiah
import kotlinx.coroutines.launch

@Composable
fun KategoriProdukScreen(viewModel: PosViewModel) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editingCat by remember { mutableStateOf<CategoryEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { editingCat = null; showDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Tambah Kategori")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            SectionHeader("Kategori Produk", "Kelompokkan barang dagangan Anda")
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                items(categories, key = { it.id }) { cat ->
                    val count = products.count { it.categoryId == cat.id }
                    Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column {
                                Text(cat.name, fontWeight = FontWeight.SemiBold)
                                Text("$count produk", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row {
                                IconButton(onClick = { editingCat = cat; showDialog = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                                IconButton(onClick = { scope.launch { viewModel.repo.deleteCategory(cat) } }) { Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        var name by remember(editingCat) { mutableStateOf(editingCat?.name ?: "") }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editingCat == null) "Tambah Kategori" else "Edit Kategori") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Kategori") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch {
                            viewModel.repo.saveCategory((editingCat ?: CategoryEntity(name = "")).copy(name = name.trim()))
                        }
                        showDialog = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Batal") } }
        )
    }
}

@Composable
fun DataProdukScreen(viewModel: PosViewModel) {
    val products by viewModel.products.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
    val isKasir = !PosViewModel.canRoleEditProducts(currentOperator?.role)

    var query by remember { mutableStateOf("") }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }

    val filtered = remember(products, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) products
        else products.filter { it.name.lowercase().contains(q) || it.barcode.lowercase().contains(q) || it.sku.lowercase().contains(q) }
    }

    Column(Modifier.fillMaxSize().padding(14.dp)) {
        SectionHeader(
            title = "Data Produk (${filtered.size})",
            subtitle = if (isKasir) "Daftar barang, harga, dan stok (Mode Baca)" else "Kelola daftar barang, harga, dan stok",
            action = if (!isKasir) {
                {
                    Button(
                        onClick = { editingProduct = null; showForm = true },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("add_product_fab")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tambah Produk")
                    }
                }
            } else null
        )
        if (isKasir) {
            Spacer(Modifier.height(8.dp))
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
                        "Mode baca saja: User Kasir tidak dapat menambah, mengubah, atau menghapus data produk.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Cari nama, SKU, atau barcode...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            EmptyStateView(
                Icons.Default.Inventory2,
                "Belum Ada Produk",
                if (isKasir) "Belum ada data produk yang tersedia." else "Tambahkan produk pertama Anda menggunakan tombol Tambah Produk."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filtered, key = { it.id }) { prod ->
                    val catName = categories.firstOrNull { it.id == prod.categoryId }?.name ?: "-"
                    Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(prod.name, fontWeight = FontWeight.Bold)
                                Text("$catName • Barcode: ${prod.barcode.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    if (isKasir) {
                                        "Jual: ${formatRupiah(prod.sellPrice)} | Stok: ${prod.stock} ${prod.unit}"
                                    } else {
                                        "Beli: ${formatRupiah(prod.buyPrice)} | Jual: ${formatRupiah(prod.sellPrice)} | Stok: ${prod.stock} ${prod.unit}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFamily
                                )
                            }
                            if (!isKasir) {
                                Row {
                                    IconButton(onClick = { editingProduct = prod; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                                    IconButton(onClick = { viewModel.deleteProduct(prod) }) { Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm && !isKasir) {
        var name by remember(editingProduct) { mutableStateOf(editingProduct?.name ?: "") }
        var barcode by remember(editingProduct) { mutableStateOf(editingProduct?.barcode ?: "") }
        var sku by remember(editingProduct) { mutableStateOf(editingProduct?.sku ?: "") }
        var categoryId by remember(editingProduct) { mutableStateOf(editingProduct?.categoryId ?: (categories.firstOrNull()?.id ?: 1L)) }
        var buyPrice by remember(editingProduct) { mutableStateOf((editingProduct?.buyPrice ?: 0L).toString()) }
        var sellPrice by remember(editingProduct) { mutableStateOf((editingProduct?.sellPrice ?: 0L).toString()) }
        var stock by remember(editingProduct) { mutableStateOf((editingProduct?.stock ?: 0).toString()) }
        var minStock by remember(editingProduct) { mutableStateOf((editingProduct?.minStock ?: 5).toString()) }
        var unit by remember(editingProduct) { mutableStateOf(editingProduct?.unit ?: "Pcs") }
        var showScanner by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (editingProduct == null) "Tambah Produk" else "Edit Produk") },
            text = {
                Column(modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Produk") }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = barcode, onValueChange = { barcode = it }, label = { Text("Barcode") }, modifier = Modifier.weight(1f))
                        FilledTonalIconButton(onClick = { showScanner = true }, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcode")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = sku, onValueChange = { sku = it }, label = { Text("SKU") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Satuan") }, modifier = Modifier.weight(1f))
                    }
                    Text("Kategori:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        categories.forEach { cat ->
                            FilterChip(selected = categoryId == cat.id, onClick = { categoryId = cat.id }, label = { Text(cat.name) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = buyPrice, onValueChange = { buyPrice = it.filter { c -> c.isDigit() } }, label = { Text("Harga Modal") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = sellPrice, onValueChange = { sellPrice = it.filter { c -> c.isDigit() } }, label = { Text("Harga Jual") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = stock, onValueChange = { stock = it.filter { c -> c.isDigit() } }, label = { Text("Stok Awal") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = minStock, onValueChange = { minStock = it.filter { c -> c.isDigit() } }, label = { Text("Min. Stok") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        val item = ProductEntity(
                            id = editingProduct?.id ?: 0L,
                            barcode = barcode.trim(),
                            sku = sku.trim(),
                            name = name.trim(),
                            categoryId = categoryId,
                            buyPrice = buyPrice.toLongOrNull() ?: 0L,
                            sellPrice = sellPrice.toLongOrNull() ?: 0L,
                            stock = stock.toIntOrNull() ?: 0,
                            minStock = minStock.toIntOrNull() ?: 5,
                            unit = unit.ifBlank { "Pcs" }
                        )
                        viewModel.saveProduct(item)
                        showForm = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showForm = false }) { Text("Batal") } }
        )

        if (showScanner) {
            BarcodeScannerDialog(
                title = "Scan Barcode Produk",
                onDismiss = { showScanner = false },
                onBarcodeScanned = { code ->
                    barcode = code
                    showScanner = false
                }
            )
        }
    }
}

@Composable
fun DataStokScreen(viewModel: PosViewModel) {
    val products by viewModel.products.collectAsStateWithLifecycle()
    val movements by viewModel.stockMovements.collectAsStateWithLifecycle()
    var activeTab by remember { mutableStateOf(0) }
    var adjustProduct by remember { mutableStateOf<ProductEntity?>(null) }

    Column(Modifier.fillMaxSize().padding(14.dp)) {
        TabRow(selectedTabIndex = activeTab) {
            Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Posisi Stok (${products.size})") })
            Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Mutasi Stok (${movements.size})") })
        }
        Spacer(Modifier.height(10.dp))

        if (activeTab == 0) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(products, key = { it.id }) { prod ->
                    val isLow = prod.stock <= prod.minStock
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(prod.name, fontWeight = FontWeight.Bold)
                                Text(
                                    "Stok: ${prod.stock} ${prod.unit} (Min: ${prod.minStock})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(onClick = { adjustProduct = prod }) { Text("Sesuaikan") }
                        }
                    }
                }
            }
        } else {
            if (movements.isEmpty()) {
                EmptyStateView(Icons.Default.SwapVert, "Belum Ada Mutasi Stok", "Riwayat stok masuk, keluar, dan opname akan tercatat otomatis.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(movements, key = { it.id }) { mv ->
                        Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(mv.productName, fontWeight = FontWeight.SemiBold)
                                    Text("${mv.type} • ${mv.note}", style = MaterialTheme.typography.bodySmall)
                                    Text(formatDateTime(mv.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    val sign = if (mv.qtyChange >= 0) "+" else ""
                                    Text(
                                        "$sign${mv.qtyChange}",
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = if (mv.qtyChange >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                    Text("Akhir: ${mv.stockAfter}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    adjustProduct?.let { prod ->
        var type by remember { mutableStateOf("IN") }
        var qtyText by remember { mutableStateOf("1") }
        var note by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { adjustProduct = null },
            title = { Text("Sesuaikan Stok: ${prod.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Stok saat ini: ${prod.stock} ${prod.unit}")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("IN" to "Masuk", "OUT" to "Keluar", "ADJUST" to "Set Opname").forEach { (k, label) ->
                            FilterChip(selected = type == k, onClick = { type = k }, label = { Text(label) })
                        }
                    }
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter { c -> c.isDigit() } },
                        label = { Text(if (type == "ADJUST") "Jumlah Stok Fisik Baru" else "Jumlah") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Catatan") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    val q = qtyText.toIntOrNull() ?: 0
                    viewModel.adjustStock(prod, type, q, note)
                    adjustProduct = null
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { adjustProduct = null }) { Text("Batal") } }
        )
    }
}

@Composable
fun PaketDiskonScreen(viewModel: PosViewModel) {
    val packages by viewModel.discountPackages.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editingPkg by remember { mutableStateOf<DiscountPackageEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { editingPkg = null; showDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Tambah Paket Diskon")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            SectionHeader("Paket Diskon", "Atur promo persentase atau potongan harga di kasir")
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                items(packages, key = { it.id }) { pkg ->
                    Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(pkg.name, fontWeight = FontWeight.Bold)
                                Text(pkg.description.ifBlank { "-" }, style = MaterialTheme.typography.bodySmall)
                                val valStr = if (pkg.discountType == "PERCENT") "${pkg.discountValue}%" else formatRupiah(pkg.discountValue.toLong())
                                Text("Potongan: $valStr • Min ${pkg.minQty} item / ${formatRupiah(pkg.minTotal)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = pkg.isActive,
                                    onCheckedChange = { checked ->
                                        scope.launch { viewModel.repo.saveDiscountPackage(pkg.copy(isActive = checked)) }
                                    }
                                )
                                IconButton(onClick = { scope.launch { viewModel.repo.deleteDiscountPackage(pkg) } }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("PERCENT") }
        var valueText by remember { mutableStateOf("10") }
        var minQtyText by remember { mutableStateOf("1") }
        var minTotalText by remember { mutableStateOf("0") }

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Tambah Paket Diskon") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Promo") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Keterangan") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == "PERCENT", onClick = { type = "PERCENT" }, label = { Text("Persen (%)") })
                        FilterChip(selected = type == "FIXED", onClick = { type = "FIXED" }, label = { Text("Nominal (Rp)") })
                    }
                    OutlinedTextField(value = valueText, onValueChange = { valueText = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Nilai Diskon") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = minQtyText, onValueChange = { minQtyText = it.filter { c -> c.isDigit() } }, label = { Text("Min Qty") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(value = minTotalText, onValueChange = { minTotalText = it.filter { c -> c.isDigit() } }, label = { Text("Min Belanja") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch {
                            viewModel.repo.saveDiscountPackage(
                                DiscountPackageEntity(
                                    name = name.trim(),
                                    description = desc.trim(),
                                    discountType = type,
                                    discountValue = valueText.toDoubleOrNull() ?: 0.0,
                                    minQty = minQtyText.toIntOrNull() ?: 1,
                                    minTotal = minTotalText.toLongOrNull() ?: 0L,
                                    isActive = true
                                )
                            )
                        }
                        showDialog = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Batal") } }
        )
    }
}

@Composable
fun LevelHargaScreen(viewModel: PosViewModel) {
    val priceLevels by viewModel.priceLevels.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val productPrices by viewModel.productPrices.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var showAddLevel by remember { mutableStateOf(false) }
    var selectedLevelForCustom by remember { mutableStateOf<PriceLevelEntity?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddLevel = true }) {
                Icon(Icons.Default.Add, contentDescription = "Tambah Level Harga")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            SectionHeader("Level Harga", "Atur tingkatan harga (Ecer, Reseller, Grosir) & harga khusus produk")
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                items(priceLevels, key = { it.id }) { lvl ->
                    Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(lvl.name, fontWeight = FontWeight.Bold)
                                Text("Diskon Default: ${lvl.discountPercent}% • ${lvl.description}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row {
                                TextButton(onClick = { selectedLevelForCustom = lvl }) { Text("Atur Harga") }
                                if (lvl.id > 1L) {
                                    IconButton(onClick = { scope.launch { viewModel.repo.deletePriceLevel(lvl) } }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddLevel) {
        var name by remember { mutableStateOf("") }
        var pct by remember { mutableStateOf("0") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddLevel = false },
            title = { Text("Tambah Level Harga") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Level (mis: VIP)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pct, onValueChange = { pct = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Diskon Otomatis (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Deskripsi") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch {
                            viewModel.repo.savePriceLevel(PriceLevelEntity(name = name.trim(), discountPercent = pct.toDoubleOrNull() ?: 0.0, description = desc.trim()))
                        }
                        showAddLevel = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAddLevel = false }) { Text("Batal") } }
        )
    }

    selectedLevelForCustom?.let { lvl ->
        AlertDialog(
            onDismissRequest = { selectedLevelForCustom = null },
            title = { Text("Harga Khusus: ${lvl.name}") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(products, key = { it.id }) { prod ->
                        val existing = productPrices.firstOrNull { it.productId == prod.id && it.priceLevelId == lvl.id }
                        var customText by remember(prod.id, lvl.id, existing) { mutableStateOf(existing?.customPrice?.toString() ?: "") }
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(prod.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Normal: ${formatRupiah(prod.sellPrice)}", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedTextField(
                                value = customText,
                                onValueChange = {
                                    customText = it.filter { c -> c.isDigit() }
                                    val v = customText.toLongOrNull() ?: 0L
                                    scope.launch { viewModel.repo.saveCustomProductPrice(prod.id, lvl.id, v) }
                                },
                                placeholder = { Text("Auto") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.width(120.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedLevelForCustom = null }) { Text("Selesai") } }
        )
    }
}
