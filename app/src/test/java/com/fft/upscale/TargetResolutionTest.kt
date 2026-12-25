package com.fft.upscale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TargetResolutionTest {
    @Test
    fun landscapeImageUsesSixKForLongEdgeAndPreservesAspectRatio() {
        val result = TargetResolution.calculate(4032, 3024, 6144)

        assertEquals(ImageDimensions(6144, 4608), result)
    }

    @Test
    fun portraitImageUsesSixKForHeight() {
        val result = TargetResolution.calculate(3024, 4032, 6144)

        assertEquals(ImageDimensions(4608, 6144), result)
    }

    @Test
    fun rejectsTargetAboveSixK() {
        assertThrows(IllegalArgumentException::class.java) {
            TargetResolution.calculate(1920, 1080, 6145)
        }
    }

    @Test
    fun rejectsSourceAlreadyAtOrAboveTarget() {
        assertThrows(IllegalArgumentException::class.java) {
            TargetResolution.calculate(6144, 4096, 6144)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TargetResolution.calculate(7000, 4000, 6144)
        }
    }
}
