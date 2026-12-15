"""SQLite schema matching KasirKu POS Android Room database (version 2)."""

SCHEMA_SQL = """
CREATE TABLE IF NOT EXISTS categories (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    name TEXT NOT NULL,
    colorHex TEXT NOT NULL DEFAULT '#0B6E4F'
);

CREATE TABLE IF NOT EXISTS price_levels (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    name TEXT NOT NULL,
    discountPercent REAL NOT NULL DEFAULT 0.0,
    description TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS product_prices (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    productId INTEGER NOT NULL,
    priceLevelId INTEGER NOT NULL,
    customPrice INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS products (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    barcode TEXT NOT NULL,
    sku TEXT NOT NULL,
    name TEXT NOT NULL,
    categoryId INTEGER NOT NULL,
    buyPrice INTEGER NOT NULL,
    sellPrice INTEGER NOT NULL,
    stock INTEGER NOT NULL,
    minStock INTEGER NOT NULL DEFAULT 5,
    unit TEXT NOT NULL DEFAULT 'Pcs',
    colorTag TEXT NOT NULL DEFAULT '#0B6E4F',
    isActive INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS discount_packages (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    name TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    discountType TEXT NOT NULL DEFAULT 'PERCENT',
    discountValue REAL NOT NULL DEFAULT 0.0,
    minQty INTEGER NOT NULL DEFAULT 1,
    minTotal INTEGER NOT NULL DEFAULT 0,
    isActive INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS stock_movements (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    productId INTEGER NOT NULL,
    productName TEXT NOT NULL,
    type TEXT NOT NULL,
    qtyChange INTEGER NOT NULL,
    stockAfter INTEGER NOT NULL,
    note TEXT NOT NULL DEFAULT '',
    timestamp INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS customers (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    name TEXT NOT NULL,
    phone TEXT NOT NULL DEFAULT '',
    address TEXT NOT NULL DEFAULT '',
    priceLevelId INTEGER NOT NULL DEFAULT 1,
    notes TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS suppliers (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    name TEXT NOT NULL,
    phone TEXT NOT NULL DEFAULT '',
    address TEXT NOT NULL DEFAULT '',
    company TEXT NOT NULL DEFAULT '',
    notes TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS operators (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    name TEXT NOT NULL,
    username TEXT NOT NULL,
    pin TEXT NOT NULL,
    role TEXT NOT NULL DEFAULT 'KASIR',
    isActive INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS cashboxes (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    name TEXT NOT NULL,
    type TEXT NOT NULL DEFAULT 'TUNAI',
    balance INTEGER NOT NULL DEFAULT 0,
    accountNumber TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS cash_flows (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    cashboxId INTEGER NOT NULL,
    cashboxName TEXT NOT NULL,
    type TEXT NOT NULL,
    category TEXT NOT NULL,
    amount INTEGER NOT NULL,
    description TEXT NOT NULL,
    referenceNo TEXT NOT NULL DEFAULT '',
    operatorName TEXT NOT NULL DEFAULT '',
    timestamp INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS sales (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    invoiceNo TEXT NOT NULL,
    queueNumber TEXT NOT NULL,
    customerId INTEGER,
    customerName TEXT NOT NULL,
    customerPhone TEXT NOT NULL DEFAULT '',
    priceLevelName TEXT NOT NULL DEFAULT 'Umum',
    discountPackageName TEXT NOT NULL DEFAULT '',
    subtotal INTEGER NOT NULL,
    discountAmount INTEGER NOT NULL,
    taxAmount INTEGER NOT NULL,
    total INTEGER NOT NULL,
    paidAmount INTEGER NOT NULL,
    changeAmount INTEGER NOT NULL,
    paymentMethod TEXT NOT NULL,
    cashboxId INTEGER NOT NULL,
    operatorName TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'SELESAI',
    notes TEXT NOT NULL DEFAULT '',
    timestamp INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS sale_items (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    saleId INTEGER NOT NULL,
    productId INTEGER NOT NULL,
    productName TEXT NOT NULL,
    barcode TEXT NOT NULL,
    qty INTEGER NOT NULL,
    returnedQty INTEGER NOT NULL DEFAULT 0,
    unitPrice INTEGER NOT NULL,
    costPrice INTEGER NOT NULL,
    subtotal INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS purchases (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    invoiceNo TEXT NOT NULL,
    supplierId INTEGER,
    supplierName TEXT NOT NULL,
    total INTEGER NOT NULL,
    paidAmount INTEGER NOT NULL,
    paymentMethod TEXT NOT NULL,
    cashboxId INTEGER NOT NULL,
    operatorName TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'SELESAI',
    notes TEXT NOT NULL DEFAULT '',
    timestamp INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS purchase_items (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    purchaseId INTEGER NOT NULL,
    productId INTEGER NOT NULL,
    productName TEXT NOT NULL,
    qty INTEGER NOT NULL,
    returnedQty INTEGER NOT NULL DEFAULT 0,
    buyPrice INTEGER NOT NULL,
    subtotal INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS returns (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    returnNo TEXT NOT NULL,
    type TEXT NOT NULL,
    refInvoiceNo TEXT NOT NULL,
    refId INTEGER NOT NULL,
    partnerName TEXT NOT NULL,
    totalRefund INTEGER NOT NULL,
    cashboxId INTEGER NOT NULL,
    reason TEXT NOT NULL,
    operatorName TEXT NOT NULL,
    timestamp INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS debts_receivables (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    type TEXT NOT NULL,
    partnerId INTEGER,
    partnerName TEXT NOT NULL,
    partnerPhone TEXT NOT NULL DEFAULT '',
    refInvoiceNo TEXT NOT NULL DEFAULT '',
    totalAmount INTEGER NOT NULL,
    paidAmount INTEGER NOT NULL DEFAULT 0,
    dueDate INTEGER NOT NULL DEFAULT 0,
    status TEXT NOT NULL DEFAULT 'BELUM_LUNAS',
    notes TEXT NOT NULL DEFAULT '',
    timestamp INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS store_settings (
    id INTEGER PRIMARY KEY NOT NULL DEFAULT 1,
    storeName TEXT NOT NULL DEFAULT 'Toko Berkah Nusantara',
    tagline TEXT NOT NULL DEFAULT 'Belanja Hemat Setiap Hari',
    phone TEXT NOT NULL DEFAULT '081234567890',
    email TEXT NOT NULL DEFAULT 'kasir@tokoberkah.id',
    address TEXT NOT NULL DEFAULT 'Jl. Merdeka No. 88',
    city TEXT NOT NULL DEFAULT 'Jakarta',
    postalCode TEXT NOT NULL DEFAULT '10110',
    latitude TEXT NOT NULL DEFAULT '',
    longitude TEXT NOT NULL DEFAULT '',
    taxPercent REAL NOT NULL DEFAULT 0.0,
    queuePrefix TEXT NOT NULL DEFAULT 'A',
    lastQueueDate TEXT NOT NULL DEFAULT '',
    currentQueueNumber INTEGER NOT NULL DEFAULT 0,
    autoResetQueueDaily INTEGER NOT NULL DEFAULT 1,
    storeLogoPath TEXT NOT NULL DEFAULT '',
    receiptLogoPath TEXT NOT NULL DEFAULT '',
    signaturePath TEXT NOT NULL DEFAULT '',
    printerName TEXT NOT NULL DEFAULT '',
    printerAddress TEXT NOT NULL DEFAULT '',
    paperWidthMm INTEGER NOT NULL DEFAULT 58,
    autoPrintReceipt INTEGER NOT NULL DEFAULT 0,
    receiptFooter TEXT NOT NULL DEFAULT 'Terima kasih telah berbelanja!',
    themeMode TEXT NOT NULL DEFAULT 'SYSTEM',
    posLayoutMode TEXT NOT NULL DEFAULT 'GRID',
    compactMode INTEGER NOT NULL DEFAULT 0,
    visibleMenuKeys TEXT NOT NULL DEFAULT 'ALL',
    ownerMenuKeys TEXT NOT NULL DEFAULT 'ALL',
    adminMenuKeys TEXT NOT NULL DEFAULT 'ALL',
    kasirMenuKeys TEXT NOT NULL DEFAULT 'penjualan,retur_penjualan,piutang,data_produk,data_stok,data_customer,cashbox,arus_uang,laporan_harian,pengaturan_printer,pengaturan_mode,pengaturan_password,about',
    termsText TEXT NOT NULL DEFAULT '',
    uploadEndpointUrl TEXT NOT NULL DEFAULT '',
    currentOperatorId INTEGER NOT NULL DEFAULT 1
);
"""
