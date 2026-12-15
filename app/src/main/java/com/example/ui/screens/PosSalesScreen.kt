package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()

    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val selectedCustomerId by viewModel.selectedCustomerId.collectAsStateWithLifecycle()
    val selectedPriceLevelId by viewModel.selectedPriceLevelId.collectAsStateWithLifecycle()
    val selectedDiscountPkgId by viewModel.selectedDiscountPkgId.collectAsStateWithLifecycle()
    val manualDiscount by viewModel.manualDiscount.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var showProductPicker by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var qtyEditTarget by remember { mutableStateOf<CartItemUi?>(null) }

    val quickSearchResults = remember(products, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else products.filter { p ->
            p.isActive && (
                p.name.lowercase().contains(q) ||
                    p.barcode.lowercase().contains(q) ||
                    p.sku.lowercase().contains(q)
                )
        }.take(8)
    }

    fun submitQuickSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        val exactMatch = products.firstOrNull {
            it.isActive && (it.barcode.equals(q, ignoreCase = true) || it.sku.equals(q, ignoreCase = true))
        }
        val target = exactMatch ?: quickSearchResults.singleOrNull()
        if (target != null) {
            viewModel.addToCart(target)
            searchQuery = ""
        } else if (quickSearchResults.isEmpty()) {
            viewModel.emitMessage("Produk '$q' tidak ditemukan")
        }
    }

    val totalCartItems = cart.sumOf { it.qty }
    val cartSubtotal = cart.sumOf { it.subtotal }
    val activeCustomer = customers.firstOrNull { it.id == selectedCustomerId }
    val activePriceLevel = priceLevels.firstOrNull { it.id == selectedPriceLevelId }
    val customerName = activeCustomer?.name ?: "Pelanggan Umum"
    val operatorName = currentOperator?.name ?: "Kasir"

    Column(modifier = Modifier.fillMaxSize()) {
        // Top POS Controls Bar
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
                        placeholder = { Text("Scan / ketik nama atau barcode...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Hapus")
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { submitQuickSearch() },
                            onDone = { submitQuickSearch() }
                        ),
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

                    FilledTonalIconButton(
                        onClick = { showProductPicker = true },
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("pos_open_product_picker_btn")
                    ) {
                        Icon(Icons.Default.AddShoppingCart, contentDescription = "Pilih Produk")
                    }
                }

                // Live Quick-Search Results
                AnimatedVisibility(visible = searchQuery.isNotBlank()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    ) {
                        if (quickSearchResults.isEmpty()) {
                            Text(
                                "Produk tidak ditemukan untuk \"$searchQuery\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        } else {
                            Column(modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                                quickSearchResults.forEachIndexed { idx, p ->
                                    val price = viewModel.resolveUnitPrice(p, selectedPriceLevelId)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.addToCart(p)
                                                searchQuery = ""
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${p.barcode} • Stok: ${p.stock} ${p.unit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                formatRupiah(price),
                                                fontFamily = JetBrainsMonoFamily,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                            Icon(Icons.Default.AddCircle, contentDescription = "Tambah", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    if (idx < quickSearchResults.lastIndex) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Customer & Price Level Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = activeCustomer != null && activeCustomer.id != 1L,
                        onClick = { showCustomerPicker = true },
                        label = { Text(customerName) },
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
            }
        }

        // Shopping List Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "Daftar Belanja",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (cart.isEmpty()) "Belum ada item dipilih"
                    else "${cart.size} jenis produk • $totalCartItems total qty",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (cart.isNotEmpty()) {
                    TextButton(
                        onClick = { viewModel.clearCart() },
                        modifier = Modifier.testTag("pos_clear_cart_btn")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kosongkan", color = MaterialTheme.colorScheme.error)
                    }
                }
                FilledTonalButton(
                    onClick = { showProductPicker = true },
                    modifier = Modifier.height(40.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tambah")
                }
            }
        }

        // Main Body: Receipt-Preview-Styled Daftar Belanja Sheet
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp, vertical = 4.dp)
        ) {
            if (cart.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = ReceiptPaperBg,
                    contentColor = ReceiptPaperInk,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ReceiptPaperBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        EmptyStateView(
                            icon = Icons.Default.ReceiptLong,
                            title = "Daftar Belanja Masih Kosong",
                            subtitle = "Scan barcode, ketik nama produk, atau tekan Pilih Produk untuk mengisi nota transaksi.",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showScanner = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("empty_scan_btn")
                            ) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Scan Barcode")
                            }
                            Button(
                                onClick = { showProductPicker = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("empty_pick_product_btn")
                            ) {
                                Icon(Icons.Default.AddShoppingCart, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Pilih Produk")
                            }
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = ReceiptPaperBg,
                    contentColor = ReceiptPaperInk,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ReceiptPaperBorder)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("pos_shopping_list"),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        item(key = "receipt_header") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    settings.storeName.uppercase(),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    color = ReceiptPaperInk
                                )
                                if (settings.tagline.isNotBlank()) {
                                    Text(
                                        settings.tagline,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                        textAlign = TextAlign.Center,
                                        color = ReceiptPaperInk
                                    )
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ReceiptPaperDivider)
                                ReceiptPaperRow("Kasir", operatorName)
                                ReceiptPaperRow("Pelanggan", customerName)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ReceiptPaperDivider)
                            }
                        }

                        items(cart, key = { it.product.id }) { item ->
                            ReceiptStyleCartLine(
                                item = item,
                                compact = settings.compactMode,
                                onDecrease = { viewModel.updateCartQty(item.product.id, item.qty - 1) },
                                onIncrease = { viewModel.updateCartQty(item.product.id, item.qty + 1) },
                                onRemove = { viewModel.updateCartQty(item.product.id, 0) },
                                onEditQty = { qtyEditTarget = item }
                            )
                        }

                        item(key = "receipt_footer_summary") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ReceiptPaperDivider)
                                ReceiptPaperRow("Total Item", "$totalCartItems pcs")
                                Spacer(Modifier.height(4.dp))
                                ReceiptPaperRow("SUBTOTAL", formatRupiah(cartSubtotal), bold = true)
                            }
                        }
                    }
                }
            }
        }

        // Bottom Checkout Summary Bar
        if (cart.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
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
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Lanjut Bayar")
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

    if (showProductPicker) {
        ProductPickerDialog(
            products = products.filter { it.isActive },
            categories = categories,
            cart = cart,
            resolvePrice = { p -> viewModel.resolveUnitPrice(p, selectedPriceLevelId) },
            onAddProduct = { p -> viewModel.addToCart(p) },
            onDismiss = { showProductPicker = false }
        )
    }

    qtyEditTarget?.let { target ->
        var qtyText by remember(target.product.id) { mutableStateOf(target.qty.toString()) }
        AlertDialog(
            onDismissRequest = { qtyEditTarget = null },
            title = { Text("Ubah Jumlah") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.product.name} (Stok tersedia: ${target.product.stock} ${target.product.unit})")
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Jumlah (${target.product.unit})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val parsed = qtyText.toIntOrNull() ?: target.qty
                    viewModel.updateCartQty(target.product.id, parsed)
                    qtyEditTarget = null
                }) { Text("Terapkan") }
            },
            dismissButton = {
                TextButton(onClick = { qtyEditTarget = null }) { Text("Batal") }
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
            settings = settings,
            customerName = customerName,
            operatorName = operatorName,
            discountPackages = discountPackages.filter { it.isActive },
            selectedDiscountPkgId = selectedDiscountPkgId,
            manualDiscount = manualDiscount,
            taxPercent = settings.taxPercent,
            cashboxes = cashboxes,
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
private fun ReceiptStyleCartLine(
    item: CartItemUi,
    compact: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onRemove: () -> Unit,
    onEditQty: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 2.dp else 4.dp)
            .testTag("shopping_item_${item.product.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                item.product.name,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                fontWeight = FontWeight.SemiBold,
                color = ReceiptPaperInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Hapus ${item.product.name}",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onDecrease,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.RemoveCircleOutline,
                        contentDescription = "Kurangi jumlah",
                        tint = ReceiptPaperInk,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Surface(
                    onClick = onEditQty,
                    shape = RoundedCornerShape(6.dp),
                    color = ReceiptPaperDivider.copy(alpha = 0.35f),
                    modifier = Modifier.defaultMinSize(minWidth = 36.dp, minHeight = 32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text(
                            "${item.qty}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            fontWeight = FontWeight.Bold,
                            color = ReceiptPaperInk
                        )
                    }
                }
                IconButton(
                    onClick = onIncrease,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.AddCircleOutline,
                        contentDescription = "Tambah jumlah",
                        tint = ReceiptPaperInk,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    "x ${formatRupiah(item.unitPrice)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = ReceiptPaperMutedInk
                )
            }

            Text(
                formatRupiah(item.subtotal),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                fontWeight = FontWeight.Bold,
                color = ReceiptPaperInk,
                textAlign = TextAlign.End
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = 4.dp),
            color = ReceiptPaperDivider.copy(alpha = 0.55f)
        )
    }
}
