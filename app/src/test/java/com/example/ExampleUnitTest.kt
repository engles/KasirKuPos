package com.example

import com.example.data.local.CashboxEntity
import com.example.data.local.SaleEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.StoreSettingsEntity
import com.example.ui.navigation.AppScreen
import com.example.ui.navigation.RoleMenuDefaults
import com.example.ui.screens.resolveCashboxIdForPaymentMethod
import com.example.ui.viewmodel.PosViewModel
import com.example.util.ReceiptPdfHelper
import com.example.util.ReceiptShareHelper
import com.example.util.formatReceiptFooterTimestamp
import com.example.util.formatRupiah
import com.example.util.normalizePhoneForWhatsApp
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
  fun kasirRole_cannotEditCashflow() {
    assertFalse(PosViewModel.canRoleEditCashflow("KASIR"))
    assertFalse(PosViewModel.canRoleEditCashflow("kasir"))
    assertTrue(PosViewModel.canRoleEditCashflow("OWNER"))
    assertTrue(PosViewModel.canRoleEditCashflow("ADMIN"))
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
}
