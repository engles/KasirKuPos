package com.kasirkupos.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.MainActivity
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.LanDeviceRole
import com.kasirkupos.util.LanSyncConfig
import com.kasirkupos.util.LanSyncManager
import com.kasirkupos.util.formatDateTime

@Composable
fun JaringanLokalScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uiState by viewModel.lanSyncState.collectAsStateWithLifecycle()

    var role by remember(uiState.config) { mutableStateOf(uiState.config.role) }
    var serverName by remember(uiState.config) { mutableStateOf(uiState.config.serverName) }
    var serverPortText by remember(uiState.config) { mutableStateOf(uiState.config.serverPort.toString()) }
    var lanToken by remember(uiState.config) { mutableStateOf(uiState.config.lanToken) }
    var autoStartServer by remember(uiState.config) { mutableStateOf(uiState.config.autoStartServer) }
    var clientTargetUrl by remember(uiState.config) { mutableStateOf(uiState.config.clientTargetUrl) }
    var autoSyncAllMenusRealtime by remember(uiState.config) { mutableStateOf(uiState.config.autoSyncAllMenusRealtime) }
    var autoSendSales by remember(uiState.config) { mutableStateOf(uiState.config.autoSendSalesToServer) }
    var autoPullStart by remember(uiState.config) { mutableStateOf(uiState.config.autoPullFromServerOnStart) }

    var showToken by remember { mutableStateOf(true) }
    var confirmPullDb by remember { mutableStateOf(false) }
    var confirmPushDb by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshLanNetworkInfo()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.startLanServer(
            uiState.config.copy(
                role = role,
                serverName = serverName,
                serverPort = serverPortText.trim().toIntOrNull()?.takeIf { LanSyncManager.isValidPort(it) }
                    ?: LanSyncManager.DEFAULT_PORT,
                lanToken = lanToken,
                autoStartServer = autoStartServer,
                clientTargetUrl = clientTargetUrl,
                autoSyncAllMenusRealtime = autoSyncAllMenusRealtime,
                autoSendSalesToServer = autoSendSales,
                autoPullFromServerOnStart = autoPullStart
            )
        )
    }

    fun buildConfig(overrideRole: LanDeviceRole = role): LanSyncConfig {
        val parsedPort = serverPortText.trim().toIntOrNull()?.takeIf { LanSyncManager.isValidPort(it) }
            ?: LanSyncManager.DEFAULT_PORT
        return uiState.config.copy(
            role = overrideRole,
            serverName = serverName,
            serverPort = parsedPort,
            lanToken = lanToken,
            autoStartServer = autoStartServer,
            clientTargetUrl = clientTargetUrl,
            autoSyncAllMenusRealtime = autoSyncAllMenusRealtime,
            autoSendSalesToServer = autoSendSales,
            autoPullFromServerOnStart = autoPullStart
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Server & Client Jaringan Lokal (LAN)",
                subtitle = "Hubungkan beberapa perangkat kasir dalam satu Wi-Fi atau Hotspot tanpa internet"
            )
        }

        // Live Status Banner
        item {
            val isLiveActive = uiState.isServerRunning || (role == LanDeviceRole.CLIENT && uiState.isRealtimeConnected)
            val statusColor = when {
                uiState.isError -> MaterialTheme.colorScheme.errorContainer
                isLiveActive -> SuccessGreen.copy(alpha = 0.14f)
                uiState.statusMessage.isNotBlank() -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
            val contentColor = if (uiState.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
            Surface(
                color = statusColor,
                contentColor = contentColor,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (isLiveActive) SuccessGreen.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            uiState.isBusy || uiState.isScanning -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            isLiveActive -> Icon(
                                imageVector = Icons.Default.WifiTethering,
                                contentDescription = null,
                                tint = SuccessGreen
                            )
                            uiState.isError -> Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            else -> Icon(
                                imageVector = Icons.Default.Router,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    uiState.isServerRunning -> "Server LAN Aktif (Port ${uiState.config.serverPort})"
                                    role == LanDeviceRole.CLIENT && uiState.isRealtimeConnected ->
                                        "Client Terhubung Real-Time Semua Menu"
                                    role == LanDeviceRole.CLIENT && uiState.pingSummary != null ->
                                        "Terhubung ke Server: ${uiState.pingSummary?.storeName}"
                                    else -> "Mode: ${role.title}"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (uiState.statusMessage.isNotBlank()) {
                                Text(
                                    text = uiState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = contentColor.copy(alpha = 0.85f)
                                )
                            }
                        }
                        if (isLiveActive || uiState.serverRevision > 0L) {
                            Surface(
                                color = if (isLiveActive) SuccessGreen.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (uiState.serverRevision > 0L) {
                                        "Real-Time • Rev #${uiState.serverRevision}"
                                    } else {
                                        "Real-Time Aktif"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isLiveActive) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    if (uiState.config.lastSyncAt > 0L) {
                        Text(
                            text = "Sinkronisasi terakhir: ${formatDateTime(uiState.config.lastSyncAt)} (${uiState.config.lastSyncNote})",
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor.copy(alpha = 0.78f)
                        )
                    }
                }
            }
        }

        // Device Role Selector Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Peran Perangkat di Jaringan Lokal",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LanDeviceRole.entries.forEach { itemRole ->
                            FilterChip(
                                selected = role == itemRole,
                                onClick = {
                                    role = itemRole
                                    viewModel.saveLanConfig(buildConfig(overrideRole = itemRole))
                                },
                                label = {
                                    Text(
                                        text = itemRole.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("lan_role_${itemRole.name.lowercase()}")
                            )
                        }
                    }
                    Text(
                        text = role.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // STANDALONE INFO CARD
        item {
            AnimatedVisibility(visible = role == LanDeviceRole.STANDALONE) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Cara Menggunakan Mode Server & Client LAN",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "1. Pastikan semua perangkat HP/tablet kasir terhubung ke Wi-Fi atau Hotspot yang sama.\n" +
                                "2. Pilih satu perangkat utama sebagai Server (Host), lalu aktifkan Server LAN.\n" +
                                "3. Pada perangkat kasir lainnya, pilih Client (Kasir) lalu pindai Server atau masukkan IP & Token Keamanan Server.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    role = LanDeviceRole.SERVER
                                    viewModel.saveLanConfig(buildConfig(LanDeviceRole.SERVER))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Jadikan Server")
                            }
                            FilledTonalButton(
                                onClick = {
                                    role = LanDeviceRole.CLIENT
                                    viewModel.saveLanConfig(buildConfig(LanDeviceRole.CLIENT))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.Devices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Jadikan Client")
                            }
                        }
                    }
                }
            }
        }

        // SERVER MODE CARD
        item {
            AnimatedVisibility(visible = role == LanDeviceRole.SERVER) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Pengaturan Server Kasir Utama",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(onClick = { viewModel.refreshLanNetworkInfo() }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Perbarui IP", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cek IP")
                                }
                            }

                            // Local IP Addresses Box
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Alamat IP Jaringan Lokal Perangkat Ini:",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val portPreview = serverPortText.trim().toIntOrNull()?.takeIf { LanSyncManager.isValidPort(it) }
                                        ?: LanSyncManager.DEFAULT_PORT
                                    if (uiState.localIps.isEmpty()) {
                                        Text(
                                            text = "Belum terdeteksi IP Wi-Fi/Hotspot. Hubungkan perangkat ke Wi-Fi atau aktifkan Hotspot lalu tekan 'Cek IP'.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    } else {
                                        uiState.localIps.forEach { ip ->
                                            val endpoint = "$ip:$portPreview"
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        clipboard.setText(AnnotatedString(endpoint))
                                                        viewModel.emitMessage("Alamat Server $endpoint disalin")
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = endpoint,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        Icons.Default.ContentCopy,
                                                        contentDescription = "Salin alamat $endpoint",
                                                        modifier = Modifier.size(16.dp),
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Salin", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = serverName,
                                    onValueChange = { serverName = it },
                                    label = { Text("Nama Server") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .testTag("lan_server_name_input")
                                )
                                OutlinedTextField(
                                    value = serverPortText,
                                    onValueChange = { next -> serverPortText = next.filter { it.isDigit() }.take(5) },
                                    label = { Text("Port") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(0.8f)
                                        .testTag("lan_server_port_input")
                                )
                            }

                            OutlinedTextField(
                                value = lanToken,
                                onValueChange = { lanToken = it },
                                label = { Text("Token / PIN Keamanan LAN") },
                                supportingText = { Text("Masukkan token ini di perangkat Client untuk otorisasi koneksi.") },
                                singleLine = true,
                                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    Row {
                                        IconButton(onClick = { showToken = !showToken }) {
                                            Icon(
                                                imageVector = if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (showToken) "Sembunyikan Token" else "Tampilkan Token"
                                            )
                                        }
                                        IconButton(onClick = {
                                            clipboard.setText(AnnotatedString(lanToken))
                                            viewModel.emitMessage("Token LAN disalin")
                                        }) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = "Salin Token LAN")
                                        }
                                        IconButton(onClick = { viewModel.regenerateLanToken(buildConfig()) }) {
                                            Icon(Icons.Default.Autorenew, contentDescription = "Buat Token Baru")
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lan_server_token_input")
                            )

                            if (uiState.isServerRunning) {
                                Surface(
                                    color = SuccessGreen.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Sync,
                                            contentDescription = null,
                                            tint = SuccessGreen,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Siaran Real-Time Semua Menu Aktif (Rev #${uiState.serverRevision.coerceAtLeast(1L)})",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = SuccessGreen
                                            )
                                            Text(
                                                text = "Perubahan di menu mana pun otomatis tersinkron & Server tetap berjalan meski aplikasi ditutup.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(role = Role.Checkbox) {
                                        val next = !autoStartServer
                                        autoStartServer = next
                                        viewModel.saveLanConfig(buildConfig().copy(autoStartServer = next))
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = autoStartServer,
                                    onCheckedChange = { next ->
                                        autoStartServer = next
                                        viewModel.saveLanConfig(buildConfig().copy(autoStartServer = next))
                                    },
                                    modifier = Modifier.testTag("lan_server_autostart_checkbox")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Jalankan Server otomatis saat aplikasi dibuka",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Perangkat langsung siap menerima koneksi Client tanpa klik Mulai Server setiap kali dibuka.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.saveLanConfig(buildConfig()) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("lan_server_save_btn")
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Simpan")
                                }
                                Button(
                                    onClick = {
                                        if (uiState.isServerRunning) {
                                            viewModel.stopLanServer()
                                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.POST_NOTIFICATIONS
                                            ) != PackageManager.PERMISSION_GRANTED
                                        ) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            viewModel.startLanServer(buildConfig())
                                        }
                                    },
                                    colors = if (uiState.isServerRunning) {
                                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                    } else {
                                        ButtonDefaults.buttonColors()
                                    },
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .height(48.dp)
                                        .testTag("lan_server_toggle_btn")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isServerRunning) Icons.Default.StopCircle else Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (uiState.isServerRunning) "Hentikan Server" else "Aktifkan Server")
                                }
                            }
                        }
                    }

                    // Server Activity Log Card
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Log Aktivitas Client LAN",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (uiState.serverLogs.isEmpty()) {
                                Text(
                                    text = "Belum ada aktivitas dari Client. Aktifkan Server dan sambungkan perangkat Client.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                uiState.serverLogs.forEach { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // CLIENT MODE CARD
        item {
            AnimatedVisibility(visible = role == LanDeviceRole.CLIENT) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Koneksi ke Server Kasir Utama",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )

                            OutlinedButton(
                                onClick = { viewModel.scanLanServers() },
                                enabled = !uiState.isScanning && !uiState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("lan_scan_servers_btn")
                            ) {
                                if (uiState.isScanning) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Memindai Server di Jaringan...")
                                } else {
                                    Icon(Icons.Default.WifiFind, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Cari Server Otomatis di Wi-Fi / LAN")
                                }
                            }

                            if (uiState.discoveredServers.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Server Ditemukan (Ketuk untuk memilih):",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    uiState.discoveredServers.forEach { srv ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    clientTargetUrl = srv.baseUrl
                                                    viewModel.saveLanConfig(buildConfig().copy(clientTargetUrl = srv.baseUrl))
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(srv.serviceName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                                    Text(
                                                        srv.baseUrl,
                                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(Icons.Default.CheckCircle, contentDescription = "Pilih server", tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = clientTargetUrl,
                                onValueChange = { clientTargetUrl = it },
                                label = { Text("Alamat IP & Port Server LAN") },
                                placeholder = { Text("contoh: 192.168.1.15:8765") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lan_client_url_input")
                            )

                            OutlinedTextField(
                                value = lanToken,
                                onValueChange = { lanToken = it },
                                label = { Text("Token / PIN Keamanan Server") },
                                placeholder = { Text("Samakan dengan Token di perangkat Server") },
                                singleLine = true,
                                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showToken = !showToken }) {
                                        Icon(
                                            imageVector = if (showToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (showToken) "Sembunyikan Token" else "Tampilkan Token"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lan_client_token_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.saveLanConfig(buildConfig()) },
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("lan_client_save_btn")
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Simpan")
                                }
                                Button(
                                    onClick = { viewModel.testLanClientConnection(buildConfig()) },
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(48.dp)
                                        .testTag("lan_test_conn_btn")
                                ) {
                                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Tes Koneksi")
                                }
                            }
                        }
                    }

                    // Client Sync Actions & AutoSync Checklists
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Sinkronisasi Data Client <-> Server",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )

                            // AutoSync LAN Checklist
                            val anyLanAutoSync = autoSyncAllMenusRealtime || autoSendSales || autoPullStart
                            Surface(
                                color = if (anyLanAutoSync) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Checklist AutoSync LAN",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (autoSyncAllMenusRealtime) {
                                            Surface(
                                                color = if (uiState.isRealtimeConnected) {
                                                    SuccessGreen.copy(alpha = 0.16f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                },
                                                shape = RoundedCornerShape(999.dp)
                                            ) {
                                                Text(
                                                    text = if (uiState.isRealtimeConnected) {
                                                        "Terhubung Real-Time"
                                                    } else {
                                                        "Menunggu Server"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (uiState.isRealtimeConnected) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(role = Role.Checkbox) {
                                                val next = !autoSyncAllMenusRealtime
                                                autoSyncAllMenusRealtime = next
                                                viewModel.saveLanConfig(buildConfig().copy(autoSyncAllMenusRealtime = next))
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = autoSyncAllMenusRealtime,
                                            onCheckedChange = { next ->
                                                autoSyncAllMenusRealtime = next
                                                viewModel.saveLanConfig(buildConfig().copy(autoSyncAllMenusRealtime = next))
                                            },
                                            modifier = Modifier.testTag("lan_autosync_realtime_checkbox")
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "AutoSync Real-Time Semua Menu (2 Arah)",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "Semua menu (Penjualan, Produk, Kategori, Level Harga, Diskon, Stok, Pembelian, Retur, Keuangan/Cashbox, Pelanggan, Supplier, Operator & Pengaturan) tersinkron otomatis real-time tanpa restart.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(role = Role.Checkbox) {
                                                val next = !autoSendSales
                                                autoSendSales = next
                                                viewModel.saveLanConfig(buildConfig().copy(autoSendSalesToServer = next))
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = autoSendSales,
                                            onCheckedChange = { next ->
                                                autoSendSales = next
                                                viewModel.saveLanConfig(buildConfig().copy(autoSendSalesToServer = next))
                                            },
                                            modifier = Modifier.testTag("lan_autosync_sales_checkbox")
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Auto kirim transaksi penjualan cepat saat bayar",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "Setiap nota selesai di kasir langsung didorong ke Server LAN sebagai cadangan instan.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(role = Role.Checkbox) {
                                                val next = !autoPullStart
                                                autoPullStart = next
                                                viewModel.saveLanConfig(buildConfig().copy(autoPullFromServerOnStart = next))
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = autoPullStart,
                                            onCheckedChange = { next ->
                                                autoPullStart = next
                                                viewModel.saveLanConfig(buildConfig().copy(autoPullFromServerOnStart = next))
                                            },
                                            modifier = Modifier.testTag("lan_autosync_pull_checkbox")
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Auto ambil database Server saat buka aplikasi",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "Saat perangkat Client dibuka, seluruh data menu terbaru langsung ditarik dari Server.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = { viewModel.pushSalesToLanServer(buildConfig()) },
                                enabled = !uiState.isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("lan_push_sales_btn")
                            ) {
                                Icon(Icons.Default.Upload, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Kirim Transaksi Penjualan ke Server")
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { confirmPullDb = true },
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("lan_pull_db_btn")
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Ambil DB Server", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = { confirmPushDb = true },
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("lan_push_db_btn")
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Kirim DB Penuh", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmPullDb) {
        AlertDialog(
            onDismissRequest = { confirmPullDb = false },
            title = { Text("Ambil Database dari Server LAN?") },
            text = {
                Text("Database lokal di perangkat Client ini akan disamakan dengan database terbaru dari Server LAN (cadangan lokal tetap dibuat otomatis), lalu aplikasi akan dimuat ulang.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmPullDb = false
                        viewModel.pullDatabaseFromLanServer(buildConfig()) {
                            val act = context.findActivity()
                            val restartIntent = Intent(context, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            }
                            context.startActivity(restartIntent)
                            act?.finish()
                        }
                    }
                ) { Text("Ya, Ambil & Muat Ulang") }
            },
            dismissButton = {
                TextButton(onClick = { confirmPullDb = false }) { Text("Batal") }
            }
        )
    }

    if (confirmPushDb) {
        AlertDialog(
            onDismissRequest = { confirmPushDb = false },
            title = { Text("Kirim Database Penuh ke Server?") },
            text = {
                Text("Seluruh database Server akan diganti dengan database dari Client ini. Gunakan 'Kirim Transaksi Penjualan ke Server' jika hanya ingin menambah transaksi tanpa menimpa data Server.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        confirmPushDb = false
                        viewModel.pushFullDatabaseToLanServer(buildConfig())
                    }
                ) { Text("Ya, Timpa DB Server") }
            },
            dismissButton = {
                TextButton(onClick = { confirmPushDb = false }) { Text("Batal") }
            }
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
