package com.kasirkupos.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kasirkupos.data.local.CashboxEntity
import com.kasirkupos.data.local.CategoryEntity
import com.kasirkupos.data.local.DiscountPackageEntity
import com.kasirkupos.data.local.ProductEntity
import com.kasirkupos.data.local.StoreSettingsEntity
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.viewmodel.CartItemUi
import com.kasirkupos.util.formatRupiah

internal val ReceiptPaperBg = Color(0xFFFFFDF7)
internal val ReceiptPaperInk = Color(0xFF1A1A1A)
internal val ReceiptPaperMutedInk = Color(0xFF555555)
internal val ReceiptPaperBorder = Color(0xFFD6D3CD)
internal val ReceiptPaperDivider = Color(0xFFCCCCCC)

@Composable
internal fun ReceiptPaperRow(
    left: String,
    right: String,
    bold: Boolean = false,
    rightColor: Color = ReceiptPaperInk
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            left,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = ReceiptPaperInk,
            modifier = Modifier.weight(1f)
        )
        Text(
            right,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = rightColor,
            textAlign = TextAlign.End
        )
    }
}

@Composable
internal fun ProductPickerDialog(
    products: List<ProductEntity>,
    categories: List<CategoryEntity>,
    cart: List<CartItemUi>,
    posLayoutMode: String = "GRID",
    compactMode: Boolean = false,
    allowZeroStock: Boolean = false,
    title: String = "Pilih Produk",
    secondaryPriceLabelProvider: ((ProductEntity) -> String)? = null,
    resolvePrice: (ProductEntity) -> Long,
    onAddProduct: (ProductEntity) -> Unit,
    onDecreaseProduct: (ProductEntity) -> Unit = {},
    onEditCartItemQty: (CartItemUi) -> Unit = {},
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }

    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val cartQtyMap = remember(cart) { cart.associate { it.product.id to it.qty } }
    val isGridMode = !posLayoutMode.equals("LIST", ignoreCase = true)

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(22.dp)),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header matching ReceiptPreviewDialog
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AddShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }

                // Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Cari nama, SKU, atau barcode...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Hapus")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                onClick = { selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id },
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

                    // Product catalog follows Pengaturan Mode (Grid Kartu or Daftar Baris)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        if (filtered.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                EmptyStateView(
                                    icon = Icons.Default.Inventory2,
                                    title = "Produk tidak ditemukan",
                                    subtitle = "Coba kata kunci atau kategori lain."
                                )
                            }
                        } else if (isGridMode) {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 148.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("pos_picker_grid"),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(filtered, key = { it.id }) { product ->
                                    val cat = categoryMap[product.categoryId]
                                    val price = resolvePrice(product)
                                    val inCartQty = cartQtyMap[product.id] ?: 0
                                    PosProductGridCard(
                                        product = product,
                                        category = cat,
                                        unitPrice = price,
                                        inCartQty = inCartQty,
                                        compact = compactMode,
                                        allowZeroStock = allowZeroStock,
                                        secondaryPriceLabel = secondaryPriceLabelProvider?.invoke(product),
                                        onAdd = { onAddProduct(product) },
                                        onBadgeClick = {
                                            cart.firstOrNull { it.product.id == product.id }?.let(onEditCartItemQty)
                                        }
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("pos_picker_list"),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filtered, key = { it.id }) { product ->
                                    val cat = categoryMap[product.categoryId]
                                    val price = resolvePrice(product)
                                    val inCartQty = cartQtyMap[product.id] ?: 0
                                    PosProductListRow(
                                        product = product,
                                        category = cat,
                                        unitPrice = price,
                                        inCartQty = inCartQty,
                                        compact = compactMode,
                                        allowZeroStock = allowZeroStock,
                                        secondaryPriceLabel = secondaryPriceLabelProvider?.invoke(product),
                                        onAdd = { onAddProduct(product) },
                                        onDecrease = { onDecreaseProduct(product) },
                                        onEditQty = {
                                            cart.firstOrNull { it.product.id == product.id }?.let(onEditCartItemQty)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Dock matching ReceiptPreviewDialog
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(12.dp)
                ) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Selesai (${cart.sumOf { it.qty }} item di daftar)")
                    }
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
internal fun CheckoutModalDialog(
    cart: List<CartItemUi>,
    settings: StoreSettingsEntity,
    customerName: String,
    operatorName: String,
    discountPackages: List<DiscountPackageEntity>,
    selectedDiscountPkgId: Long?,
    manualDiscount: Long,
    taxPercent: Double,
    cashboxes: List<CashboxEntity>,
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(22.dp)),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header matching ReceiptPreviewDialog
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Payments, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Pembayaran",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }

                // Scrollable Body: Summary (Subtotal, Total Bayar, Kembalian) at top; Discounts at bottom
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
                                    Text("Pajak ($taxPercent%)")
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

                    Text("Metode Pembayaran", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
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

                    Text("Masuk ke Cashbox", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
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

                    if (discountPackages.isNotEmpty()) {
                        Text("Paket Diskon", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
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
                }

                // Bottom Action Dock matching ReceiptPreviewDialog
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onConfirmPayment(paymentMethod, selectedCashboxId, paidVal, notes) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("confirm_checkout_btn")
                    ) {
                        Icon(Icons.Default.Payments, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Bayar")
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

@Composable
internal fun CartReviewDialog(
    cart: List<CartItemUi>,
    storeName: String,
    tagline: String,
    operatorName: String,
    customerName: String,
    compact: Boolean,
    titlePrefix: String = "Keranjang Belanja",
    partnerLabel: String = "Pelanggan",
    checkoutButtonLabel: String = "Lanjut Bayar",
    onDecrease: (Long, Int) -> Unit,
    onIncrease: (Long, Int) -> Unit,
    onRemove: (Long) -> Unit,
    onEditQty: (CartItemUi) -> Unit,
    onClearCart: () -> Unit,
    onCheckout: () -> Unit,
    onDismiss: () -> Unit
) {
    val totalItems = cart.sumOf { it.qty }
    val subtotal = cart.sumOf { it.subtotal }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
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
                        Icon(Icons.Default.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "$titlePrefix ($totalItems item)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(14.dp)
                ) {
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
                                .testTag("cart_review_list"),
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            item(key = "cart_hdr") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        storeName.uppercase(),
                                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                                        fontWeight = FontWeight.Bold,
                                        color = ReceiptPaperInk
                                    )
                                    if (tagline.isNotBlank()) {
                                        Text(
                                            tagline,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                            color = ReceiptPaperMutedInk
                                        )
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ReceiptPaperDivider)
                                    ReceiptPaperRow("Kasir", operatorName)
                                    ReceiptPaperRow(partnerLabel, customerName)
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ReceiptPaperDivider)
                                }
                            }

                            items(cart, key = { it.product.id }) { item ->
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
                                        IconButton(onClick = { onRemove(item.product.id) }) {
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
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = { onDecrease(item.product.id, item.qty - 1) }) {
                                                Icon(
                                                    Icons.Default.RemoveCircleOutline,
                                                    contentDescription = "Kurangi jumlah",
                                                    tint = ReceiptPaperInk,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Surface(
                                                onClick = { onEditQty(item) },
                                                shape = RoundedCornerShape(6.dp),
                                                color = ReceiptPaperDivider.copy(alpha = 0.35f),
                                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                                    Text(
                                                        "${item.qty}",
                                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                                        fontWeight = FontWeight.Bold,
                                                        color = ReceiptPaperInk
                                                    )
                                                }
                                            }
                                            IconButton(onClick = { onIncrease(item.product.id, item.qty + 1) }) {
                                                Icon(
                                                    Icons.Default.AddCircleOutline,
                                                    contentDescription = "Tambah jumlah",
                                                    tint = ReceiptPaperInk,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Text(
                                                "x ${formatRupiah(item.unitPrice)}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                                color = ReceiptPaperMutedInk
                                            )
                                        }
                                        Text(
                                            formatRupiah(item.subtotal),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                            fontWeight = FontWeight.Bold,
                                            color = ReceiptPaperInk
                                        )
                                    }
                                    HorizontalDivider(color = ReceiptPaperDivider.copy(alpha = 0.55f))
                                }
                            }

                            item(key = "cart_ftr") {
                                Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                    ReceiptPaperRow("Total Item", "$totalItems pcs")
                                    Spacer(Modifier.height(4.dp))
                                    ReceiptPaperRow("SUBTOTAL", formatRupiah(subtotal), bold = true)
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onCheckout,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.Payments, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("$checkoutButtonLabel (${formatRupiah(subtotal)})")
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
                            Text("Tambah Produk")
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
                                .testTag("cart_review_clear_btn")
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
