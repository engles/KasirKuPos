package com.kasirkupos.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kasirkupos.data.local.*
import com.kasirkupos.data.repository.CartLineRequest
import com.kasirkupos.data.repository.PosRepository
import com.kasirkupos.data.repository.PurchaseLineRequest
import com.kasirkupos.data.repository.SaleReturnType
import com.kasirkupos.util.AuthPreferences
import com.kasirkupos.util.BluetoothPrinterDevice
import com.kasirkupos.util.BluetoothPrinterManager
import com.kasirkupos.util.DiscoveredLanServer
import com.kasirkupos.util.LanDeviceRole
import com.kasirkupos.util.LanServerPingSummary
import com.kasirkupos.util.LanServerRuntime
import com.kasirkupos.util.LanServerService
import com.kasirkupos.util.LanSyncConfig
import com.kasirkupos.util.LanSyncManager
import com.kasirkupos.util.LocalDatabaseSummary
import com.kasirkupos.util.LocalSqliteBackupManager
import com.kasirkupos.util.PythonAnywhereConfig
import com.kasirkupos.util.PythonAnywhereSqliteManager
import com.kasirkupos.util.RemoteTableSummary
import com.kasirkupos.util.SqliteQueryResult
import com.kasirkupos.util.StagedSqliteRestoreInfo
import androidx.room.InvalidationTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class CartItemUi(
    val product: ProductEntity,
    val qty: Int,
    val unitPrice: Long
) {
    val subtotal: Long get() = unitPrice * qty
}

data class ReceiptPreviewState(
    val sale: SaleEntity,
    val items: List<SaleItemEntity>
)

data class PythonAnywhereUiState(
    val config: PythonAnywhereConfig = PythonAnywhereConfig(),
    val isLoading: Boolean = false,
    val isAutoSyncing: Boolean = false,
    val statusMessage: String = "",
    val isError: Boolean = false,
    val remoteFileExists: Boolean? = null,
    val hasDownloadedPreview: Boolean = false,
    val previewSizeBytes: Long = 0L,
    val tables: List<RemoteTableSummary> = emptyList(),
    val selectedTable: String? = null,
    val queryResult: SqliteQueryResult? = null,
    val localTables: List<RemoteTableSummary> = emptyList()
)

data class LocalBackupUiState(
    val localSummary: LocalDatabaseSummary = LocalDatabaseSummary(),
    val isBusy: Boolean = false,
    val statusMessage: String = "",
    val isError: Boolean = false,
    val pendingRestoreInfo: StagedSqliteRestoreInfo? = null
)

data class LanSyncUiState(
    val config: LanSyncConfig = LanSyncConfig(),
    val isServerRunning: Boolean = false,
    val isRealtimeConnected: Boolean = false,
    val serverRevision: Long = 0L,
    val localIps: List<String> = emptyList(),
    val serverLogs: List<String> = emptyList(),
    val discoveredServers: List<DiscoveredLanServer> = emptyList(),
    val isScanning: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String = "",
    val isError: Boolean = false,
    val pingSummary: LanServerPingSummary? = null
)

class PosViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    val repo = PosRepository(db)

    val categories = repo.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val priceLevels = repo.priceLevels.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val productPrices = repo.productPrices.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val products = repo.products.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val discountPackages = repo.discountPackages.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val stockMovements = repo.stockMovements.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val customers = repo.customers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val suppliers = repo.suppliers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val operators = repo.operators.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val cashboxes = repo.cashboxes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val cashFlows = repo.cashFlows.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val sales = repo.sales.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val saleItems = repo.saleItems.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val purchases = repo.purchases.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val purchaseItems = repo.purchaseItems.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val returns = repo.returns.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val debtsReceivables = repo.debtsReceivables.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val storeSettings = repo.storeSettings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StoreSettingsEntity())

    val currentOperator: StateFlow<OperatorEntity?> = combine(operators, storeSettings) { ops, settings ->
        if (settings.currentOperatorId == 0L) null
        else ops.firstOrNull { it.id == settings.currentOperatorId && it.isActive }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // POS Cart State
    private val _cart = MutableStateFlow<List<CartItemUi>>(emptyList())
    val cart: StateFlow<List<CartItemUi>> = _cart.asStateFlow()

    private val _selectedCustomerId = MutableStateFlow<Long?>(1L)
    val selectedCustomerId: StateFlow<Long?> = _selectedCustomerId.asStateFlow()

    private val _selectedPriceLevelId = MutableStateFlow(1L)
    val selectedPriceLevelId: StateFlow<Long> = _selectedPriceLevelId.asStateFlow()

    private val _selectedDiscountPkgId = MutableStateFlow<Long?>(null)
    val selectedDiscountPkgId: StateFlow<Long?> = _selectedDiscountPkgId.asStateFlow()

    private val _manualDiscount = MutableStateFlow(0L)
    val manualDiscount: StateFlow<Long> = _manualDiscount.asStateFlow()

    // Purchase POS Cart State
    private val _purchaseCart = MutableStateFlow<List<CartItemUi>>(emptyList())
    val purchaseCart: StateFlow<List<CartItemUi>> = _purchaseCart.asStateFlow()

    private val _selectedSupplierId = MutableStateFlow<Long?>(null)
    val selectedSupplierId: StateFlow<Long?> = _selectedSupplierId.asStateFlow()

    private val _receiptPreview = MutableStateFlow<ReceiptPreviewState?>(null)
    val receiptPreview: StateFlow<ReceiptPreviewState?> = _receiptPreview.asStateFlow()

    private val _pairedPrinters = MutableStateFlow<List<BluetoothPrinterDevice>>(emptyList())
    val pairedPrinters: StateFlow<List<BluetoothPrinterDevice>> = _pairedPrinters.asStateFlow()

    private val _isPrinting = MutableStateFlow(false)
    val isPrinting: StateFlow<Boolean> = _isPrinting.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _autoLoginEnabled = MutableStateFlow(AuthPreferences.isAutoLoginEnabled(application))
    val autoLoginEnabled: StateFlow<Boolean> = _autoLoginEnabled.asStateFlow()

    private val _pythonAnywhereState = MutableStateFlow(PythonAnywhereUiState())
    val pythonAnywhereState: StateFlow<PythonAnywhereUiState> = _pythonAnywhereState.asStateFlow()

    private val _localBackupState = MutableStateFlow(LocalBackupUiState())
    val localBackupState: StateFlow<LocalBackupUiState> = _localBackupState.asStateFlow()

    private val _lanSyncState = MutableStateFlow(LanSyncUiState())
    val lanSyncState: StateFlow<LanSyncUiState> = _lanSyncState.asStateFlow()

    private var lanRealtimeJob: Job? = null
    private var pythonAnywhereAutoDownloadJob: Job? = null

    private val _restartAppRequired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val restartAppRequired: SharedFlow<Unit> = _restartAppRequired.asSharedFlow()

    private val syncMutex = Mutex()
    private val autoUploadSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val lanChangeSignals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val pendingLanTablesLock = Any()
    private val pendingLanTables = LinkedHashSet<String>()
    private val checkoutInProgressCount = java.util.concurrent.atomic.AtomicInteger(0)
    private val serverSyncSuppressionCount = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile
    private var localMutationSeq: Long = 0L
    @Volatile
    private var lastKnownServerRevision: Long = 0L
    @Volatile
    private var suppressAutoUpload: Boolean = true
    @Volatile
    private var suppressObserverUntilMs: Long = 0L
    @Volatile
    private var suppressLanTableSyncUntilMs: Long = 0L
    @Volatile
    private var suppressSaleTablesUntilMs: Long = 0L
    private val checkoutMutex = Mutex()

    private val saleTransactionTables = setOf(
        "products", "stock_movements", "sales", "sale_items",
        "cashboxes", "cash_flows", "debts_receivables", "store_settings"
    )

    private val dbInvalidationObserver = object : InvalidationTracker.Observer(
        "categories", "price_levels", "product_prices", "products",
        "discount_packages", "stock_movements", "customers", "suppliers",
        "operators", "cashboxes", "cash_flows", "sales", "sale_items",
        "purchases", "purchase_items", "returns", "debts_receivables", "store_settings"
    ) {
        override fun onInvalidated(tables: Set<String>) {
            val now = System.currentTimeMillis()
            if (!suppressAutoUpload &&
                serverSyncSuppressionCount.get() == 0 &&
                !LanServerRuntime.isSuppressionActive() &&
                now >= suppressObserverUntilMs &&
                _isInitialized.value
            ) {
                if (now >= suppressLanTableSyncUntilMs) {
                    val relevantTables = if (now < suppressSaleTablesUntilMs) {
                        tables.filterNot { it in saleTransactionTables }
                    } else {
                        tables
                    }
                    if (relevantTables.isNotEmpty()) {
                        synchronized(pendingLanTablesLock) {
                            pendingLanTables.addAll(relevantTables)
                        }
                        localMutationSeq++
                        lanChangeSignals.tryEmit(Unit)
                    }
                }
                autoUploadSignals.tryEmit(Unit)
            }
        }
    }

    init {
        viewModelScope.launch {
            suppressAutoUpload = true
            repo.seedIfNeeded()
            loadInitialPythonAnywhereState()
            loadInitialLanSyncState()
            val ctx = getApplication<Application>()

            val skipLanPull = LanSyncManager.consumeSkipNextAutoPull(ctx)
            val lanCfg = _lanSyncState.value.config
            if (lanCfg.role == LanDeviceRole.SERVER &&
                (lanCfg.autoStartServer || LanSyncManager.isServerKeepAliveEnabled(ctx) || LanServerRuntime.isRunning())
            ) {
                startLanServerInternal(lanCfg, silent = true)
            } else if (!skipLanPull &&
                lanCfg.role == LanDeviceRole.CLIENT &&
                lanCfg.autoPullFromServerOnStart &&
                LanSyncManager.hasValidClientCredentials(lanCfg)
            ) {
                val pulled = runLanAutoPullOnStartup(lanCfg)
                if (pulled) {
                    _isInitialized.value = true
                    _restartAppRequired.tryEmit(Unit)
                    return@launch
                }
            }

            val skipRestore = PythonAnywhereSqliteManager.consumeSkipNextAutoRestore(ctx)
            val cfg = _pythonAnywhereState.value.config
            var restoredOnStartup = false
            if (!skipRestore && cfg.autoRestoreOnStart && PythonAnywhereSqliteManager.hasValidSyncCredentials(cfg)) {
                restoredOnStartup = runAutoRestoreOnStartup(cfg)
            }
            if (!AuthPreferences.isAutoLoginEnabled(ctx)) {
                repo.ensureLoggedOut()
            }
            _isInitialized.value = true
            db.invalidationTracker.addObserver(dbInvalidationObserver)
            delay(400L)
            suppressAutoUpload = false
            restartLanRealtimeSyncLoopIfNeeded()
            restartPythonAnywhereAutoDownloadLoopIfNeeded(
                skipInitialImmediateCheck = restoredOnStartup || skipRestore
            )
        }

        viewModelScope.launch {
            storeSettings.collect { settings ->
                LanServerRuntime.updateCachedStoreName(settings.storeName)
            }
        }

        viewModelScope.launch {
            combine(
                LanServerRuntime.isServerRunning,
                LanServerRuntime.serverRevision,
                LanServerRuntime.serverLogs
            ) { running, rev, logs ->
                Triple(running, rev, logs)
            }.collect { (running, rev, logs) ->
                _lanSyncState.update { cur ->
                    val nextRevision = if (cur.config.role == LanDeviceRole.SERVER || running) {
                        maxOf(rev, cur.serverRevision)
                    } else {
                        cur.serverRevision
                    }
                    cur.copy(
                        isServerRunning = running,
                        serverRevision = nextRevision,
                        serverLogs = logs
                    )
                }
            }
        }

        viewModelScope.launch {
            LanServerRuntime.databaseReplacedEvents.collect {
                suppressAutoUpload = true
                _lanSyncState.update {
                    it.copy(
                        statusMessage = "Database Server diperbarui oleh Client, memuat ulang...",
                        isError = false
                    )
                }
                emitMessage("Database Server diperbarui oleh Client, memuat ulang...")
                _restartAppRequired.tryEmit(Unit)
            }
        }

        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            autoUploadSignals
                .debounce(1200L)
                .collect {
                    performAutoUploadIfEnabled()
                }
        }

        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            lanChangeSignals
                .debounce(350L)
                .collect {
                    handleLocalChangeForLanRealtime()
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        lanRealtimeJob?.cancel()
        pythonAnywhereAutoDownloadJob?.cancel()
        runCatching { db.invalidationTracker.removeObserver(dbInvalidationObserver) }
        // Intentionally keep LanServerRuntime and LanServerService running in the background when UI closes.
    }

    fun emitMessage(msg: String) {
        _snackbarMessage.tryEmit(msg)
    }

    fun resolveUnitPrice(product: ProductEntity, priceLevelId: Long): Long {
        val custom = productPrices.value.firstOrNull {
            it.productId == product.id && it.priceLevelId == priceLevelId
        }
        if (custom != null) return custom.customPrice
        val level = priceLevels.value.firstOrNull { it.id == priceLevelId }
        val pct = level?.discountPercent ?: 0.0
        return ((product.sellPrice * (100.0 - pct)) / 100.0).toLong().coerceAtLeast(0L)
    }

    fun selectCustomer(customer: CustomerEntity?) {
        _selectedCustomerId.value = customer?.id
        if (customer != null) {
            selectPriceLevel(customer.priceLevelId)
        }
    }

    fun selectPriceLevel(levelId: Long) {
        _selectedPriceLevelId.value = levelId
        // Re-price existing cart items according to newly selected price level
        _cart.update { list ->
            list.map { item ->
                item.copy(unitPrice = resolveUnitPrice(item.product, levelId))
            }
        }
    }

    fun selectDiscountPackage(pkgId: Long?) {
        _selectedDiscountPkgId.value = pkgId
    }

    fun setManualDiscount(amount: Long) {
        _manualDiscount.value = amount.coerceAtLeast(0L)
    }

    fun addToCart(product: ProductEntity) {
        if (product.stock <= 0) {
            emitMessage("Stok ${product.name} habis!")
            return
        }
        val levelId = _selectedPriceLevelId.value
        val unitPrice = resolveUnitPrice(product, levelId)
        _cart.update { current ->
            val existing = current.firstOrNull { it.product.id == product.id }
            if (existing != null) {
                if (existing.qty + 1 > product.stock) {
                    emitMessage("Stok ${product.name} hanya tersisa ${product.stock}")
                    current
                } else {
                    current.map {
                        if (it.product.id == product.id) it.copy(qty = it.qty + 1, unitPrice = unitPrice) else it
                    }
                }
            } else {
                current + CartItemUi(product = product, qty = 1, unitPrice = unitPrice)
            }
        }
    }

    fun updateCartQty(productId: Long, newQty: Int) {
        _cart.update { current ->
            if (newQty <= 0) {
                current.filterNot { it.product.id == productId }
            } else {
                current.map { item ->
                    if (item.product.id == productId) {
                        val capped = newQty.coerceAtMost(item.product.stock.coerceAtLeast(1))
                        if (newQty > item.product.stock) {
                            emitMessage("Maksimal stok tersedia: ${item.product.stock}")
                        }
                        item.copy(qty = capped)
                    } else item
                }
            }
        }
    }

    fun clearCart() {
        _cart.value = emptyList()
        _manualDiscount.value = 0L
        _selectedDiscountPkgId.value = null
    }

    fun scanBarcodeForSale(code: String) {
        viewModelScope.launch {
            val found = repo.findProductByBarcode(code)
            if (found != null) {
                addToCart(found)
                emitMessage("Ditambahkan: ${found.name}")
            } else {
                emitMessage("Barcode '$code' tidak ditemukan di Data Produk")
            }
        }
    }

    fun checkoutSale(
        paymentMethod: String,
        cashboxId: Long,
        paidAmount: Long,
        notes: String
    ) {
        viewModelScope.launch {
            checkoutMutex.withLock {
                val currentCart = _cart.value
                if (currentCart.isEmpty()) {
                    emitMessage("Keranjang masih kosong")
                    return@withLock
                }
                val customer = customers.value.firstOrNull { it.id == _selectedCustomerId.value }
                val priceLevelName = priceLevels.value.firstOrNull { it.id == _selectedPriceLevelId.value }?.name ?: "Umum"
                val pkg = discountPackages.value.firstOrNull { it.id == _selectedDiscountPkgId.value }
                val opName = currentOperator.value?.name ?: "Kasir"
                val lanCfg = _lanSyncState.value.config
                val shouldClientLanSync = lanCfg.role == LanDeviceRole.CLIENT &&
                    (lanCfg.autoSyncAllMenusRealtime || lanCfg.autoSendSalesToServer) &&
                    LanSyncManager.hasValidClientCredentials(lanCfg)
                val ctx = getApplication<Application>()

                if (shouldClientLanSync) {
                    checkoutInProgressCount.incrementAndGet()
                    suppressSaleTablesUntilMs = Long.MAX_VALUE
                }
                val savedSale = try {
                    val reservedQueue = if (shouldClientLanSync) {
                        LanSyncManager.requestNextQueueNumber(lanCfg).getOrNull()
                    } else {
                        null
                    }
                    val resultSale = repo.processSale(
                        lines = currentCart.map { CartLineRequest(it.product, it.qty, it.unitPrice) },
                        customer = customer,
                        priceLevelName = priceLevelName,
                        discountPackage = pkg,
                        manualDiscount = _manualDiscount.value,
                        paymentMethod = paymentMethod,
                        cashboxId = cashboxId,
                        paidAmount = paidAmount,
                        operatorName = opName,
                        notes = notes,
                        overrideQueueNumber = reservedQueue
                    )
                    if (shouldClientLanSync) {
                        LanSyncManager.enqueuePendingSaleInvoice(ctx, resultSale.invoiceNo)
                        localMutationSeq++
                    }
                    resultSale
                } finally {
                    if (shouldClientLanSync) {
                        synchronized(pendingLanTablesLock) {
                            pendingLanTables.removeAll(saleTransactionTables)
                        }
                        suppressSaleTablesUntilMs = System.currentTimeMillis() + 300L
                        checkoutInProgressCount.decrementAndGet()
                    }
                }

                val savedItems = currentCart.map {
                    SaleItemEntity(
                        saleId = savedSale.id,
                        productId = it.product.id,
                        productName = it.product.name,
                        barcode = it.product.barcode,
                        qty = it.qty,
                        unitPrice = it.unitPrice,
                        costPrice = it.product.buyPrice,
                        subtotal = it.subtotal
                    )
                }
                clearCart()
                _receiptPreview.value = ReceiptPreviewState(savedSale, savedItems)

                if (storeSettings.value.autoPrintReceipt && storeSettings.value.printerAddress.isNotBlank()) {
                    printReceipt(savedSale, savedItems)
                }

                if (shouldClientLanSync) {
                    viewModelScope.launch(Dispatchers.IO) {
                        syncMutex.withLock {
                            val activeCfg = _lanSyncState.value.config
                            val flushed = flushPendingClientSalesLocked(activeCfg)
                            if (!flushed) {
                                emitMessage("Transaksi tersimpan lokal; kirim ke Server tertunda dan akan dicoba ulang")
                            } else if (activeCfg.autoSyncAllMenusRealtime) {
                                applyFullStateFromServerLocked(activeCfg)
                            }
                        }
                    }
                }
            }
        }
    }

    fun showReceiptForSale(sale: SaleEntity) {
        viewModelScope.launch {
            val items = repo.getSaleItemsBySaleId(sale.id)
            _receiptPreview.value = ReceiptPreviewState(sale, items)
        }
    }

    fun dismissReceiptPreview() {
        _receiptPreview.value = null
    }

    fun refreshPairedPrinters() {
        _pairedPrinters.value = BluetoothPrinterManager.getPairedDevices(getApplication())
    }

    fun printReceipt(sale: SaleEntity, items: List<SaleItemEntity>) {
        val settings = storeSettings.value
        if (settings.printerAddress.isBlank()) {
            emitMessage("Pilih printer Bluetooth terlebih dahulu di Pengaturan Printer")
            return
        }
        viewModelScope.launch {
            _isPrinting.value = true
            val bytes = BluetoothPrinterManager.buildEscPosReceipt(settings, sale, items)
            val result = BluetoothPrinterManager.printBytes(getApplication(), settings.printerAddress, bytes)
            _isPrinting.value = false
            result.onSuccess {
                emitMessage("Struk berhasil dikirim ke ${settings.printerName}")
            }.onFailure { err ->
                emitMessage("Gagal cetak: ${err.message}")
            }
        }
    }

    fun testPrintBluetooth() {
        val settings = storeSettings.value
        if (settings.printerAddress.isBlank()) {
            emitMessage("Pilih printer Bluetooth terlebih dahulu")
            return
        }
        viewModelScope.launch {
            _isPrinting.value = true
            val bytes = BluetoothPrinterManager.buildEscPosTestPrint(settings)
            val result = BluetoothPrinterManager.printBytes(getApplication(), settings.printerAddress, bytes)
            _isPrinting.value = false
            result.onSuccess {
                emitMessage("Tes cetak berhasil dikirim ke ${settings.printerName}")
            }.onFailure { err ->
                emitMessage("Gagal tes cetak: ${err.message}")
            }
        }
    }

    fun setAutoLoginEnabled(enabled: Boolean) {
        AuthPreferences.setAutoLoginEnabled(getApplication(), enabled)
        _autoLoginEnabled.value = enabled
    }

    fun login(
        username: String,
        pin: String,
        autoLogin: Boolean = _autoLoginEnabled.value,
        onResult: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val op = repo.loginOperator(username, pin)
            if (op != null) {
                val ctx = getApplication<Application>()
                AuthPreferences.setAutoLoginEnabled(ctx, autoLogin)
                AuthPreferences.setLastUsername(ctx, op.username)
                _autoLoginEnabled.value = autoLogin
                emitMessage("Selamat datang, ${op.name}")
                onResult(true)
            } else {
                emitMessage("Username atau PIN/Password salah")
                onResult(false)
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            repo.logoutOperator()
            emitMessage("Berhasil logout")
        }
    }

    fun selectSupplier(supplier: SupplierEntity?) {
        _selectedSupplierId.value = supplier?.id
    }

    fun addToPurchaseCart(product: ProductEntity) {
        _purchaseCart.update { current -> addProductToPurchaseCart(current, product) }
    }

    fun updatePurchaseCartQty(productId: Long, newQty: Int) {
        _purchaseCart.update { current ->
            updatePurchaseCartLine(current, productId = productId, newQty = newQty)
        }
    }

    fun updatePurchaseCartItem(productId: Long, newQty: Int, newBuyPrice: Long) {
        _purchaseCart.update { current ->
            updatePurchaseCartLine(current, productId = productId, newQty = newQty, newBuyPrice = newBuyPrice)
        }
    }

    fun clearPurchaseCart() {
        _purchaseCart.value = emptyList()
    }

    fun scanBarcodeForPurchase(code: String) {
        viewModelScope.launch {
            val found = repo.findProductByBarcode(code)
            if (found != null) {
                addToPurchaseCart(found)
                emitMessage("Ditambahkan ke pembelian: ${found.name}")
            } else {
                emitMessage("Barcode '$code' tidak ditemukan di Data Produk")
            }
        }
    }

    fun checkoutPurchase(
        paymentMethod: String,
        cashboxId: Long,
        paidAmount: Long,
        notes: String
    ) {
        val currentCart = _purchaseCart.value
        val lines = buildPurchaseLineRequests(currentCart)
        if (lines.isEmpty()) {
            emitMessage("Daftar pembelian masih kosong")
            return
        }
        val supplier = suppliers.value.firstOrNull { it.id == _selectedSupplierId.value }
        viewModelScope.launch {
            val opName = currentOperator.value?.name ?: "Admin"
            val p = repo.processPurchase(lines, supplier, paymentMethod, cashboxId, paidAmount, opName, notes)
            clearPurchaseCart()
            emitMessage("Pembelian ${p.invoiceNo} tersimpan")
        }
    }

    fun processPurchase(
        lines: List<PurchaseLineRequest>,
        supplier: SupplierEntity?,
        paymentMethod: String,
        cashboxId: Long,
        paidAmount: Long,
        notes: String
    ) {
        viewModelScope.launch {
            val opName = currentOperator.value?.name ?: "Admin"
            val p = repo.processPurchase(lines, supplier, paymentMethod, cashboxId, paidAmount, opName, notes)
            emitMessage("Pembelian ${p.invoiceNo} tersimpan")
        }
    }

    fun processSaleReturn(
        sale: SaleEntity,
        returnMap: Map<SaleItemEntity, Int>,
        cashboxId: Long,
        reason: String,
        returnType: SaleReturnType = SaleReturnType.REFUND_UANG
    ) {
        viewModelScope.launch {
            val opName = currentOperator.value?.name ?: "Kasir"
            val result = runCatching {
                repo.processSaleReturn(sale, returnMap, cashboxId, reason, opName, returnType)
            }
            result.onSuccess {
                val msg = if (returnType == SaleReturnType.RETUR_BARANG) {
                    "Retur barang ${sale.invoiceNo} diproses (stok berkurang, saldo kas tetap)"
                } else {
                    "Refund uang retur ${sale.invoiceNo} diproses"
                }
                emitMessage(msg)
            }.onFailure { err ->
                emitMessage(err.message ?: "Gagal memproses retur penjualan")
            }
        }
    }

    fun processPurchaseReturn(purchase: PurchaseEntity, returnMap: Map<PurchaseItemEntity, Int>, cashboxId: Long, reason: String) {
        viewModelScope.launch {
            val opName = currentOperator.value?.name ?: "Admin"
            repo.processPurchaseReturn(purchase, returnMap, cashboxId, reason, opName)
            emitMessage("Retur pembelian ${purchase.invoiceNo} diproses")
        }
    }

    fun canEditProducts(): Boolean = canRoleEditProducts(currentOperator.value?.role)

    fun saveProduct(product: ProductEntity) {
        if (!canEditProducts()) {
            emitMessage("Akses ditolak: User Kasir tidak dapat mengubah data produk")
            return
        }
        viewModelScope.launch {
            repo.saveProduct(product)
            emitMessage("Produk ${product.name} disimpan")
        }
    }

    fun deleteProduct(product: ProductEntity) {
        if (!canEditProducts()) {
            emitMessage("Akses ditolak: User Kasir tidak dapat menghapus data produk")
            return
        }
        viewModelScope.launch {
            repo.deleteProduct(product)
            emitMessage("Produk ${product.name} dihapus")
        }
    }

    fun canEditCashflow(): Boolean = canRoleEditCashflow(currentOperator.value?.role)

    fun recordCashTransaction(cashboxId: Long, isIncome: Boolean, category: String, amount: Long, description: String) {
        if (!canEditCashflow()) {
            emitMessage("Akses ditolak: User Kasir tidak dapat mengedit cashflow")
            return
        }
        viewModelScope.launch {
            val opName = currentOperator.value?.name ?: "Admin"
            repo.recordCashTransaction(cashboxId, isIncome, category, amount, description, opName)
            emitMessage("Transaksi keuangan dicatat")
        }
    }

    fun transferBalance(fromId: Long, toId: Long, amount: Long, note: String) {
        if (!canEditCashflow()) {
            emitMessage("Akses ditolak: User Kasir tidak dapat mengedit cashflow")
            return
        }
        viewModelScope.launch {
            val opName = currentOperator.value?.name ?: "Admin"
            repo.transferCashboxBalance(fromId, toId, amount, note, opName)
            emitMessage("Pemindahan saldo berhasil")
        }
    }

    fun saveCashbox(cashbox: CashboxEntity) {
        if (!canEditCashflow()) {
            emitMessage("Akses ditolak: User Kasir tidak dapat mengedit cashflow")
            return
        }
        viewModelScope.launch {
            repo.saveCashbox(cashbox)
            emitMessage("Cashbox ${cashbox.name} disimpan")
        }
    }

    fun payDebtOrReceive(record: DebtReceivableEntity, amount: Long, cashboxId: Long) {
        viewModelScope.launch {
            val opName = currentOperator.value?.name ?: "Admin"
            repo.payDebtOrReceivePayment(record, amount, cashboxId, opName)
            emitMessage("Pembayaran ${record.type.lowercase()} tercatat")
        }
    }

    fun adjustStock(product: ProductEntity, type: String, qty: Int, note: String) {
        viewModelScope.launch {
            repo.adjustStock(product, type, qty, note)
            emitMessage("Stok ${product.name} diperbarui")
        }
    }

    private suspend fun loadInitialPythonAnywhereState() = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        val cfg = PythonAnywhereSqliteManager.loadConfig(ctx)
        val preview = PythonAnywhereSqliteManager.getPreviewFile(ctx)
        val hasPreview = PythonAnywhereSqliteManager.isValidSqliteFile(preview)
        val previewTables = if (hasPreview) runCatching { PythonAnywhereSqliteManager.inspectSqliteTables(preview) }.getOrDefault(emptyList()) else emptyList()
        val localTables = runCatching { PythonAnywhereSqliteManager.inspectLocalAppTables(ctx) }.getOrDefault(emptyList())
        _pythonAnywhereState.value = PythonAnywhereUiState(
            config = cfg,
            hasDownloadedPreview = hasPreview,
            previewSizeBytes = if (hasPreview) preview.length() else 0L,
            tables = previewTables,
            localTables = localTables
        )
    }

    fun refreshLocalDatabaseSummary() {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val localTables = runCatching { PythonAnywhereSqliteManager.inspectLocalAppTables(ctx) }.getOrDefault(emptyList())
            val localSummary = runCatching { LocalSqliteBackupManager.getLocalDatabaseSummary(ctx) }
                .getOrDefault(LocalDatabaseSummary())
            _pythonAnywhereState.update { it.copy(localTables = localTables) }
            _localBackupState.update { it.copy(localSummary = localSummary) }
        }
    }

    fun backupSqliteToLocalUri(destinationUri: Uri) {
        _localBackupState.update {
            it.copy(isBusy = true, isError = false, statusMessage = "Membuat backup database SQLite...")
        }
        viewModelScope.launch {
            LocalSqliteBackupManager.backupDatabaseToUri(getApplication(), destinationUri)
                .onSuccess { summary ->
                    val sizeKb = (summary.fileSizeBytes / 1024L).coerceAtLeast(1L)
                    val msg = "Backup SQLite tersimpan ($sizeKb KB, ${summary.tableCount} tabel, ${summary.totalRows} baris)"
                    _localBackupState.update {
                        it.copy(localSummary = summary, isBusy = false, isError = false, statusMessage = msg)
                    }
                    emitMessage(msg)
                }
                .onFailure { err ->
                    val msg = "Gagal backup SQLite: ${err.message ?: "Terjadi kesalahan"}"
                    _localBackupState.update { it.copy(isBusy = false, isError = true, statusMessage = msg) }
                    emitMessage(msg)
                }
        }
    }

    fun stageSqliteRestoreFromLocalUri(sourceUri: Uri, displayName: String) {
        _localBackupState.update {
            it.copy(isBusy = true, isError = false, statusMessage = "Memeriksa file database SQLite...")
        }
        viewModelScope.launch {
            LocalSqliteBackupManager.stageAndValidateRestoreUri(getApplication(), sourceUri, displayName)
                .onSuccess { info ->
                    _localBackupState.update {
                        it.copy(
                            isBusy = false,
                            isError = false,
                            statusMessage = "File ${info.fileName} valid dan siap dipulihkan",
                            pendingRestoreInfo = info
                        )
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "File SQLite tidak valid"
                    _localBackupState.update {
                        it.copy(isBusy = false, isError = true, statusMessage = msg, pendingRestoreInfo = null)
                    }
                    emitMessage(msg)
                }
        }
    }

    fun cancelStagedSqliteRestore() {
        LocalSqliteBackupManager.clearStagedRestore(getApplication())
        _localBackupState.update { it.copy(pendingRestoreInfo = null) }
    }

    fun applyStagedSqliteRestore(onRestartRequired: () -> Unit) {
        _localBackupState.update {
            it.copy(
                isBusy = true,
                isError = false,
                statusMessage = "Memulihkan database SQLite lokal...",
                pendingRestoreInfo = null
            )
        }
        viewModelScope.launch {
            suppressAutoUpload = true
            LocalSqliteBackupManager.applyStagedRestore(getApplication())
                .onSuccess { msg ->
                    if (_pythonAnywhereState.value.config.autoRestoreOnStart) {
                        PythonAnywhereSqliteManager.setSkipNextAutoRestore(getApplication(), true)
                    }
                    _localBackupState.update { it.copy(isBusy = false, isError = false, statusMessage = msg) }
                    emitMessage(msg)
                    onRestartRequired()
                }
                .onFailure { err ->
                    suppressAutoUpload = false
                    val msg = "Gagal restore SQLite: ${err.message ?: "Terjadi kesalahan"}"
                    _localBackupState.update { it.copy(isBusy = false, isError = true, statusMessage = msg) }
                    emitMessage(msg)
                }
        }
    }

    fun savePythonAnywhereConfig(config: PythonAnywhereConfig) {
        val saved = PythonAnywhereSqliteManager.saveConfig(getApplication(), config)
        _pythonAnywhereState.update {
            it.copy(config = saved, statusMessage = "Konfigurasi PythonAnywhere disimpan", isError = false)
        }
        restartPythonAnywhereAutoDownloadLoopIfNeeded(skipInitialImmediateCheck = true)
        emitMessage("Konfigurasi PythonAnywhere disimpan")
    }

    fun updatePythonAnywhereAutoSync(
        baseConfig: PythonAnywhereConfig,
        autoUploadEnabled: Boolean,
        autoRestoreOnStart: Boolean,
        autoDownloadAndRestore: Boolean = baseConfig.autoDownloadAndRestore
    ) {
        val saved = PythonAnywhereSqliteManager.saveConfig(
            getApplication(),
            baseConfig.copy(
                autoUploadEnabled = autoUploadEnabled,
                autoRestoreOnStart = autoRestoreOnStart,
                autoDownloadAndRestore = autoDownloadAndRestore
            )
        )
        val missingCreds = (autoUploadEnabled || autoRestoreOnStart || autoDownloadAndRestore) &&
            !PythonAnywhereSqliteManager.hasValidSyncCredentials(saved)
        val activeModes = buildList {
            if (autoUploadEnabled) add("Auto Upload")
            if (autoRestoreOnStart) add("Auto Pulihkan saat buka")
            if (autoDownloadAndRestore) add("Auto Download & Pulihkan live")
        }
        val statusMsg = when {
            missingCreds -> "AutoSync diaktifkan. Lengkapi URL/Username & API Token lalu simpan."
            activeModes.isNotEmpty() -> "AutoSync aktif: ${activeModes.joinToString(" • ")}"
            else -> "AutoSync dinonaktifkan"
        }
        _pythonAnywhereState.update {
            it.copy(config = saved, statusMessage = statusMsg, isError = false)
        }
        emitMessage(statusMsg)
        if (autoUploadEnabled && !missingCreds && _isInitialized.value) {
            autoUploadSignals.tryEmit(Unit)
        }
        restartPythonAnywhereAutoDownloadLoopIfNeeded(skipInitialImmediateCheck = false)
    }

    private suspend fun applyPythonAnywherePreviewInPlaceLocked(
        cfg: PythonAnywhereConfig,
        syncNote: String
    ): Result<String> {
        val ctx = getApplication<Application>()
        val prevSuppressAutoUpload = suppressAutoUpload
        suppressAutoUpload = true
        serverSyncSuppressionCount.incrementAndGet()
        suppressObserverUntilMs = Long.MAX_VALUE
        return try {
            val bundle = PythonAnywhereSqliteManager.readPreviewAsSnapshot(ctx).getOrElse { err ->
                return Result.failure(err)
            }
            repo.applyFullPythonAnywhereSnapshotInPlace(bundle.snapshot)
            PythonAnywhereSqliteManager.setLastSyncedRemoteSha256(ctx, bundle.sha256)
            if (LanServerRuntime.isRunning()) {
                LanServerRuntime.notifyLocalDataChanged()
            }
            val updatedCfg = PythonAnywhereSqliteManager.saveConfig(
                ctx,
                cfg.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = syncNote)
            )
            val localTables = withContext(Dispatchers.IO) {
                runCatching { PythonAnywhereSqliteManager.inspectLocalAppTables(ctx) }.getOrDefault(emptyList())
            }
            val localSummary = withContext(Dispatchers.IO) {
                runCatching { LocalSqliteBackupManager.getLocalDatabaseSummary(ctx) }.getOrDefault(LocalDatabaseSummary())
            }
            val msg = "Database berhasil dipulihkan langsung tanpa restart (${bundle.tables.size} tabel, ${bundle.fileSizeBytes / 1024} KB)."
            _pythonAnywhereState.update {
                it.copy(
                    config = updatedCfg,
                    isLoading = false,
                    isAutoSyncing = false,
                    statusMessage = msg,
                    isError = false,
                    remoteFileExists = true,
                    hasDownloadedPreview = true,
                    previewSizeBytes = bundle.fileSizeBytes,
                    tables = bundle.tables,
                    selectedTable = it.selectedTable ?: bundle.tables.firstOrNull()?.name,
                    localTables = localTables,
                    queryResult = null
                )
            }
            _localBackupState.update { it.copy(localSummary = localSummary) }
            Result.success(msg)
        } catch (err: Exception) {
            Result.failure(err)
        } finally {
            suppressObserverUntilMs = System.currentTimeMillis() + 600L
            serverSyncSuppressionCount.decrementAndGet()
            delay(250L)
            suppressAutoUpload = prevSuppressAutoUpload
        }
    }

    private fun restartPythonAnywhereAutoDownloadLoopIfNeeded(
        skipInitialImmediateCheck: Boolean = false
    ) {
        pythonAnywhereAutoDownloadJob?.cancel()
        pythonAnywhereAutoDownloadJob = null

        val cfg = _pythonAnywhereState.value.config
        if (!cfg.autoDownloadAndRestore || !PythonAnywhereSqliteManager.hasValidSyncCredentials(cfg)) {
            return
        }

        pythonAnywhereAutoDownloadJob = viewModelScope.launch(Dispatchers.IO) {
            var skipFirst = skipInitialImmediateCheck
            while (isActive) {
                if (skipFirst) {
                    skipFirst = false
                    delay(20_000L)
                }
                val currentCfg = _pythonAnywhereState.value.config
                if (!currentCfg.autoDownloadAndRestore ||
                    !PythonAnywhereSqliteManager.hasValidSyncCredentials(currentCfg)
                ) {
                    break
                }
                if (checkoutInProgressCount.get() == 0 && !suppressAutoUpload) {
                    syncMutex.withLock {
                        val latestCfg = _pythonAnywhereState.value.config
                        if (latestCfg.autoDownloadAndRestore &&
                            PythonAnywhereSqliteManager.hasValidSyncCredentials(latestCfg) &&
                            checkoutInProgressCount.get() == 0
                        ) {
                            _pythonAnywhereState.update { it.copy(isAutoSyncing = true) }
                            val ctx = getApplication<Application>()
                            val dlRes = PythonAnywhereSqliteManager.downloadAndInspectRemoteDatabase(ctx, latestCfg)
                            dlRes.onSuccess { summary ->
                                val preview = PythonAnywhereSqliteManager.getPreviewFile(ctx)
                                val remoteHash = runCatching {
                                    PythonAnywhereSqliteManager.computeFileSha256(preview)
                                }.getOrDefault("")
                                val lastHash = PythonAnywhereSqliteManager.getLastSyncedRemoteSha256(ctx)
                                if (remoteHash.isNotBlank() && remoteHash != lastHash) {
                                    applyPythonAnywherePreviewInPlaceLocked(
                                        latestCfg,
                                        syncNote = "Auto-Download & Pulihkan live"
                                    ).onSuccess { msg ->
                                        emitMessage("Auto-Download selesai: data diperbarui langsung")
                                    }.onFailure { err ->
                                        _pythonAnywhereState.update {
                                            it.copy(
                                                isAutoSyncing = false,
                                                statusMessage = "Auto-Pulihkan dilewati: ${err.message ?: "File belum valid"}",
                                                isError = true
                                            )
                                        }
                                    }
                                } else {
                                    _pythonAnywhereState.update {
                                        it.copy(
                                            isAutoSyncing = false,
                                            remoteFileExists = true,
                                            hasDownloadedPreview = true,
                                            previewSizeBytes = summary.sizeBytes ?: it.previewSizeBytes,
                                            tables = if (summary.tables.isNotEmpty()) summary.tables else it.tables
                                        )
                                    }
                                }
                            }.onFailure { err ->
                                _pythonAnywhereState.update {
                                    it.copy(
                                        isAutoSyncing = false,
                                        statusMessage = "Auto-Download tertunda: ${err.message ?: "Koneksi terganggu"}",
                                        isError = true
                                    )
                                }
                            }
                        }
                    }
                }
                delay(20_000L)
            }
        }
    }

    private suspend fun runAutoRestoreOnStartup(cfg: PythonAnywhereConfig): Boolean = syncMutex.withLock {
        val ctx = getApplication<Application>()
        _pythonAnywhereState.update {
            it.copy(isLoading = true, isError = false, statusMessage = "AutoSync: Mengunduh database dari PythonAnywhere...")
        }
        val downloadRes = PythonAnywhereSqliteManager.downloadAndInspectRemoteDatabase(ctx, cfg)
        if (downloadRes.isFailure) {
            val err = downloadRes.exceptionOrNull()?.message ?: "Gagal terhubung ke server"
            val msg = "Auto-pulihkan dilewati: $err"
            _pythonAnywhereState.update { it.copy(isLoading = false, isError = true, statusMessage = msg) }
            emitMessage(msg)
            return@withLock false
        }
        val restoreRes = applyPythonAnywherePreviewInPlaceLocked(cfg, syncNote = "Auto-Pulihkan sukses")
        if (restoreRes.isFailure) {
            val err = restoreRes.exceptionOrNull()?.message ?: "File server tidak kompatibel"
            val msg = "Auto-pulihkan dilewati: $err"
            _pythonAnywhereState.update { it.copy(isLoading = false, isError = true, statusMessage = msg) }
            emitMessage(msg)
            return@withLock false
        }
        true
    }

    private suspend fun performAutoUploadIfEnabled() {
        val ctx = getApplication<Application>()
        val cfg = _pythonAnywhereState.value.config
        if (!cfg.autoUploadEnabled || !PythonAnywhereSqliteManager.hasValidSyncCredentials(cfg) || suppressAutoUpload) {
            return
        }
        syncMutex.withLock {
            val latestCfg = _pythonAnywhereState.value.config
            if (!latestCfg.autoUploadEnabled || !PythonAnywhereSqliteManager.hasValidSyncCredentials(latestCfg) || suppressAutoUpload) {
                return@withLock
            }
            _pythonAnywhereState.update { it.copy(isAutoSyncing = true) }
            PythonAnywhereSqliteManager.uploadLocalDatabase(ctx, latestCfg)
                .onSuccess { msg ->
                    val updatedCfg = PythonAnywhereSqliteManager.saveConfig(
                        ctx,
                        latestCfg.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = "Auto-Upload sukses")
                    )
                    _pythonAnywhereState.update {
                        it.copy(
                            config = updatedCfg,
                            isAutoSyncing = false,
                            statusMessage = "AutoSync: $msg",
                            isError = false,
                            remoteFileExists = true
                        )
                    }
                }
                .onFailure { err ->
                    val msg = "Auto-Upload gagal: ${err.message ?: "Koneksi terganggu"}"
                    _pythonAnywhereState.update {
                        it.copy(
                            isAutoSyncing = false,
                            statusMessage = msg,
                            isError = true
                        )
                    }
                }
        }
    }

    fun testPythonAnywhereConnection(config: PythonAnywhereConfig) {
        val saved = PythonAnywhereSqliteManager.saveConfig(getApplication(), config)
        _pythonAnywhereState.update { it.copy(config = saved, isLoading = true, isError = false, statusMessage = "Menguji koneksi ke PythonAnywhere...") }
        viewModelScope.launch {
            PythonAnywhereSqliteManager.testConnection(saved)
                .onSuccess { summary ->
                    _pythonAnywhereState.update { cur ->
                        cur.copy(
                            isLoading = false,
                            statusMessage = summary.message,
                            isError = false,
                            remoteFileExists = summary.remoteFileExists,
                            tables = if (summary.tables.isNotEmpty()) summary.tables else cur.tables
                        )
                    }
                    emitMessage(summary.message)
                }
                .onFailure { err ->
                    val msg = err.message ?: "Gagal terhubung ke PythonAnywhere"
                    _pythonAnywhereState.update { it.copy(isLoading = false, statusMessage = msg, isError = true) }
                    emitMessage(msg)
                }
        }
    }

    fun uploadDatabaseToPythonAnywhere(config: PythonAnywhereConfig) {
        val saved = PythonAnywhereSqliteManager.saveConfig(getApplication(), config)
        _pythonAnywhereState.update { it.copy(config = saved, isLoading = true, isError = false, statusMessage = "Mengunggah kasirku_pos.db ke PythonAnywhere...") }
        viewModelScope.launch {
            syncMutex.withLock {
                PythonAnywhereSqliteManager.uploadLocalDatabase(getApplication(), saved)
                    .onSuccess { msg ->
                        val updatedCfg = PythonAnywhereSqliteManager.saveConfig(
                            getApplication(),
                            saved.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = "Upload DB sukses")
                        )
                        _pythonAnywhereState.update {
                            it.copy(
                                config = updatedCfg,
                                isLoading = false,
                                statusMessage = msg,
                                isError = false,
                                remoteFileExists = true
                            )
                        }
                        emitMessage(msg)
                    }
                    .onFailure { err ->
                        val msg = err.message ?: "Gagal mengunggah database"
                        _pythonAnywhereState.update { it.copy(isLoading = false, statusMessage = msg, isError = true) }
                        emitMessage(msg)
                    }
            }
        }
    }

    fun downloadDatabaseFromPythonAnywhere(config: PythonAnywhereConfig) {
        val saved = PythonAnywhereSqliteManager.saveConfig(getApplication(), config)
        _pythonAnywhereState.update { it.copy(config = saved, isLoading = true, isError = false, statusMessage = "Mengunduh database SQLite dari PythonAnywhere...") }
        viewModelScope.launch {
            syncMutex.withLock {
                PythonAnywhereSqliteManager.downloadAndInspectRemoteDatabase(getApplication(), saved)
                    .onSuccess { summary ->
                        val updatedCfg = PythonAnywhereSqliteManager.saveConfig(
                            getApplication(),
                            saved.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = "Download DB sukses")
                        )
                        _pythonAnywhereState.update {
                            it.copy(
                                config = updatedCfg,
                                isLoading = false,
                                statusMessage = summary.message,
                                isError = false,
                                remoteFileExists = true,
                                hasDownloadedPreview = true,
                                previewSizeBytes = summary.sizeBytes ?: 0L,
                                tables = summary.tables,
                                selectedTable = summary.tables.firstOrNull()?.name,
                                queryResult = null
                            )
                        }
                        emitMessage(summary.message)
                    }
                    .onFailure { err ->
                        val msg = err.message ?: "Gagal mengunduh database"
                        _pythonAnywhereState.update { it.copy(isLoading = false, statusMessage = msg, isError = true) }
                        emitMessage(msg)
                    }
            }
        }
    }

    fun previewRemoteTable(config: PythonAnywhereConfig, tableName: String) {
        val saved = PythonAnywhereSqliteManager.saveConfig(getApplication(), config)
        _pythonAnywhereState.update { it.copy(config = saved, isLoading = true, isError = false, selectedTable = tableName) }
        viewModelScope.launch {
            PythonAnywhereSqliteManager.queryTablePreview(getApplication(), saved, tableName)
                .onSuccess { result ->
                    _pythonAnywhereState.update {
                        it.copy(
                            isLoading = false,
                            queryResult = result,
                            statusMessage = "Menampilkan ${result.rows.size} baris dari tabel $tableName",
                            isError = false
                        )
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "Gagal membaca tabel $tableName"
                    _pythonAnywhereState.update { it.copy(isLoading = false, statusMessage = msg, isError = true) }
                    emitMessage(msg)
                }
        }
    }

    fun runPythonAnywhereQuery(config: PythonAnywhereConfig, sql: String) {
        val saved = PythonAnywhereSqliteManager.saveConfig(getApplication(), config)
        _pythonAnywhereState.update { it.copy(config = saved, isLoading = true, isError = false) }
        viewModelScope.launch {
            PythonAnywhereSqliteManager.runReadOnlyQuery(getApplication(), saved, sql)
                .onSuccess { result ->
                    _pythonAnywhereState.update {
                        it.copy(
                            isLoading = false,
                            queryResult = result,
                            statusMessage = "Query berhasil (${result.rows.size} baris)",
                            isError = false
                        )
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "Query gagal dijalankan"
                    _pythonAnywhereState.update { it.copy(isLoading = false, statusMessage = msg, isError = true) }
                    emitMessage(msg)
                }
        }
    }

    fun downloadAndRestoreFromPythonAnywhere(config: PythonAnywhereConfig) {
        val saved = PythonAnywhereSqliteManager.saveConfig(getApplication(), config)
        _pythonAnywhereState.update {
            it.copy(
                config = saved,
                isLoading = true,
                isError = false,
                statusMessage = "Mengunduh & memulihkan database dari PythonAnywhere..."
            )
        }
        viewModelScope.launch {
            syncMutex.withLock {
                val ctx = getApplication<Application>()
                val dlRes = PythonAnywhereSqliteManager.downloadAndInspectRemoteDatabase(ctx, saved)
                if (dlRes.isFailure) {
                    val msg = dlRes.exceptionOrNull()?.message ?: "Gagal mengunduh database"
                    _pythonAnywhereState.update { it.copy(isLoading = false, statusMessage = msg, isError = true) }
                    emitMessage(msg)
                    return@withLock
                }
                applyPythonAnywherePreviewInPlaceLocked(saved, syncNote = "Download & Pulihkan sukses")
                    .onSuccess { msg ->
                        emitMessage(msg)
                    }
                    .onFailure { err ->
                        val msg = err.message ?: "Gagal memulihkan database"
                        _pythonAnywhereState.update { it.copy(isLoading = false, statusMessage = msg, isError = true) }
                        emitMessage(msg)
                    }
            }
        }
    }

    fun restoreDownloadedDatabase(onCompleted: () -> Unit = {}) {
        _pythonAnywhereState.update {
            it.copy(isLoading = true, isError = false, statusMessage = "Memulihkan database POS lokal secara langsung...")
        }
        viewModelScope.launch {
            syncMutex.withLock {
                val cfg = _pythonAnywhereState.value.config
                applyPythonAnywherePreviewInPlaceLocked(cfg, syncNote = "Pulihkan snapshot sukses")
                    .onSuccess { msg ->
                        emitMessage(msg)
                        onCompleted()
                    }
                    .onFailure { err ->
                        val msg = err.message ?: "Gagal memulihkan database"
                        _pythonAnywhereState.update { it.copy(isLoading = false, statusMessage = msg, isError = true) }
                        emitMessage(msg)
                    }
            }
        }
    }

    // --- LAN Server & Client Sync ---
    private suspend fun loadInitialLanSyncState() = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        val cfg = LanSyncManager.loadConfig(ctx)
        val ips = LanSyncManager.getLocalIpv4Addresses()
        _lanSyncState.value = LanSyncUiState(
            config = cfg,
            isServerRunning = LanServerRuntime.isRunning(),
            serverRevision = LanServerRuntime.serverRevision.value,
            localIps = ips,
            serverLogs = LanServerRuntime.serverLogs.value
        )
    }

    fun refreshLanNetworkInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            val ips = LanSyncManager.getLocalIpv4Addresses()
            _lanSyncState.update {
                it.copy(
                    localIps = ips,
                    isServerRunning = LanServerRuntime.isRunning(),
                    serverRevision = LanServerRuntime.serverRevision.value
                )
            }
        }
    }

    private fun startLanServerInternal(config: LanSyncConfig, silent: Boolean) {
        val ctx = getApplication<Application>()
        val saved = LanSyncManager.saveConfig(ctx, config.copy(role = LanDeviceRole.SERVER))
        LanServerRuntime.updateCachedStoreName(storeSettings.value.storeName)
        LanSyncManager.setServerKeepAliveEnabled(ctx, true)
        val result = LanServerRuntime.startServer(ctx, saved)
        val ips = LanSyncManager.getLocalIpv4Addresses()
        result.onSuccess { port ->
            runCatching { LanServerService.startForegroundService(ctx) }
            val msg = if (ips.isNotEmpty()) {
                "Server LAN aktif di ${ips.first()}:$port (berjalan di latar belakang)"
            } else {
                "Server LAN aktif di port $port (berjalan di latar belakang)"
            }
            _lanSyncState.update {
                it.copy(
                    config = saved,
                    isServerRunning = true,
                    serverRevision = LanServerRuntime.serverRevision.value,
                    localIps = ips,
                    statusMessage = msg,
                    isError = false
                )
            }
            if (!silent) emitMessage(msg)
        }.onFailure { err ->
            LanSyncManager.setServerKeepAliveEnabled(ctx, false)
            val msg = err.message ?: "Gagal menjalankan Server LAN"
            _lanSyncState.update {
                it.copy(
                    config = saved,
                    isServerRunning = false,
                    localIps = ips,
                    statusMessage = msg,
                    isError = true
                )
            }
            if (!silent) emitMessage(msg)
        }
    }

    fun saveLanConfig(config: LanSyncConfig) {
        val ctx = getApplication<Application>()
        val saved = LanSyncManager.saveConfig(ctx, config)
        if (saved.role != LanDeviceRole.SERVER &&
            (LanServerRuntime.isRunning() || LanSyncManager.isServerKeepAliveEnabled(ctx))
        ) {
            LanServerService.stopService(ctx)
            LanServerRuntime.appendLog("Server LAN dihentikan (beralih ke mode ${saved.role.title})")
        }
        _lanSyncState.update {
            it.copy(
                config = saved,
                isServerRunning = LanServerRuntime.isRunning(),
                statusMessage = "Pengaturan LAN (${saved.role.title}) disimpan",
                isError = false
            )
        }
        restartLanRealtimeSyncLoopIfNeeded()
        emitMessage("Pengaturan LAN disimpan")
    }

    fun startLanServer(config: LanSyncConfig) {
        viewModelScope.launch(Dispatchers.IO) {
            startLanServerInternal(config, silent = false)
        }
    }

    fun stopLanServer() {
        val ctx = getApplication<Application>()
        LanServerService.stopService(ctx)
        LanServerRuntime.appendLog("Server LAN dihentikan oleh operator")
        _lanSyncState.update {
            it.copy(
                isServerRunning = false,
                statusMessage = "Server LAN dihentikan",
                isError = false
            )
        }
        emitMessage("Server LAN dihentikan")
    }

    fun regenerateLanToken(config: LanSyncConfig) {
        val newToken = LanSyncManager.generateSecureToken()
        val saved = LanSyncManager.saveConfig(getApplication(), config.copy(lanToken = newToken))
        if (LanServerRuntime.isRunning() && saved.role == LanDeviceRole.SERVER) {
            viewModelScope.launch(Dispatchers.IO) {
                startLanServerInternal(saved, silent = true)
            }
        }
        _lanSyncState.update {
            it.copy(
                config = saved,
                statusMessage = "Token Keamanan LAN baru dibuat: $newToken",
                isError = false
            )
        }
        emitMessage("Token Keamanan LAN diperbarui")
    }

    fun scanLanServers() {
        _lanSyncState.update {
            it.copy(isScanning = true, isError = false, statusMessage = "Memindai Server KasirKu di jaringan Wi-Fi/LAN...")
        }
        viewModelScope.launch {
            val found = LanSyncManager.discoverLanServers(getApplication())
            _lanSyncState.update {
                it.copy(
                    isScanning = false,
                    discoveredServers = found,
                    statusMessage = if (found.isEmpty()) {
                        "Tidak ada Server ditemukan otomatis. Pastikan satu Wi-Fi atau masukkan IP Server secara manual."
                    } else {
                        "Ditemukan ${found.size} Server KasirKu di jaringan lokal."
                    },
                    isError = false
                )
            }
        }
    }

    fun testLanClientConnection(config: LanSyncConfig) {
        val saved = LanSyncManager.saveConfig(getApplication(), config.copy(role = LanDeviceRole.CLIENT))
        _lanSyncState.update {
            it.copy(config = saved, isBusy = true, isError = false, statusMessage = "Menghubungi Server LAN...")
        }
        viewModelScope.launch {
            LanSyncManager.pingServer(saved)
                .onSuccess { ping ->
                    val msg = "Terhubung ke Server '${ping.storeName}' (${ping.tableCount} tabel, ${ping.totalRows} baris, Rev #${ping.revision})"
                    _lanSyncState.update {
                        it.copy(
                            isBusy = false,
                            isError = false,
                            pingSummary = ping,
                            serverRevision = ping.revision,
                            statusMessage = msg
                        )
                    }
                    restartLanRealtimeSyncLoopIfNeeded()
                    emitMessage(msg)
                }
                .onFailure { err ->
                    val msg = err.message ?: "Gagal terhubung ke Server LAN"
                    _lanSyncState.update {
                        it.copy(
                            isBusy = false,
                            isError = true,
                            pingSummary = null,
                            isRealtimeConnected = false,
                            statusMessage = msg
                        )
                    }
                    emitMessage(msg)
                }
        }
    }

    fun pullDatabaseFromLanServer(config: LanSyncConfig, onRestartRequired: () -> Unit) {
        val saved = LanSyncManager.saveConfig(getApplication(), config.copy(role = LanDeviceRole.CLIENT))
        _lanSyncState.update {
            it.copy(config = saved, isBusy = true, isError = false, statusMessage = "Mengambil database master dari Server LAN...")
        }
        viewModelScope.launch {
            syncMutex.withLock {
                suppressAutoUpload = true
                LanSyncManager.pullAndRestoreDatabaseFromServer(getApplication(), saved)
                    .onSuccess { msg ->
                        if (saved.autoPullFromServerOnStart) {
                            LanSyncManager.setSkipNextAutoPull(getApplication(), true)
                        }
                        if (_pythonAnywhereState.value.config.autoRestoreOnStart) {
                            PythonAnywhereSqliteManager.setSkipNextAutoRestore(getApplication(), true)
                        }
                        val updated = LanSyncManager.saveConfig(
                            getApplication(),
                            saved.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = "Ambil DB dari Server sukses")
                        )
                        _lanSyncState.update {
                            it.copy(config = updated, isBusy = false, isError = false, statusMessage = msg)
                        }
                        emitMessage(msg)
                        onRestartRequired()
                    }
                    .onFailure { err ->
                        suppressAutoUpload = false
                        val msg = err.message ?: "Gagal mengambil database dari Server"
                        _lanSyncState.update { it.copy(isBusy = false, isError = true, statusMessage = msg) }
                        emitMessage(msg)
                    }
            }
        }
    }

    fun pushSalesToLanServer(config: LanSyncConfig) {
        val saved = LanSyncManager.saveConfig(getApplication(), config.copy(role = LanDeviceRole.CLIENT))
        _lanSyncState.update {
            it.copy(config = saved, isBusy = true, isError = false, statusMessage = "Mengirim transaksi penjualan ke Server LAN...")
        }
        viewModelScope.launch {
            val salesWithItems = withContext(Dispatchers.IO) { repo.getAllSalesWithItems() }
            if (salesWithItems.isEmpty()) {
                val msg = "Belum ada transaksi penjualan lokal untuk dikirim"
                _lanSyncState.update { it.copy(isBusy = false, isError = false, statusMessage = msg) }
                emitMessage(msg)
                return@launch
            }
            LanSyncManager.pushSalesToServer(saved, salesWithItems)
                .onSuccess { res ->
                    val msg = "Sinkronisasi penjualan selesai: ${res.importedCount} transaksi baru dikirim (${res.alreadySyncedCount} sudah ada di Server)"
                    val updated = LanSyncManager.saveConfig(
                        getApplication(),
                        saved.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = "Kirim ${res.importedCount} penjualan")
                    )
                    _lanSyncState.update {
                        it.copy(config = updated, isBusy = false, isError = false, statusMessage = msg)
                    }
                    emitMessage(msg)
                }
                .onFailure { err ->
                    val msg = err.message ?: "Gagal mengirim penjualan ke Server"
                    _lanSyncState.update { it.copy(isBusy = false, isError = true, statusMessage = msg) }
                    emitMessage(msg)
                }
        }
    }

    fun pushFullDatabaseToLanServer(config: LanSyncConfig) {
        val saved = LanSyncManager.saveConfig(getApplication(), config.copy(role = LanDeviceRole.CLIENT))
        _lanSyncState.update {
            it.copy(config = saved, isBusy = true, isError = false, statusMessage = "Mengirim database penuh ke Server LAN...")
        }
        viewModelScope.launch {
            syncMutex.withLock {
                LanSyncManager.pushFullDatabaseToServer(getApplication(), saved)
                    .onSuccess { msg ->
                        val updated = LanSyncManager.saveConfig(
                            getApplication(),
                            saved.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = "Kirim DB penuh ke Server")
                        )
                        _lanSyncState.update {
                            it.copy(config = updated, isBusy = false, isError = false, statusMessage = msg)
                        }
                        emitMessage(msg)
                    }
                    .onFailure { err ->
                        val msg = err.message ?: "Gagal mengirim database ke Server"
                        _lanSyncState.update { it.copy(isBusy = false, isError = true, statusMessage = msg) }
                        emitMessage(msg)
                    }
            }
        }
    }

    private suspend fun runLanAutoPullOnStartup(cfg: LanSyncConfig): Boolean = syncMutex.withLock {
        val ctx = getApplication<Application>()
        _lanSyncState.update {
            it.copy(isBusy = true, isError = false, statusMessage = "AutoSync LAN: Mengambil database dari Server...")
        }
        val res = LanSyncManager.pullAndRestoreDatabaseFromServer(ctx, cfg)
        if (res.isFailure) {
            val err = res.exceptionOrNull()?.message ?: "Server LAN tidak terjangkau"
            val msg = "Auto-ambil Server LAN dilewati: $err"
            _lanSyncState.update { it.copy(isBusy = false, isError = true, statusMessage = msg) }
            emitMessage(msg)
            return@withLock false
        }
        LanSyncManager.setSkipNextAutoPull(ctx, true)
        if (_pythonAnywhereState.value.config.autoRestoreOnStart) {
            PythonAnywhereSqliteManager.setSkipNextAutoRestore(ctx, true)
        }
        val updated = LanSyncManager.saveConfig(
            ctx,
            cfg.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = "Auto-Ambil Server LAN sukses")
        )
        _lanSyncState.update {
            it.copy(
                config = updated,
                isBusy = false,
                isError = false,
                statusMessage = "Database disinkronkan dari Server LAN"
            )
        }
        true
    }

    private fun restartLanRealtimeSyncLoopIfNeeded() {
        lanRealtimeJob?.cancel()
        lanRealtimeJob = null
        val cfg = _lanSyncState.value.config
        if (cfg.role != LanDeviceRole.CLIENT ||
            !cfg.autoSyncAllMenusRealtime ||
            !LanSyncManager.hasValidClientCredentials(cfg)
        ) {
            _lanSyncState.update { it.copy(isRealtimeConnected = false) }
            return
        }

        lanRealtimeJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val activeCfg = _lanSyncState.value.config
                if (activeCfg.role != LanDeviceRole.CLIENT ||
                    !activeCfg.autoSyncAllMenusRealtime ||
                    !LanSyncManager.hasValidClientCredentials(activeCfg)
                ) {
                    _lanSyncState.update { it.copy(isRealtimeConnected = false) }
                    break
                }

                if (lastKnownServerRevision <= 0L) {
                    val pullOk = pullLatestStateFromServerRealtime(activeCfg)
                    if (!pullOk) {
                        delay(2500L)
                        continue
                    }
                }

                val eventRes = LanSyncManager.waitForServerEvents(
                    config = activeCfg,
                    sinceRevision = lastKnownServerRevision,
                    waitMs = 12_000L
                )
                eventRes.onSuccess { (changed, rev) ->
                    _lanSyncState.update {
                        it.copy(isRealtimeConnected = true, serverRevision = rev, isError = false)
                    }
                    val hasPendingWork = LanSyncManager.getPendingSaleInvoices(getApplication()).isNotEmpty() ||
                        hasPendingLanTables()
                    if (changed && rev != lastKnownServerRevision) {
                        pullLatestStateFromServerRealtime(activeCfg, expectedRev = rev)
                    } else if (hasPendingWork) {
                        syncMutex.withLock {
                            flushPendingClientSalesLocked(activeCfg)
                            flushPendingLanTablesLocked(activeCfg)
                        }
                    }
                }.onFailure {
                    _lanSyncState.update { it.copy(isRealtimeConnected = false) }
                    delay(2500L)
                }
            }
        }
    }

    private fun hasPendingLanTables(): Boolean = synchronized(pendingLanTablesLock) {
        pendingLanTables.isNotEmpty()
    }

    private suspend fun flushPendingClientSalesLocked(cfg: LanSyncConfig): Boolean {
        val ctx = getApplication<Application>()
        val pendingInvoices = LanSyncManager.getPendingSaleInvoices(ctx)
        if (pendingInvoices.isEmpty()) return true

        val pendingSet = pendingInvoices.toSet()
        val allSales = repo.getAllSalesWithItems()
        val toPush = allSales.filter { it.first.invoiceNo in pendingSet }
        if (toPush.isEmpty()) {
            LanSyncManager.removePendingSaleInvoices(ctx, pendingInvoices)
            return true
        }

        val res = LanSyncManager.pushSalesToServer(cfg, toPush)
        return res.fold(
            onSuccess = { importRes ->
                LanSyncManager.removePendingSaleInvoices(ctx, toPush.map { it.first.invoiceNo })
                if (importRes.revision > 0L) {
                    lastKnownServerRevision = maxOf(lastKnownServerRevision, importRes.revision)
                }
                val note = "Auto-kirim ${toPush.size} transaksi ke Server (${importRes.importedCount} baru)"
                val updated = LanSyncManager.saveConfig(
                    ctx,
                    cfg.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = note)
                )
                _lanSyncState.update {
                    it.copy(
                        config = updated,
                        isRealtimeConnected = true,
                        serverRevision = if (importRes.revision > 0L) importRes.revision else it.serverRevision,
                        statusMessage = note,
                        isError = false
                    )
                }
                true
            },
            onFailure = { err ->
                _lanSyncState.update {
                    it.copy(
                        isRealtimeConnected = false,
                        statusMessage = "Auto-kirim transaksi tertunda: ${err.message ?: "Server offline"}",
                        isError = true
                    )
                }
                false
            }
        )
    }

    private suspend fun flushPendingLanTablesLocked(cfg: LanSyncConfig): Boolean {
        val tablesToPush = synchronized(pendingLanTablesLock) {
            if (pendingLanTables.isEmpty()) emptySet()
            else pendingLanTables.toSet().also { pendingLanTables.clear() }
        }
        if (tablesToPush.isEmpty()) return true

        val snapshot = repo.exportFullLanState()
        val pushRes = LanSyncManager.pushTablesSyncToServer(cfg, tablesToPush, snapshot)
        return pushRes.fold(
            onSuccess = { newRev ->
                if (newRev > 0L) {
                    lastKnownServerRevision = maxOf(lastKnownServerRevision, newRev)
                }
                val note = "AutoSync ${tablesToPush.size} tabel ke Server (Rev #$newRev)"
                val updatedCfg = LanSyncManager.saveConfig(
                    getApplication(),
                    cfg.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = note)
                )
                _lanSyncState.update {
                    it.copy(
                        config = updatedCfg,
                        isRealtimeConnected = true,
                        serverRevision = if (newRev > 0L) newRev else it.serverRevision,
                        statusMessage = note,
                        isError = false
                    )
                }
                true
            },
            onFailure = { err ->
                synchronized(pendingLanTablesLock) {
                    pendingLanTables.addAll(tablesToPush)
                }
                _lanSyncState.update {
                    it.copy(
                        isRealtimeConnected = false,
                        statusMessage = "AutoSync real-time tertunda: ${err.message ?: "Server offline"}",
                        isError = true
                    )
                }
                false
            }
        )
    }

    private suspend fun applyFullStateFromServerLocked(
        cfg: LanSyncConfig,
        expectedRevision: Long? = null
    ): Boolean {
        val ctx = getApplication<Application>()
        if (checkoutInProgressCount.get() > 0 ||
            LanSyncManager.getPendingSaleInvoices(ctx).isNotEmpty() ||
            hasPendingLanTables()
        ) {
            return false
        }
        if (expectedRevision != null && expectedRevision <= lastKnownServerRevision) {
            return true
        }
        val seqBefore = localMutationSeq
        val res = LanSyncManager.fetchFullLanState(cfg)
        if (res.isFailure) {
            _lanSyncState.update { it.copy(isRealtimeConnected = false) }
            return false
        }
        // Re-check after network call so in-flight local edits/checkouts are never overwritten
        if (checkoutInProgressCount.get() > 0 ||
            LanSyncManager.getPendingSaleInvoices(ctx).isNotEmpty() ||
            hasPendingLanTables() ||
            localMutationSeq != seqBefore
        ) {
            return false
        }
        val (rev, snapshot) = res.getOrThrow()
        serverSyncSuppressionCount.incrementAndGet()
        suppressLanTableSyncUntilMs = Long.MAX_VALUE
        try {
            repo.applyFullLanStateFromServer(snapshot)
        } finally {
            val guardUntil = System.currentTimeMillis() + 250L
            suppressObserverUntilMs = guardUntil
            suppressLanTableSyncUntilMs = guardUntil
            serverSyncSuppressionCount.decrementAndGet()
        }
        lastKnownServerRevision = maxOf(lastKnownServerRevision, rev)
        val note = "Sync real-time semua menu (Rev #$rev)"
        val updatedCfg = LanSyncManager.saveConfig(
            ctx,
            cfg.copy(lastSyncAt = System.currentTimeMillis(), lastSyncNote = note)
        )
        _lanSyncState.update {
            it.copy(
                config = updatedCfg,
                isRealtimeConnected = true,
                serverRevision = rev,
                statusMessage = note,
                isError = false
            )
        }
        return true
    }

    private suspend fun pullLatestStateFromServerRealtime(
        cfg: LanSyncConfig,
        expectedRev: Long? = null
    ): Boolean {
        return syncMutex.withLock {
            if (checkoutInProgressCount.get() > 0) {
                return@withLock false
            }
            if (!flushPendingClientSalesLocked(cfg)) {
                return@withLock false
            }
            if (!flushPendingLanTablesLocked(cfg)) {
                return@withLock false
            }
            if (expectedRev != null && expectedRev <= lastKnownServerRevision) {
                return@withLock true
            }
            applyFullStateFromServerLocked(cfg, expectedRevision = expectedRev)
        }
    }

    private suspend fun handleLocalChangeForLanRealtime() {
        val cfg = _lanSyncState.value.config
        if (cfg.role == LanDeviceRole.SERVER && LanServerRuntime.isRunning()) {
            val tablesToPush = synchronized(pendingLanTablesLock) {
                if (pendingLanTables.isEmpty()) emptySet()
                else pendingLanTables.toSet().also { pendingLanTables.clear() }
            }
            if (tablesToPush.isEmpty()) return
            val newRev = LanServerRuntime.notifyLocalDataChanged()
            LanServerRuntime.appendLog("Perubahan lokal (${tablesToPush.joinToString()}) -> siaran Rev #$newRev")
            _lanSyncState.update { it.copy(serverRevision = newRev) }
            return
        }

        if (cfg.role == LanDeviceRole.CLIENT &&
            cfg.autoSyncAllMenusRealtime &&
            LanSyncManager.hasValidClientCredentials(cfg)
        ) {
            syncMutex.withLock {
                val activeCfg = _lanSyncState.value.config
                if (!flushPendingClientSalesLocked(activeCfg)) {
                    return@withLock
                }
                flushPendingLanTablesLocked(activeCfg)
            }
        }
    }

    companion object {
        fun canRoleEditProducts(role: String?): Boolean =
            !role.equals("KASIR", ignoreCase = true)

        fun canRoleEditCashflow(role: String?): Boolean =
            !role.equals("KASIR", ignoreCase = true)

        fun canRoleViewProfit(role: String?): Boolean =
            !role.equals("KASIR", ignoreCase = true)

        fun addProductToPurchaseCart(
            current: List<CartItemUi>,
            product: ProductEntity
        ): List<CartItemUi> {
            val existing = current.firstOrNull { it.product.id == product.id }
            return if (existing != null) {
                current.map {
                    if (it.product.id == product.id) it.copy(qty = it.qty + 1) else it
                }
            } else {
                current + CartItemUi(
                    product = product,
                    qty = 1,
                    unitPrice = product.buyPrice.coerceAtLeast(0L)
                )
            }
        }

        fun updatePurchaseCartLine(
            current: List<CartItemUi>,
            productId: Long,
            newQty: Int,
            newBuyPrice: Long? = null
        ): List<CartItemUi> {
            if (newQty <= 0) {
                return current.filterNot { it.product.id == productId }
            }
            return current.map { item ->
                if (item.product.id == productId) {
                    item.copy(
                        qty = newQty,
                        unitPrice = (newBuyPrice ?: item.unitPrice).coerceAtLeast(0L)
                    )
                } else {
                    item
                }
            }
        }

        fun buildPurchaseLineRequests(cart: List<CartItemUi>): List<PurchaseLineRequest> =
            cart.filter { it.qty > 0 }.map {
                PurchaseLineRequest(
                    product = it.product,
                    qty = it.qty,
                    buyPrice = it.unitPrice.coerceAtLeast(0L)
                )
            }
    }
}
