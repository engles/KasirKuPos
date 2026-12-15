package com.kasirkupos.util

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.kasirkupos.data.local.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LocalDatabaseSummary(
    val fileSizeBytes: Long = 0L,
    val tableCount: Int = 0,
    val totalRows: Long = 0L
)

data class StagedSqliteRestoreInfo(
    val fileName: String,
    val fileSizeBytes: Long,
    val tables: List<RemoteTableSummary>,
    val totalRows: Long
)

object LocalSqliteBackupManager {

    private const val DB_FILE_NAME = "kasirku_pos.db"
    private const val STAGING_RESTORE_FILE = "local_sqlite_restore_staging.db"
    private val REQUIRED_TABLES = setOf("products", "sales", "cashboxes", "operators", "store_settings")

    fun defaultBackupFileName(timestamp: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(timestamp))
        return "kasirku_pos_backup_$stamp.db"
    }

    fun getLocalDatabaseSummary(context: Context): LocalDatabaseSummary {
        AppDatabase.checkpoint()
        val dbFile = context.getDatabasePath(DB_FILE_NAME)
        if (!PythonAnywhereSqliteManager.isValidSqliteFile(dbFile)) {
            return LocalDatabaseSummary()
        }
        val tables = runCatching { PythonAnywhereSqliteManager.inspectSqliteTables(dbFile) }.getOrDefault(emptyList())
        return LocalDatabaseSummary(
            fileSizeBytes = dbFile.length(),
            tableCount = tables.size,
            totalRows = tables.sumOf { it.rowCount }
        )
    }

    suspend fun backupDatabaseToUri(context: Context, destinationUri: Uri): Result<LocalDatabaseSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                AppDatabase.checkpoint()
                val dbFile = context.getDatabasePath(DB_FILE_NAME)
                require(PythonAnywhereSqliteManager.isValidSqliteFile(dbFile)) {
                    "Database SQLite lokal belum tersedia atau tidak valid"
                }

                val snapshot = File(context.cacheDir, "local_sqlite_backup_snapshot.db")
                dbFile.copyTo(snapshot, overwrite = true)
                try {
                    val out = context.contentResolver.openOutputStream(destinationUri)
                        ?: throw IllegalStateException("Tidak dapat menulis ke lokasi penyimpanan yang dipilih")
                    out.use { outputStream ->
                        snapshot.inputStream().use { inputStream ->
                            inputStream.copyTo(outputStream)
                        }
                        outputStream.flush()
                    }
                    val tables = PythonAnywhereSqliteManager.inspectSqliteTables(snapshot)
                    LocalDatabaseSummary(
                        fileSizeBytes = snapshot.length(),
                        tableCount = tables.size,
                        totalRows = tables.sumOf { it.rowCount }
                    )
                } finally {
                    snapshot.delete()
                }
            }
        }

    suspend fun stageAndValidateRestoreUri(
        context: Context,
        sourceUri: Uri,
        displayName: String
    ): Result<StagedSqliteRestoreInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val stagingFile = getStagingFile(context)
            val tmpFile = File(context.cacheDir, "$STAGING_RESTORE_FILE.tmp")

            val input = context.contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Tidak dapat membuka file dari penyimpanan lokal")
            input.use { inStream ->
                FileOutputStream(tmpFile).use { outStream ->
                    inStream.copyTo(outStream)
                }
            }

            if (!PythonAnywhereSqliteManager.isValidSqliteFile(tmpFile)) {
                tmpFile.delete()
                throw IllegalStateException("File yang dipilih bukan database SQLite (.db) yang valid")
            }

            val tables = try {
                verifySqliteIntegrityAndInspect(tmpFile)
            } catch (e: Exception) {
                tmpFile.delete()
                throw e
            }

            val missing = validateRequiredKasirKuTables(tables.map { it.name })
            if (missing.isNotEmpty()) {
                tmpFile.delete()
                throw IllegalStateException(
                    "Struktur tabel tidak sesuai database KasirKu POS (kurang: ${missing.joinToString()})"
                )
            }

            if (stagingFile.exists()) stagingFile.delete()
            if (!tmpFile.renameTo(stagingFile)) {
                tmpFile.copyTo(stagingFile, overwrite = true)
                tmpFile.delete()
            }

            StagedSqliteRestoreInfo(
                fileName = displayName.ifBlank { "backup_sqlite.db" },
                fileSizeBytes = stagingFile.length(),
                tables = tables,
                totalRows = tables.sumOf { it.rowCount }
            )
        }
    }

    suspend fun applyStagedRestore(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val stagingFile = getStagingFile(context)
            require(PythonAnywhereSqliteManager.isValidSqliteFile(stagingFile)) {
                "File restore SQLite belum siap atau sudah kedaluwarsa"
            }
            val tables = verifySqliteIntegrityAndInspect(stagingFile)
            val missing = validateRequiredKasirKuTables(tables.map { it.name })
            require(missing.isEmpty()) {
                "Struktur tabel tidak lengkap (${missing.joinToString()})"
            }

            val targetDb = context.getDatabasePath(DB_FILE_NAME)
            targetDb.parentFile?.mkdirs()

            AppDatabase.checkpoint()
            if (targetDb.exists()) {
                targetDb.copyTo(File(targetDb.parentFile, "$DB_FILE_NAME.bak"), overwrite = true)
            }

            AppDatabase.closeAndResetInstance()
            File(targetDb.parentFile, "$DB_FILE_NAME-wal").delete()
            File(targetDb.parentFile, "$DB_FILE_NAME-shm").delete()
            stagingFile.copyTo(targetDb, overwrite = true)
            stagingFile.delete()

            "Database SQLite berhasil dipulihkan (${tables.size} tabel, ${tables.sumOf { it.rowCount }} baris)."
        }
    }

    fun clearStagedRestore(context: Context) {
        getStagingFile(context).delete()
    }

    internal fun validateRequiredKasirKuTables(tableNames: Collection<String>): List<String> {
        val normalized = tableNames.map { it.lowercase() }.toSet()
        return REQUIRED_TABLES.filterNot { it in normalized }.sorted()
    }

    private fun verifySqliteIntegrityAndInspect(dbFile: File): List<RemoteTableSummary> {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        db.use { conn ->
            conn.rawQuery("PRAGMA quick_check(1)", null).use { c ->
                if (!c.moveToFirst() || !c.getString(0).equals("ok", ignoreCase = true)) {
                    throw IllegalStateException("File SQLite terindikasi rusak atau korup")
                }
            }
        }
        return PythonAnywhereSqliteManager.inspectSqliteTables(dbFile)
    }

    private fun getStagingFile(context: Context): File = File(context.cacheDir, STAGING_RESTORE_FILE)
}
