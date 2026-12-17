package org.biskup.amble.ui.art

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Koala, side view, facing right. Built like the sloth (long limbs, slow stride) but grey, with big round ears and a big nose. */
object KoalaArt {
    val fur = rgb(0.62, 0.64, 0.69)
    val furLight = rgb(0.76, 0.78, 0.81)
    val furDark = rgb(0.47, 0.49, 0.55)
    val face = rgb(0.90, 0.89, 0.86)
    val earInner = rgb(0.96, 0.90, 0.88)
    val nose = rgb(0.20, 0.18, 0.19)

    const val limbLength = 46.0
    const val beltPixelsPerCycle = 2 * SlothArt.strideAmplitude * limbLength / 0.6

    fun draw(g: Gfx, width: Double, height: Double, pose: SlothPose) = with(g) {
        fit(width, height)
        with(SlothArt) { drawBelt(pose, beltPixelsPerCycle) }

        // Asleep: it sinks onto the belt and breathes slowly, like the sloth.
        val sag = 14 * (1 - pose.awake)
        val bob = sin(pose.phase * 4 * PI) * 1.8 * pose.walk + sin(pose.time * 1.4) * 1.1 * (1 - pose.awake) + sag

        fill(ellipse(62, 172, 186, 9), BLACK.opacity(0.18))

        val frontPivot = P(192.0, 128 + bob)
        val backPivot = P(108.0, 130 + bob)
        val length = limbLength - sag

        drawLimb(backPivot, length, pose.phase, pose, furDark)
        drawLimb(frontPivot, length, pose.phase + 0.5, pose, furDark)

        fill(ellipse(68, 66 + bob, 150, 76), fur)
        // A lighter belly and a tuft of fur on the rump.
        fill(ellipse(100, 104 + bob, 100, 34), furLight.opacity(0.55))
        fill(ellipse(66, 86 + bob, 26, 30), furLight.opacity(0.5))

        drawLimb(backPivot, length, pose.phase + 0.5, pose, fur)
        drawLimb(frontPivot, length, pose.phase, pose, fur)

        scoped {
            translate(224, 84 + (bob - sag) * 0.6 + sag)
            rotateRadians(sin(pose.phase * 2 * PI) * 0.03 * pose.walk + (1 - pose.awake) * 0.2)
            drawHeadShape(pose)
        }
        if (pose.awake < 0.5) drawZs(pose, 262.0, 52.0)
    }

    private fun Gfx.drawLimb(pivot: P, length: Double, phase: Double, pose: SlothPose, color: Int) {
        val (angle, lift) = SlothArt.limb(phase, pose.walk)
        val fx = pivot.x + length * sin(angle)
        val fy = pivot.y + length * cos(angle) - lift
        for (i in -1..1) {
            stroke(path { move(fx + i * 3.5, fy + 3); line(fx + i * 3.5 + 2.5, fy + 10) }, SlothArt.claw, 2.4)
        }
        tapered(pivot.x, pivot.y, fx, fy, 19.0, 14.0, color)
    }

    /** The head around its own origin, so it serves both the body and the small face icon. */
    private fun Gfx.drawHeadShape(pose: SlothPose) {
        // Big round ears on top; the head covers their lower half.
        fill(ellipse(-7, -41, 26, 26), furDark)
        fill(ellipse(-29, -37, 30, 30), fur)
        fill(ellipse(-25, -33, 22, 22), earInner)
        fill(ellipse(-30, -30, 60, 60), fur)
        fill(ellipse(-2, -12, 40, 36), face)

        if (pose.awake >= 0.5 && !blinking(pose)) shinyEye(10.0, -8.0, 4.6, ring = face) else sleepyEye(10.0, -8.0, nose)
        blush(8.0, 12.0, 11.0)
        // The big nose.
        fill(rrect(24, -10, 18, 22, 9), nose)
        fill(ellipse(28, -7, 6, 3.4), WHITE.opacity(0.35))
        stroke(path { move(15, 18); quad(23, 25, 31, 16) }, nose, 2)
    }

    fun drawFace(g: Gfx, width: Double, height: Double) = with(g) {
        val s = min(width, height) / 80
        translate(width / 2 - 6 * s, height / 2 + 4 * s)
        scale(s, s)
        drawHeadShape(SlothPose(0.0, 0.0, 1.0, 1.0))
    }
}

/** Capybara, side view, facing right. A barrel of a body on short legs, a blocky head, and an orange on top. */
object CapybaraArt {
    val fur = rgb(0.66, 0.48, 0.32)
    val furLight = rgb(0.80, 0.64, 0.45)
    val furDark = rgb(0.50, 0.35, 0.23)
    val nose = rgb(0.25, 0.17, 0.13)
    val orange = rgb(0.98, 0.60, 0.14)
    val orangeDark = rgb(0.86, 0.45, 0.08)
    val leaf = rgb(0.30, 0.62, 0.30)

    const val legLength = 38.0
    const val beltPixelsPerCycle = 2 * SlothArt.strideAmplitude * legLength / 0.6

    fun draw(g: Gfx, width: Double, height: Double, pose: SlothPose) = with(g) {
        fit(width, height)
        with(SlothArt) { drawBelt(pose, beltPixelsPerCycle) }

        val sag = 9 * (1 - pose.awake)
        val bob = sin(pose.phase * 4 * PI) * 1.5 * pose.walk + sin(pose.time * 1.3) * 1.0 * (1 - pose.awake) + sag
        val length = legLength - sag

        fill(ellipse(58, 171, 200, 9), BLACK.opacity(0.18))

        val frontPivot = P(198.0, 134 + bob)
        val backPivot = P(94.0, 134 + bob)
        drawLimb(backPivot, length, pose.phase, pose, furDark)
        drawLimb(frontPivot, length, pose.phase + 0.5, pose, furDark)

        // Barrel body with a lighter belly.
        fill(ellipse(60, 72 + bob, 166, 74), fur)
        fill(ellipse(92, 108 + bob, 110, 34), furLight.opacity(0.5))

        drawLimb(backPivot, length, pose.phase + 0.5, pose, fur)
        drawLimb(frontPivot, length, pose.phase, pose, fur)

        scoped {
            translate(226, 104 + (bob - sag) * 0.6 + sag)
            rotateRadians(sin(pose.phase * 2 * PI) * 0.025 * pose.walk + (1 - pose.awake) * 0.12)
            scale(1.22, 1.22)
            drawHeadShape(pose)
        }
        if (pose.awake < 0.5) drawZs(pose, 272.0, 60.0)
    }

    private fun Gfx.drawLimb(pivot: P, length: Double, phase: Double, pose: SlothPose, color: Int) {
        val (angle, lift) = SlothArt.limb(phase, pose.walk)
        val fx = pivot.x + length * sin(angle)
        val fy = pivot.y + length * cos(angle) - lift
        tapered(pivot.x, pivot.y, fx, fy, 24.0, 18.0, color)
        // Little dark toes.
        for (i in 0 until 3) fill(ellipse(fx - 6 + i * 5, fy + 5, 4, 5), furDark)
    }

    /** The head around its own origin, so it serves both the body and the small face icon. */
    private fun Gfx.drawHeadShape(pose: SlothPose) {
        fill(ellipse(-22, -26, 14, 12), furDark)   // ear
        fill(rrect(-24, -20, 58, 42, 18), fur)
        fill(ellipse(2, -2, 34, 26), furLight)   // muzzle
        fill(rrect(25, -14, 12, 15, 6), nose)
        fill(ellipse(28, -11, 4.6, 3), WHITE.opacity(0.35))

        if (pose.awake >= 0.5 && !blinking(pose)) shinyEye(6.0, -7.0, 3.8) else sleepyEye(6.0, -7.0, nose)
        blush(8.0, 10.0, 11.0)
        stroke(path { move(15, 14); quad(22, 20, 29, 12) }, nose, 2)

        // The orange that capybaras are known to wear on their heads.
        val ox = 4.0
        val oy = -28.0
        fill(ellipse(ox - 10, oy - 9, 20, 18), radial(ox - 3, oy - 3, 1, 14, orange, orangeDark))
        fill(ellipse(ox - 6, oy - 6, 6, 3.4), WHITE.opacity(0.4))
        scoped {
            translate(ox + 3, oy - 10)
            rotateDegrees(-30)
            fill(ellipse(-1, -3, 9, 5), leaf)
        }
    }

    fun drawFace(g: Gfx, width: Double, height: Double) = with(g) {
        // The orange and its leaf reach up to about y = -45, so fit the whole figure (-45...22).
        val s = min(width, height) / 88
        translate(width / 2 - 6 * s, height / 2 + 11 * s)
        scale(s, s)
        drawHeadShape(SlothPose(0.0, 0.0, 1.0, 1.0))
    }
}

/** Penguin, side view, facing right. An upright egg of a body that rocks from foot to foot, with its flippers swinging for balance. */
object PenguinArt {
    val back = rgb(0.17, 0.20, 0.27)
    val backLight = rgb(0.29, 0.33, 0.43)
    val belly = rgb(0.98, 0.97, 0.94)
    val bellyShade = rgb(0.85, 0.87, 0.89)
    val beak = rgb(0.98, 0.63, 0.20)
    val beakDark = rgb(0.87, 0.46, 0.11)

    const val legLength = 12.0
    /** Feet travel about 2 * legLength * sin(strideAmplitude) per cycle; the belt moves the same distance. */
    val beltPixelsPerCycle = 2 * legLength * sin(SlothArt.strideAmplitude)

    fun draw(g: Gfx, width: Double, height: Double, pose: SlothPose) = with(g) {
        fit(width, height)
        with(SlothArt) { drawBelt(pose, beltPixelsPerCycle) }

        // Asleep it stands, as penguins do, but sinks a little and leans forward.
        val sag = 5 * (1 - pose.awake)
        val bob = sin(pose.phase * 4 * PI) * 1.6 * pose.walk + sin(pose.time * 1.3) * 1.0 * (1 - pose.awake) + sag

        fill(ellipse(104, 172, 120, 8), BLACK.opacity(0.18))

        // The legs hide under the body; only the webbed feet stick out in front.
        drawFoot(P(146.0, 160.0), pose.phase + 0.5, pose, beakDark)
        drawFoot(P(168.0, 160.0), pose.phase, pose, beak)

        // Everything above the feet rocks from side to side: the waddle.
        scoped {
            val rock = sin(pose.phase * 2 * PI) * 0.06 * pose.walk + 0.07 * (1 - pose.awake)
            translate(158, 170)
            rotateRadians(rock)
            translate(-158, -170)

            val body = ellipse(112, 46 + bob, 94, 122)
            fill(body, linear(126, 46 + bob, 160, 168 + bob, backLight, back))
            clipped(body) {
                fill(ellipse(150, 52 + bob, 64, 124), linear(0, 100 + bob, 0, 166 + bob, belly, bellyShade))
            }

            scoped {
                translate(168, 56 + bob)
                drawHeadShape(pose)
            }

            val swing = sin(pose.phase * 2 * PI) * 0.25 * pose.walk
            drawFlipper(P(148.0, 96 + bob), -0.3 - 0.25 * pose.walk + swing, backLight)
        }

        if (pose.awake < 0.5) drawZs(pose, 250.0, 30.0)
    }

    /** A flipper hanging from the shoulder; [angle] 0 points straight down, negative angles point backwards. */
    private fun Gfx.drawFlipper(pivot: P, angle: Double, color: Int) {
        tapered(pivot.x, pivot.y, pivot.x + 44 * sin(angle), pivot.y + 44 * cos(angle), 26.0, 12.0, color)
    }

    /** A short orange leg and a flat webbed foot that slaps down on the belt. */
    private fun Gfx.drawFoot(pivot: P, phase: Double, pose: SlothPose, color: Int) {
        val (angle, lift) = SlothArt.limb(phase, pose.walk)
        val fx = pivot.x + legLength * sin(angle)
        val fy = pivot.y + legLength * cos(angle) - lift
        tapered(pivot.x, pivot.y, fx, fy, 12.0, 9.0, color)
        scoped {
            translate(fx, fy)
            rotateRadians(-lift * 0.03)   // the toes tip up while the foot is in the air
            fill(rrect(-6, -1, 25, 7, 3.5), color)
            for (i in 0 until 3) fill(ellipse(6 + i * 5, 1, 7, 6), color)
        }
    }

    /** The head around its own origin, so it serves both the body and the small face icon. */
    private fun Gfx.drawHeadShape(pose: SlothPose) {
        val head = ellipse(-32, -32, 64, 64)
        fill(head, linear(-20, -32, 10, 30, backLight, back))
        // White cheeks that run down into the belly.
        clipped(head) { fill(ellipse(-8, -12, 58, 66), belly) }

        if (pose.awake >= 0.5 && !blinking(pose)) shinyEye(12.0, -4.0, 4.6) else sleepyEye(12.0, -4.0, back)
        blush(12.0, 11.0, 11.0)

        val bill = path { move(25, -5); quad(42, -5, 50, 4); quad(41, 9, 25, 9); close() }
        fill(bill, linear(0, -5, 0, 9, beak, beakDark))
        stroke(path { move(29, 3); quad(37, 5, 45, 4) }, beakDark, 1.4)
        fill(ellipse(32, -3, 6, 2.6), WHITE.opacity(0.4))
    }

    fun drawFace(g: Gfx, width: Double, height: Double) = with(g) {
        // The head spans x -32...50 with its beak, so centre that span with some margin.
        val s = min(width, height) / 100
        translate(width / 2 - 9 * s, height / 2)
        scale(s, s)
        drawHeadShape(SlothPose(0.0, 0.0, 1.0, 1.0))
    }
}
