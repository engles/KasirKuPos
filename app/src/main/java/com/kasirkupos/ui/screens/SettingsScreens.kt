package com.kasirkupos.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.components.StoreLogoAvatar
import com.kasirkupos.ui.viewmodel.PosViewModel
import com.kasirkupos.util.BluetoothPrinterManager
import com.kasirkupos.util.ReceiptPdfHelper
import com.kasirkupos.util.ReceiptShareHelper
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun PengaturanTokoScreen(viewModel: PosViewModel) {
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var storeName by remember(settings) { mutableStateOf(settings.storeName) }
    var tagline by remember(settings) { mutableStateOf(settings.tagline) }
    var phone by remember(settings) { mutableStateOf(settings.phone) }
    var email by remember(settings) { mutableStateOf(settings.email) }
    var taxText by remember(settings) { mutableStateOf(settings.taxPercent.toString()) }
    var queuePrefix by remember(settings) { mutableStateOf(settings.queuePrefix) }
    var autoResetQueue by remember(settings) { mutableStateOf(settings.autoResetQueueDaily) }
    var footerText by remember(settings) { mutableStateOf(settings.receiptFooter) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader("Pengaturan Toko & Antrian", "Identitas usaha, pajak PPN, dan format nomor antrian")
        OutlinedTextField(value = storeName, onValueChange = { storeName = it }, label = { Text("Nama Toko") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = tagline, onValueChange = { tagline = it }, label = { Text("Tagline / Slogan") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("No. Telepon / WA Toko") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Toko") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = taxText, onValueChange = { taxText = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Pajak / PPN (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            OutlinedTextField(value = queuePrefix, onValueChange = { queuePrefix = it.take(3).uppercase() }, label = { Text("Awalan Antrian") }, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Reset Nomor Antrian Otomatis Setiap Hari")
            Switch(checked = autoResetQueue, onCheckedChange = { autoResetQueue = it })
        }
        OutlinedTextField(value = footerText, onValueChange = { footerText = it }, label = { Text("Catatan Footer Struk") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                scope.launch {
                    viewModel.repo.updateStoreSettings {
                        it.copy(
                            storeName = storeName.ifBlank { "Toko Saya" },
                            tagline = tagline,
                            phone = phone,
                            email = email,
                            taxPercent = taxText.toDoubleOrNull() ?: 0.0,
                            queuePrefix = queuePrefix.ifBlank { "A" },
                            autoResetQueueDaily = autoResetQueue,
                            receiptFooter = footerText
                        )
                    }
                    viewModel.emitMessage("Pengaturan toko disimpan")
                }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) { Text("Simpan Pengaturan Toko") }
    }
}

@Composable
fun PengaturanPasswordScreen(viewModel: PosViewModel) {
    val currentOp by viewModel.currentOperator.collectAsStateWithLifecycle()
    val autoLoginEnabled by viewModel.autoLoginEnabled.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader("Pengaturan Password / PIN", "Ubah PIN operator aktif: ${currentOp?.name ?: "-"}")
        Card(
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto Login", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Masuk otomatis ke operator terakhir saat aplikasi dibuka",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoLoginEnabled,
                    onCheckedChange = { checked ->
                        viewModel.setAutoLoginEnabled(checked)
                        viewModel.emitMessage(if (checked) "Auto Login diaktifkan" else "Auto Login dinonaktifkan")
                    },
                    modifier = Modifier.testTag("settings_autologin_switch")
                )
            }
        }
        OutlinedTextField(value = oldPin, onValueChange = { oldPin = it }, label = { Text("PIN Lama") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = newPin, onValueChange = { newPin = it }, label = { Text("PIN Baru") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = confirmPin, onValueChange = { confirmPin = it }, label = { Text("Konfirmasi PIN Baru") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                val op = currentOp ?: return@Button
                when {
                    oldPin != op.pin -> viewModel.emitMessage("PIN lama tidak sesuai")
                    newPin.length < 4 -> viewModel.emitMessage("PIN baru minimal 4 karakter")
                    newPin != confirmPin -> viewModel.emitMessage("Konfirmasi PIN tidak cocok")
                    else -> scope.launch {
                        viewModel.repo.updateOperatorPin(op.id, newPin)
                        oldPin = ""; newPin = ""; confirmPin = ""
                        viewModel.emitMessage("PIN berhasil diperbarui")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) { Text("Ubah Password / PIN") }
    }
}

@Composable
fun PengaturanLogoScreen(viewModel: PosViewModel, isReceiptLogo: Boolean) {
    val context = LocalContext.current
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val currentPath = if (isReceiptLogo) settings.receiptLogoPath else settings.storeLogoPath
    val title = if (isReceiptLogo) "Pengaturan Logo Struk" else "Pengaturan Logo Toko"
    val subtitle = if (isReceiptLogo) "Logo yang dicetak di bagian atas struk thermal & nota" else "Logo identitas toko pada layar login & menu"

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val targetName = if (isReceiptLogo) "receipt_logo.png" else "store_logo.png"
            val savedPath = ReceiptShareHelper.copyUriToInternalFile(context, uri, targetName)
            if (savedPath != null) {
                scope.launch {
                    viewModel.repo.updateStoreSettings {
                        if (isReceiptLogo) it.copy(receiptLogoPath = savedPath) else it.copy(storeLogoPath = savedPath)
                    }
                    viewModel.emitMessage("Logo berhasil diperbarui")
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionHeader(title, subtitle)
        if (isReceiptLogo) {
            if (currentPath.isNotBlank() && File(currentPath).exists()) {
                Image(
                    painter = rememberAsyncImagePainter(File(currentPath)),
                    contentDescription = "Logo Struk",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(160.dp).clip(RoundedCornerShape(16.dp))
                )
            } else {
                StoreLogoAvatar(logoPath = "", sizeDp = 120)
            }
        } else {
            StoreLogoAvatar(logoPath = currentPath, sizeDp = 140)
        }

        Button(
            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Icon(Icons.Default.PhotoLibrary, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Pilih Gambar dari Galeri")
        }

        if (currentPath.isNotBlank()) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        viewModel.repo.updateStoreSettings {
                            if (isReceiptLogo) it.copy(receiptLogoPath = "") else it.copy(storeLogoPath = "")
                        }
                        viewModel.emitMessage("Logo dikembalikan ke default")
                    }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("Hapus / Gunakan Default") }
        }
    }
}

@Composable
fun PengaturanPrinterScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val pairedPrinters by viewModel.pairedPrinters.collectAsStateWithLifecycle()
    val isPrinting by viewModel.isPrinting.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var hasBtPermission by remember { mutableStateOf(BluetoothPrinterManager.hasBluetoothPermission(context)) }
    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasBtPermission = grants.values.all { it }
        if (hasBtPermission) {
            viewModel.refreshPairedPrinters()
        }
    }

    LaunchedEffect(hasBtPermission) {
        if (hasBtPermission) viewModel.refreshPairedPrinters()
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Pengaturan Printer Bluetooth", "Hubungkan printer thermal ESC/POS 58mm / 80mm")

        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Printer Aktif: ${settings.printerName.ifBlank { "Belum dipilih" }}",
                    fontWeight = FontWeight.Bold
                )
                if (settings.printerAddress.isNotBlank()) {
                    Text("MAC Address: ${settings.printerAddress}", style = MaterialTheme.typography.bodySmall)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.paperWidthMm == 58,
                        onClick = { scope.launch { viewModel.repo.updateStoreSettings { it.copy(paperWidthMm = 58) } } },
                        label = { Text("Kertas 58mm") }
                    )
                    FilterChip(
                        selected = settings.paperWidthMm == 80,
                        onClick = { scope.launch { viewModel.repo.updateStoreSettings { it.copy(paperWidthMm = 80) } } },
                        label = { Text("Kertas 80mm") }
                    )
                }

                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Cetak Otomatis Setelah Bayar")
                    Switch(
                        checked = settings.autoPrintReceipt,
                        onCheckedChange = { checked ->
                            scope.launch { viewModel.repo.updateStoreSettings { it.copy(autoPrintReceipt = checked) } }
                        }
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.testPrintBluetooth() },
                        enabled = !isPrinting && settings.printerAddress.isNotBlank(),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("test_print_btn")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Tes Cetak")
                    }
                    OutlinedButton(
                        onClick = {
                            if (hasBtPermission) {
                                viewModel.refreshPairedPrinters()
                            } else {
                                val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
                                } else {
                                    arrayOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN)
                                }
                                btPermissionLauncher.launch(perms)
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.BluetoothSearching, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasBtPermission) "Scan Ulang" else "Izin Bluetooth")
                    }
                }

                FilledTonalButton(
                    onClick = { ReceiptPdfHelper.printTestPdf(context, settings) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("test_print_pdf_btn")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Tes Cetak Nota PDF (${settings.paperWidthMm}mm)")
                }
            }
        }

        Text("Daftar Perangkat Bluetooth Terpasang (Paired):", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (!hasBtPermission) {
            Text("Berikan izin Bluetooth untuk menampilkan daftar printer yang sudah dipasangkan di Setelan Android.", style = MaterialTheme.typography.bodySmall)
        } else if (pairedPrinters.isEmpty()) {
            Text("Tidak ada perangkat Bluetooth terpasang. Pasangkan printer thermal Anda di Setelan Bluetooth Android lalu tekan Scan Ulang.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(pairedPrinters, key = { it.address }) { dev ->
                    val isSelected = settings.printerAddress == dev.address
                    Card(
                        onClick = {
                            scope.launch {
                                viewModel.repo.updateStoreSettings {
                                    it.copy(printerName = dev.name, printerAddress = dev.address)
                                }
                                viewModel.emitMessage("Printer dipilih: ${dev.name}")
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column {
                                Text(dev.name, fontWeight = FontWeight.Bold)
                                Text(dev.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isSelected) Icon(Icons.Default.CheckCircle, contentDescription = "Terpilih", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
