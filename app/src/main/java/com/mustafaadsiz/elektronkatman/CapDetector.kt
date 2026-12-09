package com.mustafaadsiz.elektronkatman

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Kamera görüntüsünü (PreviewView'den alınan, ekranla aynı koordinatlardaki bitmap) küçültür,
 * halkaların çevresini keser ve sayımı [CapCore]'a yaptırır. Sonuçları ekran koordinatlarına çevirir.
 */
object CapDetector {

    class Detection(
        val count: CountResult,
        val markers: List<OverlayView.Marker>
    )

    /** İşleme ölçeğinde halka aralığı (piksel) */
    private const val PROC_SPACING = 48f

    fun detect(src: Bitmap, viewW: Int, viewH: Int, cx: Float, cy: Float, spacing: Float): Detection {
        // ekran (view) → küçültülmüş görüntü ölçeği (bir küp şeker ~30–40 piksel olur)
        val srcPerView = src.width.toFloat() / viewW
        val k = min(1f, PROC_SPACING / (spacing * srcPerView))
        val pw = max(8, (src.width * k).roundToInt())
        val ph = max(8, (src.height * k).roundToInt())
        val small = if (pw == src.width && ph == src.height) src else Bitmap.createScaledBitmap(src, pw, ph, true)
        val kx = pw.toFloat() / viewW
        val ky = ph.toFloat() / viewH
        val ps = spacing * (kx + ky) / 2f
        val pcx = cx * kx
        val pcy = cy * ky

        // Halkaların çevresindeki bölgeyi kes
        val roi = ps * (CapCore.ROI_FACTOR + 0.2f)
        val x0 = max(0, floor(pcx - roi).toInt())
        val y0 = max(0, floor(pcy - roi).toInt())
        val x1 = min(pw - 1, ceil(pcx + roi).toInt())
        val y1 = min(ph - 1, ceil(pcy + roi).toInt())
        if (x1 - x0 < 4 || y1 - y0 < 4) {
            return Detection(CountResult(IntArray(6), 0, 1f), emptyList())
        }
        val w = x1 - x0 + 1
        val h = y1 - y0 + 1
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, x0, y0, w, h)

        val r = CapCore.analyze(px, w, h, pcx - x0, pcy - y0, ps)

        val markers = r.blobs.map { b ->
            OverlayView.Marker(
                x = (b.x + x0) / kx,
                y = (b.y + y0) / ky,
                r = b.r / ((kx + ky) / 2f),
                count = b.count,
                ring = b.band
            )
        }
        return Detection(CountResult(r.perBand, r.perBand[5], r.sizeRatio), markers)
    }
}
