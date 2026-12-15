package com.kasirkupos.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CategoryEntity::class,
        PriceLevelEntity::class,
        ProductPriceEntity::class,
        ProductEntity::class,
        DiscountPackageEntity::class,
        StockMovementEntity::class,
        CustomerEntity::class,
        SupplierEntity::class,
        OperatorEntity::class,
        CashboxEntity::class,
        CashFlowEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        PurchaseEntity::class,
        PurchaseItemEntity::class,
        ReturnRecordEntity::class,
        DebtReceivableEntity::class,
        StoreSettingsEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun posDao(): PosDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE store_settings ADD COLUMN ownerMenuKeys TEXT NOT NULL DEFAULT 'ALL'")
                db.execSQL("ALTER TABLE store_settings ADD COLUMN adminMenuKeys TEXT NOT NULL DEFAULT 'ALL'")
                db.execSQL(
                    "ALTER TABLE store_settings ADD COLUMN kasirMenuKeys TEXT NOT NULL DEFAULT 'penjualan,retur_penjualan,pengeluaran_umum,piutang,data_produk,data_stok,data_customer,cashbox,arus_uang,laporan_harian,pengaturan_printer,pengaturan_mode,pengaturan_password,about'"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "kasirku_pos.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        fun checkpoint() {
            val db = INSTANCE ?: return
            if (db.isOpen) {
                db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                    cursor.moveToFirst()
                }
            }
        }

        fun closeAndResetInstance() {
            synchronized(this) {
                INSTANCE?.let {
                    if (it.isOpen) {
                        it.close()
                    }
                }
                INSTANCE = null
            }
        }
    }
}
