package com.kasirkupos.util

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

@OptIn(ExperimentalGetImage::class)
@Composable
fun BarcodeScannerDialog(
    title: String = "Scan Barcode Produk",
    onDismiss: () -> Unit,
    onBarcodeScanned: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var manualCode by remember { mutableStateOf("") }
    var alreadyScanned by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var hasFlash by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }

    val scanTransition = rememberInfiniteTransition(label = "scan_line")
    val scanProgress by scanTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_progress"
    )

    fun submitManual() {
        if (manualCode.isNotBlank()) {
            onBarcodeScanned(manualCode.trim())
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(22.dp)),
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Elegant Primary Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_scanner_btn")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Tutup scanner",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (hasPermission && cameraError == null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            color = Color.Black
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp))
                            ) {
                                val executor = remember { Executors.newSingleThreadExecutor() }
                                val scanner = remember { BarcodeScanning.getClient() }
                                var activeProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

                                DisposableEffect(Unit) {
                                    onDispose {
                                        runCatching {
                                            boundCamera?.cameraControl?.enableTorch(false)
                                            activeProvider?.unbindAll()
                                        }
                                        scanner.close()
                                        executor.shutdown()
                                    }
                                }

                                AndroidView(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(16.dp)),
                                    factory = { ctx ->
                                        // Use COMPATIBLE (TextureView) so camera preview never bleeds outside Dialog/rounded clip
                                        val previewView = PreviewView(ctx).apply {
                                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                            scaleType = PreviewView.ScaleType.FILL_CENTER
                                            clipToOutline = true
                                        }
                                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                        cameraProviderFuture.addListener({
                                            try {
                                                val cameraProvider = cameraProviderFuture.get()
                                                activeProvider = cameraProvider
                                                val preview = Preview.Builder().build().also {
                                                    it.surfaceProvider = previewView.surfaceProvider
                                                }
                                                val analysis = ImageAnalysis.Builder()
                                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                                    .build()
                                                    .also { imageAnalysis ->
                                                        imageAnalysis.setAnalyzer(executor) { imageProxy ->
                                                            val mediaImage = imageProxy.image
                                                            if (mediaImage != null && !alreadyScanned) {
                                                                val inputImage = InputImage.fromMediaImage(
                                                                    mediaImage,
                                                                    imageProxy.imageInfo.rotationDegrees
                                                                )
                                                                scanner.process(inputImage)
                                                                    .addOnSuccessListener { barcodes ->
                                                                        val code = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                                                        if (code != null && !alreadyScanned) {
                                                                            alreadyScanned = true
                                                                            onBarcodeScanned(code)
                                                                        }
                                                                    }
                                                                    .addOnCompleteListener {
                                                                        imageProxy.close()
                                                                    }
                                                            } else {
                                                                imageProxy.close()
                                                            }
                                                        }
                                                    }
                                                cameraProvider.unbindAll()
                                                val cam = cameraProvider.bindToLifecycle(
                                                    lifecycleOwner,
                                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                                    preview,
                                                    analysis
                                                )
                                                boundCamera = cam
                                                hasFlash = cam.cameraInfo.hasFlashUnit()
                                            } catch (e: Exception) {
                                                cameraError = e.message ?: "Kamera tidak tersedia"
                                            }
                                        }, ContextCompat.getMainExecutor(ctx))
                                        previewView
                                    }
                                )

                                // Viewfinder Scrim + Corner Brackets + Animated Scan Line
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val boxW = size.width * 0.76f
                                    val boxH = size.height * 0.54f
                                    val left = (size.width - boxW) / 2f
                                    val top = (size.height - boxH) / 2f
                                    val right = left + boxW
                                    val bottom = top + boxH
                                    val scrimColor = Color.Black.copy(alpha = 0.42f)

                                    // Dimmed area outside reticle
                                    drawRect(scrimColor, Offset.Zero, Size(size.width, top))
                                    drawRect(scrimColor, Offset(0f, bottom), Size(size.width, size.height - bottom))
                                    drawRect(scrimColor, Offset(0f, top), Size(left, boxH))
                                    drawRect(scrimColor, Offset(right, top), Size(size.width - right, boxH))

                                    // Crisp corner brackets
                                    val cornerLen = 28f
                                    val strokeW = 5f
                                    val bracketColor = Color(0xFF5EE0B2)
                                    val corners = Path().apply {
                                        // Top-left
                                        moveTo(left, top + cornerLen)
                                        lineTo(left, top)
                                        lineTo(left + cornerLen, top)
                                        // Top-right
                                        moveTo(right - cornerLen, top)
                                        lineTo(right, top)
                                        lineTo(right, top + cornerLen)
                                        // Bottom-right
                                        moveTo(right, bottom - cornerLen)
                                        lineTo(right, bottom)
                                        lineTo(right - cornerLen, bottom)
                                        // Bottom-left
                                        moveTo(left + cornerLen, bottom)
                                        lineTo(left, bottom)
                                        lineTo(left, bottom - cornerLen)
                                    }
                                    drawPath(
                                        path = corners,
                                        color = bracketColor,
                                        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )

                                    // Animated laser line inside reticle
                                    val lineY = top + (boxH * scanProgress)
                                    drawLine(
                                        color = Color(0xFFF59E0B),
                                        start = Offset(left + 14f, lineY),
                                        end = Offset(right - 14f, lineY),
                                        strokeWidth = 3f,
                                        cap = StrokeCap.Round
                                    )
                                }

                                // Torch button in top-right if device has flash
                                if (hasFlash) {
                                    Surface(
                                        onClick = {
                                            val next = !torchEnabled
                                            torchEnabled = next
                                            boundCamera?.cameraControl?.enableTorch(next)
                                        },
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.55f),
                                        contentColor = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                            .size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                                contentDescription = if (torchEnabled) "Matikan Lampu" else "Nyalakan Lampu",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                // Subtle guidance pill at bottom of viewfinder
                                Surface(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    contentColor = Color.White,
                                    shape = RoundedCornerShape(99.dp),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 10.dp)
                                ) {
                                    Text(
                                        "Arahkan barcode ke dalam bingkai",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = cameraError ?: "Izin kamera diperlukan untuk scan barcode otomatis.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center
                                )
                                if (!hasPermission) {
                                    Spacer(Modifier.height(10.dp))
                                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                        Text("Izinkan Kamera")
                                    }
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Atau ketik / gunakan Scanner Bluetooth HID:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = manualCode,
                                onValueChange = { manualCode = it },
                                placeholder = { Text("Masukkan kode barcode...") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { submitManual() }),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("manual_barcode_input")
                            )
                            Button(
                                onClick = { submitManual() },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("submit_manual_barcode_btn")
                            ) {
                                Text("Pakai")
                            }
                        }
                    }
                }
            }
        }
    }
}
