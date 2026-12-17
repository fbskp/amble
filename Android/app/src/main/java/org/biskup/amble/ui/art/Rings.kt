package org.biskup.amble.ui.art

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import org.biskup.amble.core.AnimalId

/**
 * Two rings (walks outside, minutes inside) with the companion's face in the middle, drawn on a plain Android
 * canvas so the app and the home screen widget (which can only show images) share one drawing.
 * [diameter] is the outer ring's size; the stroke extends half a line width beyond it.
 */
object Rings {
    private val teal = rgb(0.04, 0.35, 0.40)
    private val green = rgb(0.30, 0.78, 0.45)
    private val textTeal = rgb(0.10, 0.55, 0.58)
    private val mint = rgb(0.55, 0.90, 0.62)

    fun draw(canvas: Canvas, size: Float, walkProgress: Double, minuteProgress: Double, animal: AnimalId, trackColor: Int) {
        val diameter = size * 0.9f   // room for the strokes, which extend past the diameter
        val line = diameter * 0.107f
        val c = size / 2
        ring(canvas, c, diameter, line, walkProgress, teal, green, trackColor)
        ring(canvas, c, diameter * 0.747f, line, minuteProgress, textTeal, mint, trackColor)
        val face = diameter * 0.293f
        canvas.save()
        canvas.translate(c - face / 2, c - face / 2)
        animal.drawFace(Gfx(canvas), face.toDouble(), face.toDouble())
        canvas.restore()
    }

    private fun ring(canvas: Canvas, center: Float, diameter: Float, line: Float, progress: Double, from: Int, to: Int, track: Int) {
        val r = diameter / 2 - line / 2 + line / 2   // the stroke is centred on the diameter's edge, as on iOS
        val rect = RectF(center - r, center - r, center + r, center + r)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = line }
        paint.color = track
        canvas.drawOval(rect, paint)
        if (progress <= 0.0) return   // a zero-length arc would still show its round caps
        val p = progress.coerceIn(0.001, 1.0)
        // The paint's alpha also applies to a shader, so the faint track colour must not be left on it.
        paint.color = android.graphics.Color.BLACK
        paint.strokeCap = Paint.Cap.ROUND
        val sweepFraction = maxOf(p, 0.05).toFloat()
        // The round cap at the start reaches back past 12 o'clock, where a sweep gradient has its last colour. Switch back
        // to the first colour just before, or the ring starts with a light dot.
        paint.shader = if (sweepFraction < 0.9f) {
            SweepGradient(center, center, intArrayOf(from, to, to, from, from), floatArrayOf(0f, sweepFraction, 0.93f, 0.93f, 1f))
        } else {
            SweepGradient(center, center, intArrayOf(from, to, to), floatArrayOf(0f, sweepFraction, 1f))
        }
        canvas.save()
        canvas.rotate(-90f, center, center)
        canvas.drawArc(rect, 0f, (360 * p).toFloat(), false, paint)
        canvas.restore()
    }
}
