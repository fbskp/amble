package org.biskup.amble.ui.art

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.sqrt

/** A colour from 0...1 channels, like the iOS app's `Color(red:green:blue:)`. */
fun rgb(r: Double, g: Double, b: Double, a: Double = 1.0): Int =
    android.graphics.Color.argb((a * 255).toInt().coerceIn(0, 255), (r * 255).toInt().coerceIn(0, 255), (g * 255).toInt().coerceIn(0, 255), (b * 255).toInt().coerceIn(0, 255))

/** The same colour with its opacity scaled by [factor]. */
fun Int.opacity(factor: Double): Int {
    val a = ((this ushr 24) * factor).toInt().coerceIn(0, 255)
    return (a shl 24) or (this and 0x00FFFFFF)
}

val BLACK: Int = android.graphics.Color.BLACK
val WHITE: Int = android.graphics.Color.WHITE

fun ellipse(x: Number, y: Number, w: Number, h: Number): Path =
    Path().apply { addOval(RectF(x.toFloat(), y.toFloat(), x.toFloat() + w.toFloat(), y.toFloat() + h.toFloat()), Path.Direction.CW) }

fun rrect(x: Number, y: Number, w: Number, h: Number, r: Number): Path =
    Path().apply { addRoundRect(RectF(x.toFloat(), y.toFloat(), x.toFloat() + w.toFloat(), y.toFloat() + h.toFloat()), r.toFloat(), r.toFloat(), Path.Direction.CW) }

fun rect(x: Number, y: Number, w: Number, h: Number): Path =
    Path().apply { addRect(RectF(x.toFloat(), y.toFloat(), x.toFloat() + w.toFloat(), y.toFloat() + h.toFloat()), Path.Direction.CW) }

fun Path.move(x: Number, y: Number): Path { moveTo(x.toFloat(), y.toFloat()); return this }
fun Path.line(x: Number, y: Number): Path { lineTo(x.toFloat(), y.toFloat()); return this }
fun Path.quad(cx: Number, cy: Number, x: Number, y: Number): Path { quadTo(cx.toFloat(), cy.toFloat(), x.toFloat(), y.toFloat()); return this }
fun path(block: Path.() -> Unit): Path = Path().apply(block)

fun linear(x0: Number, y0: Number, x1: Number, y1: Number, vararg colors: Int): Shader =
    LinearGradient(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), colors, null, Shader.TileMode.CLAMP)

/** A radial gradient whose first colour fills everything inside [startRadius]. */
fun radial(cx: Number, cy: Number, startRadius: Number, endRadius: Number, vararg colors: Int): Shader {
    val s = (startRadius.toFloat() / endRadius.toFloat()).coerceIn(0f, 0.99f)
    val stops = FloatArray(colors.size) { i -> if (colors.size == 1) 0f else s + (1f - s) * i / (colors.size - 1) }
    return RadialGradient(cx.toFloat(), cy.toFloat(), endRadius.toFloat(), colors, stops, Shader.TileMode.CLAMP)
}

/**
 * A drawing surface with the vocabulary the iOS artwork is written in (fill, stroke, translate, rotate, scale,
 * and copies of the context that carry their own transform), on top of an Android canvas.
 */
class Gfx(val canvas: Canvas) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    fun fill(p: Path, color: Int) {
        paint.reset(); paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawPath(p, paint)
    }

    fun fill(p: Path, shader: Shader) {
        paint.reset(); paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = shader
        canvas.drawPath(p, paint)
    }

    fun stroke(p: Path, color: Int, width: Number, cap: Paint.Cap = Paint.Cap.ROUND, join: Paint.Join = Paint.Join.ROUND) {
        paint.reset(); paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width.toFloat()
        paint.strokeCap = cap
        paint.strokeJoin = join
        paint.color = color
        canvas.drawPath(p, paint)
    }

    fun stroke(p: Path, shader: Shader, width: Number, cap: Paint.Cap = Paint.Cap.ROUND) {
        paint.reset(); paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width.toFloat()
        paint.strokeCap = cap
        paint.strokeJoin = Paint.Join.ROUND
        paint.shader = shader
        canvas.drawPath(p, paint)
    }

    /** Text centred on a point (the sleeping animals' z's). */
    fun text(s: String, x: Number, y: Number, size: Number, color: Int) {
        textPaint.textSize = size.toFloat()
        textPaint.color = color
        canvas.drawText(s, x.toFloat(), y.toFloat() + size.toFloat() * 0.35f, textPaint)
    }

    fun translate(x: Number, y: Number) = canvas.translate(x.toFloat(), y.toFloat())
    fun scale(x: Number, y: Number) = canvas.scale(x.toFloat(), y.toFloat())
    fun rotateRadians(r: Number) = canvas.rotate(Math.toDegrees(r.toDouble()).toFloat())
    fun rotateDegrees(d: Number) = canvas.rotate(d.toFloat())
    fun clip(p: Path) { canvas.clipPath(p) }

    /** Like `var copy = ctx` in the iOS code: whatever [block] transforms or clips is undone afterwards. */
    inline fun scoped(block: Gfx.() -> Unit) {
        val saved = canvas.save()
        try { block() } finally { canvas.restoreToCount(saved) }
    }

    /** Like `drawLayer { clip(to:) ... }`. */
    inline fun clipped(p: Path, block: Gfx.() -> Unit) = scoped { clip(p); block() }
}

/** A limb that is thicker at the body than at the foot, with round ends. */
fun Gfx.tapered(ax: Double, ay: Double, bx: Double, by: Double, startWidth: Double, endWidth: Double, color: Int) {
    val dx = bx - ax
    val dy = by - ay
    val len = maxOf(0.001, sqrt(dx * dx + dy * dy))
    val nx = -dy / len
    val ny = dx / len
    val r0 = startWidth / 2
    val r1 = endWidth / 2
    val p = Path()
    p.move(ax + nx * r0, ay + ny * r0)
    p.line(bx + nx * r1, by + ny * r1)
    p.line(bx - nx * r1, by - ny * r1)
    p.line(ax - nx * r0, ay - ny * r0)
    p.close()
    // Three separate fills: in one path the overlapping parts could cancel each other out.
    fill(p, color)
    fill(ellipse(ax - r0, ay - r0, startWidth, startWidth), color)
    fill(ellipse(bx - r1, by - r1, endWidth, endWidth), color)
}
