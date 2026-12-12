package com.gregzero.markgo.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode as MlBarcode
import com.google.mlkit.vision.common.InputImage
import com.gregzero.markgo.R
import com.gregzero.markgo.core.Barcode
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Correspondance des formats ML Kit vers les noms du format MarkGo (ZXing). */
private val ML_FORMATS = mapOf(
    MlBarcode.FORMAT_QR_CODE to "QR_CODE",
    MlBarcode.FORMAT_EAN_13 to "EAN_13",
    MlBarcode.FORMAT_EAN_8 to "EAN_8",
    MlBarcode.FORMAT_UPC_A to "UPC_A",
    MlBarcode.FORMAT_UPC_E to "UPC_E",
    MlBarcode.FORMAT_CODE_128 to "CODE_128",
    MlBarcode.FORMAT_CODE_39 to "CODE_39",
    MlBarcode.FORMAT_CODE_93 to "CODE_93",
    MlBarcode.FORMAT_CODABAR to "CODABAR",
    MlBarcode.FORMAT_ITF to "ITF",
    MlBarcode.FORMAT_DATA_MATRIX to "DATA_MATRIX",
    MlBarcode.FORMAT_PDF417 to "PDF_417",
    MlBarcode.FORMAT_AZTEC to "AZTEC",
)

/** Scan plein écran : renvoie le premier code lu, puis se ferme. */
@Composable
fun ScanScreen(onResult: (Barcode) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        denied = !it
    }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }
    BackHandler(onBack = onCancel)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraPreview(onResult)
            Box(
                Modifier.align(Alignment.Center).fillMaxWidth(0.75f).aspectRatio(1f)
                    .border(3.dp, Color.White, RoundedCornerShape(16.dp)),
            )
            Text(
                stringResource(R.string.scan_hint),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(24.dp),
            )
        } else if (denied) {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.scan_permission_denied), color = Color.White, textAlign = TextAlign.Center)
                Button(onClick = { permission.launch(Manifest.permission.CAMERA) }, modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(R.string.scan_retry))
                }
            }
        }
        TextButton(
            onClick = onCancel,
            modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(24.dp).fillMaxWidth(),
        ) { Text(stringResource(R.string.cancel), color = Color.White) }
    }
}

@Composable
private fun CameraPreview(onResult: (Barcode) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    val done = remember { AtomicBoolean(false) }

    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        providerFuture.addListener({
            val p = providerFuture.get()
            provider = p
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null || done.get()) {
                    proxy.close()
                    return@setAnalyzer
                }
                val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                scanner.process(image)
                    .addOnSuccessListener { codes ->
                        val code = codes.firstNotNullOfOrNull { c ->
                            val value = c.rawValue
                            val format = ML_FORMATS[c.format]
                            if (value != null && format != null) Barcode(value, format) else null
                        }
                        if (code != null && done.compareAndSet(false, true)) {
                            ContextCompat.getMainExecutor(context).execute { onResult(code) }
                        }
                    }
                    .addOnCompleteListener { proxy.close() }
            }
            p.unbindAll()
            p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            provider?.unbindAll()
            scanner.close()
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}
