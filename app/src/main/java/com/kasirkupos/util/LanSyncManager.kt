package com.kasirkupos.util

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.kasirkupos.data.local.AppDatabase
import com.kasirkupos.data.local.SaleEntity
import com.kasirkupos.data.local.SaleItemEntity
import com.kasirkupos.data.repository.LanSalesImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class LanDeviceRole(val title: String, val subtitle: String) {
    STANDALONE(
        title = "Mandiri",
        subtitle = "Perangkat bekerja sendiri tanpa koneksi server/client LAN"
    ),
    SERVER(
        title = "Server (Host)",
        subtitle = "Kasir utama / induk yang menerima sinkronisasi dari perangkat client"
    ),
    CLIENT(
        title = "Client (Kasir)",
        subtitle = "Perangkat kasir tambahan yang terhubung ke Server di jaringan lokal"
    )
}

data class LanSyncConfig(
    val role: LanDeviceRole = LanDeviceRole.STANDALONE,
    val serverPort: Int = 8765,
    val serverName: String = "KasirKu-Server",
    val lanToken: String = "",
    val autoStartServer: Boolean = false,
    val clientTargetUrl: String = "",
    val autoSyncAllMenusRealtime: Boolean = true,
    val autoSendSalesToServer: Boolean = false,
    val autoPullFromServerOnStart: Boolean = false,
    val lastSyncAt: Long = 0L,
    val lastSyncNote: String = ""
)

data class DiscoveredLanServer(
    val serviceName: String,
    val host: String,
    val port: Int
) {
    val baseUrl: String get() = "http://$host:$port"
}

data class LanServerPingSummary(
    val storeName: String,
    val serverName: String,
    val tableCount: Int,
    val totalRows: Long,
    val serverTimestamp: Long,
    val revision: Long = 0L
)

object LanSyncManager {

    const val NSD_SERVICE_TYPE = "_kasirkupos._tcp."
    const val DEFAULT_PORT = 8765

    private const val PREFS_NAME = "kasirku_lan_sync_prefs"
    private const val KEY_ROLE = "lan_role"
    private const val KEY_PORT = "server_port"
    private const val KEY_SERVER_NAME = "server_name"
    private const val KEY_TOKEN = "lan_token"
    private const val KEY_AUTO_START_SERVER = "auto_start_server"
    private const val KEY_CLIENT_URL = "client_target_url"
    private const val KEY_AUTO_SYNC_REALTIME = "auto_sync_all_menus_realtime"
    private const val KEY_AUTO_SEND_SALES = "auto_send_sales"
    private const val KEY_AUTO_PULL_START = "auto_pull_start"
    private const val KEY_LAST_SYNC_AT = "last_sync_at"
    private const val KEY_LAST_SYNC_NOTE = "last_sync_note"
    private const val KEY_SKIP_NEXT_AUTO_PULL = "skip_next_lan_auto_pull"
    private const val KEY_PENDING_SALE_INVOICES = "pending_lan_sale_invoices"
    private const val KEY_SERVER_KEEP_ALIVE = "server_keep_alive"

    private const val TOKEN_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val REQUIRED_TABLES = setOf("products", "sales", "cashboxes", "operators", "store_settings")

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    private val fastQueueClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(1500, TimeUnit.MILLISECONDS)
            .readTimeout(2000, TimeUnit.MILLISECONDS)
            .writeTimeout(1500, TimeUnit.MILLISECONDS)
            .build()
    }

    private val eventClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(22, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun generateSecureToken(length: Int = 8): String {
        val rng = SecureRandom()
        return buildString(length) {
            repeat(length) {
                append(TOKEN_ALPHABET[rng.nextInt(TOKEN_ALPHABET.length)])
            }
        }
    }

    fun loadConfig(context: Context): LanSyncConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val roleName = prefs.getString(KEY_ROLE, LanDeviceRole.STANDALONE.name) ?: LanDeviceRole.STANDALONE.name
        val role = LanDeviceRole.entries.firstOrNull { it.name == roleName } ?: LanDeviceRole.STANDALONE
        var token = prefs.getString(KEY_TOKEN, "")?.trim().orEmpty()
        if (token.isBlank()) {
            token = generateSecureToken()
            prefs.edit().putString(KEY_TOKEN, token).apply()
        }
        val port = prefs.getInt(KEY_PORT, DEFAULT_PORT).let { if (it in 1024..65535) it else DEFAULT_PORT }
        return LanSyncConfig(
            role = role,
            serverPort = port,
            serverName = prefs.getString(KEY_SERVER_NAME, "KasirKu-Server")?.ifBlank { "KasirKu-Server" } ?: "KasirKu-Server",
            lanToken = token,
            autoStartServer = prefs.getBoolean(KEY_AUTO_START_SERVER, false),
            clientTargetUrl = prefs.getString(KEY_CLIENT_URL, "") ?: "",
            autoSyncAllMenusRealtime = prefs.getBoolean(KEY_AUTO_SYNC_REALTIME, true),
            autoSendSalesToServer = prefs.getBoolean(KEY_AUTO_SEND_SALES, false),
            autoPullFromServerOnStart = prefs.getBoolean(KEY_AUTO_PULL_START, false),
            lastSyncAt = prefs.getLong(KEY_LAST_SYNC_AT, 0L),
            lastSyncNote = prefs.getString(KEY_LAST_SYNC_NOTE, "") ?: ""
        )
    }

    fun saveConfig(context: Context, config: LanSyncConfig): LanSyncConfig {
        val cleanPort = if (config.serverPort in 1024..65535) config.serverPort else DEFAULT_PORT
        val cleanName = config.serverName.trim().ifBlank { "KasirKu-Server" }.take(40)
        val cleanToken = config.lanToken.trim().ifBlank { generateSecureToken() }
        val cleanClientUrl = config.clientTargetUrl.trim().trimEnd('/')

        val saved = config.copy(
            serverPort = cleanPort,
            serverName = cleanName,
            lanToken = cleanToken,
            clientTargetUrl = cleanClientUrl
        )

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_ROLE, saved.role.name)
            .putInt(KEY_PORT, saved.serverPort)
            .putString(KEY_SERVER_NAME, saved.serverName)
            .putString(KEY_TOKEN, saved.lanToken)
            .putBoolean(KEY_AUTO_START_SERVER, saved.autoStartServer)
            .putString(KEY_CLIENT_URL, saved.clientTargetUrl)
            .putBoolean(KEY_AUTO_SYNC_REALTIME, saved.autoSyncAllMenusRealtime)
            .putBoolean(KEY_AUTO_SEND_SALES, saved.autoSendSalesToServer)
            .putBoolean(KEY_AUTO_PULL_START, saved.autoPullFromServerOnStart)
            .putLong(KEY_LAST_SYNC_AT, saved.lastSyncAt)
            .putString(KEY_LAST_SYNC_NOTE, saved.lastSyncNote)
            .apply()

        return saved
    }

    fun setSkipNextAutoPull(context: Context, skip: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SKIP_NEXT_AUTO_PULL, skip)
            .apply()
    }

    fun consumeSkipNextAutoPull(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val shouldSkip = prefs.getBoolean(KEY_SKIP_NEXT_AUTO_PULL, false)
        if (shouldSkip) {
            prefs.edit().putBoolean(KEY_SKIP_NEXT_AUTO_PULL, false).apply()
        }
        return shouldSkip
    }

    fun enqueuePendingSaleInvoice(context: Context, invoiceNo: String) {
        val clean = invoiceNo.trim()
        if (clean.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = getPendingSaleInvoices(context).toMutableList()
        if (clean !in existing) {
            existing.add(clean)
            prefs.edit().putString(KEY_PENDING_SALE_INVOICES, JSONArray(existing).toString()).apply()
        }
    }

    fun getPendingSaleInvoices(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PENDING_SALE_INVOICES, "")?.trim().orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun removePendingSaleInvoices(context: Context, invoiceNos: Collection<String>) {
        if (invoiceNos.isEmpty()) return
        val toRemove = invoiceNos.map { it.trim() }.toSet()
        val remaining = getPendingSaleInvoices(context).filterNot { it in toRemove }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PENDING_SALE_INVOICES, JSONArray(remaining).toString())
            .apply()
    }

    fun setServerKeepAliveEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SERVER_KEEP_ALIVE, enabled)
            .apply()
    }

    fun isServerKeepAliveEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SERVER_KEEP_ALIVE, false)
    }

    fun isValidPort(port: Int): Boolean = port in 1024..65535

    fun normalizeAndValidateLanUrl(rawInput: String): Result<HttpUrl> {
        val trimmed = rawInput.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Alamat IP Server LAN belum diisi"))
        }
        val withScheme = when {
            trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "http://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull()
            ?: return Result.failure(IllegalArgumentException("Format alamat Server LAN tidak valid (contoh: 192.168.1.15:8765)"))

        val withPort = if (!hasExplicitPort(withScheme)) {
            parsed.newBuilder().port(DEFAULT_PORT).build()
        } else {
            parsed
        }

        val host = withPort.host.lowercase()
        if (!isPrivateOrLocalLanHost(host)) {
            return Result.failure(
                IllegalArgumentException("Hanya alamat jaringan lokal (192.168.x.x, 10.x.x.x, 172.16-31.x.x, .local) yang diizinkan")
            )
        }
        if (withPort.port !in 1024..65535) {
            return Result.failure(IllegalArgumentException("Port Server harus antara 1024 sampai 65535"))
        }
        return Result.success(withPort)
    }

    private fun hasExplicitPort(urlWithScheme: String): Boolean {
        val afterScheme = urlWithScheme.substringAfter("://").substringBefore('/')
        return afterScheme.contains(':')
    }

    fun isPrivateOrLocalLanHost(host: String): Boolean {
        val clean = host.trim().lowercase()
        if (clean.isBlank() || clean == "169.254.169.254") return false
        if (clean == "localhost" || clean.endsWith(".local")) return true
        if (!clean.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))) return false

        val parts = clean.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        val a = parts[0]
        val b = parts[1]
        return when {
            a == 10 -> true
            a == 127 -> true
            a == 192 && b == 168 -> true
            a == 172 && b in 16..31 -> true
            a == 169 && b == 254 -> true
            else -> false
        }
    }

    fun hasValidClientCredentials(config: LanSyncConfig): Boolean {
        return config.lanToken.isNotBlank() && normalizeAndValidateLanUrl(config.clientTargetUrl).isSuccess
    }

    fun getLocalIpv4Addresses(): List<String> {
        val results = mutableListOf<Pair<Int, String>>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val ifaceName = iface.name.lowercase()
                val priority = when {
                    ifaceName.startsWith("wlan") || ifaceName.startsWith("ap") || ifaceName.startsWith("swlan") -> 0
                    ifaceName.startsWith("eth") -> 1
                    else -> 2
                }
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr: InetAddress = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (isPrivateOrLocalLanHost(ip)) {
                            results.add(priority to ip)
                        }
                    }
                }
            }
        }
        return results
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
    }

    suspend fun pingServer(config: LanSyncConfig): Result<LanServerPingSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.lanToken.trim()
            require(token.isNotBlank()) { "Token Keamanan LAN wajib diisi" }
            val baseUrl = normalizeAndValidateLanUrl(config.clientTargetUrl).getOrThrow().toString().trimEnd('/')

            val req = Request.Builder()
                .url("$baseUrl/api/lan/ping")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.ifBlank { null } ?: "HTTP ${resp.code}: ${resp.message}"
                    throw IllegalStateException("Gagal terhubung ke Server LAN ($errMsg)")
                }
                val json = JSONObject(raw)
                LanServerPingSummary(
                    storeName = json.optString("storeName", "KasirKu POS"),
                    serverName = json.optString("serverName", "Server LAN"),
                    tableCount = json.optInt("tableCount", 0),
                    totalRows = json.optLong("totalRows", 0L),
                    serverTimestamp = json.optLong("timestamp", System.currentTimeMillis()),
                    revision = json.optLong("revision", 0L)
                )
            }
        }
    }

    suspend fun waitForServerEvents(
        config: LanSyncConfig,
        sinceRevision: Long,
        waitMs: Long = 12_000L
    ): Result<Pair<Boolean, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.lanToken.trim()
            require(token.isNotBlank()) { "Token Keamanan LAN wajib diisi" }
            val baseUrl = normalizeAndValidateLanUrl(config.clientTargetUrl).getOrThrow().toString().trimEnd('/')

            val req = Request.Builder()
                .url("$baseUrl/api/lan/events?since=$sinceRevision&waitMs=$waitMs")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            eventClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.ifBlank { null } ?: "HTTP ${resp.code}"
                    throw IllegalStateException(errMsg)
                }
                val json = JSONObject(raw)
                json.optBoolean("changed", false) to json.optLong("revision", sinceRevision)
            }
        }
    }

    suspend fun fetchFullLanState(
        config: LanSyncConfig
    ): Result<Pair<Long, LanFullStateSnapshot>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.lanToken.trim()
            require(token.isNotBlank()) { "Token Keamanan LAN wajib diisi" }
            val baseUrl = normalizeAndValidateLanUrl(config.clientTargetUrl).getOrThrow().toString().trimEnd('/')

            val req = Request.Builder()
                .url("$baseUrl/api/lan/state")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.ifBlank { null } ?: "HTTP ${resp.code}"
                    throw IllegalStateException("Gagal memuat data dari Server ($errMsg)")
                }
                val json = JSONObject(raw)
                val rev = json.optLong("revision", 1L)
                val stateObj = json.getJSONObject("state")
                rev to LanSyncSnapshotCodec.decodeFullState(stateObj)
            }
        }
    }

    suspend fun pushTablesSyncToServer(
        config: LanSyncConfig,
        changedTables: Set<String>,
        snapshot: LanFullStateSnapshot
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.lanToken.trim()
            require(token.isNotBlank()) { "Token Keamanan LAN wajib diisi" }
            val baseUrl = normalizeAndValidateLanUrl(config.clientTargetUrl).getOrThrow().toString().trimEnd('/')

            val tablesArr = JSONArray().apply {
                changedTables.forEach { put(it) }
            }
            val payload = JSONObject()
                .put("tables", tablesArr)
                .put("state", LanSyncSnapshotCodec.encodeFullState(snapshot, changedTables))
                .toString()

            val req = Request.Builder()
                .url("$baseUrl/api/lan/sync-tables")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.ifBlank { null } ?: "HTTP ${resp.code}"
                    throw IllegalStateException("Gagal sync ke Server ($errMsg)")
                }
                JSONObject(raw).optLong("revision", 0L)
            }
        }
    }

    suspend fun requestNextQueueNumber(config: LanSyncConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.lanToken.trim()
            require(token.isNotBlank()) { "Token Keamanan LAN wajib diisi" }
            val baseUrl = normalizeAndValidateLanUrl(config.clientTargetUrl).getOrThrow().toString().trimEnd('/')

            val req = Request.Builder()
                .url("$baseUrl/api/lan/next-queue")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            fastQueueClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.ifBlank { null } ?: "HTTP ${resp.code}"
                    throw IllegalStateException("Gagal mengambil antrian dari Server ($errMsg)")
                }
                val q = JSONObject(raw).optString("queueNumber", "").trim()
                require(q.isNotBlank()) { "Nomor antrian dari Server kosong" }
                q
            }
        }
    }

    suspend fun pullAndRestoreDatabaseFromServer(
        context: Context,
        config: LanSyncConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.lanToken.trim()
            require(token.isNotBlank()) { "Token Keamanan LAN wajib diisi" }
            val baseUrl = normalizeAndValidateLanUrl(config.clientTargetUrl).getOrThrow().toString().trimEnd('/')

            val req = Request.Builder()
                .url("$baseUrl/api/lan/db")
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            val tmpFile = File(context.cacheDir, "lan_pull_restore.db.tmp")
            try {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string().orEmpty().take(160)
                        throw IllegalStateException("Gagal mengambil DB Server (HTTP ${resp.code}): $err")
                    }
                    val body = resp.body ?: throw IllegalStateException("Respon Server LAN kosong")
                    FileOutputStream(tmpFile).use { out ->
                        body.byteStream().copyTo(out)
                    }
                }

                require(PythonAnywhereSqliteManager.isValidSqliteFile(tmpFile)) {
                    "File yang diterima dari Server bukan SQLite yang valid"
                }

                val tableSummaries = PythonAnywhereSqliteManager.inspectSqliteTables(tmpFile)
                val tableNames = tableSummaries.map { it.name.lowercase() }.toSet()
                val missing = REQUIRED_TABLES.filterNot { it in tableNames }
                require(missing.isEmpty()) {
                    "Database Server tidak lengkap (kurang tabel: ${missing.joinToString()})"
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
                tmpFile.copyTo(targetDb, overwrite = true)

                "Database lokal (${tmpFile.length() / 1024} KB, ${tableSummaries.size} tabel) berhasil disinkronkan dari Server LAN."
            } finally {
                tmpFile.delete()
            }
        }
    }

    suspend fun pushFullDatabaseToServer(
        context: Context,
        config: LanSyncConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.lanToken.trim()
            require(token.isNotBlank()) { "Token Keamanan LAN wajib diisi" }
            val baseUrl = normalizeAndValidateLanUrl(config.clientTargetUrl).getOrThrow().toString().trimEnd('/')

            AppDatabase.checkpoint()
            val dbFile = context.getDatabasePath("kasirku_pos.db")
            require(PythonAnywhereSqliteManager.isValidSqliteFile(dbFile)) {
                "Database lokal belum siap untuk dikirim"
            }

            val snapshot = File(context.cacheDir, "lan_push_snapshot.db")
            dbFile.copyTo(snapshot, overwrite = true)
            try {
                val req = Request.Builder()
                    .url("$baseUrl/api/lan/db")
                    .header("Authorization", "Bearer $token")
                    .post(snapshot.asRequestBody("application/octet-stream".toMediaType()))
                    .build()

                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val err = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                            ?.ifBlank { null } ?: "HTTP ${resp.code}"
                        throw IllegalStateException("Gagal mengirim database ke Server: $err")
                    }
                }
                "Database (${snapshot.length() / 1024} KB) berhasil dikirim ke Server LAN"
            } finally {
                snapshot.delete()
            }
        }
    }

    suspend fun pushSalesToServer(
        config: LanSyncConfig,
        salesWithItems: List<Pair<SaleEntity, List<SaleItemEntity>>>
    ): Result<LanSalesImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val token = config.lanToken.trim()
            require(token.isNotBlank()) { "Token Keamanan LAN wajib diisi" }
            val baseUrl = normalizeAndValidateLanUrl(config.clientTargetUrl).getOrThrow().toString().trimEnd('/')

            if (salesWithItems.isEmpty()) {
                return@runCatching LanSalesImportResult(importedCount = 0, alreadySyncedCount = 0)
            }

            val payload = encodeSalesPayloadJson(salesWithItems)
            val req = Request.Builder()
                .url("$baseUrl/api/lan/sales")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = runCatching { JSONObject(raw).optString("error") }.getOrNull()
                        ?.ifBlank { null } ?: "HTTP ${resp.code}"
                    throw IllegalStateException("Gagal sinkron penjualan ke Server: $err")
                }
                val json = JSONObject(raw)
                LanSalesImportResult(
                    importedCount = json.optInt("importedCount", 0),
                    alreadySyncedCount = json.optInt("alreadySyncedCount", 0),
                    revision = json.optLong("revision", 0L)
                )
            }
        }
    }

    fun encodeSalesPayloadJson(salesWithItems: List<Pair<SaleEntity, List<SaleItemEntity>>>): String {
        val salesArr = JSONArray()
        for ((sale, items) in salesWithItems) {
            val itemsArr = JSONArray()
            for (item in items) {
                itemsArr.put(
                    JSONObject().apply {
                        put("productId", item.productId)
                        put("productName", item.productName)
                        put("barcode", item.barcode)
                        put("qty", item.qty)
                        put("returnedQty", item.returnedQty)
                        put("unitPrice", item.unitPrice)
                        put("costPrice", item.costPrice)
                        put("subtotal", item.subtotal)
                    }
                )
            }
            salesArr.put(
                JSONObject().apply {
                    put("invoiceNo", sale.invoiceNo)
                    put("queueNumber", sale.queueNumber)
                    if (sale.customerId != null) put("customerId", sale.customerId) else put("customerId", JSONObject.NULL)
                    put("customerName", sale.customerName)
                    put("customerPhone", sale.customerPhone)
                    put("priceLevelName", sale.priceLevelName)
                    put("discountPackageName", sale.discountPackageName)
                    put("subtotal", sale.subtotal)
                    put("discountAmount", sale.discountAmount)
                    put("taxAmount", sale.taxAmount)
                    put("total", sale.total)
                    put("paidAmount", sale.paidAmount)
                    put("changeAmount", sale.changeAmount)
                    put("paymentMethod", sale.paymentMethod)
                    put("cashboxId", sale.cashboxId)
                    put("operatorName", sale.operatorName)
                    put("status", sale.status)
                    put("notes", sale.notes)
                    put("timestamp", sale.timestamp)
                    put("items", itemsArr)
                }
            )
        }
        return JSONObject().put("sales", salesArr).toString()
    }

    fun decodeSalesPayloadJson(rawJson: String): List<Pair<SaleEntity, List<SaleItemEntity>>> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("sales") ?: return emptyList()
        val result = mutableListOf<Pair<SaleEntity, List<SaleItemEntity>>>()
        for (i in 0 until arr.length()) {
            val sObj = arr.optJSONObject(i) ?: continue
            val invoiceNo = sObj.optString("invoiceNo").trim()
            if (invoiceNo.isBlank()) continue
            val sale = SaleEntity(
                invoiceNo = invoiceNo,
                queueNumber = sObj.optString("queueNumber", "A-001"),
                customerId = if (sObj.isNull("customerId")) null else sObj.optLong("customerId"),
                customerName = sObj.optString("customerName", "Pelanggan Umum"),
                customerPhone = sObj.optString("customerPhone", ""),
                priceLevelName = sObj.optString("priceLevelName", "Umum"),
                discountPackageName = sObj.optString("discountPackageName", ""),
                subtotal = sObj.optLong("subtotal", 0L),
                discountAmount = sObj.optLong("discountAmount", 0L),
                taxAmount = sObj.optLong("taxAmount", 0L),
                total = sObj.optLong("total", 0L),
                paidAmount = sObj.optLong("paidAmount", 0L),
                changeAmount = sObj.optLong("changeAmount", 0L),
                paymentMethod = sObj.optString("paymentMethod", "TUNAI"),
                cashboxId = sObj.optLong("cashboxId", 1L),
                operatorName = sObj.optString("operatorName", "Client"),
                status = sObj.optString("status", "SELESAI"),
                notes = sObj.optString("notes", ""),
                timestamp = sObj.optLong("timestamp", System.currentTimeMillis())
            )
            val itemsArr = sObj.optJSONArray("items") ?: JSONArray()
            val items = mutableListOf<SaleItemEntity>()
            for (j in 0 until itemsArr.length()) {
                val itObj = itemsArr.optJSONObject(j) ?: continue
                items.add(
                    SaleItemEntity(
                        saleId = 0L,
                        productId = itObj.optLong("productId", 0L),
                        productName = itObj.optString("productName", "Produk"),
                        barcode = itObj.optString("barcode", ""),
                        qty = itObj.optInt("qty", 1),
                        returnedQty = itObj.optInt("returnedQty", 0),
                        unitPrice = itObj.optLong("unitPrice", 0L),
                        costPrice = itObj.optLong("costPrice", 0L),
                        subtotal = itObj.optLong("subtotal", 0L)
                    )
                )
            }
            result.add(sale to items)
        }
        return result
    }

    @Suppress("DEPRECATION")
    suspend fun discoverLanServers(
        context: Context,
        scanDurationMs: Long = 3500L
    ): List<DiscoveredLanServer> = withContext(Dispatchers.IO) {
        val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            ?: return@withContext emptyList()
        val foundMap = LinkedHashMap<String, DiscoveredLanServer>()
        val resolveMutex = Mutex()
        val lock = Any()

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String?) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                val info = serviceInfo ?: return
                if (info.serviceType?.contains("_kasirkupos") != true) return
                // Resolve asynchronously via Thread to avoid blocking NsdManager callback thread
                Thread {
                    val hostResolved = runCatching {
                        kotlinx.coroutines.runBlocking {
                            resolveMutex.withLock {
                                suspendCancellableCoroutine<DiscoveredLanServer?> { cont ->
                                    nsdManager.resolveService(info, object : NsdManager.ResolveListener {
                                        override fun onResolveFailed(si: NsdServiceInfo?, errorCode: Int) {
                                            if (cont.isActive) cont.resume(null)
                                        }

                                        override fun onServiceResolved(resolved: NsdServiceInfo?) {
                                            val hostAddr = resolved?.host?.hostAddress
                                            val port = resolved?.port ?: 0
                                            if (!hostAddr.isNullOrBlank() && port in 1024..65535 && isPrivateOrLocalLanHost(hostAddr)) {
                                                val item = DiscoveredLanServer(
                                                    serviceName = resolved.serviceName ?: "KasirKu Server",
                                                    host = hostAddr,
                                                    port = port
                                                )
                                                if (cont.isActive) cont.resume(item)
                                            } else {
                                                if (cont.isActive) cont.resume(null)
                                            }
                                        }
                                    })
                                }
                            }
                        }
                    }.getOrNull()
                    if (hostResolved != null) {
                        synchronized(lock) {
                            foundMap["${hostResolved.host}:${hostResolved.port}"] = hostResolved
                        }
                    }
                }.start()
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
            override fun onDiscoveryStopped(serviceType: String?) {}
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
        }

        val started = runCatching {
            nsdManager.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
            true
        }.getOrDefault(false)

        if (started) {
            withTimeoutOrNull(scanDurationMs) {
                delay(scanDurationMs)
            }
            runCatching { nsdManager.stopServiceDiscovery(discoveryListener) }
        }

        synchronized(lock) {
            foundMap.values.toList()
        }
    }
}
