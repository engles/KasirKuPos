package com.kasirkupos

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kasirkupos.data.local.*
import com.kasirkupos.data.repository.PosRepository
import com.kasirkupos.data.repository.SaleReturnType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("KasirKu POS", appName)
  }

  @Test
  fun `processSaleReturn handles Retur Barang stock deduction without cashbox change and Refund Uang`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val dao = db.posDao()
      val repo = PosRepository(db)

      val cashboxId = dao.insertCashbox(CashboxEntity(name = "Kas Tunai", type = "TUNAI", balance = 500_000L))
      val prodId = dao.insertProduct(
        ProductEntity(
          barcode = "888",
          sku = "SKU-888",
          name = "Gula 1Kg",
          categoryId = 1L,
          buyPrice = 12_000L,
          sellPrice = 16_000L,
          stock = 3
        )
      )
      val saleId = dao.insertSale(
        SaleEntity(
          invoiceNo = "INV-TEST-01",
          queueNumber = "A-001",
          customerId = null,
          customerName = "Budi",
          subtotal = 80_000L,
          discountAmount = 0L,
          taxAmount = 0L,
          total = 80_000L,
          paidAmount = 80_000L,
          changeAmount = 0L,
          paymentMethod = "TUNAI",
          cashboxId = cashboxId,
          operatorName = "Kasir"
        )
      )
      dao.insertSaleItems(
        listOf(
          SaleItemEntity(
            saleId = saleId,
            productId = prodId,
            productName = "Gula 1Kg",
            barcode = "888",
            qty = 5,
            returnedQty = 0,
            unitPrice = 16_000L,
            costPrice = 12_000L,
            subtotal = 80_000L
          )
        )
      )
      val sale = dao.getSaleById(saleId)!!
      val saleItem = dao.getSaleItemsBySaleId(saleId).first()

      // 1. Retur Barang with qty 4 (> stock 3) must fail and leave DB untouched
      var thrown: Throwable? = null
      try {
        repo.processSaleReturn(
          sale = sale,
          returnItems = mapOf(saleItem to 4),
          cashboxId = cashboxId,
          reason = "Kemasan bocor",
          operatorName = "Kasir",
          returnType = SaleReturnType.RETUR_BARANG
        )
      } catch (t: Throwable) {
        thrown = t
      }
      assertTrue(thrown is IllegalStateException)
      assertEquals(3, dao.getProductById(prodId)!!.stock)
      assertEquals(500_000L, dao.getCashboxById(cashboxId)!!.balance)
      assertTrue(dao.getAllCashFlows().isEmpty())

      // 2. Retur Barang with qty 2 (<= stock 3) must deduct stock to 1, keep cashbox at 500_000,
      // and leave sale_items.returnedQty, sale.status, and sales report totals untouched
      repo.processSaleReturn(
        sale = sale,
        returnItems = mapOf(saleItem to 2),
        cashboxId = cashboxId,
        reason = "Tukar unit baru",
        operatorName = "Kasir",
        returnType = SaleReturnType.RETUR_BARANG
      )
      assertEquals(1, dao.getProductById(prodId)!!.stock)
      assertEquals(500_000L, dao.getCashboxById(cashboxId)!!.balance)
      assertTrue(dao.getAllCashFlows().isEmpty())
      assertEquals("SELESAI", dao.getSaleById(saleId)!!.status)
      assertEquals(0, dao.getSaleItemsBySaleId(saleId).first().returnedQty)
      val retRecord1 = dao.getAllReturns().first()
      assertEquals(0L, retRecord1.totalRefund)
      assertTrue(retRecord1.reason.contains("[Retur Barang]"))

      val reportAfterExchange = com.kasirkupos.ui.screens.SalesReportAggregator.build(
        sales = dao.getAllSales(),
        saleItems = dao.getAllSaleItems(),
        period = com.kasirkupos.ui.screens.SalesReportPeriod.SEMUA,
        query = "",
        returns = dao.getAllReturns()
      )
      assertEquals(5, reportAfterExchange.totalNetQty)
      assertEquals(80_000L, reportAfterExchange.totalRevenue)
      assertEquals(20_000L, reportAfterExchange.totalProfit)

      // 3. Refund Uang for 1 remaining unit must add stock back to 2, deduct cashbox by 16_000,
      // and reduce sales report totals by 1 unit
      val updatedSale = dao.getSaleById(saleId)!!
      val updatedItem = dao.getSaleItemsBySaleId(saleId).first()
      repo.processSaleReturn(
        sale = updatedSale,
        returnItems = mapOf(updatedItem to 1),
        cashboxId = cashboxId,
        reason = "Batal beli",
        operatorName = "Kasir",
        returnType = SaleReturnType.REFUND_UANG
      )
      assertEquals(2, dao.getProductById(prodId)!!.stock)
      assertEquals(484_000L, dao.getCashboxById(cashboxId)!!.balance)
      assertEquals(1, dao.getAllCashFlows().size)
      assertEquals(16_000L, dao.getAllCashFlows().first().amount)
      assertEquals("RETUR_SEBAGIAN", dao.getSaleById(saleId)!!.status)
      assertEquals(1, dao.getSaleItemsBySaleId(saleId).first().returnedQty)

      val reportAfterRefund = com.kasirkupos.ui.screens.SalesReportAggregator.build(
        sales = dao.getAllSales(),
        saleItems = dao.getAllSaleItems(),
        period = com.kasirkupos.ui.screens.SalesReportPeriod.SEMUA,
        query = "",
        returns = dao.getAllReturns()
      )
      assertEquals(4, reportAfterRefund.totalNetQty)
      assertEquals(64_000L, reportAfterRefund.totalRevenue)
      assertEquals(16_000L, reportAfterRefund.totalProfit)
    } finally {
      db.close()
    }
  }
}
