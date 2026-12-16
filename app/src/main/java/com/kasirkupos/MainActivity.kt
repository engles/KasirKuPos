package com.kasirkupos

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kasirkupos.ui.components.ReceiptPreviewDialog
import com.kasirkupos.ui.components.StoreLogoAvatar
import com.kasirkupos.ui.navigation.AppScreen
import com.kasirkupos.ui.navigation.MenuGroup
import com.kasirkupos.ui.navigation.RoleMenuDefaults
import com.kasirkupos.ui.screens.*
import com.kasirkupos.ui.theme.KasirKuTheme
import com.kasirkupos.ui.viewmodel.PosViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: PosViewModel = viewModel()
            val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
            val operators by viewModel.operators.collectAsStateWithLifecycle()
            val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()
            val isInitialized by viewModel.isInitialized.collectAsStateWithLifecycle()
            val receiptPreview by viewModel.receiptPreview.collectAsStateWithLifecycle()
            val isPrinting by viewModel.isPrinting.collectAsStateWithLifecycle()

            val snackbarHostState = remember { SnackbarHostState() }
            LaunchedEffect(Unit) {
                viewModel.snackbarMessage.collect { msg ->
                    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                }
            }
            LaunchedEffect(Unit) {
                viewModel.restartAppRequired.collect {
                    val restartIntent = Intent(this@MainActivity, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                    startActivity(restartIntent)
                    finish()
                }
            }

            KasirKuTheme(themeMode = settings.themeMode) {
                if (!isInitialized) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (currentOperator == null) {
                    LoginScreen(
                        settings = settings,
                        operators = operators,
                        onLogin = { u, p, cb -> viewModel.login(u, p, cb) }
                    )
                } else {
                    KasirMainShell(
                        viewModel = viewModel,
                        snackbarHostState = snackbarHostState
                    )
                }

                receiptPreview?.let { preview ->
                    ReceiptPreviewDialog(
                        preview = preview,
                        settings = settings,
                        isPrinting = isPrinting,
                        onDismiss = { viewModel.dismissReceiptPreview() },
                        onPrintBluetooth = { viewModel.printReceipt(preview.sale, preview.items) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KasirMainShell(
    viewModel: PosViewModel,
    snackbarHostState: SnackbarHostState
) {
    val settings by viewModel.storeSettings.collectAsStateWithLifecycle()
    val currentOperator by viewModel.currentOperator.collectAsStateWithLifecycle()

    var currentScreen by remember { mutableStateOf(AppScreen.PENJUALAN) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        drawerState.snapTo(DrawerValue.Closed)
    }

    LaunchedEffect(currentScreen) {
        if (drawerState.currentValue != DrawerValue.Closed || drawerState.targetValue != DrawerValue.Closed) {
            drawerState.snapTo(DrawerValue.Closed)
        }
    }

    BackHandler(enabled = drawerState.isOpen || currentScreen != AppScreen.PENJUALAN) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            currentScreen = AppScreen.PENJUALAN
        }
    }

    val activeRole = currentOperator?.role ?: "KASIR"
    val enabledKeys = remember(activeRole, settings) {
        RoleMenuDefaults.resolveEnabledKeys(activeRole, settings)
    }

    LaunchedEffect(activeRole, enabledKeys) {
        if (!enabledKeys.contains(currentScreen.menuKey)) {
            currentScreen = AppScreen.PENJUALAN
        }
    }

    val isDrawerVisiblyClosed = drawerState.currentValue == DrawerValue.Closed &&
        drawerState.targetValue == DrawerValue.Closed &&
        !drawerState.isAnimationRunning

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .graphicsLayer {
                        alpha = if (isDrawerVisiblyClosed) 0f else 1f
                    }
            ) {
                // Store Identity Header
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StoreLogoAvatar(logoPath = settings.storeLogoPath, sizeDp = 48)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                settings.storeName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${currentOperator?.name ?: "Operator"} (${currentOperator?.role ?: "-"})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    MenuGroup.entries.forEach { group ->
                        val itemsInGroup = AppScreen.entries.filter { screen ->
                            screen.group == group && enabledKeys.contains(screen.menuKey)
                        }
                        if (itemsInGroup.isNotEmpty()) {
                            item(key = "hdr_${group.name}") {
                                Text(
                                    group.title.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp)
                                )
                            }
                            items(itemsInGroup, key = { it.route }) { screen ->
                                NavigationDrawerItem(
                                    label = { Text(screen.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    icon = { Icon(iconForScreen(screen), contentDescription = null) },
                                    selected = currentScreen == screen,
                                    onClick = {
                                        scope.launch {
                                            try {
                                                drawerState.close()
                                            } finally {
                                                if (drawerState.currentValue != DrawerValue.Closed) {
                                                    drawerState.snapTo(DrawerValue.Closed)
                                                }
                                                currentScreen = screen
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .height(46.dp)
                                        .testTag("drawer_item_${screen.route}")
                                )
                            }
                        }
                    }

                    item(key = "logout_divider") {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    }
                    item(key = "logout_btn") {
                        NavigationDrawerItem(
                            label = { Text("Logout", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) },
                            icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Logout", tint = MaterialTheme.colorScheme.error) },
                            selected = false,
                            onClick = {
                                scope.launch {
                                    try {
                                        drawerState.close()
                                    } finally {
                                        if (drawerState.currentValue != DrawerValue.Closed) {
                                            drawerState.snapTo(DrawerValue.Closed)
                                        }
                                        viewModel.logout()
                                    }
                                }
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("drawer_logout_btn")
                        )
                    }
                }
            }
        }
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                currentScreen.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                settings.storeName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.testTag("open_drawer_btn")
                        ) {
                            Icon(Icons.Default.Menu, contentDescription = "Buka Menu")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { currentScreen = AppScreen.PENGATURAN_PRINTER },
                            modifier = Modifier.testTag("topbar_printer_btn")
                        ) {
                            Icon(
                                Icons.Default.Print,
                                contentDescription = "Pengaturan Printer",
                                tint = if (settings.printerAddress.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            },
            bottomBar = {
                val quickTabs = listOf(
                    Triple(AppScreen.PENJUALAN, "Kasir", Icons.Default.PointOfSale),
                    Triple(AppScreen.DATA_PRODUK, "Produk", Icons.Default.Inventory2),
                    Triple(AppScreen.CASHBOX, "Keuangan", Icons.Default.AccountBalanceWallet),
                    Triple(AppScreen.LAPORAN_HARIAN, "Laporan", Icons.Default.Assessment)
                ).filter { (screen, _, _) -> enabledKeys.contains(screen.menuKey) }

                if (quickTabs.size > 1) {
                    NavigationBar {
                        quickTabs.forEach { (screen, label, icon) ->
                            NavigationBarItem(
                                selected = currentScreen == screen,
                                onClick = { currentScreen = screen },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("bottom_tab_${screen.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentScreen) {
                    // Transaksi Produk
                    AppScreen.PENJUALAN -> PosSalesScreen(viewModel)
                    AppScreen.RETUR_PENJUALAN -> ReturPenjualanScreen(viewModel)
                    AppScreen.PEMBELIAN -> PembelianScreen(viewModel)
                    AppScreen.RETUR_PEMBELIAN -> ReturPembelianScreen(viewModel)

                    // Transaksi Keuangan
                    AppScreen.PENGELUARAN_UMUM -> CashTransactionFormScreen(
                        viewModel = viewModel,
                        title = "Pengeluaran Umum",
                        subtitle = "Biaya listrik, sewa, gaji, perlengkapan toko",
                        categoryKey = "PENGELUARAN_UMUM",
                        isIncome = false
                    )
                    AppScreen.PENGELUARAN_PENGIRIMAN -> CashTransactionFormScreen(
                        viewModel = viewModel,
                        title = "Pengeluaran Pengiriman",
                        subtitle = "Ongkos kirim, kurir, dan ekspedisi",
                        categoryKey = "PENGELUARAN_PENGIRIMAN",
                        isIncome = false
                    )
                    AppScreen.PEMASUKAN_LAIN -> CashTransactionFormScreen(
                        viewModel = viewModel,
                        title = "Pemasukan Lain-lain",
                        subtitle = "Pendapatan di luar transaksi penjualan utama",
                        categoryKey = "PEMASUKAN_LAIN",
                        isIncome = true
                    )
                    AppScreen.HUTANG -> DebtReceivableScreen(viewModel, type = "HUTANG")
                    AppScreen.PIUTANG -> DebtReceivableScreen(viewModel, type = "PIUTANG")

                    // Produk
                    AppScreen.KATEGORI_PRODUK -> KategoriProdukScreen(viewModel)
                    AppScreen.DATA_PRODUK -> DataProdukScreen(viewModel)
                    AppScreen.DATA_STOK -> DataStokScreen(viewModel)
                    AppScreen.PAKET_DISKON -> PaketDiskonScreen(viewModel)
                    AppScreen.LEVEL_HARGA -> LevelHargaScreen(viewModel)

                    // Kontak & User
                    AppScreen.DATA_CUSTOMER -> DataCustomerScreen(viewModel)
                    AppScreen.DATA_SUPPLIER -> DataSupplierScreen(viewModel)
                    AppScreen.OPERATOR -> OperatorScreen(viewModel)

                    // Keuangan
                    AppScreen.CASHBOX -> CashboxScreen(viewModel)
                    AppScreen.ARUS_UANG -> ArusUangScreen(viewModel)
                    AppScreen.PENAMBAHAN_SALDO -> CashTransactionFormScreen(
                        viewModel = viewModel,
                        title = "Penambahan Saldo",
                        subtitle = "Tambah modal atau setoran masuk ke Cashbox",
                        categoryKey = "TAMBAH_SALDO",
                        isIncome = true
                    )
                    AppScreen.PENGURANGAN_SALDO -> CashTransactionFormScreen(
                        viewModel = viewModel,
                        title = "Pengurangan Saldo",
                        subtitle = "Tarik tunai / prive dari Cashbox",
                        categoryKey = "KURANG_SALDO",
                        isIncome = false
                    )
                    AppScreen.PEMINDAHAN_SALDO -> PemindahanSaldoScreen(viewModel)

                    // Laporan Umum
                    AppScreen.LAPORAN_HARIAN -> LaporanHarianScreen(viewModel)
                    AppScreen.LAPORAN_BULANAN -> LaporanBulananScreen(viewModel)
                    AppScreen.LAPORAN_TAHUNAN -> LaporanTahunanScreen(viewModel)
                    AppScreen.LAPORAN_SALDO -> LaporanSaldoScreen(viewModel)
                    AppScreen.UPLOAD_LAPORAN -> UploadLaporanScreen(viewModel)

                    // Pengaturan
                    AppScreen.PENGATURAN_TOKO -> PengaturanTokoScreen(viewModel)
                    AppScreen.PENGATURAN_PASSWORD -> PengaturanPasswordScreen(viewModel)
                    AppScreen.PENGATURAN_LOGO_TOKO -> PengaturanLogoScreen(viewModel, isReceiptLogo = false)
                    AppScreen.PENGATURAN_LOGO_STRUK -> PengaturanLogoScreen(viewModel, isReceiptLogo = true)
                    AppScreen.PENGATURAN_PRINTER -> PengaturanPrinterScreen(viewModel)
                    AppScreen.PENGATURAN_MODE -> PengaturanModeScreen(viewModel)
                    AppScreen.PENGATURAN_MENU -> PengaturanMenuScreen(viewModel)
                    AppScreen.LOKASI_TOKO -> LokasiTokoScreen(viewModel)
                    AppScreen.TANDA_TANGAN -> TandaTanganScreen(viewModel)
                    AppScreen.TERMS -> TermsScreen(viewModel)
                    AppScreen.ABOUT -> AboutScreen(viewModel)
                    AppScreen.RESET_DATA -> ResetDataScreen(viewModel)
                    AppScreen.TRANSFER_DATA -> TransferDataScreen(viewModel)
                    AppScreen.JARINGAN_LOKAL -> JaringanLokalScreen(viewModel)
                    AppScreen.DATABASE_PYTHONANYWHERE -> DatabasePythonAnywhereScreen(viewModel)
                }
            }
        }
    }
}

private fun iconForScreen(screen: AppScreen): ImageVector = when (screen) {
    AppScreen.PENJUALAN -> Icons.Default.PointOfSale
    AppScreen.RETUR_PENJUALAN -> Icons.Default.AssignmentReturn
    AppScreen.PEMBELIAN -> Icons.Default.AddShoppingCart
    AppScreen.RETUR_PEMBELIAN -> Icons.Default.KeyboardReturn
    AppScreen.PENGELUARAN_UMUM -> Icons.Default.MoneyOff
    AppScreen.PENGELUARAN_PENGIRIMAN -> Icons.Default.LocalShipping
    AppScreen.PEMASUKAN_LAIN -> Icons.Default.AttachMoney
    AppScreen.HUTANG -> Icons.Default.CallMade
    AppScreen.PIUTANG -> Icons.Default.CallReceived
    AppScreen.KATEGORI_PRODUK -> Icons.Default.Category
    AppScreen.DATA_PRODUK -> Icons.Default.Inventory2
    AppScreen.DATA_STOK -> Icons.Default.Warehouse
    AppScreen.PAKET_DISKON -> Icons.Default.LocalOffer
    AppScreen.LEVEL_HARGA -> Icons.Default.Sell
    AppScreen.DATA_CUSTOMER -> Icons.Default.People
    AppScreen.DATA_SUPPLIER -> Icons.Default.Storefront
    AppScreen.OPERATOR -> Icons.Default.Badge
    AppScreen.CASHBOX -> Icons.Default.AccountBalance
    AppScreen.ARUS_UANG -> Icons.Default.SyncAlt
    AppScreen.PENAMBAHAN_SALDO -> Icons.Default.AddCard
    AppScreen.PENGURANGAN_SALDO -> Icons.Default.RemoveCircleOutline
    AppScreen.PEMINDAHAN_SALDO -> Icons.Default.SwapHoriz
    AppScreen.LAPORAN_HARIAN -> Icons.Default.Today
    AppScreen.LAPORAN_BULANAN -> Icons.Default.DateRange
    AppScreen.LAPORAN_TAHUNAN -> Icons.Default.EventNote
    AppScreen.LAPORAN_SALDO -> Icons.Default.AccountBalanceWallet
    AppScreen.UPLOAD_LAPORAN -> Icons.Default.CloudUpload
    AppScreen.PENGATURAN_TOKO -> Icons.Default.Store
    AppScreen.PENGATURAN_PASSWORD -> Icons.Default.Lock
    AppScreen.PENGATURAN_LOGO_TOKO -> Icons.Default.Image
    AppScreen.PENGATURAN_LOGO_STRUK -> Icons.Default.Receipt
    AppScreen.PENGATURAN_PRINTER -> Icons.Default.Print
    AppScreen.PENGATURAN_MODE -> Icons.Default.DarkMode
    AppScreen.PENGATURAN_MENU -> Icons.Default.Tune
    AppScreen.LOKASI_TOKO -> Icons.Default.LocationOn
    AppScreen.TANDA_TANGAN -> Icons.Default.Draw
    AppScreen.TERMS -> Icons.Default.Description
    AppScreen.ABOUT -> Icons.Default.Info
    AppScreen.RESET_DATA -> Icons.Default.DeleteForever
    AppScreen.TRANSFER_DATA -> Icons.Default.ImportExport
    AppScreen.JARINGAN_LOKAL -> Icons.Default.Router
    AppScreen.DATABASE_PYTHONANYWHERE -> Icons.Default.Storage
}
