package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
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

    val nextQueuePreview = remember(settings) {
        val next = settings.currentQueueNumber + 1
        "${settings.queuePrefix.ifBlank { "A" }}-${next.toString().padStart(3, '0')}"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top POS Controls Bar: Search/Quick Add + Barcode Scanner + Product Picker + Customer & Price Level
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
            }
        }

        // Shopping List Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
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

        // Main Body: Shopping List (Daftar Belanja)
        Box(modifier = Modifier.weight(1f)) {
            if (cart.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    EmptyStateView(
                        icon = Icons.Default.ShoppingCart,
                        title = "Daftar Belanja Masih Kosong",
                        subtitle = "Scan barcode, ketik nama produk di kolom pencarian, atau tekan Pilih Produk untuk menambahkan belanjaan.",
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
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("pos_shopping_list"),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(cart, key = { it.product.id }) { item ->
                        ShoppingCartItemCard(
                            item = item,
                            compact = settings.compactMode,
                            onDecrease = { viewModel.updateCartQty(item.product.id, item.qty - 1) },
                            onIncrease = { viewModel.updateCartQty(item.product.id, item.qty + 1) },
                            onRemove = { viewModel.updateCartQty(item.product.id, 0) },
                            onEditQty = { qtyEditTarget = item }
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
private fun ShoppingCartItemCard(
    item: CartItemUi,
    compact: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onRemove: () -> Unit,
    onEditQty: () -> Unit
) {
    val accent = remember(item.product.colorTag) {
        runCatching { Color(android.graphics.Color.parseColor(item.product.colorTag)) }
            .getOrDefault(Color(0xFF0B6E4F))
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shopping_item_${item.product.id}")
    ) {
        Column(modifier = Modifier.padding(if (compact) 10.dp else 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        item.product.name.take(2).uppercase(),
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.product.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${formatRupiah(item.unitPrice)} / ${item.product.unit} • Stok ${item.product.stock}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = "Hapus ${item.product.name}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onDecrease,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Kurangi jumlah")
                    }
                    Surface(
                        onClick = onEditQty,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                "${item.qty}",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    FilledTonalIconButton(
                        onClick = onIncrease,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Tambah jumlah")
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "Subtotal",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        formatRupiah(item.subtotal),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductPickerDialog(
    products: List<ProductEntity>,
    categories: List<CategoryEntity>,
    cart: List<CartItemUi>,
    resolvePrice: (ProductEntity) -> Long,
    onAddProduct: (ProductEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }

    val filtered = remember(products, query, selectedCategoryId) {
        val q = query.trim().lowercase()
        products.filter { p ->
            val matchCat = selectedCategoryId == null || p.categoryId == selectedCategoryId
            val matchQuery = q.isEmpty() ||
                p.name.lowercase().contains(q) ||
                p.barcode.lowercase().contains(q) ||
                p.sku.lowercase().contains(q)
            matchCat && matchQuery
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Produk") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cari produk / barcode...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null },
                        label = { Text("Semua") }
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id },
                            label = { Text(cat.name) }
                        )
                    }
                }
                if (filtered.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Default.Inventory2,
                        title = "Produk tidak ditemukan",
                        subtitle = "Coba kata kunci lain."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.id }) { product ->
                            val price = resolvePrice(product)
                            val inCartQty = cart.firstOrNull { it.product.id == product.id }?.qty ?: 0
                            Card(
                                onClick = { onAddProduct(product) },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = if (inCartQty > 0) 2.dp else 1.dp,
                                    color = if (inCartQty > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(product.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "Stok: ${product.stock} ${product.unit}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            formatRupiah(price),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (inCartQty > 0) {
                                            Text(
                                                "Di daftar: ${inCartQty}x",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Selesai") }
        }
    )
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
