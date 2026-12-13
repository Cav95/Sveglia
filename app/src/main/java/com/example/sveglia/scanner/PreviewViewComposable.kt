package com.example.sveglia.scanner

import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors

@Composable
fun BarcodeScannerScreen(
    onCodeScanned: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnCodeScanned by rememberUpdatedState(onCodeScanned)
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val lastScanState = remember {
        object {
            var lastCode: String? = null
            var lastTimestampMs: Long = 0L
        }
    }
    val analyzer = remember {
        BarcodeAnalyzer { barcodes ->
            val value = barcodes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                ?: return@BarcodeAnalyzer
            val now = System.currentTimeMillis()
            if (value == lastScanState.lastCode && now - lastScanState.lastTimestampMs < 1_500L) {
                return@BarcodeAnalyzer
            }
            lastScanState.lastCode = value
            lastScanState.lastTimestampMs = now
            currentOnCodeScanned(value)
        }
    }

    DisposableEffect(context, lifecycleOwner) {
        onDispose {
            stopCameraScanner(context)
            analyzer.close()
            cameraExecutor.shutdown()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    startCameraScanner(ctx, lifecycleOwner, this, cameraExecutor, analyzer)
                }
            }
        )

        // Mirino per inquadrare il codice a barre o QR
        Box(
            modifier = Modifier
                .size(250.dp)
                .align(Alignment.Center)
                .border(2.dp, Color.White, RoundedCornerShape(16.dp))
        )
    }
}