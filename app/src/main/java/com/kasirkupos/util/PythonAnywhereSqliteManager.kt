package com.kasirkupos.util

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.kasirkupos.data.local.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class PythonAnywhereMode(val title: String, val subtitle: String) {
    FILES_API(
        title = "Files API Resmi",
        subtitle = "Akses langsung file .db di /home/<user>/ via API Token PythonAnywhere"
    ),
    WEB_APP(
        title = "Web App API (Flask)",
        subtitle = "Query SQL & sinkronisasi langsung lewat endpoint https://<user>.pythonanywhere.com"
    )
}

data class PythonAnywhereConfig(
    val mode: PythonAnywhereMode = PythonAnywhereMode.FILES_API,
    val apiHost: String = "www.pythonanywhere.com",
    val username: String = "",
    val remotePath: String = "",
    val webAppUrl: String = "",
    val apiToken: String = "",
    val lastSyncAt: Long = 0L,
    val lastSyncNote: String = "",
    val autoUploadEnabled: Boolean = false,
    val autoRestoreOnStart: Boolean = false,
    val autoDownloadAndRestore: Boolean = false
)

data class RemoteTableSummary(
    val name: String,
    val rowCount: Long
)

data class SqliteQueryResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val sourceLabel: String
)

data class RemoteConnectionSummary(
    val message: String,
    val remoteFileExists: Boolean? = null,
    val tables: List<RemoteTableSummary> = emptyList(),
    val sizeBytes: Long? = null
)

object PythonAnywhereSqliteManager {

    private const val PREFS_NAME = "pythonanywhere_sqlite_prefs"
    private const val KEY_MODE = "mode"
    private const val KEY_API_HOST = "api_host"
    private const val KEY_USERNAME = "username"
    private const val KEY_REMOTE_PATH = "remote_path"
    private const val KEY_WEB_APP_URL = "web_app_url"
    private const val KEY_API_TOKEN = "api_token"
    private const val KEY_LAST_SYNC_AT = "last_sync_at"
    private const val KEY_LAST_SYNC_NOTE = "last_sync_note"
    private const val KEY_AUTO_UPLOAD = "auto_upload_enabled"
    private const val KEY_AUTO_RESTORE = "auto_restore_on_start"
    private const val KEY_AUTO_DOWNLOAD_RESTORE = "auto_download_and_restore"
    private const val KEY_LAST_REMOTE_SHA256 = "last_remote_sha256"
    private const val KEY_SKIP_NEXT_AUTO_RESTORE = "skip_next_auto_restore"

    private const val PREVIEW_DB_NAME = "pythonanywhere_remote_preview.db"
    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    private val IDENTIFIER_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_]*$")
    private val USERNAME_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$")
    private val REQUIRED_KASIRKU_TABLES = setOf("products", "sales", "cashboxes", "operators", "store_settings")

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    fun loadConfig(context: Context): PythonAnywhereConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val modeName = prefs.getString(KEY_MODE, PythonAnywhereMode.FILES_API.name) ?: PythonAnywhereMode.FILES_API.name
        val mode = PythonAnywhereMode.entries.firstOrNull { it.name == modeName } ?: PythonAnywhereMode.FILES_API
        return PythonAnywhereConfig(
            mode = mode,
            apiHost = normalizeApiHost(prefs.getString(KEY_API_HOST, "www.pythonanywhere.com") ?: "www.pythonanywhere.com"),
            username = prefs.getString(KEY_USERNAME, "") ?: "",
            remotePath = prefs.getString(KEY_REMOTE_PATH, "") ?: "",
            webAppUrl = prefs.getString(KEY_WEB_APP_URL, "") ?: "",
            apiToken = prefs.getString(KEY_API_TOKEN, "") ?: "",
            lastSyncAt = prefs.getLong(KEY_LAST_SYNC_AT, 0L),
            lastSyncNote = prefs.getString(KEY_LAST_SYNC_NOTE, "") ?: "",
            autoUploadEnabled = prefs.getBoolean(KEY_AUTO_UPLOAD, false),
            autoRestoreOnStart = prefs.getBoolean(KEY_AUTO_RESTORE, false),
            autoDownloadAndRestore = prefs.getBoolean(KEY_AUTO_DOWNLOAD_RESTORE, false)
        )
    }

    fun saveConfig(context: Context, config: PythonAnywhereConfig): PythonAnywhereConfig {
        val cleanHost = normalizeApiHost(config.apiHost)
        val cleanUsername = config.username.trim()
        val cleanRemotePath = config.remotePath.trim().ifBlank {
            if (cleanUsername.isNotBlank()) "/home/$cleanUsername/kasirku_pos.db" else ""
        }
        val cleanWebUrl = config.webAppUrl.trim().trimEnd('/')
        val cleanToken = config.apiToken.trim()

        val saved = config.copy(
            apiHost = cleanHost,
            username = cleanUsername,
            remotePath = cleanRemotePath,
            webAppUrl = cleanWebUrl,
            apiToken = cleanToken
        )

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_MODE, saved.mode.name)
            .putString(KEY_API_HOST, saved.apiHost)
            .putString(KEY_USERNAME, saved.username)
            .putString(KEY_REMOTE_PATH, saved.remotePath)
            .putString(KEY_WEB_APP_URL, saved.webAppUrl)
            .putString(KEY_API_TOKEN, saved.apiToken)
            .putLong(KEY_LAST_SYNC_AT, saved.lastSyncAt)
            .putString(KEY_LAST_SYNC_NOTE, saved.lastSyncNote)
            .putBoolean(KEY_AUTO_UPLOAD, saved.autoUploadEnabled)
            .putBoolean(KEY_AUTO_RESTORE, saved.autoRestoreOnStart)
            .putBoolean(KEY_AUTO_DOWNLOAD_RESTORE, saved.autoDownloadAndRestore)
            .apply()

        return saved
    }

    fun getLastSyncedRemoteSha256(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_REMOTE_SHA256, "")
            .orEmpty()
    }

    fun setLastSyncedRemoteSha256(context: Context, sha256: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_REMOTE_SHA256, sha256)
            .apply()
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun setSkipNextAutoRestore(context: Context, skip: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SKIP_NEXT_AUTO_RESTORE, skip)
            .apply()
    }

    fun consumeSkipNextAutoRestore(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val shouldSkip = prefs.getBoolean(KEY_SKIP_NEXT_AUTO_RESTORE, false)
        if (shouldSkip) {
            prefs.edit().putBoolean(KEY_SKIP_NEXT_AUTO_RESTORE, false).apply()
        }
        return shouldSkip
    }

    fun hasValidSyncCredentials(config: PythonAnywhereConfig): Boolean {
        if (config.apiToken.isBlank()) return false
        return when (config.mode) {
            PythonAnywhereMode.FILES_API -> USERNAME_REGEX.matches(config.username.trim())
            PythonAnywhereMode.WEB_APP -> validateHttpsUrl(config.webAppUrl).isSuccess
        }
    }

    fun getPreviewFile(context: Context): File = File(context.cacheDir, PREVIEW_DB_NAME)

    fun normalizeApiHost(host: String): String {
        val trimmed = host.trim().lowercase()
        return if (trimmed == "eu.pythonanywhere.com") "eu.pythonanywhere.com" else "www.pythonanywhere.com"
    }

    fun validateHttpsUrl(rawUrl: String): Result<HttpUrl> {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("URL Web App PythonAnywhere belum diisi"))
        }
        val parsed = trimmed.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("Format URL tidak valid"))
        if (!parsed.isHttps) {
            return Result.failure(IllegalArgumentException("URL wajib menggunakan protokol HTTPS"))
        }
        val host = parsed.host.lowercase()
        if (isDisallowedHost(host)) {
            return Result.failure(IllegalArgumentException("Host tidak diizinkan untuk akses remote"))
        }
        return Result.success(parsed)
    }

    fun normalizeRemoteFilePath(rawPath: String, username: String): Result<String> {
        val cleanUser = username.trim()
        if (!USERNAME_REGEX.matches(cleanUser)) {
            return Result.failure(IllegalArgumentException("Username PythonAnywhere tidak valid"))
        }
        val candidate = rawPath.trim().ifBlank { "/home/$cleanUser/kasirku_pos.db" }
        if (!candidate.startsWith("/") || candidate.contains('\u0000') || candidate.contains('?') || candidate.contains('#')) {
            return Result.failure(IllegalArgumentException("Path file remote harus diawali '/' tanpa karakter query"))
        }
        val segments = candidate.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty() || segments.any { it == "." || it == ".." }) {
            return Result.failure(IllegalArgumentException("Path file remote tidak valid"))
        }
        return Result.success("/" + segments.joinToString("/"))
    }

    fun isValidSqliteIdentifier(name: String): Boolean = IDENTIFIER_REGEX.matches(name.trim())

    fun isReadOnlySqlQuery(sql: String): Boolean {
        val stripped = stripLeadingSqlComments(sql).trim()
        if (stripped.isEmpty()) return false
        val withoutTrailingSemi = stripped.removeSuffix(";").trimEnd()
        if (withoutTrailingSemi.contains(';')) return false
        val firstToken = withoutTrailingSemi.takeWhile { !it.isWhitespace() && it != '(' }.uppercase()
        return firstToken in setOf("SELECT", "WITH", "PRAGMA", "EXPLAIN")
    }

    fun isValidSqliteHeader(headerBytes: ByteArray): Boolean {
        if (headerBytes.size < SQLITE_MAGIC.size) return false
        for (i in SQLITE_MAGIC.indices) {
            if (headerBytes[i] != SQLITE_MAGIC[i]) return false
        }
        return true
    }

    fun isValidSqliteFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 100L) return false
        val header = ByteArray(SQLITE_MAGIC.size)
        FileInputStream(file).use { input ->
            val read = input.read(header)
            if (read < SQLITE_MAGIC.size) return false
        }
        return isValidSqliteHeader(header)
    }

    suspend fun testConnection(config: PythonAnywhereConfig): Result<RemoteConnectionSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.apiToken.trim()
            require(token.isNotBlank()) { "API Token wajib diisi" }

            when (config.mode) {
                PythonAnywhereMode.FILES_API -> {
                    val remotePath = normalizeRemoteFilePath(config.remotePath, config.username).getOrThrow()
                    val host = normalizeApiHost(config.apiHost)
                    val user = config.username.trim()

                    val cpuUrl = "https://$host/api/v0/user/$user/cpu/"
                    val cpuReq = Request.Builder()
                        .url(cpuUrl)
                        .header("Authorization", "Token $token")
                        .get()
                        .build()

                    client.newCall(cpuReq).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("Auth PythonAnywhere gagal (HTTP ${resp.code}): ${resp.message}")
                        }
                    }

                    // Check whether target .db exists by listing its parent directory
                    val parentDir = remotePath.substringBeforeLast('/', "/home/$user")
                    val fileName = remotePath.substringAfterLast('/')
                    val listUrl = "https://$host/api/v0/user/$user/files/path${parentDir.ifBlank { "/" }}/"
                    val listReq = Request.Builder()
                        .url(listUrl)
                        .header("Authorization", "Token $token")
                        .get()
                        .build()

                    var exists: Boolean? = null
                    client.newCall(listReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val json = JSONObject(resp.body?.string().orEmpty())
                            exists = json.has(fileName)
                        }
                    }

                    val statusDetail = when (exists) {
                        true -> "File '$remotePath' ditemukan dan siap diunduh."
                        false -> "Koneksi berhasil! File '$remotePath' belum ada di server (siap di-upload)."
                        null -> "Koneksi PythonAnywhere berhasil."
                    }
                    RemoteConnectionSummary(
                        message = statusDetail,
                        remoteFileExists = exists
                    )
                }

                PythonAnywhereMode.WEB_APP -> {
                    val baseUrl = validateHttpsUrl(config.webAppUrl).getOrThrow().toString().trimEnd('/')
                    val tables = fetchRemoteTablesFromWebApp(baseUrl, token)
                    RemoteConnectionSummary(
                        message = "Terhubung ke Web App! Ditemukan ${tables.size} tabel SQLite.",
                        remoteFileExists = true,
                        tables = tables
                    )
                }
            }
        }
    }

    suspend fun uploadLocalDatabase(context: Context, config: PythonAnywhereConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.apiToken.trim()
            require(token.isNotBlank()) { "API Token wajib diisi" }

            AppDatabase.checkpoint()
            val dbFile = context.getDatabasePath("kasirku_pos.db")
            require(dbFile.exists() && isValidSqliteFile(dbFile)) {
                "File database SQLite lokal tidak ditemukan atau belum siap"
            }

            val snapshot = File(context.cacheDir, "kasirku_pos_upload_snapshot.db")
            dbFile.copyTo(snapshot, overwrite = true)
            try {
                when (config.mode) {
                    PythonAnywhereMode.FILES_API -> {
                        val remotePath = normalizeRemoteFilePath(config.remotePath, config.username).getOrThrow()
                        val host = normalizeApiHost(config.apiHost)
                        val user = config.username.trim()
                        val url = "https://$host/api/v0/user/$user/files/path$remotePath"
                        val body = MultipartBody.Builder()
                            .setType(MultipartBody.FORM)
                            .addFormDataPart(
                                "content",
                                remotePath.substringAfterLast('/'),
                                snapshot.asRequestBody("application/octet-stream".toMediaType())
                            )
                            .build()

                        val req = Request.Builder()
                            .url(url)
                            .header("Authorization", "Token $token")
                            .post(body)
                            .build()

                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                val err = resp.body?.string().orEmpty().take(180)
                                throw IllegalStateException("Upload gagal (HTTP ${resp.code}): $err")
                            }
                        }
                        "Database (${snapshot.length() / 1024} KB) berhasil di-upload ke $remotePath"
                    }

                    PythonAnywhereMode.WEB_APP -> {
                        val baseUrl = validateHttpsUrl(config.webAppUrl).getOrThrow().toString().trimEnd('/')
                        val body = MultipartBody.Builder()
                            .setType(MultipartBody.FORM)
                            .addFormDataPart(
                                "file",
                                "kasirku_pos.db",
                                snapshot.asRequestBody("application/octet-stream".toMediaType())
                            )
                            .build()

                        val req = Request.Builder()
                            .url("$baseUrl/api/sqlite/upload")
                            .header("Authorization", "Bearer $token")
                            .post(body)
                            .build()

                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                val err = resp.body?.string().orEmpty().take(180)
                                throw IllegalStateException("Upload gagal (HTTP ${resp.code}): $err")
                            }
                        }
                        "Database (${snapshot.length() / 1024} KB) berhasil di-upload ke Web App"
                    }
                }.also {
                    val uploadedHash = computeFileSha256(snapshot)
                    setLastSyncedRemoteSha256(context, uploadedHash)
                }
            } finally {
                snapshot.delete()
            }
        }
    }

    suspend fun downloadAndInspectRemoteDatabase(
        context: Context,
        config: PythonAnywhereConfig
    ): Result<RemoteConnectionSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.apiToken.trim()
            require(token.isNotBlank()) { "API Token wajib diisi" }

            val request = when (config.mode) {
                PythonAnywhereMode.FILES_API -> {
                    val remotePath = normalizeRemoteFilePath(config.remotePath, config.username).getOrThrow()
                    val host = normalizeApiHost(config.apiHost)
                    val user = config.username.trim()
                    Request.Builder()
                        .url("https://$host/api/v0/user/$user/files/path$remotePath")
                        .header("Authorization", "Token $token")
                        .get()
                        .build()
                }
                PythonAnywhereMode.WEB_APP -> {
                    val baseUrl = validateHttpsUrl(config.webAppUrl).getOrThrow().toString().trimEnd('/')
                    Request.Builder()
                        .url("$baseUrl/api/sqlite/download")
                        .header("Authorization", "Bearer $token")
                        .get()
                        .build()
                }
            }

            val tmpFile = File(context.cacheDir, "$PREVIEW_DB_NAME.tmp")
            val finalFile = getPreviewFile(context)

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty().take(180)
                    throw IllegalStateException("Download gagal (HTTP ${resp.code}): $err")
                }
                val body = resp.body ?: throw IllegalStateException("Respon server kosong")
                FileOutputStream(tmpFile).use { out ->
                    body.byteStream().copyTo(out)
                }
            }

            if (!isValidSqliteFile(tmpFile)) {
                tmpFile.delete()
                throw IllegalStateException("File dari PythonAnywhere bukan database SQLite yang valid")
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }

            val tables = inspectSqliteTables(finalFile)
            RemoteConnectionSummary(
                message = "Berhasil mengunduh SQLite (${finalFile.length() / 1024} KB, ${tables.size} tabel).",
                remoteFileExists = true,
                tables = tables,
                sizeBytes = finalFile.length()
            )
        }
    }

    suspend fun fetchTables(context: Context, config: PythonAnywhereConfig): Result<List<RemoteTableSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            when (config.mode) {
                PythonAnywhereMode.WEB_APP -> {
                    val token = config.apiToken.trim()
                    require(token.isNotBlank()) { "API Token wajib diisi" }
                    val baseUrl = validateHttpsUrl(config.webAppUrl).getOrThrow().toString().trimEnd('/')
                    fetchRemoteTablesFromWebApp(baseUrl, token)
                }
                PythonAnywhereMode.FILES_API -> {
                    val preview = getPreviewFile(context)
                    require(isValidSqliteFile(preview)) { "Unduh file SQLite terlebih dahulu untuk melihat daftar tabel" }
                    inspectSqliteTables(preview)
                }
            }
        }
    }

    suspend fun queryTablePreview(
        context: Context,
        config: PythonAnywhereConfig,
        tableName: String,
        limit: Int = 100
    ): Result<SqliteQueryResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(isValidSqliteIdentifier(tableName)) { "Nama tabel tidak valid" }
            val safeLimit = limit.coerceIn(1, 200)
            val sql = "SELECT * FROM \"$tableName\" LIMIT $safeLimit"
            executeReadOnlyQueryInternal(context, config, sql, sourceLabel = "Tabel: $tableName")
        }
    }

    suspend fun runReadOnlyQuery(
        context: Context,
        config: PythonAnywhereConfig,
        sql: String
    ): Result<SqliteQueryResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(isReadOnlySqlQuery(sql)) {
                "Hanya query baca (SELECT, WITH, PRAGMA, EXPLAIN) 1 pernyataan yang diizinkan"
            }
            executeReadOnlyQueryInternal(context, config, sql.trim(), sourceLabel = "Hasil Query SQL")
        }
    }

    data class DownloadedSnapshotBundle(
        val snapshot: LanFullStateSnapshot,
        val tables: List<RemoteTableSummary>,
        val sha256: String,
        val fileSizeBytes: Long
    )

    suspend fun readPreviewAsSnapshot(context: Context): Result<DownloadedSnapshotBundle> = withContext(Dispatchers.IO) {
        runCatching {
            val preview = getPreviewFile(context)
            require(isValidSqliteFile(preview)) { "Belum ada file SQLite hasil unduhan yang valid" }

            val tables = inspectSqliteTables(preview)
            val tableNames = tables.map { it.name.lowercase() }.toSet()
            val missing = REQUIRED_KASIRKU_TABLES.filterNot { it in tableNames }
            require(missing.isEmpty()) {
                "Database ini bukan database KasirKu POS (tabel tidak lengkap: ${missing.joinToString()})"
            }

            // Save local safety backup before applying live snapshot
            val targetDb = context.getDatabasePath("kasirku_pos.db")
            AppDatabase.checkpoint()
            if (targetDb.exists()) {
                targetDb.copyTo(File(targetDb.parentFile, "kasirku_pos.db.bak"), overwrite = true)
            }

            val snapshot = readSqliteSnapshotFromFile(preview, tableNames)
            val sha256 = computeFileSha256(preview)
            DownloadedSnapshotBundle(
                snapshot = snapshot,
                tables = tables,
                sha256 = sha256,
                fileSizeBytes = preview.length()
            )
        }
    }

    private fun readSqliteSnapshotFromFile(dbFile: File, availableTablesLower: Set<String>): LanFullStateSnapshot {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return db.use { conn ->
            fun <T> readTable(tableName: String, mapper: (Cursor) -> T): List<T> {
                if (tableName.lowercase() !in availableTablesLower) return emptyList()
                val out = mutableListOf<T>()
                conn.rawQuery("SELECT * FROM \"$tableName\"", null).use { c ->
                    while (c.moveToNext()) {
                        out.add(mapper(c))
                    }
                }
                return out
            }

            val categories = readTable("categories") { c ->
                CategoryEntity(
                    id = c.optLong("id"),
                    name = c.optString("name"),
                    colorHex = c.optString("colorHex", "#0B6E4F")
                )
            }
            val priceLevels = readTable("price_levels") { c ->
                PriceLevelEntity(
                    id = c.optLong("id"),
                    name = c.optString("name"),
                    discountPercent = c.optDouble("discountPercent", 0.0),
                    description = c.optString("description")
                )
            }
            val productPrices = readTable("product_prices") { c ->
                ProductPriceEntity(
                    id = c.optLong("id"),
                    productId = c.optLong("productId"),
                    priceLevelId = c.optLong("priceLevelId"),
                    customPrice = c.optLong("customPrice")
                )
            }
            val products = readTable("products") { c ->
                ProductEntity(
                    id = c.optLong("id"),
                    barcode = c.optString("barcode"),
                    sku = c.optString("sku"),
                    name = c.optString("name"),
                    categoryId = c.optLong("categoryId", 1L),
                    buyPrice = c.optLong("buyPrice"),
                    sellPrice = c.optLong("sellPrice"),
                    stock = c.optInt("stock"),
                    minStock = c.optInt("minStock", 5),
                    unit = c.optString("unit", "Pcs"),
                    colorTag = c.optString("colorTag", "#0B6E4F"),
                    isActive = c.optBool("isActive", true)
                )
            }
            val discountPackages = readTable("discount_packages") { c ->
                DiscountPackageEntity(
                    id = c.optLong("id"),
                    name = c.optString("name"),
                    description = c.optString("description"),
                    discountType = c.optString("discountType", "PERCENT"),
                    discountValue = c.optDouble("discountValue", 0.0),
                    minQty = c.optInt("minQty", 1),
                    minTotal = c.optLong("minTotal"),
                    isActive = c.optBool("isActive", true)
                )
            }
            val stockMovements = readTable("stock_movements") { c ->
                StockMovementEntity(
                    id = c.optLong("id"),
                    productId = c.optLong("productId"),
                    productName = c.optString("productName"),
                    type = c.optString("type", "IN"),
                    qtyChange = c.optInt("qtyChange"),
                    stockAfter = c.optInt("stockAfter"),
                    note = c.optString("note"),
                    timestamp = c.optLong("timestamp", System.currentTimeMillis())
                )
            }
            val customers = readTable("customers") { c ->
                CustomerEntity(
                    id = c.optLong("id"),
                    name = c.optString("name"),
                    phone = c.optString("phone"),
                    address = c.optString("address"),
                    priceLevelId = c.optLong("priceLevelId", 1L),
                    notes = c.optString("notes")
                )
            }
            val suppliers = readTable("suppliers") { c ->
                SupplierEntity(
                    id = c.optLong("id"),
                    name = c.optString("name"),
                    phone = c.optString("phone"),
                    address = c.optString("address"),
                    company = c.optString("company"),
                    notes = c.optString("notes")
                )
            }
            val operators = readTable("operators") { c ->
                OperatorEntity(
                    id = c.optLong("id"),
                    name = c.optString("name"),
                    username = c.optString("username"),
                    pin = c.optString("pin"),
                    role = c.optString("role", "KASIR"),
                    isActive = c.optBool("isActive", true)
                )
            }
            val cashboxes = readTable("cashboxes") { c ->
                CashboxEntity(
                    id = c.optLong("id"),
                    name = c.optString("name"),
                    type = c.optString("type", "TUNAI"),
                    balance = c.optLong("balance"),
                    accountNumber = c.optString("accountNumber")
                )
            }
            val cashFlows = readTable("cash_flows") { c ->
                CashFlowEntity(
                    id = c.optLong("id"),
                    cashboxId = c.optLong("cashboxId", 1L),
                    cashboxName = c.optString("cashboxName"),
                    type = c.optString("type", "IN"),
                    category = c.optString("category"),
                    amount = c.optLong("amount"),
                    description = c.optString("description"),
                    referenceNo = c.optString("referenceNo"),
                    operatorName = c.optString("operatorName"),
                    timestamp = c.optLong("timestamp", System.currentTimeMillis())
                )
            }
            val sales = readTable("sales") { c ->
                SaleEntity(
                    id = c.optLong("id"),
                    invoiceNo = c.optString("invoiceNo"),
                    queueNumber = c.optString("queueNumber", "A-001"),
                    customerId = c.optLongOrNull("customerId"),
                    customerName = c.optString("customerName", "Pelanggan Umum"),
                    customerPhone = c.optString("customerPhone"),
                    priceLevelName = c.optString("priceLevelName", "Umum"),
                    discountPackageName = c.optString("discountPackageName"),
                    subtotal = c.optLong("subtotal"),
                    discountAmount = c.optLong("discountAmount"),
                    taxAmount = c.optLong("taxAmount"),
                    total = c.optLong("total"),
                    paidAmount = c.optLong("paidAmount"),
                    changeAmount = c.optLong("changeAmount"),
                    paymentMethod = c.optString("paymentMethod", "TUNAI"),
                    cashboxId = c.optLong("cashboxId", 1L),
                    operatorName = c.optString("operatorName"),
                    status = c.optString("status", "SELESAI"),
                    notes = c.optString("notes"),
                    timestamp = c.optLong("timestamp", System.currentTimeMillis())
                )
            }
            val saleItems = readTable("sale_items") { c ->
                SaleItemEntity(
                    id = c.optLong("id"),
                    saleId = c.optLong("saleId"),
                    productId = c.optLong("productId"),
                    productName = c.optString("productName"),
                    barcode = c.optString("barcode"),
                    qty = c.optInt("qty"),
                    returnedQty = c.optInt("returnedQty"),
                    unitPrice = c.optLong("unitPrice"),
                    costPrice = c.optLong("costPrice"),
                    subtotal = c.optLong("subtotal")
                )
            }
            val purchases = readTable("purchases") { c ->
                PurchaseEntity(
                    id = c.optLong("id"),
                    invoiceNo = c.optString("invoiceNo"),
                    supplierId = c.optLongOrNull("supplierId"),
                    supplierName = c.optString("supplierName"),
                    total = c.optLong("total"),
                    paidAmount = c.optLong("paidAmount"),
                    paymentMethod = c.optString("paymentMethod", "TUNAI"),
                    cashboxId = c.optLong("cashboxId", 1L),
                    operatorName = c.optString("operatorName"),
                    status = c.optString("status", "SELESAI"),
                    notes = c.optString("notes"),
                    timestamp = c.optLong("timestamp", System.currentTimeMillis())
                )
            }
            val purchaseItems = readTable("purchase_items") { c ->
                PurchaseItemEntity(
                    id = c.optLong("id"),
                    purchaseId = c.optLong("purchaseId"),
                    productId = c.optLong("productId"),
                    productName = c.optString("productName"),
                    qty = c.optInt("qty"),
                    returnedQty = c.optInt("returnedQty"),
                    buyPrice = c.optLong("buyPrice"),
                    subtotal = c.optLong("subtotal")
                )
            }
            val returns = readTable("returns") { c ->
                ReturnRecordEntity(
                    id = c.optLong("id"),
                    returnNo = c.optString("returnNo"),
                    type = c.optString("type", "SALE_RETURN"),
                    refInvoiceNo = c.optString("refInvoiceNo"),
                    refId = c.optLong("refId"),
                    partnerName = c.optString("partnerName"),
                    totalRefund = c.optLong("totalRefund"),
                    cashboxId = c.optLong("cashboxId", 1L),
                    reason = c.optString("reason"),
                    operatorName = c.optString("operatorName"),
                    timestamp = c.optLong("timestamp", System.currentTimeMillis())
                )
            }
            val debtsReceivables = readTable("debts_receivables") { c ->
                DebtReceivableEntity(
                    id = c.optLong("id"),
                    type = c.optString("type", "PIUTANG"),
                    partnerId = c.optLongOrNull("partnerId"),
                    partnerName = c.optString("partnerName"),
                    partnerPhone = c.optString("partnerPhone"),
                    refInvoiceNo = c.optString("refInvoiceNo"),
                    totalAmount = c.optLong("totalAmount"),
                    paidAmount = c.optLong("paidAmount"),
                    dueDate = c.optLong("dueDate"),
                    status = c.optString("status", "BELUM_LUNAS"),
                    notes = c.optString("notes"),
                    timestamp = c.optLong("timestamp", System.currentTimeMillis())
                )
            }
            val storeSettings = readTable("store_settings") { c ->
                val defaults = StoreSettingsEntity()
                StoreSettingsEntity(
                    id = c.optInt("id", 1),
                    storeName = c.optString("storeName", defaults.storeName),
                    tagline = c.optString("tagline", defaults.tagline),
                    phone = c.optString("phone", defaults.phone),
                    email = c.optString("email", defaults.email),
                    address = c.optString("address", defaults.address),
                    city = c.optString("city", defaults.city),
                    postalCode = c.optString("postalCode", defaults.postalCode),
                    latitude = c.optString("latitude"),
                    longitude = c.optString("longitude"),
                    taxPercent = c.optDouble("taxPercent", defaults.taxPercent),
                    queuePrefix = c.optString("queuePrefix", defaults.queuePrefix),
                    lastQueueDate = c.optString("lastQueueDate"),
                    currentQueueNumber = c.optInt("currentQueueNumber"),
                    autoResetQueueDaily = c.optBool("autoResetQueueDaily", defaults.autoResetQueueDaily),
                    storeLogoPath = c.optString("storeLogoPath"),
                    receiptLogoPath = c.optString("receiptLogoPath"),
                    signaturePath = c.optString("signaturePath"),
                    printerName = c.optString("printerName"),
                    printerAddress = c.optString("printerAddress"),
                    paperWidthMm = c.optInt("paperWidthMm", defaults.paperWidthMm),
                    autoPrintReceipt = c.optBool("autoPrintReceipt", defaults.autoPrintReceipt),
                    receiptFooter = c.optString("receiptFooter", defaults.receiptFooter),
                    themeMode = c.optString("themeMode", defaults.themeMode),
                    posLayoutMode = c.optString("posLayoutMode", defaults.posLayoutMode),
                    compactMode = c.optBool("compactMode", defaults.compactMode),
                    visibleMenuKeys = c.optString("visibleMenuKeys", defaults.visibleMenuKeys),
                    ownerMenuKeys = c.optString("ownerMenuKeys", defaults.ownerMenuKeys),
                    adminMenuKeys = c.optString("adminMenuKeys", defaults.adminMenuKeys),
                    kasirMenuKeys = c.optString("kasirMenuKeys", defaults.kasirMenuKeys),
                    termsText = c.optString("termsText", defaults.termsText),
                    uploadEndpointUrl = c.optString("uploadEndpointUrl"),
                    currentOperatorId = c.optLong("currentOperatorId")
                )
            }.firstOrNull()

            LanFullStateSnapshot(
                categories = categories,
                priceLevels = priceLevels,
                productPrices = productPrices,
                products = products,
                discountPackages = discountPackages,
                stockMovements = stockMovements,
                customers = customers,
                suppliers = suppliers,
                operators = operators,
                cashboxes = cashboxes,
                cashFlows = cashFlows,
                sales = sales,
                saleItems = saleItems,
                purchases = purchases,
                purchaseItems = purchaseItems,
                returns = returns,
                debtsReceivables = debtsReceivables,
                storeSettings = storeSettings
            )
        }
    }

    private fun Cursor.optString(col: String, default: String = ""): String {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) default else getString(idx) ?: default
    }

    private fun Cursor.optLong(col: String, default: Long = 0L): Long {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) default else getLong(idx)
    }

    private fun Cursor.optLongOrNull(col: String): Long? {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) null else getLong(idx)
    }

    private fun Cursor.optInt(col: String, default: Int = 0): Int {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) default else getInt(idx)
    }

    private fun Cursor.optDouble(col: String, default: Double = 0.0): Double {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) default else getDouble(idx)
    }

    private fun Cursor.optBool(col: String, default: Boolean = false): Boolean {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) default else getInt(idx) != 0
    }

    suspend fun restorePreviewToLocalPosDatabase(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val preview = getPreviewFile(context)
            require(isValidSqliteFile(preview)) { "Belum ada file SQLite hasil unduhan yang valid" }

            val tables = inspectSqliteTables(preview).map { it.name.lowercase() }.toSet()
            val missing = REQUIRED_KASIRKU_TABLES.filterNot { it in tables }
            require(missing.isEmpty()) {
                "Database ini bukan database KasirKu POS (tabel tidak lengkap: ${missing.joinToString()})"
            }

            val targetDb = context.getDatabasePath("kasirku_pos.db")
            targetDb.parentFile?.mkdirs()

            AppDatabase.checkpoint()
            if (targetDb.exists()) {
                targetDb.copyTo(File(targetDb.parentFile, "kasirku_pos.db.bak"), overwrite = true)
            }

            AppDatabase.closeAndResetInstance()
            File(targetDb.parentFile, "kasirku_pos.db-wal").delete()
            File(targetDb.parentFile, "kasirku_pos.db-shm").delete()
            preview.copyTo(targetDb, overwrite = true)

            "Database lokal berhasil dipulihkan dari PythonAnywhere (${tables.size} tabel)."
        }
    }

    fun inspectLocalAppTables(context: Context): List<RemoteTableSummary> {
        AppDatabase.checkpoint()
        val dbFile = context.getDatabasePath("kasirku_pos.db")
        return if (isValidSqliteFile(dbFile)) inspectSqliteTables(dbFile) else emptyList()
    }

    private fun executeReadOnlyQueryInternal(
        context: Context,
        config: PythonAnywhereConfig,
        sql: String,
        sourceLabel: String
    ): SqliteQueryResult {
        return when (config.mode) {
            PythonAnywhereMode.WEB_APP -> {
                val token = config.apiToken.trim()
                require(token.isNotBlank()) { "API Token wajib diisi" }
                val baseUrl = validateHttpsUrl(config.webAppUrl).getOrThrow().toString().trimEnd('/')
                val payload = JSONObject().put("sql", sql).toString()
                val req = Request.Builder()
                    .url("$baseUrl/api/sqlite/query")
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Query gagal (HTTP ${resp.code}): ${raw.take(180)}")
                    }
                    val json = JSONObject(raw)
                    if (!json.optBoolean("ok", true)) {
                        throw IllegalStateException(json.optString("error", "Query gagal dijalankan di server"))
                    }
                    val colsJson = json.optJSONArray("columns") ?: JSONArray()
                    val cols = (0 until colsJson.length()).map { colsJson.getString(it) }
                    val rowsJson = json.optJSONArray("rows") ?: JSONArray()
                    val rows = (0 until rowsJson.length()).map { rIdx ->
                        val rowArr = rowsJson.optJSONArray(rIdx) ?: JSONArray()
                        (0 until rowArr.length()).map { cIdx ->
                            if (rowArr.isNull(cIdx)) "NULL" else rowArr.opt(cIdx)?.toString() ?: ""
                        }
                    }
                    SqliteQueryResult(columns = cols, rows = rows, sourceLabel = "$sourceLabel • Remote")
                }
            }

            PythonAnywhereMode.FILES_API -> {
                val preview = getPreviewFile(context)
                require(isValidSqliteFile(preview)) { "Unduh database dari PythonAnywhere terlebih dahulu" }
                queryLocalSqliteFile(preview, sql, sourceLabel = "$sourceLabel • Snapshot Unduhan")
            }
        }
    }

    private fun fetchRemoteTablesFromWebApp(baseUrl: String, token: String): List<RemoteTableSummary> {
        val req = Request.Builder()
            .url("$baseUrl/api/sqlite/tables")
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Gagal memuat tabel (HTTP ${resp.code}): ${raw.take(180)}")
            }
            val json = JSONObject(raw)
            val arr = json.optJSONArray("tables") ?: JSONArray()
            return (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val name = obj.optString("name")
                if (name.isBlank()) null else RemoteTableSummary(name = name, rowCount = obj.optLong("rows", 0L))
            }
        }
    }

    fun inspectSqliteTables(dbFile: File): List<RemoteTableSummary> {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return db.use { conn ->
            val names = mutableListOf<String>()
            conn.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_metadata' ORDER BY name ASC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)
                    if (isValidSqliteIdentifier(name)) names.add(name)
                }
            }
            names.map { tbl ->
                val count = conn.rawQuery("SELECT COUNT(*) FROM \"$tbl\"", null).use { c ->
                    if (c.moveToFirst()) c.getLong(0) else 0L
                }
                RemoteTableSummary(name = tbl, rowCount = count)
            }
        }
    }

    fun queryLocalSqliteFile(dbFile: File, sql: String, sourceLabel: String): SqliteQueryResult {
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return db.use { conn ->
            conn.rawQuery(sql, null).use { cursor ->
                val cols = cursor.columnNames.toList()
                val rows = mutableListOf<List<String>>()
                var rowCount = 0
                while (cursor.moveToNext() && rowCount < 200) {
                    val line = (0 until cols.size).map { idx ->
                        when (cursor.getType(idx)) {
                            android.database.Cursor.FIELD_TYPE_NULL -> "NULL"
                            android.database.Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(idx).toString()
                            android.database.Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(idx).toString()
                            android.database.Cursor.FIELD_TYPE_BLOB -> "<BLOB ${cursor.getBlob(idx)?.size ?: 0}B>"
                            else -> cursor.getString(idx) ?: ""
                        }
                    }
                    rows.add(line)
                    rowCount++
                }
                SqliteQueryResult(columns = cols, rows = rows, sourceLabel = sourceLabel)
            }
        }
    }

    private fun stripLeadingSqlComments(sql: String): String {
        var idx = 0
        while (idx < sql.length) {
            while (idx < sql.length && sql[idx].isWhitespace()) idx++
            if (idx + 1 < sql.length && sql[idx] == '-' && sql[idx + 1] == '-') {
                val nl = sql.indexOf('\n', idx + 2)
                idx = if (nl == -1) sql.length else nl + 1
            } else if (idx + 1 < sql.length && sql[idx] == '/' && sql[idx + 1] == '*') {
                val end = sql.indexOf("*/", idx + 2)
                idx = if (end == -1) sql.length else end + 2
            } else {
                break
            }
        }
        return sql.substring(idx)
    }

    private fun isDisallowedHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host == "169.254.169.254") return true
        if (host.matches(Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$"))) {
            return runCatching {
                val addr = InetAddress.getByName(host)
                addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress
            }.getOrDefault(true)
        }
        return false
    }

    fun buildFlaskServerTemplate(): String = """
        import hmac, os, re, sqlite3
        from flask import Flask, jsonify, request, send_file

        app = Flask(__name__)
        DB_PATH = os.environ.get("KASIRKU_DB_PATH", "/home/USER_ANDA/kasirku_pos.db")
        API_TOKEN = os.environ.get("KASIRKU_API_TOKEN", "")
        SQLITE_MAGIC = b"SQLite format 3\x00"

        def authorized():
            if not API_TOKEN:
                return False
            auth = request.headers.get("Authorization", "")
            expected = f"Bearer {API_TOKEN}"
            return hmac.compare_digest(auth.encode(), expected.encode())

        @app.before_request
        def check_auth():
            if request.path.startswith("/api/sqlite/") and not authorized():
                return jsonify({"ok": False, "error": "Unauthorized"}), 401

        @app.get("/api/sqlite/tables")
        def list_tables():
            if not os.path.exists(DB_PATH):
                return jsonify({"ok": True, "tables": []})
            conn = sqlite3.connect(f"file:{DB_PATH}?mode=ro", uri=True)
            try:
                cur = conn.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
                tables = []
                for (name,) in cur.fetchall():
                    if re.match(r"^[A-Za-z_][A-Za-z0-9_]*$", name):
                        cnt = conn.execute(f'SELECT COUNT(*) FROM "{name}"').fetchone()[0]
                        tables.append({"name": name, "rows": cnt})
                return jsonify({"ok": True, "tables": tables})
            finally:
                conn.close()

        @app.post("/api/sqlite/query")
        def run_query():
            data = request.get_json(silent=True) or {}
            sql = (data.get("sql") or "").strip().rstrip(";")
            if ";" in sql or not re.match(r"^(SELECT|WITH|PRAGMA|EXPLAIN)\b", sql, re.I):
                return jsonify({"ok": False, "error": "Hanya query baca SELECT/PRAGMA diizinkan"}), 400
            conn = sqlite3.connect(f"file:{DB_PATH}?mode=ro", uri=True)
            try:
                cur = conn.execute(sql)
                cols = [d[0] for d in (cur.description or [])]
                rows = [list(r) for r in cur.fetchmany(200)]
                return jsonify({"ok": True, "columns": cols, "rows": rows})
            finally:
                conn.close()

        @app.get("/api/sqlite/download")
        def download_db():
            return send_file(DB_PATH, as_attachment=True, download_name="kasirku_pos.db")

        @app.post("/api/sqlite/upload")
        def upload_db():
            f = request.files.get("file")
            if not f:
                return jsonify({"ok": False, "error": "File tidak ditemukan"}), 400
            tmp = DB_PATH + ".tmp"
            f.save(tmp)
            with open(tmp, "rb") as fp:
                if fp.read(16) != SQLITE_MAGIC:
                    os.remove(tmp)
                    return jsonify({"ok": False, "error": "Bukan file SQLite valid"}), 400
            os.replace(tmp, DB_PATH)
            return jsonify({"ok": True})
    """.trimIndent()
}
