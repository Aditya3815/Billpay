package com.example.billpay.utils

import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.max
import kotlin.math.min

object computeUnionRect {
    fun computeUnionRect(blocks: List<Text.TextBlock>): Rect? {
        if (blocks.isEmpty()) return null
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (b in blocks) {
            val r = b.boundingBox ?: continue
            left = min(left, r.left)
            top = min(top, r.top)
            right = max(right, r.right)
            bottom = max(bottom, r.bottom)
        }
        return if (left == Int.MAX_VALUE) null else Rect(left, top, right, bottom)
    }
}