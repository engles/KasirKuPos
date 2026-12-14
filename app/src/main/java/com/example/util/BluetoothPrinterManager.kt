package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.local.SaleEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.StoreSettingsEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class BluetoothPrinterDevice(
    val name: String,
    val address: String
)

object BluetoothPrinterManager {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun hasBluetoothPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothAvailable(context: Context): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter != null
    }

    fun isBluetoothEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter?.isEnabled == true
    }

    @SuppressLint("MissingPermission")
    fun getPairedDevices(context: Context): List<BluetoothPrinterDevice> {
        if (!hasBluetoothPermission(context)) return emptyList()
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter = manager?.adapter ?: return emptyList()
        return adapter.bondedDevices.orEmpty()
            .map { device ->
                BluetoothPrinterDevice(
                    name = device.name ?: "Perangkat Bluetooth",
                    address = device.address
                )
            }
            .sortedBy { it.name }
    }

    @SuppressLint("MissingPermission")
    suspend fun printBytes(context: Context, address: String, payload: ByteArray): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (address.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Printer Bluetooth belum dipilih di Pengaturan Printer"))
            }
            if (!hasBluetoothPermission(context)) {
                return@withContext Result.failure(SecurityException("Izin Bluetooth belum diberikan"))
            }
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = manager?.adapter
                ?: return@withContext Result.failure(IllegalStateException("Perangkat ini tidak mendukung Bluetooth"))
            if (!adapter.isEnabled) {
                return@withContext Result.failure(IllegalStateException("Bluetooth dalam kondisi mati"))
            }
            val device: BluetoothDevice = adapter.getRemoteDevice(address)
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            try {
                runCatching { adapter.cancelDiscovery() }
                socket.connect()
                val out = socket.outputStream
                out.write(payload)
                out.flush()
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { socket.close() }
            }
        }

    fun buildEscPosReceipt(
        settings: StoreSettingsEntity,
        sale: SaleEntity,
        items: List<SaleItemEntity>
    ): ByteArray {
        val width = if (settings.paperWidthMm >= 80) 48 else 32
        val out = ByteArrayOutputStream()

        fun cmd(vararg bytes: Int) {
            bytes.forEach { out.write(it) }
        }

        fun textLine(line: String) {
            out.write((line + "\n").toByteArray(Charsets.UTF_8))
        }

        fun twoCol(left: String, right: String): String {
            val l = left.take(width - right.length - 1)
            val spaces = (width - l.length - right.length).coerceAtLeast(1)
            return l + " ".repeat(spaces) + right
        }

        // Init printer
        cmd(0x1B, 0x40)

        // Optional receipt logo bitmap
        if (settings.receiptLogoPath.isNotBlank()) {
            val logoFile = File(settings.receiptLogoPath)
            if (logoFile.exists()) {
                BitmapFactory.decodeFile(logoFile.absolutePath)?.let { bmp ->
                    cmd(0x1B, 0x61, 0x01) // center
                    out.write(bitmapToEscPosRaster(bmp, if (width >= 48) 384 else 240))
                    textLine("")
                }
            }
        }

        // Store header
        cmd(0x1B, 0x61, 0x01) // center
        cmd(0x1B, 0x45, 0x01) // bold
        textLine(settings.storeName.uppercase())
        cmd(0x1B, 0x45, 0x00)
        if (settings.address.isNotBlank()) textLine(settings.address)
        if (settings.city.isNotBlank()) textLine(settings.city)
        if (settings.phone.isNotBlank()) textLine("Telp: ${settings.phone}")
        textLine("-".repeat(width))

        // Queue Number highlight
        cmd(0x1D, 0x21, 0x11) // double width & height
        textLine("ANTRIAN: ${sale.queueNumber}")
        cmd(0x1D, 0x21, 0x00) // normal
        textLine("-".repeat(width))

        // Metadata left align
        cmd(0x1B, 0x61, 0x00)
        textLine(twoCol("No:", sale.invoiceNo))
        textLine(twoCol("Tgl:", formatDateTime(sale.timestamp)))
        textLine(twoCol("Kasir:", sale.operatorName))
        textLine(twoCol("Plg:", sale.customerName))
        textLine("-".repeat(width))

        // Items
        items.forEach { item ->
            textLine(item.productName.take(width))
            val qtyPrice = "${item.qty} x ${formatRupiah(item.unitPrice)}"
            val sub = formatRupiah(item.subtotal)
            textLine(twoCol(qtyPrice, sub))
        }
        textLine("-".repeat(width))

        // Totals
        textLine(twoCol("Subtotal", formatRupiah(sale.subtotal)))
        if (sale.discountAmount > 0L) {
            textLine(twoCol("Diskon", "-${formatRupiah(sale.discountAmount)}"))
        }
        if (sale.taxAmount > 0L) {
            textLine(twoCol("Pajak", formatRupiah(sale.taxAmount)))
        }
        cmd(0x1B, 0x45, 0x01)
        textLine(twoCol("TOTAL", formatRupiah(sale.total)))
        cmd(0x1B, 0x45, 0x00)
        textLine(twoCol("Bayar (${sale.paymentMethod})", formatRupiah(sale.paidAmount)))
        textLine(twoCol("Kembali", formatRupiah(sale.changeAmount)))
        textLine("-".repeat(width))

        // Optional signature
        if (settings.signaturePath.isNotBlank()) {
            val sigFile = File(settings.signaturePath)
            if (sigFile.exists()) {
                BitmapFactory.decodeFile(sigFile.absolutePath)?.let { bmp ->
                    cmd(0x1B, 0x61, 0x01)
                    out.write(bitmapToEscPosRaster(bmp, 180))
                }
            }
        }

        // Footer
        cmd(0x1B, 0x61, 0x01)
        if (settings.receiptFooter.isNotBlank()) {
            settings.receiptFooter.lines().forEach { textLine(it) }
        }
        textLine("")
        textLine("")
        cmd(0x1D, 0x56, 0x42, 0x00) // feed and cut
        return out.toByteArray()
    }

    fun buildEscPosTestPrint(settings: StoreSettingsEntity): ByteArray {
        val width = if (settings.paperWidthMm >= 80) 48 else 32
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1B, 0x40, 0x1B, 0x61, 0x01, 0x1B, 0x45, 0x01))
        out.write("${settings.storeName}\n".toByteArray())
        out.write(byteArrayOf(0x1B, 0x45, 0x00))
        out.write("TES CETAK PRINTER BLUETOOTH\n".toByteArray())
        out.write(("${"-".repeat(width)}\n").toByteArray())
        out.write("Lebar Kertas: ${settings.paperWidthMm} mm\n".toByteArray())
        out.write("Status: Koneksi ESC/POS OK!\n".toByteArray())
        out.write(("${"-".repeat(width)}\n\n\n").toByteArray())
        out.write(byteArrayOf(0x1D, 0x56, 0x42, 0x00))
        return out.toByteArray()
    }

    private fun bitmapToEscPosRaster(source: Bitmap, maxWidthPx: Int): ByteArray {
        val targetWidth = ((source.width.coerceAtMost(maxWidthPx) + 7) / 8) * 8
        val ratio = targetWidth.toFloat() / source.width.toFloat().coerceAtLeast(1f)
        val targetHeight = (source.height * ratio).toInt().coerceAtLeast(8)
        val scaled = Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)

        val bytesPerRow = targetWidth / 8
        val out = ByteArrayOutputStream()
        // GS v 0 m xL xH yL yH
        out.write(0x1D)
        out.write(0x76)
        out.write(0x30)
        out.write(0x00)
        out.write(bytesPerRow and 0xFF)
        out.write((bytesPerRow shr 8) and 0xFF)
        out.write(targetHeight and 0xFF)
        out.write((targetHeight shr 8) and 0xFF)

        for (y in 0 until targetHeight) {
            for (bx in 0 until bytesPerRow) {
                var slice = 0
                for (bit in 0 until 8) {
                    val x = bx * 8 + bit
                    val pixel = scaled.getPixel(x, y)
                    val a = (pixel shr 24) and 0xFF
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    val lum = (0.299 * r + 0.587 * g + 0.114 * b)
                    if (a > 128 && lum < 160) {
                        slice = slice or (1 shl (7 - bit))
                    }
                }
                out.write(slice)
            }
        }
        return out.toByteArray()
    }
}
