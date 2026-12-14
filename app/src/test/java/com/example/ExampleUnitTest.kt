package com.example

import com.example.util.formatRupiah
import com.example.util.normalizePhoneForWhatsApp
import org.junit.Assert.assertEquals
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
}
