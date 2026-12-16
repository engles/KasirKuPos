package com.kasirkupos.util

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.kasirkupos.data.local.AppDatabase
import com.kasirkupos.data.local.SaleEntity
import com.kasirkupos.data.local.SaleItemEntity
import com.kasirkupos.data.repository.LanSalesImportResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest

class LanHttpServer(
    private val context: Context,
    private val getStoreName: () -> String,
    private val onExportState: suspend () -> LanFullStateSnapshot,
    private val onApplyPartialSync: suspend (Set<String>, LanFullStateSnapshot) -> Unit,
    private val onAllocateQueueNumber: suspend () -> String,
    private val onImportSales: suspend (List<Pair<SaleEntity, List<SaleItemEntity>>>) -> LanSalesImportResult,
    private val onDatabaseReplacedByClient: () -> Unit,
    private val onActivityLog: (String) -> Unit
) {
    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var acceptJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var activeToken: String = ""
    private var activeServerName: String = "KasirKu-Server"
    private var activePort: Int = LanSyncManager.DEFAULT_PORT
    private val revisionFlow = MutableStateFlow(1L)

    private var nsdManager: NsdManager? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    val currentRevision: Long
        get() = revisionFlow.value

    fun notifyLocalDataChanged(): Long {
        return revisionFlow.updateAndGet { it + 1L }
    }

    fun start(port: Int, token: String, serverName: String): Result<Int> {
        stop()
        return runCatching {
            require(LanSyncManager.isValidPort(port)) { "Port Server harus di rentang 1024 - 65535" }
            require(token.isNotBlank()) { "Token Keamanan LAN tidak boleh kosong" }

            activePort = port
            activeToken = token.trim()
            activeServerName = serverName.trim().ifBlank { "KasirKu-Server" }

            val ss = ServerSocket(port).apply {
                reuseAddress = true
            }
            serverSocket = ss
            isRunning = true
            registerNsdService(activeServerName, port)

            acceptJob = serverScope.launch {
                while (isActive && !ss.isClosed) {
                    val clientSocket = runCatching { ss.accept() }.getOrNull() ?: break
                    launch {
                        handleClient(clientSocket)
                    }
                }
            }
            onActivityLog("Server LAN aktif di port $port (${activeServerName})")
            port
        }.onFailure {
            stop()
        }
    }

    fun stop() {
        isRunning = false
        unregisterNsdService()
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private suspend fun handleClient(socket: Socket) {
        val remoteIp = socket.inetAddress?.hostAddress ?: "Client"
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val headerBytes = readHttpHeaderBytes(input)
            if (headerBytes == null) {
                writeJsonResponse(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", "Request tidak valid"))
                return
            }

            val headerText = headerBytes.toString(Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            if (lines.isEmpty()) {
                writeJsonResponse(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", "Request kosong"))
                return
            }

            val requestParts = lines[0].split(' ')
            if (requestParts.size < 2) {
                writeJsonResponse(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", "Request line tidak valid"))
                return
            }
            val method = requestParts[0].uppercase()
            val fullTarget = requestParts[1]
            val path = fullTarget.substringBefore('?')
            val queryString = fullTarget.substringAfter('?', "")

            val headers = HashMap<String, String>()
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colonIdx = line.indexOf(':')
                if (colonIdx > 0) {
                    val key = line.substring(0, colonIdx).trim().lowercase()
                    val value = line.substring(colonIdx + 1).trim()
                    headers[key] = value
                }
            }

            if (!isAuthorized(headers["authorization"])) {
                onActivityLog("Akses ditolak dari $remoteIp (Token tidak cocok)")
                writeJsonResponse(output, 401, "Unauthorized", JSONObject().put("ok", false).put("error", "Token LAN tidak valid"))
                return
            }

            when {
                method == "GET" && path == "/api/lan/ping" -> handlePing(output, remoteIp)
                method == "GET" && path == "/api/lan/events" -> handleEvents(queryString, output)
                method == "GET" && path == "/api/lan/state" -> handleExportState(output)
                method == "POST" && path == "/api/lan/next-queue" -> handleAllocateQueueNumber(output, remoteIp)
                method == "POST" && path == "/api/lan/sync-tables" -> handleSyncTables(input, headers, output, remoteIp)
                method == "GET" && path == "/api/lan/db" -> handleDownloadDb(output, remoteIp)
                method == "POST" && path == "/api/lan/db" -> handleUploadDb(input, headers, output, remoteIp)
                method == "POST" && path == "/api/lan/sales" -> handleImportSales(input, headers, output, remoteIp)
                else -> writeJsonResponse(
                    output,
                    404,
                    "Not Found",
                    JSONObject().put("ok", false).put("error", "Endpoint tidak ditemukan")
                )
            }
        } catch (err: Exception) {
            onActivityLog("Gagal proses request dari $remoteIp: ${err.message ?: err.javaClass.simpleName}")
            runCatching {
                writeJsonResponse(
                    socket.getOutputStream(),
                    500,
                    "Internal Server Error",
                    JSONObject().put("ok", false).put("error", err.message ?: "Kesalahan server")
                )
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun isAuthorized(authHeader: String?): Boolean {
        val provided = authHeader?.trim().orEmpty()
        val expected = "Bearer $activeToken"
        return MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
    }

    private fun handlePing(output: OutputStream, remoteIp: String) {
        val tables = runCatching { PythonAnywhereSqliteManager.inspectLocalAppTables(context) }.getOrDefault(emptyList())
        val payload = JSONObject().apply {
            put("ok", true)
            put("storeName", getStoreName())
            put("serverName", activeServerName)
            put("tableCount", tables.size)
            put("totalRows", tables.sumOf { it.rowCount })
            put("revision", revisionFlow.value)
            put("timestamp", System.currentTimeMillis())
        }
        onActivityLog("Tes koneksi berhasil dari $remoteIp")
        writeJsonResponse(output, 200, "OK", payload)
    }

    private suspend fun handleEvents(queryString: String, output: OutputStream) {
        val params = parseQueryParams(queryString)
        val since = params["since"]?.toLongOrNull() ?: -1L
        val waitMs = (params["waitMs"]?.toLongOrNull() ?: 12_000L).coerceIn(0L, 15_000L)

        if (since >= 0L && revisionFlow.value == since && waitMs > 0L) {
            withTimeoutOrNull(waitMs) {
                revisionFlow.first { it != since }
            }
        }
        val latest = revisionFlow.value
        val changed = latest != since
        writeJsonResponse(
            output,
            200,
            "OK",
            JSONObject()
                .put("ok", true)
                .put("changed", changed)
                .put("revision", latest)
        )
    }

    private suspend fun handleExportState(output: OutputStream) {
        val rev = revisionFlow.value
        val snapshot = onExportState()
        val payload = JSONObject()
            .put("ok", true)
            .put("revision", rev)
            .put("state", LanSyncSnapshotCodec.encodeFullState(snapshot))
        writeJsonResponse(output, 200, "OK", payload)
    }

    private suspend fun handleAllocateQueueNumber(output: OutputStream, remoteIp: String) {
        val queueNumber = onAllocateQueueNumber()
        // Do NOT bump revisionFlow here: incrementing revision on queue allocation causes the
        // requesting client's realtime listener to pull full server state before checkoutSale
        // finishes saving & pushing the sale, wiping the local transaction. Revision is bumped
        // once the completed sale is imported via /api/lan/sales.
        val currentRev = revisionFlow.value
        onActivityLog("Antrian $queueNumber diberikan ke Client $remoteIp")
        writeJsonResponse(
            output,
            200,
            "OK",
            JSONObject()
                .put("ok", true)
                .put("queueNumber", queueNumber)
                .put("revision", currentRev)
        )
    }

    private suspend fun handleSyncTables(
        input: BufferedInputStream,
        headers: Map<String, String>,
        output: OutputStream,
        remoteIp: String
    ) {
        val bytes = readRequestBodyBytes(input, headers, maxBytes = 24 * 1024 * 1024)
        if (bytes == null) {
            writeJsonResponse(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", "Payload sinkronisasi tidak valid"))
            return
        }
        val root = runCatching { JSONObject(bytes.toString(Charsets.UTF_8)) }.getOrNull()
        val tablesArr = root?.optJSONArray("tables")
        val stateObj = root?.optJSONObject("state")
        if (root == null || tablesArr == null || stateObj == null) {
            writeJsonResponse(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", "Format JSON sinkronisasi tidak lengkap"))
            return
        }

        val tables = HashSet<String>()
        for (i in 0 until tablesArr.length()) {
            val t = tablesArr.optString(i).trim()
            if (t in VALID_TABLE_NAMES) tables.add(t)
        }
        if (tables.isEmpty()) {
            writeJsonResponse(output, 200, "OK", JSONObject().put("ok", true).put("revision", revisionFlow.value))
            return
        }

        val snapshot = LanSyncSnapshotCodec.decodeFullState(stateObj)
        onApplyPartialSync(tables, snapshot)
        val newRev = notifyLocalDataChanged()
        onActivityLog("Sync real-time $remoteIp: ${tables.joinToString(", ")}")
        writeJsonResponse(output, 200, "OK", JSONObject().put("ok", true).put("revision", newRev))
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null else pair.substring(0, idx) to pair.substring(idx + 1)
        }.toMap()
    }

    private fun handleDownloadDb(output: OutputStream, remoteIp: String) {
        AppDatabase.checkpoint()
        val dbFile = context.getDatabasePath("kasirku_pos.db")
        if (!PythonAnywhereSqliteManager.isValidSqliteFile(dbFile)) {
            writeJsonResponse(output, 404, "Not Found", JSONObject().put("ok", false).put("error", "Database belum tersedia"))
            return
        }
        val snapshot = File(context.cacheDir, "lan_server_send_${System.nanoTime()}.db")
        try {
            dbFile.copyTo(snapshot, overwrite = true)
            val length = snapshot.length()
            val header = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: application/octet-stream\r\n")
                append("Content-Length: $length\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(header.toByteArray(Charsets.ISO_8859_1))
            FileInputStream(snapshot).use { fis ->
                fis.copyTo(output, bufferSize = 16 * 1024)
            }
            output.flush()
            onActivityLog("Client $remoteIp mengunduh database (${length / 1024} KB)")
        } finally {
            snapshot.delete()
        }
    }

    private fun handleUploadDb(
        input: BufferedInputStream,
        headers: Map<String, String>,
        output: OutputStream,
        remoteIp: String
    ) {
        val tmpFile = File(context.cacheDir, "lan_server_recv_${System.nanoTime()}.db.tmp")
        try {
            val readOk = streamRequestBodyToFile(input, headers, tmpFile, maxBytes = 64L * 1024L * 1024L)
            if (!readOk || !PythonAnywhereSqliteManager.isValidSqliteFile(tmpFile)) {
                writeJsonResponse(
                    output,
                    400,
                    "Bad Request",
                    JSONObject().put("ok", false).put("error", "File database SQLite tidak valid")
                )
                return
            }

            val tables = PythonAnywhereSqliteManager.inspectSqliteTables(tmpFile).map { it.name.lowercase() }.toSet()
            val required = setOf("products", "sales", "cashboxes", "operators", "store_settings")
            val missing = required.filterNot { it in tables }
            if (missing.isNotEmpty()) {
                writeJsonResponse(
                    output,
                    400,
                    "Bad Request",
                    JSONObject().put("ok", false).put("error", "Struktur tabel POS tidak lengkap: ${missing.joinToString()}")
                )
                return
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

            writeJsonResponse(
                output,
                200,
                "OK",
                JSONObject().put("ok", true).put("message", "Database Server diperbarui (${tables.size} tabel)")
            )
            onActivityLog("Client $remoteIp mengganti database Server (${tmpFile.length() / 1024} KB)")
            onDatabaseReplacedByClient()
        } finally {
            tmpFile.delete()
        }
    }

    private suspend fun handleImportSales(
        input: BufferedInputStream,
        headers: Map<String, String>,
        output: OutputStream,
        remoteIp: String
    ) {
        val bytes = readRequestBodyBytes(input, headers, maxBytes = 16 * 1024 * 1024)
        if (bytes == null) {
            writeJsonResponse(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", "Body JSON penjualan tidak valid"))
            return
        }
        val parsed = runCatching {
            LanSyncManager.decodeSalesPayloadJson(bytes.toString(Charsets.UTF_8))
        }.getOrElse {
            writeJsonResponse(output, 400, "Bad Request", JSONObject().put("ok", false).put("error", "Format JSON penjualan tidak valid"))
            return
        }
        val res = onImportSales(parsed)
        val newRev = if (res.importedCount > 0) notifyLocalDataChanged() else revisionFlow.value
        onActivityLog("Client $remoteIp sync penjualan: +${res.importedCount} baru, ${res.alreadySyncedCount} sudah ada")
        writeJsonResponse(
            output,
            200,
            "OK",
            JSONObject()
                .put("ok", true)
                .put("importedCount", res.importedCount)
                .put("alreadySyncedCount", res.alreadySyncedCount)
                .put("revision", newRev)
        )
    }

    companion object {
        val VALID_TABLE_NAMES = setOf(
            "categories", "price_levels", "product_prices", "products",
            "discount_packages", "stock_movements", "customers", "suppliers",
            "operators", "cashboxes", "cash_flows", "sales", "sale_items",
            "purchases", "purchase_items", "returns", "debts_receivables", "store_settings"
        )
    }

    private fun readHttpHeaderBytes(input: BufferedInputStream): ByteArray? {
        val baos = ByteArrayOutputStream()
        var state = 0
        while (baos.size() < 16 * 1024) {
            val b = input.read()
            if (b == -1) return null
            baos.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return baos.toByteArray() else 0
                else -> 0
            }
        }
        return null
    }

    private fun readRequestBodyBytes(
        input: BufferedInputStream,
        headers: Map<String, String>,
        maxBytes: Int
    ): ByteArray? {
        val contentLength = headers["content-length"]?.toIntOrNull()
        val isChunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        return when {
            contentLength != null -> {
                if (contentLength < 0 || contentLength > maxBytes) return null
                val buf = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = input.read(buf, readTotal, contentLength - readTotal)
                    if (n <= 0) return null
                    readTotal += n
                }
                buf
            }
            isChunked -> {
                val out = ByteArrayOutputStream()
                if (!readChunkedBody(input, out, maxBytes.toLong())) return null
                out.toByteArray()
            }
            else -> null
        }
    }

    private fun streamRequestBodyToFile(
        input: BufferedInputStream,
        headers: Map<String, String>,
        destFile: File,
        maxBytes: Long
    ): Boolean {
        val contentLength = headers["content-length"]?.toLongOrNull()
        val isChunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        return FileOutputStream(destFile).use { fos ->
            when {
                contentLength != null -> {
                    if (contentLength <= 0L || contentLength > maxBytes) return false
                    val buffer = ByteArray(16 * 1024)
                    var remaining = contentLength
                    while (remaining > 0L) {
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val n = input.read(buffer, 0, toRead)
                        if (n <= 0) return false
                        fos.write(buffer, 0, n)
                        remaining -= n
                    }
                    true
                }
                isChunked -> readChunkedBody(input, fos, maxBytes)
                else -> false
            }
        }
    }

    private fun readChunkedBody(input: BufferedInputStream, out: OutputStream, maxBytes: Long): Boolean {
        var total = 0L
        while (true) {
            val sizeLine = readAsciiLine(input) ?: return false
            val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: return false
            if (chunkSize == 0) {
                readAsciiLine(input)
                return true
            }
            if (chunkSize < 0 || total + chunkSize > maxBytes) return false
            val buffer = ByteArray(minOf(chunkSize, 16 * 1024))
            var remaining = chunkSize
            while (remaining > 0) {
                val n = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (n <= 0) return false
                out.write(buffer, 0, n)
                remaining -= n
                total += n
            }
            readAsciiLine(input) ?: return false
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        while (baos.size() < 4096) {
            val b = input.read()
            if (b == -1) return null
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString(Charsets.ISO_8859_1)
    }

    private fun writeJsonResponse(output: OutputStream, statusCode: Int, statusText: String, json: JSONObject) {
        val bodyBytes = json.toString().toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.ISO_8859_1))
        output.write(bodyBytes)
        output.flush()
    }

    private fun registerNsdService(serviceName: String, port: Int) {
        runCatching {
            val mgr = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val info = NsdServiceInfo().apply {
                this.serviceName = serviceName
                this.serviceType = LanSyncManager.NSD_SERVICE_TYPE
                this.port = port
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo?) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
                override fun onServiceUnregistered(arg0: NsdServiceInfo?) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {}
            }
            nsdManager = mgr
            nsdRegistrationListener = listener
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun unregisterNsdService() {
        val mgr = nsdManager
        val listener = nsdRegistrationListener
        if (mgr != null && listener != null) {
            runCatching { mgr.unregisterService(listener) }
        }
        nsdRegistrationListener = null
    }
}
