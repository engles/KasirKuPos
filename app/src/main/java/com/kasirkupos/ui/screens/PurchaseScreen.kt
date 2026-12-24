package com.kasirkupos.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.data.local.CashboxEntity
import com.kasirkupos.data.local.PurchaseEntity
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.theme.DangerRed
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.theme.WarningAmber
import com.kasirkupos.ui.viewmodel.CartItemUi
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.BarcodeScannerDialog
import com.kasirkupos.util.formatDateTime
import com.kasirkupos.util.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PembelianScreen(viewModel: PosViewModel) {
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val purchaseItems by viewModel.purchaseItems.collectAsStateWithLifecycle()

    var activeTab by remember { mutableIntStateOf(0) }
    var openedFromHistory by remember { mutableStateOf(false) }
    var detailPurchase by remember { mutableStateOf<PurchaseEntity?>(null) }

    BackHandler(enabled = activeTab == 0 && openedFromHistory) {
        activeTab = 1
        openedFromHistory = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = activeTab) {
            Tab(
                selected = activeTab == 0,
                onClick = {
                    activeTab = 0
                    openedFromHistory = false
                },
                text = { Text("Pembelian Baru") },
                modifier = Modifier.testTag("purchase_tab_new")
            )
            Tab(
                selected = activeTab == 1,
                onClick = {
                    activeTab = 1
                    openedFromHistory = false
                },
                text = { Text("Riwayat (${purchases.size})") },
                modifier = Modifier.testTag("purchase_tab_history")
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (activeTab == 0) {
                PurchasePosForm(viewModel = viewModel)
            } else {
                PurchaseHistoryTab(
                    purchases = purchases,
                    onSelectPurchase = { detailPurchase = it },
                    onStartNewPurchase = {
                        openedFromHistory = true
                        activeTab = 0
                    }
                )
            }
        }
    }

    detailPurchase?.let { purchase ->
        val itemsForPurchase = remember(purchaseItems, purchase.id) {
            purchaseItems.filter { it.purchaseId == purchase.id }
        }
        AlertDialog(
            onDismissRequest = { detailPurchase = null },
            title = { Text("Detail ${purchase.invoiceNo}") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Supplier: ${purchase.supplierName}", fontWeight = FontWeight.SemiBold)
                    Text("Tanggal: ${formatDateTime(purchase.timestamp)}", style = MaterialTheme.typography.bodySmall)
                    Text("Metode: ${purchase.paymentMethod} • Status: ${purchase.status}", style = MaterialTheme.typography.bodySmall)
                    if (purchase.notes.isNotBlank()) {
                        Text("Catatan: ${purchase.notes}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                    if (itemsForPurchase.isEmpty()) {
                        Text("Tidak ada rincian item.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        itemsForPurchase.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(item.productName, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "${item.qty} x ${formatRupiah(item.buyPrice)}" +
                                            if (item.returnedQty > 0) " (Retur ${item.returnedQty})" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    formatRupiah(item.subtotal),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("Total Pembelian", fontWeight = FontWeight.Bold)
                        Text(formatRupiah(purchase.total), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                    }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("Dibayar")
                        Text(formatRupiah(purchase.paidAmount), fontFamily = JetBrainsMonoFamily)
                    }
                    val remaining = (purchase.total - purchase.paidAmount).coerceAtLeast(0L)
                    if (remaining > 0L) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text("Sisa Hutang", color = DangerRed)
                            Text(formatRupiah(remaining), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily, color = DangerRed)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { detailPurchase = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Tutup") }
            }
        )
    }
}

@Composable
private fun PurchasePosForm(viewModel: PosViewModel) {
    val products by viewModel.products.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()

    val purchaseCart by viewModel.purchaseCart.collectAsStateWithLifecycle()
    val selectedSupplierId by viewModel.selectedSupplierId.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }
    var showProductPicker by remember { mutableStateOf(false) }
    var showCartReview by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var showSupplierPicker by remember { mutableStateOf(false) }
    var itemEditTarget by remember { mutableStateOf<CartItemUi?>(null) }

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
            viewModel.addToPurchaseCart(target)
            searchQuery = ""
        } else if (quickSearchResults.isEmpty()) {
            viewModel.emitMessage("Produk '$q' tidak ditemukan")
        }
    }

    val totalCartItems = purchaseCart.sumOf { it.qty }
    val cartSubtotal = purchaseCart.sumOf { it.subtotal }
    val activeSupplier = suppliers.firstOrNull { it.id == selectedSupplierId }
    val supplierName = activeSupplier?.name ?: "Supplier Umum"
    val operatorName = currentOperator?.name ?: "Admin"

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = 14.dp,
                    end = 14.dp,
                    top = 12.dp,
                    bottom = if (purchaseCart.isNotEmpty()) 94.dp else 12.dp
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
                        .testTag("purchase_search_input")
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
                        .testTag("purchase_barcode_scan_btn")
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcode Pembelian")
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
                        .testTag("purchase_open_product_picker_btn")
                ) {
                    Icon(Icons.Default.AddShoppingCart, contentDescription = "Pilih Produk Pembelian")
                }
            }

            // Quick search suggestions dropdown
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
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            viewModel.addToPurchaseCart(product)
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
                                        formatRupiah(product.buyPrice),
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

            // Supplier chip row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = activeSupplier != null,
                    onClick = { showSupplierPicker = true },
                    label = { Text(supplierName) },
                    leadingIcon = { Icon(Icons.Default.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("purchase_supplier_chip")
                )
                AssistChip(
                    onClick = { showProductPicker = true },
                    label = { Text("Tap qty untuk ubah harga beli") },
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }

            // Daftar Pembelian Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Daftar Pembelian",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${purchaseCart.size} jenis produk • $totalCartItems total qty",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (purchaseCart.isNotEmpty()) {
                        TextButton(
                            onClick = { viewModel.clearPurchaseCart() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("purchase_clear_cart_btn")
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

            // Receipt-paper Shopping List matching PosSalesScreen
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                color = ReceiptPaperBg,
                contentColor = ReceiptPaperInk,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ReceiptPaperBorder)
            ) {
                if (purchaseCart.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            EmptyStateView(
                                icon = Icons.Default.LocalShipping,
                                title = "Daftar Pembelian Masih Kosong",
                                subtitle = "Scan barcode, cari produk di atas, atau tekan Pilih Produk.",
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
                            .testTag("purchase_shopping_list"),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        item(key = "purchase_receipt_header") {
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
                                Text(
                                    "PEMBELIAN STOK SUPPLIER",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = ReceiptPaperMutedInk
                                )
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ReceiptPaperDivider)
                                ReceiptPaperRow("Operator", operatorName)
                                ReceiptPaperRow("Supplier", supplierName)
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ReceiptPaperDivider)
                            }
                        }

                        items(purchaseCart, key = { it.product.id }) { item ->
                            ReceiptStyleCartLine(
                                item = item,
                                compact = settings.compactMode,
                                onDecrease = { viewModel.updatePurchaseCartQty(item.product.id, item.qty - 1) },
                                onIncrease = { viewModel.updatePurchaseCartQty(item.product.id, item.qty + 1) },
                                onRemove = { viewModel.updatePurchaseCartQty(item.product.id, 0) },
                                onEditQty = { itemEditTarget = item }
                            )
                        }

                        item(key = "purchase_receipt_footer_summary") {
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                ReceiptPaperRow("Total Item", "$totalCartItems pcs")
                                Spacer(Modifier.height(4.dp))
                                ReceiptPaperRow("SUBTOTAL PEMBELIAN", formatRupiah(cartSubtotal), bold = true)
                            }
                        }
                    }
                }
            }
        }

        // Floating Cart / Bayar Bar matching PosSalesScreen
        AnimatedVisibility(
            visible = purchaseCart.isNotEmpty(),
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
                            .testTag("purchase_cart_review_trigger"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.padding(top = 4.dp, end = 4.dp)) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = "Lihat Rincian Pembelian",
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
                                text = "Total Pembelian",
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
                            .testTag("purchase_checkout_bar")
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
            title = "Scan Barcode Pembelian",
            onDismiss = { showScanner = false },
            onBarcodeScanned = { code ->
                showScanner = false
                viewModel.scanBarcodeForPurchase(code)
            }
        )
    }

    if (showProductPicker) {
        ProductPickerDialog(
            products = products.filter { it.isActive },
            categories = categories,
            cart = purchaseCart,
            posLayoutMode = settings.posLayoutMode,
            compactMode = settings.compactMode,
            allowZeroStock = true,
            title = "Pilih Produk Pembelian",
            secondaryPriceLabelProvider = { "Jual: ${formatRupiah(it.sellPrice)}" },
            resolvePrice = { it.buyPrice },
            onAddProduct = { viewModel.addToPurchaseCart(it) },
            onDecreaseProduct = { product ->
                val cur = purchaseCart.firstOrNull { it.product.id == product.id }?.qty ?: 0
                if (cur > 0) viewModel.updatePurchaseCartQty(product.id, cur - 1)
            },
            onEditCartItemQty = { itemEditTarget = it },
            onDismiss = { showProductPicker = false }
        )
    }

    if (showCartReview && purchaseCart.isNotEmpty()) {
        CartReviewDialog(
            cart = purchaseCart,
            storeName = settings.storeName,
            tagline = "PEMBELIAN STOK SUPPLIER",
            operatorName = operatorName,
            customerName = supplierName,
            compact = settings.compactMode,
            titlePrefix = "Daftar Pembelian",
            partnerLabel = "Supplier",
            checkoutButtonLabel = "Lanjut Bayar",
            onDecrease = { pid, qty -> viewModel.updatePurchaseCartQty(pid, qty) },
            onIncrease = { pid, qty -> viewModel.updatePurchaseCartQty(pid, qty) },
            onRemove = { pid -> viewModel.updatePurchaseCartQty(pid, 0) },
            onEditQty = { item -> itemEditTarget = item },
            onClearCart = {
                viewModel.clearPurchaseCart()
                showCartReview = false
            },
            onCheckout = {
                showCartReview = false
                showCheckoutDialog = true
            },
            onDismiss = { showCartReview = false }
        )
    }

    itemEditTarget?.let { target ->
        var qtyText by remember(target.product.id) { mutableStateOf(target.qty.toString()) }
        var buyPriceText by remember(target.product.id) { mutableStateOf(target.unitPrice.toString()) }
        AlertDialog(
            onDismissRequest = { itemEditTarget = null },
            title = { Text("Ubah Qty & Harga Beli") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${target.product.name} (Stok saat ini: ${target.product.stock} ${target.product.unit})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Jumlah Beli (${target.product.unit})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("purchase_edit_qty_input")
                    )
                    OutlinedTextField(
                        value = buyPriceText,
                        onValueChange = { buyPriceText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Harga Beli Satuan (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("purchase_edit_price_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsedQty = qtyText.toIntOrNull() ?: target.qty
                        val parsedPrice = buyPriceText.toLongOrNull() ?: target.unitPrice
                        viewModel.updatePurchaseCartItem(target.product.id, parsedQty, parsedPrice)
                        itemEditTarget = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Terapkan") }
            },
            dismissButton = {
                TextButton(
                    onClick = { itemEditTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Batal") }
            }
        )
    }

    if (showSupplierPicker) {
        AlertDialog(
            onDismissRequest = { showSupplierPicker = false },
            title = { Text("Pilih Supplier") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    item(key = "supplier_general") {
                        ListItem(
                            headlineContent = { Text("Supplier Umum") },
                            supportingContent = { Text("Pembelian tanpa data supplier khusus") },
                            trailingContent = {
                                if (selectedSupplierId == null) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                viewModel.selectSupplier(null)
                                showSupplierPicker = false
                            }
                        )
                    }
                    items(suppliers, key = { it.id }) { sup ->
                        ListItem(
                            headlineContent = { Text(sup.name) },
                            supportingContent = {
                                Text(listOf(sup.phone, sup.address).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "-" })
                            },
                            trailingContent = {
                                if (sup.id == selectedSupplierId) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                viewModel.selectSupplier(sup)
                                showSupplierPicker = false
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showSupplierPicker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Tutup") }
            }
        )
    }

    if (showCheckoutDialog) {
        PurchaseCheckoutModalDialog(
            cart = purchaseCart,
            supplierName = supplierName,
            operatorName = operatorName,
            cashboxes = cashboxes,
            onClearCart = {
                viewModel.clearPurchaseCart()
                showCheckoutDialog = false
            },
            onDismiss = { showCheckoutDialog = false },
            onConfirmPurchase = { method, cashboxId, paid, notes ->
                showCheckoutDialog = false
                viewModel.checkoutPurchase(method, cashboxId, paid, notes)
            }
        )
    }
}

@Composable
private fun PurchaseHistoryTab(
    purchases: List<PurchaseEntity>,
    onSelectPurchase: (PurchaseEntity) -> Unit,
    onStartNewPurchase: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(purchases, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) purchases
        else purchases.filter {
            it.invoiceNo.lowercase().contains(q) ||
                it.supplierName.lowercase().contains(q) ||
                it.paymentMethod.lowercase().contains(q) ||
                it.status.lowercase().contains(q)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Cari faktur, supplier, metode, status...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Hapus pencarian")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        icon = Icons.Default.LocalShipping,
                        title = if (purchases.isEmpty()) "Belum Ada Pembelian" else "Pembelian Tidak Ditemukan",
                        subtitle = "Tekan Pembelian Baru untuk kulakan stok dari supplier."
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 84.dp)
                ) {
                    items(filtered, key = { it.id }) { p ->
                        val statusColor = when (p.status) {
                            "HUTANG" -> DangerRed
                            "RETUR_SEBAGIAN" -> WarningAmber
                            else -> SuccessGreen
                        }
                        Card(
                            onClick = { onSelectPurchase(p) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(14.dp),
                                Arrangement.SpaceBetween,
                                Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(p.invoiceNo, fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = statusColor.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                p.status,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = statusColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text("${p.supplierName} • ${formatDateTime(p.timestamp)}", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "Metode: ${p.paymentMethod}" + if (p.paidAmount < p.total) " • DP: ${formatRupiah(p.paidAmount)}" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    formatRupiah(p.total),
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onStartNewPurchase,
            icon = { Icon(Icons.Default.AddShoppingCart, contentDescription = null) },
            text = { Text("Pembelian Baru") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("new_purchase_fab")
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PurchaseCheckoutModalDialog(
    cart: List<CartItemUi>,
    supplierName: String,
    operatorName: String,
    cashboxes: List<CashboxEntity>,
    onClearCart: () -> Unit,
    onDismiss: () -> Unit,
    onConfirmPurchase: (method: String, cashboxId: Long, paidAmount: Long, notes: String) -> Unit
) {
    val grandTotal = cart.sumOf { it.subtotal }
    val totalQty = cart.sumOf { it.qty }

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
    val remainingDebt = if (paymentMethod == "TEMPO") (grandTotal - paidVal).coerceAtLeast(0L) else 0L

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(22.dp)),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocalShipping, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Pembayaran Pembelian",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("Supplier")
                                Text(supplierName, fontWeight = FontWeight.SemiBold)
                            }
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("Operator / Item")
                                Text("$operatorName • ${cart.size} jenis ($totalQty qty)")
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text("TOTAL PEMBELIAN", fontWeight = FontWeight.Bold)
                                Text(formatRupiah(grandTotal), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                            }
                            if (paymentMethod == "TEMPO") {
                                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                    Text("Sisa Hutang")
                                    Text(
                                        formatRupiah(remainingDebt),
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = DangerRed
                                    )
                                }
                            }
                        }
                    }

                    Text("Metode Pembayaran", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("TUNAI", "TRANSFER", "QRIS", "TEMPO").forEach { m ->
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
                                label = { Text(m) },
                                modifier = Modifier.testTag("purchase_method_$m")
                            )
                        }
                    }

                    Text("Keluar dari Cashbox", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        cashboxes.forEach { box ->
                            FilterChip(
                                selected = selectedCashboxId == box.id,
                                onClick = { selectedCashboxId = box.id },
                                label = { Text("${box.name} (${formatRupiah(box.balance)})") }
                            )
                        }
                    }

                    if (paymentMethod == "TEMPO") {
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
                            label = { Text("DP / Dibayar Awal (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(paidBringIntoViewRequester)
                                .focusRequester(paidFocusRequester)
                                .testTag("purchase_checkout_paid_input")
                        )
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Catatan Pembelian / No. Faktur Supplier (Opsional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("purchase_checkout_notes_input")
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val actualPaid = if (paymentMethod == "TEMPO") paidVal.coerceIn(0L, grandTotal) else grandTotal
                            onConfirmPurchase(paymentMethod, selectedCashboxId, actualPaid, notes)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("confirm_purchase_checkout_btn")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Simpan Pembelian")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("Batal")
                        }
                        FilledTonalButton(
                            onClick = onClearCart,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Kosongkan")
                        }
                    }
                }
            }
        }
    }
}
