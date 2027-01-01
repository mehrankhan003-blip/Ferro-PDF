package com.pdftoolkit.rustapp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Real vector glyphs drawn with Canvas paths on a 24x24 grid — no letter
 * tiles, no emoji, no icon-font dependency. Every tool gets its own
 * recognisable white glyph inside its gradient tile; the same set covers
 * the small utility icons (search, shield, lock, chevrons, share...).
 *
 * Stroke-based, round caps/joins, so the set reads as one family at any
 * size from a 16dp trust-strip icon to the 64dp splash mark.
 */
class GlyphView(
    context: Context,
    private val glyph: String,
    private val glyphColor: Int = Color.WHITE,
    private val strokeUnits: Float = 2f
) : View(context) {

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = glyphColor
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = glyphColor
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val s = size / 24f
        val ox = (width - size) / 2f
        val oy = (height - size) / 2f
        stroke.strokeWidth = strokeUnits * s

        fun x(v: Float) = ox + v * s
        fun y(v: Float) = oy + v * s
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x(x1), y(y1), x(x2), y(y2), stroke)
        fun poly(vararg pts: Float, close: Boolean = false) {
            val path = Path()
            path.moveTo(x(pts[0]), y(pts[1]))
            var i = 2
            while (i < pts.size) {
                path.lineTo(x(pts[i]), y(pts[i + 1]))
                i += 2
            }
            if (close) path.close()
            canvas.drawPath(path, stroke)
        }
        fun rect(x1: Float, y1: Float, x2: Float, y2: Float, r: Float = 1.6f) =
            canvas.drawRoundRect(RectF(x(x1), y(y1), x(x2), y(y2)), r * s, r * s, stroke)
        fun circle(cx: Float, cy: Float, r: Float) =
            canvas.drawCircle(x(cx), y(cy), r * s, stroke)
        fun dot(cx: Float, cy: Float, r: Float) =
            canvas.drawCircle(x(cx), y(cy), r * s, fill)
        fun arc(x1: Float, y1: Float, x2: Float, y2: Float, start: Float, sweep: Float) =
            canvas.drawArc(RectF(x(x1), y(y1), x(x2), y(y2)), start, sweep, false, stroke)
        fun doc(x1: Float, y1: Float, x2: Float, y2: Float) {
            val fold = (x2 - x1) * 0.34f
            poly(x1, y1, x2 - fold, y1, x2, y1 + fold, x2, y2, x1, y2, close = true)
            poly(x2 - fold, y1, x2 - fold, y1 + fold, x2, y1 + fold)
        }

        when (glyph) {
            // ------------------------------------------------ brand / files
            "logo" -> {
                // FerroPDF mark: folded page with a bold iron F
                doc(6.5f, 3f, 17.5f, 21f)
                line(10f, 9f, 10f, 17.5f)
                line(10f, 9f, 15f, 9f)
                line(10f, 13f, 14f, 13f)
            }
            "file" -> {
                doc(6.5f, 3f, 17.5f, 21f)
                line(9.5f, 12.5f, 14.5f, 12.5f)
                line(9.5f, 16f, 13.5f, 16f)
            }
            "upload" -> {
                line(12f, 15.5f, 12f, 4.5f)
                poly(7.5f, 8.5f, 12f, 4f, 16.5f, 8.5f)
                poly(4.5f, 15f, 4.5f, 19f, 19.5f, 19f, 19.5f, 15f)
            }
            "download" -> {
                line(12f, 4f, 12f, 15f)
                poly(7.5f, 11f, 12f, 15.5f, 16.5f, 11f)
                line(4.5f, 19.5f, 19.5f, 19.5f)
            }
            "share" -> {
                circle(6f, 12f, 2.6f)
                circle(17.5f, 5.5f, 2.6f)
                circle(17.5f, 18.5f, 2.6f)
                line(8.3f, 10.8f, 15.2f, 6.7f)
                line(8.3f, 13.2f, 15.2f, 17.3f)
            }
            "check" -> poly(5f, 12.5f, 10f, 17.5f, 19f, 6.5f)
            "chevron-right" -> poly(9.5f, 5.5f, 16f, 12f, 9.5f, 18.5f)
            "chevron-left" -> poly(14.5f, 5.5f, 8f, 12f, 14.5f, 18.5f)
            "search" -> {
                circle(10.5f, 10.5f, 6.5f)
                line(15.5f, 15.5f, 20.5f, 20.5f)
            }

            // ------------------------------------------------ trust strip
            "no-upload" -> {
                line(12f, 14.5f, 12f, 5f)
                poly(8f, 8.5f, 12f, 4.5f, 16f, 8.5f)
                poly(5f, 14.5f, 5f, 19f, 19f, 19f, 19f, 14.5f)
                line(4f, 4f, 20f, 20f)
            }
            "user-check" -> {
                circle(10f, 7f, 3.4f)
                arc(4.5f, 13f, 15.5f, 20f, 180f, 180f)
                poly(15f, 18.5f, 17.2f, 20.7f, 21.2f, 16.2f)
            }
            "infinity" -> {
                val path = Path()
                path.moveTo(x(12f), y(12f))
                path.cubicTo(x(10f), y(8f), x(4f), y(6.5f), x(4f), y(12f))
                path.cubicTo(x(4f), y(17.5f), x(10f), y(16f), x(12f), y(12f))
                path.cubicTo(x(14f), y(8f), x(20f), y(6.5f), x(20f), y(12f))
                path.cubicTo(x(20f), y(17.5f), x(14f), y(16f), x(12f), y(12f))
                canvas.drawPath(path, stroke)
            }
            "shield" -> {
                val path = Path()
                path.moveTo(x(12f), y(3f))
                path.lineTo(x(19f), y(5.5f))
                path.lineTo(x(19f), y(11f))
                path.cubicTo(x(19f), y(16.5f), x(15.8f), y(19.5f), x(12f), y(21f))
                path.cubicTo(x(8.2f), y(19.5f), x(5f), y(16.5f), x(5f), y(11f))
                path.lineTo(x(5f), y(5.5f))
                path.close()
                canvas.drawPath(path, stroke)
                poly(9f, 11.8f, 11.2f, 14f, 15.2f, 9.3f)
            }

            // ------------------------------------------------------ tools
            "merge" -> {
                rect(2.8f, 3.5f, 10.2f, 13.5f)
                rect(13.8f, 3.5f, 21.2f, 13.5f)
                line(5f, 7.5f, 8f, 7.5f)
                line(16f, 7.5f, 19f, 7.5f)
                line(12f, 15f, 12f, 20.3f)
                poly(9.3f, 17.6f, 12f, 20.5f, 14.7f, 17.6f)
            }
            "pdf-to-word" -> {
                doc(3.5f, 4f, 13f, 20f)
                line(6.2f, 12f, 10.3f, 12f)
                line(6.2f, 15.5f, 9.3f, 15.5f)
                line(14.5f, 12f, 20.5f, 12f)
                poly(17.6f, 9.2f, 20.6f, 12f, 17.6f, 14.8f)
            }
            "word-to-pdf" -> {
                doc(6.5f, 2.8f, 17.5f, 15f)
                line(9.3f, 9.2f, 14.7f, 9.2f)
                line(9.3f, 12.2f, 13.2f, 12.2f)
                line(12f, 16.4f, 12f, 20.8f)
                poly(9.4f, 18.4f, 12f, 21f, 14.6f, 18.4f)
            }
            "split" -> {
                circle(6f, 6f, 2.6f)
                circle(6f, 18f, 2.6f)
                line(8.2f, 7.6f, 20f, 18f)
                line(8.2f, 16.4f, 20f, 6f)
            }
            "delete" -> {
                line(4f, 6.5f, 20f, 6.5f)
                poly(9.5f, 6.5f, 9.5f, 3.8f, 14.5f, 3.8f, 14.5f, 6.5f)
                poly(6f, 6.5f, 7f, 20f, 17f, 20f, 18f, 6.5f)
                line(10f, 10.5f, 10.4f, 16.5f)
                line(14f, 10.5f, 13.6f, 16.5f)
            }
            "reorder" -> {
                line(4f, 7f, 13f, 7f)
                line(4f, 12f, 13f, 12f)
                line(4f, 17f, 13f, 17f)
                line(18.5f, 5.5f, 18.5f, 18.5f)
                poly(15.8f, 8.2f, 18.5f, 5.3f, 21.2f, 8.2f)
                poly(15.8f, 15.8f, 18.5f, 18.7f, 21.2f, 15.8f)
            }
            "rotate" -> {
                arc(4.5f, 4.5f, 19.5f, 19.5f, -30f, 295f)
                poly(20.8f, 3.4f, 20.2f, 8.6f, 15.4f, 7.9f)
            }
            "watermark" -> {
                val path = Path()
                path.moveTo(x(12f), y(3.2f))
                path.cubicTo(x(12f), y(3.2f), x(5.6f), y(10.2f), x(5.6f), y(14.4f))
                path.cubicTo(x(5.6f), y(18f), x(8.4f), y(20.6f), x(12f), y(20.6f))
                path.cubicTo(x(15.6f), y(20.6f), x(18.4f), y(18f), x(18.4f), y(14.4f))
                path.cubicTo(x(18.4f), y(10.2f), x(12f), y(3.2f), x(12f), y(3.2f))
                canvas.drawPath(path, stroke)
                arc(8.6f, 12.6f, 15.4f, 19.4f, 60f, 110f)
            }
            "page-numbers" -> {
                line(10f, 4f, 8.4f, 20f)
                line(15.6f, 4f, 14f, 20f)
                line(4.6f, 9.2f, 19.6f, 9.2f)
                line(4f, 14.8f, 19f, 14.8f)
            }
            "metadata" -> {
                poly(4f, 4f, 12.5f, 4f, 20.5f, 12f, 12.5f, 20f, 4f, 12f, close = true)
                dot(8.2f, 8.2f, 1.7f)
            }
            "protect", "lock" -> {
                arc(7.8f, 3.8f, 16.2f, 12.2f, 180f, 180f)
                line(7.8f, 8f, 7.8f, 11f)
                line(16.2f, 8f, 16.2f, 11f)
                rect(5.5f, 10.8f, 18.5f, 20.5f, 2f)
                dot(12f, 14.6f, 1.7f)
                line(12f, 15.8f, 12f, 17.8f)
            }
            "unlock" -> {
                arc(7.8f, 3.2f, 16.2f, 11.6f, 180f, 155f)
                line(7.8f, 7.4f, 7.8f, 11f)
                rect(5.5f, 10.8f, 18.5f, 20.5f, 2f)
                dot(12f, 14.6f, 1.7f)
                line(12f, 15.8f, 12f, 17.8f)
            }
            "extract-text" -> {
                line(4.5f, 5.5f, 19.5f, 5.5f)
                line(4.5f, 10f, 19.5f, 10f)
                line(4.5f, 14.5f, 12.5f, 14.5f)
                circle(16.8f, 16.8f, 3.4f)
                line(19.3f, 19.3f, 21.5f, 21.5f)
            }
            "info" -> {
                circle(12f, 12f, 8.8f)
                dot(12f, 7.6f, 1.5f)
                line(12f, 11f, 12f, 16.6f)
            }
            "repair" -> {
                // Gear: hub circle + eight radial teeth.
                circle(12f, 12f, 3.6f)
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    val c = Math.cos(a).toFloat()
                    val s = Math.sin(a).toFloat()
                    line(12f + 6.1f * c, 12f + 6.1f * s, 12f + 8.4f * c, 12f + 8.4f * s)
                }
            }
            // ------------------------------------------------ navigation
            "home" -> {
                poly(4f, 11f, 12f, 4f, 20f, 11f)
                poly(6.5f, 9.5f, 6.5f, 20f, 17.5f, 20f, 17.5f, 9.5f)
                poly(10f, 20f, 10f, 14.5f, 14f, 14.5f, 14f, 20f)
            }
            "grid" -> {
                rect(4f, 4f, 10.5f, 10.5f, 2f)
                rect(13.5f, 4f, 20f, 10.5f, 2f)
                rect(4f, 13.5f, 10.5f, 20f, 2f)
                rect(13.5f, 13.5f, 20f, 20f, 2f)
            }
            "clock" -> {
                circle(12f, 12f, 8.8f)
                poly(12f, 7f, 12f, 12f, 15.8f, 14f)
            }
            "spark" -> {
                poly(12f, 3.5f, 13.8f, 10.2f, 20.5f, 12f, 13.8f, 13.8f,
                    12f, 20.5f, 10.2f, 13.8f, 3.5f, 12f, 10.2f, 10.2f, close = true)
            }
            "folder" -> {
                poly(3.5f, 7f, 9.5f, 7f, 11.5f, 9.5f, 20.5f, 9.5f,
                    20.5f, 18.5f, 3.5f, 18.5f, close = true)
            }
            "arrow-right" -> {
                line(4.5f, 12f, 19f, 12f)
                poly(14f, 6.5f, 19.5f, 12f, 14f, 17.5f)
            }
            "x" -> {
                line(6f, 6f, 18f, 18f)
                line(18f, 6f, 6f, 18f)
            }
            "eye" -> {
                val path = Path()
                path.moveTo(x(3f), y(12f))
                path.cubicTo(x(6f), y(6.5f), x(9f), y(5f), x(12f), y(5f))
                path.cubicTo(x(15f), y(5f), x(18f), y(6.5f), x(21f), y(12f))
                path.cubicTo(x(18f), y(17.5f), x(15f), y(19f), x(12f), y(19f))
                path.cubicTo(x(9f), y(19f), x(6f), y(17.5f), x(3f), y(12f))
                canvas.drawPath(path, stroke)
                circle(12f, 12f, 3f)
            }
            "github" -> {
                // Octocat mark: round head, ears, body (stroke family)
                circle(12f, 10.5f, 6.8f)
                poly(6.8f, 6.2f, 6.2f, 3.4f, 9.2f, 4.6f)
                poly(17.2f, 6.2f, 17.8f, 3.4f, 14.8f, 4.6f)
                dot(9.6f, 10.2f, 0.85f)
                dot(14.4f, 10.2f, 0.85f)
                poly(8.6f, 16.6f, 8.6f, 20.6f, 15.4f, 20.6f, 15.4f, 16.6f)
            }
            else -> {
                doc(6.5f, 3f, 17.5f, 21f)
                line(9.5f, 12.5f, 14.5f, 12.5f)
            }
        }
    }
}
