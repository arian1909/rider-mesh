package id.touring.ridermesh.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.theme.LocalRiderPalette
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun QrScannerDialog(
    strings: AppStrings,
    onScannedConvoy: (ConvoyConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalRiderPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
    }

    BackHandler { onDismiss() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.cardSurface,
        title = {
            Text(strings.scanQrTitle, color = p.textPrimary, fontWeight = FontWeight.ExtraBold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (hasCameraPerm) strings.scanQrHint else strings.scanQrPermHint,
                    color = p.textSecondary,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )
                if (!hasCameraPerm) {
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = p.accentPrimary,
                            contentColor = p.heroOnAccent
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(strings.scanQrGrantBtn, fontWeight = FontWeight.Bold)
                    }
                } else {
                    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
                    val alreadyHandled = remember { AtomicBoolean(false) }
                    DisposableEffect(Unit) {
                        onDispose { analysisExecutor.shutdownNow() }
                    }

                    Box(
                        modifier = Modifier
                            .size(250.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black)
                            .border(BorderStroke(1.5.dp, p.accentSilver), RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val previewView = PreviewView(ctx).apply {
                                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                }
                                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                                providerFuture.addListener(
                                    {
                                        try {
                                            val provider = providerFuture.get()
                                            val preview = Preview.Builder().build().also {
                                                it.surfaceProvider = previewView.surfaceProvider
                                            }
                                            val analyzer = ImageAnalysis.Builder()
                                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                                .build()
                                            val reader = QRCodeReader()
                                            val hints = mapOf(
                                                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                                                DecodeHintType.TRY_HARDER to true
                                            )
                                            analyzer.setAnalyzer(analysisExecutor) { image ->
                                                decodeConvoyFromImageProxy(image, reader, hints)?.let { cfg ->
                                                    if (alreadyHandled.compareAndSet(false, true)) {
                                                        ContextCompat.getMainExecutor(ctx).execute {
                                                            onScannedConvoy(cfg)
                                                        }
                                                    }
                                                }
                                            }
                                            provider.unbindAll()
                                            provider.bindToLifecycle(
                                                lifecycleOwner,
                                                CameraSelector.DEFAULT_BACK_CAMERA,
                                                preview,
                                                analyzer
                                            )
                                        } catch (_: Exception) {
                                        }
                                    },
                                    ContextCompat.getMainExecutor(ctx)
                                )
                                previewView
                            }
                        )
                        // Subtle target reticle
                        Box(
                            modifier = Modifier
                                .size(170.dp)
                                .border(
                                    BorderStroke(2.dp, p.liveTactical.copy(alpha = 0.85f)),
                                    RoundedCornerShape(14.dp)
                                )
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancelBtn, color = p.textSecondary, fontWeight = FontWeight.Bold)
            }
        }
    )
}

private fun decodeConvoyFromImageProxy(
    image: ImageProxy,
    reader: QRCodeReader,
    hints: Map<DecodeHintType, Any>
): ConvoyConfig? {
    return try {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val width = image.width
        val height = image.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride

        val luma = ByteArray(width * height)
        if (rowStride == width && pixelStride == 1) {
            buffer.get(luma)
        } else {
            val rowBuf = ByteArray(rowStride)
            var outIdx = 0
            for (y in 0 until height) {
                val remaining = buffer.remaining()
                val toRead = minOf(rowStride, remaining)
                buffer.get(rowBuf, 0, toRead)
                if (pixelStride == 1) {
                    System.arraycopy(rowBuf, 0, luma, outIdx, minOf(width, toRead))
                    outIdx += width
                } else {
                    for (x in 0 until width) {
                        val srcIdx = x * pixelStride
                        luma[outIdx++] = if (srcIdx < toRead) rowBuf[srcIdx] else 0
                    }
                }
            }
        }

        val source = PlanarYUVLuminanceSource(
            luma,
            width,
            height,
            0,
            0,
            width,
            height,
            false
        )
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val text = reader.decode(bitmap, hints).text
        reader.reset()
        ConvoyConfig.fromQrPayload(text)
    } catch (_: Exception) {
        reader.reset()
        null
    } finally {
        image.close()
    }
}
