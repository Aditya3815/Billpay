package com.example.billpay.screen.camera

import android.graphics.Rect
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import java.nio.file.Files.size
import kotlin.io.path.Path
import kotlin.math.max


@Composable
fun ReceiptOverlay(
    detectedRect: Rect?,
    isDetected: Boolean,
    confidence: Float,
    modifier: Modifier = Modifier
) {
    // Smooth animation for detection feedback
    val animatedAlpha by animateFloatAsState(
        targetValue = if (isDetected) 1f else 0.3f,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "alpha"
    )

    val animatedScale by animateFloatAsState(
        targetValue = if (isDetected) 1f else 0.95f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "scale"
    )

    // Pulsing animation when receipt is detected
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val canvasWidth = size.width
        val canvasHeight = size.height

        // Draw dark overlay on entire screen
        drawRect(
            color = Color.Black.copy(alpha = 0.5f),
            size = size
        )

        if (detectedRect != null) {
            // Map detected rect to canvas coordinates with smooth interpolation
            val padding = 20f
            val targetRect = mapRectToCanvas(
                rect = detectedRect,
                canvasWidth = canvasWidth,
                canvasHeight = canvasHeight,
                padding = padding
            )

            // Create a path for the cutout (clear area)
            val cutoutPath = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = targetRect.left,
                        top = targetRect.top,
                        right = targetRect.right,
                        bottom = targetRect.bottom,
                        cornerRadius = CornerRadius(16f, 16f)
                    )
                )
            }

            // Clear the detected area (make it transparent)
            clipPath(cutoutPath, clipOp = ClipOp.Difference) {
                drawRect(
                    color = Color.Black.copy(alpha = 0.6f),
                    size = size
                )
            }

            // Draw animated border
            val borderColor = if (isDetected) Color.Green else Color.White
            val borderWidth = if (isDetected) 4f else 3f

            // Main border
            drawRoundRect(
                color = borderColor.copy(alpha = animatedAlpha),
                topLeft = Offset(targetRect.left, targetRect.top),
                size = Size(
                    targetRect.right - targetRect.left,
                    targetRect.bottom - targetRect.top
                ),
                cornerRadius = CornerRadius(16f, 16f),
                style = Stroke(width = borderWidth)
            )

            // Pulsing glow effect when detected
            if (isDetected) {
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Green.copy(alpha = pulseAlpha * 0.5f),
                            Color.Transparent
                        ),
                        center = Offset(
                            (targetRect.left + targetRect.right) / 2,
                            (targetRect.top + targetRect.bottom) / 2
                        ),
                        radius = max(
                            targetRect.right - targetRect.left,
                            targetRect.bottom - targetRect.top
                        ) / 2
                    ),
                    topLeft = Offset(targetRect.left - 10f, targetRect.top - 10f),
                    size = Size(
                        targetRect.right - targetRect.left + 20f,
                        targetRect.bottom - targetRect.top + 20f
                    ),
                    cornerRadius = CornerRadius(20f, 20f)
                )
            }

            // Corner brackets for better visual feedback
            drawCornerBrackets(
                rect = targetRect,
                color = borderColor,
                alpha = animatedAlpha,
                bracketLength = 40f,
                bracketWidth = borderWidth + 2f
            )

            // Confidence indicator (optional visual)
            if (confidence > 0.3f) {
                val indicatorHeight = 4f
                val indicatorWidth = (targetRect.right - targetRect.left) * confidence

                drawRect(
                    color = Color.Green.copy(alpha = animatedAlpha * 0.7f),
                    topLeft = Offset(targetRect.left, targetRect.top - indicatorHeight - 8f),
                    size = Size(indicatorWidth, indicatorHeight)
                )
            }
        } else {
            // Draw guide frame when no receipt detected
            val guideWidth = canvasWidth * 0.85f
            val guideHeight = canvasHeight * 0.6f
            val guideLeft = (canvasWidth - guideWidth) / 2
            val guideTop = (canvasHeight - guideHeight) / 2

            drawRoundRect(
                color = Color.White.copy(alpha = 0.4f),
                topLeft = Offset(guideLeft, guideTop),
                size = Size(guideWidth, guideHeight),
                cornerRadius = CornerRadius(16f, 16f),
                style = Stroke(width = 2f)
            )
        }
    }
}

private fun DrawScope.drawCornerBrackets(
    rect: androidx.compose.ui.geometry.Rect,
    color: Color,
    alpha: Float,
    bracketLength: Float,
    bracketWidth: Float
) {
    val corners = listOf(
        // Top-left
        Pair(
            Offset(rect.left, rect.top),
            listOf(
                Offset(rect.left + bracketLength, rect.top),
                Offset(rect.left, rect.top + bracketLength)
            )
        ),
        // Top-right
        Pair(
            Offset(rect.right, rect.top),
            listOf(
                Offset(rect.right - bracketLength, rect.top),
                Offset(rect.right, rect.top + bracketLength)
            )
        ),
        // Bottom-left
        Pair(
            Offset(rect.left, rect.bottom),
            listOf(
                Offset(rect.left + bracketLength, rect.bottom),
                Offset(rect.left, rect.bottom - bracketLength)
            )
        ),
        // Bottom-right
        Pair(
            Offset(rect.right, rect.bottom),
            listOf(
                Offset(rect.right - bracketLength, rect.bottom),
                Offset(rect.right, rect.bottom - bracketLength)
            )
        )
    )

    corners.forEach { (corner, ends) ->
        ends.forEach { end ->
            drawLine(
                color = color.copy(alpha = alpha),
                start = corner,
                end = end,
                strokeWidth = bracketWidth
            )
        }
    }
}


private fun mapRectToCanvas(
    rect: Rect,
    canvasWidth: Float,
    canvasHeight: Float,
    padding: Float
): androidx.compose.ui.geometry.Rect {
    // This is a simplified mapping. In production, you should use
    // the actual transformation matrix from the camera preview
    // Assuming typical camera resolution (4:3 or 16:9)
    val scaleX = canvasWidth / 1080f // Assuming typical image width
    val scaleY = canvasHeight / 1920f // Assuming typical image height

    val left = (rect.left * scaleX).coerceIn(padding, canvasWidth - padding)
    val top = (rect.top * scaleY).coerceIn(padding, canvasHeight - padding)
    val right = (rect.right * scaleX).coerceIn(padding, canvasWidth - padding)
    val bottom = (rect.bottom * scaleY).coerceIn(padding, canvasHeight - padding)

    return androidx.compose.ui.geometry.Rect(
        left = left,
        top = top,
        right = right,
        bottom = bottom
    )
}