package com.example.billpay.screen.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.camera.core.Preview
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.camera.view.PreviewView
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.billpay.utils.ReceiptParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@OptIn(ExperimentalGetImage::class)
@Composable
fun CameraScreen(
    modifier: Modifier = Modifier,
    onScanned: (parsed: ReceiptParser.ParsedReceipt, rawText: String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // Camera objects
    val previewView = remember { PreviewView(context) }
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    // State management
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var detectedRect by remember { mutableStateOf<Rect?>(null) }
    var isReceiptDetected by remember { mutableStateOf(false) }
    var detectionConfidence by remember { mutableStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var flashMode by remember { mutableStateOf(ImageCapture.FLASH_MODE_OFF) }

    // Auto-capture when stable detection
    var stableDetectionCount by remember { mutableStateOf(0) }
    val autoCaptureDuration = 30 // frames (~1 second at 30fps)

    // Setup camera
    DisposableEffect(Unit) {
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder()
                .build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }

            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .apply {
                    setAnalyzer(cameraExecutor) { imageProxy ->
                        processImageForDetection(
                            imageProxy = imageProxy,
                            onDetection = { rect, confidence ->
                                detectedRect = rect
                                isReceiptDetected = confidence > 0.6f
                                detectionConfidence = confidence

                                // Auto-capture logic
                                if (isReceiptDetected && !busy) {
                                    stableDetectionCount++
                                    if (stableDetectionCount >= autoCaptureDuration) {
                                        stableDetectionCount = 0
                                        // Trigger capture
                                        scope.launch {
                                            captureAndProcess(
                                                imageCapture = imageCaptureRef,
                                                cameraExecutor = cameraExecutor,
                                                onBusy = { busy = it },
                                                onScanned = onScanned
                                            )
                                        }
                                    }
                                } else {
                                    stableDetectionCount = 0
                                }
                            }
                        )
                    }
                }

            val imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setFlashMode(flashMode)
                .build()

            imageCaptureRef = imageCapture

            try {
                cameraProvider.unbindAll()
                cameraRef = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis,
                    imageCapture
                )
            } catch (e: Exception) {
                Log.e("CameraScreen", "Camera binding failed: ${e.message}", e)
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            cameraExecutor.shutdown()
        }
    }

    // Update flash mode
    LaunchedEffect(flashMode) {
        imageCaptureRef?.flashMode = flashMode
    }

    // UI
    Box(modifier = modifier.fillMaxSize()) {
        // Camera preview
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Overlay with detection feedback
        ReceiptOverlay(
            detectedRect = detectedRect,
            isDetected = isReceiptDetected,
            confidence = detectionConfidence,
            modifier = Modifier.fillMaxSize()
        )

        // Flash toggle button
        IconButton(
            onClick = {
                flashMode = when (flashMode) {
                    ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_ON
                    ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_AUTO
                    else -> ImageCapture.FLASH_MODE_OFF
                }
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
        ) {
            Icon(
                imageVector = when (flashMode) {
                    ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn
                    ImageCapture.FLASH_MODE_AUTO -> Icons.Default.FlashAuto
                    else -> Icons.Default.FlashOff
                },
                contentDescription = "Flash",
                tint = Color.White,
                modifier = Modifier.size(32.dp)
            )
        }

        // Bottom controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Status text
            Text(
                text = when {
                    busy -> "Processing..."
                    isReceiptDetected -> "Receipt detected! Hold steady..."
                    else -> "Align receipt within frame"
                },
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.5f), MaterialTheme.shapes.small)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Capture button
            FloatingActionButton(
                onClick = {
                    if (!busy) {
                        scope.launch {
                            captureAndProcess(
                                imageCapture = imageCaptureRef,
                                cameraExecutor = cameraExecutor,
                                onBusy = { busy = it },
                                onScanned = onScanned
                            )
                        }
                    }
                },
                modifier = Modifier.size(72.dp),
                containerColor = if (isReceiptDetected) Color.Green else Color.White
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = "Capture",
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@OptIn(ExperimentalGetImage::class)
private fun processImageForDetection(
    imageProxy: ImageProxy,
    onDetection: (Rect?, Float) -> Unit
) {
    val mediaImage = imageProxy.image
    if (mediaImage != null) {
        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val blocks = visionText.textBlocks
                if (blocks.isNotEmpty()) {
                    // Calculate bounding box and confidence
                    val (rect, confidence) = calculateReceiptBounds(blocks, visionText.text)
                    onDetection(rect, confidence)
                } else {
                    onDetection(null, 0f)
                }
                imageProxy.close()
            }
            .addOnFailureListener {
                onDetection(null, 0f)
                imageProxy.close()
            }
    } else {
        imageProxy.close()
    }
}

private fun calculateReceiptBounds(
    blocks: List<com.google.mlkit.vision.text.Text.TextBlock>,
    fullText: String
): Pair<Rect, Float> {
    if (blocks.isEmpty()) return Pair(Rect(), 0f)

    var minX = Int.MAX_VALUE
    var minY = Int.MAX_VALUE
    var maxX = Int.MIN_VALUE
    var maxY = Int.MIN_VALUE

    // Calculate union of all text blocks
    blocks.forEach { block ->
        block.boundingBox?.let { rect ->
            minX = minOf(minX, rect.left)
            minY = minOf(minY, rect.top)
            maxX = maxOf(maxX, rect.right)
            maxY = maxOf(maxY, rect.bottom)
        }
    }

    // Calculate confidence based on receipt indicators
    val confidence = calculateReceiptConfidence(fullText, blocks.size)

    return Pair(Rect(minX, minY, maxX, maxY), confidence)
}

private fun calculateReceiptConfidence(text: String, blockCount: Int): Float {
    val lowerText = text.lowercase()
    var score = 0f

    // Check for receipt keywords
    val keywords = listOf(
        "total", "subtotal", "tax", "receipt", "bill", "invoice",
        "qty", "quantity", "price", "amount", "date", "store"
    )

    keywords.forEach { keyword ->
        if (lowerText.contains(keyword)) score += 0.15f
    }

    // Check for currency symbols
    if (text.contains("$") || text.contains("₹") || text.contains("€")) score += 0.1f

    // Check for numbers (prices)
    val numberPattern = Regex("""\d+\.?\d{0,2}""")
    val numberMatches = numberPattern.findAll(text).count()
    if (numberMatches >= 3) score += 0.2f

    // Check for sufficient text blocks
    if (blockCount >= 5) score += 0.1f

    return score.coerceIn(0f, 1f)
}

private fun captureAndProcess(
    imageCapture: ImageCapture?,
    cameraExecutor: java.util.concurrent.Executor,
    onBusy: (Boolean) -> Unit,
    onScanned: (ReceiptParser.ParsedReceipt, String) -> Unit
) {
    if (imageCapture == null) return

    onBusy(true)

    try {
        imageCapture.takePicture(
            cameraExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(imageProxy: ImageProxy) {
                    CoroutineScope(Dispatchers.Default).launch {
                        try {
                            val bitmap = imageProxy.toBitmap1()
                            imageProxy.close()

                            val image = InputImage.fromBitmap(bitmap, 0)
                            val recognizer = TextRecognition.getClient(
                                TextRecognizerOptions.DEFAULT_OPTIONS
                            )

                            val result = recognizer.process(image).await()
                            val rawText = result.text
                            val parsed = ReceiptParser.parse(rawText)

                            withContext(Dispatchers.Main) {
                                onScanned(parsed, rawText)
                                onBusy(false)
                            }
                        } catch (e: Exception) {
                            Log.e("CameraScreen", "OCR processing failed", e)
                            withContext(Dispatchers.Main) {
                                onBusy(false)
                            }
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e("CameraScreen", "Image capture failed", exception)
                    CoroutineScope(Dispatchers.Main).launch {
                        onBusy(false)
                    }
                }
            }
        )
    } catch (e: Exception) {
        Log.e("CameraScreen", "Capture initiation failed", e)
        onBusy(false)
    }
}

@OptIn(ExperimentalGetImage::class)
private fun ImageProxy.toBitmap1(): Bitmap {
    val buffer = planes[0].buffer
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
}

@androidx.compose.ui.tooling.preview.Preview(showSystemUi = true)
@Composable
fun CameraScreenPreview(){
    CameraScreen()
}