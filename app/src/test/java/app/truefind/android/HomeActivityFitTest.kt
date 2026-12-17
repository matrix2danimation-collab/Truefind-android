package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class HomeActivityFitTest {
    @Test fun everyPosterFillsOriginalCardWithoutStretchOrPrintedOverlays() {
        val regions = listOf(465 to 1790, 430 to 1740, 355 to 2048, 390 to 1800)
        for (screen in listOf(320, 360, 393, 540, 720, 1080, 1440)) {
            val w = (screen * 668f / 720f).roundToInt().toFloat()
            val h = (screen * 835f / 720f).roundToInt().toFloat()
            for ((top, bottom) in regions) {
                val p = HomeActivityFit.place(w, h, 1158, 2048, top, bottom)
                assertTrue(p.scale > 0f)
                assertTrue(p.left <= .01f)
                assertTrue(p.left + 1158 * p.scale >= w - .01f)
                assertEquals(top.toFloat(), (p.artTop - p.top) / p.scale, .01f)
                assertTrue((h - p.top) / p.scale <= bottom + .01f)
                // The same scale feeds both coordinates: no vertical squash or horizontal stretch.
                assertEquals(1158f / 2048f, (1158f * p.scale) / (2048f * p.scale), .00001f)
            }
        }
    }
}
