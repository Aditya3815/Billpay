package com.example.billpay.utils

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CompletableDeferred

object RecognizeTextFromUri {
    suspend fun recognizeTextFromUri(context: Context, imageUri: Uri): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val inputImage = InputImage.fromFilePath(context, imageUri)
        val result = CompletableDeferred<String>()

        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                result.complete(visionText.text)
            }
            .addOnFailureListener { e ->
                result.completeExceptionally(e)
            }

        return result.await()
    }
}