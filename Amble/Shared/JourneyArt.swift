import SwiftUI

/// What stands at a station. The places of the Harzer Hexen-Stieg are drawn after their real models; the other trails
/// still use simple stand-ins.
enum Landmark {
    case osterode, buntenbock, altenau, torfhaus, brocken, dreiAnnen, koenigshuette, ruebeland, altenbrak, thale
    case village, castle, meadow, tower, cathedral, bridge, rocks, bastei, fortress, peak, lake, hut
}

/// The country a trail runs through. Only the spruce-covered Harz has its own look so far.
enum Terrain {
    case forest, sandstone, alpine
}

/// The countryside along the trail, drawn behind the companion in the same 320x210 design space. The ground is where
/// the belt is otherwise (y 176), and the picture runs on to the left and right as far as the canvas reaches.
struct JourneyScene {
    var landmark: Landmark = .brocken
    /// Name on the signpost of the station ahead.
    var sign: String?
    /// Where the signpost stands, in design pixels.
    var signX: Double = 1000
    /// How close the station ahead is, 0 (out of sight) to 1 (there); it grows on the horizon.
    var nearness: Double = 0
    /// Ground covered in design pixels, which scrolls the picture.
    var scroll: Double = 0
    var time: Double = 0
    var hour: Int = 12
    var month: Int = 6
    var terrain: Terrain = .forest

    /// Where the companion's feet are, in design pixels: left of the middle, leaving room for what lies ahead.
    static let companionX = 118.0
    private static let companionScale = 0.68

    /// The companion without its belt, smaller than on the belt so the countryside has room around it.
    func drawCompanion(_ companion: Companion, _ ctx: GraphicsContext, size: CGSize, pose: SlothPose) {
        let scale = min(size.width / SlothArt.designSize.width, size.height / SlothArt.designSize.height)
        let origin = CGPoint(x: (size.width - SlothArt.designSize.width * scale) / 2, y: (size.height - SlothArt.designSize.height * scale) / 2)
        var p = pose
        p.onBelt = false
        func place(_ c: inout GraphicsContext) {
            c.translateBy(x: origin.x + Self.companionX * scale, y: origin.y + 179 * scale)
            c.scaleBy(x: Self.companionScale, y: Self.companionScale)
            c.translateBy(x: -(origin.x + 160 * scale), y: -(origin.y + 176 * scale))
        }

        // Its shadow, thrown forward onto the path and away from the sun: the animal folded down flat and slanted.
        var s = ctx
        s.opacity = isNight ? 0.16 : isDim ? 0.28 : 0.36
        s.drawLayer { layer in
            layer.addFilter(.colorMultiply(Color(red: 0.12, green: 0.10, blue: 0.16)))
            let feet = origin.y + 179 * scale
            let slant = isNight ? 0.25 : max(-1.1, min(1.1, (Self.companionX - sunX) / 110))
            let length = isNight ? 0.14 : 0.13 + 0.15 * (1 - sunHeight)
            layer.concatenate(CGAffineTransform(a: 1, b: 0, c: -slant * length, d: -length, tx: slant * length * feet, ty: feet + length * feet))
            var c = layer
            place(&c)
            companion.draw(&c, size: size, pose: p)
        }

        var c = ctx
        // A soft dark edge keeps the animal apart from a busy background.
        c.addFilter(.shadow(color: .black.opacity(isNight ? 0.4 : 0.28), radius: 2.5 * scale, x: 0, y: 0.6 * scale))
        place(&c)
        companion.draw(&c, size: size, pose: p)
    }

    /// Where the sun stands, from left (morning) to right (evening), and how high, 0 to 1.
    private var dayProgress: Double { min(1, max(0, (Double(hour) - 6) / 14)) }
    private var sunX: Double { 30 + 260 * dayProgress }
    private var sunHeight: Double { sin(.pi * dayProgress) }

    typealias RGB = (Double, Double, Double)

    var isNight: Bool { hour >= 21 || hour < 5 }
    var isDim: Bool { isNight || hour >= 18 || hour < 8 }
    var isDawn: Bool { !isNight && hour < 8 }
    var isDusk: Bool { !isNight && hour >= 18 }
    var isWinter: Bool { month == 12 || month <= 2 }
    var isSpring: Bool { month >= 3 && month <= 5 }
    var isSummer: Bool { month >= 6 && month <= 8 }
    var isAutumn: Bool { month >= 9 && month <= 11 }

    func draw(_ ctx: inout GraphicsContext, size: CGSize) {
        let scale = min(size.width / SlothArt.designSize.width, size.height / SlothArt.designSize.height)
        var c = ctx
        fit(&c, size: size)
        let left = -(size.width / scale - SlothArt.designSize.width) / 2
        let top = -(size.height / scale - SlothArt.designSize.height) / 2
        let area = CGRect(x: left, y: top, width: size.width / scale, height: size.height / scale)

        sky(&c, area)
        backdrop(&c, area)
        trees(&c, area, speed: 0.3, spacing: 13, base: 167, height: 15, haze: 0.32, seed: 500, density: 0.85)
        trees(&c, area, speed: 0.45, spacing: 31, base: 171, height: 30, haze: 0, seed: 0, density: 0.8)
        if nearness > 0 {
            var l = c
            l.translateBy(x: area.maxX + 50 - nearness * (area.width * 0.45), y: 168)
            l.scaleBy(x: 0.7 + 0.35 * nearness, y: 0.7 + 0.35 * nearness)
            draw(landmark, in: &l)
        }
        ground(&c, area)
        if let sign { signpost(&c, sign, at: signX, area: area) }
        weather(&c, area)
        // Low sun warms everything a little.
        if isDawn { c.fill(Path(area), with: .color(Color(red: 1, green: 0.72, blue: 0.48).opacity(0.10))) }
        if isDusk { c.fill(Path(area), with: .color(Color(red: 1, green: 0.52, blue: 0.40).opacity(0.10))) }
    }

    // MARK: Helpers

    /// Colours darken towards night, and turn a little blue.
    func tint(_ rgb: RGB) -> Color {
        let f = isNight ? 0.42 : isDim ? 0.78 : 1
        return Color(red: rgb.0 * f, green: rgb.1 * f, blue: rgb.2 * (isNight ? 0.6 : f))
    }

    func mix(_ a: RGB, _ b: RGB, _ t: Double) -> RGB {
        (a.0 + (b.0 - a.0) * t, a.1 + (b.1 - a.1) * t, a.2 + (b.2 - a.2) * t)
    }

    /// The colour of the air near the horizon; far things fade towards it.
    var haze: RGB {
        isNight ? (0.48, 0.62, 0.67) : isDawn ? (0.98, 0.85, 0.78) : isDusk ? (0.95, 0.74, 0.68)
            : isWinter ? (0.86, 0.91, 0.95) : (0.82, 0.90, 0.94)
    }

    func hazy(_ rgb: RGB, _ amount: Double) -> Color { tint(mix(rgb, haze, amount)) }

    func pt(_ x: Double, _ y: Double) -> CGPoint { CGPoint(x: x, y: y) }
    func fill(_ c: inout GraphicsContext, _ rect: CGRect, _ color: Color) { c.fill(Path(rect), with: .color(color)) }
    func oval(_ c: inout GraphicsContext, _ x: Double, _ y: Double, _ w: Double, _ h: Double, _ color: Color) {
        c.fill(Path(ellipseIn: CGRect(x: x - w / 2, y: y - h / 2, width: w, height: h)), with: .color(color))
    }
    func shape(_ c: inout GraphicsContext, _ points: [(Double, Double)], _ color: Color) {
        var p = Path()
        poly(&p, points)
        c.fill(p, with: .color(color))
    }
    /// Adds a closed outline to a path, so many small shapes of one colour can be filled at once.
    func poly(_ p: inout Path, _ points: [(Double, Double)]) {
        p.addLines(points.map { CGPoint(x: $0.0, y: $0.1) })
        p.closeSubpath()
    }
    func outline(_ points: [(Double, Double)]) -> Path {
        var p = Path()
        poly(&p, points)
        return p
    }
    func ellipse(_ p: inout Path, _ x: Double, _ y: Double, _ w: Double, _ h: Double) {
        p.addEllipse(in: CGRect(x: x - w / 2, y: y - h / 2, width: w, height: h))
    }

    /// A stable pseudo-random value in 0..<1 for the n-th thing along the way.
    func noise(_ n: Int) -> Double {
        let v = sin(Double(n) * 12.9898) * 43758.5453
        return v - v.rounded(.down)
    }

    /// Linear interpolation through (x, value) pairs sorted by x, for outlines given as a few points.
    func along(_ table: [(Double, Double)], _ v: Double) -> Double {
        guard let first = table.first, v > first.0 else { return table.first?.1 ?? 0 }
        for (a, b) in zip(table, table.dropFirst()) where v <= b.0 {
            return a.1 + (b.1 - a.1) * (v - a.0) / (b.0 - a.0)
        }
        return table.last!.1
    }

    /// Calls `body` for every slot of a row of things that moves at `speed`, with the slot's index and its x on screen.
    private func slots(_ area: CGRect, speed: Double, spacing: Double, margin: Double = 2, _ body: (Int, Double) -> Void) {
        let moved = scroll * speed
        let first = Int(((area.minX + moved) / spacing).rounded(.down)) - Int(margin)
        for n in first...(first + Int(area.width / spacing) + 2 * Int(margin)) {
            body(n, Double(n) * spacing - moved)
        }
    }

    // MARK: Sky

    private func sky(_ c: inout GraphicsContext, _ area: CGRect) {
        let stops: [RGB] = isNight ? [(0.04, 0.07, 0.17), (0.09, 0.14, 0.28), (0.20, 0.26, 0.40)]
            : isDawn ? [(0.40, 0.52, 0.78), (0.84, 0.74, 0.80), (1.0, 0.84, 0.66)]
            : isDusk ? [(0.30, 0.32, 0.60), (0.80, 0.56, 0.62), (1.0, 0.72, 0.50)]
            : isWinter ? [(0.50, 0.68, 0.86), (0.72, 0.84, 0.93), (0.90, 0.94, 0.96)]
            : [(0.38, 0.66, 0.90), (0.62, 0.82, 0.95), (0.90, 0.95, 0.93)]
        let gradient = Gradient(stops: zip(stops, [0, 0.55, 1]).map { .init(color: Color(red: $0.0, green: $0.1, blue: $0.2), location: $1) })
        c.fill(Path(area), with: .linearGradient(gradient, startPoint: pt(0, area.minY), endPoint: pt(0, 166)))

        if isNight {
            var stars = Path(), bright = Path()
            for i in 0..<46 {
                let x = area.minX + noise(i) * area.width, y = area.minY + noise(i + 100) * 112
                let s = 0.9 + noise(i + 150) * 1.5
                if i % 3 == 0 && sin(time * 0.9 + Double(i)) > 0.2 { ellipse(&bright, x, y, s + 0.6, s + 0.6) } else { ellipse(&stars, x, y, s, s) }
            }
            c.fill(stars, with: .color(.white.opacity(0.55)))
            c.fill(bright, with: .color(.white.opacity(0.95)))
            let moon = Color(red: 0.97, green: 0.95, blue: 0.84)
            c.fill(Path(ellipseIn: CGRect(x: 262 - 30, y: 40 - 30, width: 60, height: 60)),
                   with: .radialGradient(Gradient(colors: [moon.opacity(0.28), moon.opacity(0)]), center: pt(262, 40), startRadius: 8, endRadius: 30))
            let crescent = Path(ellipseIn: CGRect(x: 250, y: 28, width: 24, height: 24))
                .subtracting(Path(ellipseIn: CGRect(x: 257, y: 23, width: 22, height: 22)))
            c.fill(crescent, with: .color(moon))
        } else {
            // The sun travels across the sky with the day, larger and warmer when it is low.
            let x = sunX, y = 96 - 60 * sunHeight
            let low = hour < 9 || hour >= 17
            let sun = low ? Color(red: 1, green: 0.80, blue: 0.50) : Color(red: 1, green: 0.93, blue: 0.62)
            c.fill(Path(ellipseIn: CGRect(x: x - 50, y: y - 50, width: 100, height: 100)),
                   with: .radialGradient(Gradient(colors: [sun.opacity(0.55), sun.opacity(0)]), center: pt(x, y), startRadius: 12, endRadius: 50))
            oval(&c, x, y, low ? 30 : 26, low ? 30 : 26, sun)
            oval(&c, x - 3, y - 3, 12, 12, .white.opacity(0.35))
        }

        clouds(&c, area)
        if !isNight { birds(&c, area) }
    }

    private func clouds(_ c: inout GraphicsContext, _ area: CGRect) {
        let main: Color, shade: Color
        if isNight { (main, shade) = (.white.opacity(0.10), .white.opacity(0.05)) }
        else if isDawn { (main, shade) = (Color(red: 1, green: 0.94, blue: 0.92), Color(red: 0.93, green: 0.76, blue: 0.78)) }
        else if isDusk { (main, shade) = (Color(red: 0.99, green: 0.86, blue: 0.82), Color(red: 0.76, green: 0.60, blue: 0.72)) }
        else { (main, shade) = (Color.white.opacity(0.96), Color(red: 0.80, green: 0.87, blue: 0.94)) }
        let span = area.width + 140
        for i in 0..<4 {
            let w = 40 + noise(i + 20) * 38
            var x = (Double(i) * span / 4 + noise(i) * 50 - scroll * 0.03 - time * (1.2 + w * 0.02)).truncatingRemainder(dividingBy: span)
            if x < 0 { x += span }
            let px = area.minX - 70 + x, py = 24 + noise(i + 7) * 48
            var p = Path()
            ellipse(&p, px, py, w, w * 0.26)
            ellipse(&p, px - w * 0.2, py - w * 0.1, w * 0.44, w * 0.34)
            ellipse(&p, px + w * 0.08, py - w * 0.17, w * 0.48, w * 0.46)
            ellipse(&p, px + w * 0.3, py - w * 0.06, w * 0.34, w * 0.28)
            c.fill(p.offsetBy(dx: 0, dy: 2.5), with: .color(shade))
            c.fill(p, with: .color(main))
        }
    }

    private func birds(_ c: inout GraphicsContext, _ area: CGRect) {
        let span = area.width + 80
        var p = Path()
        for i in 0..<3 {
            let x = area.minX - 40 + (noise(i + 30) * span + time * (6 + Double(i) * 1.5)).truncatingRemainder(dividingBy: span)
            let y = 46 + noise(i + 33) * 30 + sin(time * 0.7 + Double(i)) * 3
            let flap = sin(time * 6 + Double(i) * 2) * 2.2
            p.move(to: pt(x - 4.5, y - flap))
            p.addQuadCurve(to: pt(x, y), control: pt(x - 2, y - 2.5 - flap))
            p.addQuadCurve(to: pt(x + 4.5, y - flap), control: pt(x + 2, y - 2.5 - flap))
        }
        c.stroke(p, with: .color(Color(red: 0.24, green: 0.27, blue: 0.34).opacity(0.7)), style: StrokeStyle(lineWidth: 1.1, lineCap: .round, lineJoin: .round))
    }

    // MARK: Hills

    /// Three ranges of hills, paler the farther they are, with mist lying between them.
    private func backdrop(_ c: inout GraphicsContext, _ area: CGRect) {
        let far: RGB, mid: RGB, near: RGB
        if isWinter { (far, mid, near) = ((0.70, 0.78, 0.84), (0.50, 0.60, 0.64), (0.44, 0.55, 0.54)) }
        else if isAutumn { (far, mid, near) = ((0.40, 0.52, 0.48), (0.46, 0.50, 0.34), (0.40, 0.46, 0.30)) }
        else { (far, mid, near) = ((0.34, 0.52, 0.48), (0.28, 0.48, 0.38), (0.24, 0.44, 0.32)) }
        ridge(&c, area, speed: 0.04, base: 122, height: 20, wave: 70, teeth: 0, step: 6, seed: 0, color: hazy(far, 0.62))
        ridge(&c, area, speed: 0.09, base: 139, height: 15, wave: 45, teeth: 2.4, step: 3.5, seed: 1.3, color: hazy(mid, 0.42))
        mist(&c, area, y: 128, height: 32, strength: isDawn ? 0.55 : isNight ? 0.12 : 0.32)
        ridge(&c, area, speed: 0.17, base: 155, height: 10, wave: 30, teeth: 3.2, step: 4.5, seed: 2.1, color: hazy(near, 0.2))
        mist(&c, area, y: 150, height: 22, strength: isDawn ? 0.4 : isNight ? 0.08 : 0.18)
    }

    /// A line of hills; with teeth, its edge is a forest of tiny spruce tips.
    private func ridge(_ c: inout GraphicsContext, _ area: CGRect, speed: Double, base: Double, height: Double, wave: Double,
                       teeth: Double, step: Double, seed: Double, color: Color) {
        let shift = scroll * speed
        let first = Int(((area.minX + shift) / step).rounded(.down)) - 1
        let last = Int(((area.maxX + shift) / step).rounded(.up)) + 1
        var p = Path()
        p.move(to: pt(Double(first) * step - shift, area.maxY))
        for k in first...last {
            let u = Double(k) * step
            var y = base - sin(u / wave + seed) * height - sin(u / (wave * 0.43) + 2 + seed) * height * 0.4
            if teeth > 0 && k.isMultiple(of: 2) { y -= teeth * (0.5 + noise(k) * 0.9) }
            p.addLine(to: pt(u - shift, y))
        }
        p.addLine(to: pt(Double(last) * step - shift, area.maxY))
        c.fill(p, with: .color(color))
    }

    private func mist(_ c: inout GraphicsContext, _ area: CGRect, y: Double, height: Double, strength: Double) {
        let white = isNight ? Color(red: 0.6, green: 0.7, blue: 0.85) : Color.white
        let g = Gradient(stops: [.init(color: white.opacity(0), location: 0), .init(color: white.opacity(strength), location: 0.6),
                                 .init(color: white.opacity(0), location: 1)])
        c.fill(Path(CGRect(x: area.minX, y: y, width: area.width, height: height)),
               with: .linearGradient(g, startPoint: pt(0, y), endPoint: pt(0, y + height)))
    }

    // MARK: Trees

    private func trees(_ c: inout GraphicsContext, _ area: CGRect, speed: Double, spacing: Double, base: Double, height: Double,
                       haze amount: Double, seed: Int, density: Double) {
        slots(area, speed: speed, spacing: spacing) { n, slotX in
            let k = n + seed
            guard noise(k + 17) < density else { return }
            let x = slotX + noise(k) * spacing * 0.6
            let h = height * (0.8 + noise(k + 3) * 0.9)
            let y = base + noise(k + 4) * 2
            // Mostly spruce, as on the ridges, with a few broadleaved trees that turn in autumn.
            if noise(k + 11) < 0.22 { broadleaf(&c, x, y, h * 0.85, amount: amount, seed: k) } else { spruceTree(&c, x, y, h, amount: amount, seed: k) }
        }
    }

    private func spruceTree(_ c: inout GraphicsContext, _ x: Double, _ y: Double, _ h: Double, amount: Double, seed: Int) {
        let green = noise(seed + 5) < 0.5
        spruce(&c, x, y, h, light: green ? (0.24, 0.48, 0.34) : (0.28, 0.53, 0.37), dark: green ? (0.15, 0.35, 0.26) : (0.18, 0.39, 0.28), amount: amount)
    }

    /// A spruce of four tiers, lit from the left.
    func spruce(_ c: inout GraphicsContext, _ x: Double, _ y: Double, _ h: Double, light: RGB, dark: RGB, amount: Double, width: Double = 0.34, snow: Bool? = nil) {
        fill(&c, CGRect(x: x - 1.5, y: y - h * 0.14, width: 3, height: h * 0.14), hazy((0.40, 0.28, 0.20), amount))
        var l = Path(), d = Path(), s = Path()
        let th = h * 0.4
        for i in 0..<4 {
            let t = Double(i)
            let yb = y - h * 0.1 - t * (h * 0.9 - th) / 3, yt = yb - th
            let w = h * width * (1 - t * 0.2)
            poly(&l, [(x - w, yb), (x, yt), (x, yb - 1), (x - w * 0.45, yb - 2.2)])
            poly(&d, [(x, yb - 1), (x, yt), (x + w, yb), (x + w * 0.45, yb - 2.2)])
            poly(&s, [(x - w * 0.62, yt + th * 0.6), (x, yt), (x + w * 0.5, yt + th * 0.5), (x + w * 0.1, yt + th * 0.38), (x - w * 0.2, yt + th * 0.5)])
        }
        c.fill(l, with: .color(hazy(light, amount)))
        c.fill(d, with: .color(hazy(dark, amount)))
        if snow ?? isWinter { c.fill(s, with: .color(hazy((0.95, 0.97, 0.99), amount))) }
    }

    func broadleaf(_ c: inout GraphicsContext, _ x: Double, _ y: Double, _ h: Double, amount: Double, seed: Int) {
        let wood = hazy((0.42, 0.30, 0.21), amount)
        fill(&c, CGRect(x: x - 1.8, y: y - h * 0.5, width: 3.6, height: h * 0.5), wood)
        if isWinter {
            // Bare branches.
            var p = Path()
            for (dx, top) in [(-0.22, 0.78), (0.2, 0.86), (-0.05, 0.98), (0.3, 0.6), (-0.3, 0.6)] {
                p.move(to: pt(x, y - h * 0.42))
                p.addQuadCurve(to: pt(x + dx * h, y - h * top), control: pt(x + dx * h * 0.2, y - h * top * 0.75))
            }
            c.stroke(p, with: .color(wood), style: StrokeStyle(lineWidth: 1.4, lineCap: .round))
            return
        }
        let leaves = leafColors(seed: seed)
        crown(&c, x, y - h * 0.3, h, light: leaves.light, dark: leaves.dark, amount: amount, seed: seed)
        if isSpring && noise(seed + 23) < 0.5 {
            var b = Path()
            for i in 0..<7 { ellipse(&b, x - h * 0.25 + noise(seed + i) * h * 0.5, y - h * 0.55 - noise(seed + i + 9) * h * 0.4, 2, 2) }
            c.fill(b, with: .color(hazy((1, 0.95, 0.96), amount)))
        }
    }

    func leafColors(seed: Int) -> (light: RGB, dark: RGB) {
        if isAutumn {
            switch Int(noise(seed + 21) * 3) {
            case 0: return ((0.92, 0.62, 0.24), (0.78, 0.46, 0.18))
            case 1: return ((0.84, 0.40, 0.24), (0.66, 0.28, 0.18))
            default: return ((0.94, 0.78, 0.32), (0.80, 0.60, 0.22))
            }
        }
        if isWinter { return ((0.60, 0.52, 0.46), (0.48, 0.42, 0.38)) }
        return isSpring ? ((0.56, 0.76, 0.40), (0.42, 0.62, 0.32)) : ((0.45, 0.66, 0.36), (0.32, 0.53, 0.29))
    }

    /// A round crown of leaves, standing on (x, y): shaded on the right, lit at the top left.
    func crown(_ c: inout GraphicsContext, _ x: Double, _ y: Double, _ h: Double, light: RGB, dark: RGB, amount: Double, seed: Int) {
        var d = Path(), l = Path()
        ellipse(&d, x + h * 0.08, y - h * 0.32, h * 0.62, h * 0.56)
        ellipse(&d, x - h * 0.18, y - h * 0.26, h * 0.4, h * 0.36)
        ellipse(&l, x - h * 0.08, y - h * 0.42, h * 0.46, h * 0.42)
        ellipse(&l, x - h * 0.2, y - h * 0.3, h * 0.3, h * 0.26)
        ellipse(&l, x + h * 0.05, y - h * 0.55, h * 0.3, h * 0.24)
        c.fill(d, with: .color(hazy(dark, amount)))
        c.fill(l, with: .color(hazy(light, amount)))
        oval(&c, x - h * 0.12, y - h * 0.5, h * 0.14, h * 0.1, hazy(mix(light, (1, 1, 0.9), 0.3), amount))
    }

    // MARK: Ground

    private func ground(_ c: inout GraphicsContext, _ area: CGRect) {
        let top: RGB, bottom: RGB, way: RGB, edge: RGB, streak: RGB, tuft: RGB
        if isWinter {
            (top, bottom, way, edge, streak, tuft) = ((0.93, 0.95, 0.97), (0.84, 0.88, 0.94), (0.84, 0.85, 0.87), (0.70, 0.74, 0.80), (0.94, 0.95, 0.96), (0.56, 0.62, 0.56))
        } else if isAutumn {
            (top, bottom, way, edge, streak, tuft) = ((0.50, 0.62, 0.36), (0.36, 0.48, 0.28), (0.82, 0.71, 0.53), (0.66, 0.55, 0.40), (0.90, 0.81, 0.65), (0.42, 0.50, 0.26))
        } else {
            (top, bottom, way, edge, streak, tuft) = ((0.46, 0.68, 0.40), (0.30, 0.52, 0.32), (0.85, 0.75, 0.57), (0.68, 0.58, 0.42), (0.92, 0.84, 0.68), (0.26, 0.48, 0.28))
        }
        c.fill(Path(CGRect(x: area.minX, y: 168, width: area.width, height: area.maxY - 168)),
               with: .linearGradient(Gradient(colors: [tint(top), tint(bottom)]), startPoint: pt(0, 168), endPoint: pt(0, 212)))

        // Bushes at the edge of the wood, with bilberries in summer.
        if !isWinter {
            var bush = Path(), berries = Path()
            slots(area, speed: 0.8, spacing: 23) { n, x in
                guard noise(n + 300) < 0.55 else { return }
                let bx = x + noise(n + 301) * 12, s = 0.8 + noise(n + 302) * 0.6
                ellipse(&bush, bx, 171, 12 * s, 7 * s)
                ellipse(&bush, bx + 6 * s, 172, 9 * s, 5 * s)
                if isSummer { for j in 0..<3 { ellipse(&berries, bx - 3 + Double(j) * 3.5, 171 + noise(n + j) * 2, 1.8, 1.8) } }
            }
            c.fill(bush, with: .color(tint(isAutumn ? (0.58, 0.34, 0.22) : (0.20, 0.42, 0.26))))
            c.fill(berries, with: .color(tint((0.25, 0.30, 0.55))))
        }

        // The path, with soft wavy edges and a darker lip on its near side.
        let shift = scroll
        let first = Int(((area.minX + shift) / 8).rounded(.down)) - 1, last = Int(((area.maxX + shift) / 8).rounded(.up)) + 1
        var way1 = Path()
        func topEdge(_ u: Double) -> Double { 174 + sin(u / 23) * 0.8 + sin(u / 9) * 0.4 }
        func nearEdge(_ u: Double) -> Double { 189 + sin(u / 31 + 1) * 1.4 + sin(u / 11) * 0.5 }
        way1.move(to: pt(Double(first) * 8 - shift, topEdge(Double(first) * 8)))
        for k in first...last { way1.addLine(to: pt(Double(k) * 8 - shift, topEdge(Double(k) * 8))) }
        for k in stride(from: last, through: first, by: -1) { way1.addLine(to: pt(Double(k) * 8 - shift, nearEdge(Double(k) * 8))) }
        way1.closeSubpath()
        c.fill(way1.offsetBy(dx: 0, dy: 2), with: .color(tint(edge)))
        c.fill(way1, with: .color(tint(way)))

        var streaks = Path(), stones = Path(), lights = Path(), tufts = Path()
        slots(area, speed: 1, spacing: 27) { n, x in
            ellipse(&streaks, x + noise(n + 40) * 20, 177 + noise(n + 41) * 9, 10 + noise(n + 42) * 12, 1.6)
            let sx = x + noise(n) * 14, sy = 178 + noise(n + 1) * 8, sw = 4 + noise(n + 2) * 4
            ellipse(&stones, sx, sy, sw, 3)
            ellipse(&lights, sx - sw * 0.15, sy - 0.6, sw * 0.5, 1.2)
            if !isWinter {
                // Grass reaching over both edges of the path.
                let a = x + noise(n + 43) * 20
                poly(&tufts, [(a - 3, topEdge(a + shift) + 1.5), (a - 1.5, topEdge(a + shift) - 3.5), (a, topEdge(a + shift)), (a + 2, topEdge(a + shift) - 4), (a + 3.5, topEdge(a + shift) + 1.5)])
                let b = x + noise(n + 44) * 20
                poly(&tufts, [(b - 4, nearEdge(b + shift) + 3), (b - 2, nearEdge(b + shift) - 3), (b, nearEdge(b + shift) + 1), (b + 2.5, nearEdge(b + shift) - 3.5), (b + 4, nearEdge(b + shift) + 3)])
            }
        }
        c.fill(streaks, with: .color(tint(streak)))
        c.fill(stones, with: .color(tint(mix(edge, (0.5, 0.5, 0.5), 0.2))))
        c.fill(lights, with: .color(tint(streak)))
        c.fill(tufts, with: .color(tint(tuft)))

        // The meadow in front, a little faster than the path for depth.
        var grass = Path(), petals: [Path] = [Path(), Path(), Path()], hearts = Path(), caps = Path(), dots = Path(), stems = Path()
        let flowers: [RGB] = isSpring ? [(0.98, 0.98, 0.96), (0.99, 0.85, 0.30), (0.72, 0.58, 0.88)]
            : [(0.98, 0.98, 0.96), (0.99, 0.85, 0.30), (0.56, 0.62, 0.92)]
        slots(area, speed: 1.2, spacing: 19) { n, x in
            let gx = x + noise(n + 4) * 14, gy = 199 + noise(n + 5) * 10, s = 0.8 + noise(n + 7) * 0.7
            if isWinter {
                ellipse(&grass, gx, gy + 2, 16 * s, 4 * s)
                return
            }
            poly(&grass, [(gx - 5 * s, gy), (gx - 3.5 * s, gy - 8 * s), (gx - 1.5 * s, gy - 2), (gx, gy - 10 * s), (gx + 1.5 * s, gy - 2),
                          (gx + 3.5 * s, gy - 7 * s), (gx + 5 * s, gy)])
            let f = noise(n + 6)
            if f < (isAutumn ? 0.08 : 0.42) {
                let fx = gx + 8, fy = gy - 5 - noise(n + 8) * 5
                stems.move(to: pt(fx, fy)); stems.addLine(to: pt(fx - 1, gy))
                let i = Int(noise(n + 9) * 3)
                for a in 0..<5 {
                    let ang = Double(a) * 2 * .pi / 5
                    ellipse(&petals[i], fx + cos(ang) * 1.6, fy + sin(ang) * 1.6, 2.4, 2.4)
                }
                ellipse(&hearts, fx, fy, 1.6, 1.6)
            } else if isAutumn && f > 0.9 {
                // A fly agaric.
                let mx = gx + 9
                stems.move(to: pt(mx, gy - 1)); stems.addLine(to: pt(mx, gy - 6))
                caps.move(to: pt(mx - 4.5, gy - 5.5))
                caps.addQuadCurve(to: pt(mx + 4.5, gy - 5.5), control: pt(mx, gy - 13))
                caps.closeSubpath()
                ellipse(&dots, mx - 1.5, gy - 8, 1.1, 1.1); ellipse(&dots, mx + 1.6, gy - 7.5, 1, 1)
            }
        }
        c.fill(grass, with: .color(tint(isWinter ? (0.97, 0.98, 1) : mix(tuft, (0, 0.1, 0), 0.3))))
        c.stroke(stems, with: .color(tint(isAutumn ? (0.92, 0.88, 0.78) : (0.30, 0.50, 0.30))), lineWidth: 1)
        for i in 0..<3 { c.fill(petals[i], with: .color(tint(flowers[i]))) }
        c.fill(hearts, with: .color(tint((0.96, 0.72, 0.20))))
        c.fill(caps, with: .color(tint((0.86, 0.20, 0.16))))
        c.fill(dots, with: .color(tint((1, 1, 1))))
    }

    private func signpost(_ c: inout GraphicsContext, _ name: String, at x: Double, area: CGRect) {
        guard x > area.minX - 80, x < area.maxX + 80 else { return }
        oval(&c, x, 176, 16, 3, .black.opacity(0.15))
        fill(&c, CGRect(x: x - 2.5, y: 128, width: 5, height: 48), tint((0.50, 0.36, 0.22)))
        fill(&c, CGRect(x: x + 0.5, y: 128, width: 2, height: 48), tint((0.40, 0.28, 0.17)))
        let text = c.resolve(Text(name).font(.system(size: 11, weight: .semibold)).foregroundStyle(Color(red: 0.29, green: 0.20, blue: 0.13)))
        let w = text.measure(in: CGSize(width: 200, height: 30)).width + 16
        // A board pointing the way.
        var board = Path(roundedRect: CGRect(x: x - w / 2 - 3, y: 114, width: w, height: 20), cornerRadius: 3)
        poly(&board, [(x + w / 2 - 6, 114), (x + w / 2 + 5, 124), (x + w / 2 - 6, 134)])
        c.fill(board.offsetBy(dx: 0, dy: 2), with: .color(Color(red: 0.62, green: 0.47, blue: 0.32)))
        c.fill(board, with: .color(Color(red: 0.97, green: 0.91, blue: 0.78)))
        oval(&c, x - w / 2 + 1.5, 124, 2, 2, Color(red: 0.62, green: 0.47, blue: 0.32))
        c.draw(text, at: pt(x - 1, 124))
    }

    // MARK: Weather

    private func weather(_ c: inout GraphicsContext, _ area: CGRect) {
        if isWinter {
            for layer in 0..<2 {
                var p = Path()
                let size = layer == 0 ? 2.2 : 3.4
                for i in 0..<(layer == 0 ? 30 : 16) {
                    let k = i + layer * 50
                    var y = (noise(k + 40) * area.height + time * (10 + noise(k) * 10 + Double(layer) * 8)).truncatingRemainder(dividingBy: area.height)
                    if y < 0 { y += area.height }
                    ellipse(&p, area.minX + noise(k) * area.width + sin(time * 0.8 + Double(k)) * 6, area.minY + y, size, size)
                }
                c.fill(p, with: .color(.white.opacity(layer == 0 ? 0.7 : 0.9)))
            }
        } else if isNight && isSummer {
            for i in 0..<9 {
                let x = area.minX + noise(i + 60) * area.width + sin(time * 0.6 + Double(i) * 2) * 9
                let y = 130 + noise(i + 70) * 50 + cos(time * 0.8 + Double(i)) * 6
                let glow = 0.5 + 0.5 * sin(time * 2 + Double(i) * 1.7)
                oval(&c, x, y, 8, 8, Color(red: 0.95, green: 1, blue: 0.55).opacity(0.22 * glow))
                oval(&c, x, y, 3, 3, Color(red: 0.95, green: 1, blue: 0.60).opacity(glow))
            }
        } else if isAutumn && !isNight {
            // A few leaves drifting down.
            let colors: [RGB] = [(0.90, 0.56, 0.22), (0.84, 0.38, 0.22)]
            for i in 0..<7 {
                var y = (noise(i + 80) * area.height + time * (9 + noise(i + 81) * 6)).truncatingRemainder(dividingBy: area.height)
                if y < 0 { y += area.height }
                let x = area.minX + noise(i + 82) * area.width + sin(time * 0.9 + Double(i)) * 10
                var l = c
                l.translateBy(x: x, y: area.minY + y)
                l.rotate(by: .radians(sin(time * 1.3 + Double(i)) * 0.9))
                oval(&l, 0, 0, 5, 2.6, tint(colors[i % 2]))
            }
        }
    }

    // MARK: Landmarks, standing on (0, 0)

    func draw(_ landmark: Landmark, in c: inout GraphicsContext) {
        switch landmark {
        case .osterode: osterode(&c)
        case .buntenbock: buntenbock(&c)
        case .altenau: altenau(&c)
        case .torfhaus: torfhaus(&c)
        case .brocken: brocken(&c)
        case .dreiAnnen: dreiAnnen(&c)
        case .koenigshuette: koenigshuette(&c)
        case .ruebeland: ruebeland(&c)
        case .altenbrak: altenbrak(&c)
        case .thale: thale(&c)
        default: standIn(landmark, in: &c)
        }
    }
}


/// The places of the Harzer Hexen-Stieg, each standing on (0, 0) in design pixels and drawn after its real model,
/// plus simple stand-ins for the trails that do not have their own pictures yet.
extension JourneyScene {
    // MARK: Building blocks

    var windowLight: Color { isDim ? Color(red: 1, green: 0.84, blue: 0.48) : tint((0.42, 0.55, 0.66)) }
    var spruceGreen: (light: RGB, dark: RGB) { ((0.24, 0.46, 0.33), (0.15, 0.34, 0.26)) }
    var snowWhite: RGB { (0.95, 0.97, 0.99) }

    /// Trees in rows over a hillside, spruce with some beech, filled batch by batch; higher rows are paler.
    func woods(_ c: inout GraphicsContext, in region: Path, top: Double, bottom: Double, left: Double, right: Double,
               spacing: Double = 8, size: Double = 14, beech: Double = 0.3, haze: Double = 0, seed: Int = 0) {
        let step = size * 0.55
        var y = top, r = 0
        while y <= bottom {
            var sl = Path(), sd = Path(), snow = Path()
            var leaves = [(Path(), Path()), (Path(), Path())]
            var x = left, k = seed + r * 131
            while x <= right {
                k += 1
                let tx = x + (noise(k) - 0.5) * spacing * 0.6, ty = y + (noise(k + 1) - 0.5) * step * 0.6
                x += spacing * (0.85 + noise(k + 2) * 0.4)
                guard region.contains(pt(tx, ty - 1)) else { continue }
                let h = size * (0.8 + noise(k + 3) * 0.45) * (0.85 + 0.3 * (y - top) / max(1, bottom - top))
                // Bare beech crowns read as rocks from afar, so in winter the woods show only their snowy spruce.
                if noise(k + 4) < beech && !isWinter {
                    let v = noise(k + 5) < 0.5 ? 0 : 1
                    ellipse(&leaves[v].1, tx + h * 0.06, ty - h * 0.42, h * 0.66, h * 0.62)
                    ellipse(&leaves[v].0, tx - h * 0.1, ty - h * 0.54, h * 0.4, h * 0.36)
                } else {
                    let w1 = h * 0.36, w2 = h * 0.26
                    poly(&sl, [(tx - w1, ty), (tx, ty - h * 0.62), (tx, ty)])
                    poly(&sd, [(tx, ty), (tx, ty - h * 0.62), (tx + w1, ty)])
                    poly(&sl, [(tx - w2, ty - h * 0.38), (tx, ty - h), (tx, ty - h * 0.38)])
                    poly(&sd, [(tx, ty - h * 0.38), (tx, ty - h), (tx + w2, ty - h * 0.38)])
                    poly(&snow, [(tx - w2 * 0.7, ty - h * 0.62), (tx, ty - h), (tx + w2 * 0.55, ty - h * 0.68), (tx, ty - h * 0.72)])
                }
            }
            let far = haze + (bottom - y) / max(1, bottom - top) * 0.16
            for (v, pair) in leaves.enumerated() {
                let colors = leafColors(seed: seed + v * 7)
                c.fill(pair.1, with: .color(hazy(colors.dark, far)))
                c.fill(pair.0, with: .color(hazy(colors.light, far)))
            }
            c.fill(sl, with: .color(hazy(spruceGreen.light, far)))
            c.fill(sd, with: .color(hazy(spruceGreen.dark, far)))
            if isWinter { c.fill(snow, with: .color(hazy(snowWhite, far))) }
            y += step
            r += 1
        }
    }

    /// A hillside: filled dark green under its trees, so no gaps show between them.
    func woodedHill(_ c: inout GraphicsContext, _ hill: Path, beech: Double = 0.3, haze: Double = 0, size: Double = 14, seed: Int = 0) {
        let box = hill.boundingRect
        c.fill(hill, with: .color(hazy(isWinter ? (0.70, 0.76, 0.80) : (0.16, 0.33, 0.25), haze + 0.05)))
        woods(&c, in: hill, top: box.minY + size * 0.6, bottom: box.maxY + 2, left: box.minX, right: box.maxX,
              spacing: size * 0.6, size: size, beech: beech, haze: haze, seed: seed)
    }

    /// A house standing on (x, y). With `timber` it is half-timbered; with `shingles`, clad in boards as in the Upper Harz.
    func house(_ c: inout GraphicsContext, x: Double, y: Double = 0, w: Double, h: Double, wall: RGB = (0.95, 0.91, 0.83),
               roof: RGB = (0.64, 0.30, 0.22), timber: RGB? = nil, shingles: Bool = false, pitch: Double = 0.55,
               floors: Int = 2, windows: Int = 2, chimney: Bool = true, haze: Double = 0) {
        let l = x - w / 2, top = y - h
        c.fill(Path(CGRect(x: l, y: top, width: w, height: h)), with: .color(hazy(wall, haze)))
        if shingles {
            var lines = Path()
            for ly in stride(from: top + 2.5, to: y, by: 2.5) { lines.move(to: pt(l, ly)); lines.addLine(to: pt(l + w, ly)) }
            c.stroke(lines, with: .color(hazy(mix(wall, (0.3, 0.3, 0.3), 0.18), haze)), lineWidth: 0.5)
        }
        fill(&c, CGRect(x: l + w * 0.84, y: top, width: w * 0.16, height: h), hazy(mix(wall, (0.35, 0.3, 0.3), 0.2), haze))
        let storey = h / Double(floors)
        if let timber {
            var beams = Path()
            beams.addRect(CGRect(x: l, y: top, width: w, height: h))
            for f in 1..<floors { beams.move(to: pt(l, top + storey * Double(f))); beams.addLine(to: pt(l + w, top + storey * Double(f))) }
            for j in 1..<4 { beams.move(to: pt(l + w * Double(j) / 4, top)); beams.addLine(to: pt(l + w * Double(j) / 4, y)) }
            for f in 0..<floors {
                let fy = top + storey * Double(f)
                beams.move(to: pt(l, fy + storey)); beams.addLine(to: pt(l + w / 4, fy))
                beams.move(to: pt(l + w, fy + storey)); beams.addLine(to: pt(l + w * 0.75, fy))
            }
            c.stroke(beams, with: .color(hazy(timber, haze)), lineWidth: max(0.8, w * 0.035))
        }
        // Windows on every floor, a door in the middle of the ground floor.
        var panes = Path()
        let ww = min(5.5, w * 0.13), wh = storey * 0.42
        for f in 0..<floors {
            let fy = top + storey * Double(f) + storey * 0.25
            for i in 0..<windows {
                let wx = l + w * (Double(i) + 0.5) / Double(windows) - ww / 2
                if f == floors - 1 && abs(wx + ww / 2 - x) < ww { continue }
                panes.addRect(CGRect(x: wx, y: fy, width: ww, height: wh))
            }
        }
        c.fill(panes, with: .color(haze > 0.2 ? hazy((0.45, 0.55, 0.62), haze) : windowLight))
        fill(&c, CGRect(x: x - w * 0.07, y: y - storey * 0.62, width: w * 0.14, height: storey * 0.62), hazy((0.40, 0.28, 0.20), haze))

        let ridge = top - w * pitch
        if chimney {
            fill(&c, CGRect(x: x + w * 0.2, y: top - w * pitch * 0.55 - 5, width: 3.5, height: 8), hazy((0.55, 0.40, 0.34), haze))
            if haze < 0.2 && (isWinter || isDim) { smoke(&c, x: x + w * 0.2 + 1.7, y: top - w * pitch * 0.55 - 6, size: 0.7) }
        }
        let roofColor = isWinter ? snowWhite : roof
        shape(&c, [(l - 3, top + 0.5), (x, ridge), (x, top + 0.5)], hazy(roofColor, haze))
        shape(&c, [(x, ridge), (l + w + 3, top + 0.5), (x, top + 0.5)], hazy(mix(roofColor, (0.2, 0.22, 0.3), 0.22), haze))
        if isWinter { fill(&c, CGRect(x: l - 3, y: top - 0.5, width: w + 6, height: 1.6), hazy(roof, haze)) }
    }

    enum Spire { case point, hood }

    /// A church tower standing on (x, y), with belfry, clock and a pointed spire or a baroque hood.
    func churchTower(_ c: inout GraphicsContext, x: Double, y: Double = 0, w: Double, h: Double, wall: RGB = (0.92, 0.88, 0.80),
                     spire: Spire, capColor: RGB = (0.28, 0.31, 0.37), cap: Double, haze: Double = 0) {
        let top = y - h
        fill(&c, CGRect(x: x - w / 2, y: top, width: w, height: h), hazy(wall, haze))
        fill(&c, CGRect(x: x + w * 0.2, y: top, width: w * 0.3, height: h), hazy(mix(wall, (0.35, 0.3, 0.3), 0.2), haze))
        // A cornice under the cap, the louvred belfry opening, and the clock below it.
        fill(&c, CGRect(x: x - w / 2 - 0.8, y: top, width: w + 1.6, height: 1.6), hazy(mix(wall, (0.3, 0.3, 0.3), 0.25), haze))
        let ow = w * 0.34, oh = min(h * 0.14, w * 0.8)
        let opening = Path(roundedRect: CGRect(x: x - ow / 2, y: top + 3, width: ow, height: oh), cornerSize: CGSize(width: ow / 2, height: ow / 2))
        c.fill(opening, with: .color(hazy((0.20, 0.18, 0.17), haze)))
        var louvres = Path()
        for ly in stride(from: top + 3 + ow * 0.6, to: top + 3 + oh, by: 1.8) { louvres.move(to: pt(x - ow / 2, ly)); louvres.addLine(to: pt(x + ow / 2, ly)) }
        c.stroke(louvres, with: .color(hazy((0.50, 0.44, 0.38), haze)), lineWidth: 0.6)
        let cy = top + 3 + oh + w * 0.42
        oval(&c, x, cy, w * 0.5, w * 0.5, hazy((0.97, 0.95, 0.88), haze))
        var hands = Path()
        hands.move(to: pt(x, cy - w * 0.17)); hands.addLine(to: pt(x, cy)); hands.addLine(to: pt(x + w * 0.12, cy))
        c.stroke(hands, with: .color(hazy((0.2, 0.18, 0.16), haze)), lineWidth: 0.8)
        let capLit = isWinter ? snowWhite : capColor
        switch spire {
        case .point:
            shape(&c, [(x - w / 2 - 1.5, top), (x, top - cap), (x, top)], hazy(capLit, haze))
            shape(&c, [(x, top - cap), (x + w / 2 + 1.5, top), (x, top)], hazy(mix(capColor, (0.1, 0.1, 0.15), 0.3), haze))
        case .hood:
            // A welsche Haube: a bulging hood, a little lantern, and a point.
            var hood = Path()
            hood.move(to: pt(x - w / 2 - 1, top))
            hood.addCurve(to: pt(x - w * 0.16, top - cap * 0.5), control1: pt(x - w * 0.75, top - cap * 0.28), control2: pt(x - w * 0.2, top - cap * 0.3))
            hood.addLine(to: pt(x + w * 0.16, top - cap * 0.5))
            hood.addCurve(to: pt(x + w / 2 + 1, top), control1: pt(x + w * 0.2, top - cap * 0.3), control2: pt(x + w * 0.75, top - cap * 0.28))
            hood.closeSubpath()
            c.fill(hood, with: .color(hazy(capLit, haze)))
            fill(&c, CGRect(x: x - w * 0.14, y: top - cap * 0.72, width: w * 0.28, height: cap * 0.23), hazy(wall, haze))
            oval(&c, x, top - cap * 0.74, w * 0.36, cap * 0.12, hazy(capLit, haze))
            shape(&c, [(x - w * 0.08, top - cap * 0.76), (x, top - cap), (x + w * 0.08, top - cap * 0.76)], hazy(capLit, haze))
        }
        oval(&c, x, top - cap - 1, 2, 2, hazy((0.86, 0.70, 0.30), haze))
    }

    /// Still water inside `region`, paler towards the far shore, with a few glints that shimmer.
    func water(_ c: inout GraphicsContext, _ region: Path, seed: Int = 0) {
        let box = region.boundingRect
        let near: RGB = isWinter ? (0.70, 0.80, 0.88) : (0.26, 0.48, 0.62), far: RGB = isWinter ? (0.86, 0.91, 0.95) : (0.52, 0.72, 0.84)
        c.fill(region, with: .linearGradient(Gradient(colors: [tint(far), tint(near)]), startPoint: pt(0, box.minY), endPoint: pt(0, box.maxY)))
        var s = c
        s.clip(to: region)
        var glints = Path()
        for i in 0..<Int(max(3, box.width / 18)) {
            let gx = box.minX + noise(seed + i) * box.width + sin(time * 0.8 + Double(i)) * 2
            let gy = box.minY + 1.5 + noise(seed + i + 50) * max(1, box.height - 3)
            ellipse(&glints, gx, gy, 6 + noise(seed + i + 90) * 10, 0.9)
        }
        s.fill(glints, with: .color(.white.opacity(isNight ? 0.25 : 0.6)))
    }

    /// Smoke curling up from a chimney.
    func smoke(_ c: inout GraphicsContext, x: Double, y: Double, size: Double = 1) {
        var p = Path()
        for i in 0..<4 {
            let ph = (time * 0.3 + Double(i) / 4).truncatingRemainder(dividingBy: 1)
            ellipse(&p, x + ph * 8 * size + sin(ph * 6) * 1.5, y - ph * 16 * size, (2 + ph * 5) * size, (1.6 + ph * 4) * size)
        }
        c.fill(p, with: .color((isNight ? Color(red: 0.6, green: 0.64, blue: 0.74) : Color(red: 0.93, green: 0.93, blue: 0.94)).opacity(0.55)))
    }

    func boulders(_ c: inout GraphicsContext, _ rocks: [(Double, Double, Double, Double)], lit: RGB = (0.72, 0.71, 0.69), shade: RGB = (0.56, 0.55, 0.54)) {
        var dark = Path(), light = Path()
        for (x, y, w, h) in rocks {
            dark.addRoundedRect(in: CGRect(x: x - w / 2, y: y - h / 2, width: w, height: h), cornerSize: CGSize(width: h * 0.45, height: h * 0.45))
            light.addRoundedRect(in: CGRect(x: x - w / 2 + 1, y: y - h / 2, width: w * 0.6, height: h * 0.45), cornerSize: CGSize(width: h * 0.2, height: h * 0.2))
        }
        c.fill(dark, with: .color(tint(isWinter ? (0.74, 0.78, 0.84) : shade)))
        c.fill(light, with: .color(tint(isWinter ? snowWhite : lit)))
    }

    /// A cow of the red Harz breed, facing left; grazing with its head down, or looking up.
    func cow(_ c: inout GraphicsContext, x: Double, y: Double = 0, size s: Double = 1, grazing: Bool = false) {
        let coat = tint((0.66, 0.30, 0.18)), dark = tint((0.50, 0.22, 0.14)), horn = tint((0.95, 0.90, 0.78))
        for (lx, d) in [(-7.0, true), (5.0, true), (-5.0, false), (7.0, false)] {
            fill(&c, CGRect(x: x + lx * s - 1.2 * s, y: y - 7 * s, width: 2.4 * s, height: 7 * s), d ? dark : coat)
        }
        c.fill(Path(roundedRect: CGRect(x: x - 10 * s, y: y - 15 * s, width: 20 * s, height: 9.5 * s), cornerRadius: 4 * s), with: .color(coat))
        fill(&c, CGRect(x: x + 3 * s, y: y - 15 * s, width: 7 * s, height: 9.5 * s), dark.opacity(0.35))
        var tail = Path()
        tail.move(to: pt(x + 10 * s, y - 13 * s)); tail.addQuadCurve(to: pt(x + 11.5 * s, y - 5 * s), control: pt(x + 12.5 * s, y - 10 * s))
        c.stroke(tail, with: .color(dark), lineWidth: 1 * s)
        let hx = x - 11 * s, hy = y - (grazing ? 5 : 15) * s
        // The neck joins head and body, so a grazing head does not look like a calf of its own.
        shape(&c, [(x - 8 * s, y - 15 * s), (x - 8 * s, y - 8 * s), (hx + 1 * s, hy + 2.5 * s), (hx + 2 * s, hy - 3 * s)], coat)
        c.fill(Path(roundedRect: CGRect(x: hx - 4 * s, y: hy - 3.5 * s, width: 7 * s, height: 7.5 * s), cornerRadius: 2.5 * s), with: .color(coat))
        oval(&c, hx - 2 * s, hy + 3 * s, 4.5 * s, 3 * s, tint((0.86, 0.62, 0.56)))
        shape(&c, [(hx - 1 * s, hy - 3 * s), (hx + 1 * s, hy - 7 * s), (hx + 2.5 * s, hy - 3 * s)], horn)
        oval(&c, hx - 1.5 * s, hy - 0.5 * s, 1.3 * s, 1.3 * s, tint((0.15, 0.12, 0.1)))
        oval(&c, x - 7 * s, y - 6 * s, 3 * s, 2 * s, tint((0.86, 0.80, 0.40)))
    }

    /// The narrow-gauge steam train with its red-and-cream coaches; facing left unless `facingRight`.
    func steamTrain(_ c: inout GraphicsContext, at x: Double, _ y: Double, angle: Double, scale: Double, coaches: Int, facingRight: Bool = false, steam: Double = 1) {
        let m = facingRight ? -1.0 : 1.0
        // Steam rises straight up whatever the slope, so it is placed in the scene's own frame.
        let lx = -7.5 * m * scale, ly = -11 * scale
        let chimney = pt(x + lx * cos(angle) - ly * sin(angle), y - 1.2 + lx * sin(angle) + ly * cos(angle))
        var t = c
        t.translateBy(x: x, y: y - 1.2)
        t.rotate(by: .radians(angle))
        t.scaleBy(x: scale * m, y: scale)
        let black = tint((0.16, 0.16, 0.19)), red = tint((0.78, 0.20, 0.16)), body = tint((0.56, 0.17, 0.15)), cream = tint((0.94, 0.88, 0.74))
        for n in 0..<coaches {
            let x0 = 10.0 + Double(n) * 16
            t.fill(Path(roundedRect: CGRect(x: x0, y: -10, width: 14.5, height: 9), cornerRadius: 1.5), with: .color(body))
            fill(&t, CGRect(x: x0, y: -7.5, width: 14.5, height: 3), cream)
            for wx in stride(from: x0 + 1.5, to: x0 + 14, by: 3.2) { fill(&t, CGRect(x: wx, y: -7, width: 2, height: 2), isDim ? windowLight : tint((0.36, 0.42, 0.48))) }
            fill(&t, CGRect(x: x0 - 0.5, y: -11, width: 15.5, height: 1.4), tint((0.42, 0.44, 0.46)))
            for wx in [x0 + 2.5, x0 + 5, x0 + 9.5, x0 + 12] { oval(&t, wx, -0.6, 2.2, 2.2, black) }
        }
        t.fill(Path(roundedRect: CGRect(x: -11, y: -7.5, width: 14, height: 5.5), cornerRadius: 2.5), with: .color(black))
        fill(&t, CGRect(x: -8.5, y: -11, width: 2.2, height: 4), black)
        fill(&t, CGRect(x: -9.2, y: -11.8, width: 3.6, height: 1.2), black)
        oval(&t, -3.5, -8, 3, 2.4, black)
        fill(&t, CGRect(x: 2, y: -12, width: 7, height: 10), black)
        fill(&t, CGRect(x: 1.4, y: -13, width: 8.2, height: 1.4), black)
        fill(&t, CGRect(x: 3.5, y: -10.5, width: 3, height: 3), isDim ? windowLight : tint((0.50, 0.56, 0.60)))
        fill(&t, CGRect(x: -12, y: -2.4, width: 21, height: 1.4), red)
        oval(&t, -11.4, -5, 1.8, 1.8, isDim ? windowLight : tint((0.95, 0.92, 0.80)))
        for wx in [-7.5, -4, -0.5, 4.5] { oval(&t, wx, -0.6, 2.8, 2.8, red) }
        // Puffs of steam drifting back and up, the newest smallest.
        var puffs = Path()
        let k = scale * steam
        for i in 0..<6 {
            let p = (time * 0.4 + Double(i) / 6).truncatingRemainder(dividingBy: 1)
            let r = (1.8 + p * 6) * k
            ellipse(&puffs, chimney.x + p * 18 * k * m + sin(Double(i) * 2.1) * 1.5, chimney.y - 1 - p * 20 * k, r * 1.3, r)
        }
        c.fill(puffs, with: .color((isNight ? Color(red: 0.62, green: 0.66, blue: 0.76) : Color(red: 0.96, green: 0.96, blue: 0.97)).opacity(0.85)))
    }

    // MARK: Osterode

    /// A half-timbered town at the edge of the Harz, below its wooded hills, with the baroque hood of St. Aegidien.
    func osterode(_ c: inout GraphicsContext) {
        var hill = Path()
        hill.move(to: pt(-150, 2))
        hill.addCurve(to: pt(-10, -78), control1: pt(-115, -32), control2: pt(-62, -76))
        hill.addCurve(to: pt(150, -34), control1: pt(42, -80), control2: pt(104, -58))
        hill.addLine(to: pt(150, 2))
        hill.closeSubpath()
        woodedHill(&c, hill, beech: 0.35, haze: 0.12, size: 15, seed: 10)
        // Rooftops of the old town behind.
        for (x, w, h, slate) in [(-96.0, 22.0, 20.0, false), (-72, 20, 24, true), (-48, 24, 22, false), (40, 22, 26, true), (64, 24, 22, false), (92, 22, 24, false)] {
            house(&c, x: x, y: -14, w: w, h: h, roof: slate ? (0.32, 0.35, 0.40) : (0.66, 0.32, 0.24), floors: 2, windows: 2, chimney: false, haze: 0.22)
        }
        // St. Aegidien, the market church.
        house(&c, x: 24, y: -6, w: 40, h: 30, wall: (0.90, 0.86, 0.78), roof: (0.30, 0.33, 0.38), pitch: 0.62, floors: 1, windows: 3, chimney: false)
        churchTower(&c, x: 0, y: -6, w: 15, h: 88, spire: .hood, cap: 36)
        // Half-timbered houses in front.
        house(&c, x: -48, w: 30, h: 34, wall: (0.96, 0.92, 0.84), timber: (0.40, 0.24, 0.16), windows: 3)
        house(&c, x: 56, w: 30, h: 36, wall: (0.97, 0.89, 0.72), roof: (0.60, 0.27, 0.21), timber: (0.42, 0.26, 0.16), windows: 3)
        house(&c, x: 88, w: 26, h: 30, wall: (0.93, 0.95, 0.91), roof: (0.30, 0.33, 0.38), timber: (0.30, 0.30, 0.34))
    }

    // MARK: Buntenbock

    /// Meadows and an old mine pond of the Upper Harz, with the little Striegelhaus on its dam and red Harz cattle.
    func buntenbock(_ c: inout GraphicsContext) {
        let meadow: RGB = isWinter ? (0.90, 0.93, 0.96) : isAutumn ? (0.56, 0.62, 0.36) : (0.48, 0.68, 0.38)
        // A hill with the village and a wood on its crest.
        var hill = Path()
        hill.move(to: pt(-190, 2))
        hill.addCurve(to: pt(40, -84), control1: pt(-110, -30), control2: pt(-30, -84))
        hill.addCurve(to: pt(190, 2), control1: pt(100, -84), control2: pt(150, -40))
        hill.closeSubpath()
        c.fill(hill, with: .color(hazy(meadow, 0.18)))
        var crest = Path()
        crest.move(to: pt(-70, -50))
        crest.addCurve(to: pt(40, -84), control1: pt(-40, -74), control2: pt(-10, -84))
        crest.addCurve(to: pt(150, -32), control1: pt(90, -84), control2: pt(130, -56))
        crest.addQuadCurve(to: pt(-70, -50), control: pt(40, -72))
        crest.closeSubpath()
        woods(&c, in: crest, top: -96, bottom: -40, left: -80, right: 160, spacing: 8, size: 14, beech: 0.15, haze: 0.2, seed: 40)
        // Board-clad houses and the little church on the slope.
        for (x, y, w, h, wall) in [(-44.0, -48.0, 18.0, 14.0, (0.90, 0.88, 0.82)), (52, -56, 18, 14, (0.78, 0.82, 0.86)), (72, -50, 18, 14, (0.92, 0.86, 0.70)), (96, -40, 18, 14, (0.90, 0.88, 0.82))] {
            house(&c, x: x, y: y, w: w, h: h, wall: wall, roof: (0.30, 0.33, 0.38), shingles: true, floors: 2, windows: 2, chimney: false, haze: 0.14)
        }
        churchTower(&c, x: 30, y: -62, w: 8, h: 22, wall: (0.95, 0.95, 0.93), spire: .point, cap: 14, haze: 0.14)
        // The pond, held back by a grassy dam.
        var pond = Path()
        pond.move(to: pt(-140, -10))
        pond.addCurve(to: pt(10, -30), control1: pt(-120, -26), control2: pt(-60, -30))
        pond.addCurve(to: pt(124, -10), control1: pt(70, -30), control2: pt(116, -24))
        pond.closeSubpath()
        water(&c, pond, seed: 3)
        var dam = Path()
        dam.move(to: pt(-170, 2))
        dam.addQuadCurve(to: pt(-120, -11), control: pt(-150, -10))
        dam.addLine(to: pt(110, -11))
        dam.addQuadCurve(to: pt(160, 2), control: pt(140, -10))
        dam.closeSubpath()
        c.fill(dam, with: .color(tint(isWinter ? (0.92, 0.94, 0.97) : mix(meadow, (0.2, 0.3, 0.1), 0.15))))
        // The Striegelhaus: a little shingled hut over the outlet.
        house(&c, x: 60, y: -10, w: 16, h: 13, wall: (0.50, 0.44, 0.38), roof: (0.28, 0.30, 0.35), shingles: true, pitch: 0.75, floors: 1, windows: 1, chimney: false)
        // In winter the cattle stay in the barn.
        if !isWinter {
            cow(&c, x: 42, y: 2, size: 1.05, grazing: true)
            cow(&c, x: 100, y: 1, size: 0.95)
        }
    }

    // MARK: Altenau

    /// The old mining town at the head of the Oker valley: board-clad houses in many colours and the wooden church.
    func altenau(_ c: inout GraphicsContext) {
        var left = Path()
        left.move(to: pt(-210, 2))
        left.addCurve(to: pt(-80, -100), control1: pt(-170, -50), control2: pt(-130, -100))
        left.addCurve(to: pt(20, -20), control1: pt(-40, -100), control2: pt(-10, -50))
        left.addLine(to: pt(20, 2)); left.closeSubpath()
        var right = Path()
        right.move(to: pt(-20, 2))
        right.addCurve(to: pt(96, -110), control1: pt(20, -60), control2: pt(50, -110))
        right.addCurve(to: pt(220, 2), control1: pt(150, -110), control2: pt(190, -50))
        right.closeSubpath()
        woodedHill(&c, right, beech: 0.2, haze: 0.16, size: 14, seed: 70)
        woodedHill(&c, left, beech: 0.2, haze: 0.1, size: 15, seed: 90)
        // Houses up the slope, clad in painted boards.
        let paints: [RGB] = [(0.70, 0.76, 0.82), (0.92, 0.80, 0.56), (0.94, 0.93, 0.90), (0.62, 0.70, 0.62), (0.86, 0.64, 0.56)]
        for (i, (x, y, w, h)) in [(-90.0, -26.0, 22.0, 18.0), (-62, -16, 24, 20), (76, -40, 20, 18), (100, -30, 24, 20), (124, -20, 20, 18)].enumerated() {
            house(&c, x: x, y: y, w: w, h: h, wall: paints[i % paints.count], roof: (0.30, 0.33, 0.38), shingles: true, chimney: false, haze: 0.1)
        }
        // St. Nikolai, built of wood, with its hooded tower.
        house(&c, x: 24, y: -2, w: 40, h: 26, wall: (0.93, 0.93, 0.90), roof: (0.30, 0.33, 0.38), shingles: true, pitch: 0.6, floors: 1, windows: 3, chimney: false)
        churchTower(&c, x: 54, y: -2, w: 13, h: 52, wall: (0.93, 0.93, 0.90), spire: .hood, cap: 30)
        house(&c, x: -40, w: 28, h: 30, wall: paints[1], roof: (0.30, 0.33, 0.38), shingles: true, windows: 3)
        house(&c, x: 86, w: 28, h: 30, wall: paints[0], roof: (0.30, 0.33, 0.38), shingles: true, windows: 3)
        house(&c, x: 114, w: 24, h: 26, wall: paints[4], roof: (0.30, 0.33, 0.38), shingles: true)
    }

    // MARK: Torfhaus

    /// High moorland with cotton grass and a boardwalk, and the Brocken across the way.
    func torfhaus(_ c: inout GraphicsContext) {
        // The Brocken in the distance, with its tower.
        let fh = 0.38
        var far = Path()
        far.move(to: pt(-110, -18))
        far.addCurve(to: pt(6, -88), control1: pt(-60, -40), control2: pt(-24, -86))
        far.addQuadCurve(to: pt(54, -88), control: pt(30, -96))
        far.addCurve(to: pt(170, -18), control1: pt(86, -86), control2: pt(130, -40))
        far.closeSubpath()
        c.fill(far, with: .color(hazy(isWinter ? (0.92, 0.94, 0.97) : (0.60, 0.62, 0.42), fh)))
        var s = c
        s.clip(to: far)
        var forest = Path()
        forest.move(to: pt(-120, -40))
        for i in 0...76 {
            let x = -120 + Double(i) * 4
            forest.addLine(to: pt(x, -56 + abs(x - 30) * 0.12 + (i.isMultiple(of: 2) ? 0 : 3)))
        }
        forest.addLine(to: pt(200, 0)); forest.addLine(to: pt(-120, 0)); forest.closeSubpath()
        s.fill(forest, with: .color(hazy((0.20, 0.40, 0.31), fh)))
        // The TV tower, the Brockenhaus dome and the hotel, small with distance.
        let white = hazy((0.95, 0.95, 0.96), fh - 0.08)
        fill(&c, CGRect(x: 28.5, y: -124, width: 3, height: 36), white)
        fill(&c, CGRect(x: 26.5, y: -118, width: 7, height: 5), white)
        for i in 0..<3 { fill(&c, CGRect(x: 29.2, y: -132 - Double(i) * 3, width: 1.6, height: 1.6), hazy((0.82, 0.30, 0.26), fh - 0.1)) }
        var dome = Path()
        dome.addArc(center: pt(44, -90), radius: 4.5, startAngle: .degrees(180), endAngle: .degrees(0), clockwise: false)
        c.fill(dome, with: .color(hazy((0.98, 0.98, 0.99), fh - 0.08)))
        fill(&c, CGRect(x: 39, y: -90, width: 10, height: 3), white)
        fill(&c, CGRect(x: 8, y: -93, width: 12, height: 5), white)
        fill(&c, CGRect(x: 12, y: -99, width: 4, height: 6), white)

        // The moor.
        let moor: RGB = isWinter ? (0.90, 0.93, 0.96) : isAutumn ? (0.66, 0.46, 0.32) : (0.56, 0.56, 0.34)
        var plain = Path()
        plain.move(to: pt(-200, 2))
        plain.addCurve(to: pt(-60, -26), control1: pt(-170, -18), control2: pt(-110, -26))
        plain.addCurve(to: pt(150, -30), control1: pt(20, -26), control2: pt(100, -30))
        plain.addCurve(to: pt(220, 2), control1: pt(190, -30), control2: pt(210, -12))
        plain.closeSubpath()
        c.fill(plain, with: .color(tint(moor)))
        var patches = Path()
        for i in 0..<26 {
            ellipse(&patches, -160 + noise(i + 400) * 340, -20 + noise(i + 401) * 18, 14 + noise(i + 402) * 16, 3)
        }
        var m = c
        m.clip(to: plain)
        m.fill(patches, with: .color(tint(mix(moor, (0.25, 0.25, 0.15), 0.25))))
        water(&c, Path(ellipseIn: CGRect(x: -10, y: -22, width: 78, height: 10)), seed: 8)
        // Stunted spruce and silver snags.
        for (x, h) in [(-110.0, 18.0), (-84, 12), (-20, 14), (78, 16), (96, 11), (124, 19)] {
            spruce(&c, x, -22 + noise(Int(x) + 500) * 4, h, light: spruceGreen.light, dark: spruceGreen.dark, amount: 0.1, width: 0.28)
        }
        var snags = Path()
        for x in [-60.0, 104, 138] {
            snags.move(to: pt(x, -20)); snags.addLine(to: pt(x, -38))
            snags.move(to: pt(x, -30)); snags.addLine(to: pt(x + 4, -33))
            snags.move(to: pt(x, -26)); snags.addLine(to: pt(x - 4, -29))
        }
        c.stroke(snags, with: .color(tint((0.70, 0.70, 0.68))), lineWidth: 1.3)
        // The boardwalk across the moor.
        let walk = outline([(14, 3), (44, 3), (150, -24), (140, -24)])
        c.fill(walk, with: .color(tint(isWinter ? (0.86, 0.88, 0.92) : (0.66, 0.50, 0.34))))
        var planks = Path()
        for i in 0..<18 {
            let t = Double(i) / 18
            let y = 3 - t * 27, x0 = 14 + t * 126, x1 = 44 + t * 106
            planks.move(to: pt(x0, y)); planks.addLine(to: pt(x1, y))
        }
        c.stroke(planks, with: .color(tint((0.46, 0.34, 0.24))), lineWidth: 0.7)
        // Cotton grass in summer.
        if isSummer || isSpring {
            var tufts = Path()
            for i in 0..<40 {
                ellipse(&tufts, -150 + noise(i + 450) * 300, -2 - noise(i + 451) * 22, 2.6, 2.4)
            }
            var t = c
            t.clip(to: plain)
            t.fill(tufts, with: .color(tint((0.99, 0.99, 0.97))))
        }
    }

    // MARK: Drei Annen Hohne

    /// The forest station of the Brocken railway, with a steam train waiting at the platform.
    func dreiAnnen(_ c: inout GraphicsContext) {
        var hill = Path()
        hill.move(to: pt(-220, 2))
        hill.addCurve(to: pt(10, -84), control1: pt(-150, -60), control2: pt(-70, -84))
        hill.addCurve(to: pt(220, 2), control1: pt(90, -84), control2: pt(170, -50))
        hill.closeSubpath()
        woodedHill(&c, hill, beech: 0.12, haze: 0.14, size: 15, seed: 120)
        // The station house.
        house(&c, x: -64, y: -5, w: 42, h: 30, wall: (0.95, 0.88, 0.74), roof: (0.60, 0.27, 0.21), timber: (0.42, 0.24, 0.16), pitch: 0.45, windows: 3)
        // Platform and rails.
        fill(&c, CGRect(x: -500, y: -1, width: 1000, height: 2), tint((0.38, 0.34, 0.32)))
        shape(&c, [(-130, -1), (-120, -6), (120, -6), (130, -1)], tint((0.66, 0.64, 0.62)))
        fill(&c, CGRect(x: -120, y: -6, width: 240, height: 1.2), tint((0.92, 0.90, 0.86)))
        // A water crane for the engines.
        let iron = tint((0.20, 0.22, 0.26))
        fill(&c, CGRect(x: 96, y: -36, width: 4, height: 32), iron)
        fill(&c, CGRect(x: 80, y: -36, width: 20, height: 3), iron)
        fill(&c, CGRect(x: 80, y: -36, width: 2.4, height: 8), iron)
        steamTrain(&c, at: 46, -1, angle: 0, scale: 1.9, coaches: 3, facingRight: true, steam: 1.4)
    }

    // MARK: Königshütte

    /// A village on the Bode by its reservoir, under the ruin of the Königsburg, with a little waterfall.
    func koenigshuette(_ c: inout GraphicsContext) {
        var left = Path()
        left.move(to: pt(-210, 2))
        left.addCurve(to: pt(-100, -60), control1: pt(-180, -30), control2: pt(-140, -60))
        left.addCurve(to: pt(10, -12), control1: pt(-60, -60), control2: pt(-20, -36))
        left.addLine(to: pt(10, 2)); left.closeSubpath()
        var right = Path()
        right.move(to: pt(-14, 2)); right.addLine(to: pt(-14, -8))
        right.addCurve(to: pt(30, -86), control1: pt(0, -40), control2: pt(10, -86))
        right.addCurve(to: pt(210, 2), control1: pt(90, -86), control2: pt(170, -50))
        right.closeSubpath()
        woodedHill(&c, left, beech: 0.4, haze: 0.18, size: 14, seed: 150)
        woodedHill(&c, right, beech: 0.4, haze: 0.06, size: 15, seed: 170)
        // The ruin of the Königsburg on the crest.
        let stone = tint((0.68, 0.62, 0.55)), shade = tint((0.54, 0.49, 0.44))
        var ruin = c
        // Over the crest of the hill, which falls away to the left of x 30.
        ruin.translateBy(x: 4, y: -2)
        // The crag it stands on reaches down into the trees, so no wall hangs in the air.
        shape(&ruin, [(0, -52), (8, -70), (14, -81), (78, -81), (84, -68), (94, -54), (70, -62), (44, -58), (22, -63)], shade)
        shape(&ruin, [(34, -80), (34, -118), (38, -121), (41, -116), (45, -123), (49, -117), (53, -120), (56, -116), (56, -80)], stone)
        shape(&ruin, [(48, -80), (48, -118), (49, -117), (53, -120), (56, -116), (56, -80)], shade)
        shape(&ruin, [(56, -82), (56, -96), (62, -99), (66, -94), (72, -97), (78, -90), (78, -80)], stone)
        shape(&ruin, [(14, -80), (14, -92), (20, -95), (26, -90), (34, -92), (34, -80)], stone)
        var slits = Path()
        for (x, y) in [(40.0, -110.0), (40, -96), (51, -104)] { slits.addRect(CGRect(x: x, y: y, width: 2, height: 5)) }
        slits.addRoundedRect(in: CGRect(x: 63, y: -92, width: 5, height: 7), cornerSize: CGSize(width: 2.5, height: 2.5))
        ruin.fill(slits, with: .color(tint((0.22, 0.20, 0.20))))
        // The waterfall tumbling off the rocks into the reservoir.
        boulders(&c, [(66, -44, 16, 9), (74, -34, 14, 8), (60, -26, 12, 7), (78, -18, 16, 8)])
        var fall = Path()
        fall.addRoundedRect(in: CGRect(x: 66, y: -44, width: 6, height: 34), cornerSize: CGSize(width: 2, height: 2))
        c.fill(fall, with: .color(tint(isWinter ? (0.86, 0.92, 0.98) : (0.80, 0.90, 0.96))))
        var streams = Path()
        for i in 0..<4 {
            let y = -44 + ((time * 22 + Double(i) * 9).truncatingRemainder(dividingBy: 34))
            streams.addRect(CGRect(x: 67 + Double(i % 2) * 2.5, y: y, width: 1.2, height: 5))
        }
        c.fill(streams, with: .color(.white.opacity(0.9)))
        // The reservoir.
        var lake = Path()
        lake.move(to: pt(-190, 1))
        lake.addCurve(to: pt(-60, -17), control1: pt(-160, -14), control2: pt(-110, -17))
        lake.addCurve(to: pt(150, -12), control1: pt(20, -17), control2: pt(110, -12))
        lake.addCurve(to: pt(200, 1), control1: pt(180, -12), control2: pt(195, -4))
        lake.closeSubpath()
        water(&c, lake, seed: 12)
        oval(&c, 69, -11, 16, 3, .white.opacity(0.7))
        // Houses by the water.
        house(&c, x: -70, y: -14, w: 26, h: 26, wall: (0.95, 0.91, 0.82), timber: (0.42, 0.26, 0.16))
        house(&c, x: -40, y: -14, w: 22, h: 22, wall: (0.92, 0.88, 0.76), roof: (0.30, 0.33, 0.38), timber: (0.42, 0.26, 0.16))
    }

    // MARK: Rübeland

    /// A pale limestone cliff with the lit mouth of a show cave, its dripstones, and bats at dusk.
    func ruebeland(_ c: inout GraphicsContext) {
        let lime: RGB = (0.86, 0.84, 0.79), limeShade: RGB = (0.70, 0.69, 0.67)
        let cliffTop: [(Double, Double)] = [(-130, -24), (-108, -50), (-90, -62), (-66, -80), (-36, -88), (-6, -96), (24, -104), (56, -98), (86, -82), (112, -64), (134, -44), (152, -20)]
        // Woods on top of the cliff.
        var crown = Path()
        crown.move(to: pt(cliffTop[0].0, cliffTop[0].1 + 4))
        for p in cliffTop { crown.addLine(to: pt(p.0, p.1 - 12)) }
        for p in cliffTop.reversed() { crown.addLine(to: pt(p.0, p.1 + 4)) }
        crown.closeSubpath()
        woods(&c, in: crown, top: -120, bottom: -50, left: -100, right: 140, spacing: 7, size: 13, beech: 0.4, haze: 0.08, seed: 200)
        let cliff = outline([(-150, 2)] + cliffTop + [(166, 2)])
        c.fill(cliff, with: .color(tint(lime)))
        var s = c
        s.clip(to: cliff)
        shape(&s, [(24, -110), (150, -110), (150, 4), (80, 4)], tint(limeShade))
        // Ledges and cracks in the rock.
        // Cracks and the shadows of overhangs, scattered over the face.
        var cracks = Path(), overhangs = Path()
        for i in 0..<26 {
            let x = -120 + noise(i + 210) * 260, y = -90 + noise(i + 213) * 80, l = 8 + noise(i + 212) * 18
            cracks.move(to: pt(x, y))
            cracks.addLine(to: pt(x + (noise(i + 211) - 0.5) * 5, y + l * 0.5))
            cracks.addLine(to: pt(x + (noise(i + 214) - 0.5) * 7, y + l))
        }
        for i in 0..<10 {
            let x = -110 + noise(i + 240) * 240, y = -80 + noise(i + 241) * 64, w = 12 + noise(i + 242) * 16
            overhangs.move(to: pt(x - w / 2, y)); overhangs.addQuadCurve(to: pt(x + w / 2, y), control: pt(x, y + 3.5))
            overhangs.addQuadCurve(to: pt(x - w / 2, y), control: pt(x, y + 1.5))
        }
        s.fill(overhangs, with: .color(tint(mix(limeShade, (0.3, 0.3, 0.3), 0.25))))
        s.stroke(cracks, with: .color(tint(mix(limeShade, (0.3, 0.3, 0.3), 0.35)).opacity(0.7)), lineWidth: 0.9)
        var tufts = Path()
        for i in 0..<7 { ellipse(&tufts, -90 + noise(i + 230) * 200, -70 + noise(i + 231) * 50, 6 + noise(i + 232) * 5, 2.5) }
        s.fill(tufts, with: .color(tint(isWinter ? snowWhite : (0.40, 0.58, 0.34))))
        // The cave mouth, lit from inside, with dripstones.
        var mouth = Path()
        mouth.move(to: pt(42, 0)); mouth.addLine(to: pt(42, -18))
        mouth.addQuadCurve(to: pt(72, -18), control: pt(57, -44))
        mouth.addLine(to: pt(72, 0)); mouth.closeSubpath()
        c.fill(mouth, with: .color(tint((0.14, 0.11, 0.10))))
        var glow = c
        glow.clip(to: mouth)
        glow.fill(Path(ellipseIn: CGRect(x: 40, y: -26, width: 34, height: 34)),
                  with: .radialGradient(Gradient(colors: [Color(red: 1, green: 0.78, blue: 0.42).opacity(0.9), .clear]), center: pt(57, -2), startRadius: 2, endRadius: 20))
        var drips = Path()
        for (x, l) in [(48.0, 7.0), (53, 10), (58, 6), (62, 9), (67, 6)] { poly(&drips, [(x - 1.6, -24 - (x > 55 ? 0 : 2)), (x, -24 + l), (x + 1.6, -24)]) }
        for (x, l) in [(50.0, 5.0), (64, 7)] { poly(&drips, [(x - 2, 0), (x, -l), (x + 2, 0)]) }
        glow.fill(drips, with: .color(tint((0.80, 0.72, 0.60))))
        // A lamp by the entrance.
        fill(&c, CGRect(x: 80, y: -22, width: 1.6, height: 22), tint((0.22, 0.22, 0.24)))
        oval(&c, 80.8, -23, 4, 4, isDim ? Color(red: 1, green: 0.85, blue: 0.5) : tint((0.85, 0.85, 0.80)))
        if isDim { oval(&c, 80.8, -23, 14, 14, Color(red: 1, green: 0.8, blue: 0.4).opacity(0.25)) }
        // The Bode in front.
        water(&c, outline([(-150, -5), (150, -4), (150, 0), (-150, 0)]), seed: 20)
        // Bats flitting about at dusk and night.
        if isDim {
            var bats = Path()
            for i in 0..<3 {
                let bx = 56 + sin(time * 0.9 + Double(i) * 2.1) * 30, by = -58 + cos(time * 1.3 + Double(i)) * 14
                let flap = sin(time * 12 + Double(i)) * 2
                poly(&bats, [(bx - 5, by - flap), (bx - 2, by - 1), (bx, by - 2), (bx + 2, by - 1), (bx + 5, by - flap), (bx + 1, by + 1.5), (bx - 1, by + 1.5)])
            }
            c.fill(bats, with: .color(Color(red: 0.12, green: 0.10, blue: 0.14)))
        }
    }

    // MARK: Altenbrak

    /// A quiet village deep in the wooded Bode valley, with its little church and a footbridge over the river.
    func altenbrak(_ c: inout GraphicsContext) {
        var left = Path()
        left.move(to: pt(-230, 2))
        left.addCurve(to: pt(-110, -118), control1: pt(-200, -60), control2: pt(-160, -118))
        left.addCurve(to: pt(-4, -8), control1: pt(-70, -118), control2: pt(-30, -40))
        left.addLine(to: pt(-4, 2)); left.closeSubpath()
        var right = Path()
        right.move(to: pt(0, 2)); right.addLine(to: pt(0, -8))
        right.addCurve(to: pt(110, -120), control1: pt(40, -50), control2: pt(70, -120))
        right.addCurve(to: pt(230, 2), control1: pt(160, -120), control2: pt(200, -60))
        right.closeSubpath()
        woodedHill(&c, left, beech: 0.55, haze: 0.1, size: 15, seed: 240)
        woodedHill(&c, right, beech: 0.55, haze: 0.04, size: 15, seed: 260)
        // The valley floor.
        var floor = Path()
        floor.move(to: pt(-190, 2))
        floor.addCurve(to: pt(10, -20), control1: pt(-150, -14), control2: pt(-60, -20))
        floor.addCurve(to: pt(200, 2), control1: pt(80, -20), control2: pt(170, -12))
        floor.closeSubpath()
        c.fill(floor, with: .color(tint(isWinter ? (0.92, 0.94, 0.97) : isAutumn ? (0.52, 0.62, 0.36) : (0.46, 0.66, 0.38))))
        // The church and houses.
        house(&c, x: 70, y: -14, w: 28, h: 18, wall: (0.96, 0.95, 0.92), roof: (0.30, 0.33, 0.38), pitch: 0.55, floors: 1, windows: 2, chimney: false)
        churchTower(&c, x: 52, y: -14, w: 10, h: 36, wall: (0.96, 0.95, 0.92), spire: .point, cap: 22)
        house(&c, x: 100, y: -12, w: 24, h: 24, wall: (0.95, 0.91, 0.82), timber: (0.42, 0.26, 0.16))
        house(&c, x: -30, y: -16, w: 24, h: 24, wall: (0.95, 0.91, 0.82), timber: (0.42, 0.26, 0.16))
        house(&c, x: 2, y: -18, w: 22, h: 22, wall: (0.92, 0.88, 0.76), roof: (0.30, 0.33, 0.38), timber: (0.42, 0.26, 0.16))
        // The Bode, winding through.
        var river = Path()
        river.move(to: pt(-170, 1))
        river.addCurve(to: pt(170, -1), control1: pt(-40, -14), control2: pt(40, 4))
        river.addCurve(to: pt(-170, 1), control1: pt(40, 10), control2: pt(-40, -8))
        river.closeSubpath()
        water(&c, river, seed: 30)
        // A wooden footbridge.
        let wood = tint((0.52, 0.38, 0.26))
        fill(&c, CGRect(x: 18, y: -8, width: 36, height: 2.4), wood)
        var rail = Path()
        rail.move(to: pt(18, -14)); rail.addLine(to: pt(54, -14))
        for x in stride(from: 18.0, through: 54, by: 6) { rail.move(to: pt(x, -14)); rail.addLine(to: pt(x, -8)) }
        c.stroke(rail, with: .color(wood), lineWidth: 1.1)
    }

    // MARK: Thale

    /// The mouth of the Bode gorge between Rosstrappe and Hexentanzplatz, with the cable car, and a witch on her broom.
    func thale(_ c: inout GraphicsContext) {
        let granite: RGB = (0.76, 0.69, 0.65), graniteShade: RGB = (0.58, 0.52, 0.52)
        // Deep in the gorge: the far walls in shadow, wooded.
        let deep = outline([(-10, -96), (22, -112), (54, -96), (42, 2), (4, 2)])
        c.fill(deep, with: .linearGradient(Gradient(colors: [hazy((0.44, 0.44, 0.48), 0.3), hazy((0.26, 0.28, 0.30), 0.1)]), startPoint: pt(0, -110), endPoint: pt(0, 0)))
        woods(&c, in: deep, top: -100, bottom: -10, left: -10, right: 56, spacing: 8, size: 11, beech: 0.3, haze: 0.45, seed: 280)
        // Rosstrappe on the left, the Hexentanzplatz on the right, both of rounded granite blocks.
        let leftCliff: [(Double, Double)] = [(-230, 2), (-190, -40), (-160, -86), (-132, -110), (-110, -116), (-96, -124), (-76, -120), (-58, -132),
                                             (-46, -128), (-38, -140), (-30, -138), (-26, -118), (-16, -108), (-10, -80), (-2, -50), (4, -24), (10, 2)]
        let rightCliff: [(Double, Double)] = [(34, 2), (37, -36), (41, -72), (45, -100), (52, -112), (78, -114), (100, -112), (130, -118),
                                              (160, -108), (190, -70), (220, 2)]
        for (pts, isLeft) in [(leftCliff, true), (rightCliff, false)] {
            let cliff = outline(pts)
            c.fill(cliff, with: .color(tint(isLeft ? granite : mix(granite, graniteShade, 0.45))))
            var s = c
            s.clip(to: cliff)
            // The side facing the gorge lies in shade.
            if isLeft { shape(&s, [(-70, -140), (-30, -140), (20, 4), (-20, 4)], tint(graniteShade)) }
            else { shape(&s, [(30, -140), (56, -140), (50, 4), (30, 4)], tint(mix(graniteShade, (0.3, 0.3, 0.32), 0.2))) }
            // Granite weathers into stacked, rounded blocks.
            var blocks = Path()
            for i in 0..<44 {
                let bx = (isLeft ? -200 : 40) + noise(i + (isLeft ? 0 : 90)) * (isLeft ? 220 : 180)
                let by = -130 + noise(i + (isLeft ? 300 : 390)) * 126
                let bw = 12 + noise(i + 500) * 14, bh = 7 + noise(i + 510) * 6
                blocks.addRoundedRect(in: CGRect(x: bx - bw / 2, y: by - bh / 2, width: bw, height: bh), cornerSize: CGSize(width: bh * 0.45, height: bh * 0.45))
            }
            s.fill(blocks, with: .color(tint(graniteShade).opacity(0.35)))
            s.stroke(blocks, with: .color(tint(mix(graniteShade, (0.3, 0.28, 0.3), 0.3)).opacity(0.4)), lineWidth: 0.7)
        }
        // Trees on the ledges and along the tops.
        for (pts, seed) in [(leftCliff, 300), (rightCliff, 320)] {
            var band = Path()
            let top = pts.dropFirst().dropLast()
            band.move(to: pt(top.first!.0, top.first!.1 + 6))
            for p in top { band.addLine(to: pt(p.0, p.1 - 10)) }
            for p in top.reversed() { band.addLine(to: pt(p.0, p.1 + 7)) }
            band.closeSubpath()
            woods(&c, in: band, top: -150, bottom: 0, left: -230, right: 220, spacing: 9, size: 12, beech: 0.25, haze: 0.04, seed: seed)
        }
        // The Bode leaving the gorge.
        var river = Path()
        river.move(to: pt(14, -6)); river.addLine(to: pt(34, -6))
        river.addCurve(to: pt(110, 1), control1: pt(50, -2), control2: pt(80, 1))
        river.addLine(to: pt(-50, 1))
        river.addCurve(to: pt(14, -6), control1: pt(-20, 1), control2: pt(0, -2))
        river.closeSubpath()
        water(&c, river, seed: 40)
        // The cable car up to the Hexentanzplatz.
        let top = pt(62, -114), bottom = pt(170, -4)
        fill(&c, CGRect(x: 50, y: -123, width: 18, height: 10), tint((0.86, 0.82, 0.76)))
        fill(&c, CGRect(x: 49, y: -125, width: 20, height: 2.4), tint((0.30, 0.33, 0.38)))
        fill(&c, CGRect(x: 53, y: -120, width: 4, height: 3), isDim ? windowLight : tint((0.42, 0.55, 0.66)))
        var cable = Path()
        cable.move(to: top); cable.addLine(to: bottom)
        cable.move(to: pt(top.x + 3, top.y + 2)); cable.addLine(to: pt(bottom.x + 3, bottom.y + 2))
        c.stroke(cable, with: .color(tint((0.25, 0.25, 0.28))), lineWidth: 0.7)
        for (i, phase) in [0.0, 0.5].enumerated() {
            let t = 0.15 + 0.7 * (0.5 + 0.5 * sin(time * 0.08 + phase * .pi))
            let gx = top.x + (bottom.x - top.x) * t + Double(i) * 3, gy = top.y + (bottom.y - top.y) * t + Double(i) * 2
            fill(&c, CGRect(x: gx - 0.5, y: gy, width: 1, height: 5), tint((0.25, 0.25, 0.28)))
            c.fill(Path(roundedRect: CGRect(x: gx - 4.5, y: gy + 5, width: 9, height: 8), cornerRadius: 2), with: .color(tint(i == 0 ? (0.84, 0.22, 0.18) : (0.96, 0.78, 0.24))))
            fill(&c, CGRect(x: gx - 3.5, y: gy + 6.5, width: 7, height: 2.6), isDim ? windowLight : tint((0.80, 0.88, 0.94)))
        }
        // A witch on her broom, on her way to the dancing ground.
        let wx = 10 + sin(time * 0.25) * 14, wy = -150 + sin(time * 1.1) * 3
        let witch = tint((0.20, 0.16, 0.24))
        var broom = Path()
        broom.move(to: pt(wx - 12, wy + 3)); broom.addLine(to: pt(wx + 10, wy - 1))
        c.stroke(broom, with: .color(tint((0.56, 0.40, 0.24))), lineWidth: 1.2)
        shape(&c, [(wx - 12, wy + 3), (wx - 19, wy - 1), (wx - 20, wy + 6), (wx - 17, wy + 8)], tint((0.80, 0.66, 0.36)))
        shape(&c, [(wx - 5, wy + 2), (wx + 1, wy - 8), (wx + 4, wy + 1)], witch)
        shape(&c, [(wx - 5, wy + 2), (wx - 11, wy - 3 + sin(time * 4) * 1.5), (wx - 2, wy - 2)], witch)
        oval(&c, wx + 1.5, wy - 9, 4, 4, tint((0.86, 0.80, 0.62)))
        shape(&c, [(wx - 2.5, wy - 10), (wx + 1, wy - 18), (wx + 5.5, wy - 10)], witch)
        fill(&c, CGRect(x: wx - 4, y: wy - 11, width: 11, height: 1.6), witch)
    }


    // MARK: Stand-ins for the other trails

    /// Simple shapes for the places of trails that do not have their own pictures yet.
    func standIn(_ landmark: Landmark, in c: inout GraphicsContext) {
        let wall = tint((0.93, 0.89, 0.81)), roof = tint((0.62, 0.32, 0.25)), wood = tint((0.42, 0.30, 0.21))
        let stone = tint((0.78, 0.66, 0.49)), hill = tint((0.30, 0.50, 0.37)), slate = tint((0.25, 0.29, 0.34))
        func simpleHouse(_ x: Double, _ w: Double, _ h: Double, _ top: Color) {
            fill(&c, CGRect(x: x - w / 2, y: -h, width: w, height: h), wall)
            shape(&c, [(x - w / 2 - 5, -h), (x, -h - w * 0.45), (x + w / 2 + 5, -h)], top)
            fill(&c, CGRect(x: x - 4, y: -13, width: 8, height: 13), wood)
            fill(&c, CGRect(x: x - w / 2 + 5, y: -h + 6, width: 7, height: 7), windowLight)
            fill(&c, CGRect(x: x + w / 2 - 12, y: -h + 6, width: 7, height: 7), windowLight)
        }
        switch landmark {
        case .castle:
            shape(&c, [(-80, 0), (-30, -40), (40, -38), (80, 0)], hill)
            fill(&c, CGRect(x: -30, y: -74, width: 58, height: 36), stone)
            fill(&c, CGRect(x: -40, y: -92, width: 16, height: 54), stone)
            fill(&c, CGRect(x: 24, y: -84, width: 16, height: 46), stone)
            shape(&c, [(-43, -92), (-32, -112), (-21, -92)], roof)
            shape(&c, [(21, -84), (32, -104), (43, -84)], roof)
            for x in stride(from: -20.0, through: 12, by: 12) { fill(&c, CGRect(x: x, y: -66, width: 5, height: 8), wood) }
        case .meadow:
            oval(&c, 8, -3, 96, 14, tint((0.36, 0.62, 0.76)))
            oval(&c, -4, -5, 34, 3, Color.white.opacity(0.45))
            for (x, h) in [(-58.0, 40.0), (-44, 56), (60, 46)] { shape(&c, [(x - 11, 0), (x, -h), (x + 11, 0)], tint((0.18, 0.42, 0.31))) }
            simpleHouse(34, 24, 16, roof)
        case .tower:
            shape(&c, [(-90, 0), (-8, -56), (14, -56), (90, 0)], hill)
            fill(&c, CGRect(x: -9, y: -104, width: 18, height: 50), stone)
            fill(&c, CGRect(x: -13, y: -110, width: 26, height: 7), slate)
            for y in [-96.0, -80, -66] { fill(&c, CGRect(x: -2.5, y: y, width: 5, height: 8), wood) }
        case .cathedral:
            fill(&c, CGRect(x: -34, y: -48, width: 68, height: 48), stone)
            for x in [-48.0, 30] {
                fill(&c, CGRect(x: x, y: -82, width: 18, height: 82), stone)
                shape(&c, [(x - 2, -82), (x + 9, -122), (x + 20, -82)], tint((0.66, 0.54, 0.38)))
                fill(&c, CGRect(x: x + 6, y: -74, width: 6, height: 14), wood)
            }
            shape(&c, [(-30, -48), (0, -70), (30, -48)], stone)
            oval(&c, 0, -36, 18, 18, isDim ? Color(red: 1, green: 0.85, blue: 0.45) : tint((0.35, 0.45, 0.68)))
            fill(&c, CGRect(x: -8, y: -18, width: 16, height: 18), wood)
        case .bridge:
            fill(&c, CGRect(x: -70, y: -6, width: 140, height: 9), tint((0.36, 0.60, 0.76)))
            fill(&c, CGRect(x: -52, y: -32, width: 104, height: 9), tint((0.66, 0.48, 0.33)))
            for x in stride(from: -48.0, through: 44, by: 23) { fill(&c, CGRect(x: x, y: -24, width: 6, height: 22), wood) }
            fill(&c, CGRect(x: -52, y: -46, width: 104, height: 3), wood)
            for x in stride(from: -48.0, through: 48, by: 16) { fill(&c, CGRect(x: x, y: -45, width: 2.5, height: 14), wood) }
        case .rocks:
            let rock = tint((0.80, 0.70, 0.54)), shade = tint((0.66, 0.56, 0.44))
            shape(&c, [(-70, 0), (-56, -58), (-36, -66), (-24, 0)], rock)
            shape(&c, [(-12, 0), (-2, -84), (18, -90), (30, 0)], rock)
            shape(&c, [(8, -88), (18, -90), (30, 0), (14, 0)], shade)
            shape(&c, [(40, 0), (50, -46), (66, -50), (76, 0)], rock)
        case .bastei:
            let rock = tint((0.80, 0.70, 0.54))
            for (x, h) in [(-40.0, 70.0), (-6, 84), (26, 76), (54, 60)] {
                c.fill(Path(roundedRect: CGRect(x: x - 11, y: -h, width: 22, height: h), cornerRadius: 8), with: .color(rock))
            }
            fill(&c, CGRect(x: -26, y: -66, width: 44, height: 8), stone)
        case .fortress:
            shape(&c, [(-92, 0), (-52, -40), (52, -40), (92, 0)], hill)
            shape(&c, [(-52, -40), (-46, -66), (46, -66), (52, -40)], tint((0.72, 0.62, 0.48)))
            fill(&c, CGRect(x: -48, y: -80, width: 96, height: 15), stone)
            for x in stride(from: -48.0, through: 40, by: 11) { fill(&c, CGRect(x: x, y: -85, width: 7, height: 6), stone) }
            simpleHouse(-14, 26, 16, roof); simpleHouse(18, 22, 13, slate)
        case .peak:
            let rock = tint((0.76, 0.74, 0.74)), shade = tint((0.60, 0.58, 0.64))
            shape(&c, [(-88, 0), (-44, -66), (-30, -58), (-10, -124), (6, -100), (18, -112), (40, -56), (88, 0)], rock)
            shape(&c, [(-10, -124), (6, -100), (18, -112), (40, -56), (88, 0), (20, 0)], shade)
            shape(&c, [(-19, -94), (-10, -124), (6, -100), (-4, -92)], tint((0.96, 0.98, 1.0)))
        case .lake:
            shape(&c, [(-74, -8), (-30, -80), (-12, -68), (8, -104), (30, -60), (46, -70), (76, -8)], tint((0.72, 0.71, 0.73)))
            oval(&c, 0, -6, 160, 20, tint((0.16, 0.62, 0.58)))
            oval(&c, -18, -9, 46, 3, Color.white.opacity(0.45))
        case .hut:
            shape(&c, [(-84, 0), (-34, -46), (-18, -40), (6, -76), (30, -48), (84, 0)], tint((0.74, 0.72, 0.72)))
            fill(&c, CGRect(x: -34, y: -28, width: 68, height: 28), wood)
            shape(&c, [(-42, -28), (0, -48), (42, -28)], slate)
            fill(&c, CGRect(x: -5, y: -17, width: 10, height: 17), slate)
        default:
            simpleHouse(-38, 36, 24, roof); simpleHouse(6, 44, 30, roof); simpleHouse(46, 30, 20, slate)
        }
    }

    // MARK: Brocken


    func brocken(_ c: inout GraphicsContext) {
        let heath: RGB = isWinter ? (0.94, 0.96, 0.98) : isAutumn ? (0.70, 0.40, 0.34) : (0.58, 0.62, 0.38)
        let heathShade: RGB = isWinter ? (0.80, 0.86, 0.92) : isAutumn ? (0.58, 0.31, 0.29) : (0.47, 0.52, 0.32)
        var dome = Path()
        dome.move(to: pt(-150, 6))
        dome.addCurve(to: pt(-34, -80), control1: pt(-100, -18), control2: pt(-72, -74))
        dome.addQuadCurve(to: pt(38, -80), control: pt(2, -90))
        dome.addCurve(to: pt(150, 6), control1: pt(76, -74), control2: pt(104, -18))
        dome.closeSubpath()
        c.fill(dome, with: .color(tint(heath)))
        // Half the mountain's width at a height, read off its outline.
        func half(_ y: Double) -> Double { along([(-85, 0), (-80, 34), (-67.4, 61), (-43.8, 87.5), (-16.7, 116), (6, 150)], y) }
        do {
            var s = c
            s.clip(to: dome)
            shape(&s, [(24, -100), (170, -100), (170, 10), (66, 10)], tint(heathShade))
            // Heather and bilberry on the bald top, just a shade off the ground.
            var dark = Path(), light = Path()
            for i in 0..<70 {
                let y = -40 - noise(i + 200) * 44, hw = half(y) - 3
                let x = -hw + noise(i + 230) * hw * 2, w = 3 + noise(i + 260) * 3
                if i.isMultiple(of: 3) { ellipse(&light, x, y, w, 1.4) } else { ellipse(&dark, x, y, w, 1.4) }
            }
            s.fill(dark, with: .color(tint(mix(heath, heathShade, isWinter ? 0.6 : 0.75)).opacity(0.8)))
            s.fill(light, with: .color(tint(mix(heath, (1, 1, 0.95), 0.3)).opacity(0.8)))
        }

        // The railway winds up from the lower right, round behind the mountain.
        let track: [(Double, Double)] = [(-34, -36), (-6, -30), (18, -22), (60, -6), (104, 4)]
        func trackY(_ x: Double) -> Double { along(track, x) }

        // Granite tors.
        boulders(&c, [(-52, -76, 14, 8), (-44, -79, 10, 7), (-60, -72, 9, 6), (50, -77, 13, 8), (58, -73, 10, 6), (-70, -62, 8, 5)])

        // Spruce, rising to the treeline, a few of them dead and silver; rows nearer the bottom are drawn later.
        let rows: [Double] = [-42, -34, -26, -18, -10, -2, 4]
        struct Grove { var light = Path(), dark = Path(), light2 = Path(), dark2 = Path(), snow = Path(), snags = Path() }
        var behind: [Grove] = [], before: [Grove] = []
        func addSpruce(_ g: inout Grove, x: Double, y: Double, h: Double, other: Bool) {
            let w1 = h * 0.36, w2 = h * 0.26
            let lit = [[(x - w1, y), (x, y - h * 0.62), (x, y)], [(x - w2, y - h * 0.38), (x, y - h), (x, y - h * 0.38)]]
            let shaded = [[(x, y), (x, y - h * 0.62), (x + w1, y)], [(x, y - h * 0.38), (x, y - h), (x + w2, y - h * 0.38)]]
            for p in lit { if other { poly(&g.light2, p) } else { poly(&g.light, p) } }
            for p in shaded { if other { poly(&g.dark2, p) } else { poly(&g.dark, p) } }
            poly(&g.snow, [(x - w2 * 0.7, y - h * 0.62), (x, y - h), (x + w2 * 0.55, y - h * 0.68), (x, y - h * 0.72)])
        }
        for (r, y) in rows.enumerated() {
            var back = Grove(), front = Grove()
            let density = y < -40 ? 0.5 : y < -32 ? 0.8 : 1
            var x = -half(y) + 2, k = r * 97
            while x < half(y) - 2 {
                k += 1
                defer { x += 8 + noise(k + 610) * 3 }
                guard noise(k + 600) < density else { continue }
                let tx = x + (noise(k) - 0.5) * 4, ty = y + (noise(k + 1) - 0.5) * 3
                let h = 13 + (y + 42) / 46 * 6 + noise(k + 2) * 6
                var onTrack = false, isFront = false
                if tx > -34 && tx < 104 {
                    let d = ty - trackY(tx)
                    if tx > 14 {
                        // A cutting keeps the trees off the line and out of the train's way.
                        onTrack = d > -5 && d < 17
                        isFront = d >= 17
                    } else {
                        // Further up the line disappears into the forest.
                        isFront = d >= -6
                    }
                }
                guard !onTrack else { continue }
                if y < -20 && noise(k + 3) < 0.09 {
                    var snag = Path()
                    snag.move(to: pt(tx, ty)); snag.addLine(to: pt(tx, ty - h))
                    for b in 0..<3 {
                        let by = ty - h * (0.35 + Double(b) * 0.2)
                        snag.move(to: pt(tx, by)); snag.addLine(to: pt(tx + (b.isMultiple(of: 2) ? 3 : -3), by + 1.5))
                    }
                    if isFront { front.snags.addPath(snag) } else { back.snags.addPath(snag) }
                    continue
                }
                var g = isFront ? front : back
                addSpruce(&g, x: tx, y: ty, h: h, other: noise(k + 4) < 0.4)
                if isFront { front = g } else { back = g }
            }
            behind.append(back)
            before.append(front)
        }
        func plant(_ groves: [Grove]) {
            for (r, g) in groves.enumerated() {
                let far = max(0, (-rows[r] - 6) / 40 * 0.25)
                c.stroke(g.snags, with: .color(hazy((0.66, 0.66, 0.64), far)), lineWidth: 1.2)
                c.fill(g.light, with: .color(hazy((0.24, 0.46, 0.33), far)))
                c.fill(g.dark, with: .color(hazy((0.15, 0.34, 0.26), far)))
                c.fill(g.light2, with: .color(hazy((0.32, 0.52, 0.36), far)))
                c.fill(g.dark2, with: .color(hazy((0.20, 0.40, 0.29), far)))
                if isWinter { c.fill(g.snow, with: .color(hazy((0.95, 0.97, 0.99), far))) }
            }
        }
        plant(behind)

        var rail = Path()
        rail.move(to: pt(track[0].0, track[0].1))
        for (a, b) in zip(track.dropFirst(), track.dropFirst(2)) {
            rail.addQuadCurve(to: pt((a.0 + b.0) / 2, (a.1 + b.1) / 2), control: pt(a.0, a.1))
        }
        rail.addLine(to: pt(track[track.count - 1].0, track[track.count - 1].1))
        c.stroke(rail, with: .color(tint(isWinter ? (0.78, 0.80, 0.84) : mix(heathShade, (0.45, 0.42, 0.40), 0.5))), lineWidth: 3.4)
        c.stroke(rail, with: .color(tint((0.30, 0.26, 0.24))), lineWidth: 0.9)
        steamTrain(&c, at: 44, trackY(44), angle: atan2(16, 42), scale: 0.9, coaches: 1)

        plant(before)
        brockenSummit(&c)

        // Fog, which the Brocken wears on most days of the year.
        let fog = isWinter || isAutumn ? 0.42 : 0.3
        let drift = sin(time * 0.12) * 8
        var wisps = Path()
        ellipse(&wisps, -104 + drift, -58, 96, 12)
        ellipse(&wisps, -80 + drift, -62, 52, 9)
        ellipse(&wisps, 108 - drift, -64, 88, 10)
        ellipse(&wisps, 132 - drift, -60, 50, 8)
        c.fill(wisps, with: .color((isNight ? Color(red: 0.6, green: 0.68, blue: 0.82) : .white).opacity(fog)))
    }

    /// The hotel with its lookout, the TV tower, and the Brockenhaus under its white dome.
    private func brockenSummit(_ c: inout GraphicsContext) {
        let wall = tint((0.90, 0.88, 0.84)), wallShade = tint((0.76, 0.74, 0.72)), slate = tint((0.30, 0.33, 0.38))
        // Hotel, with a lookout tower.
        fill(&c, CGRect(x: -44, y: -93, width: 30, height: 12), wall)
        fill(&c, CGRect(x: -20, y: -93, width: 6, height: 12), wallShade)
        shape(&c, [(-46, -93), (-42, -99), (-16, -99), (-12, -93)], slate)
        for x in [-41.0, -35, -29, -23] { fill(&c, CGRect(x: x, y: -90, width: 3.2, height: 3.5), windowLight) }
        fill(&c, CGRect(x: -36, y: -112, width: 9, height: 14), wall)
        fill(&c, CGRect(x: -30, y: -112, width: 3, height: 14), wallShade)
        fill(&c, CGRect(x: -37.5, y: -114, width: 12, height: 2.4), slate)
        for x in stride(from: -37.0, through: -26.5, by: 2.6) { fill(&c, CGRect(x: x, y: -117, width: 0.9, height: 3), slate) }
        fill(&c, CGRect(x: -37.5, y: -117.5, width: 12, height: 0.9), slate)
        fill(&c, CGRect(x: -33.5, y: -109, width: 3, height: 4), windowLight)

        // The TV tower: a tapering concrete shaft, the cabin, and the striped mast.
        let concrete = tint((0.91, 0.92, 0.93)), concreteShade = tint((0.74, 0.76, 0.80))
        shape(&c, [(3.5, -83), (12.5, -83), (10.6, -124), (5.4, -124)], concrete)
        shape(&c, [(8, -83), (12.5, -83), (10.6, -124), (8, -124)], concreteShade)
        c.fill(Path(roundedRect: CGRect(x: 1.5, y: -135, width: 13, height: 11), cornerRadius: 2), with: .color(concrete))
        fill(&c, CGRect(x: 8, y: -135, width: 6.5, height: 11), concreteShade)
        fill(&c, CGRect(x: 1.5, y: -131.5, width: 13, height: 3), isDim ? windowLight : tint((0.40, 0.50, 0.60)))
        fill(&c, CGRect(x: 0.5, y: -137, width: 15, height: 2), concrete)
        for i in 0..<6 {
            fill(&c, CGRect(x: 6.6, y: -141 - Double(i) * 4, width: 2.8, height: 4), i.isMultiple(of: 2) ? tint((0.82, 0.26, 0.22)) : concrete)
        }
        fill(&c, CGRect(x: 7.5, y: -170, width: 1, height: 6), concreteShade)
        if isDim && sin(time * 2.6) > -0.3 {
            for (x, y) in [(8.0, -170.0), (8, -138)] { oval(&c, x, y, 7, 7, Color.red.opacity(0.25)); oval(&c, x, y, 2.4, 2.4, Color(red: 1, green: 0.3, blue: 0.25)) }
        }

        // The Brockenhaus and its dome.
        fill(&c, CGRect(x: 18, y: -92, width: 27, height: 11), wall)
        fill(&c, CGRect(x: 36, y: -92, width: 9, height: 11), wallShade)
        for x in [21.0, 27, 33] { fill(&c, CGRect(x: x, y: -89, width: 3.2, height: 3.5), windowLight) }
        fill(&c, CGRect(x: 17, y: -93.5, width: 29, height: 2), slate)
        var dome = Path()
        dome.addArc(center: pt(31.5, -93.5), radius: 11, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false)
        dome.closeSubpath()
        c.fill(dome, with: .color(tint((0.97, 0.98, 0.99))))
        var s = c
        s.clip(to: dome)
        oval(&s, 38, -93.5, 16, 24, tint((0.82, 0.86, 0.90)))
        var seam = Path()
        seam.move(to: pt(21.5, -97)); seam.addQuadCurve(to: pt(41.5, -97), control: pt(31.5, -100))
        s.stroke(seam, with: .color(tint((0.76, 0.80, 0.85))), lineWidth: 0.8)
    }
}
