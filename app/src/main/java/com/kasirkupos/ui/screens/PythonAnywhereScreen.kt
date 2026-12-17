package com.kasirkupos.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.PythonAnywhereConfig
import com.kasirkupos.util.PythonAnywhereMode
import com.kasirkupos.util.PythonAnywhereSqliteManager
import com.kasirkupos.util.formatDateTime

@Composable
fun DatabasePythonAnywhereScreen(viewModel: PosViewModel) {
    val clipboard = LocalClipboardManager.current
    val uiState by viewModel.pythonAnywhereState.collectAsStateWithLifecycle()

    var mode by remember(uiState.config) { mutableStateOf(uiState.config.mode) }
    var apiHost by remember(uiState.config) { mutableStateOf(uiState.config.apiHost) }
    var username by remember(uiState.config) { mutableStateOf(uiState.config.username) }
    var remotePath by remember(uiState.config) { mutableStateOf(uiState.config.remotePath) }
    var webAppUrl by remember(uiState.config) { mutableStateOf(uiState.config.webAppUrl) }
    var apiToken by remember(uiState.config) { mutableStateOf(uiState.config.apiToken) }
    var autoUploadEnabled by remember(uiState.config) { mutableStateOf(uiState.config.autoUploadEnabled) }
    var autoRestoreOnStart by remember(uiState.config) { mutableStateOf(uiState.config.autoRestoreOnStart) }
    var autoDownloadAndRestore by remember(uiState.config) { mutableStateOf(uiState.config.autoDownloadAndRestore) }
    var showToken by remember { mutableStateOf(false) }

    var sqlInput by remember { mutableStateOf("SELECT * FROM products LIMIT 25") }
    var showFlaskGuide by remember { mutableStateOf(false) }
    var confirmUpload by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    var confirmDownloadAndRestore by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshLocalDatabaseSummary()
    }

    fun currentConfig(): PythonAnywhereConfig = uiState.config.copy(
        mode = mode,
        apiHost = apiHost,
        username = username,
        remotePath = remotePath,
        webAppUrl = webAppUrl,
        apiToken = apiToken,
        autoUploadEnabled = autoUploadEnabled,
        autoRestoreOnStart = autoRestoreOnStart,
        autoDownloadAndRestore = autoDownloadAndRestore
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Database SQLite PythonAnywhere",
                subtitle = "Hubungkan, jelajah, upload, dan unduh file database SQLite (.db) dari hosting PythonAnywhere"
            )
        }

        // Status Card
        if (uiState.isLoading || uiState.statusMessage.isNotBlank() || uiState.config.lastSyncAt > 0L) {
            item {
                val containerColor = when {
                    uiState.isError -> MaterialTheme.colorScheme.errorContainer
                    uiState.statusMessage.isNotBlank() -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                }
                val contentColor = if (uiState.isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                Surface(
                    color = containerColor,
                    contentColor = contentColor,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = if (uiState.isError) Icons.Default.ErrorOutline else Icons.Default.CloudDone,
                                    contentDescription = null,
                                    tint = if (uiState.isError) MaterialTheme.colorScheme.error else SuccessGreen
                                )
                            }
                            Text(
                                text = uiState.statusMessage.ifBlank { "Siap terhubung ke PythonAnywhere" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (uiState.config.lastSyncAt > 0L) {
                            Text(
                                text = "Sinkronisasi terakhir: ${formatDateTime(uiState.config.lastSyncAt)} (${uiState.config.lastSyncNote})",
                                style = MaterialTheme.typography.labelSmall,
                                color = contentColor.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        }

        // Connection Mode & Credentials Card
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
                        "Metode Koneksi PythonAnywhere",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PythonAnywhereMode.entries.forEach { itemMode ->
                            FilterChip(
                                selected = mode == itemMode,
                                onClick = { mode = itemMode },
                                label = { Text(itemMode.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pa_mode_${itemMode.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        mode.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AnimatedVisibility(visible = mode == PythonAnywhereMode.FILES_API) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Server Wilayah PythonAnywhere:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "www.pythonanywhere.com" to "Global (US)",
                                    "eu.pythonanywhere.com" to "Eropa (EU)"
                                ).forEach { (hostKey, label) ->
                                    FilterChip(
                                        selected = apiHost == hostKey,
                                        onClick = { apiHost = hostKey },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = username,
                                onValueChange = { next ->
                                    username = next
                                    if (remotePath.isBlank() || remotePath.startsWith("/home/")) {
                                        val clean = next.trim()
                                        if (clean.isNotBlank() && (remotePath.isBlank() || remotePath.endsWith("/kasirku_pos.db"))) {
                                            remotePath = "/home/$clean/kasirku_pos.db"
                                        }
                                    }
                                },
                                label = { Text("Username PythonAnywhere") },
                                placeholder = { Text("contoh: tokoberkah") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pa_username_input")
                            )
                            OutlinedTextField(
                                value = remotePath,
                                onValueChange = { remotePath = it },
                                label = { Text("Path File SQLite di Server") },
                                placeholder = { Text("/home/username/kasirku_pos.db") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pa_remote_path_input")
                            )
                        }
                    }

                    AnimatedVisibility(visible = mode == PythonAnywhereMode.WEB_APP) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = webAppUrl,
                                onValueChange = { webAppUrl = it },
                                label = { Text("URL Web App PythonAnywhere (HTTPS)") },
                                placeholder = { Text("https://username.pythonanywhere.com") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pa_webapp_url_input")
                            )
                            OutlinedButton(
                                onClick = { showFlaskGuide = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("pa_flask_guide_btn")
                            ) {
                                Icon(Icons.Default.Code, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Lihat & Salin Script Server Flask (flask_app.py)")
                            }
                        }
                    }

                    OutlinedTextField(
                        value = apiToken,
                        onValueChange = { apiToken = it },
                        label = {
                            Text(
                                if (mode == PythonAnywhereMode.FILES_API) "API Token Akun PythonAnywhere"
                                else "API Token Bearer Server"
                            )
                        },
                        placeholder = { Text("Tempel token rahasia di sini") },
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
                            .testTag("pa_token_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.savePythonAnywhereConfig(currentConfig()) },
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pa_save_config_btn")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Simpan")
                        }
                        Button(
                            onClick = { viewModel.testPythonAnywhereConnection(currentConfig()) },
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .weight(1.2f)
                                .height(48.dp)
                                .testTag("pa_test_conn_btn")
                        ) {
                            Icon(Icons.Default.WifiFind, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Tes Koneksi")
                        }
                    }
                }
            }
        }

        // Upload / Download / Restore Actions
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
                    Text("Sinkronisasi File SQLite (.db)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Database lokal aktif: ${uiState.localTables.size} tabel (${uiState.localTables.sumOf { it.rowCount }} total baris).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    val draftCfg = currentConfig()
                    val hasValidCreds = PythonAnywhereSqliteManager.hasValidSyncCredentials(draftCfg)
                    val anyAutoSyncActive = autoUploadEnabled || autoRestoreOnStart || autoDownloadAndRestore
                    Surface(
                        color = if (anyAutoSyncActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (anyAutoSyncActive) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Sync,
                                        contentDescription = null,
                                        tint = if (anyAutoSyncActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Checklist AutoSync Database",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (uiState.isAutoSyncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp
                                        )
                                    }
                                    Surface(
                                        color = if (anyAutoSyncActive) {
                                            SuccessGreen.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = if (uiState.isAutoSyncing) "Menyinkronkan..." else if (anyAutoSyncActive) "Aktif" else "Manual",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (anyAutoSyncActive) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                        val next = !autoUploadEnabled
                                        autoUploadEnabled = next
                                        viewModel.updatePythonAnywhereAutoSync(draftCfg, next, autoRestoreOnStart, autoDownloadAndRestore)
                                    }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = autoUploadEnabled,
                                    onCheckedChange = { next ->
                                        autoUploadEnabled = next
                                        viewModel.updatePythonAnywhereAutoSync(draftCfg, next, autoRestoreOnStart, autoDownloadAndRestore)
                                    },
                                    modifier = Modifier.testTag("pa_autosync_upload_checkbox")
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 6.dp)
                                ) {
                                    Text(
                                        text = "Auto Upload real-time semua menu",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Otomatis mengunggah database ke PythonAnywhere saat ada perubahan di menu mana pun (produk, stok, penjualan, pembelian, retur, keuangan, kontak, operator, & pengaturan).",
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
                                        val next = !autoRestoreOnStart
                                        autoRestoreOnStart = next
                                        viewModel.updatePythonAnywhereAutoSync(draftCfg, autoUploadEnabled, next, autoDownloadAndRestore)
                                    }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = autoRestoreOnStart,
                                    onCheckedChange = { next ->
                                        autoRestoreOnStart = next
                                        viewModel.updatePythonAnywhereAutoSync(draftCfg, autoUploadEnabled, next, autoDownloadAndRestore)
                                    },
                                    modifier = Modifier.testTag("pa_autosync_restore_checkbox")
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 6.dp)
                                ) {
                                    Text(
                                        text = "Auto Pulihkan saat aplikasi dibuka",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Otomatis mengunduh dan memulihkan database dari PythonAnywhere ketika aplikasi dibuka langsung tanpa menutup aplikasi.",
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
                                        val next = !autoDownloadAndRestore
                                        autoDownloadAndRestore = next
                                        viewModel.updatePythonAnywhereAutoSync(draftCfg, autoUploadEnabled, autoRestoreOnStart, next)
                                    }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = autoDownloadAndRestore,
                                    onCheckedChange = { next ->
                                        autoDownloadAndRestore = next
                                        viewModel.updatePythonAnywhereAutoSync(draftCfg, autoUploadEnabled, autoRestoreOnStart, next)
                                    },
                                    modifier = Modifier.testTag("pa_autosync_download_restore_checkbox")
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 6.dp)
                                ) {
                                    Text(
                                        text = "Auto Download & Pulihkan berkala (tanpa restart)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "Otomatis mengecek, mengunduh pembaruan dari PythonAnywhere, dan memulihkan data langsung tanpa menutup atau membuka kembali aplikasi.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (anyAutoSyncActive && !hasValidCreds) {
                                Text(
                                    text = "Lengkapi URL/Username dan API Token pada form koneksi di atas agar AutoSync dapat berjalan.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { confirmUpload = true },
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pa_upload_db_btn")
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Upload DB", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        FilledTonalButton(
                            onClick = { viewModel.downloadDatabaseFromPythonAnywhere(currentConfig()) },
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pa_download_db_btn")
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Unduh & Buka", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    FilledTonalButton(
                        onClick = { confirmDownloadAndRestore = true },
                        enabled = !uiState.isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pa_download_restore_live_btn")
                    ) {
                        Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download & Pulihkan Langsung (Tanpa Restart)")
                    }

                    if (uiState.hasDownloadedPreview) {
                        OutlinedButton(
                            onClick = { confirmRestore = true },
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pa_restore_local_btn")
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Pulihkan Snapshot Unduhan (${uiState.previewSizeBytes / 1024} KB) Tanpa Restart")
                        }
                    }
                }
            }
        }

        // SQLite Table Explorer & Read-Only Query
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
                    Text("Penjelajah Tabel & Query SQLite", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                    if (uiState.tables.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Default.TableChart,
                            title = "Belum Ada Tabel Terbuka",
                            subtitle = if (mode == PythonAnywhereMode.FILES_API) {
                                "Tekan 'Unduh & Buka' untuk mengunduh file .db dari PythonAnywhere dan melihat seluruh tabelnya."
                            } else {
                                "Tekan 'Tes Koneksi' atau 'Unduh & Buka' untuk menampilkan tabel SQLite dari server."
                            }
                        )
                    } else {
                        Text(
                            "Pilih tabel untuk melihat 100 baris pertama:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(uiState.tables, key = { it.name }) { tbl ->
                                FilterChip(
                                    selected = uiState.selectedTable == tbl.name,
                                    onClick = {
                                        sqlInput = "SELECT * FROM \"${tbl.name}\" LIMIT 25"
                                        viewModel.previewRemoteTable(currentConfig(), tbl.name)
                                    },
                                    label = {
                                        Text("${tbl.name} (${tbl.rowCount})", fontFamily = JetBrainsMonoFamily)
                                    }
                                )
                            }
                        }

                        HorizontalDivider()

                        OutlinedTextField(
                            value = sqlInput,
                            onValueChange = { sqlInput = it },
                            label = { Text("Query SQL Baca (SELECT / PRAGMA)") },
                            minLines = 2,
                            maxLines = 4,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pa_sql_input")
                        )

                        Button(
                            onClick = { viewModel.runPythonAnywhereQuery(currentConfig(), sqlInput) },
                            enabled = !uiState.isLoading && sqlInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pa_run_query_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Jalankan Query SQLite")
                        }
                    }
                }
            }
        }

        // Query Result Table
        uiState.queryResult?.let { res ->
            item {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(res.sourceLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${res.rows.size} baris",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (res.columns.isEmpty()) {
                            Text("Query tidak mengembalikan kolom.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            val hScroll = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(hScroll)
                            ) {
                                // Header row
                                Row(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                                        .padding(vertical = 8.dp, horizontal = 6.dp)
                                ) {
                                    res.columns.forEach { col ->
                                        Text(
                                            text = col,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .width(140.dp)
                                                .padding(horizontal = 6.dp)
                                        )
                                    }
                                }
                                if (res.rows.isEmpty()) {
                                    Text(
                                        "Tabel kosong (0 baris).",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                } else {
                                    res.rows.forEachIndexed { idx, row ->
                                        val rowBg = if (idx % 2 == 1) {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        }
                                        Row(
                                            modifier = Modifier
                                                .background(rowBg)
                                                .padding(vertical = 6.dp, horizontal = 6.dp)
                                        ) {
                                            res.columns.indices.forEach { cIdx ->
                                                Text(
                                                    text = row.getOrElse(cIdx) { "" },
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .width(140.dp)
                                                        .padding(horizontal = 6.dp)
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmUpload) {
        AlertDialog(
            onDismissRequest = { confirmUpload = false },
            title = { Text("Upload Database ke PythonAnywhere?") },
            text = {
                Text("File database lokal kasirku_pos.db akan diunggah dan menggantikan file SQLite di server PythonAnywhere sesuai konfigurasi.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmUpload = false
                        viewModel.uploadDatabaseToPythonAnywhere(currentConfig())
                    }
                ) { Text("Ya, Upload Sekarang") }
            },
            dismissButton = {
                TextButton(onClick = { confirmUpload = false }) { Text("Batal") }
            }
        )
    }

    if (confirmDownloadAndRestore) {
        AlertDialog(
            onDismissRequest = { confirmDownloadAndRestore = false },
            title = { Text("Download & Pulihkan Langsung?") },
            text = {
                Text("Database terbaru dari PythonAnywhere akan diunduh dan langsung memulihkan data POS lokal tanpa menutup atau membuka kembali aplikasi (cadangan .bak dibuat otomatis).")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDownloadAndRestore = false
                        viewModel.downloadAndRestoreFromPythonAnywhere(currentConfig())
                    }
                ) { Text("Ya, Download & Pulihkan") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDownloadAndRestore = false }) { Text("Batal") }
            }
        )
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Pulihkan Database dari PythonAnywhere?") },
            text = {
                Text("Database KasirKu POS lokal akan diganti secara langsung dengan snapshot unduhan tanpa menutup atau membuka kembali aplikasi (salinan cadangan .bak dibuat otomatis).")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        confirmRestore = false
                        viewModel.restoreDownloadedDatabase()
                    }
                ) { Text("Ya, Pulihkan Langsung") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text("Batal") }
            }
        )
    }

    if (showFlaskGuide) {
        val template = remember { PythonAnywhereSqliteManager.buildFlaskServerTemplate() }
        AlertDialog(
            onDismissRequest = { showFlaskGuide = false },
            title = { Text("Template Server Flask PythonAnywhere") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "1. Pasang kode berikut di file flask_app.py pada tab Web PythonAnywhere.\n" +
                            "2. Atur environment variable KASIRKU_DB_PATH dan KASIRKU_API_TOKEN di WSGI / .env server Anda.\n" +
                            "3. Reload Web App di PythonAnywhere.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = template,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier
                                .padding(10.dp)
                                .horizontalScroll(rememberScrollState())
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(template))
                        viewModel.emitMessage("Script Flask disalin ke clipboard")
                        showFlaskGuide = false
                    }
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Salin Script")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFlaskGuide = false }) { Text("Tutup") }
            }
        )
    }
}
