package com.kasirkupos.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.data.local.CategoryEntity
import com.kasirkupos.data.local.ProductEntity
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.theme.DangerRed
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.theme.WarningAmber
import com.kasirkupos.ui.viewmodel.CartItemUi
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.BarcodeScannerDialog
import com.kasirkupos.util.formatRupiah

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
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }
    var showScanner by remember { mutableStateOf(false) }
    var showCartReview by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var qtyEditTarget by remember { mutableStateOf<CartItemUi?>(null) }

    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val cartQtyMap = remember(cart) { cart.associate { it.product.id to it.qty } }

    val visibleProducts = remember(products, searchQuery, selectedCategoryId) {
        val q = searchQuery.trim().lowercase()
        products.filter { p ->
            p.isActive &&
                (selectedCategoryId == null || p.categoryId == selectedCategoryId) &&
                (q.isEmpty() ||
                    p.name.lowercase().contains(q) ||
                    p.barcode.lowercase().contains(q) ||
                    p.sku.lowercase().contains(q))
        }
    }

    fun submitQuickSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        val exactMatch = products.firstOrNull {
            it.isActive && (it.barcode.equals(q, ignoreCase = true) || it.sku.equals(q, ignoreCase = true))
        }
        val target = exactMatch ?: visibleProducts.singleOrNull()
        if (target != null) {
            viewModel.addToCart(target)
            searchQuery = ""
        } else if (visibleProducts.isEmpty()) {
            viewModel.emitMessage("Produk '$q' tidak ditemukan")
        }
    }

    val totalCartItems = cart.sumOf { it.qty }
    val cartSubtotal = cart.sumOf { it.subtotal }
    val activeCustomer = customers.firstOrNull { it.id == selectedCustomerId }
    val customerName = activeCustomer?.name ?: "Pelanggan Umum"
    val operatorName = currentOperator?.name ?: "Kasir"
    val isGridMode = !settings.posLayoutMode.equals("LIST", ignoreCase = true)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Search + Barcode Scan + Category & Customer Filters
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = 14.dp,
                        vertical = if (settings.compactMode) 8.dp else 10.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (settings.compactMode) 6.dp else 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Cari produk atau barcode...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Hapus pencarian")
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

                        Surface(
                            onClick = { showScanner = true },
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .size(54.dp)
                                .testTag("pos_barcode_scan_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.QrCodeScanner,
                                    contentDescription = "Scan Barcode",
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }

                    // Category Filter Chips with Colored Dot
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = selectedCategoryId == null,
                            onClick = { selectedCategoryId = null },
                            label = { Text("Semua") },
                            shape = CircleShape
                        )
                        categories.forEach { cat ->
                            val dotColor = parseCategoryColor(cat.colorHex, MaterialTheme.colorScheme.primary)
                            FilterChip(
                                selected = selectedCategoryId == cat.id,
                                onClick = {
                                    selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                },
                                label = { Text(cat.name) },
                                shape = CircleShape
                            )
                        }
                    }

                    // Customer & Price Level Chips Row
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
                            leadingIcon = {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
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

            // Product Catalog List / Grid according to Pengaturan Mode (posLayoutMode)
            val bottomContentPadding = if (cart.isNotEmpty()) 104.dp else 16.dp
            if (visibleProducts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyStateView(
                        icon = Icons.Default.Inventory2,
                        title = "Produk Tidak Ditemukan",
                        subtitle = if (searchQuery.isNotBlank() || selectedCategoryId != null) {
                            "Coba ubah kata kunci pencarian atau pilih kategori Semua."
                        } else {
                            "Tambahkan produk di menu Data Produk untuk mulai berjualan."
                        }
                    )
                }
            } else if (isGridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("pos_products_grid"),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 10.dp,
                        bottom = bottomContentPadding
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleProducts, key = { it.id }) { product ->
                        val cat = categoryMap[product.categoryId]
                        val unitPrice = viewModel.resolveUnitPrice(product, selectedPriceLevelId)
                        val inCartQty = cartQtyMap[product.id] ?: 0
                        PosProductGridCard(
                            product = product,
                            category = cat,
                            unitPrice = unitPrice,
                            inCartQty = inCartQty,
                            compact = settings.compactMode,
                            onAdd = { viewModel.addToCart(product) },
                            onBadgeClick = {
                                val cartItem = cart.firstOrNull { it.product.id == product.id }
                                if (cartItem != null) qtyEditTarget = cartItem
                            }
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("pos_products_list"),
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 10.dp,
                        bottom = bottomContentPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleProducts, key = { it.id }) { product ->
                        val cat = categoryMap[product.categoryId]
                        val unitPrice = viewModel.resolveUnitPrice(product, selectedPriceLevelId)
                        val inCartQty = cartQtyMap[product.id] ?: 0
                        PosProductListRow(
                            product = product,
                            category = cat,
                            unitPrice = unitPrice,
                            inCartQty = inCartQty,
                            compact = settings.compactMode,
                            onAdd = { viewModel.addToCart(product) },
                            onDecrease = { viewModel.updateCartQty(product.id, inCartQty - 1) },
                            onEditQty = {
                                val cartItem = cart.firstOrNull { it.product.id == product.id }
                                if (cartItem != null) qtyEditTarget = cartItem
                            }
                        )
                    }
                }
            }
        }

        // Floating Dark-Green Cart / Bayar Bar (like reference screenshot)
        AnimatedVisibility(
            visible = cart.isNotEmpty(),
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showCartReview = true }
                            .padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.padding(top = 4.dp, end = 4.dp)) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = "Lihat Keranjang",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                            Surface(
                                color = SuccessGreen,
                                contentColor = Color.White,
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 6.dp, y = (-4).dp)
                                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)) {
                                    Text(
                                        text = "$totalCartItems",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.width(12.dp))

                        Column {
                            Text(
                                text = "Total Tagihan",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                            Text(
                                text = formatRupiah(cartSubtotal),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Button(
                        onClick = { showCheckoutDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onPrimary,
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pos_checkout_bar")
                    ) {
                        Text(
                            text = "Bayar ($totalCartItems)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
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

    if (showCartReview && cart.isNotEmpty()) {
        CartReviewDialog(
            cart = cart,
            storeName = settings.storeName,
            tagline = settings.tagline,
            operatorName = operatorName,
            customerName = customerName,
            compact = settings.compactMode,
            onDecrease = { pid, qty -> viewModel.updateCartQty(pid, qty) },
            onIncrease = { pid, qty -> viewModel.updateCartQty(pid, qty) },
            onRemove = { pid -> viewModel.updateCartQty(pid, 0) },
            onEditQty = { item -> qtyEditTarget = item },
            onClearCart = {
                viewModel.clearCart()
                showCartReview = false
            },
            onCheckout = {
                showCartReview = false
                showCheckoutDialog = true
            },
            onDismiss = { showCartReview = false }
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
