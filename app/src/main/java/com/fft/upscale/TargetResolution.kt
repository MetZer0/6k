package com.fft.upscale

import kotlin.math.max
import kotlin.math.roundToInt

internal data class ImageDimensions(val width: Int, val height: Int)

internal object TargetResolution {
    const val MAX_LONG_EDGE = 6144

    fun calculate(
        sourceWidth: Int,
        sourceHeight: Int,
        targetLongEdge: Int
    ): ImageDimensions {
        require(sourceWidth > 0 && sourceHeight > 0) {
            "ขนาดรูปต้นฉบับไม่ถูกต้อง"
        }
        require(targetLongEdge in 1..MAX_LONG_EDGE) {
            "ด้านยาวเป้าหมายต้องไม่เกิน 6144 พิกเซล (6K)"
        }

        val sourceLongEdge = max(sourceWidth, sourceHeight)
        require(targetLongEdge > sourceLongEdge) {
            "รูปต้นฉบับมีด้านยาว ${sourceLongEdge} px แล้ว จึงขยายเพิ่มโดยไม่เกิน 6K ไม่ได้"
        }

        val scale = targetLongEdge.toDouble() / sourceLongEdge
        return if (sourceWidth >= sourceHeight) {
            ImageDimensions(
                width = targetLongEdge,
                height = (sourceHeight * scale).roundToInt().coerceAtLeast(1)
            )
        } else {
            ImageDimensions(
                width = (sourceWidth * scale).roundToInt().coerceAtLeast(1),
                height = targetLongEdge
            )
        }
    }
}
