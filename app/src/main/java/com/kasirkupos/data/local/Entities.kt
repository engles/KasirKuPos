package com.kasirkupos.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String = "#0B6E4F"
)

@Entity(tableName = "price_levels")
data class PriceLevelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val discountPercent: Double = 0.0,
    val description: String = ""
)

@Entity(tableName = "product_prices")
data class ProductPriceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val priceLevelId: Long,
    val customPrice: Long
)

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val barcode: String,
    val sku: String,
    val name: String,
    val categoryId: Long,
    val buyPrice: Long,
    val sellPrice: Long,
    val stock: Int,
    val minStock: Int = 5,
    val unit: String = "Pcs",
    val colorTag: String = "#0B6E4F",
    val isActive: Boolean = true
)

@Entity(tableName = "discount_packages")
data class DiscountPackageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val discountType: String = "PERCENT", // PERCENT or FIXED
    val discountValue: Double = 0.0,
    val minQty: Int = 1,
    val minTotal: Long = 0,
    val isActive: Boolean = true
)

@Entity(tableName = "stock_movements")
data class StockMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val productName: String,
    val type: String, // IN, OUT, ADJUST, SALE, SALE_RETURN, PURCHASE, PURCHASE_RETURN
    val qtyChange: Int,
    val stockAfter: Int,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "customers")
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val priceLevelId: Long = 1L,
    val notes: String = ""
)

@Entity(tableName = "suppliers")
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val company: String = "",
    val notes: String = ""
)

@Entity(tableName = "operators")
data class OperatorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val username: String,
    val pin: String,
    val role: String = "KASIR", // OWNER, ADMIN, KASIR
    val isActive: Boolean = true
)

@Entity(tableName = "cashboxes")
data class CashboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String = "TUNAI", // TUNAI, BANK, EWALLET
    val balance: Long = 0L,
    val accountNumber: String = ""
)

@Entity(tableName = "cash_flows")
data class CashFlowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cashboxId: Long,
    val cashboxName: String,
    val type: String, // IN, OUT, TRANSFER_IN, TRANSFER_OUT
    val category: String,
    val amount: Long,
    val description: String,
    val referenceNo: String = "",
    val operatorName: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "sales")
data class SaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNo: String,
    val queueNumber: String,
    val customerId: Long?,
    val customerName: String,
    val customerPhone: String = "",
    val priceLevelName: String = "Umum",
    val discountPackageName: String = "",
    val subtotal: Long,
    val discountAmount: Long,
    val taxAmount: Long,
    val total: Long,
    val paidAmount: Long,
    val changeAmount: Long,
    val paymentMethod: String, // TUNAI, QRIS, TRANSFER, TEMPO
    val cashboxId: Long,
    val operatorName: String,
    val status: String = "SELESAI", // SELESAI, TEMPO, RETUR_SEBAGIAN, RETUR_PENUH
    val notes: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "sale_items")
data class SaleItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val saleId: Long,
    val productId: Long,
    val productName: String,
    val barcode: String,
    val qty: Int,
    val returnedQty: Int = 0,
    val unitPrice: Long,
    val costPrice: Long,
    val subtotal: Long
)

@Entity(tableName = "purchases")
data class PurchaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNo: String,
    val supplierId: Long?,
    val supplierName: String,
    val total: Long,
    val paidAmount: Long,
    val paymentMethod: String, // TUNAI, TRANSFER, TEMPO
    val cashboxId: Long,
    val operatorName: String,
    val status: String = "SELESAI", // SELESAI, HUTANG, RETUR_SEBAGIAN
    val notes: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "purchase_items")
data class PurchaseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val purchaseId: Long,
    val productId: Long,
    val productName: String,
    val qty: Int,
    val returnedQty: Int = 0,
    val buyPrice: Long,
    val subtotal: Long
)

@Entity(tableName = "returns")
data class ReturnRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val returnNo: String,
    val type: String, // SALE_RETURN, PURCHASE_RETURN
    val refInvoiceNo: String,
    val refId: Long,
    val partnerName: String,
    val totalRefund: Long,
    val cashboxId: Long,
    val reason: String,
    val operatorName: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "debts_receivables")
data class DebtReceivableEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // HUTANG, PIUTANG
    val partnerId: Long?,
    val partnerName: String,
    val partnerPhone: String = "",
    val refInvoiceNo: String = "",
    val totalAmount: Long,
    val paidAmount: Long = 0L,
    val dueDate: Long = 0L,
    val status: String = "BELUM_LUNAS", // BELUM_LUNAS, CICILAN, LUNAS
    val notes: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "store_settings")
data class StoreSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val storeName: String = "Toko Berkah Nusantara",
    val tagline: String = "Belanja Hemat Setiap Hari",
    val phone: String = "081234567890",
    val email: String = "kasir@tokoberkah.id",
    val address: String = "Jl.Kasuari 8",
    val city: String = "Jember",
    val postalCode: String = "68117",
    val latitude: String = "",
    val longitude: String = "",
    val taxPercent: Double = 0.0,
    val queuePrefix: String = "A",
    val lastQueueDate: String = "",
    val currentQueueNumber: Int = 0,
    val autoResetQueueDaily: Boolean = true,
    val storeLogoPath: String = "",
    val receiptLogoPath: String = "",
    val signaturePath: String = "",
    val printerName: String = "",
    val printerAddress: String = "",
    val paperWidthMm: Int = 58,
    val autoPrintReceipt: Boolean = false,
    val receiptFooter: String = "Terima kasih telah berbelanja!\nBarang yang sudah dibeli tidak dapat ditukar kecuali syarat berlaku.",
    val themeMode: String = "SYSTEM", // SYSTEM, LIGHT, DARK
    val posLayoutMode: String = "GRID", // GRID, LIST
    val compactMode: Boolean = false,
    val visibleMenuKeys: String = "ALL",
    val ownerMenuKeys: String = "ALL",
    val adminMenuKeys: String = "ALL",
    val kasirMenuKeys: String = "penjualan,retur_penjualan,piutang,data_produk,data_stok,data_customer,cashbox,arus_uang,laporan_harian,laporan_penjualan,laporan_arus_kas,laporan_mutasi_stok,pengaturan_printer,pengaturan_mode,pengaturan_password,about",
    val termsText: String = "1. Simpan struk sebagai bukti transaksi resmi.\n2. Retur barang maksimal 3 hari dengan kondisi segel utuh.\n3. Pembayaran tempo wajib dilunasi sesuai jatuh tempo.",
    val uploadEndpointUrl: String = "",
    val currentOperatorId: Long = 0L
)
