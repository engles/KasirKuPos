package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.*
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.viewmodel.CartItemUi
import com.example.ui.viewmodel.PosViewModel
import com.example.util.BarcodeScannerDialog
import com.example.util.formatRupiah

@Composable
fun PosSalesScreen(viewModel: PosViewModel) {
    val products by viewModel.products.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val priceLevels by viewModel.priceLevels.collectAsStateWithLifecycle()
    val customers by viewModel.customers.collectAsStateWithLifecycle()
    val discountPackages by viewModel.discountPackages.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()

    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val selectedCustomerId by viewModel.selectedCustomerId.collectAsStateWithLifecycle()
    val selectedPriceLevelId by viewModel.selectedPriceLevelId.collectAsStateWithLifecycle()
    val selectedDiscountPkgId by viewModel.selectedDiscountPkgId.collectAsStateWithLifecycle()
    val manualDiscount by viewModel.manualDiscount.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }
    var showScanner by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var showCustomerPicker by remember { mutableStateOf(false) }

    val filteredProducts = remember(products, searchQuery, selectedCategoryId) {
        products.filter { p ->
            val matchCat = selectedCategoryId == null || p.categoryId == selectedCategoryId
            val q = searchQuery.trim().lowercase()
            val matchQuery = q.isEmpty() ||
                p.name.lowercase().contains(q) ||
                p.barcode.lowercase().contains(q) ||
                p.sku.lowercase().contains(q)
            matchCat && matchQuery && p.isActive
        }
    }

    val totalCartItems = cart.sumOf { it.qty }
    val cartSubtotal = cart.sumOf { it.subtotal }
    val activeCustomer = customers.firstOrNull { it.id == selectedCustomerId }
    val activePriceLevel = priceLevels.firstOrNull { it.id == selectedPriceLevelId }

    val nextQueuePreview = remember(settings) {
        val next = settings.currentQueueNumber + 1
        "${settings.queuePrefix.ifBlank { "A" }}-${next.toString().padStart(3, '0')}"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top POS Controls Bar: Search + Barcode Scanner + Queue Badge
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari produk / scan barcode...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Hapus")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pos_search_input")
                    )

                    FilledTonalIconButton(
                        onClick = { showScanner = true },
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("pos_barcode_scan_btn")
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcode")
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Customer, Price Level & Queue Number Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = {},
                        label = {
                            Text(
                                "Antrian: $nextQueuePreview",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.ConfirmationNumber, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )

                    FilterChip(
                        selected = activeCustomer != null && activeCustomer.id != 1L,
                        onClick = { showCustomerPicker = true },
                        label = { Text(activeCustomer?.name ?: "Pelanggan Umum") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("pos_customer_chip")
                    )

                    priceLevels.forEach { level ->
                        FilterChip(
                            selected = selectedPriceLevelId == level.id,
                            onClick = { viewModel.selectPriceLevel(level.id) },
                            label = { Text(level.name) }
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Category Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null },
                        label = { Text("Semua (${products.size})") }
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id },
                            label = { Text(cat.name) }
                        )
                    }
                }
            }
        }

        // Product List / Grid
        Box(modifier = Modifier.weight(1f)) {
            if (filteredProducts.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Default.Inventory2,
                    title = "Produk tidak ditemukan",
                    subtitle = "Coba kata kunci lain atau tambahkan produk baru di menu Data Produk."
                )
            } else if (settings.posLayoutMode == "LIST") {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredProducts, key = { it.id }) { product ->
                        val unitPrice = viewModel.resolveUnitPrice(product, selectedPriceLevelId)
                        val inCartQty = cart.firstOrNull { it.product.id == product.id }?.qty ?: 0
                        ProductListCard(
                            product = product,
                            unitPrice = unitPrice,
                            inCartQty = inCartQty,
                            onAdd = { viewModel.addToCart(product) }
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = if (settings.compactMode) 142.dp else 164.dp),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredProducts, key = { it.id }) { product ->
                        val unitPrice = viewModel.resolveUnitPrice(product, selectedPriceLevelId)
                        val inCartQty = cart.firstOrNull { it.product.id == product.id }?.qty ?: 0
                        ProductGridCard(
                            product = product,
                            unitPrice = unitPrice,
                            inCartQty = inCartQty,
                            onAdd = { viewModel.addToCart(product) }
                        )
                    }
                }
            }
        }

        // Bottom Checkout Summary Bar
        if (cart.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 8.dp,
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCheckoutDialog = true }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .testTag("pos_checkout_bar"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                            shape = CircleShape
                        ) {
                            Text(
                                "$totalCartItems",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Bayar Sekarang", style = MaterialTheme.typography.labelLarge)
                            Text(
                                activePriceLevel?.name ?: "Umum",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            formatRupiah(cartSubtotal),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Default.ArrowForward, contentDescription = "Lanjut Bayar")
                    }
                }
            }
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            title = "Scan Barcode Penjualan",
            onDismiss = { showScanner = false },
            onBarcodeScanned = { code ->
                showScanner = false
                viewModel.scanBarcodeForSale(code)
            }
        )
    }

    if (showCustomerPicker) {
        AlertDialog(
            onDismissRequest = { showCustomerPicker = false },
            title = { Text("Pilih Pelanggan") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(customers, key = { it.id }) { cust ->
                        ListItem(
                            headlineContent = { Text(cust.name) },
                            supportingContent = {
                                val lvl = priceLevels.firstOrNull { it.id == cust.priceLevelId }?.name ?: "Umum"
                                Text("${cust.phone.ifBlank { "-" }} • Level: $lvl")
                            },
                            trailingContent = {
                                if (cust.id == selectedCustomerId) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                viewModel.selectCustomer(cust)
                                showCustomerPicker = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomerPicker = false }) { Text("Tutup") }
            }
        )
    }

    if (showCheckoutDialog) {
        CheckoutModalDialog(
            cart = cart,
            discountPackages = discountPackages.filter { it.isActive },
            selectedDiscountPkgId = selectedDiscountPkgId,
            manualDiscount = manualDiscount,
            taxPercent = settings.taxPercent,
            cashboxes = cashboxes,
            queuePreview = nextQueuePreview,
            onUpdateQty = { id, qty -> viewModel.updateCartQty(id, qty) },
            onSelectDiscountPkg = { viewModel.selectDiscountPackage(it) },
            onManualDiscountChange = { viewModel.setManualDiscount(it) },
            onClearCart = {
                viewModel.clearCart()
                showCheckoutDialog = false
            },
            onDismiss = { showCheckoutDialog = false },
            onConfirmPayment = { method, cashboxId, paid, notes ->
                showCheckoutDialog = false
                viewModel.checkoutSale(method, cashboxId, paid, notes)
            }
        )
    }
}

@Composable
private fun ProductGridCard(
    product: ProductEntity,
    unitPrice: Long,
    inCartQty: Int,
    onAdd: () -> Unit
) {
    val accent = remember(product.colorTag) {
        runCatching { Color(android.graphics.Color.parseColor(product.colorTag)) }
            .getOrDefault(Color(0xFF0B6E4F))
    }
    Card(
        onClick = onAdd,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (inCartQty > 0) 2.dp else 1.dp,
            color = if (inCartQty > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        ),
        modifier = Modifier.testTag("product_card_${product.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        product.name.take(2).uppercase(),
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                if (inCartQty > 0) {
                    Badge(containerColor = MaterialTheme.colorScheme.primary) {
                        Text("${inCartQty}x", modifier = Modifier.padding(horizontal = 4.dp))
                    }
                } else {
                    Text(
                        "Stok ${product.stock}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (product.stock <= product.minStock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                product.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.heightIn(min = 36.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                formatRupiah(unitPrice),
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                "/${product.unit}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ProductListCard(
    product: ProductEntity,
    unitPrice: Long,
    inCartQty: Int,
    onAdd: () -> Unit
) {
    Card(
        onClick = onAdd,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (inCartQty > 0) 2.dp else 1.dp,
            color = if (inCartQty > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(product.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${product.barcode} • Stok: ${product.stock} ${product.unit}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatRupiah(unitPrice),
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (inCartQty > 0) {
                    Text("Di keranjang: $inCartQty", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

internal fun resolveCashboxIdForPaymentMethod(
    method: String,
    cashboxes: List<CashboxEntity>,
    fallbackId: Long
): Long {
    if (cashboxes.isEmpty()) return fallbackId
    val matched = when (method.uppercase()) {
        "TRANSFER" -> cashboxes.firstOrNull {
            it.type.equals("BANK", ignoreCase = true) ||
                it.name.contains("bank", ignoreCase = true) ||
                it.name.contains("rekening", ignoreCase = true)
        }
        "QRIS" -> cashboxes.firstOrNull {
            it.type.equals("EWALLET", ignoreCase = true) ||
                it.name.contains("qris", ignoreCase = true) ||
                it.name.contains("ewallet", ignoreCase = true) ||
                it.name.contains("e-wallet", ignoreCase = true)
        }
        "TUNAI" -> cashboxes.firstOrNull {
            it.type.equals("TUNAI", ignoreCase = true) ||
                it.name.contains("tunai", ignoreCase = true)
        }
        else -> null
    }
    return matched?.id ?: fallbackId
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CheckoutModalDialog(
    cart: List<CartItemUi>,
    discountPackages: List<DiscountPackageEntity>,
    selectedDiscountPkgId: Long?,
    manualDiscount: Long,
    taxPercent: Double,
    cashboxes: List<CashboxEntity>,
    queuePreview: String,
    onUpdateQty: (Long, Int) -> Unit,
    onSelectDiscountPkg: (Long?) -> Unit,
    onManualDiscountChange: (Long) -> Unit,
    onClearCart: () -> Unit,
    onDismiss: () -> Unit,
    onConfirmPayment: (method: String, cashboxId: Long, paidAmount: Long, notes: String) -> Unit
) {
    val subtotal = cart.sumOf { it.subtotal }
    val totalQty = cart.sumOf { it.qty }
    val pkg = discountPackages.firstOrNull { it.id == selectedDiscountPkgId }
    val pkgDiscount = if (pkg != null && totalQty >= pkg.minQty && subtotal >= pkg.minTotal) {
        if (pkg.discountType == "PERCENT") (subtotal * (pkg.discountValue / 100.0)).toLong()
        else pkg.discountValue.toLong()
    } else 0L
    val totalDiscount = (pkgDiscount + manualDiscount).coerceAtMost(subtotal)
    val afterDisc = (subtotal - totalDiscount).coerceAtLeast(0L)
    val taxAmount = if (taxPercent > 0.0) ((afterDisc * taxPercent) / 100.0).toLong() else 0L
    val grandTotal = afterDisc + taxAmount

    var paymentMethod by remember { mutableStateOf("TUNAI") }
    var selectedCashboxId by remember(cashboxes) {
        mutableStateOf(
            resolveCashboxIdForPaymentMethod("TUNAI", cashboxes, cashboxes.firstOrNull()?.id ?: 1L)
        )
    }
    var paidFieldValue by remember(grandTotal) {
        val text = grandTotal.toString()
        mutableStateOf(TextFieldValue(text = text, selection = TextRange(0, text.length)))
    }
    var manualDiscText by remember { mutableStateOf(if (manualDiscount > 0L) manualDiscount.toString() else "") }
    var notes by remember { mutableStateOf("") }
    var focusPaidTrigger by remember { mutableIntStateOf(0) }

    val paidFocusRequester = remember { FocusRequester() }
    val paidBringIntoViewRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(focusPaidTrigger) {
        if (focusPaidTrigger > 0) {
            paidBringIntoViewRequester.bringIntoView()
            paidFocusRequester.requestFocus()
        }
    }

    val paidVal = paidFieldValue.text.toLongOrNull() ?: 0L
    val changeVal = if (paymentMethod != "TEMPO" && paidVal > grandTotal) paidVal - grandTotal else 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Checkout ($queuePreview)")
                TextButton(onClick = onClearCart) {
                    Text("Kosongkan", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                cart.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.product.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${formatRupiah(item.unitPrice)} x ${item.qty}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onUpdateQty(item.product.id, item.qty - 1) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Kurangi")
                            }
                            Text("${item.qty}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                            IconButton(onClick = { onUpdateQty(item.product.id, item.qty + 1) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.AddCircleOutline, contentDescription = "Tambah")
                            }
                        }
                    }
                }

                HorizontalDivider()

                if (discountPackages.isNotEmpty()) {
                    Text("Paket Diskon", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedDiscountPkgId == null,
                            onClick = { onSelectDiscountPkg(null) },
                            label = { Text("Tanpa Paket") }
                        )
                        discountPackages.forEach { p ->
                            FilterChip(
                                selected = selectedDiscountPkgId == p.id,
                                onClick = { onSelectDiscountPkg(p.id) },
                                label = { Text(p.name) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = manualDiscText,
                    onValueChange = {
                        manualDiscText = it.filter { ch -> ch.isDigit() }
                        onManualDiscountChange(manualDiscText.toLongOrNull() ?: 0L)
                    },
                    label = { Text("Diskon Tambahan (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Metode Pembayaran", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("TUNAI", "QRIS", "TRANSFER", "TEMPO").forEach { m ->
                        FilterChip(
                            selected = paymentMethod == m,
                            onClick = {
                                paymentMethod = m
                                selectedCashboxId = resolveCashboxIdForPaymentMethod(m, cashboxes, selectedCashboxId)
                                val nextPaidText = if (m == "TEMPO") "0" else grandTotal.toString()
                                paidFieldValue = TextFieldValue(
                                    text = nextPaidText,
                                    selection = TextRange(0, nextPaidText.length)
                                )
                                focusPaidTrigger++
                            },
                            label = { Text(m) }
                        )
                    }
                }

                Text("Masuk ke Cashbox", style = MaterialTheme.typography.labelMedium)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cashboxes.forEach { box ->
                        FilterChip(
                            selected = selectedCashboxId == box.id,
                            onClick = { selectedCashboxId = box.id },
                            label = { Text(box.name) }
                        )
                    }
                }

                OutlinedTextField(
                    value = paidFieldValue,
                    onValueChange = { next ->
                        val digits = next.text.filter { ch -> ch.isDigit() }
                        paidFieldValue = next.copy(
                            text = digits,
                            selection = TextRange(
                                next.selection.start.coerceIn(0, digits.length),
                                next.selection.end.coerceIn(0, digits.length)
                            )
                        )
                    },
                    label = { Text(if (paymentMethod == "TEMPO") "DP / Dibayar Awal (Rp)" else "Jumlah Bayar (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(paidBringIntoViewRequester)
                        .focusRequester(paidFocusRequester)
                        .testTag("checkout_paid_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan Nota (Opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("Subtotal")
                            Text(formatRupiah(subtotal), fontFamily = JetBrainsMonoFamily)
                        }
                        if (totalDiscount > 0L) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("Total Diskon")
                                Text("-${formatRupiah(totalDiscount)}", fontFamily = JetBrainsMonoFamily)
                            }
                        }
                        if (taxAmount > 0L) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("Pajak (${taxPercent}%)")
                                Text(formatRupiah(taxAmount), fontFamily = JetBrainsMonoFamily)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("TOTAL BAYAR", fontWeight = FontWeight.Bold)
                            Text(formatRupiah(grandTotal), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                        }
                        if (paymentMethod != "TEMPO") {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("Kembalian")
                                Text(formatRupiah(changeVal), fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmPayment(paymentMethod, selectedCashboxId, paidVal, notes) },
                modifier = Modifier.testTag("confirm_checkout_btn")
            ) {
                Text("Selesaikan Transaksi")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
