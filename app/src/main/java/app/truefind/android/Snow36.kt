package app.truefind.android

import android.graphics.Path
import androidx.core.graphics.PathParser

/**
 * The little snow doodles of theme 36 "Ice Glass" (owner, 1 Dec 2026: "छोटे छोटे डोडल्स ... वो भी साथ में"), taken
 * from the design itself: [PAGE] for the ice-blue pages (faint purple, sky and lavender flakes and dots) and [HERO] for
 * the purple parts (white flakes, sky and lavender dots). One tile is 390 × 844 design px; [SnowDrawable] draws it.
 */
object Snow36 {
    class Pattern(val w: Float, val h: Float, val dots: FloatArray, val dotColors: IntArray, private val flakeData: Array<String>, val flakeColors: IntArray, val flakeWidths: FloatArray) {
        /** the flakes' lines, made once */
        val flakes: Array<Path> by lazy { Array(flakeData.size) { PathParser.createPathFromPathData(flakeData[it]) } }
    }
    /** 8 dots and 12 flakes */
    val PAGE = Pattern(390f, 844f,
        floatArrayOf(340f, 4f, 2.9f, 180f, 116f, 2.4f, 69f, 481f, 3.1f, 13f, 551f, 3.5f, 108f, 558f, 2.4f, 226f, 557f, 3.4f, 123f, 745f, 3.5f, 237f, 752f, 2.3f),
        intArrayOf(0x176C4BFF.toInt(), 0x176C4BFF.toInt(), 0x477DD3FC.toInt(), 0x176C4BFF.toInt(), 0x176C4BFF.toInt(), 0x477DD3FC.toInt(), 0x176C4BFF.toInt(), 0x176C4BFF.toInt()),
        arrayOf("M21 16H33M24 10L30 21M30 10L24 21", "M226 2H241M230 -4L237 9M237 -4L230 9", "M126 193H136M129 189L133 197M133 189L129 197", "M53 288H64M55 284L61 293M61 284L55 293", "M283 293H297M287 287L294 299M294 287L287 299", "M15 368H26M18 364L23 373M23 364L18 373", "M217 388H230M220 382L227 394M227 382L220 394", "M153 458H166M156 452L163 464M163 452L156 464", "M66 642H80M70 636L77 648M77 636L70 648", "M164 653H175M167 649L173 658M173 649L167 658", "M278 652H294M282 645L290 659M290 645L282 659", "M53 827H64M56 822L61 831M61 822L56 831"),
        intArrayOf(0x477DD3FC.toInt(), 0x176C4BFF.toInt(), 0x47C4B5FD.toInt(), 0x176C4BFF.toInt(), 0x176C4BFF.toInt(), 0x176C4BFF.toInt(), 0x477DD3FC.toInt(), 0x176C4BFF.toInt(), 0x477DD3FC.toInt(), 0x47C4B5FD.toInt(), 0x477DD3FC.toInt(), 0x47C4B5FD.toInt()),
        floatArrayOf(1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f),
    )
    /** 12 dots and 22 flakes */
    val HERO = Pattern(390f, 844f,
        floatArrayOf(255f, 17f, 3.1f, 183f, 147f, 2.9f, 211f, 224f, 2.8f, 132f, 357f, 2.5f, 228f, 368f, 3.2f, 303f, 360f, 2.8f, 182f, 428f, 2.5f, 220f, 498f, 3.2f, 306f, 513f, 3.6f, 106f, 585f, 3f, 134f, 660f, 2.3f, 130f, 784f, 2.3f),
        intArrayOf(0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0xD97DD3FC.toInt(), 0x29FFFFFF.toInt(), 0xD97DD3FC.toInt(), 0xD97DD3FC.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0xD9C4B5FD.toInt(), 0xD97DD3FC.toInt()),
        arrayOf("M168 3H182M171 -3L178 10M178 -3L171 10", "M124 81H139M128 74L135 88M135 74L128 88", "M214 82H229M218 75L225 88M225 75L218 88", "M287 76H300M290 70L297 82M297 70L290 82", "M86 163H101M90 156L98 169M98 156L90 169", "M329 155H340M331 150L337 160M337 150L331 160", "M61 227H74M64 222L71 233M71 222L64 233", "M283 224H297M287 218L293 230M293 218L287 230", "M93 291H108M97 285L104 298M104 285L97 298", "M171 290H183M174 284L180 295M180 284L174 295", "M332 299H344M335 294L341 304M341 294L335 304", "M326 449H340M330 443L337 455M337 443L330 455", "M40 516H53M44 511L50 522M50 511L44 522", "M124 501H137M127 495L134 507M134 495L127 507", "M-7 592H7M-3 586L3 597M3 586L-3 597", "M200 643H213M203 638L209 649M209 638L203 649", "M290 645H302M293 640L299 650M299 640L293 650", "M-3 712H9M0 707L6 717M6 707L0 717", "M78 714H88M81 710L86 719M86 710L81 719", "M243 718H258M247 712L254 725M254 712L247 725", "M216 792H230M220 787L226 798M226 787L220 798", "M299 796H310M302 791L307 801M307 791L302 801"),
        intArrayOf(0x29FFFFFF.toInt(), 0xD9C4B5FD.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0xD9C4B5FD.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0xD97DD3FC.toInt(), 0xD97DD3FC.toInt(), 0xD97DD3FC.toInt(), 0x29FFFFFF.toInt(), 0xD97DD3FC.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0x29FFFFFF.toInt(), 0xD97DD3FC.toInt(), 0xD97DD3FC.toInt(), 0x29FFFFFF.toInt(), 0xD9C4B5FD.toInt()),
        floatArrayOf(1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f, 1.6f),
    )
}
