package com.kasirkupos.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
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
    var showScanner by remember { mutableStateOf(false) }
    var showProductPicker by remember { mutableStateOf(false) }
    var showCartReview by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var qtyEditTarget by remember { mutableStateOf<CartItemUi?>(null) }

    val quickSearchResults = remember(products, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else products.filter {
            it.isActive && (
                it.name.lowercase().contains(q) ||
                    it.barcode.lowercase().contains(q) ||
                    it.sku.lowercase().contains(q)
                )
        }.take(5)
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
    val customerName = activeCustomer?.name ?: "Pelanggan Umum"
    val operatorName = currentOperator?.name ?: "Kasir"

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = 14.dp,
                    end = 14.dp,
                    top = 12.dp,
                    bottom = if (cart.isNotEmpty()) 94.dp else 12.dp
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Search + Barcode Scan + Pilih Produk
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
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pos_search_input")
                )

                FilledTonalIconButton(
                    onClick = { showScanner = true },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("pos_barcode_scan_btn")
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcode")
                }

                FilledTonalIconButton(
                    onClick = { showProductPicker = true },
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("pos_open_product_picker_btn")
                ) {
                    Icon(Icons.Default.AddShoppingCart, contentDescription = "Pilih Produk")
                }
            }

            // Quick search suggestions dropdown when typing
            AnimatedVisibility(visible = searchQuery.isNotBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (quickSearchResults.isEmpty()) {
                        Text(
                            "Produk tidak ditemukan untuk \"$searchQuery\"",
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            quickSearchResults.forEach { product ->
                                val unitPrice = viewModel.resolveUnitPrice(product, selectedPriceLevelId)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            viewModel.addToCart(product)
                                            searchQuery = ""
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            product.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "Stok: ${product.stock} ${product.unit} • ${product.barcode}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        formatRupiah(unitPrice),
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                            }
                        }
                    }
                }
            }

            // Customer & Price Level chips row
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

            // Daftar Belanja Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Daftar Belanja",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${cart.size} jenis produk • $totalCartItems total qty",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (cart.isNotEmpty()) {
                        TextButton(
                            onClick = { viewModel.clearCart() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pos_clear_cart_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Kosongkan", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    FilledTonalButton(
                        onClick = { showProductPicker = true },
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tambah", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Receipt-paper Shopping List matching ReceiptPreviewDialog
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                color = ReceiptPaperBg,
                contentColor = ReceiptPaperInk,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ReceiptPaperBorder)
            ) {
                if (cart.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            EmptyStateView(
                                icon = Icons.Default.ReceiptLong,
                                title = "Daftar Belanja Masih Kosong",
                                subtitle = "Scan barcode, cari produk di atas, atau tekan Tambah Produk.",
                                modifier = Modifier.padding(12.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { showScanner = true },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan Barcode")
                                }
                                Button(
                                    onClick = { showProductPicker = true },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pilih Produk")
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("pos_shopping_list"),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        item(key = "receipt_header") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    settings.storeName.uppercase(),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = ReceiptPaperInk
                                )
                                if (settings.tagline.isNotBlank()) {
                                    Text(
                                        settings.tagline,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = ReceiptPaperMutedInk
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
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                ReceiptPaperRow("Total Item", "$totalCartItems pcs")
                                Spacer(Modifier.height(4.dp))
                                ReceiptPaperRow("SUBTOTAL", formatRupiah(cartSubtotal), bold = true)
                            }
                        }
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
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showCartReview = true }
                            .padding(end = 10.dp)
                            .testTag("pos_cart_review_trigger"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.padding(top = 4.dp, end = 4.dp)) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = "Lihat Rincian Keranjang",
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
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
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
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pos_checkout_bar")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Payments,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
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

    if (showProductPicker) {
        ProductPickerDialog(
            products = products.filter { it.isActive },
            categories = categories,
            cart = cart,
            posLayoutMode = settings.posLayoutMode,
            compactMode = settings.compactMode,
            resolvePrice = { viewModel.resolveUnitPrice(it, selectedPriceLevelId) },
            onAddProduct = { viewModel.addToCart(it) },
            onDecreaseProduct = { product ->
                val cur = cart.firstOrNull { it.product.id == product.id }?.qty ?: 0
                if (cur > 0) viewModel.updateCartQty(product.id, cur - 1)
            },
            onEditCartItemQty = { qtyEditTarget = it },
            onDismiss = { showProductPicker = false }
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
