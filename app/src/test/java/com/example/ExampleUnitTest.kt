package com.example

import com.example.data.local.StoreSettingsEntity
import com.example.ui.navigation.AppScreen
import com.example.ui.navigation.RoleMenuDefaults
import com.example.util.formatRupiah
import com.example.util.normalizePhoneForWhatsApp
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
}
