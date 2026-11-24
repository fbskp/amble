import SwiftUI

/// Koala, side view, facing right. Built like the sloth (long limbs, slow stride) but grey, with big round ears and a big nose.
enum KoalaArt {
    static let fur = Color(red: 0.62, green: 0.64, blue: 0.69)
    static let furLight = Color(red: 0.76, green: 0.78, blue: 0.81)
    static let furDark = Color(red: 0.47, green: 0.49, blue: 0.55)
    static let face = Color(red: 0.90, green: 0.89, blue: 0.86)
    static let earInner = Color(red: 0.96, green: 0.90, blue: 0.88)
    static let nose = Color(red: 0.20, green: 0.18, blue: 0.19)

    static let limbLength = 46.0
    static let beltPixelsPerCycle = 2 * SlothArt.strideAmplitude * limbLength / 0.6

    static func draw(_ ctx: inout GraphicsContext, size: CGSize, pose: SlothPose) {
        fit(&ctx, size: size)
        SlothArt.drawBelt(&ctx, pose: pose, pixelsPerCycle: beltPixelsPerCycle)

        // Asleep: it sinks onto the belt and breathes slowly, like the sloth.
        let sag = 14 * (1 - pose.awake)
        let bob = sin(pose.phase * 4 * .pi) * 1.8 * pose.walk + sin(pose.time * 1.4) * 1.1 * (1 - pose.awake) + sag

        ctx.fill(Path(ellipseIn: CGRect(x: 62, y: 172, width: 186, height: 9)), with: .color(.black.opacity(0.18)))

        let frontPivot = CGPoint(x: 192, y: 128 + bob)
        let backPivot = CGPoint(x: 108, y: 130 + bob)
        let length = limbLength - sag

        drawLimb(&ctx, pivot: backPivot, length: length, phase: pose.phase, pose: pose, color: furDark)
        drawLimb(&ctx, pivot: frontPivot, length: length, phase: pose.phase + 0.5, pose: pose, color: furDark)

        ctx.fill(Path(ellipseIn: CGRect(x: 68, y: 66 + bob, width: 150, height: 76)), with: .color(fur))
        // A lighter belly and a tuft of fur on the rump.
        ctx.fill(Path(ellipseIn: CGRect(x: 100, y: 104 + bob, width: 100, height: 34)), with: .color(furLight.opacity(0.55)))
        ctx.fill(Path(ellipseIn: CGRect(x: 66, y: 86 + bob, width: 26, height: 30)), with: .color(furLight.opacity(0.5)))

        drawLimb(&ctx, pivot: backPivot, length: length, phase: pose.phase + 0.5, pose: pose, color: fur)
        drawLimb(&ctx, pivot: frontPivot, length: length, phase: pose.phase, pose: pose, color: fur)

        drawHead(&ctx, pose: pose, bob: bob, sag: sag)
        if pose.awake < 0.5 { drawZs(&ctx, pose: pose, from: CGPoint(x: 262, y: 52)) }
    }

    private static func drawLimb(_ ctx: inout GraphicsContext, pivot: CGPoint, length: Double, phase: Double,
                                 pose: SlothPose, color: Color) {
        let g = SlothArt.limb(phase: phase, walk: pose.walk)
        let foot = CGPoint(x: pivot.x + length * sin(g.angle), y: pivot.y + length * cos(g.angle) - g.lift)
        for i in -1...1 {
            var claw = Path()
            claw.move(to: CGPoint(x: foot.x + Double(i) * 3.5, y: foot.y + 3))
            claw.addLine(to: CGPoint(x: foot.x + Double(i) * 3.5 + 2.5, y: foot.y + 10))
            ctx.stroke(claw, with: .color(SlothArt.claw), style: StrokeStyle(lineWidth: 2.4, lineCap: .round))
        }
        tapered(&ctx, from: pivot, to: foot, startWidth: 19, endWidth: 14, color: color)
    }

    private static func drawHead(_ ctx: inout GraphicsContext, pose: SlothPose, bob: Double, sag: Double) {
        var h = ctx
        h.translateBy(x: 224, y: 84 + (bob - sag) * 0.6 + sag)
        h.rotate(by: .radians(sin(pose.phase * 2 * .pi) * 0.03 * pose.walk + (1 - pose.awake) * 0.2))
        drawHeadShape(&h, pose: pose)
    }

    /// The head around its own origin, so it serves both the body and the small face icon.
    private static func drawHeadShape(_ h: inout GraphicsContext, pose: SlothPose) {
        // Big round ears on top; the head covers their lower half.
        h.fill(Path(ellipseIn: CGRect(x: -7, y: -41, width: 26, height: 26)), with: .color(furDark))
        h.fill(Path(ellipseIn: CGRect(x: -29, y: -37, width: 30, height: 30)), with: .color(fur))
        h.fill(Path(ellipseIn: CGRect(x: -25, y: -33, width: 22, height: 22)), with: .color(earInner))
        h.fill(Path(ellipseIn: CGRect(x: -30, y: -30, width: 60, height: 60)), with: .color(fur))
        h.fill(Path(ellipseIn: CGRect(x: -2, y: -12, width: 40, height: 36)), with: .color(face))

        if pose.awake >= 0.5 && !blinking(pose) {
            shinyEye(&h, at: CGPoint(x: 10, y: -8), radius: 4.6, ring: face)
        } else {
            sleepyEye(&h, at: CGPoint(x: 10, y: -8), color: nose)
        }
        blush(&h, at: CGPoint(x: 8, y: 12), width: 11)
        // The big nose.
        h.fill(Path(roundedRect: CGRect(x: 24, y: -10, width: 18, height: 22), cornerRadius: 9), with: .color(nose))
        h.fill(Path(ellipseIn: CGRect(x: 28, y: -7, width: 6, height: 3.4)), with: .color(.white.opacity(0.35)))
        var smile = Path()
        smile.move(to: CGPoint(x: 15, y: 18))
        smile.addQuadCurve(to: CGPoint(x: 31, y: 16), control: CGPoint(x: 23, y: 25))
        h.stroke(smile, with: .color(nose), style: StrokeStyle(lineWidth: 2, lineCap: .round))
    }

    static func drawFace(_ ctx: inout GraphicsContext, size: CGSize) {
        let scale = min(size.width, size.height) / 80
        ctx.translateBy(x: size.width / 2 - 6 * scale, y: size.height / 2 + 4 * scale)
        ctx.scaleBy(x: scale, y: scale)
        drawHeadShape(&ctx, pose: SlothPose(phase: 0, walk: 0, awake: 1, time: 1))
    }
}

/// Capybara, side view, facing right. A barrel of a body on short legs, a blocky head, and an orange on top.
enum CapybaraArt {
    static let fur = Color(red: 0.66, green: 0.48, blue: 0.32)
    static let furLight = Color(red: 0.80, green: 0.64, blue: 0.45)
    static let furDark = Color(red: 0.50, green: 0.35, blue: 0.23)
    static let nose = Color(red: 0.25, green: 0.17, blue: 0.13)
    static let orange = Color(red: 0.98, green: 0.60, blue: 0.14)
    static let orangeDark = Color(red: 0.86, green: 0.45, blue: 0.08)
    static let leaf = Color(red: 0.30, green: 0.62, blue: 0.30)

    static let legLength = 38.0
    static let beltPixelsPerCycle = 2 * SlothArt.strideAmplitude * legLength / 0.6

    static func draw(_ ctx: inout GraphicsContext, size: CGSize, pose: SlothPose) {
        fit(&ctx, size: size)
        SlothArt.drawBelt(&ctx, pose: pose, pixelsPerCycle: beltPixelsPerCycle)

        let sag = 9 * (1 - pose.awake)
        let bob = sin(pose.phase * 4 * .pi) * 1.5 * pose.walk + sin(pose.time * 1.3) * 1.0 * (1 - pose.awake) + sag
        let length = legLength - sag

        ctx.fill(Path(ellipseIn: CGRect(x: 58, y: 171, width: 200, height: 9)), with: .color(.black.opacity(0.18)))

        let frontPivot = CGPoint(x: 198, y: 134 + bob)
        let backPivot = CGPoint(x: 94, y: 134 + bob)
        drawLimb(&ctx, pivot: backPivot, length: length, phase: pose.phase, pose: pose, color: furDark)
        drawLimb(&ctx, pivot: frontPivot, length: length, phase: pose.phase + 0.5, pose: pose, color: furDark)

        // Barrel body with a lighter belly.
        ctx.fill(Path(ellipseIn: CGRect(x: 60, y: 72 + bob, width: 166, height: 74)), with: .color(fur))
        ctx.fill(Path(ellipseIn: CGRect(x: 92, y: 108 + bob, width: 110, height: 34)), with: .color(furLight.opacity(0.5)))

        drawLimb(&ctx, pivot: backPivot, length: length, phase: pose.phase + 0.5, pose: pose, color: fur)
        drawLimb(&ctx, pivot: frontPivot, length: length, phase: pose.phase, pose: pose, color: fur)

        var h = ctx
        h.translateBy(x: 226, y: 104 + (bob - sag) * 0.6 + sag)
        h.rotate(by: .radians(sin(pose.phase * 2 * .pi) * 0.025 * pose.walk + (1 - pose.awake) * 0.12))
        h.scaleBy(x: 1.22, y: 1.22)
        drawHeadShape(&h, pose: pose)
        if pose.awake < 0.5 { drawZs(&ctx, pose: pose, from: CGPoint(x: 272, y: 60)) }
    }

    private static func drawLimb(_ ctx: inout GraphicsContext, pivot: CGPoint, length: Double, phase: Double,
                                 pose: SlothPose, color: Color) {
        let g = SlothArt.limb(phase: phase, walk: pose.walk)
        let foot = CGPoint(x: pivot.x + length * sin(g.angle), y: pivot.y + length * cos(g.angle) - g.lift)
        tapered(&ctx, from: pivot, to: foot, startWidth: 24, endWidth: 18, color: color)
        // Little dark toes.
        for i in 0..<3 {
            ctx.fill(Path(ellipseIn: CGRect(x: foot.x - 6 + Double(i) * 5, y: foot.y + 5, width: 4, height: 5)), with: .color(furDark))
        }
    }

    /// The head around its own origin, so it serves both the body and the small face icon.
    private static func drawHeadShape(_ h: inout GraphicsContext, pose: SlothPose) {
        h.fill(Path(ellipseIn: CGRect(x: -22, y: -26, width: 14, height: 12)), with: .color(furDark))   // ear
        h.fill(Path(roundedRect: CGRect(x: -24, y: -20, width: 58, height: 42), cornerRadius: 18), with: .color(fur))
        h.fill(Path(ellipseIn: CGRect(x: 2, y: -2, width: 34, height: 26)), with: .color(furLight))   // muzzle
        h.fill(Path(roundedRect: CGRect(x: 25, y: -14, width: 12, height: 15), cornerRadius: 6), with: .color(nose))
        h.fill(Path(ellipseIn: CGRect(x: 28, y: -11, width: 4.6, height: 3)), with: .color(.white.opacity(0.35)))

        if pose.awake >= 0.5 && !blinking(pose) {
            shinyEye(&h, at: CGPoint(x: 6, y: -7), radius: 3.8)
        } else {
            sleepyEye(&h, at: CGPoint(x: 6, y: -7), color: nose)
        }
        blush(&h, at: CGPoint(x: 8, y: 10), width: 11)
        var smile = Path()
        smile.move(to: CGPoint(x: 15, y: 14))
        smile.addQuadCurve(to: CGPoint(x: 29, y: 12), control: CGPoint(x: 22, y: 20))
        h.stroke(smile, with: .color(nose), style: StrokeStyle(lineWidth: 2, lineCap: .round))

        // The orange that capybaras are known to wear on their heads.
        let o = CGPoint(x: 4, y: -28)
        h.fill(Path(ellipseIn: CGRect(x: o.x - 10, y: o.y - 9, width: 20, height: 18)),
               with: .radialGradient(Gradient(colors: [orange, orangeDark]), center: CGPoint(x: o.x - 3, y: o.y - 3), startRadius: 1, endRadius: 14))
        h.fill(Path(ellipseIn: CGRect(x: o.x - 6, y: o.y - 6, width: 6, height: 3.4)), with: .color(.white.opacity(0.4)))
        var l = h
        l.translateBy(x: o.x + 3, y: o.y - 10)
        l.rotate(by: .degrees(-30))
        l.fill(Path(ellipseIn: CGRect(x: -1, y: -3, width: 9, height: 5)), with: .color(leaf))
    }

    static func drawFace(_ ctx: inout GraphicsContext, size: CGSize) {
        // The orange and its leaf reach up to about y = -45, so fit the whole figure (-45...22).
        let scale = min(size.width, size.height) / 88
        ctx.translateBy(x: size.width / 2 - 6 * scale, y: size.height / 2 + 11 * scale)
        ctx.scaleBy(x: scale, y: scale)
        drawHeadShape(&ctx, pose: SlothPose(phase: 0, walk: 0, awake: 1, time: 1))
    }
}

/// Penguin, side view, facing right. An upright egg of a body that rocks from foot to foot, with its flippers swinging for balance.
enum PenguinArt {
    static let back = Color(red: 0.17, green: 0.20, blue: 0.27)
    static let backLight = Color(red: 0.29, green: 0.33, blue: 0.43)
    static let belly = Color(red: 0.98, green: 0.97, blue: 0.94)
    static let bellyShade = Color(red: 0.85, green: 0.87, blue: 0.89)
    static let beak = Color(red: 0.98, green: 0.63, blue: 0.20)
    static let beakDark = Color(red: 0.87, green: 0.46, blue: 0.11)

    static let legLength = 12.0
    /// Feet travel about 2 * legLength * sin(strideAmplitude) per cycle; the belt moves the same distance.
    static let beltPixelsPerCycle = 2 * legLength * sin(SlothArt.strideAmplitude)

    static func draw(_ ctx: inout GraphicsContext, size: CGSize, pose: SlothPose) {
        fit(&ctx, size: size)
        SlothArt.drawBelt(&ctx, pose: pose, pixelsPerCycle: beltPixelsPerCycle)

        // Asleep it stands, as penguins do, but sinks a little and leans forward.
        let sag = 5 * (1 - pose.awake)
        let bob = sin(pose.phase * 4 * .pi) * 1.6 * pose.walk + sin(pose.time * 1.3) * 1.0 * (1 - pose.awake) + sag

        ctx.fill(Path(ellipseIn: CGRect(x: 104, y: 172, width: 120, height: 8)), with: .color(.black.opacity(0.18)))

        // The legs hide under the body; only the webbed feet stick out in front.
        drawFoot(&ctx, pivot: CGPoint(x: 146, y: 160), phase: pose.phase + 0.5, pose: pose, color: beakDark)
        drawFoot(&ctx, pivot: CGPoint(x: 168, y: 160), phase: pose.phase, pose: pose, color: beak)

        // Everything above the feet rocks from side to side: the waddle.
        var b = ctx
        let rock = sin(pose.phase * 2 * .pi) * 0.06 * pose.walk + 0.07 * (1 - pose.awake)
        b.translateBy(x: 158, y: 170)
        b.rotate(by: .radians(rock))
        b.translateBy(x: -158, y: -170)

        let body = Path(ellipseIn: CGRect(x: 112, y: 46 + bob, width: 94, height: 122))
        b.fill(body, with: .linearGradient(Gradient(colors: [backLight, back]),
                                           startPoint: CGPoint(x: 126, y: 46 + bob), endPoint: CGPoint(x: 160, y: 168 + bob)))
        b.drawLayer { layer in
            layer.clip(to: body)
            layer.fill(Path(ellipseIn: CGRect(x: 150, y: 52 + bob, width: 64, height: 124)),
                       with: .linearGradient(Gradient(colors: [belly, bellyShade]),
                                             startPoint: CGPoint(x: 0, y: 100 + bob), endPoint: CGPoint(x: 0, y: 166 + bob)))
        }

        var h = b
        h.translateBy(x: 168, y: 56 + bob)
        drawHeadShape(&h, pose: pose)

        let swing = sin(pose.phase * 2 * .pi) * 0.25 * pose.walk
        drawFlipper(&b, pivot: CGPoint(x: 148, y: 96 + bob), angle: -0.3 - 0.25 * pose.walk + swing, color: backLight)

        if pose.awake < 0.5 { drawZs(&ctx, pose: pose, from: CGPoint(x: 250, y: 30)) }
    }

    /// A flipper hanging from the shoulder; `angle` 0 points straight down, negative angles point backwards.
    private static func drawFlipper(_ ctx: inout GraphicsContext, pivot: CGPoint, angle: Double, color: Color) {
        let tip = CGPoint(x: pivot.x + 44 * sin(angle), y: pivot.y + 44 * cos(angle))
        tapered(&ctx, from: pivot, to: tip, startWidth: 26, endWidth: 12, color: color)
    }

    /// A short orange leg and a flat webbed foot that slaps down on the belt.
    private static func drawFoot(_ ctx: inout GraphicsContext, pivot: CGPoint, phase: Double, pose: SlothPose, color: Color) {
        let g = SlothArt.limb(phase: phase, walk: pose.walk)
        let foot = CGPoint(x: pivot.x + legLength * sin(g.angle), y: pivot.y + legLength * cos(g.angle) - g.lift)
        tapered(&ctx, from: pivot, to: foot, startWidth: 12, endWidth: 9, color: color)
        var f = ctx
        f.translateBy(x: foot.x, y: foot.y)
        f.rotate(by: .radians(-g.lift * 0.03))   // the toes tip up while the foot is in the air
        f.fill(Path(roundedRect: CGRect(x: -6, y: -1, width: 25, height: 7), cornerRadius: 3.5), with: .color(color))
        for i in 0..<3 {
            f.fill(Path(ellipseIn: CGRect(x: 6 + Double(i) * 5, y: 1, width: 7, height: 6)), with: .color(color))
        }
    }

    /// The head around its own origin, so it serves both the body and the small face icon.
    private static func drawHeadShape(_ h: inout GraphicsContext, pose: SlothPose) {
        let head = Path(ellipseIn: CGRect(x: -32, y: -32, width: 64, height: 64))
        h.fill(head, with: .linearGradient(Gradient(colors: [backLight, back]), startPoint: CGPoint(x: -20, y: -32), endPoint: CGPoint(x: 10, y: 30)))
        // White cheeks that run down into the belly.
        h.drawLayer { layer in
            layer.clip(to: head)
            layer.fill(Path(ellipseIn: CGRect(x: -8, y: -12, width: 58, height: 66)), with: .color(belly))
        }

        if pose.awake >= 0.5 && !blinking(pose) {
            shinyEye(&h, at: CGPoint(x: 12, y: -4), radius: 4.6)
        } else {
            sleepyEye(&h, at: CGPoint(x: 12, y: -4), color: back)
        }
        blush(&h, at: CGPoint(x: 12, y: 11), width: 11)

        var bill = Path()
        bill.move(to: CGPoint(x: 25, y: -5))
        bill.addQuadCurve(to: CGPoint(x: 50, y: 4), control: CGPoint(x: 42, y: -5))
        bill.addQuadCurve(to: CGPoint(x: 25, y: 9), control: CGPoint(x: 41, y: 9))
        bill.closeSubpath()
        h.fill(bill, with: .linearGradient(Gradient(colors: [beak, beakDark]), startPoint: CGPoint(x: 0, y: -5), endPoint: CGPoint(x: 0, y: 9)))
        var mouth = Path()
        mouth.move(to: CGPoint(x: 29, y: 3))
        mouth.addQuadCurve(to: CGPoint(x: 45, y: 4), control: CGPoint(x: 37, y: 5))
        h.stroke(mouth, with: .color(beakDark), style: StrokeStyle(lineWidth: 1.4, lineCap: .round))
        h.fill(Path(ellipseIn: CGRect(x: 32, y: -3, width: 6, height: 2.6)), with: .color(.white.opacity(0.4)))
    }

    static func drawFace(_ ctx: inout GraphicsContext, size: CGSize) {
        // The head spans x -32...50 with its beak, so centre that span with some margin.
        let scale = min(size.width, size.height) / 100
        ctx.translateBy(x: size.width / 2 - 9 * scale, y: size.height / 2)
        ctx.scaleBy(x: scale, y: scale)
        drawHeadShape(&ctx, pose: SlothPose(phase: 0, walk: 0, awake: 1, time: 1))
    }
}
