package com.mustafaadsiz.elektronkatman

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Kamera görüntüsünün üzerine çekirdeği, 4 katman halkasını ve bulunan şekerleri çizer. */
class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    /** ring: 1..4 katman, 5 = halkaların dışı */
    class Marker(val x: Float, val y: Float, val r: Float, val count: Int, val ring: Int)

    var center: PointF? = null
    var spacing: Float = 0f
    var showRings: Boolean = false
    var symbolBox: RectF? = null
    var markers: List<Marker> = emptyList()
    /** index 1..4 */
    var ringCounts: IntArray? = null
    /** index 1..4 */
    var ringOk: BooleanArray? = null

    private val dp = resources.displayMetrics.density

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 7f * dp
        color = Color.argb(140, 0, 0, 0)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f * dp
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 15f * dp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * dp
        color = Color.rgb(255, 214, 10)
    }

    private val white = Color.WHITE
    private val green = Color.rgb(46, 204, 113)
    private val red = Color.rgb(231, 76, 60)
    private val orange = Color.rgb(243, 156, 18)
    private val yellow = Color.rgb(255, 214, 10)

    private fun ringColor(i: Int): Int {
        val ok = ringOk ?: return white
        return if (ok[i]) green else red
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        symbolBox?.let { canvas.drawRoundRect(it, 8f * dp, 8f * dp, boxPaint) }

        val c = center ?: return
        if (!showRings || spacing <= 0f) return

        // Çekirdek
        val nr = spacing * 0.5f
        canvas.drawCircle(c.x, c.y, nr, shadowPaint)
        ringPaint.color = yellow
        canvas.drawCircle(c.x, c.y, nr, ringPaint)

        // Katmanlar
        for (i in 1..4) {
            val r = spacing * i
            val col = ringColor(i)
            canvas.drawCircle(c.x, c.y, r, shadowPaint)
            ringPaint.color = col
            canvas.drawCircle(c.x, c.y, r, ringPaint)

            // Katman numarası (üstte)
            val ly = c.y - r
            fillPaint.color = Color.argb(210, 0, 0, 0)
            canvas.drawCircle(c.x, ly, 12f * dp, fillPaint)
            textPaint.color = col
            canvas.drawText("$i", c.x, ly + 5f * dp, textPaint)

            // Sayılan şeker sayısı (sağ üstte)
            ringCounts?.let { counts ->
                val ang = Math.toRadians(-40.0)
                val bx = c.x + r * cos(ang).toFloat()
                val by = c.y + r * sin(ang).toFloat()
                fillPaint.color = col
                canvas.drawCircle(bx, by, 15f * dp, fillPaint)
                textPaint.color = Color.WHITE
                canvas.drawText("${counts[i]}", bx, by + 5f * dp, textPaint)
            }
        }

        // Bulunan şekerler
        for (m in markers) {
            val col = if (m.ring in 1..4) ringColor(m.ring) else orange
            ringPaint.color = col
            canvas.drawCircle(m.x, m.y, max(m.r + 3f * dp, 10f * dp), ringPaint)
            if (m.count > 1) {
                textPaint.color = col
                canvas.drawText("×${m.count}", m.x, m.y - m.r - 8f * dp, textPaint)
            }
        }
    }
}
