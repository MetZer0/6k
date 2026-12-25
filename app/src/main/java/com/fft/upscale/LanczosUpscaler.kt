package com.fft.upscale

import android.graphics.Bitmap
import java.util.LinkedHashMap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object LanczosUpscaler {
    private data class Filter(val firstSample: Int, val weights: FloatArray)

    fun upscale(
        source: Bitmap,
        outputWidth: Int,
        outputHeight: Int,
        onProgress: (Int) -> Unit
    ): Bitmap {
        require(outputWidth >= source.width && outputHeight >= source.height)
        require(outputWidth <= Int.MAX_VALUE / 4) {
            "ภาพกว้างเกินกว่าหน่วยความจำสำหรับประมวลผลหนึ่งแถว"
        }

        val horizontalFilters = Array(outputWidth) { x ->
            createFilter(x, source.width, outputWidth)
        }
        val output = Bitmap.createBitmap(
            outputWidth,
            outputHeight,
            Bitmap.Config.ARGB_8888
        )
        val sourceRow = IntArray(source.width)
        val outputRow = IntArray(outputWidth)
        val accumulated = FloatArray(outputWidth * 4)
        val rowCache = object : LinkedHashMap<Int, FloatArray>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, FloatArray>?): Boolean =
                size > 8
        }
        val horizontalRowSize = outputWidth * 4
        var completed = false

        try {
            for (y in 0 until outputHeight) {
                if (Thread.currentThread().isInterrupted) {
                    throw InterruptedException("การประมวลผลถูกยกเลิก")
                }

                java.util.Arrays.fill(accumulated, 0f)
                val verticalFilter = createFilter(y, source.height, outputHeight)

                for (tap in verticalFilter.weights.indices) {
                    val sourceY = verticalFilter.firstSample + tap
                    val horizontalRow = rowCache[sourceY] ?: run {
                        source.getPixels(
                            sourceRow,
                            0,
                            source.width,
                            0,
                            sourceY,
                            source.width,
                            1
                        )
                        val resizedRow = FloatArray(horizontalRowSize)
                        resampleRow(sourceRow, resizedRow, horizontalFilters)
                        rowCache[sourceY] = resizedRow
                        resizedRow
                    }
                    val weight = verticalFilter.weights[tap]
                    for (channel in accumulated.indices) {
                        accumulated[channel] += horizontalRow[channel] * weight
                    }
                }

                for (x in 0 until outputWidth) {
                    val offset = x * 4
                    val alpha = accumulated[offset].roundToInt().coerceIn(0, 255)
                    val red = accumulated[offset + 1].roundToInt().coerceIn(0, 255)
                    val green = accumulated[offset + 2].roundToInt().coerceIn(0, 255)
                    val blue = accumulated[offset + 3].roundToInt().coerceIn(0, 255)
                    outputRow[x] =
                        (alpha shl 24) or (red shl 16) or (green shl 8) or blue
                }
                output.setPixels(outputRow, 0, outputWidth, 0, y, outputWidth, 1)

                if (y % 16 == 0 || y == outputHeight - 1) {
                    onProgress(((y + 1) * 100L / outputHeight).toInt())
                }
            }
            completed = true
            return output
        } finally {
            if (!completed) {
                output.recycle()
            }
        }
    }

    private fun resampleRow(
        source: IntArray,
        destination: FloatArray,
        filters: Array<Filter>
    ) {
        for (x in filters.indices) {
            val filter = filters[x]
            var alpha = 0f
            var red = 0f
            var green = 0f
            var blue = 0f

            for (tap in filter.weights.indices) {
                val pixel = source[filter.firstSample + tap]
                val weight = filter.weights[tap]
                alpha += (pixel ushr 24) * weight
                red += ((pixel ushr 16) and 0xff) * weight
                green += ((pixel ushr 8) and 0xff) * weight
                blue += (pixel and 0xff) * weight
            }

            val offset = x * 4
            destination[offset] = alpha
            destination[offset + 1] = red
            destination[offset + 2] = green
            destination[offset + 3] = blue
        }
    }

    private fun createFilter(
        outputCoordinate: Int,
        sourceLength: Int,
        outputLength: Int
    ): Filter {
        val scale = outputLength.toDouble() / sourceLength
        val center = (outputCoordinate + 0.5) / scale - 0.5
        val radius = 3.0 * max(1.0, 1.0 / scale)
        val first = max(0, floor(center - radius + 1.0).toInt())
        val last = min(sourceLength - 1, ceil(center + radius - 1.0).toInt())
        val weights = FloatArray(last - first + 1)
        var sum = 0.0

        for (index in weights.indices) {
            val distance = center - (first + index)
            val weight = lanczosKernel(distance / max(1.0, 1.0 / scale))
            weights[index] = weight.toFloat()
            sum += weight
        }

        if (kotlin.math.abs(sum) < 1e-12) {
            weights.fill(0f)
            weights[(center.roundToInt() - first).coerceIn(weights.indices)] = 1f
        } else {
            for (index in weights.indices) {
                weights[index] = (weights[index] / sum).toFloat()
            }
        }

        return Filter(first, weights)
    }

    private fun lanczosKernel(value: Double): Double {
        val absolute = kotlin.math.abs(value)
        if (absolute >= 3.0) return 0.0
        if (absolute < 1e-12) return 1.0
        val piValue = Math.PI * value
        return (kotlin.math.sin(piValue) / piValue) *
            (kotlin.math.sin(piValue / 3.0) / (piValue / 3.0))
    }
}
