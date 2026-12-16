package com.kasirkupos.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kasirkupos.R
import com.kasirkupos.data.local.StoreSettingsEntity
import com.kasirkupos.ui.theme.JetBrainsMonoFamily
import com.kasirkupos.ui.viewmodel.ReceiptPreviewState
import com.kasirkupos.util.ReceiptPdfHelper
import com.kasirkupos.util.ReceiptShareHelper
import com.kasirkupos.util.formatDateTime
import com.kasirkupos.util.formatReceiptFooterTimestamp
import com.kasirkupos.util.formatRupiah
import java.io.File

@Composable
fun SectionHeader(title: String, subtitle: String? = null, action: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        action?.invoke()
    }
}

@Composable
fun StatSummaryCard(
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = title, tint = accentColor, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun StoreLogoAvatar(logoPath: String, sizeDp: Int = 44) {
    val bitmap = remember(logoPath) {
        if (logoPath.isNotBlank() && File(logoPath).exists()) {
            BitmapFactory.decodeFile(logoPath)?.asImageBitmap()
        } else null
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Logo Toko",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
        )
    } else {
        Image(
            painter = painterResource(id = R.drawable.img_default_store_logo),
            contentDescription = "Logo Toko Default",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
        )
    }
}

@Composable
fun ReceiptPreviewDialog(
    preview: ReceiptPreviewState,
    settings: StoreSettingsEntity,
    isPrinting: Boolean,
    onDismiss: () -> Unit,
    onPrintBluetooth: () -> Unit
) {
    val context = LocalContext.current
    val sale = preview.sale
    var targetPhone by remember(sale.id) { mutableStateOf(sale.customerPhone) }
    val receiptText = remember(preview, settings) {
        ReceiptShareHelper.formatReceiptText(settings, sale, preview.items)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(22.dp)),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Nota Transaksi",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_receipt_btn")) {
                        Icon(Icons.Default.Close, contentDescription = "Tutup", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }

                // Paper receipt body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(0xFFFFFDF7),
                        contentColor = Color(0xFF1A1A1A),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFD6D3CD))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Receipt Logo if set
                            if (settings.receiptLogoPath.isNotBlank() && File(settings.receiptLogoPath).exists()) {
                                val bmp = remember(settings.receiptLogoPath) {
                                    BitmapFactory.decodeFile(settings.receiptLogoPath)?.asImageBitmap()
                                }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = "Logo Struk",
                                        modifier = Modifier
                                            .height(54.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                        contentScale = ContentScale.Fit
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                            }

                            Text(
                                settings.storeName.uppercase(),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            if (settings.tagline.isNotBlank()) {
                                Text(
                                    settings.tagline,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    textAlign = TextAlign.Center
                                )
                            }
                            if (settings.address.isNotBlank()) {
                                Text(
                                    "${settings.address}, ${settings.city}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    textAlign = TextAlign.Center
                                )
                            }
                            if (settings.phone.isNotBlank()) {
                                Text(
                                    "Telp: ${settings.phone}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily)
                                )
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color(0xFFCCCCCC))

                            ReceiptRow("No. Nota", sale.invoiceNo)
                            ReceiptRow("Tanggal", formatDateTime(sale.timestamp))
                            ReceiptRow("Kasir", sale.operatorName)
                            ReceiptRow("Pelanggan", sale.customerName)

                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color(0xFFCCCCCC))

                            preview.items.forEach { item ->
                                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                    Text(
                                        item.productName,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    ReceiptRow(
                                        "  ${item.qty} x ${formatRupiah(item.unitPrice)}",
                                        formatRupiah(item.subtotal)
                                    )
                                }
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color(0xFFCCCCCC))

                            ReceiptRow("Subtotal", formatRupiah(sale.subtotal))
                            if (sale.discountAmount > 0L) {
                                ReceiptRow("Diskon", "-${formatRupiah(sale.discountAmount)}")
                            }
                            if (sale.taxAmount > 0L) {
                                ReceiptRow("Pajak", formatRupiah(sale.taxAmount))
                            }
                            Spacer(Modifier.height(4.dp))
                            ReceiptRow("TOTAL", formatRupiah(sale.total), bold = true)
                            ReceiptRow("Bayar (${sale.paymentMethod})", formatRupiah(sale.paidAmount))
                            ReceiptRow("Kembali", formatRupiah(sale.changeAmount))

                            if (settings.signaturePath.isNotBlank() && File(settings.signaturePath).exists()) {
                                val sigBmp = remember(settings.signaturePath) {
                                    BitmapFactory.decodeFile(settings.signaturePath)?.asImageBitmap()
                                }
                                if (sigBmp != null) {
                                    Spacer(Modifier.height(10.dp))
                                    Image(
                                        bitmap = sigBmp,
                                        contentDescription = "Tanda Tangan",
                                        modifier = Modifier.height(44.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color(0xFFCCCCCC))
                            if (settings.receiptFooter.isNotBlank()) {
                                Text(
                                    settings.receiptFooter,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            Text(
                                formatReceiptFooterTimestamp(sale.timestamp),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = Color(0xFF555555),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = targetPhone,
                        onValueChange = { targetPhone = it },
                        label = { Text("No. HP / WhatsApp Tujuan (Opsional)") },
                        placeholder = { Text("Contoh: 081234567890") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("receipt_phone_input")
                    )
                }

                // Bottom Action Buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPrintBluetooth,
                        enabled = !isPrinting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("print_bluetooth_btn")
                    ) {
                        if (isPrinting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Mencetak ke Bluetooth...")
                        } else {
                            Icon(Icons.Default.Print, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (settings.printerName.isNotBlank()) "Cetak Struk (${settings.printerName})"
                                else "Cetak Struk Bluetooth"
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { ReceiptPdfHelper.printReceiptPdf(context, settings, sale, preview.items) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("print_pdf_btn")
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cetak PDF")
                        }
                        FilledTonalButton(
                            onClick = { ReceiptPdfHelper.shareReceiptPdf(context, settings, sale, preview.items) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("share_pdf_btn")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Bagikan PDF")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { ReceiptShareHelper.sendToWhatsApp(context, targetPhone, receiptText) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("send_whatsapp_btn"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color(0xFFDCFCE7),
                                contentColor = Color(0xFF166534)
                            )
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("WhatsApp")
                        }
                        FilledTonalButton(
                            onClick = { ReceiptPdfHelper.shareReceiptImage(context, settings, sale, preview.items) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("share_image_btn")
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Bagikan Gambar")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptRow(left: String, right: String, bold: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            left,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        Text(
            right,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.End
        )
    }
}
