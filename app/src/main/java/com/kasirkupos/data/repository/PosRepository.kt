package com.kasirkupos.data.repository

import androidx.room.withTransaction
import com.kasirkupos.data.local.*
import com.kasirkupos.util.LanFullStateSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class CartLineRequest(
    val product: ProductEntity,
    val qty: Int,
    val unitPrice: Long
)

data class PurchaseLineRequest(
    val product: ProductEntity,
    val qty: Int,
    val buyPrice: Long
)

data class LanSalesImportResult(
    val importedCount: Int,
    val alreadySyncedCount: Int,
    val revision: Long = 0L
)

enum class SaleReturnType {
    RETUR_BARANG,
    REFUND_UANG
}

class PosRepository(private val db: AppDatabase) {
    private val dao = db.posDao()
    private val seedMutex = Mutex()
    private val queueMutex = Mutex()

    val categories: Flow<List<CategoryEntity>> = dao.observeCategories()
    val priceLevels: Flow<List<PriceLevelEntity>> = dao.observePriceLevels()
    val productPrices: Flow<List<ProductPriceEntity>> = dao.observeProductPrices()
    val products: Flow<List<ProductEntity>> = dao.observeProducts()
    val discountPackages: Flow<List<DiscountPackageEntity>> = dao.observeDiscountPackages()
    val stockMovements: Flow<List<StockMovementEntity>> = dao.observeStockMovements()
    val customers: Flow<List<CustomerEntity>> = dao.observeCustomers()
    val suppliers: Flow<List<SupplierEntity>> = dao.observeSuppliers()
    val operators: Flow<List<OperatorEntity>> = dao.observeOperators()
    val cashboxes: Flow<List<CashboxEntity>> = dao.observeCashboxes()
    val cashFlows: Flow<List<CashFlowEntity>> = dao.observeCashFlows()
    val sales: Flow<List<SaleEntity>> = dao.observeSales()
    val saleItems: Flow<List<SaleItemEntity>> = dao.observeAllSaleItems()
    val purchases: Flow<List<PurchaseEntity>> = dao.observePurchases()
    val purchaseItems: Flow<List<PurchaseItemEntity>> = dao.observeAllPurchaseItems()
    val returns: Flow<List<ReturnRecordEntity>> = dao.observeReturns()
    val debtsReceivables: Flow<List<DebtReceivableEntity>> = dao.observeDebtsReceivables()
    val storeSettings: Flow<StoreSettingsEntity> = dao.observeStoreSettings().map { it ?: StoreSettingsEntity() }

    suspend fun seedIfNeeded() = seedMutex.withLock {
        val existingSettings = dao.getStoreSettings()
        if (existingSettings != null &&
            existingSettings.address == "Jl. Merdeka No. 88" &&
            existingSettings.city == "Jakarta" &&
            existingSettings.postalCode == "10110"
        ) {
            dao.insertStoreSettings(
                existingSettings.copy(
                    address = "Jl.Kasuari 8",
                    city = "Jember",
                    postalCode = "68117"
                )
            )
        }
        if (existingSettings != null && dao.getAllOperators().isNotEmpty()) return@withLock

        db.withTransaction {
            if (dao.getStoreSettings() == null) {
                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                dao.insertStoreSettings(StoreSettingsEntity(id = 1, lastQueueDate = today, currentOperatorId = 0L))
            }

            if (dao.getAllOperators().isEmpty()) {
                dao.insertOperator(OperatorEntity(id = 1, name = "Pemilik Toko", username = "admin", pin = "1234", role = "OWNER", isActive = true))
                dao.insertOperator(OperatorEntity(id = 2, name = "Kasir Utama", username = "kasir", pin = "0000", role = "KASIR", isActive = true))
            }

            if (dao.getAllPriceLevels().isEmpty()) {
                dao.insertPriceLevel(PriceLevelEntity(id = 1, name = "Umum / Ecer", discountPercent = 0.0, description = "Harga jual standar"))
                dao.insertPriceLevel(PriceLevelEntity(id = 2, name = "Member", discountPercent = 5.0, description = "Diskon pelanggan terdaftar 5%"))
                dao.insertPriceLevel(PriceLevelEntity(id = 3, name = "Reseller", discountPercent = 10.0, description = "Harga khusus reseller 10%"))
                dao.insertPriceLevel(PriceLevelEntity(id = 4, name = "Grosir", discountPercent = 15.0, description = "Pembelian partai besar 15%"))
            }

            if (dao.getAllCategories().isEmpty()) {
                dao.insertCategory(CategoryEntity(id = 1, name = "Minuman", colorHex = "#0B6E4F"))
                dao.insertCategory(CategoryEntity(id = 2, name = "Makanan Ringan", colorHex = "#D97706"))
                dao.insertCategory(CategoryEntity(id = 3, name = "Sembako", colorHex = "#1E5F74"))
                dao.insertCategory(CategoryEntity(id = 4, name = "Kebutuhan Harian", colorHex = "#6D28D9"))
            }

            if (dao.getAllProducts().isEmpty()) {
                val starterProducts = listOf(
                    ProductEntity(barcode = "8991002101015", sku = "MIN-001", name = "Kopi Susu Gula Aren 250ml", categoryId = 1, buyPrice = 11000, sellPrice = 18000, stock = 45, minStock = 10, unit = "Botol", colorTag = "#0B6E4F"),
                    ProductEntity(barcode = "8992761139018", sku = "MIN-002", name = "Air Mineral 600ml", categoryId = 1, buyPrice = 2200, sellPrice = 4000, stock = 120, minStock = 24, unit = "Botol", colorTag = "#0B6E4F"),
                    ProductEntity(barcode = "8996001301012", sku = "SNK-001", name = "Keripik Kentang Original 68g", categoryId = 2, buyPrice = 7500, sellPrice = 12000, stock = 32, minStock = 8, unit = "Pcs", colorTag = "#D97706"),
                    ProductEntity(barcode = "8998866200318", sku = "SNK-002", name = "Biskuit Coklat Krispi 120g", categoryId = 2, buyPrice = 6000, sellPrice = 9500, stock = 28, minStock = 6, unit = "Pack", colorTag = "#D97706"),
                    ProductEntity(barcode = "8993175534017", sku = "SMB-001", name = "Beras Premium Pandan Wangi 5kg", categoryId = 3, buyPrice = 64000, sellPrice = 74000, stock = 18, minStock = 5, unit = "Sak", colorTag = "#1E5F74"),
                    ProductEntity(barcode = "8992772201018", sku = "SMB-002", name = "Minyak Goreng Kemasan 2L", categoryId = 3, buyPrice = 31000, sellPrice = 37500, stock = 24, minStock = 6, unit = "Pouch", colorTag = "#1E5F74"),
                    ProductEntity(barcode = "8999999038120", sku = "KBT-001", name = "Sabun Cair Antibakteri 450ml", categoryId = 4, buyPrice = 16500, sellPrice = 24000, stock = 15, minStock = 5, unit = "Pouch", colorTag = "#6D28D9"),
                    ProductEntity(barcode = "8991102021011", sku = "KBT-002", name = "Tisu Wajah Lembut 250 Sheet", categoryId = 4, buyPrice = 8500, sellPrice = 13500, stock = 4, minStock = 8, unit = "Pack", colorTag = "#6D28D9")
                )
                starterProducts.forEach { dao.insertProduct(it) }
            }

            if (dao.getAllDiscountPackages().isEmpty()) {
                dao.insertDiscountPackage(DiscountPackageEntity(name = "Promo Hemat 5%", description = "Diskon 5% min. belanja Rp 50.000", discountType = "PERCENT", discountValue = 5.0, minQty = 1, minTotal = 50000, isActive = true))
                dao.insertDiscountPackage(DiscountPackageEntity(name = "Potongan Paket Rp 10.000", description = "Diskon Rp 10.000 min. 3 item", discountType = "FIXED", discountValue = 10000.0, minQty = 3, minTotal = 75000, isActive = true))
            }

            if (dao.getAllCustomers().isEmpty()) {
                dao.insertCustomer(CustomerEntity(id = 1, name = "Pelanggan Umum", phone = "", address = "-", priceLevelId = 1, notes = "Walk-in customer"))
                dao.insertCustomer(CustomerEntity(id = 2, name = "Budi Santoso", phone = "081298765432", address = "Jl. Melati No. 14", priceLevelId = 2, notes = "Pelanggan tetap"))
            }

            if (dao.getAllSuppliers().isEmpty()) {
                dao.insertSupplier(SupplierEntity(id = 1, name = "PT Sumber Makmur Jaya", phone = "081122334455", address = "Kawasan Industri Blok C2", company = "Distributor Sembako", notes = "Kirim tiap Senin & Kamis"))
                dao.insertSupplier(SupplierEntity(id = 2, name = "CV Segar Abadi", phone = "081355667788", address = "Jl. Raya Bogor Km 19", company = "Agen Minuman & Snack", notes = "Tempo 14 hari"))
            }

            if (dao.getAllCashboxes().isEmpty()) {
                dao.insertCashbox(CashboxEntity(id = 1, name = "Laci Kasir (Tunai)", type = "TUNAI", balance = 1500000L, accountNumber = "TUNAI-01"))
                dao.insertCashbox(CashboxEntity(id = 2, name = "Rekening Bank BCA", type = "BANK", balance = 5000000L, accountNumber = "8840123456"))
                dao.insertCashbox(CashboxEntity(id = 3, name = "QRIS / E-Wallet", type = "EWALLET", balance = 750000L, accountNumber = "QRIS-TOKO"))
            }
        }
    }

    // Master CRUD
    suspend fun saveCategory(category: CategoryEntity) = dao.insertCategory(category)
    suspend fun deleteCategory(category: CategoryEntity) = dao.deleteCategory(category)

    suspend fun savePriceLevel(level: PriceLevelEntity) = dao.insertPriceLevel(level)
    suspend fun deletePriceLevel(level: PriceLevelEntity) = dao.deletePriceLevel(level)
    suspend fun saveCustomProductPrice(productId: Long, priceLevelId: Long, customPrice: Long) {
        if (customPrice <= 0L) {
            dao.deleteCustomProductPrice(productId, priceLevelId)
        } else {
            val existing = dao.getCustomProductPrice(productId, priceLevelId)
            dao.insertProductPrice(ProductPriceEntity(id = existing?.id ?: 0, productId = productId, priceLevelId = priceLevelId, customPrice = customPrice))
        }
    }

    suspend fun saveProduct(product: ProductEntity) = dao.insertProduct(product)
    suspend fun deleteProduct(product: ProductEntity) = dao.deleteProduct(product)
    suspend fun findProductByBarcode(barcode: String): ProductEntity? = dao.getProductByBarcode(barcode.trim())
    suspend fun getSaleItemsBySaleId(saleId: Long): List<SaleItemEntity> = dao.getSaleItemsBySaleId(saleId)

    suspend fun saveDiscountPackage(pkg: DiscountPackageEntity) = dao.insertDiscountPackage(pkg)
    suspend fun deleteDiscountPackage(pkg: DiscountPackageEntity) = dao.deleteDiscountPackage(pkg)

    suspend fun saveCustomer(customer: CustomerEntity) = dao.insertCustomer(customer)
    suspend fun deleteCustomer(customer: CustomerEntity) = dao.deleteCustomer(customer)

    suspend fun saveSupplier(supplier: SupplierEntity) = dao.insertSupplier(supplier)
    suspend fun deleteSupplier(supplier: SupplierEntity) = dao.deleteSupplier(supplier)

    suspend fun saveOperator(operator: OperatorEntity) = dao.insertOperator(operator)
    suspend fun deleteOperator(operator: OperatorEntity) = dao.deleteOperator(operator)

    suspend fun loginOperator(username: String, pin: String): OperatorEntity? {
        val op = dao.authenticateOperator(username.trim(), pin.trim()) ?: return null
        val settings = dao.getStoreSettings() ?: StoreSettingsEntity()
        dao.insertStoreSettings(settings.copy(currentOperatorId = op.id))
        return op
    }

    suspend fun logoutOperator() {
        val settings = dao.getStoreSettings() ?: StoreSettingsEntity()
        dao.insertStoreSettings(settings.copy(currentOperatorId = 0L))
    }

    suspend fun ensureLoggedOut() {
        val settings = dao.getStoreSettings() ?: return
        if (settings.currentOperatorId != 0L) {
            dao.insertStoreSettings(settings.copy(currentOperatorId = 0L))
        }
    }

    suspend fun updateOperatorPin(operatorId: Long, newPin: String) {
        val op = dao.getOperatorById(operatorId) ?: return
        dao.insertOperator(op.copy(pin = newPin))
    }

    suspend fun saveCashbox(cashbox: CashboxEntity) = dao.insertCashbox(cashbox)
    suspend fun deleteCashbox(cashbox: CashboxEntity) = dao.deleteCashbox(cashbox)

    suspend fun updateStoreSettings(transform: (StoreSettingsEntity) -> StoreSettingsEntity) {
        val current = dao.getStoreSettings() ?: StoreSettingsEntity()
        dao.insertStoreSettings(transform(current))
    }

    // Stock Adjustment
    suspend fun adjustStock(product: ProductEntity, type: String, qty: Int, note: String) {
        db.withTransaction {
            val latest = dao.getProductById(product.id) ?: return@withTransaction
            val newStock = when (type) {
                "IN" -> latest.stock + qty
                "OUT" -> (latest.stock - qty).coerceAtLeast(0)
                else -> qty.coerceAtLeast(0) // ADJUST sets exact count
            }
            val diff = newStock - latest.stock
            dao.updateProduct(latest.copy(stock = newStock))
            dao.insertStockMovement(
                StockMovementEntity(
                    productId = latest.id,
                    productName = latest.name,
                    type = type,
                    qtyChange = diff,
                    stockAfter = newStock,
                    note = note.ifBlank { "Penyesuaian stok ($type)" }
                )
            )
        }
    }

    private fun dayBoundsFor(timestampMs: Long): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timestampMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_MONTH, 1)
        return start to cal.timeInMillis
    }

    private fun parseQueueNumSuffix(label: String): Int? {
        val digits = label.substringAfterLast('-', label).filter { it.isDigit() }
        return digits.toIntOrNull()
    }

    private fun formatQueueLabel(prefix: String, num: Int): String {
        val p = prefix.ifBlank { "A" }.trim()
        return "$p-${num.toString().padStart(3, '0')}"
    }

    suspend fun reserveNextQueueNumber(): String = queueMutex.withLock {
        db.withTransaction {
            val settings = dao.getStoreSettings() ?: StoreSettingsEntity()
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val (dayStart, dayEnd) = dayBoundsFor(System.currentTimeMillis())
            val usedLabels = dao.getSalesInRange(dayStart, dayEnd)
                .map { it.queueNumber.trim().uppercase(Locale.US) }
                .toSet()

            var nextQueueNum = if (settings.autoResetQueueDaily && settings.lastQueueDate != today) {
                1
            } else {
                settings.currentQueueNumber + 1
            }
            var queueLabel = formatQueueLabel(settings.queuePrefix, nextQueueNum)
            while (queueLabel.uppercase(Locale.US) in usedLabels) {
                nextQueueNum++
                queueLabel = formatQueueLabel(settings.queuePrefix, nextQueueNum)
            }
            dao.insertStoreSettings(settings.copy(lastQueueDate = today, currentQueueNumber = nextQueueNum))
            queueLabel
        }
    }

    // Sale Checkout with Auto-Incrementing Daily Queue Number
    suspend fun processSale(
        lines: List<CartLineRequest>,
        customer: CustomerEntity?,
        priceLevelName: String,
        discountPackage: DiscountPackageEntity?,
        manualDiscount: Long,
        paymentMethod: String,
        cashboxId: Long,
        paidAmount: Long,
        operatorName: String,
        notes: String,
        overrideQueueNumber: String? = null
    ): SaleEntity = queueMutex.withLock {
        db.withTransaction {
            val settings = dao.getStoreSettings() ?: StoreSettingsEntity()
            val nowMs = System.currentTimeMillis()
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
            val (dayStart, dayEnd) = dayBoundsFor(nowMs)
            val usedLabels = dao.getSalesInRange(dayStart, dayEnd)
                .map { it.queueNumber.trim().uppercase(Locale.US) }
                .toSet()

            val preAssigned = overrideQueueNumber?.trim().orEmpty()
            val queueLabel = if (preAssigned.isNotBlank() && preAssigned.uppercase(Locale.US) !in usedLabels) {
                val suffix = parseQueueNumSuffix(preAssigned)
                if (suffix != null && settings.lastQueueDate == today && suffix > settings.currentQueueNumber) {
                    dao.insertStoreSettings(settings.copy(lastQueueDate = today, currentQueueNumber = suffix))
                } else if (settings.lastQueueDate != today) {
                    dao.insertStoreSettings(settings.copy(lastQueueDate = today, currentQueueNumber = suffix ?: 1))
                }
                preAssigned
            } else {
                var nextQueueNum = if (settings.autoResetQueueDaily && settings.lastQueueDate != today) {
                    1
                } else {
                    settings.currentQueueNumber + 1
                }
                var label = formatQueueLabel(settings.queuePrefix, nextQueueNum)
                while (label.uppercase(Locale.US) in usedLabels) {
                    nextQueueNum++
                    label = formatQueueLabel(settings.queuePrefix, nextQueueNum)
                }
                dao.insertStoreSettings(settings.copy(lastQueueDate = today, currentQueueNumber = nextQueueNum))
                label
            }

        val subtotal = lines.sumOf { it.unitPrice * it.qty }
        val totalQty = lines.sumOf { it.qty }
        val pkgDiscount = if (discountPackage != null && discountPackage.isActive && totalQty >= discountPackage.minQty && subtotal >= discountPackage.minTotal) {
            if (discountPackage.discountType == "PERCENT") {
                (subtotal * (discountPackage.discountValue / 100.0)).toLong()
            } else {
                discountPackage.discountValue.toLong()
            }
        } else 0L

        val totalDiscount = (pkgDiscount + manualDiscount).coerceAtMost(subtotal)
        val afterDiscount = (subtotal - totalDiscount).coerceAtLeast(0L)
        val taxAmount = if (settings.taxPercent > 0.0) ((afterDiscount * settings.taxPercent) / 100.0).toLong() else 0L
        val grandTotal = afterDiscount + taxAmount

        val actualPaid = if (paymentMethod == "TEMPO") paidAmount.coerceIn(0L, grandTotal) else paidAmount
        val changeAmount = if (paymentMethod != "TEMPO" && actualPaid > grandTotal) actualPaid - grandTotal else 0L
        val appliedCash = (actualPaid - changeAmount).coerceIn(0L, grandTotal)
        val status = if (appliedCash < grandTotal) "TEMPO" else "SELESAI"

        val invoiceNo = "INV-${SimpleDateFormat("yyMMddHHmmss", Locale.US).format(Date())}-${(100..999).random()}"
        val customerName = customer?.name ?: "Pelanggan Umum"
        val customerPhone = customer?.phone ?: ""

        val sale = SaleEntity(
            invoiceNo = invoiceNo,
            queueNumber = queueLabel,
            customerId = customer?.id,
            customerName = customerName,
            customerPhone = customerPhone,
            priceLevelName = priceLevelName,
            discountPackageName = discountPackage?.name ?: "",
            subtotal = subtotal,
            discountAmount = totalDiscount,
            taxAmount = taxAmount,
            total = grandTotal,
            paidAmount = actualPaid,
            changeAmount = changeAmount,
            paymentMethod = paymentMethod,
            cashboxId = cashboxId,
            operatorName = operatorName,
            status = status,
            notes = notes
        )
        val saleId = dao.insertSale(sale)

        val saleItemsList = lines.map { line ->
            SaleItemEntity(
                saleId = saleId,
                productId = line.product.id,
                productName = line.product.name,
                barcode = line.product.barcode,
                qty = line.qty,
                unitPrice = line.unitPrice,
                costPrice = line.product.buyPrice,
                subtotal = line.unitPrice * line.qty
            )
        }
        dao.insertSaleItems(saleItemsList)

        // Deduct stock & log stock movement
        lines.forEach { line ->
            val p = dao.getProductById(line.product.id) ?: return@forEach
            val newStock = (p.stock - line.qty).coerceAtLeast(0)
            dao.updateProduct(p.copy(stock = newStock))
            dao.insertStockMovement(
                StockMovementEntity(
                    productId = p.id,
                    productName = p.name,
                    type = "SALE",
                    qtyChange = -line.qty,
                    stockAfter = newStock,
                    note = "Penjualan $invoiceNo (Antrian $queueLabel)"
                )
            )
        }

        // Update cashbox if cash received > 0
        if (appliedCash > 0L) {
            val box = dao.getCashboxById(cashboxId)
            if (box != null) {
                dao.updateCashbox(box.copy(balance = box.balance + appliedCash))
                dao.insertCashFlow(
                    CashFlowEntity(
                        cashboxId = box.id,
                        cashboxName = box.name,
                        type = "IN",
                        category = "PENJUALAN",
                        amount = appliedCash,
                        description = "Penjualan $invoiceNo - $customerName",
                        referenceNo = invoiceNo,
                        operatorName = operatorName
                    )
                )
            }
        }

        // Record Piutang if underpaid / TEMPO
        if (appliedCash < grandTotal) {
            val due = System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L
            dao.insertDebtReceivable(
                DebtReceivableEntity(
                    type = "PIUTANG",
                    partnerId = customer?.id,
                    partnerName = customerName,
                    partnerPhone = customerPhone,
                    refInvoiceNo = invoiceNo,
                    totalAmount = grandTotal,
                    paidAmount = appliedCash,
                    dueDate = due,
                    status = if (appliedCash > 0) "CICILAN" else "BELUM_LUNAS",
                    notes = "Penjualan Tempo $invoiceNo"
                )
            )
        }

        sale.copy(id = saleId)
        }
    }

    // Sale Return
    suspend fun processSaleReturn(
        sale: SaleEntity,
        returnItems: Map<SaleItemEntity, Int>,
        cashboxId: Long,
        reason: String,
        operatorName: String,
        returnType: SaleReturnType = SaleReturnType.REFUND_UANG
    ) = db.withTransaction {
        val validLines = returnItems.mapNotNull { (item, qtyToReturn) ->
            val validQty = qtyToReturn.coerceIn(0, item.qty - item.returnedQty)
            if (validQty > 0) item to validQty else null
        }
        if (validLines.isEmpty()) {
            throw IllegalArgumentException("Pilih minimal 1 item untuk diretur")
        }

        if (returnType == SaleReturnType.RETUR_BARANG) {
            val productsById = validLines
                .map { it.first.productId }
                .distinct()
                .mapNotNull { pid -> dao.getProductById(pid)?.let { pid to it } }
                .toMap()
            val stockError = validateSaleReturnStock(validLines, productsById)
            if (stockError != null) {
                throw IllegalStateException(stockError)
            }
        }

        var totalRefundValue = 0L
        validLines.forEach { (item, validQty) ->
            totalRefundValue += validQty * item.unitPrice
            if (returnType == SaleReturnType.REFUND_UANG) {
                dao.updateSaleItem(item.copy(returnedQty = item.returnedQty + validQty))
            }
            val prod = dao.getProductById(item.productId)
            if (prod != null) {
                if (returnType == SaleReturnType.RETUR_BARANG) {
                    val newStock = prod.stock - validQty
                    dao.updateProduct(prod.copy(stock = newStock))
                    dao.insertStockMovement(
                        StockMovementEntity(
                            productId = prod.id,
                            productName = prod.name,
                            type = "SALE_RETURN",
                            qtyChange = -validQty,
                            stockAfter = newStock,
                            note = "Retur Barang (Tukar Unit) ${sale.invoiceNo}"
                        )
                    )
                } else {
                    val newStock = prod.stock + validQty
                    dao.updateProduct(prod.copy(stock = newStock))
                    dao.insertStockMovement(
                        StockMovementEntity(
                            productId = prod.id,
                            productName = prod.name,
                            type = "SALE_RETURN",
                            qtyChange = validQty,
                            stockAfter = newStock,
                            note = "Refund Uang Retur ${sale.invoiceNo}"
                        )
                    )
                }
            }
        }

        if (returnType == SaleReturnType.REFUND_UANG) {
            val updatedItems = dao.getSaleItemsBySaleId(sale.id)
            val allReturned = updatedItems.all { it.returnedQty >= it.qty }
            dao.updateSale(sale.copy(status = if (allReturned) "RETUR_PENUH" else "RETUR_SEBAGIAN"))
        }

        val retNo = "RTR-J-${SimpleDateFormat("yyMMddHHmmss", Locale.US).format(Date())}"
        val cleanReason = reason.trim()

        if (returnType == SaleReturnType.RETUR_BARANG) {
            dao.insertReturn(
                ReturnRecordEntity(
                    returnNo = retNo,
                    type = "SALE_RETURN",
                    refInvoiceNo = sale.invoiceNo,
                    refId = sale.id,
                    partnerName = sale.customerName,
                    totalRefund = 0L,
                    cashboxId = 0L,
                    reason = if (cleanReason.isBlank()) "[Retur Barang] Tukar barang dari stok" else "[Retur Barang] $cleanReason",
                    operatorName = operatorName
                )
            )
        } else {
            dao.insertReturn(
                ReturnRecordEntity(
                    returnNo = retNo,
                    type = "SALE_RETURN",
                    refInvoiceNo = sale.invoiceNo,
                    refId = sale.id,
                    partnerName = sale.customerName,
                    totalRefund = totalRefundValue,
                    cashboxId = cashboxId,
                    reason = if (cleanReason.isBlank()) "[Refund Uang] Pengembalian dana" else "[Refund Uang] $cleanReason",
                    operatorName = operatorName
                )
            )

            val box = dao.getCashboxById(cashboxId)
            if (box != null) {
                dao.updateCashbox(box.copy(balance = (box.balance - totalRefundValue).coerceAtLeast(0L)))
                dao.insertCashFlow(
                    CashFlowEntity(
                        cashboxId = box.id,
                        cashboxName = box.name,
                        type = "OUT",
                        category = "RETUR_PENJUALAN",
                        amount = totalRefundValue,
                        description = "Retur penjualan (Refund Uang) ${sale.invoiceNo}: ${cleanReason.ifBlank { "Refund pelanggan" }}",
                        referenceNo = retNo,
                        operatorName = operatorName
                    )
                )
            }
        }
    }

    // Purchase
    suspend fun processPurchase(
        lines: List<PurchaseLineRequest>,
        supplier: SupplierEntity?,
        paymentMethod: String,
        cashboxId: Long,
        paidAmount: Long,
        operatorName: String,
        notes: String
    ): PurchaseEntity = db.withTransaction {
        val total = lines.sumOf { it.buyPrice * it.qty }
        val actualPaid = if (paymentMethod == "TEMPO") paidAmount.coerceIn(0L, total) else total
        val status = if (actualPaid < total) "HUTANG" else "SELESAI"
        val invoiceNo = "PO-${SimpleDateFormat("yyMMddHHmmss", Locale.US).format(Date())}"
        val supplierName = supplier?.name ?: "Supplier Umum"

        val purchase = PurchaseEntity(
            invoiceNo = invoiceNo,
            supplierId = supplier?.id,
            supplierName = supplierName,
            total = total,
            paidAmount = actualPaid,
            paymentMethod = paymentMethod,
            cashboxId = cashboxId,
            operatorName = operatorName,
            status = status,
            notes = notes
        )
        val purchaseId = dao.insertPurchase(purchase)

        dao.insertPurchaseItems(
            lines.map {
                PurchaseItemEntity(
                    purchaseId = purchaseId,
                    productId = it.product.id,
                    productName = it.product.name,
                    qty = it.qty,
                    buyPrice = it.buyPrice,
                    subtotal = it.buyPrice * it.qty
                )
            }
        )

        lines.forEach { line ->
            val p = dao.getProductById(line.product.id) ?: return@forEach
            val newStock = p.stock + line.qty
            dao.updateProduct(p.copy(stock = newStock, buyPrice = line.buyPrice))
            dao.insertStockMovement(
                StockMovementEntity(
                    productId = p.id,
                    productName = p.name,
                    type = "PURCHASE",
                    qtyChange = line.qty,
                    stockAfter = newStock,
                    note = "Pembelian $invoiceNo"
                )
            )
        }

        if (actualPaid > 0L) {
            val box = dao.getCashboxById(cashboxId)
            if (box != null) {
                dao.updateCashbox(box.copy(balance = (box.balance - actualPaid).coerceAtLeast(0L)))
                dao.insertCashFlow(
                    CashFlowEntity(
                        cashboxId = box.id,
                        cashboxName = box.name,
                        type = "OUT",
                        category = "PEMBELIAN",
                        amount = actualPaid,
                        description = "Pembelian $invoiceNo - $supplierName",
                        referenceNo = invoiceNo,
                        operatorName = operatorName
                    )
                )
            }
        }

        if (actualPaid < total) {
            val due = System.currentTimeMillis() + 14L * 24L * 60L * 60L * 1000L
            dao.insertDebtReceivable(
                DebtReceivableEntity(
                    type = "HUTANG",
                    partnerId = supplier?.id,
                    partnerName = supplierName,
                    partnerPhone = supplier?.phone ?: "",
                    refInvoiceNo = invoiceNo,
                    totalAmount = total,
                    paidAmount = actualPaid,
                    dueDate = due,
                    status = if (actualPaid > 0) "CICILAN" else "BELUM_LUNAS",
                    notes = "Hutang Pembelian $invoiceNo"
                )
            )
        }

        purchase.copy(id = purchaseId)
    }

    // Purchase Return
    suspend fun processPurchaseReturn(
        purchase: PurchaseEntity,
        returnItems: Map<PurchaseItemEntity, Int>,
        cashboxId: Long,
        reason: String,
        operatorName: String
    ) = db.withTransaction {
        var totalRefund = 0L
        returnItems.forEach { (item, qtyToReturn) ->
            val validQty = qtyToReturn.coerceIn(0, item.qty - item.returnedQty)
            if (validQty > 0) {
                totalRefund += validQty * item.buyPrice
                dao.updatePurchaseItem(item.copy(returnedQty = item.returnedQty + validQty))
                val prod = dao.getProductById(item.productId)
                if (prod != null) {
                    val newStock = (prod.stock - validQty).coerceAtLeast(0)
                    dao.updateProduct(prod.copy(stock = newStock))
                    dao.insertStockMovement(
                        StockMovementEntity(
                            productId = prod.id,
                            productName = prod.name,
                            type = "PURCHASE_RETURN",
                            qtyChange = -validQty,
                            stockAfter = newStock,
                            note = "Retur Pembelian ${purchase.invoiceNo}"
                        )
                    )
                }
            }
        }

        if (totalRefund > 0L) {
            dao.updatePurchase(purchase.copy(status = "RETUR_SEBAGIAN"))
            val retNo = "RTR-B-${SimpleDateFormat("yyMMddHHmmss", Locale.US).format(Date())}"
            dao.insertReturn(
                ReturnRecordEntity(
                    returnNo = retNo,
                    type = "PURCHASE_RETURN",
                    refInvoiceNo = purchase.invoiceNo,
                    refId = purchase.id,
                    partnerName = purchase.supplierName,
                    totalRefund = totalRefund,
                    cashboxId = cashboxId,
                    reason = reason.ifBlank { "Retur ke supplier" },
                    operatorName = operatorName
                )
            )

            val box = dao.getCashboxById(cashboxId)
            if (box != null) {
                dao.updateCashbox(box.copy(balance = box.balance + totalRefund))
                dao.insertCashFlow(
                    CashFlowEntity(
                        cashboxId = box.id,
                        cashboxName = box.name,
                        type = "IN",
                        category = "RETUR_PEMBELIAN",
                        amount = totalRefund,
                        description = "Retur pembelian ${purchase.invoiceNo}: $reason",
                        referenceNo = retNo,
                        operatorName = operatorName
                    )
                )
            }
        }
    }

    // Financial transactions: Pengeluaran Umum, Pengeluaran Pengiriman, Pemasukan Lain, Tambah/Kurang Saldo
    suspend fun recordCashTransaction(
        cashboxId: Long,
        isIncome: Boolean,
        category: String,
        amount: Long,
        description: String,
        operatorName: String
    ) = db.withTransaction {
        val box = dao.getCashboxById(cashboxId) ?: return@withTransaction
        val updatedBalance = if (isIncome) box.balance + amount else (box.balance - amount).coerceAtLeast(0L)
        dao.updateCashbox(box.copy(balance = updatedBalance))
        dao.insertCashFlow(
            CashFlowEntity(
                cashboxId = box.id,
                cashboxName = box.name,
                type = if (isIncome) "IN" else "OUT",
                category = category,
                amount = amount,
                description = description,
                referenceNo = "FIN-${System.currentTimeMillis() % 100000}",
                operatorName = operatorName
            )
        )
    }

    suspend fun transferCashboxBalance(
        fromCashboxId: Long,
        toCashboxId: Long,
        amount: Long,
        note: String,
        operatorName: String
    ) = db.withTransaction {
        if (fromCashboxId == toCashboxId || amount <= 0L) return@withTransaction
        val fromBox = dao.getCashboxById(fromCashboxId) ?: return@withTransaction
        val toBox = dao.getCashboxById(toCashboxId) ?: return@withTransaction
        val ref = "TRF-${System.currentTimeMillis() % 100000}"

        dao.updateCashbox(fromBox.copy(balance = (fromBox.balance - amount).coerceAtLeast(0L)))
        dao.updateCashbox(toBox.copy(balance = toBox.balance + amount))

        dao.insertCashFlow(
            CashFlowEntity(
                cashboxId = fromBox.id,
                cashboxName = fromBox.name,
                type = "TRANSFER_OUT",
                category = "PINDAH_SALDO",
                amount = amount,
                description = "Transfer ke ${toBox.name}: $note",
                referenceNo = ref,
                operatorName = operatorName
            )
        )
        dao.insertCashFlow(
            CashFlowEntity(
                cashboxId = toBox.id,
                cashboxName = toBox.name,
                type = "TRANSFER_IN",
                category = "PINDAH_SALDO",
                amount = amount,
                description = "Transfer dari ${fromBox.name}: $note",
                referenceNo = ref,
                operatorName = operatorName
            )
        )
    }

    // Manual Debt / Receivable creation & Payment
    suspend fun addManualDebtReceivable(record: DebtReceivableEntity) = dao.insertDebtReceivable(record)

    suspend fun payDebtOrReceivePayment(
        record: DebtReceivableEntity,
        payAmount: Long,
        cashboxId: Long,
        operatorName: String
    ) = db.withTransaction {
        val remaining = (record.totalAmount - record.paidAmount).coerceAtLeast(0L)
        val validPay = payAmount.coerceIn(0L, remaining)
        if (validPay <= 0L) return@withTransaction

        val newPaid = record.paidAmount + validPay
        val newStatus = if (newPaid >= record.totalAmount) "LUNAS" else "CICILAN"
        dao.updateDebtReceivable(record.copy(paidAmount = newPaid, status = newStatus))

        val box = dao.getCashboxById(cashboxId)
        if (box != null) {
            val isPiutang = record.type == "PIUTANG"
            dao.updateCashbox(
                box.copy(
                    balance = if (isPiutang) box.balance + validPay else (box.balance - validPay).coerceAtLeast(0L)
                )
            )
            dao.insertCashFlow(
                CashFlowEntity(
                    cashboxId = box.id,
                    cashboxName = box.name,
                    type = if (isPiutang) "IN" else "OUT",
                    category = if (isPiutang) "TERIMA_PIUTANG" else "BAYAR_HUTANG",
                    amount = validPay,
                    description = "${if (isPiutang) "Terima Piutang" else "Bayar Hutang"} - ${record.partnerName}",
                    referenceNo = record.refInvoiceNo,
                    operatorName = operatorName
                )
            )
        }
    }

    // Backup & Transfer Data (JSON)
    suspend fun exportBackupJson(): String {
        val root = JSONObject()
        val settings = dao.getStoreSettings() ?: StoreSettingsEntity()
        root.put("storeName", settings.storeName)
        root.put("tagline", settings.tagline)
        root.put("phone", settings.phone)
        root.put("address", settings.address)
        root.put("city", settings.city)

        val catArr = JSONArray()
        dao.getAllCategories().forEach { c ->
            catArr.put(JSONObject().put("id", c.id).put("name", c.name).put("colorHex", c.colorHex))
        }
        root.put("categories", catArr)

        val prodArr = JSONArray()
        dao.getAllProducts().forEach { p ->
            prodArr.put(JSONObject().apply {
                put("barcode", p.barcode)
                put("sku", p.sku)
                put("name", p.name)
                put("categoryId", p.categoryId)
                put("buyPrice", p.buyPrice)
                put("sellPrice", p.sellPrice)
                put("stock", p.stock)
                put("minStock", p.minStock)
                put("unit", p.unit)
            })
        }
        root.put("products", prodArr)

        val custArr = JSONArray()
        dao.getAllCustomers().forEach { c ->
            custArr.put(JSONObject().apply {
                put("name", c.name)
                put("phone", c.phone)
                put("address", c.address)
                put("priceLevelId", c.priceLevelId)
                put("notes", c.notes)
            })
        }
        root.put("customers", custArr)

        val supArr = JSONArray()
        dao.getAllSuppliers().forEach { s ->
            supArr.put(JSONObject().apply {
                put("name", s.name)
                put("phone", s.phone)
                put("address", s.address)
                put("company", s.company)
                put("notes", s.notes)
            })
        }
        root.put("suppliers", supArr)

        val salesArr = JSONArray()
        dao.getAllSales().forEach { s ->
            salesArr.put(JSONObject().apply {
                put("invoiceNo", s.invoiceNo)
                put("queueNumber", s.queueNumber)
                put("customerName", s.customerName)
                put("total", s.total)
                put("paymentMethod", s.paymentMethod)
                put("timestamp", s.timestamp)
            })
        }
        root.put("salesSummary", salesArr)

        return root.toString(2)
    }

    suspend fun importBackupJson(jsonString: String): Int {
        val root = JSONObject(jsonString)
        var importedCount = 0
        db.withTransaction {
            val prodArr = root.optJSONArray("products")
            if (prodArr != null) {
                for (i in 0 until prodArr.length()) {
                    val o = prodArr.getJSONObject(i)
                    val barcode = o.optString("barcode")
                    val existing = if (barcode.isNotBlank()) dao.getProductByBarcode(barcode) else null
                    dao.insertProduct(
                        ProductEntity(
                            id = existing?.id ?: 0L,
                            barcode = barcode,
                            sku = o.optString("sku"),
                            name = o.getString("name"),
                            categoryId = o.optLong("categoryId", 1L),
                            buyPrice = o.optLong("buyPrice", 0L),
                            sellPrice = o.optLong("sellPrice", 0L),
                            stock = o.optInt("stock", 0),
                            minStock = o.optInt("minStock", 5),
                            unit = o.optString("unit", "Pcs")
                        )
                    )
                    importedCount++
                }
            }
            val custArr = root.optJSONArray("customers")
            if (custArr != null) {
                for (i in 0 until custArr.length()) {
                    val o = custArr.getJSONObject(i)
                    dao.insertCustomer(
                        CustomerEntity(
                            name = o.getString("name"),
                            phone = o.optString("phone"),
                            address = o.optString("address"),
                            priceLevelId = o.optLong("priceLevelId", 1L),
                            notes = o.optString("notes")
                        )
                    )
                    importedCount++
                }
            }
            val supArr = root.optJSONArray("suppliers")
            if (supArr != null) {
                for (i in 0 until supArr.length()) {
                    val o = supArr.getJSONObject(i)
                    dao.insertSupplier(
                        SupplierEntity(
                            name = o.getString("name"),
                            phone = o.optString("phone"),
                            address = o.optString("address"),
                            company = o.optString("company"),
                            notes = o.optString("notes")
                        )
                    )
                    importedCount++
                }
            }
        }
        return importedCount
    }

    suspend fun resetData(fullFactoryReset: Boolean) {
        db.withTransaction {
            dao.clearSaleItems()
            dao.clearSales()
            dao.clearPurchaseItems()
            dao.clearPurchases()
            dao.clearReturns()
            dao.clearCashFlows()
            dao.clearDebtsReceivables()
            dao.clearStockMovements()
            if (fullFactoryReset) {
                dao.clearProductPrices()
                dao.clearProducts()
                dao.clearCategories()
                dao.clearDiscountPackages()
                dao.clearPriceLevels()
                dao.clearCustomers()
                dao.clearSuppliers()
                dao.clearCashboxes()
                dao.clearOperators()
                dao.insertStoreSettings(StoreSettingsEntity())
            }
        }
        if (fullFactoryReset) {
            seedIfNeeded()
        }
    }

    suspend fun importSyncedSalesFromLan(
        incoming: List<Pair<SaleEntity, List<SaleItemEntity>>>
    ): LanSalesImportResult = queueMutex.withLock {
        db.withTransaction {
            var imported = 0
            var alreadySynced = 0
            val settingsStart = dao.getStoreSettings() ?: StoreSettingsEntity()
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            var currentSettings = settingsStart

            for ((rawSale, rawItems) in incoming) {
                val invoice = rawSale.invoiceNo.trim()
                if (invoice.isBlank()) continue
                if (dao.getSaleByInvoiceNo(invoice) != null) {
                    alreadySynced++
                    continue
                }

                // Resolve collision-free queueNumber on the same calendar day
                val (dayStart, dayEnd) = dayBoundsFor(rawSale.timestamp)
                val usedToday = dao.getSalesInRange(dayStart, dayEnd)
                    .map { it.queueNumber.trim().uppercase(Locale.US) }
                    .toHashSet()
                val saleDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(rawSale.timestamp))
                val candidateQueue = rawSale.queueNumber.trim()
                val resolvedQueue = if (candidateQueue.isNotBlank() && candidateQueue.uppercase(Locale.US) !in usedToday) {
                    val suffix = parseQueueNumSuffix(candidateQueue)
                    if (saleDateStr == todayStr && suffix != null && suffix > currentSettings.currentQueueNumber) {
                        currentSettings = currentSettings.copy(lastQueueDate = todayStr, currentQueueNumber = suffix)
                        dao.insertStoreSettings(currentSettings)
                    }
                    candidateQueue
                } else {
                    val baseNum = if (saleDateStr == todayStr) {
                        if (currentSettings.autoResetQueueDaily && currentSettings.lastQueueDate != todayStr) 1
                        else currentSettings.currentQueueNumber + 1
                    } else {
                        usedToday.size + 1
                    }
                    var nextNum = baseNum
                    var label = formatQueueLabel(currentSettings.queuePrefix, nextNum)
                    while (label.uppercase(Locale.US) in usedToday) {
                        nextNum++
                        label = formatQueueLabel(currentSettings.queuePrefix, nextNum)
                    }
                    if (saleDateStr == todayStr) {
                        currentSettings = currentSettings.copy(lastQueueDate = todayStr, currentQueueNumber = nextNum)
                        dao.insertStoreSettings(currentSettings)
                    }
                    label
                }

                val insertedSaleId = dao.insertSale(
                    rawSale.copy(id = 0L, invoiceNo = invoice, queueNumber = resolvedQueue)
                )
                val mappedItems = rawItems.map { item ->
                    val allProductsSnapshot = dao.getAllProducts()
                    val matchedProduct = resolveProductForSyncedSaleItem(
                        products = allProductsSnapshot,
                        productId = item.productId,
                        barcode = item.barcode,
                        productName = item.productName
                    )
                    val resolvedProductId = matchedProduct?.id ?: item.productId
                    if (matchedProduct != null && item.qty > 0) {
                        val newStock = (matchedProduct.stock - item.qty).coerceAtLeast(0)
                        dao.updateProduct(matchedProduct.copy(stock = newStock))
                        dao.insertStockMovement(
                            StockMovementEntity(
                                productId = matchedProduct.id,
                                productName = matchedProduct.name,
                                type = "SALE",
                                qtyChange = -item.qty,
                                stockAfter = newStock,
                                note = "Sync LAN $invoice (Antrian $resolvedQueue • ${rawSale.operatorName})",
                                timestamp = rawSale.timestamp
                            )
                        )
                    }
                    item.copy(id = 0L, saleId = insertedSaleId, productId = resolvedProductId)
                }
                if (mappedItems.isNotEmpty()) {
                    dao.insertSaleItems(mappedItems)
                }

                val appliedCash = (rawSale.paidAmount - rawSale.changeAmount).coerceIn(0L, rawSale.total)
                if (appliedCash > 0L) {
                    val box = dao.getCashboxById(rawSale.cashboxId) ?: dao.getAllCashboxes().firstOrNull()
                    if (box != null) {
                        dao.updateCashbox(box.copy(balance = box.balance + appliedCash))
                        dao.insertCashFlow(
                            CashFlowEntity(
                                cashboxId = box.id,
                                cashboxName = box.name,
                                type = "IN",
                                category = "PENJUALAN",
                                amount = appliedCash,
                                description = "Sync LAN $invoice - ${rawSale.customerName}",
                                referenceNo = invoice,
                                operatorName = rawSale.operatorName,
                                timestamp = rawSale.timestamp
                            )
                        )
                    }
                }

                if (appliedCash < rawSale.total) {
                    val due = rawSale.timestamp + 7L * 24L * 60L * 60L * 1000L
                    dao.insertDebtReceivable(
                        DebtReceivableEntity(
                            type = "PIUTANG",
                            partnerId = rawSale.customerId,
                            partnerName = rawSale.customerName,
                            partnerPhone = rawSale.customerPhone,
                            refInvoiceNo = invoice,
                            totalAmount = rawSale.total,
                            paidAmount = appliedCash,
                            dueDate = due,
                            status = if (appliedCash > 0L) "CICILAN" else "BELUM_LUNAS",
                            notes = "Sync LAN Tempo $invoice",
                            timestamp = rawSale.timestamp
                        )
                    )
                }

                imported++
            }

            LanSalesImportResult(importedCount = imported, alreadySyncedCount = alreadySynced)
        }
    }

    suspend fun getAllSalesWithItems(): List<Pair<SaleEntity, List<SaleItemEntity>>> {
        val allSales = dao.getAllSales()
        return allSales.map { s -> s to dao.getSaleItemsBySaleId(s.id) }
    }

    suspend fun exportFullLanState(): LanFullStateSnapshot = db.withTransaction {
        LanFullStateSnapshot(
            categories = dao.getAllCategories(),
            priceLevels = dao.getAllPriceLevels(),
            productPrices = dao.getAllProductPrices(),
            products = dao.getAllProducts(),
            discountPackages = dao.getAllDiscountPackages(),
            stockMovements = dao.getAllStockMovements(),
            customers = dao.getAllCustomers(),
            suppliers = dao.getAllSuppliers(),
            operators = dao.getAllOperators(),
            cashboxes = dao.getAllCashboxes(),
            cashFlows = dao.getAllCashFlows(),
            sales = dao.getAllSales(),
            saleItems = dao.getAllSaleItems(),
            purchases = dao.getAllPurchases(),
            purchaseItems = dao.getAllPurchaseItems(),
            returns = dao.getAllReturns(),
            debtsReceivables = dao.getAllDebtsReceivables(),
            storeSettings = dao.getStoreSettings()
        )
    }

    suspend fun applyFullLanStateFromServer(snapshot: LanFullStateSnapshot) = db.withTransaction {
        dao.clearSaleItems()
        dao.clearSales()
        dao.clearPurchaseItems()
        dao.clearPurchases()
        dao.clearReturns()
        dao.clearCashFlows()
        dao.clearDebtsReceivables()
        dao.clearStockMovements()
        dao.clearProductPrices()
        dao.clearProducts()
        dao.clearCategories()
        dao.clearDiscountPackages()
        dao.clearPriceLevels()
        dao.clearCustomers()
        dao.clearSuppliers()
        dao.clearCashboxes()
        dao.clearOperators()

        if (snapshot.categories.isNotEmpty()) dao.insertCategories(snapshot.categories)
        if (snapshot.priceLevels.isNotEmpty()) dao.insertPriceLevels(snapshot.priceLevels)
        if (snapshot.productPrices.isNotEmpty()) dao.insertProductPrices(snapshot.productPrices)
        if (snapshot.products.isNotEmpty()) dao.insertProducts(snapshot.products)
        if (snapshot.discountPackages.isNotEmpty()) dao.insertDiscountPackages(snapshot.discountPackages)
        if (snapshot.stockMovements.isNotEmpty()) dao.insertStockMovements(snapshot.stockMovements)
        if (snapshot.customers.isNotEmpty()) dao.insertCustomers(snapshot.customers)
        if (snapshot.suppliers.isNotEmpty()) dao.insertSuppliers(snapshot.suppliers)
        if (snapshot.operators.isNotEmpty()) dao.insertOperators(snapshot.operators)
        if (snapshot.cashboxes.isNotEmpty()) dao.insertCashboxes(snapshot.cashboxes)
        if (snapshot.cashFlows.isNotEmpty()) dao.insertCashFlows(snapshot.cashFlows)
        if (snapshot.sales.isNotEmpty()) dao.insertSales(snapshot.sales)
        if (snapshot.saleItems.isNotEmpty()) dao.insertSaleItems(snapshot.saleItems)
        if (snapshot.purchases.isNotEmpty()) dao.insertPurchases(snapshot.purchases)
        if (snapshot.purchaseItems.isNotEmpty()) dao.insertPurchaseItems(snapshot.purchaseItems)
        if (snapshot.returns.isNotEmpty()) dao.insertReturns(snapshot.returns)
        if (snapshot.debtsReceivables.isNotEmpty()) dao.insertDebtsReceivables(snapshot.debtsReceivables)

        snapshot.storeSettings?.let { incoming ->
            val local = dao.getStoreSettings() ?: StoreSettingsEntity()
            val validOperatorId = if (snapshot.operators.any { it.id == local.currentOperatorId && it.isActive }) {
                local.currentOperatorId
            } else {
                0L
            }
            dao.insertStoreSettings(
                incoming.copy(
                    id = 1,
                    currentOperatorId = validOperatorId,
                    storeLogoPath = local.storeLogoPath,
                    receiptLogoPath = local.receiptLogoPath,
                    signaturePath = local.signaturePath,
                    printerName = local.printerName,
                    printerAddress = local.printerAddress,
                    paperWidthMm = local.paperWidthMm,
                    autoPrintReceipt = local.autoPrintReceipt,
                    themeMode = local.themeMode,
                    posLayoutMode = local.posLayoutMode,
                    compactMode = local.compactMode
                )
            )
        }
    }

    suspend fun applyFullPythonAnywhereSnapshotInPlace(snapshot: LanFullStateSnapshot) = db.withTransaction {
        dao.clearSaleItems()
        dao.clearSales()
        dao.clearPurchaseItems()
        dao.clearPurchases()
        dao.clearReturns()
        dao.clearCashFlows()
        dao.clearDebtsReceivables()
        dao.clearStockMovements()
        dao.clearProductPrices()
        dao.clearProducts()
        dao.clearCategories()
        dao.clearDiscountPackages()
        dao.clearPriceLevels()
        dao.clearCustomers()
        dao.clearSuppliers()
        dao.clearCashboxes()
        dao.clearOperators()

        if (snapshot.categories.isNotEmpty()) dao.insertCategories(snapshot.categories)
        if (snapshot.priceLevels.isNotEmpty()) dao.insertPriceLevels(snapshot.priceLevels)
        if (snapshot.productPrices.isNotEmpty()) dao.insertProductPrices(snapshot.productPrices)
        if (snapshot.products.isNotEmpty()) dao.insertProducts(snapshot.products)
        if (snapshot.discountPackages.isNotEmpty()) dao.insertDiscountPackages(snapshot.discountPackages)
        if (snapshot.stockMovements.isNotEmpty()) dao.insertStockMovements(snapshot.stockMovements)
        if (snapshot.customers.isNotEmpty()) dao.insertCustomers(snapshot.customers)
        if (snapshot.suppliers.isNotEmpty()) dao.insertSuppliers(snapshot.suppliers)
        if (snapshot.operators.isNotEmpty()) dao.insertOperators(snapshot.operators)
        if (snapshot.cashboxes.isNotEmpty()) dao.insertCashboxes(snapshot.cashboxes)
        if (snapshot.cashFlows.isNotEmpty()) dao.insertCashFlows(snapshot.cashFlows)
        if (snapshot.sales.isNotEmpty()) dao.insertSales(snapshot.sales)
        if (snapshot.saleItems.isNotEmpty()) dao.insertSaleItems(snapshot.saleItems)
        if (snapshot.purchases.isNotEmpty()) dao.insertPurchases(snapshot.purchases)
        if (snapshot.purchaseItems.isNotEmpty()) dao.insertPurchaseItems(snapshot.purchaseItems)
        if (snapshot.returns.isNotEmpty()) dao.insertReturns(snapshot.returns)
        if (snapshot.debtsReceivables.isNotEmpty()) dao.insertDebtsReceivables(snapshot.debtsReceivables)

        snapshot.storeSettings?.let { incoming ->
            val local = dao.getStoreSettings() ?: StoreSettingsEntity()
            val validOperatorId = when {
                local.currentOperatorId != 0L && snapshot.operators.any { it.id == local.currentOperatorId && it.isActive } ->
                    local.currentOperatorId
                incoming.currentOperatorId != 0L && snapshot.operators.any { it.id == incoming.currentOperatorId && it.isActive } ->
                    incoming.currentOperatorId
                else -> 0L
            }
            val resolvedPrinterName = incoming.printerName.ifBlank { local.printerName }
            val resolvedPrinterAddr = incoming.printerAddress.ifBlank { local.printerAddress }
            val resolvedStoreLogo = incoming.storeLogoPath.takeIf { it.isNotBlank() && java.io.File(it).exists() }
                ?: local.storeLogoPath
            val resolvedReceiptLogo = incoming.receiptLogoPath.takeIf { it.isNotBlank() && java.io.File(it).exists() }
                ?: local.receiptLogoPath
            val resolvedSignature = incoming.signaturePath.takeIf { it.isNotBlank() && java.io.File(it).exists() }
                ?: local.signaturePath

            dao.insertStoreSettings(
                incoming.copy(
                    id = 1,
                    currentOperatorId = validOperatorId,
                    storeLogoPath = resolvedStoreLogo,
                    receiptLogoPath = resolvedReceiptLogo,
                    signaturePath = resolvedSignature,
                    printerName = resolvedPrinterName,
                    printerAddress = resolvedPrinterAddr
                )
            )
        }
    }

    suspend fun applyPartialLanSyncFromClient(
        changedTables: Set<String>,
        snapshot: LanFullStateSnapshot
    ) = queueMutex.withLock {
        db.withTransaction {
        if ("categories" in changedTables) {
            dao.clearCategories()
            if (snapshot.categories.isNotEmpty()) dao.insertCategories(snapshot.categories)
        }
        if ("price_levels" in changedTables) {
            dao.clearPriceLevels()
            if (snapshot.priceLevels.isNotEmpty()) dao.insertPriceLevels(snapshot.priceLevels)
        }
        if ("product_prices" in changedTables) {
            dao.clearProductPrices()
            if (snapshot.productPrices.isNotEmpty()) dao.insertProductPrices(snapshot.productPrices)
        }
        if ("products" in changedTables) {
            dao.clearProducts()
            if (snapshot.products.isNotEmpty()) dao.insertProducts(snapshot.products)
        }
        if ("discount_packages" in changedTables) {
            dao.clearDiscountPackages()
            if (snapshot.discountPackages.isNotEmpty()) dao.insertDiscountPackages(snapshot.discountPackages)
        }
        if ("customers" in changedTables) {
            dao.clearCustomers()
            if (snapshot.customers.isNotEmpty()) dao.insertCustomers(snapshot.customers)
        }
        if ("suppliers" in changedTables) {
            dao.clearSuppliers()
            if (snapshot.suppliers.isNotEmpty()) dao.insertSuppliers(snapshot.suppliers)
        }
        if ("operators" in changedTables) {
            dao.clearOperators()
            if (snapshot.operators.isNotEmpty()) dao.insertOperators(snapshot.operators)
        }
        if ("cashboxes" in changedTables) {
            dao.clearCashboxes()
            if (snapshot.cashboxes.isNotEmpty()) dao.insertCashboxes(snapshot.cashboxes)
        }
        if ("debts_receivables" in changedTables) {
            dao.clearDebtsReceivables()
            if (snapshot.debtsReceivables.isNotEmpty()) dao.insertDebtsReceivables(snapshot.debtsReceivables)
        }
        if ("stock_movements" in changedTables) {
            val existingKeys = dao.getAllStockMovements().map { "${it.timestamp}|${it.productId}|${it.type}|${it.qtyChange}" }.toHashSet()
            val toInsert = snapshot.stockMovements.filter {
                "${it.timestamp}|${it.productId}|${it.type}|${it.qtyChange}" !in existingKeys
            }.map { it.copy(id = 0L) }
            if (toInsert.isNotEmpty()) dao.insertStockMovements(toInsert)
        }
        if ("cash_flows" in changedTables) {
            val existingKeys = dao.getAllCashFlows().map { "${it.timestamp}|${it.cashboxId}|${it.type}|${it.amount}|${it.referenceNo}" }.toHashSet()
            val toInsert = snapshot.cashFlows.filter {
                "${it.timestamp}|${it.cashboxId}|${it.type}|${it.amount}|${it.referenceNo}" !in existingKeys
            }.map { it.copy(id = 0L) }
            if (toInsert.isNotEmpty()) dao.insertCashFlows(toInsert)
        }
        if ("sales" in changedTables || "sale_items" in changedTables) {
            val itemsBySaleId = snapshot.saleItems.groupBy { it.saleId }
            for (sale in snapshot.sales) {
                val existing = dao.getSaleByInvoiceNo(sale.invoiceNo)
                if (existing == null) {
                    val (dayStart, dayEnd) = dayBoundsFor(sale.timestamp)
                    val usedToday = dao.getSalesInRange(dayStart, dayEnd)
                        .map { it.queueNumber.trim().uppercase(Locale.US) }
                        .toSet()
                    val candidateQueue = sale.queueNumber.trim()
                    val settingsNow = dao.getStoreSettings() ?: StoreSettingsEntity()
                    val resolvedQueue = if (candidateQueue.isNotBlank() && candidateQueue.uppercase(Locale.US) !in usedToday) {
                        candidateQueue
                    } else {
                        var nextNum = settingsNow.currentQueueNumber + 1
                        var label = formatQueueLabel(settingsNow.queuePrefix, nextNum)
                        while (label.uppercase(Locale.US) in usedToday) {
                            nextNum++
                            label = formatQueueLabel(settingsNow.queuePrefix, nextNum)
                        }
                        dao.insertStoreSettings(settingsNow.copy(currentQueueNumber = nextNum))
                        label
                    }
                    val newSaleId = dao.insertSale(sale.copy(id = 0L, queueNumber = resolvedQueue))
                    val items = itemsBySaleId[sale.id].orEmpty().map { it.copy(id = 0L, saleId = newSaleId) }
                    if (items.isNotEmpty()) dao.insertSaleItems(items)
                } else {
                    if (existing.status != sale.status) {
                        dao.updateSale(existing.copy(status = sale.status))
                    }
                    val existingItems = dao.getSaleItemsBySaleId(existing.id)
                    val incomingItems = itemsBySaleId[sale.id].orEmpty()
                    existingItems.forEachIndexed { idx, exItem ->
                        val matchedIn = incomingItems.firstOrNull {
                            (it.barcode.isNotBlank() && it.barcode.equals(exItem.barcode, ignoreCase = true)) ||
                                it.productName.equals(exItem.productName, ignoreCase = true)
                        } ?: incomingItems.getOrNull(idx)
                        if (matchedIn != null && matchedIn.returnedQty != exItem.returnedQty) {
                            dao.updateSaleItem(exItem.copy(returnedQty = matchedIn.returnedQty))
                        }
                    }
                }
            }
        }
        if ("purchases" in changedTables || "purchase_items" in changedTables) {
            val itemsByPurchaseId = snapshot.purchaseItems.groupBy { it.purchaseId }
            for (purchase in snapshot.purchases) {
                val existing = dao.getPurchaseByInvoiceNo(purchase.invoiceNo)
                if (existing == null) {
                    val newPid = dao.insertPurchase(purchase.copy(id = 0L))
                    val items = itemsByPurchaseId[purchase.id].orEmpty().map { it.copy(id = 0L, purchaseId = newPid) }
                    if (items.isNotEmpty()) dao.insertPurchaseItems(items)
                } else if (existing.status != purchase.status) {
                    dao.updatePurchase(existing.copy(status = purchase.status))
                }
            }
        }
        if ("returns" in changedTables) {
            val existingNos = dao.getAllReturns().map { it.returnNo }.toHashSet()
            val toInsert = snapshot.returns.filter { it.returnNo !in existingNos }.map { it.copy(id = 0L) }
            if (toInsert.isNotEmpty()) dao.insertReturns(toInsert)
        }
        if ("store_settings" in changedTables && snapshot.storeSettings != null) {
            val local = dao.getStoreSettings() ?: StoreSettingsEntity()
            val incoming = snapshot.storeSettings
            val preservedQueueNum = if (local.lastQueueDate == incoming.lastQueueDate) {
                maxOf(local.currentQueueNumber, incoming.currentQueueNumber)
            } else if (local.lastQueueDate > incoming.lastQueueDate) {
                local.currentQueueNumber
            } else {
                incoming.currentQueueNumber
            }
            val preservedQueueDate = maxOf(local.lastQueueDate, incoming.lastQueueDate)
            dao.insertStoreSettings(
                incoming.copy(
                    id = 1,
                    currentQueueNumber = preservedQueueNum,
                    lastQueueDate = preservedQueueDate,
                    currentOperatorId = local.currentOperatorId,
                    storeLogoPath = local.storeLogoPath,
                    receiptLogoPath = local.receiptLogoPath,
                    signaturePath = local.signaturePath,
                    printerName = local.printerName,
                    printerAddress = local.printerAddress,
                    paperWidthMm = local.paperWidthMm,
                    autoPrintReceipt = local.autoPrintReceipt,
                    themeMode = local.themeMode,
                    posLayoutMode = local.posLayoutMode,
                    compactMode = local.compactMode
                )
            )
        }
        }
    }

    companion object {
        fun resolveProductForSyncedSaleItem(
            products: List<ProductEntity>,
            productId: Long,
            barcode: String,
            productName: String
        ): ProductEntity? {
            val cleanBarcode = barcode.trim()
            val cleanName = productName.trim()
            val byId = if (productId > 0L) products.firstOrNull { it.id == productId } else null
            if (byId != null && (
                    cleanBarcode.isBlank() ||
                        byId.barcode.trim().equals(cleanBarcode, ignoreCase = true) ||
                        byId.name.trim().equals(cleanName, ignoreCase = true)
                    )
            ) {
                return byId
            }
            if (cleanBarcode.isNotBlank()) {
                val byBarcode = products.firstOrNull { it.barcode.trim().equals(cleanBarcode, ignoreCase = true) }
                if (byBarcode != null) return byBarcode
            }
            if (cleanName.isNotBlank()) {
                val byName = products.firstOrNull { it.name.trim().equals(cleanName, ignoreCase = true) }
                if (byName != null) return byName
            }
            return byId
        }

        fun formatQueueLabelStatic(prefix: String, num: Int): String {
            val p = prefix.ifBlank { "A" }.trim()
            return "$p-${num.toString().padStart(3, '0')}"
        }

        fun resolveCollisionFreeQueueLabel(
            candidateQueue: String,
            usedLabelsUpper: Set<String>,
            currentCounter: Int,
            queuePrefix: String = "A"
        ): Pair<String, Int> {
            val cleanCandidate = candidateQueue.trim()
            if (cleanCandidate.isNotBlank() && cleanCandidate.uppercase(Locale.US) !in usedLabelsUpper) {
                val suffix = cleanCandidate.substringAfterLast('-', cleanCandidate)
                    .filter { it.isDigit() }
                    .toIntOrNull()
                val nextCounter = if (suffix != null) maxOf(currentCounter, suffix) else currentCounter
                return cleanCandidate to nextCounter
            }
            var nextNum = currentCounter + 1
            var label = formatQueueLabelStatic(queuePrefix, nextNum)
            while (label.uppercase(Locale.US) in usedLabelsUpper) {
                nextNum++
                label = formatQueueLabelStatic(queuePrefix, nextNum)
            }
            return label to nextNum
        }

        fun validateSaleReturnStock(
            lines: List<Pair<SaleItemEntity, Int>>,
            productsById: Map<Long, ProductEntity>
        ): String? {
            if (lines.isEmpty()) return "Pilih minimal 1 item untuk diretur"
            val neededByProduct = linkedMapOf<Long, Pair<String, Int>>()
            lines.forEach { (item, qty) ->
                if (qty > 0) {
                    val prev = neededByProduct[item.productId]
                    val nextQty = (prev?.second ?: 0) + qty
                    neededByProduct[item.productId] = (prev?.first ?: item.productName) to nextQty
                }
            }
            neededByProduct.forEach { (productId, nameAndQty) ->
                val (fallbackName, neededQty) = nameAndQty
                val prod = productsById[productId]
                    ?: return "Produk '$fallbackName' tidak ditemukan di inventori"
                if (prod.stock < neededQty) {
                    return "Stok '${prod.name}' tidak mencukupi (tersedia: ${prod.stock}, retur: $neededQty)"
                }
            }
            return null
        }
    }
}
