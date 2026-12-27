package com.kasirkupos.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Paint
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.kasirkupos.BuildConfig
import com.kasirkupos.MainActivity
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.navigation.AppScreen
import com.kasirkupos.ui.navigation.RoleMenuDefaults
import com.kasirkupos.ui.theme.SuccessGreen
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.LocalSqliteBackupManager
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@Composable
fun PengaturanModeScreen(viewModel: PosViewModel) {
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionHeader("Pengaturan Mode", "Atur tampilan tema dan tata letak kasir")

        Text("Tema Aplikasi:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("SYSTEM" to "Ikuti Sistem", "LIGHT" to "Terang", "DARK" to "Gelap").forEach { (key, label) ->
                FilterChip(
                    selected = settings.themeMode == key,
                    onClick = { scope.launch { viewModel.repo.updateStoreSettings { it.copy(themeMode = key) } } },
                    label = { Text(label) }
                )
            }
        }

        Text("Tampilan Produk di Kasir:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("GRID" to "Grid Kartu", "LIST" to "Daftar Baris").forEach { (key, label) ->
                FilterChip(
                    selected = settings.posLayoutMode == key,
                    onClick = { scope.launch { viewModel.repo.updateStoreSettings { it.copy(posLayoutMode = key) } } },
                    label = { Text(label) }
                )
            }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mode Kasir Padat (Compact)", fontWeight = FontWeight.SemiBold)
                Text("Menampilkan lebih banyak item produk per layar", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = settings.compactMode,
                onCheckedChange = { checked ->
                    scope.launch { viewModel.repo.updateStoreSettings { it.copy(compactMode = checked) } }
                }
            )
        }
    }
}

@Composable
fun PengaturanMenuScreen(viewModel: PosViewModel) {
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val roles = remember { listOf("KASIR" to "Kasir", "ADMIN" to "Admin", "OWNER" to "Owner") }
    var selectedRole by remember { mutableStateOf("KASIR") }

    val allScreens = remember { AppScreen.entries.toList() }
    val enabledKeys = remember(selectedRole, settings) {
        RoleMenuDefaults.resolveEnabledKeys(selectedRole, settings)
    }

    fun saveRoleKeys(nextKeys: Set<String>) {
        val value = if (nextKeys.size >= allScreens.size) "ALL" else nextKeys.joinToString(",")
        scope.launch {
            viewModel.repo.updateStoreSettings { cur ->
                when (selectedRole) {
                    "OWNER" -> cur.copy(ownerMenuKeys = value)
                    "ADMIN" -> cur.copy(adminMenuKeys = value)
                    else -> cur.copy(kasirMenuKeys = value)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(14.dp)) {
        SectionHeader(
            "Konfigurasi Menu per Role",
            "Atur akses menu secara terpisah untuk Kasir, Admin, dan Owner"
        )
        Spacer(Modifier.height(10.dp))

        TabRow(selectedTabIndex = roles.indexOfFirst { it.first == selectedRole }.coerceAtLeast(0)) {
            roles.forEach { (roleKey, label) ->
                Tab(
                    selected = selectedRole == roleKey,
                    onClick = { selectedRole = roleKey },
                    text = { Text(label, fontWeight = FontWeight.SemiBold) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    saveRoleKeys(allScreens.map { it.menuKey }.toSet())
                    viewModel.emitMessage("Semua menu diaktifkan untuk $selectedRole")
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Aktifkan Semua")
            }
            OutlinedButton(
                onClick = {
                    val def = RoleMenuDefaults.defaultForRole(selectedRole)
                    scope.launch {
                        viewModel.repo.updateStoreSettings { cur ->
                            when (selectedRole) {
                                "OWNER" -> cur.copy(ownerMenuKeys = def)
                                "ADMIN" -> cur.copy(adminMenuKeys = def)
                                else -> cur.copy(kasirMenuKeys = def)
                            }
                        }
                        viewModel.emitMessage("Menu $selectedRole dikembalikan ke default")
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Default $selectedRole")
            }
        }

        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(allScreens, key = { it.route }) { screen ->
                val isLocked = screen == AppScreen.PENJUALAN || (selectedRole == "OWNER" && screen == AppScreen.PENGATURAN_MENU)
                val isEnabled = isLocked || enabledKeys.contains(screen.menuKey)
                Card(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(screen.title, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (isLocked) "${screen.group.title} • Wajib Aktif" else screen.group.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isEnabled,
                            enabled = !isLocked,
                            onCheckedChange = { checked ->
                                val next = enabledKeys.toMutableSet()
                                if (checked) next.add(screen.menuKey) else next.remove(screen.menuKey)
                                saveRoleKeys(next)
                            }
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun LokasiTokoScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var address by remember(settings) { mutableStateOf(settings.address) }
    var city by remember(settings) { mutableStateOf(settings.city) }
    var postal by remember(settings) { mutableStateOf(settings.postalCode) }
    var lat by remember(settings) { mutableStateOf(settings.latitude) }
    var lng by remember(settings) { mutableStateOf(settings.longitude) }
    var isFetchingLocation by remember { mutableStateOf(false) }
    var activeSignal by remember { mutableStateOf<CancellationSignal?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            activeSignal?.cancel()
            activeSignal = null
        }
    }

    fun applyLocation(loc: Location) {
        lat = String.format(Locale.US, "%.6f", loc.latitude)
        lng = String.format(Locale.US, "%.6f", loc.longitude)
        viewModel.emitMessage("Koordinat lokasi diperoleh")
    }

    fun readCoarseLocation() {
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse && !hasFine) {
            viewModel.emitMessage("Izin lokasi belum diberikan")
            return
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            viewModel.emitMessage("Layanan lokasi tidak tersedia di perangkat ini")
            return
        }

        val locationEnabled = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm.isLocationEnabled
            } else {
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
            }
        } catch (_: Exception) {
            true
        }
        if (!locationEnabled) {
            viewModel.emitMessage("Layanan lokasi (GPS) nonaktif. Aktifkan lokasi di pengaturan perangkat atau isi manual")
            return
        }

        val availableProviders = try {
            lm.allProviders
        } catch (_: Exception) {
            emptyList()
        }

        val lastKnownCandidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            if (hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.PASSIVE_PROVIDER)
        }.filter { it in availableProviders }

        val bestLastKnown = lastKnownCandidates.mapNotNull { provider ->
            try {
                lm.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: Exception) {
                null
            }
        }.maxByOrNull { it.time }

        if (bestLastKnown != null) {
            applyLocation(bestLastKnown)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val activeProvider = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                add(LocationManager.NETWORK_PROVIDER)
                if (hasFine) {
                    add(LocationManager.GPS_PROVIDER)
                }
            }.firstOrNull { provider ->
                provider in availableProviders && try {
                    lm.isProviderEnabled(provider)
                } catch (_: Exception) {
                    false
                }
            }

            if (activeProvider != null) {
                activeSignal?.cancel()
                val signal = CancellationSignal()
                activeSignal = signal
                isFetchingLocation = true
                try {
                    lm.getCurrentLocation(
                        activeProvider,
                        signal,
                        ContextCompat.getMainExecutor(context)
                    ) { loc ->
                        if (activeSignal === signal) {
                            activeSignal = null
                            isFetchingLocation = false
                            if (loc != null) {
                                applyLocation(loc)
                            } else {
                                viewModel.emitMessage("Koordinat belum tersedia, isi secara manual")
                            }
                        }
                    }
                    return
                } catch (_: SecurityException) {
                    activeSignal = null
                    isFetchingLocation = false
                    viewModel.emitMessage("Izin lokasi tidak mencukupi untuk membaca koordinat")
                    return
                } catch (_: Exception) {
                    activeSignal = null
                    isFetchingLocation = false
                }
            }
        }

        viewModel.emitMessage("Lokasi belum tersedia, aktifkan GPS atau isi koordinat secara manual")
    }

    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) readCoarseLocation()
        else viewModel.emitMessage("Izin lokasi ditolak")
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader("Lokasi Toko", "Alamat lengkap dan titik koordinat outlet")
        OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Alamat Jalan") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("Kota / Kabupaten") }, modifier = Modifier.weight(1.5f))
            OutlinedTextField(value = postal, onValueChange = { postal = it }, label = { Text("Kode Pos") }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("Latitude") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = lng, onValueChange = { lng = it }, label = { Text("Longitude") }, modifier = Modifier.weight(1f))
        }
        OutlinedButton(
            onClick = {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (granted) readCoarseLocation()
                else locLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            enabled = !isFetchingLocation,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lokasi_fetch_button")
        ) {
            if (isFetchingLocation) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Mengambil Koordinat Lokasi...")
            } else {
                Icon(Icons.Default.MyLocation, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Ambil Koordinat Lokasi Otomatis")
            }
        }
        Button(
            onClick = {
                scope.launch {
                    viewModel.repo.updateStoreSettings {
                        it.copy(
                            address = address,
                            city = city,
                            postalCode = postal,
                            latitude = lat,
                            longitude = lng
                        )
                    }
                    viewModel.emitMessage("Lokasi toko disimpan")
                }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("lokasi_save_button")
        ) { Text("Simpan Lokasi Toko") }
    }
}

@Composable
fun TandaTanganScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(600, 300)) }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Tanda Tangan Digital", "Tanda tangan pemilik/kasir untuk dicetak pada nota & faktur")

        if (settings.signaturePath.isNotBlank() && File(settings.signaturePath).exists()) {
            Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Tanda Tangan Tersimpan:", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(6.dp))
                    Image(
                        painter = rememberAsyncImagePainter(File(settings.signaturePath)),
                        contentDescription = "Tanda tangan tersimpan",
                        modifier = Modifier.height(70.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset -> currentStroke = listOf(offset) },
                        onDrag = { change, _ ->
                            change.consume()
                            currentStroke = currentStroke + change.position
                        },
                        onDragEnd = {
                            if (currentStroke.isNotEmpty()) {
                                strokes.add(currentStroke)
                                currentStroke = emptyList()
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val all = strokes + if (currentStroke.isNotEmpty()) listOf(currentStroke) else emptyList()
                all.forEach { pts ->
                    if (pts.size > 1) {
                        val path = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            pts.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path, color = Color.Black, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            if (strokes.isEmpty() && currentStroke.isEmpty()) {
                Text(
                    "Goreskan tanda tangan di sini",
                    color = Color.Gray,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { strokes.clear(); currentStroke = emptyList() },
                modifier = Modifier.weight(1f).height(48.dp)
            ) { Text("Bersihkan") }

            Button(
                enabled = strokes.isNotEmpty(),
                onClick = {
                    val w = canvasSize.width.coerceAtLeast(300)
                    val h = canvasSize.height.coerceAtLeast(150)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val androidCanvas = android.graphics.Canvas(bmp)
                    androidCanvas.drawColor(android.graphics.Color.WHITE)
                    val paint = Paint().apply {
                        color = android.graphics.Color.BLACK
                        strokeWidth = 6f
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                        isAntiAlias = true
                    }
                    strokes.forEach { pts ->
                        for (i in 0 until pts.size - 1) {
                            androidCanvas.drawLine(pts[i].x, pts[i].y, pts[i + 1].x, pts[i + 1].y, paint)
                        }
                    }
                    val outFile = File(context.filesDir, "store_signature.png")
                    outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    scope.launch {
                        viewModel.repo.updateStoreSettings { it.copy(signaturePath = outFile.absolutePath) }
                        viewModel.emitMessage("Tanda tangan disimpan")
                    }
                },
                modifier = Modifier.weight(1f).height(48.dp)
            ) { Text("Simpan Tanda Tangan") }
        }
    }
}

@Composable
fun TermsScreen(viewModel: PosViewModel) {
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var terms by remember(settings) { mutableStateOf(settings.termsText) }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Syarat & Ketentuan (Terms)", "Ketentuan transaksi & kebijakan retur toko")
        OutlinedTextField(
            value = terms,
            onValueChange = { terms = it },
            minLines = 8,
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
        Button(
            onClick = {
                scope.launch {
                    viewModel.repo.updateStoreSettings { it.copy(termsText = terms) }
                    viewModel.emitMessage("Terms berhasil disimpan")
                }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) { Text("Simpan Terms") }
    }
}

@Composable
fun AboutScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val developerName = "EJSoft"
    val developerEmail = "ejsoftdev@gmail.com"

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader("Tentang Aplikasi (About)", "Informasi sistem KasirKu POS")

        Card(
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "KasirKu POS — Versi ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text("Aplikasi kasir dan pembukuan toko terpadu berbasis SQLite lokal (Room Database).")
                HorizontalDivider()
                Text("• Transaksi Produk: Penjualan, Retur Penjualan, Pembelian, Retur Pembelian, Mutasi Stok")
                Text("• Keuangan: Cashbox, Arus Uang, Hutang/Piutang, Pemindahan Saldo, Jurnal Kas")
                Text("• Hardware: CameraX + ML Kit Barcode Scanner & Printer Thermal Bluetooth ESC/POS")
                Text("• Fitur Tambahan: Kirim Nota WhatsApp, PDF & Gambar, Upload Laporan CSV")
                HorizontalDivider()
                Text(
                    "Toko Aktif: ${settings.storeName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("about_developer_card")
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = "Ikon Developer",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Informasi Developer",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pengembang resmi KasirKu POS",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                DeveloperInfoRow(
                    icon = Icons.Filled.Business,
                    label = "Developer",
                    value = developerName
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            runCatching {
                                val intent = Intent(
                                    Intent.ACTION_SENDTO,
                                    Uri.parse("mailto:$developerEmail")
                                ).apply {
                                    putExtra(Intent.EXTRA_SUBJECT, "Dukungan KasirKu POS v${BuildConfig.VERSION_NAME}")
                                }
                                context.startActivity(intent)
                            }.onFailure {
                                viewModel.emitMessage("Tidak ditemukan aplikasi email di perangkat ini")
                            }
                        }
                        .testTag("about_developer_email_row")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Email,
                            contentDescription = "Email Developer",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Email Kontak",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = developerEmail,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Kirim Email",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                DeveloperInfoRow(
                    icon = Icons.Filled.Apps,
                    //label = "Application ID",
                    //value = BuildConfig.APPLICATION_ID
                    label = "Programmer",
                    value = "Alfan Mahbuby"
                )

                DeveloperInfoRow(
                    icon = Icons.Filled.Verified,
                    label = "Versi Aplikasi",
                    value = "${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "© 2026 $developerName. All rights reserved.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DeveloperInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun ResetDataScreen(viewModel: PosViewModel) {
    val scope = rememberCoroutineScope()
    var confirmMode by remember { mutableStateOf<Boolean?>(null) }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Reset Data", "Hapus data transaksi atau kembalikan ke pengaturan awal pabrik")
        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hapus Riwayat Transaksi Saja", fontWeight = FontWeight.Bold)
                Text("Menghapus seluruh penjualan, pembelian, retur, arus uang, dan hutang/piutang. Data produk, kontak, dan operator tetap aman.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { confirmMode = false }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text("Reset Transaksi Saja", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reset Semua Data (Factory Reset)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                Text("Menghapus seluruh database SQLite dan mengembalikan produk & pengaturan default.", style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = { confirmMode = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Reset Semua Data") }
            }
        }
    }

    confirmMode?.let { fullReset ->
        AlertDialog(
            onDismissRequest = { confirmMode = null },
            title = { Text("Konfirmasi Reset Data") },
            text = { Text(if (fullReset) "Yakin menghapus SEMUA data SQLite dan mengulang dari awal?" else "Yakin menghapus semua riwayat transaksi?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        scope.launch {
                            viewModel.repo.resetData(fullFactoryReset = fullReset)
                            viewModel.emitMessage("Data berhasil direset")
                        }
                        confirmMode = null
                    }
                ) { Text("Ya, Reset Sekarang") }
            },
            dismissButton = { TextButton(onClick = { confirmMode = null }) { Text("Batal") } }
        )
    }
}

@Composable
fun TransferDataScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backupState by viewModel.localBackupState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshLocalDatabaseSummary()
    }

    val backupSqliteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.backupSqliteToLocalUri(uri)
        }
    }

    val restoreSqliteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = resolveUriDisplayName(context, uri)
            viewModel.stageSqliteRestoreFromLocalUri(uri, fileName)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = viewModel.repo.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    viewModel.emitMessage("Backup data JSON berhasil diekspor")
                }.onFailure {
                    viewModel.emitMessage("Gagal ekspor: ${it.message}")
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
                    val count = viewModel.repo.importBackupJson(json)
                    viewModel.emitMessage("Berhasil mengimpor $count data ke SQLite")
                }.onFailure {
                    viewModel.emitMessage("Gagal impor JSON: ${it.message}")
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(
            "Transfer Data (Backup & Restore)",
            "Cadangkan atau pulihkan database SQLite utuh dan data master ke penyimpanan lokal"
        )

        if (backupState.isBusy || backupState.statusMessage.isNotBlank()) {
            val containerColor = when {
                backupState.isError -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            }
            val contentColor = if (backupState.isError) {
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
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (backupState.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (backupState.isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = if (backupState.isError) MaterialTheme.colorScheme.error else SuccessGreen
                        )
                    }
                    Text(
                        text = backupState.statusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Backup & Restore Database SQLite (.db)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                val summary = backupState.localSummary
                val sizeKb = (summary.fileSizeBytes / 1024L).coerceAtLeast(if (summary.fileSizeBytes > 0L) 1L else 0L)
                Text(
                    "Database aktif: ${summary.tableCount} tabel • ${summary.totalRows} baris ($sizeKb KB). " +
                        "Simpan salinan file .db ke penyimpanan lokal perangkat atau pulihkan dari file backup .db.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = { backupSqliteLauncher.launch(LocalSqliteBackupManager.defaultBackupFileName()) },
                    enabled = !backupState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("backup_sqlite_local_btn")
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Backup Database SQLite ke Lokal")
                }

                FilledTonalButton(
                    onClick = {
                        restoreSqliteLauncher.launch(
                            arrayOf(
                                "application/octet-stream",
                                "application/x-sqlite3",
                                "application/vnd.sqlite3",
                                "*/*"
                            )
                        )
                    },
                    enabled = !backupState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("restore_sqlite_local_btn")
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Restore Database SQLite dari Lokal")
                }
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.ImportExport, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text(
                        "Transfer Data Master (.json)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "Ekspor atau impor data kategori, produk, customer, dan supplier dalam format JSON.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { exportLauncher.launch("kasirku_backup.json") },
                    enabled = !backupState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("export_json_btn")
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Ekspor Backup Data (.json)")
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    enabled = !backupState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_json_btn")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Impor / Pulihkan Data (.json)")
                }
            }
        }
    }

    backupState.pendingRestoreInfo?.let { info ->
        val sizeKb = (info.fileSizeBytes / 1024L).coerceAtLeast(1L)
        AlertDialog(
            onDismissRequest = { viewModel.cancelStagedSqliteRestore() },
            title = { Text("Pulihkan Database SQLite?") },
            text = {
                Text(
                    "File: ${info.fileName} ($sizeKb KB)\n" +
                        "Isi: ${info.tables.size} tabel, ${info.totalRows} total baris.\n\n" +
                        "Database lokal saat ini akan digantikan oleh file backup ini (cadangan otomatis .bak tetap dibuat) dan aplikasi akan dimuat ulang."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        viewModel.applyStagedSqliteRestore {
                            val act = context.findActivity()
                            val restartIntent = Intent(context, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            }
                            context.startActivity(restartIntent)
                            act?.finish()
                        }
                    },
                    modifier = Modifier.testTag("confirm_restore_sqlite_local_btn")
                ) { Text("Ya, Pulihkan Sekarang") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelStagedSqliteRestore() }) { Text("Batal") }
            }
        )
    }
}

private fun resolveUriDisplayName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "backup_sqlite.db"
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
