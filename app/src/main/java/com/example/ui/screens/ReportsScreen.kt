package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatSummaryCard
import com.example.ui.theme.DangerRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SuccessGreen
import com.example.ui.viewmodel.PosViewModel
import com.example.util.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LaporanHarianScreen(viewModel: PosViewModel) {
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val todayKey = remember { formatDayKey(System.currentTimeMillis()) }

    val todaySales = remember(sales, todayKey) {
        sales.filter { formatDayKey(it.timestamp) == todayKey }
    }
    val todayExpenses = remember(cashFlows, todayKey) {
        cashFlows.filter {
            formatDayKey(it.timestamp) == todayKey &&
                (it.category == "PENGELUARAN_UMUM" || it.category == "PENGELUARAN_PENGIRIMAN")
        }.sumOf { it.amount }
    }
    val totalOmzet = todaySales.sumOf { it.total }

    Column(Modifier.fillMaxSize().padding(14.dp)) {
        SectionHeader("Laporan Harian", "Ringkasan hari ini ($todayKey)")
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatSummaryCard("Omzet Hari Ini", formatRupiah(totalOmzet), Icons.Default.TrendingUp, SuccessGreen, Modifier.weight(1f))
            StatSummaryCard("Pengeluaran", formatRupiah(todayExpenses), Icons.Default.TrendingDown, DangerRed, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatSummaryCard("Jumlah Transaksi", "${todaySales.size} Nota", Icons.Default.ReceiptLong, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            StatSummaryCard("Estimasi Bersih", formatRupiah(totalOmzet - todayExpenses), Icons.Default.AccountBalanceWallet, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        SectionHeader("Daftar Transaksi Hari Ini")
        if (todaySales.isEmpty()) {
            EmptyStateView(Icons.Default.ReceiptLong, "Belum Ada Transaksi Hari Ini", "Transaksi penjualan hari ini akan tampil di sini.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(todaySales, key = { it.id }) { s ->
                    Card(
                        onClick = { viewModel.showReceiptForSale(s) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column {
                                Text("${s.invoiceNo} (${s.queueNumber})", fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily)
                                Text("${s.customerName} • ${s.paymentMethod} • ${formatDateTime(s.timestamp)}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(formatRupiah(s.total), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LaporanBulananScreen(viewModel: PosViewModel) {
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()

    val monthKey = remember { formatMonthKey(System.currentTimeMillis()) }
    val monthSales = remember(sales, monthKey) { sales.filter { formatMonthKey(it.timestamp) == monthKey } }
    val monthPurchases = remember(purchases, monthKey) { purchases.filter { formatMonthKey(it.timestamp) == monthKey } }
    val monthExpenses = remember(cashFlows, monthKey) {
        cashFlows.filter {
            formatMonthKey(it.timestamp) == monthKey &&
                (it.category == "PENGELUARAN_UMUM" || it.category == "PENGELUARAN_PENGIRIMAN")
        }.sumOf { it.amount }
    }

    val totalOmzet = monthSales.sumOf { it.total }
    val totalBeli = monthPurchases.sumOf { it.total }

    // Group by day of month for chart
    val dailyBars = remember(monthSales) {
        val grouped = monthSales.groupBy {
            SimpleDateFormat("dd", Locale.US).format(Date(it.timestamp))
        }.mapValues { entry -> entry.value.sumOf { it.total } }
        grouped.toSortedMap().entries.toList().takeLast(10).map { it.key to it.value }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Laporan Bulanan", "Periode $monthKey")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatSummaryCard("Penjualan Bulan Ini", formatRupiah(totalOmzet), Icons.Default.TrendingUp, SuccessGreen, Modifier.weight(1f))
            StatSummaryCard("Pembelian Stok", formatRupiah(totalBeli), Icons.Default.ShoppingCart, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatSummaryCard("Beban Operasional", formatRupiah(monthExpenses), Icons.Default.TrendingDown, DangerRed, Modifier.weight(1f))
            StatSummaryCard("Arus Bersih", formatRupiah(totalOmzet - totalBeli - monthExpenses), Icons.Default.Analytics, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
        }

        Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
            Column(Modifier.padding(16.dp)) {
                Text("Grafik Omzet Harian (Bulan Ini)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                if (dailyBars.isEmpty()) {
                    Text("Belum ada data penjualan bulan ini.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    SimpleBarChart(bars = dailyBars, modifier = Modifier.fillMaxWidth().height(170.dp))
                }
            }
        }
    }
}

@Composable
fun LaporanTahunanScreen(viewModel: PosViewModel) {
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val purchases by viewModel.purchases.collectAsStateWithLifecycle()
    val yearKey = remember { formatYearKey(System.currentTimeMillis()) }

    val yearSales = remember(sales, yearKey) { sales.filter { formatYearKey(it.timestamp) == yearKey } }
    val yearPurchases = remember(purchases, yearKey) { purchases.filter { formatYearKey(it.timestamp) == yearKey } }

    val monthlyBars = remember(yearSales) {
        val names = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
        val byMonth = yearSales.groupBy {
            SimpleDateFormat("MM", Locale.US).format(Date(it.timestamp)).toIntOrNull() ?: 1
        }
        (1..12).map { m ->
            val sum = byMonth[m]?.sumOf { it.total } ?: 0L
            names[m - 1] to sum
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Laporan Tahunan", "Tahun $yearKey")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatSummaryCard("Omzet Tahunan", formatRupiah(yearSales.sumOf { it.total }), Icons.Default.Assessment, SuccessGreen, Modifier.weight(1f))
            StatSummaryCard("Pembelian Tahunan", formatRupiah(yearPurchases.sumOf { it.total }), Icons.Default.LocalShipping, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
        }
        Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
            Column(Modifier.padding(16.dp)) {
                Text("Performa Penjualan 12 Bulan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                SimpleBarChart(bars = monthlyBars, modifier = Modifier.fillMaxWidth().height(180.dp))
            }
        }
    }
}

@Composable
fun LaporanSaldoScreen(viewModel: PosViewModel) {
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()
    val debtsReceivables by viewModel.debtsReceivables.collectAsStateWithLifecycle()

    val totalCash = cashboxes.sumOf { it.balance }
    val totalPiutang = debtsReceivables.filter { it.type == "PIUTANG" }.sumOf { (it.totalAmount - it.paidAmount).coerceAtLeast(0L) }
    val totalHutang = debtsReceivables.filter { it.type == "HUTANG" }.sumOf { (it.totalAmount - it.paidAmount).coerceAtLeast(0L) }
    val netPosition = totalCash + totalPiutang - totalHutang

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Laporan Saldo & Posisi Kas", "Rekap seluruh kas, piutang, dan hutang")
        StatSummaryCard("Posisi Kekayaan Kas Bersih", formatRupiah(netPosition), Icons.Default.AccountBalance, MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatSummaryCard("Total Piutang (+)", formatRupiah(totalPiutang), Icons.Default.CallReceived, SuccessGreen, Modifier.weight(1f))
            StatSummaryCard("Total Hutang (-)", formatRupiah(totalHutang), Icons.Default.CallMade, DangerRed, Modifier.weight(1f))
        }
        SectionHeader("Rincian Saldo Cashbox")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cashboxes, key = { it.id }) { box ->
                Card(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column {
                            Text(box.name, fontWeight = FontWeight.Bold)
                            Text("${box.type} • ${box.accountNumber}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(formatRupiah(box.balance), fontWeight = FontWeight.Bold, fontFamily = JetBrainsMonoFamily, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
fun UploadLaporanScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val sales by viewModel.sales.collectAsStateWithLifecycle()
    val cashFlows by viewModel.cashFlows.collectAsStateWithLifecycle()
    val cashboxes by viewModel.cashboxes.collectAsStateWithLifecycle()

    val csvReport = remember(sales, cashFlows, cashboxes) {
        buildString {
            appendLine("LAPORAN PENJUALAN KASIRKU POS")
            appendLine("No Nota,Antrian,Tanggal,Pelanggan,Metode,Total,Status")
            sales.forEach { s ->
                appendLine("${s.invoiceNo},${s.queueNumber},${formatDateTime(s.timestamp)},\"${s.customerName}\",${s.paymentMethod},${s.total},${s.status}")
            }
            appendLine()
            appendLine("SALDO CASHBOX")
            appendLine("Nama,Tipe,Saldo")
            cashboxes.forEach { b ->
                appendLine("\"${b.name}\",${b.type},${b.balance}")
            }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(csvReport.toByteArray(Charsets.UTF_8)) }
                viewModel.emitMessage("Laporan CSV berhasil disimpan")
            }.onFailure {
                viewModel.emitMessage("Gagal menyimpan: ${it.message}")
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader("Upload & Ekspor Laporan", "Kirim laporan penjualan dan keuangan ke Drive, Email, atau simpan ke perangkat")
        Card(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ringkasan Siap Upload", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Total Nota Penjualan: ${sales.size}")
                Text("Total Mutasi Arus Uang: ${cashFlows.size}")
                Text("Total Akun Cashbox: ${cashboxes.size}")

                Button(
                    onClick = {
                        val fileName = "laporan_kasirku_${formatDayKey(System.currentTimeMillis())}.csv"
                        ReceiptShareHelper.shareReportFile(context, fileName, "text/csv", csvReport)
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Upload / Kirim Laporan (Drive / WA / Email)")
                }

                OutlinedButton(
                    onClick = {
                        saveCsvLauncher.launch("laporan_kasirku_${formatDayKey(System.currentTimeMillis())}.csv")
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Simpan File CSV ke Penyimpanan")
                }
            }
        }
    }
}

@Composable
private fun SimpleBarChart(bars: List<Pair<String, Long>>, modifier: Modifier = Modifier) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val maxVal = (bars.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1L)

    Column(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val count = bars.size.coerceAtLeast(1)
            val slotW = size.width / count
            val barW = (slotW * 0.56f).coerceAtLeast(8f)
            bars.forEachIndexed { idx, (_, value) ->
                val ratio = value.toFloat() / maxVal.toFloat()
                val barH = (size.height * ratio).coerceAtLeast(if (value > 0) 6f else 2f)
                val x = idx * slotW + (slotW - barW) / 2f
                drawRect(
                    color = trackColor,
                    topLeft = Offset(x, 0f),
                    size = Size(barW, size.height)
                )
                drawRect(
                    color = primaryColor,
                    topLeft = Offset(x, size.height - barH),
                    size = Size(barW, barH)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            bars.forEach { (label, _) ->
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
