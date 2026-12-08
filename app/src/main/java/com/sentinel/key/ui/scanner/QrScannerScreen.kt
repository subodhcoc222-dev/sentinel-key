package com.sentinel.key.ui.scanner

import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.sentinel.key.crypto.TotpEngine
import com.sentinel.key.ui.VaultSlot
import com.sentinel.key.ui.components.CloseCrossIcon
import com.sentinel.key.ui.components.QrReticleIcon
import com.sentinel.key.ui.theme.SentinelPalette
import com.sentinel.key.ui.theme.SentinelTypeStyles
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrScannerScreen(
    slot: VaultSlot,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    onCodeCaptured: (String) -> Unit,
    onSwitchToManual: () -> Unit,
    onDismiss: () -> Unit
) {
    val slotTitle = when (slot) {
        VaultSlot.SENTINEL -> "SENTINEL DESK VAULT"
        VaultSlot.WAKELOCK -> "WAKELOCK MASTER KEY"
    }

    var feedbackError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SentinelPalette.VoidBg)
    ) {
        if (hasCameraPermission) {
            OfflineQrCameraSurface(
                onValidPayload = onCodeCaptured,
                onInvalidPayload = { msg -> feedbackError = msg }
            )
            ScannerReticleOverlay()
        } else {
            CameraPermissionPrompt(
                slotTitle = slotTitle,
                onRequestCameraPermission = onRequestCameraPermission,
                onSwitchToManual = onSwitchToManual
            )
        }

        // Top tactical header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(SentinelPalette.VoidBg.copy(alpha = 0.88f))
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QrReticleIcon(
                    tint = SentinelPalette.Cyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "OFFLINE QR PROVISIONING",
                        style = SentinelTypeStyles.HudHeader,
                        color = SentinelPalette.Cyan
                    )
                    Text(
                        text = slotTitle,
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = SentinelPalette.TextPrimary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(SentinelPalette.Elevated)
                    .border(1.dp, SentinelPalette.BorderSubtle, RoundedCornerShape(4.dp))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                CloseCrossIcon(
                    tint = SentinelPalette.TextPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Bottom status & manual fallback bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(SentinelPalette.VoidBg.copy(alpha = 0.90f))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (feedbackError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(SentinelPalette.CrimsonDim)
                        .border(1.dp, SentinelPalette.Crimson, RoundedCornerShape(4.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = feedbackError.orEmpty(),
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = SentinelPalette.Crimson
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            } else {
                Text(
                    text = "ALIGN OTPAUTH:// TOTP QR INSIDE RETICLE",
                    style = SentinelTypeStyles.MonoTelemetry,
                    color = SentinelPalette.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            OutlinedButton(
                onClick = onSwitchToManual,
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "ENTER BASE32 SECRET MANUALLY",
                    style = SentinelTypeStyles.MonoBadge,
                    color = SentinelPalette.Cyan
                )
            }
        }
    }
}

@Composable
private fun OfflineQrCameraSurface(
    onValidPayload: (String) -> Unit,
    onInvalidPayload: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnValid by rememberUpdatedState(onValidPayload)
    val currentOnInvalid by rememberUpdatedState(onInvalidPayload)

    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val consumedGate = remember { AtomicBoolean(false) }

    val barcodeScanner: BarcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        BarcodeScanning.getClient(options)
    }

    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null

        providerFuture.addListener(
            {
                try {
                    val cameraProvider = providerFuture.get()
                    boundProvider = cameraProvider

                    val previewUseCase = Preview.Builder().build().also { preview ->
                        preview.surfaceProvider = previewView.surfaceProvider
                    }

                    val resolutionSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()

                    val analysisUseCase = ImageAnalysis.Builder()
                        .setResolutionSelector(resolutionSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    analysisUseCase.setAnalyzer(analysisExecutor) { proxy ->
                        analyzeQrFrame(
                            imageProxy = proxy,
                            scanner = barcodeScanner,
                            consumedGate = consumedGate,
                            onValid = { payload ->
                                mainExecutor.execute { currentOnValid(payload) }
                            },
                            onInvalid = { reason ->
                                mainExecutor.execute { currentOnInvalid(reason) }
                            }
                        )
                    }

                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        previewUseCase,
                        analysisUseCase
                    )
                } catch (e: Exception) {
                    currentOnInvalid("CAMERA INIT ERROR: ${e.message ?: "Unavailable"}")
                }
            },
            mainExecutor
        )

        onDispose {
            try {
                boundProvider?.unbindAll()
            } catch (_: Exception) {
                // Safe camera teardown
            }
            try {
                barcodeScanner.close()
            } catch (_: Exception) {
                // Safe ML Kit teardown
            }
            analysisExecutor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier.fillMaxSize()
    )
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
private fun analyzeQrFrame(
    imageProxy: ImageProxy,
    scanner: BarcodeScanner,
    consumedGate: AtomicBoolean,
    onValid: (String) -> Unit,
    onInvalid: (String) -> Unit
) {
    if (consumedGate.get()) {
        imageProxy.close()
        return
    }

    val mediaImage = imageProxy.image
    if (mediaImage == null) {
        imageProxy.close()
        return
    }

    val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
    scanner.process(inputImage)
        .addOnSuccessListener { barcodes ->
            if (consumedGate.get()) return@addOnSuccessListener
            for (barcode in barcodes) {
                val raw = barcode.rawValue?.trim().orEmpty()
                if (raw.isEmpty()) continue

                val isValidOtpUri = TotpEngine.parseOtpAuthUri(raw) != null
                val isValidRawBase32 = TotpEngine.isValid20ByteSecret(raw)
                if (isValidOtpUri || isValidRawBase32) {
                    if (consumedGate.compareAndSet(false, true)) {
                        onValid(raw)
                    }
                    break
                } else {
                    onInvalid("QR NOT RECOGNIZED — EXPECTED SHA1 6-DIGIT 30S TOTP (20-BYTE SECRET)")
                }
            }
        }
        .addOnCompleteListener {
            imageProxy.close()
        }
}

@Composable
private fun ScannerReticleOverlay() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val boxSide = (size.minDimension * 0.68f).coerceAtMost(300.dp.toPx())
        val left = (size.width - boxSide) / 2f
        val top = (size.height - boxSide) / 2f
        val right = left + boxSide
        val bottom = top + boxSide

        val scrim = Color(0x99050709)
        drawRect(scrim, Offset(0f, 0f), androidx.compose.ui.geometry.Size(size.width, top))
        drawRect(scrim, Offset(0f, bottom), androidx.compose.ui.geometry.Size(size.width, size.height - bottom))
        drawRect(scrim, Offset(0f, top), androidx.compose.ui.geometry.Size(left, boxSide))
        drawRect(scrim, Offset(right, top), androidx.compose.ui.geometry.Size(size.width - right, boxSide))

        val cornerLen = 28.dp.toPx()
        val stroke = 3.dp.toPx()
        val cyan = SentinelPalette.Cyan

        // Top-Left
        drawLine(cyan, Offset(left, top + cornerLen), Offset(left, top), stroke, StrokeCap.Square)
        drawLine(cyan, Offset(left, top), Offset(left + cornerLen, top), stroke, StrokeCap.Square)
        // Top-Right
        drawLine(cyan, Offset(right - cornerLen, top), Offset(right, top), stroke, StrokeCap.Square)
        drawLine(cyan, Offset(right, top), Offset(right, top + cornerLen), stroke, StrokeCap.Square)
        // Bottom-Left
        drawLine(cyan, Offset(left, bottom - cornerLen), Offset(left, bottom), stroke, StrokeCap.Square)
        drawLine(cyan, Offset(left, bottom), Offset(left + cornerLen, bottom), stroke, StrokeCap.Square)
        // Bottom-Right
        drawLine(cyan, Offset(right - cornerLen, bottom), Offset(right, bottom), stroke, StrokeCap.Square)
        drawLine(cyan, Offset(right, bottom - cornerLen), Offset(right, bottom), stroke, StrokeCap.Square)

        // Subtle center crosshair
        val midX = size.width / 2f
        val midY = size.height / 2f
        val cross = 10.dp.toPx()
        val crossColor = SentinelPalette.Cyan.copy(alpha = 0.45f)
        drawLine(crossColor, Offset(midX - cross, midY), Offset(midX + cross, midY), 1.5.dp.toPx())
        drawLine(crossColor, Offset(midX, midY - cross), Offset(midX, midY + cross), 1.5.dp.toPx())
    }
}

@Composable
private fun CameraPermissionPrompt(
    slotTitle: String,
    onRequestCameraPermission: () -> Unit,
    onSwitchToManual: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        QrReticleIcon(
            tint = SentinelPalette.Amber,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "CAMERA ACCESS REQUIRED",
            style = SentinelTypeStyles.HudHeader,
            color = SentinelPalette.Amber
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Camera permission is used strictly for offline QR provisioning of $slotTitle. No video or images are stored or transmitted.",
            style = SentinelTypeStyles.MonoTelemetry,
            color = SentinelPalette.TextSecondary
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onRequestCameraPermission,
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SentinelPalette.Cyan,
                contentColor = SentinelPalette.VoidBg
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "GRANT CAMERA PERMISSION",
                style = SentinelTypeStyles.MonoBadge
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onSwitchToManual,
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "USE MANUAL BASE32 ENTRY INSTEAD",
                style = SentinelTypeStyles.MonoBadge,
                color = SentinelPalette.TextPrimary
            )
        }
    }
}
