package com.example.billpay.screen.camera

import android.util.Log
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

// ---------- Live Analyzer ----------
@OptIn(ExperimentalGetImage::class)
class LiveTextAnalyzer(
    private val onTextDetected: (List<Text.TextBlock>) -> Unit
) : ImageAnalysis.Analyzer {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var lastTs = 0L
    private val throttleMs = 700L

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastTs < throttleMs) {
            imageProxy.close()
            return
        }
        lastTs = now

        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            val rotation = imageProxy.imageInfo.rotationDegrees
            val input = InputImage.fromMediaImage(mediaImage, rotation)
            recognizer.process(input)
                .addOnSuccessListener { visionText ->
                    onTextDetected(visionText.textBlocks)
                }
                .addOnFailureListener { e ->
                    Log.e("LiveTextAnalyzer", "mlkit error: ${e.message}")
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }
}