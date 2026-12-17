package org.biskup.amble.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import org.biskup.amble.core.AnimalId
import org.biskup.amble.core.WalkSession
import org.biskup.amble.data.Units
import org.biskup.amble.data.tr
import org.biskup.amble.ui.art.Gfx
import org.biskup.amble.ui.art.drawFace
import org.biskup.amble.ui.art.rgb
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a finished walk looks like when it is shared: a picture with the numbers, and a plain text for apps that only take text. */
object WalkShare {
    fun emoji(a: AnimalId) = when (a) {
        AnimalId.Sloth -> "🦥"; AnimalId.Snail -> "🐌"; AnimalId.Tortoise -> "🐢"
        AnimalId.Koala -> "🐨"; AnimalId.Capybara -> "🐾"; AnimalId.Penguin -> "🐧"
    }

    fun text(c: Context, walk: WalkSession, units: Units, animal: AnimalId): String =
        c.tr("Walked %@ in %@ with Amble %@", units.distance(walk.distanceMeters), WalkFormat.duration(c, walk.activeSeconds), emoji(animal))

    fun title(c: Context, walk: WalkSession, units: Units): String = c.tr("Walk of %@", units.distance(walk.distanceMeters))

    /** Renders the card at 1080 x 1350 pixels, a size social apps show without cropping, and returns it as a PNG. */
    fun png(c: Context, walk: WalkSession, units: Units, animal: AnimalId): ByteArray {
        val w = 1080; val h = 1350
        val s = w / 360f
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), rgb(0.04, 0.35, 0.40), rgb(0.30, 0.78, 0.45), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null

        fun text(t: String, cx: Float, baseline: Float, size: Float, bold: Boolean, alpha: Int = 255, maxWidth: Float = w - 72f * 1) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(alpha, 255, 255, 255)
                typeface = Typeface.create(if (bold) "sans-serif" else "sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL)
                textAlign = Paint.Align.CENTER; textSize = size * s
            }
            while (p.measureText(t) > maxWidth && p.textSize > 12f) p.textSize -= 2f
            canvas.drawText(t, cx, baseline, p)
        }

        // The face on a white disc.
        val cx = w / 2f
        val faceTop = 100f * s
        paint.color = android.graphics.Color.argb(235, 255, 255, 255)
        paint.setShadowLayer(10f * s, 0f, 5f * s, android.graphics.Color.argb(50, 0, 0, 0))
        canvas.drawCircle(cx, faceTop + 48f * s, 48f * s, paint)
        paint.clearShadowLayer()
        canvas.save(); canvas.translate(cx - 48f * s, faceTop)
        animal.drawFace(Gfx(canvas), 96.0 * s, 96.0 * s)
        canvas.restore()

        val zone = ZoneId.systemDefault()
        text(walk.start.atZone(zone).format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())), cx, faceTop + 96f * s + 40f * s, 16f, false, 217)
        text(units.distance(walk.distanceMeters), cx, faceTop + 96f * s + 40f * s + 80f * s, 68f, true, maxWidth = w - 144f * s / 3 * 3)

        // Three tiles.
        val tiles = listOf(
            c.tr("Time") to WalkFormat.durationMinutes(walk.activeSeconds),
            c.tr("Average speed") to units.speedText(walk.averageSpeedKmh),
            c.tr("Energy") to "${Math.round(walk.energyKcal)} kcal",
        )
        val gap = 10f * s; val margin = 20f * s
        val tw = (w - 2 * margin - 2 * gap) / 3
        val top = faceTop + 96f * s + 40f * s + 80f * s + 22f * s
        val th = 62f * s
        tiles.forEachIndexed { i, (title, value) ->
            val left = margin + i * (tw + gap)
            paint.color = android.graphics.Color.argb(41, 255, 255, 255)
            canvas.drawRoundRect(RectF(left, top, left + tw, top + th), 14f * s, 14f * s, paint)
            text(value, left + tw / 2, top + 28f * s, 17f, true, maxWidth = tw - 12f * s)
            text(title, left + tw / 2, top + 48f * s, 12f, false, 204, maxWidth = tw - 12f * s)
        }
        // Footer.
        text("Amble  ·  " + c.tr("Slow and steady."), cx, h - 24f * s - 2f * s, 17f, true)

        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
