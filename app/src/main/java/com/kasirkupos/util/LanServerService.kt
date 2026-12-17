package com.kasirkupos.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kasirkupos.MainActivity
import com.kasirkupos.R
import com.kasirkupos.data.local.AppDatabase
import com.kasirkupos.data.repository.PosRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

object LanServerRuntime {
    private val lock = Any()
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lanServer: LanHttpServer? = null

    @Volatile
    private var activePortValue: Int = LanSyncManager.DEFAULT_PORT

    @Volatile
    private var activeTokenValue: String = ""

    @Volatile
    private var activeServerNameValue: String = ""

    @Volatile
    private var cachedStoreName: String = "KasirKu POS"

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val serverSyncSuppressionCount = AtomicInteger(0)

    @Volatile
    private var suppressObserverUntilMs: Long = 0L

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    private val _serverRevision = MutableStateFlow(0L)
    val serverRevision: StateFlow<Long> = _serverRevision.asStateFlow()

    private val _activePort = MutableStateFlow(LanSyncManager.DEFAULT_PORT)
    val activePort: StateFlow<Int> = _activePort.asStateFlow()

    private val _serverLogs = MutableStateFlow<List<String>>(emptyList())
    val serverLogs: StateFlow<List<String>> = _serverLogs.asStateFlow()

    private val _databaseReplacedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val databaseReplacedEvents: SharedFlow<Unit> = _databaseReplacedEvents.asSharedFlow()

    fun isRunning(): Boolean = synchronized(lock) { lanServer?.isRunning == true }

    fun isSuppressionActive(): Boolean =
        serverSyncSuppressionCount.get() > 0 || System.currentTimeMillis() < suppressObserverUntilMs

    fun updateCachedStoreName(name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            cachedStoreName = clean
        }
    }

    fun appendLog(entry: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        _serverLogs.update { cur -> (listOf("[$stamp] $entry") + cur).take(30) }
    }

    fun notifyLocalDataChanged(): Long {
        val server = synchronized(lock) { lanServer }
        if (server == null || !server.isRunning) return _serverRevision.value
        val newRev = server.notifyLocalDataChanged()
        _serverRevision.value = newRev
        return newRev
    }

    fun startServer(context: Context, config: LanSyncConfig): Result<Int> {
        val appCtx = context.applicationContext
        val cleanPort = config.serverPort
        val cleanToken = config.lanToken.trim()
        val cleanName = config.serverName.trim().ifBlank { "KasirKu-Server" }

        synchronized(lock) {
            val existing = lanServer
            if (existing != null &&
                existing.isRunning &&
                activePortValue == cleanPort &&
                activeTokenValue == cleanToken &&
                activeServerNameValue == cleanName
            ) {
                _isServerRunning.value = true
                _activePort.value = cleanPort
                _serverRevision.value = existing.currentRevision
                return Result.success(cleanPort)
            }

            existing?.stop()
            lanServer = null

            runtimeScope.launch {
                runCatching {
                    AppDatabase.getInstance(appCtx).posDao().getStoreSettings()?.storeName
                }.getOrNull()?.let { updateCachedStoreName(it) }
            }

            fun currentRepo(): PosRepository = PosRepository(AppDatabase.getInstance(appCtx))

            val server = LanHttpServer(
                context = appCtx,
                getStoreName = { cachedStoreName },
                onExportState = { currentRepo().exportFullLanState() },
                onApplyPartialSync = { changedTables, snapshot ->
                    serverSyncSuppressionCount.incrementAndGet()
                    try {
                        currentRepo().applyPartialLanSyncFromClient(changedTables, snapshot)
                        if ("store_settings" in changedTables) {
                            snapshot.storeSettings?.storeName?.let { updateCachedStoreName(it) }
                        }
                    } finally {
                        suppressObserverUntilMs = System.currentTimeMillis() + 300L
                        serverSyncSuppressionCount.decrementAndGet()
                    }
                },
                onAllocateQueueNumber = { currentRepo().reserveNextQueueNumber() },
                onImportSales = { incoming ->
                    serverSyncSuppressionCount.incrementAndGet()
                    try {
                        currentRepo().importSyncedSalesFromLan(incoming)
                    } finally {
                        suppressObserverUntilMs = System.currentTimeMillis() + 300L
                        serverSyncSuppressionCount.decrementAndGet()
                    }
                },
                onDatabaseReplacedByClient = {
                    suppressObserverUntilMs = System.currentTimeMillis() + 1000L
                    val pyCfg = PythonAnywhereSqliteManager.loadConfig(appCtx)
                    if (pyCfg.autoRestoreOnStart) {
                        PythonAnywhereSqliteManager.setSkipNextAutoRestore(appCtx, true)
                    }
                    _databaseReplacedEvents.tryEmit(Unit)
                },
                onActivityLog = { logMsg -> appendLog(logMsg) }
            )

            val res = server.start(cleanPort, cleanToken, cleanName)
            return res.onSuccess { port ->
                lanServer = server
                activePortValue = port
                activeTokenValue = cleanToken
                activeServerNameValue = cleanName
                _isServerRunning.value = true
                _activePort.value = port
                _serverRevision.value = server.currentRevision
                acquireLocksLocked(appCtx)
            }.onFailure {
                server.stop()
                lanServer = null
                _isServerRunning.value = false
                releaseLocksLocked()
            }
        }
    }

    fun stopServer() {
        synchronized(lock) {
            runCatching { lanServer?.stop() }
            lanServer = null
            _isServerRunning.value = false
            releaseLocksLocked()
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireLocksLocked(appCtx: Context) {
        runCatching {
            if (wakeLock == null) {
                val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KasirKuPOS::LanServerWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(12L * 60L * 60L * 1000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "KasirKuPOS::LanServerWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocksLocked() {
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
    }
}

class LanServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            LanSyncManager.setServerKeepAliveEnabled(applicationContext, false)
            LanServerRuntime.appendLog("Server LAN dihentikan")
            LanServerRuntime.stopServer()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val cfg = LanSyncManager.loadConfig(applicationContext)
        ensureNotificationChannel()
        startForegroundCompat(buildNotification(cfg, LanServerRuntime.isRunning()))

        val keepAlive = LanSyncManager.isServerKeepAliveEnabled(applicationContext)
        if (cfg.role != LanDeviceRole.SERVER || (!keepAlive && action == null)) {
            LanServerRuntime.stopServer()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        if (!LanServerRuntime.isRunning()) {
            serviceScope.launch {
                val result = LanServerRuntime.startServer(applicationContext, cfg)
                if (result.isSuccess) {
                    LanSyncManager.setServerKeepAliveEnabled(applicationContext, true)
                    updateNotification(cfg, true)
                } else {
                    LanSyncManager.setServerKeepAliveEnabled(applicationContext, false)
                    stopForegroundCompat()
                    stopSelf()
                }
            }
        } else {
            updateNotification(cfg, true)
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep the LAN HTTP server running even when the app task is swiped away from recents
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        if (!LanSyncManager.isServerKeepAliveEnabled(applicationContext)) {
            LanServerRuntime.stopServer()
        }
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Server LAN KasirKu",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Menjaga Server LAN KasirKu tetap aktif di latar belakang agar perangkat Client tetap terhubung."
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(config: LanSyncConfig, isLive: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            101,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, LanServerService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ips = LanSyncManager.getLocalIpv4Addresses()
        val endpointText = if (ips.isNotEmpty()) {
            "${ips.first()}:${config.serverPort}"
        } else {
            "Port ${config.serverPort}"
        }
        val bodyText = if (isLive) {
            "Aktif di $endpointText • Token ${config.lanToken} (tetap berjalan saat aplikasi ditutup)"
        } else {
            "Menyiapkan Server LAN di port ${config.serverPort}..."
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lan_server_notif)
            .setContentTitle("${config.serverName} — Server LAN Aktif")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentPendingIntent)
            .addAction(0, "Hentikan Server", stopPendingIntent)
            .build()
    }

    private fun updateNotification(config: LanSyncConfig, isLive: Boolean) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, buildNotification(config, isLive))
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    companion object {
        private const val CHANNEL_ID = "kasirku_lan_server_channel"
        private const val NOTIFICATION_ID = 87651

        const val ACTION_START = "com.kasirkupos.action.START_LAN_SERVER"
        const val ACTION_STOP = "com.kasirkupos.action.STOP_LAN_SERVER"

        fun startForegroundService(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, LanServerService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(appCtx, intent)
        }

        fun stopService(context: Context) {
            val appCtx = context.applicationContext
            LanSyncManager.setServerKeepAliveEnabled(appCtx, false)
            LanServerRuntime.stopServer()
            runCatching {
                appCtx.stopService(Intent(appCtx, LanServerService::class.java))
            }
        }
    }
}
