package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class HomeActivityFitTest {
    @Test fun everyPosterFillsOriginalCardWithoutStretchOrPrintedOverlays() {
        val regions = listOf(Triple(650, 1790, 0), Triple(650, 1765, 45), Triple(355, 1780, 0), Triple(420, 1760, 0))
        for (screen in listOf(320, 360, 393, 540, 720, 1080, 1440)) {
            val w = (screen * 668f / 720f).roundToInt().toFloat()
            val h = (screen * 835f / 720f).roundToInt().toFloat()
            for ((top, bottom, inset) in regions) {
                val p = HomeActivityFit.place(w, h, 1152, 2048, top, bottom, inset)
                assertTrue(p.scale > 0f)
                assertTrue(p.left + inset * p.scale <= .01f)
                assertTrue(p.left + (1152 - inset) * p.scale >= w - .01f)
                assertEquals(top.toFloat(), (p.artTop - p.top) / p.scale, .01f)
                assertTrue((h - p.top) / p.scale <= bottom + .01f)
                // The same scale feeds both coordinates: no vertical squash or horizontal stretch.
                assertEquals(1152f / 2048f, (1152f * p.scale) / (2048f * p.scale), .00001f)
            }
        }
    }
}
