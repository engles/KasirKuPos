package com.kasirkupos

import com.kasirkupos.data.local.CashboxEntity
import com.kasirkupos.data.local.SaleEntity
import com.kasirkupos.data.local.SaleItemEntity
import com.kasirkupos.data.local.StoreSettingsEntity
import com.kasirkupos.ui.navigation.AppScreen
import com.kasirkupos.ui.navigation.RoleMenuDefaults
import com.kasirkupos.ui.screens.resolveCashboxIdForPaymentMethod
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.LanDeviceRole
import com.kasirkupos.util.LanSyncConfig
import com.kasirkupos.util.LanSyncManager
import com.kasirkupos.util.LocalSqliteBackupManager
import com.kasirkupos.util.PythonAnywhereConfig
import com.kasirkupos.util.PythonAnywhereMode
import com.kasirkupos.util.PythonAnywhereSqliteManager
import com.kasirkupos.util.ReceiptPdfHelper
import com.kasirkupos.util.ReceiptShareHelper
import com.kasirkupos.util.ReportPdfHelper
import com.kasirkupos.util.formatReceiptFooterTimestamp
import com.kasirkupos.util.formatRupiah
import com.kasirkupos.util.normalizePhoneForWhatsApp
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun formatRupiah_formatsPositiveAndNegativeCorrectly() {
    assertEquals("Rp 15.000", formatRupiah(15000L))
    assertEquals("-Rp 5.000", formatRupiah(-5000L))
  }

  @Test
  fun normalizePhoneForWhatsApp_convertsIndonesianLeadingZero() {
    assertEquals("6281234567890", normalizePhoneForWhatsApp("0812-3456-7890"))
    assertEquals("6281234567890", normalizePhoneForWhatsApp("81234567890"))
  }

  @Test
  fun roleMenuDefaults_resolvesDifferentPermissionsPerRole() {
    val settings = StoreSettingsEntity(
      ownerMenuKeys = "ALL",
      adminMenuKeys = "penjualan,data_produk,laporan_harian",
      kasirMenuKeys = "penjualan,laporan_harian"
    )
    val ownerKeys = RoleMenuDefaults.resolveEnabledKeys("OWNER", settings)
    val adminKeys = RoleMenuDefaults.resolveEnabledKeys("ADMIN", settings)
    val kasirKeys = RoleMenuDefaults.resolveEnabledKeys("KASIR", settings)

    assertTrue(ownerKeys.contains(AppScreen.RESET_DATA.menuKey))
    assertTrue(adminKeys.contains(AppScreen.DATA_PRODUK.menuKey))
    assertFalse(adminKeys.contains(AppScreen.RESET_DATA.menuKey))
    assertFalse(kasirKeys.contains(AppScreen.DATA_PRODUK.menuKey))
    assertTrue(kasirKeys.contains(AppScreen.PENJUALAN.menuKey))
  }

  @Test
  fun kasirRole_cannotEditCashflowOrProducts() {
    assertFalse(PosViewModel.canRoleEditCashflow("KASIR"))
    assertFalse(PosViewModel.canRoleEditCashflow("kasir"))
    assertTrue(PosViewModel.canRoleEditCashflow("OWNER"))
    assertTrue(PosViewModel.canRoleEditCashflow("ADMIN"))
    assertFalse(PosViewModel.canRoleEditProducts("KASIR"))
    assertFalse(PosViewModel.canRoleEditProducts("kasir"))
    assertTrue(PosViewModel.canRoleEditProducts("OWNER"))
    assertTrue(PosViewModel.canRoleEditProducts("ADMIN"))
    assertTrue(RoleMenuDefaults.KASIR_DEFAULT.contains(AppScreen.DATA_PRODUK.menuKey))
    assertFalse(RoleMenuDefaults.KASIR_DEFAULT.contains(AppScreen.PENGELUARAN_UMUM.menuKey))
    assertFalse(RoleMenuDefaults.KASIR_DEFAULT.contains(AppScreen.PEMINDAHAN_SALDO.menuKey))
  }

  @Test
  fun receiptText_omitsQueueStatusAndPriceLevel_showsTaglineAboveAddressAndFooterTimestamp() {
    val cal = Calendar.getInstance().apply {
      set(2026, Calendar.DECEMBER, 14, 16, 30, 0)
    }
    val settings = StoreSettingsEntity(
      storeName = "Toko Uji",
      tagline = "Belanja Hemat Harian",
      address = "Jl. Merdeka No. 88",
      city = "Jakarta"
    )
    val sale = SaleEntity(
      invoiceNo = "INV-001",
      queueNumber = "A099",
      customerId = null,
      customerName = "Budi",
      priceLevelName = "Grosir",
      subtotal = 10000L,
      discountAmount = 0L,
      taxAmount = 0L,
      total = 10000L,
      paidAmount = 10000L,
      changeAmount = 0L,
      paymentMethod = "TUNAI",
      cashboxId = 1L,
      operatorName = "Kasir",
      status = "LUNAS",
      timestamp = cal.timeInMillis
    )
    val items = listOf(
      SaleItemEntity(
        saleId = 1L,
        productId = 1L,
        productName = "Kopi Susu",
        barcode = "123",
        qty = 1,
        unitPrice = 10000L,
        costPrice = 6000L,
        subtotal = 10000L
      )
    )
    val text = ReceiptShareHelper.formatReceiptText(settings, sale, items)
    assertFalse(text.contains("A099"))
    assertFalse(text.contains("Antrian"))
    assertFalse(text.contains("Status"))
    assertFalse(text.contains("Grosir"))
    assertTrue(text.contains("INV-001"))
    assertTrue(text.contains("Kopi Susu"))
    val taglineIdx = text.indexOf("Belanja Hemat Harian")
    val addrIdx = text.indexOf("Jl. Merdeka No. 88")
    assertTrue(taglineIdx >= 0 && addrIdx > taglineIdx)
    assertEquals("Di Cetak: 14/12/2026 16:30", formatReceiptFooterTimestamp(cal.timeInMillis))
    assertTrue(text.trimEnd().endsWith("Di Cetak: 14/12/2026 16:30"))
  }

  @Test
  fun pdfWrapText_preservesFullTextWithoutTruncation() {
    val longFooter = "Barang yang sudah dibeli tidak dapat ditukar kecuali syarat berlaku."
    val lines = ReceiptPdfHelper.wrapTextByWidth(longFooter, maxWidth = 100f) { s -> s.length * 4f }
    assertTrue(lines.size > 1)
    assertTrue(lines.all { it.length * 4f <= 100f })
    assertEquals(longFooter, lines.joinToString(" "))
  }

  @Test
  fun resolveCashboxForPaymentMethod_selectsBankAndQrisProperly() {
    val cashboxes = listOf(
      CashboxEntity(id = 1, name = "Laci Kasir (Tunai)", type = "TUNAI", balance = 1000L),
      CashboxEntity(id = 2, name = "Rekening Bank BCA", type = "BANK", balance = 5000L),
      CashboxEntity(id = 3, name = "QRIS / E-Wallet", type = "EWALLET", balance = 2000L)
    )
    assertEquals(2L, resolveCashboxIdForPaymentMethod("TRANSFER", cashboxes, fallbackId = 1L))
    assertEquals(3L, resolveCashboxIdForPaymentMethod("QRIS", cashboxes, fallbackId = 1L))
    assertEquals(1L, resolveCashboxIdForPaymentMethod("TUNAI", cashboxes, fallbackId = 2L))
  }

  @Test
  fun pythonAnywhereValidation_enforcesHttpsAndSafePathsAndReadOnlyQueries() {
    assertTrue(PythonAnywhereSqliteManager.validateHttpsUrl("https://tokoberkah.pythonanywhere.com/").isSuccess)
    assertTrue(PythonAnywhereSqliteManager.validateHttpsUrl("http://tokoberkah.pythonanywhere.com").isFailure)
    assertTrue(PythonAnywhereSqliteManager.validateHttpsUrl("https://127.0.0.1/api").isFailure)
    assertTrue(PythonAnywhereSqliteManager.validateHttpsUrl("https://192.168.1.5/api").isFailure)

    assertEquals(
      "/home/tokoberkah/kasirku_pos.db",
      PythonAnywhereSqliteManager.normalizeRemoteFilePath("", "tokoberkah").getOrNull()
    )
    assertTrue(PythonAnywhereSqliteManager.normalizeRemoteFilePath("/home/../etc/passwd", "tokoberkah").isFailure)

    assertTrue(PythonAnywhereSqliteManager.isReadOnlySqlQuery("SELECT * FROM products LIMIT 10;"))
    assertTrue(PythonAnywhereSqliteManager.isReadOnlySqlQuery("  -- comment\nPRAGMA table_info(sales)"))
    assertFalse(PythonAnywhereSqliteManager.isReadOnlySqlQuery("DROP TABLE products"))
    assertFalse(PythonAnywhereSqliteManager.isReadOnlySqlQuery("SELECT 1; DELETE FROM sales"))

    val validHeader = "SQLite format 3\u0000extra".toByteArray(Charsets.US_ASCII)
    assertTrue(PythonAnywhereSqliteManager.isValidSqliteHeader(validHeader))
    assertFalse(PythonAnywhereSqliteManager.isValidSqliteHeader("<html>error</html>".toByteArray()))
    assertFalse(RoleMenuDefaults.KASIR_DEFAULT.contains(AppScreen.DATABASE_PYTHONANYWHERE.menuKey))
  }

  @Test
  fun localSqliteBackupManager_generatesBackupFilenameAndValidatesRequiredTables() {
    val name = LocalSqliteBackupManager.defaultBackupFileName(1765770600000L)
    assertTrue(name.startsWith("kasirku_pos_backup_"))
    assertTrue(name.endsWith(".db"))

    val missingNone = LocalSqliteBackupManager.validateRequiredKasirKuTables(
      listOf("products", "sales", "cashboxes", "operators", "store_settings", "customers")
    )
    assertTrue(missingNone.isEmpty())

    val missingSome = LocalSqliteBackupManager.validateRequiredKasirKuTables(listOf("products", "sales"))
    assertEquals(listOf("cashboxes", "operators", "store_settings"), missingSome)
  }

  @Test
  fun pythonAnywhereAutoSync_defaultsDisabledAndValidatesCredentialsPerMode() {
    val defaults = PythonAnywhereConfig()
    assertFalse(defaults.autoUploadEnabled)
    assertFalse(defaults.autoRestoreOnStart)
    assertFalse(defaults.autoDownloadAndRestore)
    assertFalse(PythonAnywhereSqliteManager.hasValidSyncCredentials(defaults))

    val validFiles = PythonAnywhereConfig(
      mode = PythonAnywhereMode.FILES_API,
      username = "kasirkupos",
      apiToken = "secret-token"
    )
    assertTrue(PythonAnywhereSqliteManager.hasValidSyncCredentials(validFiles))

    val invalidFiles = validFiles.copy(username = "")
    assertFalse(PythonAnywhereSqliteManager.hasValidSyncCredentials(invalidFiles))

    val validWebApp = PythonAnywhereConfig(
      mode = PythonAnywhereMode.WEB_APP,
      webAppUrl = "https://kasirkupos.pythonanywhere.com",
      apiToken = "secret-token"
    )
    assertTrue(PythonAnywhereSqliteManager.hasValidSyncCredentials(validWebApp))

    val insecureWebApp = validWebApp.copy(webAppUrl = "http://kasirkupos.pythonanywhere.com")
    assertFalse(PythonAnywhereSqliteManager.hasValidSyncCredentials(insecureWebApp))
  }

  @Test
  fun lanSyncManager_enforcesPrivateLanAddressesAndRoundTripsSalesJson() {
    assertTrue(LanSyncManager.isPrivateOrLocalLanHost("192.168.1.20"))
    assertTrue(LanSyncManager.isPrivateOrLocalLanHost("10.0.0.5"))
    assertTrue(LanSyncManager.isPrivateOrLocalLanHost("172.16.4.8"))
    assertTrue(LanSyncManager.isPrivateOrLocalLanHost("kasirku.local"))
    assertFalse(LanSyncManager.isPrivateOrLocalLanHost("169.254.169.254"))
    assertFalse(LanSyncManager.isPrivateOrLocalLanHost("8.8.8.8"))
    assertFalse(LanSyncManager.isPrivateOrLocalLanHost("example.com"))

    val normalized = LanSyncManager.normalizeAndValidateLanUrl("192.168.1.15").getOrThrow()
    assertEquals("http://192.168.1.15:8765/", normalized.toString())
    assertTrue(LanSyncManager.normalizeAndValidateLanUrl("https://evil.example.com:8765").isFailure)
    assertTrue(LanSyncManager.isValidPort(8765))
    assertFalse(LanSyncManager.isValidPort(80))

    val token = LanSyncManager.generateSecureToken()
    assertEquals(8, token.length)
    assertTrue(
      LanSyncManager.hasValidClientCredentials(
        LanSyncConfig(role = LanDeviceRole.CLIENT, clientTargetUrl = "192.168.1.15:8765", lanToken = token)
      )
    )
    assertFalse(
      LanSyncManager.hasValidClientCredentials(
        LanSyncConfig(role = LanDeviceRole.CLIENT, clientTargetUrl = "https://example.com", lanToken = token)
      )
    )
    assertFalse(RoleMenuDefaults.KASIR_DEFAULT.contains(AppScreen.JARINGAN_LOKAL.menuKey))
  }

  @Test
  fun lanRealtimeAllMenus_defaultsEnabledAndCoversAll18Tables() {
    val defaultCfg = LanSyncConfig()
    assertTrue(defaultCfg.autoSyncAllMenusRealtime)
    assertEquals(18, com.kasirkupos.util.LanHttpServer.VALID_TABLE_NAMES.size)
    assertTrue(
      com.kasirkupos.util.LanHttpServer.VALID_TABLE_NAMES.containsAll(
        listOf(
          "categories", "price_levels", "product_prices", "products",
          "discount_packages", "stock_movements", "customers", "suppliers",
          "operators", "cashboxes", "cash_flows", "sales", "sale_items",
          "purchases", "purchase_items", "returns", "debts_receivables", "store_settings"
        )
      )
    )
    val emptySnapshot = com.kasirkupos.util.LanFullStateSnapshot()
    assertTrue(emptySnapshot.products.isEmpty())
    assertTrue(emptySnapshot.sales.isEmpty())
    assertTrue(emptySnapshot.purchases.isEmpty())
    assertTrue(emptySnapshot.returns.isEmpty())
    assertEquals(null, emptySnapshot.storeSettings)
  }

  @Test
  fun concurrentQueueResolution_avoidsDuplicateQueueNumbersOnCollision() {
    val used = setOf("A-005", "A-006")
    val (resolvedCollision, nextCounter) = com.kasirkupos.data.repository.PosRepository.resolveCollisionFreeQueueLabel(
      candidateQueue = "A-006",
      usedLabelsUpper = used,
      currentCounter = 6,
      queuePrefix = "A"
    )
    assertEquals("A-007", resolvedCollision)
    assertEquals(7, nextCounter)

    val (keptUnique, advancedCounter) = com.kasirkupos.data.repository.PosRepository.resolveCollisionFreeQueueLabel(
      candidateQueue = "A-008",
      usedLabelsUpper = used,
      currentCounter = 6,
      queuePrefix = "A"
    )
    assertEquals("A-008", keptUnique)
    assertEquals(8, advancedCounter)
  }

  @Test
  fun salesReportAggregator_computesItemProfitAndTopSellingProducts() {
    assertFalse(PosViewModel.canRoleViewProfit("KASIR"))
    assertFalse(PosViewModel.canRoleViewProfit("kasir"))
    assertTrue(PosViewModel.canRoleViewProfit("OWNER"))
    assertTrue(PosViewModel.canRoleViewProfit("ADMIN"))
    assertTrue(RoleMenuDefaults.KASIR_DEFAULT.contains(AppScreen.LAPORAN_PENJUALAN.menuKey))

    val now = System.currentTimeMillis()
    val sales = listOf(
      SaleEntity(
        id = 1L, invoiceNo = "INV-1", queueNumber = "A-001", customerId = null,
        customerName = "Umum", subtotal = 46000L, discountAmount = 0L, taxAmount = 0L,
        total = 46000L, paidAmount = 50000L, changeAmount = 4000L, paymentMethod = "TUNAI",
        cashboxId = 1L, operatorName = "Kasir", timestamp = now
      ),
      SaleEntity(
        id = 2L, invoiceNo = "INV-2", queueNumber = "A-002", customerId = null,
        customerName = "Budi", subtotal = 20000L, discountAmount = 0L, taxAmount = 0L,
        total = 20000L, paidAmount = 20000L, changeAmount = 0L, paymentMethod = "QRIS",
        cashboxId = 3L, operatorName = "Owner", timestamp = now
      )
    )
    val items = listOf(
      SaleItemEntity(
        id = 1L, saleId = 1L, productId = 10L, productName = "Kopi Susu",
        barcode = "111", qty = 2, returnedQty = 0, unitPrice = 18000L, costPrice = 11000L, subtotal = 36000L
      ),
      SaleItemEntity(
        id = 2L, saleId = 1L, productId = 20L, productName = "Air Mineral",
        barcode = "222", qty = 2, returnedQty = 0, unitPrice = 5000L, costPrice = 2500L, subtotal = 10000L
      ),
      SaleItemEntity(
        id = 3L, saleId = 2L, productId = 20L, productName = "Air Mineral",
        barcode = "222", qty = 5, returnedQty = 1, unitPrice = 5000L, costPrice = 2500L, subtotal = 25000L
      )
    )

    val snapshot = com.kasirkupos.ui.screens.SalesReportAggregator.build(
      sales = sales,
      saleItems = items,
      period = com.kasirkupos.ui.screens.SalesReportPeriod.HARI_INI,
      query = "",
      referenceTimeMs = now
    )

    // Air Mineral netQty = 2 + (5 - 1) = 6; Kopi Susu netQty = 2
    assertEquals(2, snapshot.itemSummaries.size)
    val top = snapshot.topSellingProducts.first()
    assertEquals("Air Mineral", top.productName)
    assertEquals(6, top.netQty)
    assertEquals(30000L, top.totalSell)
    assertEquals(15000L, top.totalCost)
    assertEquals(15000L, top.totalProfit)

    // Total across both products: revenue = 36000 + 30000 = 66000; cost = 22000 + 15000 = 37000; profit = 29000
    assertEquals(66000L, snapshot.totalRevenue)
    assertEquals(37000L, snapshot.totalCost)
    assertEquals(29000L, snapshot.totalProfit)
    assertEquals(8, snapshot.totalNetQty)
  }

  @Test
  fun lanSyncedSaleItem_resolvesProductByIdBarcodeAndNameFallback() {
    val serverProducts = listOf(
      com.kasirkupos.data.local.ProductEntity(
        id = 101L, barcode = "8991001", sku = "SKU-1", name = "Minyak Kita 1L",
        categoryId = 1L, buyPrice = 15000L, sellPrice = 18000L, stock = 10
      ),
      com.kasirkupos.data.local.ProductEntity(
        id = 102L, barcode = "", sku = "SKU-2", name = "Gula Pasir 1Kg",
        categoryId = 1L, buyPrice = 14000L, sellPrice = 17000L, stock = 20
      )
    )

    // Matches by exact ID when consistent
    val byId = com.kasirkupos.data.repository.PosRepository.resolveProductForSyncedSaleItem(
      products = serverProducts, productId = 101L, barcode = "8991001", productName = "Minyak Kita 1L"
    )
    assertEquals(101L, byId?.id)

    // Falls back to barcode when Client/Server product IDs differ
    val byBarcode = com.kasirkupos.data.repository.PosRepository.resolveProductForSyncedSaleItem(
      products = serverProducts, productId = 999L, barcode = "8991001", productName = "Minyak Kita"
    )
    assertEquals(101L, byBarcode?.id)

    // Falls back to product name when barcode is empty and IDs differ
    val byName = com.kasirkupos.data.repository.PosRepository.resolveProductForSyncedSaleItem(
      products = serverProducts, productId = 888L, barcode = "", productName = "gula pasir 1kg"
    )
    assertEquals(102L, byName?.id)
  }

  @Test
  fun salesReportAggregator_sortsPerNotaByQueueNumberDescending() {
    val now = System.currentTimeMillis()
    val sales = listOf(
      SaleEntity(
        id = 1L, invoiceNo = "INV-1", queueNumber = "A-002", customerId = null,
        customerName = "Umum", subtotal = 10000L, discountAmount = 0L, taxAmount = 0L,
        total = 10000L, paidAmount = 10000L, changeAmount = 0L, paymentMethod = "TUNAI",
        cashboxId = 1L, operatorName = "Kasir", timestamp = now + 3000L
      ),
      SaleEntity(
        id = 2L, invoiceNo = "INV-2", queueNumber = "A-010", customerId = null,
        customerName = "Umum", subtotal = 10000L, discountAmount = 0L, taxAmount = 0L,
        total = 10000L, paidAmount = 10000L, changeAmount = 0L, paymentMethod = "TUNAI",
        cashboxId = 1L, operatorName = "Kasir", timestamp = now + 1000L
      ),
      SaleEntity(
        id = 3L, invoiceNo = "INV-3", queueNumber = "A-100", customerId = null,
        customerName = "Umum", subtotal = 10000L, discountAmount = 0L, taxAmount = 0L,
        total = 10000L, paidAmount = 10000L, changeAmount = 0L, paymentMethod = "TUNAI",
        cashboxId = 1L, operatorName = "Kasir", timestamp = now
      ),
      SaleEntity(
        id = 4L, invoiceNo = "INV-4", queueNumber = "A-001", customerId = null,
        customerName = "Umum", subtotal = 10000L, discountAmount = 0L, taxAmount = 0L,
        total = 10000L, paidAmount = 10000L, changeAmount = 0L, paymentMethod = "TUNAI",
        cashboxId = 1L, operatorName = "Kasir", timestamp = now + 5000L
      )
    )

    val sorted = com.kasirkupos.ui.screens.SalesReportAggregator.sortByQueueNumberDesc(sales)
    assertEquals(listOf("A-100", "A-010", "A-002", "A-001"), sorted.map { it.queueNumber })

    val snapshot = com.kasirkupos.ui.screens.SalesReportAggregator.build(
      sales = sales,
      saleItems = emptyList(),
      period = com.kasirkupos.ui.screens.SalesReportPeriod.HARI_INI,
      query = "",
      referenceTimeMs = now
    )
    assertEquals(listOf("A-100", "A-010", "A-002", "A-001"), snapshot.filteredSales.map { it.queueNumber })
  }

  @Test
  fun reportPdfHelper_buildsDailyAndSalesMetricsRespectingRoleVisibility() {
    val kasirDaily = ReportPdfHelper.buildDailySummaryMetrics(
      totalOmzet = 150000L,
      todayExpenses = 25000L,
      salesCount = 3,
      totalHutang = 10000L,
      totalPiutang = 20000L,
      totalCost = 90000L,
      totalProfit = 60000L,
      showCostAndProfit = false
    )
    assertEquals(6, kasirDaily.size)
    assertFalse(kasirDaily.any { it.label.contains("Harga Beli") || it.label.contains("Laba") })

    val ownerDaily = ReportPdfHelper.buildDailySummaryMetrics(
      totalOmzet = 150000L,
      todayExpenses = 25000L,
      salesCount = 3,
      totalHutang = 10000L,
      totalPiutang = 20000L,
      totalCost = 90000L,
      totalProfit = 60000L,
      showCostAndProfit = true
    )
    assertEquals(8, ownerDaily.size)
    assertTrue(ownerDaily.any { it.label == "Total Harga Beli" })
    assertTrue(ownerDaily.any { it.label == "Total Laba Penjualan" })

    val snapshot = com.kasirkupos.ui.screens.SalesReportSnapshot(
      filteredSales = emptyList(),
      itemsBySale = emptyMap(),
      itemSummaries = emptyList(),
      topSellingProducts = emptyList(),
      totalRevenue = 200000L,
      totalCost = 120000L,
      totalProfit = 80000L,
      totalNetQty = 10
    )
    val kasirSales = ReportPdfHelper.buildSalesSummaryMetrics(snapshot, showCostAndProfit = false)
    assertEquals(2, kasirSales.size)
    assertFalse(kasirSales.any { it.label.contains("Harga Beli") || it.label.contains("Laba") })

    val ownerSales = ReportPdfHelper.buildSalesSummaryMetrics(snapshot, showCostAndProfit = true)
    assertEquals(4, ownerSales.size)
    assertTrue(ownerSales.any { it.label == "Total Harga Beli" })
    assertTrue(ownerSales.any { it.label == "Total Laba" })
  }

  @Test
  fun validateSaleReturnStock_validatesAvailabilityAndDuplicateProductLines() {
    val product = com.kasirkupos.data.local.ProductEntity(
      id = 10L,
      barcode = "111",
      sku = "SKU-10",
      name = "Beras 5Kg",
      categoryId = 1L,
      buyPrice = 60000L,
      sellPrice = 72000L,
      stock = 3
    )
    val productsById = mapOf(10L to product)
    val item1 = SaleItemEntity(
      id = 1L, saleId = 1L, productId = 10L, productName = "Beras 5Kg",
      barcode = "111", qty = 5, returnedQty = 0, unitPrice = 72000L, costPrice = 60000L, subtotal = 360000L
    )
    val item2 = SaleItemEntity(
      id = 2L, saleId = 1L, productId = 10L, productName = "Beras 5Kg",
      barcode = "111", qty = 2, returnedQty = 0, unitPrice = 72000L, costPrice = 60000L, subtotal = 144000L
    )

    // Sufficient stock -> null error
    assertEquals(
      null,
      com.kasirkupos.data.repository.PosRepository.validateSaleReturnStock(listOf(item1 to 3), productsById)
    )

    // Single line exceeds stock -> descriptive error
    val overSingle = com.kasirkupos.data.repository.PosRepository.validateSaleReturnStock(
      listOf(item1 to 4),
      productsById
    )
    assertTrue(overSingle != null && overSingle.contains("tidak mencukupi"))

    // Two lines of same product sum to 4 > stock 3 -> descriptive error
    val overAggregated = com.kasirkupos.data.repository.PosRepository.validateSaleReturnStock(
      listOf(item1 to 2, item2 to 2),
      productsById
    )
    assertTrue(overAggregated != null && overAggregated.contains("tidak mencukupi"))

    // Missing product -> descriptive error
    val missing = com.kasirkupos.data.repository.PosRepository.validateSaleReturnStock(
      listOf(item1 to 1),
      emptyMap()
    )
    assertTrue(missing != null && missing.contains("tidak ditemukan"))
  }

  @Test
  fun salesReportAggregator_ignoresLegacyReturBarangOnlyReturns() {
    val now = System.currentTimeMillis()
    val sale = SaleEntity(
      id = 1L, invoiceNo = "INV-EX", queueNumber = "A-001", customerId = null,
      customerName = "Umum", subtotal = 50000L, discountAmount = 0L, taxAmount = 0L,
      total = 50000L, paidAmount = 50000L, changeAmount = 0L, paymentMethod = "TUNAI",
      cashboxId = 1L, operatorName = "Kasir", status = "RETUR_SEBAGIAN", timestamp = now
    )
    val item = SaleItemEntity(
      id = 1L, saleId = 1L, productId = 10L, productName = "Sabun",
      barcode = "111", qty = 5, returnedQty = 2, unitPrice = 10000L, costPrice = 7000L, subtotal = 50000L
    )
    val exchangeReturn = com.kasirkupos.data.local.ReturnRecordEntity(
      id = 1L, returnNo = "RTR-J-1", type = "SALE_RETURN", refInvoiceNo = "INV-EX",
      refId = 1L, partnerName = "Umum", totalRefund = 0L, cashboxId = 0L,
      reason = "[Retur Barang] Tukar unit", operatorName = "Kasir", timestamp = now
    )
    val snapshot = com.kasirkupos.ui.screens.SalesReportAggregator.build(
      sales = listOf(sale),
      saleItems = listOf(item),
      period = com.kasirkupos.ui.screens.SalesReportPeriod.HARI_INI,
      query = "",
      referenceTimeMs = now,
      returns = listOf(exchangeReturn)
    )
    assertEquals(5, snapshot.totalNetQty)
    assertEquals(50000L, snapshot.totalRevenue)
    assertEquals(15000L, snapshot.totalProfit)
    assertEquals(0, snapshot.itemSummaries.first().returnedQty)
  }

  @Test
  fun cashFlowReportMenu_buildsReconciledLedgerSearchAndCategorySummary() {
    assertEquals(com.kasirkupos.ui.navigation.MenuGroup.LAPORAN_UMUM, AppScreen.LAPORAN_ARUS_KAS.group)
    assertTrue(RoleMenuDefaults.KASIR_DEFAULT.contains(AppScreen.LAPORAN_ARUS_KAS.menuKey))

    val settings = com.kasirkupos.data.local.StoreSettingsEntity()
    assertTrue(settings.kasirMenuKeys.split(",").contains(AppScreen.LAPORAN_ARUS_KAS.menuKey))

    val now = System.currentTimeMillis()
    val cashbox = com.kasirkupos.data.local.CashboxEntity(
      id = 1L,
      name = "Kas Utama",
      type = "TUNAI",
      balance = 165000L
    )
    val flows = listOf(
      com.kasirkupos.data.local.CashFlowEntity(
        id = 1L,
        cashboxId = 1L,
        cashboxName = "Kas Utama",
        type = "IN",
        category = "PENJUALAN",
        amount = 100000L,
        description = "Penjualan INV-001",
        referenceNo = "INV-001",
        operatorName = "Kasir A",
        timestamp = now - 2000L
      ),
      com.kasirkupos.data.local.CashFlowEntity(
        id = 2L,
        cashboxId = 1L,
        cashboxName = "Kas Utama",
        type = "OUT",
        category = "PENGELUARAN_UMUM",
        amount = 35000L,
        description = "Beli plastik & kantong",
        referenceNo = "EXP-001",
        operatorName = "Owner",
        timestamp = now - 1000L
      )
    )

    val fullSnapshot = com.kasirkupos.util.CashFlowPdfHelper.buildLedgerSnapshot(
      allCashFlows = flows,
      cashboxes = listOf(cashbox),
      period = com.kasirkupos.util.CashFlowPeriod.SEMUA,
      filterType = "ALL",
      filterBoxId = null,
      referenceTimeMs = now
    )
    assertTrue(fullSnapshot.isFullReconciled)
    assertEquals(100000L, fullSnapshot.openingBalance)
    assertEquals(100000L, fullSnapshot.totalDebit)
    assertEquals(35000L, fullSnapshot.totalCredit)
    assertEquals(65000L, fullSnapshot.netChange)
    assertEquals(165000L, fullSnapshot.closingBalance)
    assertEquals(200000L, fullSnapshot.rows[0].runningBalance)
    assertEquals(165000L, fullSnapshot.rows[1].runningBalance)

    val filtered = com.kasirkupos.util.CashFlowPdfHelper.buildLedgerSnapshot(
      allCashFlows = flows,
      cashboxes = listOf(cashbox),
      period = com.kasirkupos.util.CashFlowPeriod.SEMUA,
      filterType = "ALL",
      filterBoxId = null,
      referenceTimeMs = now,
      searchQuery = "plastik"
    )
    assertFalse(filtered.isFullReconciled)
    assertEquals(1, filtered.rows.size)
    assertEquals("plastik", filtered.searchQuery)
    assertEquals(35000L, filtered.totalCredit)
    assertEquals(-35000L, filtered.netChange)

    val categories = com.kasirkupos.ui.screens.CashFlowReportAggregator.summarizeByCategory(fullSnapshot.rows)
    assertEquals(2, categories.size)
    assertEquals("PENJUALAN", categories[0].categoryKey)
    assertEquals(100000L, categories[0].netAmount)
    assertEquals("PENGELUARAN_UMUM", categories[1].categoryKey)
    assertEquals(-35000L, categories[1].netAmount)
  }

  @Test
  fun reportDateFilters_handleDailyMonthlySelectionAndEmptyPeriodBalance() {
    val dec23Noon = com.kasirkupos.ui.components.ReportDateFilterUtils.monthYearMillis(2026, 12)
      .let { com.kasirkupos.ui.components.ReportDateFilterUtils.shiftDayMillis(it, 22) } // 2026-12-23 12:00
    assertEquals("2026-12-23", com.kasirkupos.util.formatDayKey(dec23Noon))
    assertEquals("2026-12", com.kasirkupos.util.formatMonthKey(dec23Noon))

    val dec22Noon = com.kasirkupos.ui.components.ReportDateFilterUtils.shiftDayMillis(dec23Noon, -1)
    assertEquals("2026-12-22", com.kasirkupos.util.formatDayKey(dec22Noon))

    val novNoon = com.kasirkupos.ui.components.ReportDateFilterUtils.shiftMonthMillis(dec23Noon, -1)
    assertEquals("2026-11", com.kasirkupos.util.formatMonthKey(novNoon))

    // UTC midnight -> local noon preserves calendar day regardless of local timezone offset
    val utcMidnight = com.kasirkupos.ui.components.ReportDateFilterUtils.localMillisToUtcMidnight(dec22Noon)
    val roundTripped = com.kasirkupos.ui.components.ReportDateFilterUtils.utcMidnightToLocalNoon(utcMidnight)
    assertEquals("2026-12-22", com.kasirkupos.util.formatDayKey(roundTripped))

    // Verify SalesReportAggregator filters by selected day and selected month
    val sales = listOf(
      SaleEntity(
        id = 1L, invoiceNo = "INV-NOV", queueNumber = "A-001", customerId = null,
        customerName = "Umum", subtotal = 40000L, discountAmount = 0L, taxAmount = 0L,
        total = 40000L, paidAmount = 40000L, changeAmount = 0L, paymentMethod = "TUNAI",
        cashboxId = 1L, operatorName = "Kasir", timestamp = novNoon
      ),
      SaleEntity(
        id = 2L, invoiceNo = "INV-22", queueNumber = "A-002", customerId = null,
        customerName = "Umum", subtotal = 25000L, discountAmount = 0L, taxAmount = 0L,
        total = 25000L, paidAmount = 25000L, changeAmount = 0L, paymentMethod = "TUNAI",
        cashboxId = 1L, operatorName = "Kasir", timestamp = dec22Noon
      ),
      SaleEntity(
        id = 3L, invoiceNo = "INV-23", queueNumber = "A-003", customerId = null,
        customerName = "Umum", subtotal = 60000L, discountAmount = 0L, taxAmount = 0L,
        total = 60000L, paidAmount = 60000L, changeAmount = 0L, paymentMethod = "TUNAI",
        cashboxId = 1L, operatorName = "Kasir", timestamp = dec23Noon
      )
    )
    val items = listOf(
      SaleItemEntity(1L, 1L, 10L, "Teh", "1", 4, 0, 10000L, 6000L, 40000L),
      SaleItemEntity(2L, 2L, 10L, "Teh", "1", 2, 0, 12500L, 7000L, 25000L),
      SaleItemEntity(3L, 3L, 10L, "Teh", "1", 5, 0, 12000L, 7000L, 60000L)
    )

    val day22Sales = com.kasirkupos.ui.screens.SalesReportAggregator.build(
      sales = sales,
      saleItems = items,
      period = com.kasirkupos.ui.screens.SalesReportPeriod.HARI_INI,
      query = "",
      referenceTimeMs = dec22Noon
    )
    assertEquals(1, day22Sales.filteredSales.size)
    assertEquals(25000L, day22Sales.totalRevenue)

    val novSales = com.kasirkupos.ui.screens.SalesReportAggregator.build(
      sales = sales,
      saleItems = items,
      period = com.kasirkupos.ui.screens.SalesReportPeriod.BULAN_INI,
      query = "",
      referenceTimeMs = novNoon
    )
    assertEquals(1, novSales.filteredSales.size)
    assertEquals(40000L, novSales.totalRevenue)

    // Verify CashFlowPdfHelper empty past day subtracts subsequent-day movements from current balance
    val cashbox = com.kasirkupos.data.local.CashboxEntity(id = 1L, name = "Kas", type = "TUNAI", balance = 160000L)
    val flows = listOf(
      com.kasirkupos.data.local.CashFlowEntity(
        id = 1L, cashboxId = 1L, cashboxName = "Kas", type = "IN",
        category = "PENJUALAN", amount = 60000L, description = "Penjualan 23 Des",
        referenceNo = "INV-23", operatorName = "Kasir", timestamp = dec23Noon
      )
    )
    val emptyDec22Ledger = com.kasirkupos.util.CashFlowPdfHelper.buildLedgerSnapshot(
      allCashFlows = flows,
      cashboxes = listOf(cashbox),
      period = com.kasirkupos.util.CashFlowPeriod.HARI_INI,
      filterType = "ALL",
      filterBoxId = null,
      referenceTimeMs = dec22Noon
    )
    assertEquals(0, emptyDec22Ledger.rows.size)
    assertEquals(100000L, emptyDec22Ledger.openingBalance)
    assertEquals(100000L, emptyDec22Ledger.closingBalance)
    assertTrue(emptyDec22Ledger.periodDetailLabel.contains("Harian"))
  }

  @Test
  fun annualYearFilterAndStockMutationReport_computesTotalsAndFilters() {
    val y2026 = com.kasirkupos.ui.components.ReportDateFilterUtils.yearMillis(2026)
    val y2025 = com.kasirkupos.ui.components.ReportDateFilterUtils.shiftYearMillis(y2026, -1)
    assertEquals("2026", com.kasirkupos.util.formatYearKey(y2026))
    assertEquals("2025", com.kasirkupos.util.formatYearKey(y2025))
    assertEquals(2025, com.kasirkupos.ui.components.ReportDateFilterUtils.extractYear(y2025))

    // Menu registration & role access
    assertEquals(com.kasirkupos.ui.navigation.MenuGroup.LAPORAN_UMUM, AppScreen.LAPORAN_MUTASI_STOK.group)
    assertTrue(RoleMenuDefaults.KASIR_DEFAULT.contains(AppScreen.LAPORAN_MUTASI_STOK.menuKey))
    assertTrue(
      com.kasirkupos.data.local.StoreSettingsEntity().kasirMenuKeys.split(",")
        .contains(AppScreen.LAPORAN_MUTASI_STOK.menuKey)
    )

    val products = listOf(
      com.kasirkupos.data.local.ProductEntity(
        id = 1L, barcode = "899001", sku = "SKU-KOP", name = "Kopi Arabika",
        categoryId = 1L, buyPrice = 12000L, sellPrice = 18000L, stock = 18, unit = "Pack"
      ),
      com.kasirkupos.data.local.ProductEntity(
        id = 2L, barcode = "899002", sku = "SKU-GUL", name = "Gula Aren",
        categoryId = 1L, buyPrice = 10000L, sellPrice = 15000L, stock = 7, unit = "Pcs"
      )
    )

    val movements = listOf(
      com.kasirkupos.data.local.StockMovementEntity(
        id = 1L, productId = 1L, productName = "Kopi Arabika", type = "PURCHASE",
        qtyChange = 20, stockAfter = 20, note = "Pembelian PB-01", timestamp = y2026 + 1000L
      ),
      com.kasirkupos.data.local.StockMovementEntity(
        id = 2L, productId = 1L, productName = "Kopi Arabika", type = "SALE",
        qtyChange = -2, stockAfter = 18, note = "Penjualan INV-01", timestamp = y2026 + 2000L
      ),
      com.kasirkupos.data.local.StockMovementEntity(
        id = 3L, productId = 2L, productName = "Gula Aren", type = "ADJUST",
        qtyChange = -3, stockAfter = 7, note = "Opname rusak", timestamp = y2025 + 3000L
      )
    )

    val snap2026 = com.kasirkupos.util.StockMutationPdfHelper.buildSnapshot(
      allMovements = movements,
      products = products,
      period = com.kasirkupos.util.StockMutationPeriod.TAHUN_INI,
      filterType = com.kasirkupos.util.StockMutationFilterType.ALL,
      referenceTimeMs = y2026
    )
    assertEquals(2, snap2026.rows.size)
    assertEquals(20, snap2026.totalIn)
    assertEquals(2, snap2026.totalOut)
    assertEquals(18, snap2026.netChange)
    assertEquals(0, snap2026.rows[0].stockBefore)
    assertEquals(20, snap2026.rows[1].stockBefore)
    assertEquals(1, snap2026.productSummaries.size)
    assertEquals("Pack", snap2026.productSummaries[0].unit)

    val snap2025Adjust = com.kasirkupos.util.StockMutationPdfHelper.buildSnapshot(
      allMovements = movements,
      products = products,
      period = com.kasirkupos.util.StockMutationPeriod.TAHUN_INI,
      filterType = com.kasirkupos.util.StockMutationFilterType.PENYESUAIAN,
      referenceTimeMs = y2025,
      searchQuery = "SKU-GUL"
    )
    assertEquals(1, snap2025Adjust.rows.size)
    assertEquals(0, snap2025Adjust.totalIn)
    assertEquals(3, snap2025Adjust.totalOut)
    assertEquals(-3, snap2025Adjust.netChange)
    assertEquals(10, snap2025Adjust.rows[0].stockBefore)
  }

  @Test
  fun purchaseCartHelpers_allowZeroStockUpdatePriceAndBuildRequests() {
    val zeroStockProduct = com.kasirkupos.data.local.ProductEntity(
      id = 10L, barcode = "899100", sku = "SKU-10", name = "Beras Premium 5kg",
      categoryId = 1L, buyPrice = 62000L, sellPrice = 70000L, stock = 0, unit = "Sak"
    )
    val inStockProduct = com.kasirkupos.data.local.ProductEntity(
      id = 11L, barcode = "899101", sku = "SKU-11", name = "Minyak Goreng 1L",
      categoryId = 1L, buyPrice = 15000L, sellPrice = 18000L, stock = 5, unit = "Pouch"
    )

    var cart = PosViewModel.addProductToPurchaseCart(emptyList(), zeroStockProduct)
    cart = PosViewModel.addProductToPurchaseCart(cart, zeroStockProduct)
    cart = PosViewModel.addProductToPurchaseCart(cart, inStockProduct)
    assertEquals(2, cart.size)
    assertEquals(2, cart[0].qty)
    assertEquals(62000L, cart[0].unitPrice)

    // Update qty beyond current stock and override buyPrice
    cart = PosViewModel.updatePurchaseCartLine(cart, productId = 10L, newQty = 25, newBuyPrice = 60000L)
    assertEquals(25, cart[0].qty)
    assertEquals(60000L, cart[0].unitPrice)
    assertEquals(1500000L, cart[0].subtotal)

    // Removing item with qty = 0
    cart = PosViewModel.updatePurchaseCartLine(cart, productId = 11L, newQty = 0)
    assertEquals(1, cart.size)

    val requests = PosViewModel.buildPurchaseLineRequests(cart)
    assertEquals(1, requests.size)
    assertEquals(10L, requests[0].product.id)
    assertEquals(25, requests[0].qty)
    assertEquals(60000L, requests[0].buyPrice)
  }

  @Test
  fun monthlyAndAnnualPdfSummaryMetrics_respectsProfitVisibilityAndCalculations() {
    val monthlyOwner = ReportPdfHelper.buildMonthlySummaryMetrics(
      totalOmzet = 500000L,
      totalBeli = 200000L,
      monthExpenses = 50000L,
      salesCount = 12,
      totalCost = 300000L,
      totalProfit = 200000L,
      showCostAndProfit = true
    )
    assertEquals(7, monthlyOwner.size)
    assertEquals("Rp 250.000", monthlyOwner.first { it.label == "Arus Bersih" }.value)
    assertTrue(monthlyOwner.any { it.label == "Total Laba Penjualan" && it.value == "Rp 200.000" })

    val monthlyKasir = ReportPdfHelper.buildMonthlySummaryMetrics(
      totalOmzet = 500000L,
      totalBeli = 200000L,
      monthExpenses = 50000L,
      salesCount = 12,
      totalCost = 300000L,
      totalProfit = 200000L,
      showCostAndProfit = false
    )
    assertEquals(5, monthlyKasir.size)
    assertFalse(monthlyKasir.any { it.label.contains("Laba") })

    val annualOwner = ReportPdfHelper.buildAnnualSummaryMetrics(
      yearKey = "2026",
      totalOmzet = 12000000L,
      totalBeli = 7000000L,
      salesCount = 240,
      totalCost = 6500000L,
      totalProfit = 5500000L,
      showCostAndProfit = true
    )
    assertEquals(6, annualOwner.size)
    assertEquals("Rp 5.000.000", annualOwner.first { it.label == "Selisih Omzet - Beli" }.value)
    assertEquals("240 Nota", annualOwner.first { it.label == "Jumlah Transaksi" }.value)
  }

  @Test
  fun cashFlowCategorySummaryRows_groupsCountsSortsAndCalculatesNet() {
    val entries = listOf(
      com.kasirkupos.data.local.CashFlowEntity(
        id = 1L, cashboxId = 1L, cashboxName = "Kas Tunai", type = "IN",
        category = "PENJUALAN", amount = 100000L, description = "Nota 1", timestamp = 1000L
      ),
      com.kasirkupos.data.local.CashFlowEntity(
        id = 2L, cashboxId = 1L, cashboxName = "Kas Tunai", type = "IN",
        category = "PENJUALAN", amount = 50000L, description = "Nota 2", timestamp = 2000L
      ),
      com.kasirkupos.data.local.CashFlowEntity(
        id = 3L, cashboxId = 1L, cashboxName = "Kas Tunai", type = "OUT",
        category = "PEMBELIAN", amount = 200000L, description = "Kulakan", timestamp = 3000L
      ),
      com.kasirkupos.data.local.CashFlowEntity(
        id = 4L, cashboxId = 1L, cashboxName = "Kas Tunai", type = "OUT",
        category = "", amount = 25000L, description = "Biaya kecil", timestamp = 4000L
      )
    )
    val snapshot = com.kasirkupos.util.CashFlowPdfHelper.buildLedgerSnapshot(
      allCashFlows = entries,
      cashboxes = listOf(CashboxEntity(id = 1L, name = "Kas Tunai", type = "TUNAI", balance = 500000L)),
      period = com.kasirkupos.util.CashFlowPeriod.SEMUA,
      filterType = "ALL",
      filterBoxId = null
    )
    val catRows = com.kasirkupos.util.CashFlowPdfHelper.buildCategorySummaryRows(snapshot.rows)
    assertEquals(3, catRows.size)

    // Sorted descending by volume (debit + credit): PEMBELIAN (200k), PENJUALAN (150k), LAINNYA (25k)
    assertEquals(1, catRows[0].no)
    assertEquals("PEMBELIAN", catRows[0].categoryKey)
    assertEquals(1, catRows[0].transactionCount)
    assertEquals(0L, catRows[0].totalDebit)
    assertEquals(200000L, catRows[0].totalCredit)
    assertEquals(-200000L, catRows[0].netAmount)

    assertEquals(2, catRows[1].no)
    assertEquals("PENJUALAN", catRows[1].categoryKey)
    assertEquals(2, catRows[1].transactionCount)
    assertEquals(150000L, catRows[1].totalDebit)
    assertEquals(0L, catRows[1].totalCredit)
    assertEquals(150000L, catRows[1].netAmount)

    assertEquals(3, catRows[2].no)
    assertEquals("LAINNYA", catRows[2].categoryKey)
    assertEquals("Lainnya", catRows[2].categoryLabel)
    assertEquals(1, catRows[2].transactionCount)
    assertEquals(25000L, catRows[2].totalCredit)
    assertEquals(-25000L, catRows[2].netAmount)

    assertEquals(snapshot.totalDebit, catRows.sumOf { it.totalDebit })
    assertEquals(snapshot.totalCredit, catRows.sumOf { it.totalCredit })
    assertEquals(snapshot.netChange, catRows.sumOf { it.netAmount })
    assertEquals(emptyList<com.kasirkupos.util.CashFlowCategoryLedgerRow>(), com.kasirkupos.util.CashFlowPdfHelper.buildCategorySummaryRows(emptyList()))
  }

  @Test
  fun stockMutationProductSummaryRows_numbersAndMatchesSnapshotTotals() {
    val y2026 = com.kasirkupos.ui.components.ReportDateFilterUtils.yearMillis(2026)
    val products = listOf(
      com.kasirkupos.data.local.ProductEntity(
        id = 1L, barcode = "899001", sku = "SKU-KOP", name = "Kopi Arabika",
        categoryId = 1L, buyPrice = 12000L, sellPrice = 18000L, stock = 18, unit = "Pack"
      ),
      com.kasirkupos.data.local.ProductEntity(
        id = 2L, barcode = "899002", sku = "SKU-GUL", name = "Gula Aren",
        categoryId = 1L, buyPrice = 10000L, sellPrice = 15000L, stock = 22, unit = "Pcs"
      )
    )
    val movements = listOf(
      com.kasirkupos.data.local.StockMovementEntity(
        id = 1L, productId = 1L, productName = "Kopi Arabika", type = "PURCHASE",
        qtyChange = 20, stockAfter = 20, note = "Beli", timestamp = y2026 + 1000L
      ),
      com.kasirkupos.data.local.StockMovementEntity(
        id = 2L, productId = 1L, productName = "Kopi Arabika", type = "SALE",
        qtyChange = -2, stockAfter = 18, note = "Jual", timestamp = y2026 + 2000L
      ),
      com.kasirkupos.data.local.StockMovementEntity(
        id = 3L, productId = 2L, productName = "Gula Aren", type = "PURCHASE",
        qtyChange = 30, stockAfter = 30, note = "Beli", timestamp = y2026 + 3000L
      ),
      com.kasirkupos.data.local.StockMovementEntity(
        id = 4L, productId = 2L, productName = "Gula Aren", type = "SALE",
        qtyChange = -8, stockAfter = 22, note = "Jual", timestamp = y2026 + 4000L
      )
    )

    val snapshot = com.kasirkupos.util.StockMutationPdfHelper.buildSnapshot(
      allMovements = movements,
      products = products,
      period = com.kasirkupos.util.StockMutationPeriod.TAHUN_INI,
      filterType = com.kasirkupos.util.StockMutationFilterType.ALL,
      referenceTimeMs = y2026
    )

    val productRows = com.kasirkupos.util.StockMutationPdfHelper.buildProductSummaryRows(snapshot.productSummaries)
    assertEquals(2, productRows.size)
    // Sorted by descending total volume (in + out): Gula Aren (38), Kopi Arabika (22)
    assertEquals(1, productRows[0].no)
    assertEquals("Gula Aren", productRows[0].summary.productName)
    assertEquals("SKU-GUL", productRows[0].summary.sku)
    assertEquals(2, productRows[0].summary.movementCount)
    assertEquals(30, productRows[0].summary.totalIn)
    assertEquals(8, productRows[0].summary.totalOut)
    assertEquals(22, productRows[0].summary.netChange)
    assertEquals(22, productRows[0].summary.currentStock)

    assertEquals(2, productRows[1].no)
    assertEquals("Kopi Arabika", productRows[1].summary.productName)
    assertEquals(20, productRows[1].summary.totalIn)
    assertEquals(2, productRows[1].summary.totalOut)
    assertEquals(18, productRows[1].summary.netChange)
    assertEquals(18, productRows[1].summary.currentStock)

    assertEquals(snapshot.rows.size, productRows.sumOf { it.summary.movementCount })
    assertEquals(snapshot.totalIn, productRows.sumOf { it.summary.totalIn })
    assertEquals(snapshot.totalOut, productRows.sumOf { it.summary.totalOut })
    assertEquals(snapshot.netChange, productRows.sumOf { it.summary.netChange })
    assertEquals(
      emptyList<com.kasirkupos.util.StockMutationProductLedgerRow>(),
      com.kasirkupos.util.StockMutationPdfHelper.buildProductSummaryRows(emptyList())
    )
  }

  @Test
  fun salesReportYearFilterAndInvoiceHistoryToggle_filtersAndFormatsSubtitle() {
    val y2025 = com.kasirkupos.ui.components.ReportDateFilterUtils.yearMillis(2025)
    val y2026 = com.kasirkupos.ui.components.ReportDateFilterUtils.yearMillis(2026)

    val sales = listOf(
      SaleEntity(
        id = 1L, invoiceNo = "INV-2025", queueNumber = "A-001", customerId = null, customerName = "Umum",
        priceLevelName = "Umum", operatorName = "Kasir",
        subtotal = 50000L, discountAmount = 0L, taxAmount = 0L, total = 50000L,
        paidAmount = 50000L, changeAmount = 0L, paymentMethod = "TUNAI", cashboxId = 1L,
        status = "SELESAI", timestamp = y2025 + 1000L
      ),
      SaleEntity(
        id = 2L, invoiceNo = "INV-2026", queueNumber = "A-002", customerId = null, customerName = "Umum",
        priceLevelName = "Umum", operatorName = "Kasir",
        subtotal = 80000L, discountAmount = 0L, taxAmount = 0L, total = 80000L,
        paidAmount = 80000L, changeAmount = 0L, paymentMethod = "TUNAI", cashboxId = 1L,
        status = "SELESAI", timestamp = y2026 + 1000L
      )
    )
    val items = listOf(
      SaleItemEntity(
        id = 1L, saleId = 1L, productId = 10L, productName = "Produk A", barcode = "111",
        qty = 2, unitPrice = 25000L, costPrice = 15000L, subtotal = 50000L
      ),
      SaleItemEntity(
        id = 2L, saleId = 2L, productId = 10L, productName = "Produk A", barcode = "111",
        qty = 4, unitPrice = 20000L, costPrice = 12000L, subtotal = 80000L
      )
    )

    val snap2025 = com.kasirkupos.ui.screens.SalesReportAggregator.build(
      sales = sales,
      saleItems = items,
      period = com.kasirkupos.ui.screens.SalesReportPeriod.TAHUN_INI,
      query = "",
      referenceTimeMs = y2025
    )
    assertEquals(1, snap2025.filteredSales.size)
    assertEquals("INV-2025", snap2025.filteredSales[0].invoiceNo)
    assertEquals(50000L, snap2025.totalRevenue)

    val snap2026 = com.kasirkupos.ui.screens.SalesReportAggregator.build(
      sales = sales,
      saleItems = items,
      period = com.kasirkupos.ui.screens.SalesReportPeriod.TAHUN_INI,
      query = "",
      referenceTimeMs = y2026
    )
    assertEquals(1, snap2026.filteredSales.size)
    assertEquals("INV-2026", snap2026.filteredSales[0].invoiceNo)
    assertEquals(80000L, snap2026.totalRevenue)

    assertEquals("Tahunan", com.kasirkupos.ui.screens.SalesReportPeriod.TAHUN_INI.label)
    assertEquals("", ReportPdfHelper.buildInvoiceHistorySubtitleSuffix(true))
    assertEquals(" • Tanpa Riwayat Per Nota", ReportPdfHelper.buildInvoiceHistorySubtitleSuffix(false))
  }
}
