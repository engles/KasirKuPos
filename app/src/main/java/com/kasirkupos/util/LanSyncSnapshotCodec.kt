package com.kasirkupos.util

import com.kasirkupos.data.local.*
import org.json.JSONArray
import org.json.JSONObject

data class LanFullStateSnapshot(
    val categories: List<CategoryEntity> = emptyList(),
    val priceLevels: List<PriceLevelEntity> = emptyList(),
    val productPrices: List<ProductPriceEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val discountPackages: List<DiscountPackageEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val suppliers: List<SupplierEntity> = emptyList(),
    val operators: List<OperatorEntity> = emptyList(),
    val cashboxes: List<CashboxEntity> = emptyList(),
    val cashFlows: List<CashFlowEntity> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val purchases: List<PurchaseEntity> = emptyList(),
    val purchaseItems: List<PurchaseItemEntity> = emptyList(),
    val returns: List<ReturnRecordEntity> = emptyList(),
    val debtsReceivables: List<DebtReceivableEntity> = emptyList(),
    val storeSettings: StoreSettingsEntity? = null
)

object LanSyncSnapshotCodec {

    fun encodeFullState(snapshot: LanFullStateSnapshot, includeTables: Set<String>? = null): JSONObject {
        fun shouldInclude(table: String): Boolean = includeTables == null || table in includeTables

        val obj = JSONObject()
        if (shouldInclude("categories")) {
            obj.put("categories", JSONArray().apply {
                snapshot.categories.forEach {
                    put(JSONObject().put("id", it.id).put("name", it.name).put("colorHex", it.colorHex))
                }
            })
        }
        if (shouldInclude("price_levels")) {
            obj.put("price_levels", JSONArray().apply {
                snapshot.priceLevels.forEach {
                    put(JSONObject().put("id", it.id).put("name", it.name).put("discountPercent", it.discountPercent).put("description", it.description))
                }
            })
        }
        if (shouldInclude("product_prices")) {
            obj.put("product_prices", JSONArray().apply {
                snapshot.productPrices.forEach {
                    put(JSONObject().put("id", it.id).put("productId", it.productId).put("priceLevelId", it.priceLevelId).put("customPrice", it.customPrice))
                }
            })
        }
        if (shouldInclude("products")) {
            obj.put("products", JSONArray().apply {
                snapshot.products.forEach {
                    put(
                        JSONObject().put("id", it.id).put("barcode", it.barcode).put("sku", it.sku)
                            .put("name", it.name).put("categoryId", it.categoryId).put("buyPrice", it.buyPrice)
                            .put("sellPrice", it.sellPrice).put("stock", it.stock).put("minStock", it.minStock)
                            .put("unit", it.unit).put("colorTag", it.colorTag).put("isActive", it.isActive)
                    )
                }
            })
        }
        if (shouldInclude("discount_packages")) {
            obj.put("discount_packages", JSONArray().apply {
                snapshot.discountPackages.forEach {
                    put(
                        JSONObject().put("id", it.id).put("name", it.name).put("description", it.description)
                            .put("discountType", it.discountType).put("discountValue", it.discountValue)
                            .put("minQty", it.minQty).put("minTotal", it.minTotal).put("isActive", it.isActive)
                    )
                }
            })
        }
        if (shouldInclude("stock_movements")) {
            obj.put("stock_movements", JSONArray().apply {
                snapshot.stockMovements.forEach {
                    put(
                        JSONObject().put("id", it.id).put("productId", it.productId).put("productName", it.productName)
                            .put("type", it.type).put("qtyChange", it.qtyChange).put("stockAfter", it.stockAfter)
                            .put("note", it.note).put("timestamp", it.timestamp)
                    )
                }
            })
        }
        if (shouldInclude("customers")) {
            obj.put("customers", JSONArray().apply {
                snapshot.customers.forEach {
                    put(
                        JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone)
                            .put("address", it.address).put("priceLevelId", it.priceLevelId).put("notes", it.notes)
                    )
                }
            })
        }
        if (shouldInclude("suppliers")) {
            obj.put("suppliers", JSONArray().apply {
                snapshot.suppliers.forEach {
                    put(
                        JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone)
                            .put("address", it.address).put("company", it.company).put("notes", it.notes)
                    )
                }
            })
        }
        if (shouldInclude("operators")) {
            obj.put("operators", JSONArray().apply {
                snapshot.operators.forEach {
                    put(
                        JSONObject().put("id", it.id).put("name", it.name).put("username", it.username)
                            .put("pin", it.pin).put("role", it.role).put("isActive", it.isActive)
                    )
                }
            })
        }
        if (shouldInclude("cashboxes")) {
            obj.put("cashboxes", JSONArray().apply {
                snapshot.cashboxes.forEach {
                    put(
                        JSONObject().put("id", it.id).put("name", it.name).put("type", it.type)
                            .put("balance", it.balance).put("accountNumber", it.accountNumber)
                    )
                }
            })
        }
        if (shouldInclude("cash_flows")) {
            obj.put("cash_flows", JSONArray().apply {
                snapshot.cashFlows.forEach {
                    put(
                        JSONObject().put("id", it.id).put("cashboxId", it.cashboxId).put("cashboxName", it.cashboxName)
                            .put("type", it.type).put("category", it.category).put("amount", it.amount)
                            .put("description", it.description).put("referenceNo", it.referenceNo)
                            .put("operatorName", it.operatorName).put("timestamp", it.timestamp)
                    )
                }
            })
        }
        if (shouldInclude("sales")) {
            obj.put("sales", JSONArray().apply {
                snapshot.sales.forEach {
                    put(
                        JSONObject().put("id", it.id).put("invoiceNo", it.invoiceNo).put("queueNumber", it.queueNumber)
                            .put("customerId", it.customerId ?: JSONObject.NULL)
                            .put("customerName", it.customerName).put("customerPhone", it.customerPhone)
                            .put("priceLevelName", it.priceLevelName).put("discountPackageName", it.discountPackageName)
                            .put("subtotal", it.subtotal).put("discountAmount", it.discountAmount)
                            .put("taxAmount", it.taxAmount).put("total", it.total)
                            .put("paidAmount", it.paidAmount).put("changeAmount", it.changeAmount)
                            .put("paymentMethod", it.paymentMethod).put("cashboxId", it.cashboxId)
                            .put("operatorName", it.operatorName).put("status", it.status)
                            .put("notes", it.notes).put("timestamp", it.timestamp)
                    )
                }
            })
        }
        if (shouldInclude("sale_items")) {
            obj.put("sale_items", JSONArray().apply {
                snapshot.saleItems.forEach {
                    put(
                        JSONObject().put("id", it.id).put("saleId", it.saleId).put("productId", it.productId)
                            .put("productName", it.productName).put("barcode", it.barcode).put("qty", it.qty)
                            .put("returnedQty", it.returnedQty).put("unitPrice", it.unitPrice)
                            .put("costPrice", it.costPrice).put("subtotal", it.subtotal)
                    )
                }
            })
        }
        if (shouldInclude("purchases")) {
            obj.put("purchases", JSONArray().apply {
                snapshot.purchases.forEach {
                    put(
                        JSONObject().put("id", it.id).put("invoiceNo", it.invoiceNo)
                            .put("supplierId", it.supplierId ?: JSONObject.NULL)
                            .put("supplierName", it.supplierName).put("total", it.total)
                            .put("paidAmount", it.paidAmount).put("paymentMethod", it.paymentMethod)
                            .put("cashboxId", it.cashboxId).put("operatorName", it.operatorName)
                            .put("status", it.status).put("notes", it.notes).put("timestamp", it.timestamp)
                    )
                }
            })
        }
        if (shouldInclude("purchase_items")) {
            obj.put("purchase_items", JSONArray().apply {
                snapshot.purchaseItems.forEach {
                    put(
                        JSONObject().put("id", it.id).put("purchaseId", it.purchaseId).put("productId", it.productId)
                            .put("productName", it.productName).put("qty", it.qty)
                            .put("returnedQty", it.returnedQty).put("buyPrice", it.buyPrice)
                            .put("subtotal", it.subtotal)
                    )
                }
            })
        }
        if (shouldInclude("returns")) {
            obj.put("returns", JSONArray().apply {
                snapshot.returns.forEach {
                    put(
                        JSONObject().put("id", it.id).put("returnNo", it.returnNo).put("type", it.type)
                            .put("refInvoiceNo", it.refInvoiceNo).put("refId", it.refId)
                            .put("partnerName", it.partnerName).put("totalRefund", it.totalRefund)
                            .put("cashboxId", it.cashboxId).put("reason", it.reason)
                            .put("operatorName", it.operatorName).put("timestamp", it.timestamp)
                    )
                }
            })
        }
        if (shouldInclude("debts_receivables")) {
            obj.put("debts_receivables", JSONArray().apply {
                snapshot.debtsReceivables.forEach {
                    put(
                        JSONObject().put("id", it.id).put("type", it.type)
                            .put("partnerId", it.partnerId ?: JSONObject.NULL)
                            .put("partnerName", it.partnerName).put("partnerPhone", it.partnerPhone)
                            .put("refInvoiceNo", it.refInvoiceNo).put("totalAmount", it.totalAmount)
                            .put("paidAmount", it.paidAmount).put("dueDate", it.dueDate)
                            .put("status", it.status).put("notes", it.notes).put("timestamp", it.timestamp)
                    )
                }
            })
        }
        if (shouldInclude("store_settings") && snapshot.storeSettings != null) {
            val s = snapshot.storeSettings
            obj.put("store_settings", JSONObject().apply {
                put("id", s.id)
                put("storeName", s.storeName)
                put("tagline", s.tagline)
                put("phone", s.phone)
                put("email", s.email)
                put("address", s.address)
                put("city", s.city)
                put("postalCode", s.postalCode)
                put("latitude", s.latitude)
                put("longitude", s.longitude)
                put("taxPercent", s.taxPercent)
                put("queuePrefix", s.queuePrefix)
                put("lastQueueDate", s.lastQueueDate)
                put("currentQueueNumber", s.currentQueueNumber)
                put("autoResetQueueDaily", s.autoResetQueueDaily)
                put("receiptFooter", s.receiptFooter)
                put("visibleMenuKeys", s.visibleMenuKeys)
                put("ownerMenuKeys", s.ownerMenuKeys)
                put("adminMenuKeys", s.adminMenuKeys)
                put("kasirMenuKeys", s.kasirMenuKeys)
                put("termsText", s.termsText)
                put("uploadEndpointUrl", s.uploadEndpointUrl)
            })
        }
        return obj
    }

    fun decodeFullState(obj: JSONObject): LanFullStateSnapshot {
        fun <T> parseArray(key: String, mapper: (JSONObject) -> T): List<T> {
            val arr = obj.optJSONArray(key) ?: return emptyList()
            val list = ArrayList<T>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                list.add(mapper(item))
            }
            return list
        }

        val settingsObj = obj.optJSONObject("store_settings")
        val settings = settingsObj?.let { s ->
            StoreSettingsEntity(
                id = s.optInt("id", 1),
                storeName = s.optString("storeName", "Toko Berkah Nusantara"),
                tagline = s.optString("tagline", "Belanja Hemat Setiap Hari"),
                phone = s.optString("phone", ""),
                email = s.optString("email", ""),
                address = s.optString("address", ""),
                city = s.optString("city", ""),
                postalCode = s.optString("postalCode", ""),
                latitude = s.optString("latitude", ""),
                longitude = s.optString("longitude", ""),
                taxPercent = s.optDouble("taxPercent", 0.0),
                queuePrefix = s.optString("queuePrefix", "A"),
                lastQueueDate = s.optString("lastQueueDate", ""),
                currentQueueNumber = s.optInt("currentQueueNumber", 0),
                autoResetQueueDaily = s.optBoolean("autoResetQueueDaily", true),
                receiptFooter = s.optString("receiptFooter", ""),
                visibleMenuKeys = s.optString("visibleMenuKeys", "ALL"),
                ownerMenuKeys = s.optString("ownerMenuKeys", "ALL"),
                adminMenuKeys = s.optString("adminMenuKeys", "ALL"),
                kasirMenuKeys = s.optString("kasirMenuKeys", ""),
                termsText = s.optString("termsText", ""),
                uploadEndpointUrl = s.optString("uploadEndpointUrl", "")
            )
        }

        return LanFullStateSnapshot(
            categories = parseArray("categories") {
                CategoryEntity(id = it.optLong("id"), name = it.optString("name"), colorHex = it.optString("colorHex", "#0B6E4F"))
            },
            priceLevels = parseArray("price_levels") {
                PriceLevelEntity(id = it.optLong("id"), name = it.optString("name"), discountPercent = it.optDouble("discountPercent", 0.0), description = it.optString("description"))
            },
            productPrices = parseArray("product_prices") {
                ProductPriceEntity(id = it.optLong("id"), productId = it.optLong("productId"), priceLevelId = it.optLong("priceLevelId"), customPrice = it.optLong("customPrice"))
            },
            products = parseArray("products") {
                ProductEntity(
                    id = it.optLong("id"), barcode = it.optString("barcode"), sku = it.optString("sku"),
                    name = it.optString("name"), categoryId = it.optLong("categoryId"),
                    buyPrice = it.optLong("buyPrice"), sellPrice = it.optLong("sellPrice"),
                    stock = it.optInt("stock"), minStock = it.optInt("minStock", 5),
                    unit = it.optString("unit", "Pcs"), colorTag = it.optString("colorTag", "#0B6E4F"),
                    isActive = it.optBoolean("isActive", true)
                )
            },
            discountPackages = parseArray("discount_packages") {
                DiscountPackageEntity(
                    id = it.optLong("id"), name = it.optString("name"), description = it.optString("description"),
                    discountType = it.optString("discountType", "PERCENT"), discountValue = it.optDouble("discountValue", 0.0),
                    minQty = it.optInt("minQty", 1), minTotal = it.optLong("minTotal", 0L), isActive = it.optBoolean("isActive", true)
                )
            },
            stockMovements = parseArray("stock_movements") {
                StockMovementEntity(
                    id = it.optLong("id"), productId = it.optLong("productId"), productName = it.optString("productName"),
                    type = it.optString("type"), qtyChange = it.optInt("qtyChange"), stockAfter = it.optInt("stockAfter"),
                    note = it.optString("note"), timestamp = it.optLong("timestamp")
                )
            },
            customers = parseArray("customers") {
                CustomerEntity(
                    id = it.optLong("id"), name = it.optString("name"), phone = it.optString("phone"),
                    address = it.optString("address"), priceLevelId = it.optLong("priceLevelId", 1L), notes = it.optString("notes")
                )
            },
            suppliers = parseArray("suppliers") {
                SupplierEntity(
                    id = it.optLong("id"), name = it.optString("name"), phone = it.optString("phone"),
                    address = it.optString("address"), company = it.optString("company"), notes = it.optString("notes")
                )
            },
            operators = parseArray("operators") {
                OperatorEntity(
                    id = it.optLong("id"), name = it.optString("name"), username = it.optString("username"),
                    pin = it.optString("pin"), role = it.optString("role", "KASIR"), isActive = it.optBoolean("isActive", true)
                )
            },
            cashboxes = parseArray("cashboxes") {
                CashboxEntity(
                    id = it.optLong("id"), name = it.optString("name"), type = it.optString("type", "TUNAI"),
                    balance = it.optLong("balance", 0L), accountNumber = it.optString("accountNumber")
                )
            },
            cashFlows = parseArray("cash_flows") {
                CashFlowEntity(
                    id = it.optLong("id"), cashboxId = it.optLong("cashboxId"), cashboxName = it.optString("cashboxName"),
                    type = it.optString("type"), category = it.optString("category"), amount = it.optLong("amount"),
                    description = it.optString("description"), referenceNo = it.optString("referenceNo"),
                    operatorName = it.optString("operatorName"), timestamp = it.optLong("timestamp")
                )
            },
            sales = parseArray("sales") {
                SaleEntity(
                    id = it.optLong("id"), invoiceNo = it.optString("invoiceNo"), queueNumber = it.optString("queueNumber"),
                    customerId = if (it.isNull("customerId")) null else it.optLong("customerId"),
                    customerName = it.optString("customerName"), customerPhone = it.optString("customerPhone"),
                    priceLevelName = it.optString("priceLevelName", "Umum"),
                    discountPackageName = it.optString("discountPackageName"),
                    subtotal = it.optLong("subtotal"), discountAmount = it.optLong("discountAmount"),
                    taxAmount = it.optLong("taxAmount"), total = it.optLong("total"),
                    paidAmount = it.optLong("paidAmount"), changeAmount = it.optLong("changeAmount"),
                    paymentMethod = it.optString("paymentMethod", "TUNAI"), cashboxId = it.optLong("cashboxId", 1L),
                    operatorName = it.optString("operatorName"), status = it.optString("status", "SELESAI"),
                    notes = it.optString("notes"), timestamp = it.optLong("timestamp")
                )
            },
            saleItems = parseArray("sale_items") {
                SaleItemEntity(
                    id = it.optLong("id"), saleId = it.optLong("saleId"), productId = it.optLong("productId"),
                    productName = it.optString("productName"), barcode = it.optString("barcode"),
                    qty = it.optInt("qty"), returnedQty = it.optInt("returnedQty"),
                    unitPrice = it.optLong("unitPrice"), costPrice = it.optLong("costPrice"), subtotal = it.optLong("subtotal")
                )
            },
            purchases = parseArray("purchases") {
                PurchaseEntity(
                    id = it.optLong("id"), invoiceNo = it.optString("invoiceNo"),
                    supplierId = if (it.isNull("supplierId")) null else it.optLong("supplierId"),
                    supplierName = it.optString("supplierName"), total = it.optLong("total"),
                    paidAmount = it.optLong("paidAmount"), paymentMethod = it.optString("paymentMethod", "TUNAI"),
                    cashboxId = it.optLong("cashboxId", 1L), operatorName = it.optString("operatorName"),
                    status = it.optString("status", "SELESAI"), notes = it.optString("notes"), timestamp = it.optLong("timestamp")
                )
            },
            purchaseItems = parseArray("purchase_items") {
                PurchaseItemEntity(
                    id = it.optLong("id"), purchaseId = it.optLong("purchaseId"), productId = it.optLong("productId"),
                    productName = it.optString("productName"), qty = it.optInt("qty"), returnedQty = it.optInt("returnedQty"),
                    buyPrice = it.optLong("buyPrice"), subtotal = it.optLong("subtotal")
                )
            },
            returns = parseArray("returns") {
                ReturnRecordEntity(
                    id = it.optLong("id"), returnNo = it.optString("returnNo"), type = it.optString("type"),
                    refInvoiceNo = it.optString("refInvoiceNo"), refId = it.optLong("refId"),
                    partnerName = it.optString("partnerName"), totalRefund = it.optLong("totalRefund"),
                    cashboxId = it.optLong("cashboxId", 1L), reason = it.optString("reason"),
                    operatorName = it.optString("operatorName"), timestamp = it.optLong("timestamp")
                )
            },
            debtsReceivables = parseArray("debts_receivables") {
                DebtReceivableEntity(
                    id = it.optLong("id"), type = it.optString("type"),
                    partnerId = if (it.isNull("partnerId")) null else it.optLong("partnerId"),
                    partnerName = it.optString("partnerName"), partnerPhone = it.optString("partnerPhone"),
                    refInvoiceNo = it.optString("refInvoiceNo"), totalAmount = it.optLong("totalAmount"),
                    paidAmount = it.optLong("paidAmount"), dueDate = it.optLong("dueDate"),
                    status = it.optString("status", "BELUM_LUNAS"), notes = it.optString("notes"),
                    timestamp = it.optLong("timestamp")
                )
            },
            storeSettings = settings
        )
    }
}
