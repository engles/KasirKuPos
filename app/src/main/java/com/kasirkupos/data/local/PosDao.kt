package com.kasirkupos.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PosDao {

    // Categories
    @Query("SELECT * FROM categories ORDER BY name ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY name ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Delete
    suspend fun deleteCategory(category: CategoryEntity)

    // Price Levels & Product Custom Prices
    @Query("SELECT * FROM price_levels ORDER BY id ASC")
    fun observePriceLevels(): Flow<List<PriceLevelEntity>>

    @Query("SELECT * FROM price_levels ORDER BY id ASC")
    suspend fun getAllPriceLevels(): List<PriceLevelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPriceLevel(level: PriceLevelEntity): Long

    @Delete
    suspend fun deletePriceLevel(level: PriceLevelEntity)

    @Query("SELECT * FROM product_prices")
    fun observeProductPrices(): Flow<List<ProductPriceEntity>>

    @Query("SELECT * FROM product_prices WHERE productId = :productId AND priceLevelId = :priceLevelId LIMIT 1")
    suspend fun getCustomProductPrice(productId: Long, priceLevelId: Long): ProductPriceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProductPrice(price: ProductPriceEntity): Long

    @Query("DELETE FROM product_prices WHERE productId = :productId AND priceLevelId = :priceLevelId")
    suspend fun deleteCustomProductPrice(productId: Long, priceLevelId: Long)

    // Products
    @Query("SELECT * FROM products ORDER BY name ASC")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY name ASC")
    suspend fun getAllProducts(): List<ProductEntity>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun getProductByBarcode(barcode: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: ProductEntity): Long

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Delete
    suspend fun deleteProduct(product: ProductEntity)

    // Discount Packages
    @Query("SELECT * FROM discount_packages ORDER BY id DESC")
    fun observeDiscountPackages(): Flow<List<DiscountPackageEntity>>

    @Query("SELECT * FROM discount_packages ORDER BY id DESC")
    suspend fun getAllDiscountPackages(): List<DiscountPackageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDiscountPackage(pkg: DiscountPackageEntity): Long

    @Delete
    suspend fun deleteDiscountPackage(pkg: DiscountPackageEntity)

    // Stock Movements
    @Query("SELECT * FROM stock_movements ORDER BY timestamp DESC")
    fun observeStockMovements(): Flow<List<StockMovementEntity>>

    @Insert
    suspend fun insertStockMovement(movement: StockMovementEntity): Long

    // Customers
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun observeCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomers(): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: CustomerEntity): Long

    @Delete
    suspend fun deleteCustomer(customer: CustomerEntity)

    // Suppliers
    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    fun observeSuppliers(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    suspend fun getAllSuppliers(): List<SupplierEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSupplier(supplier: SupplierEntity): Long

    @Delete
    suspend fun deleteSupplier(supplier: SupplierEntity)

    // Operators
    @Query("SELECT * FROM operators ORDER BY id ASC")
    fun observeOperators(): Flow<List<OperatorEntity>>

    @Query("SELECT * FROM operators ORDER BY id ASC")
    suspend fun getAllOperators(): List<OperatorEntity>

    @Query("SELECT * FROM operators WHERE id = :id LIMIT 1")
    suspend fun getOperatorById(id: Long): OperatorEntity?

    @Query("SELECT * FROM operators WHERE username = :username AND pin = :pin AND isActive = 1 LIMIT 1")
    suspend fun authenticateOperator(username: String, pin: String): OperatorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOperator(operator: OperatorEntity): Long

    @Delete
    suspend fun deleteOperator(operator: OperatorEntity)

    // Cashboxes & Cash Flows
    @Query("SELECT * FROM cashboxes ORDER BY id ASC")
    fun observeCashboxes(): Flow<List<CashboxEntity>>

    @Query("SELECT * FROM cashboxes ORDER BY id ASC")
    suspend fun getAllCashboxes(): List<CashboxEntity>

    @Query("SELECT * FROM cashboxes WHERE id = :id LIMIT 1")
    suspend fun getCashboxById(id: Long): CashboxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCashbox(cashbox: CashboxEntity): Long

    @Update
    suspend fun updateCashbox(cashbox: CashboxEntity)

    @Delete
    suspend fun deleteCashbox(cashbox: CashboxEntity)

    @Query("SELECT * FROM cash_flows ORDER BY timestamp DESC")
    fun observeCashFlows(): Flow<List<CashFlowEntity>>

    @Query("SELECT * FROM cash_flows ORDER BY timestamp DESC")
    suspend fun getAllCashFlows(): List<CashFlowEntity>

    @Insert
    suspend fun insertCashFlow(cashFlow: CashFlowEntity): Long

    // Sales & Sale Items
    @Query("SELECT * FROM sales ORDER BY timestamp DESC")
    fun observeSales(): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales ORDER BY timestamp DESC")
    suspend fun getAllSales(): List<SaleEntity>

    @Query("SELECT * FROM sales WHERE id = :id LIMIT 1")
    suspend fun getSaleById(id: Long): SaleEntity?

    @Query("SELECT * FROM sales WHERE invoiceNo = :invoiceNo LIMIT 1")
    suspend fun getSaleByInvoiceNo(invoiceNo: String): SaleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSale(sale: SaleEntity): Long

    @Update
    suspend fun updateSale(sale: SaleEntity)

    @Query("SELECT * FROM sale_items ORDER BY id ASC")
    fun observeAllSaleItems(): Flow<List<SaleItemEntity>>

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    suspend fun getSaleItemsBySaleId(saleId: Long): List<SaleItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSaleItems(items: List<SaleItemEntity>)

    @Update
    suspend fun updateSaleItem(item: SaleItemEntity)

    // Purchases & Purchase Items
    @Query("SELECT * FROM purchases ORDER BY timestamp DESC")
    fun observePurchases(): Flow<List<PurchaseEntity>>

    @Query("SELECT * FROM purchases ORDER BY timestamp DESC")
    suspend fun getAllPurchases(): List<PurchaseEntity>

    @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1")
    suspend fun getPurchaseById(id: Long): PurchaseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchase(purchase: PurchaseEntity): Long

    @Update
    suspend fun updatePurchase(purchase: PurchaseEntity)

    @Query("SELECT * FROM purchase_items ORDER BY id ASC")
    fun observeAllPurchaseItems(): Flow<List<PurchaseItemEntity>>

    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun getPurchaseItemsByPurchaseId(purchaseId: Long): List<PurchaseItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseItems(items: List<PurchaseItemEntity>)

    @Update
    suspend fun updatePurchaseItem(item: PurchaseItemEntity)

    // Returns
    @Query("SELECT * FROM returns ORDER BY timestamp DESC")
    fun observeReturns(): Flow<List<ReturnRecordEntity>>

    @Insert
    suspend fun insertReturn(record: ReturnRecordEntity): Long

    // Debts & Receivables
    @Query("SELECT * FROM debts_receivables ORDER BY timestamp DESC")
    fun observeDebtsReceivables(): Flow<List<DebtReceivableEntity>>

    @Query("SELECT * FROM debts_receivables ORDER BY timestamp DESC")
    suspend fun getAllDebtsReceivables(): List<DebtReceivableEntity>

    @Query("SELECT * FROM debts_receivables WHERE id = :id LIMIT 1")
    suspend fun getDebtReceivableById(id: Long): DebtReceivableEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDebtReceivable(record: DebtReceivableEntity): Long

    @Update
    suspend fun updateDebtReceivable(record: DebtReceivableEntity)

    @Delete
    suspend fun deleteDebtReceivable(record: DebtReceivableEntity)

    // Store Settings
    @Query("SELECT * FROM store_settings WHERE id = 1 LIMIT 1")
    fun observeStoreSettings(): Flow<StoreSettingsEntity?>

    @Query("SELECT * FROM store_settings WHERE id = 1 LIMIT 1")
    suspend fun getStoreSettings(): StoreSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStoreSettings(settings: StoreSettingsEntity)

    // Clear transactional / all data for Reset Data
    @Query("DELETE FROM sale_items")
    suspend fun clearSaleItems()

    @Query("DELETE FROM sales")
    suspend fun clearSales()

    @Query("DELETE FROM purchase_items")
    suspend fun clearPurchaseItems()

    @Query("DELETE FROM purchases")
    suspend fun clearPurchases()

    @Query("DELETE FROM returns")
    suspend fun clearReturns()

    @Query("DELETE FROM cash_flows")
    suspend fun clearCashFlows()

    @Query("DELETE FROM debts_receivables")
    suspend fun clearDebtsReceivables()

    @Query("DELETE FROM stock_movements")
    suspend fun clearStockMovements()

    @Query("DELETE FROM products")
    suspend fun clearProducts()

    @Query("DELETE FROM product_prices")
    suspend fun clearProductPrices()

    @Query("DELETE FROM categories")
    suspend fun clearCategories()

    @Query("DELETE FROM discount_packages")
    suspend fun clearDiscountPackages()

    @Query("DELETE FROM price_levels")
    suspend fun clearPriceLevels()

    @Query("DELETE FROM customers")
    suspend fun clearCustomers()

    @Query("DELETE FROM suppliers")
    suspend fun clearSuppliers()

    @Query("DELETE FROM cashboxes")
    suspend fun clearCashboxes()

    @Query("DELETE FROM operators")
    suspend fun clearOperators()
}
