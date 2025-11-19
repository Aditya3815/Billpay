package com.example.billpay.utils

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.text.Text
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.tasks.await
import java.nio.ByteBuffer

object ReceiptParser {

    data class ParsedReceipt(
        val storeName: String? = null,
        val date: String? = null,
        val items: List<ReceiptItem> = emptyList(),
        val subtotal: Double? = null,
        val tax: Double? = null,
        val total: Double? = null,
        val rawText: String = ""
    )

    data class ReceiptItem(
        val name: String,
        val quantity: Double = 1.0,
        val unitPrice: Double? = null,
        val totalPrice: Double,
        val lineNumber: Int = 0
    )

    /**
     * Main parsing function - extracts all receipt information
     */
    fun parse(text: String): ParsedReceipt {
        try {
            val lines = text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }

            Log.d("ReceiptParser", "Parsing ${lines.size} lines")

            val storeName = extractStoreName(lines)
            val date = extractDate(lines)
            val items = extractItems(lines)
            val (subtotal, tax, total) = extractTotals(lines)

            return ParsedReceipt(
                storeName = storeName,
                date = date,
                items = items,
                subtotal = subtotal,
                tax = tax,
                total = total,
                rawText = text
            )
        } catch (e: Exception) {
            Log.e("ReceiptParser", "Parsing failed", e)
            return ParsedReceipt(rawText = text)
        }
    }

    /**
     * Extracts store name from the receipt header
     */
    private fun extractStoreName(lines: List<String>): String? {
        val storeKeywords = listOf(
            "walmart", "target", "costco", "safeway", "kroger",
            "whole foods", "trader joe", "dmart", "d-mart", "reliance",
            "big bazaar", "more", "store", "market", "shop", "mart",
            "supermarket", "hypermarket", "retail"
        )

        // Check first 5 lines for store name
        for (i in 0 until minOf(5, lines.size)) {
            val line = lines[i].lowercase()

            // Check for store keywords
            for (keyword in storeKeywords) {
                if (keyword in line) {
                    return lines[i].take(50)
                }
            }

            // Check if line is mostly uppercase (common for store names)
            val uppercaseRatio = lines[i].count { it.isUpperCase() }.toFloat() /
                    maxOf(1, lines[i].length)
            if (uppercaseRatio > 0.7 && lines[i].length > 3) {
                return lines[i].take(50)
            }
        }

        return lines.firstOrNull()?.take(50)
    }

    /**
     * Extracts date from receipt
     */
    private fun extractDate(lines: List<String>): String? {
        val datePatterns = listOf(
            // MM/DD/YYYY or DD/MM/YYYY
            Regex("""\b(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{2,4})\b"""),
            // YYYY-MM-DD
            Regex("""\b(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})\b"""),
            // Month DD, YYYY
            Regex("""\b(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+(\d{1,2}),?\s+(\d{4})\b""", RegexOption.IGNORE_CASE),
            // DD-Mon-YYYY (Indian format)
            Regex("""\b(\d{1,2})[/\-](Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[/\-](\d{4})\b""", RegexOption.IGNORE_CASE)
        )

        for (line in lines.take(20)) {
            for (pattern in datePatterns) {
                pattern.find(line)?.let {
                    return it.value
                }
            }
        }

        return null
    }

    /**
     * Extracts all items from the receipt
     */
    private fun extractItems(lines: List<String>): List<ReceiptItem> {
        val items = mutableListOf<ReceiptItem>()
        var inItemSection = false
        var lineNumber = 0

        // Price patterns
        val pricePattern = Regex("""(\$|₹|€|£|Rs\.?|INR)?\s*(\d+[,.]?\d{0,2})""")
        val quantityPattern = Regex("""\b(\d+)\s*[xX@×]\s*(\d+[.,]\d{2})\b""")

        // Stop words
        val stopWords = listOf(
            "subtotal", "sub total", "sub-total",
            "total", "amount due", "balance", "grand total",
            "tax", "vat", "gst", "cgst", "sgst", "igst",
            "payment", "cash", "card", "change", "tender",
            "discount", "savings"
        )

        for ((index, line) in lines.withIndex()) {
            val lowerLine = line.lowercase()

            // Check if we've reached totals section
            if (stopWords.any { it in lowerLine }) {
                if (items.isNotEmpty()) break
            }

            // Skip header lines
            if (!inItemSection) {
                if (lowerLine.contains("item") ||
                    lowerLine.contains("description") ||
                    lowerLine.contains("qty") ||
                    lowerLine.contains("product") ||
                    index > 10) {
                    inItemSection = true
                }
                continue
            }

            // Skip very short lines or just numbers
            if (line.length < 3 || line.all { it.isDigit() || it in ".,$ ₹" }) continue

            // Find all prices in the line
            val prices = pricePattern.findAll(line).mapNotNull { match ->
                val priceStr = match.groupValues[2].replace(",", "")
                priceStr.toDoubleOrNull()
            }.toList()

            if (prices.isEmpty()) continue

            // Check for quantity pattern (e.g., "2 x 5.99" or "3 @ 245.00")
            val qtyMatch = quantityPattern.find(line)
            val (quantity, unitPrice, totalPrice) = if (qtyMatch != null) {
                val qty = qtyMatch.groupValues[1].toDoubleOrNull() ?: 1.0
                val unit = qtyMatch.groupValues[2].replace(",", ".").toDoubleOrNull() ?: 0.0
                Triple(qty, unit, qty * unit)
            } else {
                // Use the last/largest price as total
                val total = prices.maxOrNull() ?: continue
                Triple(1.0, null, total)
            }

            // Extract item name
            val itemName = extractItemName(line, totalPrice)

            if (itemName.isNotBlank() && totalPrice > 0 && totalPrice < 100000) {
                items.add(
                    ReceiptItem(
                        name = itemName,
                        quantity = quantity,
                        unitPrice = unitPrice,
                        totalPrice = totalPrice,
                        lineNumber = lineNumber++
                    )
                )
            }
        }

        // Clean and deduplicate
        return items
            .filter { it.name.length > 2 }
            .distinctBy { "${it.name.lowercase()}-${it.totalPrice}" }
    }

    /**
     * Extracts item name from line
     */
    private fun extractItemName(line: String, price: Double): String {
        var name = line

        // Remove currency symbols
        name = name.replace(Regex("""[\$₹€£]"""), " ")

        // Remove price from line
        val priceStr = String.format("%.2f", price)
        name = name.replace(priceStr, " ")
        name = name.replace(price.toString(), " ")

        // Remove quantity patterns
        name = name.replace(Regex("""\d+\s*[xX@×]\s*[\d.]+"""), " ")

        // Remove trailing/leading numbers and special chars
        name = name.replace(Regex("""^[\d\s.,\-]+"""), "")
        name = name.replace(Regex("""[\d\s.,\-]+$"""), "")

        // Clean multiple spaces
        name = name.replace(Regex("""\s+"""), " ").trim()

        // Capitalize properly
        return name.split(" ")
            .joinToString(" ") { word ->
                word.lowercase().replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase() else it.toString()
                }
            }
            .take(60)
    }

    /**
     * Extracts subtotal, tax, and total from receipt
     */
    private fun extractTotals(lines: List<String>): Triple<Double?, Double?, Double?> {
        var subtotal: Double? = null
        var tax: Double? = null
        var total: Double? = null

        val pricePattern = Regex("""(\$|₹|€|£|Rs\.?|INR)?\s*(\d+[,.]?\d{0,2})""")

        // Check last 20 lines for totals
        for (line in lines.reversed().take(20)) {
            val lowerLine = line.lowercase()

            val prices = pricePattern.findAll(line).mapNotNull { match ->
                val priceStr = match.groupValues[2].replace(",", "")
                priceStr.toDoubleOrNull()
            }.toList()

            if (prices.isEmpty()) continue

            val amount = prices.maxOrNull() ?: continue

            when {
                total == null && (
                        "total" in lowerLine ||
                                "amount due" in lowerLine ||
                                "balance" in lowerLine ||
                                "grand total" in lowerLine ||
                                "net total" in lowerLine
                        ) -> {
                    total = amount
                }
                tax == null && (
                        "tax" in lowerLine ||
                                "vat" in lowerLine ||
                                "gst" in lowerLine ||
                                "cgst" in lowerLine ||
                                "sgst" in lowerLine
                        ) -> {
                    tax = if (tax == null) amount else tax + amount
                }
                subtotal == null && (
                        "subtotal" in lowerLine ||
                                "sub total" in lowerLine ||
                                "sub-total" in lowerLine
                        ) -> {
                    subtotal = amount
                }
            }
        }

        // Calculate missing values
        if (total != null && tax != null && subtotal == null) {
            subtotal = total - tax
        } else if (subtotal != null && tax != null && total == null) {
            total = subtotal + tax
        }

        return Triple(subtotal, tax, total)
    }

    /**
     * Extension function for awaiting Google Tasks
     */
    suspend fun <T> Task<T>.awaitResult(): T {
        return await()
    }

    /**
     * Extension function for converting ImageProxy to Bitmap
     */
    @ExperimentalGetImage
    fun ImageProxy.toBitmap(): android.graphics.Bitmap {
        val buffer = planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
}



