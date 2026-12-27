package com.maksimowiczm.foodyou.photologging.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class ScaleToFitTest {
    @Test
    fun scaleToFit_photoOf2560By1920_isHalvedEitherWayUp() {
        assertEquals(0.5f, scaleToFit(2560, 1920))
        assertEquals(0.5f, scaleToFit(1920, 2560))
    }

    @Test
    fun scaleToFit_smallPhoto_isNotEnlarged() {
        assertEquals(1f, scaleToFit(640, 480))
    }
}
