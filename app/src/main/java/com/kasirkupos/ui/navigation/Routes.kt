package com.kasirkupos.ui.navigation

import com.kasirkupos.data.local.StoreSettingsEntity

enum class MenuGroup(val title: String) {
    TRANSAKSI_PRODUK("Transaksi Produk"),
    TRANSAKSI_KEUANGAN("Transaksi Keuangan"),
    PRODUK("Produk"),
    KONTAK("Kontak"),
    USER("User"),
    KEUANGAN("Keuangan"),
    LAPORAN_UMUM("Laporan Umum"),
    PENGATURAN("Pengaturan")
}

object RoleMenuDefaults {
    const val OWNER_DEFAULT = "ALL"
    const val ADMIN_DEFAULT = "ALL"
    val KASIR_DEFAULT = listOf(
        "penjualan",
        "retur_penjualan",
        "piutang",
        "data_produk",
        "data_stok",
        "data_customer",
        "cashbox",
        "arus_uang",
        "laporan_harian",
        "laporan_penjualan",
        "laporan_arus_kas",
        "laporan_mutasi_stok",
        "pengaturan_printer",
        "pengaturan_mode",
        "pengaturan_password",
        "about"
    ).joinToString(",")

    fun defaultForRole(role: String): String = when (role.uppercase()) {
        "OWNER" -> OWNER_DEFAULT
        "ADMIN" -> ADMIN_DEFAULT
        else -> KASIR_DEFAULT
    }

    fun rawKeysForRole(role: String, settings: StoreSettingsEntity): String = when (role.uppercase()) {
        "OWNER" -> settings.ownerMenuKeys
        "ADMIN" -> settings.adminMenuKeys
        else -> settings.kasirMenuKeys
    }

    fun resolveEnabledKeys(role: String, settings: StoreSettingsEntity): Set<String> {
        val raw = rawKeysForRole(role, settings)
        val keys = if (raw == "ALL") {
            AppScreen.entries.map { it.menuKey }.toMutableSet()
        } else {
            raw.split(",").filter { it.isNotBlank() }.toMutableSet()
        }
        // Always keep POS screen available, and Menu Settings available for OWNER
        keys.add(AppScreen.PENJUALAN.menuKey)
        if (role.uppercase() == "OWNER") {
            keys.add(AppScreen.PENGATURAN_MENU.menuKey)
        }
        return keys
    }
}

enum class AppScreen(
    val route: String,
    val title: String,
    val group: MenuGroup,
    val menuKey: String,
    val isCore: Boolean = false
) {
    // Transaksi Produk
    PENJUALAN("penjualan", "Penjualan", MenuGroup.TRANSAKSI_PRODUK, "penjualan", isCore = true),
    RETUR_PENJUALAN("retur_penjualan", "Retur Penjualan", MenuGroup.TRANSAKSI_PRODUK, "retur_penjualan"),
    PEMBELIAN("pembelian", "Pembelian", MenuGroup.TRANSAKSI_PRODUK, "pembelian"),
    RETUR_PEMBELIAN("retur_pembelian", "Retur Pembelian", MenuGroup.TRANSAKSI_PRODUK, "retur_pembelian"),

    // Transaksi Keuangan
    PENGELUARAN_UMUM("pengeluaran_umum", "Pengeluaran Umum", MenuGroup.TRANSAKSI_KEUANGAN, "pengeluaran_umum"),
    PENGELUARAN_PENGIRIMAN("pengeluaran_pengiriman", "Pengeluaran Pengiriman", MenuGroup.TRANSAKSI_KEUANGAN, "pengeluaran_pengiriman"),
    PEMASUKAN_LAIN("pemasukan_lain", "Pemasukan Lain-lain", MenuGroup.TRANSAKSI_KEUANGAN, "pemasukan_lain"),
    HUTANG("hutang", "Hutang", MenuGroup.TRANSAKSI_KEUANGAN, "hutang"),
    PIUTANG("piutang", "Piutang", MenuGroup.TRANSAKSI_KEUANGAN, "piutang"),

    // Produk
    KATEGORI_PRODUK("kategori_produk", "Kategori Produk", MenuGroup.PRODUK, "kategori_produk"),
    DATA_PRODUK("data_produk", "Data Produk", MenuGroup.PRODUK, "data_produk", isCore = true),
    DATA_STOK("data_stok", "Data Stok", MenuGroup.PRODUK, "data_stok"),
    PAKET_DISKON("paket_diskon", "Paket Diskon", MenuGroup.PRODUK, "paket_diskon"),
    LEVEL_HARGA("level_harga", "Level Harga", MenuGroup.PRODUK, "level_harga"),

    // Kontak
    DATA_CUSTOMER("data_customer", "Data Customer", MenuGroup.KONTAK, "data_customer"),
    DATA_SUPPLIER("data_supplier", "Data Supplier", MenuGroup.KONTAK, "data_supplier"),

    // User
    OPERATOR("operator", "Operator", MenuGroup.USER, "operator"),

    // Keuangan
    CASHBOX("cashbox", "Cashbox", MenuGroup.KEUANGAN, "cashbox", isCore = true),
    ARUS_UANG("arus_uang", "Arus Uang", MenuGroup.KEUANGAN, "arus_uang"),
    PENAMBAHAN_SALDO("penambahan_saldo", "Penambahan Saldo", MenuGroup.KEUANGAN, "penambahan_saldo"),
    PENGURANGAN_SALDO("pengurangan_saldo", "Pengurangan Saldo", MenuGroup.KEUANGAN, "pengurangan_saldo"),
    PEMINDAHAN_SALDO("pemindahan_saldo", "Pemindahan Saldo", MenuGroup.KEUANGAN, "pemindahan_saldo"),

    // Laporan Umum
    LAPORAN_HARIAN("laporan_harian", "Laporan Harian", MenuGroup.LAPORAN_UMUM, "laporan_harian", isCore = true),
    LAPORAN_PENJUALAN("laporan_penjualan", "Laporan Penjualan", MenuGroup.LAPORAN_UMUM, "laporan_penjualan", isCore = true),
    LAPORAN_ARUS_KAS("laporan_arus_kas", "Laporan Arus Kas", MenuGroup.LAPORAN_UMUM, "laporan_arus_kas", isCore = true),
    LAPORAN_MUTASI_STOK("laporan_mutasi_stok", "Laporan Mutasi Stok", MenuGroup.LAPORAN_UMUM, "laporan_mutasi_stok", isCore = true),
    LAPORAN_BULANAN("laporan_bulanan", "Laporan Bulanan", MenuGroup.LAPORAN_UMUM, "laporan_bulanan"),
    LAPORAN_TAHUNAN("laporan_tahunan", "Laporan Tahunan", MenuGroup.LAPORAN_UMUM, "laporan_tahunan"),
    LAPORAN_SALDO("laporan_saldo", "Laporan Saldo", MenuGroup.LAPORAN_UMUM, "laporan_saldo"),
    UPLOAD_LAPORAN("upload_laporan", "Upload Laporan", MenuGroup.LAPORAN_UMUM, "upload_laporan"),

    // Pengaturan
    PENGATURAN_TOKO("pengaturan_toko", "Pengaturan Toko", MenuGroup.PENGATURAN, "pengaturan_toko", isCore = true),
    PENGATURAN_PASSWORD("pengaturan_password", "Pengaturan Password", MenuGroup.PENGATURAN, "pengaturan_password"),
    PENGATURAN_LOGO_TOKO("pengaturan_logo_toko", "Pengaturan Logo Toko", MenuGroup.PENGATURAN, "pengaturan_logo_toko"),
    PENGATURAN_LOGO_STRUK("pengaturan_logo_struk", "Pengaturan Logo Struk", MenuGroup.PENGATURAN, "pengaturan_logo_struk"),
    PENGATURAN_PRINTER("pengaturan_printer", "Pengaturan Printer", MenuGroup.PENGATURAN, "pengaturan_printer", isCore = true),
    PENGATURAN_MODE("pengaturan_mode", "Pengaturan Mode", MenuGroup.PENGATURAN, "pengaturan_mode"),
    PENGATURAN_MENU("pengaturan_menu", "Pengaturan Menu", MenuGroup.PENGATURAN, "pengaturan_menu", isCore = true),
    LOKASI_TOKO("lokasi_toko", "Lokasi Toko", MenuGroup.PENGATURAN, "lokasi_toko"),
    TANDA_TANGAN("tanda_tangan", "Tanda Tangan", MenuGroup.PENGATURAN, "tanda_tangan"),
    TERMS("terms", "Terms", MenuGroup.PENGATURAN, "terms"),
    ABOUT("about", "About", MenuGroup.PENGATURAN, "about"),
    RESET_DATA("reset_data", "Reset Data", MenuGroup.PENGATURAN, "reset_data"),
    TRANSFER_DATA("transfer_data", "Transfer Data", MenuGroup.PENGATURAN, "transfer_data"),
    JARINGAN_LOKAL("jaringan_lokal", "Server & Client LAN", MenuGroup.PENGATURAN, "jaringan_lokal"),
    DATABASE_PYTHONANYWHERE("database_pythonanywhere", "Database PythonAnywhere", MenuGroup.PENGATURAN, "database_pythonanywhere");

    fun isVisibleForRole(role: String, settings: StoreSettingsEntity): Boolean {
        return RoleMenuDefaults.resolveEnabledKeys(role, settings).contains(menuKey)
    }

    companion object {
        fun fromRoute(route: String?): AppScreen =
            entries.firstOrNull { it.route == route } ?: PENJUALAN
    }
}
