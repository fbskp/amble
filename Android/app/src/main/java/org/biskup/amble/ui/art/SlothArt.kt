package org.biskup.amble.ui.art

import android.graphics.Paint
import android.graphics.Path
import org.biskup.amble.core.AnimalId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/** Everything the drawing needs for one frame. */
data class SlothPose(
    val phase: Double = 0.0,   // walk cycle position (repeats every 1.0)
    val walk: Double = 0.0,    // 0 = standing still ... 1 = full stride
    val awake: Double = 1.0,   // 0 = asleep ... 1 = awake
    val time: Double = 0.0,    // seconds, drives blinking, breathing and the floating z's
)

data class P(val x: Double, val y: Double)

const val DESIGN_WIDTH = 320.0
const val DESIGN_HEIGHT = 210.0

/** Scales and centres the 320 x 210 design space into [width] x [height] pixels. */
fun Gfx.fit(width: Double, height: Double) {
    val scale = min(width / DESIGN_WIDTH, height / DESIGN_HEIGHT)
    translate((width - DESIGN_WIDTH * scale) / 2, (height - DESIGN_HEIGHT * scale) / 2)
    scale(scale, scale)
}

fun blinking(pose: SlothPose): Boolean = (pose.time / 4.5).mod(1.0) < 0.035

fun Gfx.sleepyEye(x: Double, y: Double, color: Int) {
    val lid = path { move(x - 5, y); quad(x, y + 4, x + 5, y) }
    stroke(lid, color, 2)
}

val eyeInk = rgb(0.13, 0.10, 0.09)

/** A round dark eye with two highlights. [ring] adds a light rim, for eyes that sit on dark fur. */
fun Gfx.shinyEye(x: Double, y: Double, radius: Double, ring: Int? = null) {
    val r = radius
    if (ring != null) fill(ellipse(x - r, y - r, 2 * r, 2 * r), ring)
    val e = if (ring == null) r else r * 0.8
    fill(ellipse(x - e, y - e, 2 * e, 2 * e), eyeInk)
    fill(ellipse(x - e * 0.55, y - e * 0.70, e * 0.62, e * 0.62), WHITE)
    fill(ellipse(x + e * 0.15, y + e * 0.20, e * 0.30, e * 0.30), WHITE.opacity(0.7))
}

fun Gfx.blush(x: Double, y: Double, width: Double) {
    fill(ellipse(x - width / 2, y - width * 0.28, width, width * 0.56), rgb(0.96, 0.56, 0.52, 0.42))
}

/** Three z's drifting up and to the right while the animal sleeps. */
fun Gfx.drawZs(pose: SlothPose, fromX: Double, fromY: Double) {
    for (i in 0 until 3) {
        val t = (pose.time * 0.35 + i / 3.0).mod(1.0)
        text("z", fromX + t * 26, fromY - t * 38, 11 + t * 11, SlothArt.beltStripe.opacity(sin(PI * t) * 0.9))
    }
}

/** Flat, minimal sloth walking on a belt, side view, facing right. Drawn in a fixed 320x210 design space. */
object SlothArt {
    val fur = rgb(0.70, 0.61, 0.51)
    val furDark = rgb(0.55, 0.47, 0.39)
    val face = rgb(0.94, 0.90, 0.82)
    val mask = rgb(0.27, 0.21, 0.19)
    val claw = rgb(0.95, 0.91, 0.82)
    val beltLight = rgb(0.08, 0.36, 0.40)
    val belt = rgb(0.05, 0.27, 0.31)
    val beltStripe = rgb(0.30, 0.78, 0.45)

    const val strideAmplitude = 0.42
    /** Belt travel in design pixels per walk cycle, so stripes keep pace with the planted feet. */
    const val beltPixelsPerCycle = 2 * strideAmplitude * 50 / 0.6

    /** Limb angle and foot lift for a cycle position: slow backward stance (60%), quick lifted swing (40%). */
    fun limb(phase: Double, walk: Double): Pair<Double, Double> {
        val p = phase - floor(phase)
        val a = strideAmplitude
        if (p < 0.6) return (a * (1 - 2 * p / 0.6) * walk) to 0.0
        val q = (p - 0.6) / 0.4
        val eased = q * q * (3 - 2 * q)
        return (a * (-1 + 2 * eased) * walk) to (sin(PI * q) * 9 * walk)
    }

    fun draw(g: Gfx, width: Double, height: Double, pose: SlothPose) = with(g) {
        fit(width, height)
        drawBelt(pose)

        // Asleep: the sloth sinks down onto the belt (legs fold) and breathes slowly.
        val sag = 16 * (1 - pose.awake)
        val bob = sin(pose.phase * 4 * PI) * 2.0 * pose.walk + sin(pose.time * 1.4) * 1.2 * (1 - pose.awake) + sag

        // Soft shadow on the belt.
        fill(ellipse(60, 172, 190, 9), BLACK.opacity(0.18))

        val frontPivot = P(196.0, 126 + bob)
        val backPivot = P(104.0, 128 + bob)
        val frontLength = 52 - sag
        val backLength = 50 - sag

        // Far-side limbs first (darker), then body, then near-side limbs.
        drawLimb(backPivot, backLength, pose.phase + 0.0, pose, furDark, 16.0)
        drawLimb(frontPivot, frontLength, pose.phase + 0.5, pose, furDark, 16.0)

        fill(ellipse(65, 62 + bob, 150, 78), fur)

        drawLimb(backPivot, backLength, pose.phase + 0.5, pose, fur, 17.0)
        drawLimb(frontPivot, frontLength, pose.phase + 0.0, pose, fur, 17.0)

        drawHead(pose, bob)
        if (pose.awake < 0.5) drawZs(pose, 262.0, 52.0)
    }

    fun Gfx.drawBelt(pose: SlothPose, pixelsPerCycle: Double = beltPixelsPerCycle) {
        val x = 18.0; val y = 176.0; val w = 284.0; val h = 20.0
        val shape = rrect(x, y, w, h, 10)
        fill(shape, linear(0, y, 0, y + h, beltLight, belt))
        clipped(shape) {
            val spacing = 36.0
            val offset = (-(pose.phase * pixelsPerCycle)).rem(spacing)
            var sx = x + offset - spacing
            while (sx < x + w + spacing) {
                fill(rect(sx, y, 12, h), beltStripe.opacity(0.35))
                sx += spacing
            }
            // A thin sheen along the top edge gives the belt some thickness.
            fill(rect(x, y + 2, w, 2.5), WHITE.opacity(0.10))
        }
    }

    private fun Gfx.drawLimb(pivot: P, length: Double, phase: Double, pose: SlothPose, color: Int, width: Double) {
        val (angle, lift) = limb(phase, pose.walk)
        val fx = pivot.x + length * sin(angle)
        val fy = pivot.y + length * cos(angle) - lift
        // Three little claws, light so they show against the belt; drawn first so the paw sits on top of their roots.
        for (i in -1..1) {
            val c = path { move(fx + i * 3.5, fy + 3); line(fx + i * 3.5 + 2.5, fy + 11) }
            stroke(c, claw, 2.4)
        }
        stroke(path { move(pivot.x, pivot.y); line(fx, fy) }, color, width)
    }

    fun Gfx.drawHead(pose: SlothPose, bob: Double) = scoped {
        val sag = 16 * (1 - pose.awake)
        // bob already contains the sag; the head follows the body fully down but bobs less.
        translate(224, 80 + (bob - sag) * 0.6 + sag)
        val nod = sin(pose.phase * 2 * PI) * 0.03 * pose.walk + (1 - pose.awake) * 0.2
        rotateRadians(nod)

        fill(ellipse(-32, -32, 64, 64), fur)
        fill(ellipse(-12, -20, 50, 44), face)

        // Eye mask, tilted like a sloth's.
        scoped {
            translate(10, -5)
            rotateDegrees(-22)
            fill(ellipse(-14, -7.5, 28, 15), mask)
        }

        if (pose.awake >= 0.5 && !blinking(pose)) {
            shinyEye(13.0, -6.8, 4.2, ring = face)
        } else {
            stroke(path { move(6, -6); quad(12.5, -1.5, 19, -6) }, face, 2)
        }

        blush(9.0, 10.0, 12.0)
        fill(ellipse(28, 1, 12.5, 9.5), mask)
        fill(ellipse(31, 2.6, 4.5, 2.4), WHITE.opacity(0.35))
        stroke(path { move(19, 16); quad(26.5, 22.5, 34, 13.5) }, mask, 2)
    }

    /** Just the head, centred and scaled to fit; used for small icons. */
    fun drawFace(g: Gfx, width: Double, height: Double, pose: SlothPose = SlothPose(0.0, 0.0, 1.0, 1.0)) = with(g) {
        val s = min(width, height) / 78
        translate(width / 2 - 4 * s, height / 2)
        scale(s, s)
        translate(-224, -80)   // drawHead positions the head at (224, 80)
        drawHead(pose, 0.0)
    }
}

/** Tortoise, side view, facing right. Short legs, a domed shell, and a head that tucks in while asleep. */
object TortoiseArt {
    val shellLight = rgb(0.50, 0.63, 0.36)
    val shell = rgb(0.33, 0.45, 0.26)
    val shellDark = rgb(0.24, 0.34, 0.19)
    val rim = rgb(0.86, 0.80, 0.60)
    val rimShade = rgb(0.74, 0.67, 0.47)
    val skinLight = rgb(0.76, 0.79, 0.52)
    val skin = rgb(0.66, 0.70, 0.43)
    val skinDark = rgb(0.52, 0.56, 0.34)
    val ink = rgb(0.20, 0.18, 0.14)

    const val legLength = 28.0
    /** Feet travel about 2 * legLength * sin(strideAmplitude) per cycle; the belt moves the same distance. */
    val beltPixelsPerCycle = 2 * legLength * sin(SlothArt.strideAmplitude)

    fun draw(g: Gfx, width: Double, height: Double, pose: SlothPose) = with(g) {
        fit(width, height)
        with(SlothArt) { drawBelt(pose, beltPixelsPerCycle) }

        val sag = 7 * (1 - pose.awake)
        val bob = sin(pose.phase * 4 * PI) * 1.4 * pose.walk + sin(pose.time * 1.2) * 0.8 * (1 - pose.awake) + sag
        val length = legLength - sag
        val reach = 0.1 + 0.9 * pose.awake   // how far the head sticks out

        fill(ellipse(60, 170, 190, 8), BLACK.opacity(0.18))

        val frontPivot = P(194.0, 144 + sag * 0.3)
        val backPivot = P(106.0, 144 + sag * 0.3)
        drawLimb(backPivot, length, pose.phase, pose, skinDark, false)
        drawLimb(frontPivot, length, pose.phase + 0.5, pose, skinDark, false)

        // Tail and head, behind the shell so that a tucked-in head disappears into it.
        val tail = path {
            move(84, 134 + bob); quad(64, 134 + bob, 52, 146 + bob); quad(68, 150 + bob, 84, 148 + bob); close()
        }
        fill(tail, skin)
        val headCentre = P(204 + 36 * reach, 120 + bob * 0.8 + (1 - reach) * 14)
        drawHead(headCentre, pose, P(190.0, 128 + bob))

        // The near legs also go behind the shell, which then sits on top of them.
        drawLimb(backPivot, length, pose.phase + 0.5, pose, skin, true)
        drawLimb(frontPivot, length, pose.phase, pose, skin, true)

        drawShell(bob)

        if (pose.awake < 0.5) drawZs(pose, 252.0, 70.0)
    }

    private fun Gfx.drawShell(bob: Double) {
        // A dome with a flat base: the top of a tall ellipse, cut off where the rim starts.
        val dome = ellipse(64, 58 + bob, 172, 150).also { it.op(rect(0, 0, 320, 146 + bob), Path.Op.INTERSECT) }
        fill(dome, linear(120, 58 + bob, 170, 146 + bob, shellLight, shell))
        clipped(dome) {
            val cx = 150.0
            val cy = 100 + bob
            val hex = Path()
            for (i in 0 until 6) {
                val a = i * PI / 3
                val px = cx + 28 * cos(a)
                val py = cy + 24 * sin(a)
                if (i == 0) hex.move(px, py) else hex.line(px, py)
                stroke(path { move(px, py); line(cx + 130 * cos(a), cy + 110 * sin(a)) }, shellDark.opacity(0.85), 2.6)
            }
            hex.close()
            fill(hex, shellDark.opacity(0.38))
            stroke(hex, shellDark.opacity(0.85), 2.6)
            // A soft highlight where the light hits the dome.
            scoped {
                translate(112, 84 + bob)
                rotateDegrees(-32)
                fill(ellipse(-24, -8, 48, 16), WHITE.opacity(0.16))
            }
        }
        // Lighter rim along the bottom edge, divided into plates.
        val rx = 64.0; val ry = 135 + bob; val rw = 172.0; val rh = 15.0
        val rimPath = rrect(rx, ry, rw, rh, 7.5)
        fill(rimPath, linear(0, ry, 0, ry + rh, rim, rimShade))
        clipped(rimPath) {
            var x = rx + 21.5
            while (x < rx + rw - 10) {
                fill(rect(x - 1, ry, 2, rh), shellDark.opacity(0.22))
                x += 21.5
            }
        }
    }

    private fun Gfx.drawLimb(pivot: P, length: Double, phase: Double, pose: SlothPose, color: Int, nails: Boolean) {
        val (angle, lift) = SlothArt.limb(phase, pose.walk)
        val fx = pivot.x + length * sin(angle)
        val fy = pivot.y + length * cos(angle) - lift
        tapered(pivot.x, pivot.y, fx, fy, 23.0, 20.0, color)
        if (!nails) return
        for (i in 0 until 3) fill(ellipse(fx - 3.5 + i * 5, fy + 4.5, 3.6, 4.6), rim)
    }

    private fun Gfx.drawHead(c: P, pose: SlothPose, neckFrom: P) {
        stroke(path { move(neckFrom.x, neckFrom.y); line(c.x, c.y) }, skin, 24)
        fill(ellipse(c.x - 22, c.y - 18, 45, 36), linear(0, c.y - 16, 0, c.y + 18, skinLight, skin))
        face(c, pose)
    }

    private fun Gfx.face(c: P, pose: SlothPose) {
        if (pose.awake >= 0.5 && !blinking(pose)) shinyEye(c.x + 8, c.y - 5, 4.6) else sleepyEye(c.x + 8, c.y - 5, ink)
        blush(c.x + 3, c.y + 6, 10.0)
        stroke(path { move(c.x + 7, c.y + 8); quad(c.x + 14, c.y + 13, c.x + 20, c.y + 5) }, ink, 2)
        fill(ellipse(c.x + 17, c.y - 5, 2.6, 2), ink.opacity(0.55))
    }

    fun drawFace(g: Gfx, width: Double, height: Double) = with(g) {
        val s = min(width, height) / 78
        translate(width / 2 + 5 * s, height / 2 + 2 * s)
        scale(s, s)
        // The shell dome behind, the head in front of it.
        val dome = ellipse(-38, -32, 58, 54)
        fill(dome, linear(-30, -32, 0, 22, shellLight, shell))
        clipped(dome) {
            val hex = Path()
            for (i in 0 until 6) {
                val a = i * PI / 3
                val px = -14 + 11 * cos(a)
                val py = -8 + 10 * sin(a)
                if (i == 0) hex.move(px, py) else hex.line(px, py)
            }
            hex.close()
            fill(hex, shellDark.opacity(0.38))
            stroke(hex, shellDark.opacity(0.85), 3)
        }
        fill(ellipse(-11, -9, 45, 36), linear(0, -7, 0, 27, skinLight, skin))
        face(P(11.0, 9.0), SlothPose(0.0, 0.0, 1.0, 1.0))
    }
}

/** Snail, side view, facing right. It glides on a rippling foot and its eye stalks droop when it sleeps. */
object SnailArt {
    val shellLight = rgb(0.95, 0.65, 0.42)
    val shell = rgb(0.84, 0.48, 0.30)
    val shellEdge = rgb(0.72, 0.38, 0.24)
    val swirl = rgb(0.60, 0.29, 0.19)
    val skinLight = rgb(0.90, 0.85, 0.69)
    val skin = rgb(0.82, 0.76, 0.58)
    val skinDark = rgb(0.68, 0.61, 0.45)
    val ink = rgb(0.22, 0.17, 0.14)

    const val rippleSpacing = 22.0
    const val beltPixelsPerCycle = rippleSpacing

    fun draw(g: Gfx, width: Double, height: Double, pose: SlothPose) = with(g) {
        fit(width, height)
        with(SlothArt) { drawBelt(pose, beltPixelsPerCycle) }

        val sag = 4 * (1 - pose.awake)
        val sway = sin(pose.phase * 2 * PI) * 1.5 * pose.walk
        val rise = sin(pose.time * 1.2) * 0.8 * (1 - pose.awake)

        fill(ellipse(50, 171, 202, 8), BLACK.opacity(0.18))

        // Foot: flat underneath, with a tail that tapers to a point, and ripples running along it while it moves.
        val top = 150 + sag
        val foot = path {
            move(44, 172); quad(66, top + 1, 92, top); line(236, top)
            quad(248, top, 248, 161 + sag / 2); quad(248, 172, 237, 172); close()
        }
        val skinShade = linear(0, 110, 0, 172, skinLight, skin)
        fill(foot, skinShade)
        clipped(foot) {
            var x = 62 - rippleSpacing + (pose.phase * rippleSpacing).rem(rippleSpacing)
            while (x < 250) {
                stroke(path { move(x, 152 + sag); quad(x + 7 * pose.walk, 162, x, 172) }, skinDark.opacity(0.55 * pose.walk), 2.4)
                x += rippleSpacing
            }
        }

        // Neck and head.
        val head = P(242 + sway, 118 + sag + rise)
        stroke(path { move(220, 160 + sag); quad(246, 150, head.x, head.y) }, skinShade, 26)
        drawStalks(head, pose)
        fill(ellipse(head.x - 16, head.y - 15, 36, 30), skinLight)
        blush(head.x + 1, head.y + 5, 10.0)
        stroke(path { move(head.x + 6, head.y + 6); quad(head.x + 11.5, head.y + 11, head.x + 17, head.y + 3.5) }, ink, 2)

        drawShell(136.0, 108 + sag + rise)
        if (pose.awake < 0.5) drawZs(pose, 262.0, 52.0)
    }

    private fun Gfx.drawStalks(head: P, pose: SlothPose) {
        val len = 10 + 28 * pose.awake
        listOf(-2.0, 11.0).forEachIndexed { i, dx ->
            val bx = head.x + dx
            val by = head.y - 10
            val wobble = sin(pose.time * 1.6 + i) * 2 * pose.awake
            // Awake: stalks point up and slightly forward; asleep: they flop forward and down.
            val tx = bx + 8 + 14 * (1 - pose.awake) + wobble
            val ty = by - len * pose.awake + 8 * (1 - pose.awake)
            val color = if (i == 0) skin else skinLight
            stroke(path { move(bx, by); quad(bx + 2, (by + ty) / 2, tx, ty) }, color, 5)
            fill(ellipse(tx - 6.5, ty - 6.5, 13, 13), color)
            if (pose.awake >= 0.5 && !blinking(pose)) shinyEye(tx + 1.5, ty - 0.5, 3.8) else sleepyEye(tx, ty, ink)
        }
    }

    private fun Gfx.drawShell(cx: Double, cy: Double) {
        val disc = ellipse(cx - 52, cy - 50, 104, 100)
        fill(disc, radial(cx - 16, cy - 20, 4, 82, shellLight, shell, shellEdge))
        // The spiral grows thicker as it winds outwards.
        val end = 9.2
        val step = 0.15
        var t = 0.0
        fun at(t: Double): P {
            val r = 3 + t * 4.6
            return P(cx + r * cos(t + 0.6), cy + r * sin(t + 0.6))
        }
        while (t < end) {
            val a = at(t)
            val b = at(min(end, t + step))
            stroke(path { move(a.x, a.y); line(b.x, b.y) }, swirl, 2.6 + 3.4 * t / end)
            t += step
        }
        clipped(disc) {
            translate(cx - 24, cy - 30)
            rotateDegrees(-38)
            fill(ellipse(-15, -6, 30, 12), WHITE.opacity(0.28))
        }
    }

    fun drawFace(g: Gfx, width: Double, height: Double) = with(g) {
        // The stalks reach up to about y = -47, so fit the whole figure (-47...26) with a small margin.
        val s = min(width, height) / 82
        translate(width / 2, height / 2 + 10.5 * s)
        scale(s, s)
        drawStalks(P(-2.0, 4.0), SlothPose(0.0, 0.0, 0.9, 1.0))
        fill(ellipse(-26, -16, 52, 42), linear(0, -14, 0, 26, skinLight, skin))
        blush(-15.0, 9.0, 11.0)
        blush(15.0, 9.0, 11.0)
        stroke(path { move(-9, 12); quad(0, 21, 9, 12) }, ink, 2.2)
    }
}

/** The animals that can walk on the belt, drawn for the Walk screen or as a small face. */
fun AnimalId.draw(g: Gfx, width: Double, height: Double, pose: SlothPose) = when (this) {
    AnimalId.Sloth -> SlothArt.draw(g, width, height, pose)
    AnimalId.Snail -> SnailArt.draw(g, width, height, pose)
    AnimalId.Tortoise -> TortoiseArt.draw(g, width, height, pose)
    AnimalId.Koala -> KoalaArt.draw(g, width, height, pose)
    AnimalId.Capybara -> CapybaraArt.draw(g, width, height, pose)
    AnimalId.Penguin -> PenguinArt.draw(g, width, height, pose)
}

fun AnimalId.drawFace(g: Gfx, width: Double, height: Double) = when (this) {
    AnimalId.Sloth -> SlothArt.drawFace(g, width, height)
    AnimalId.Snail -> SnailArt.drawFace(g, width, height)
    AnimalId.Tortoise -> TortoiseArt.drawFace(g, width, height)
    AnimalId.Koala -> KoalaArt.drawFace(g, width, height)
    AnimalId.Capybara -> CapybaraArt.drawFace(g, width, height)
    AnimalId.Penguin -> PenguinArt.drawFace(g, width, height)
}
