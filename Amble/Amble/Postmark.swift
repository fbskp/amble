import SwiftUI

/// The postmark on a postcard: a round date stamp with the place around it, and the wavy lines that cancel a stamp.
struct Postmark: View {
    let place: String
    let date: Date

    private static let ink = Color(red: 0.17, green: 0.22, blue: 0.36)

    var body: some View {
        Canvas { ctx, size in
            let ink = GraphicsContext.Shading.color(Self.ink)
            let r = size.height / 2 - 1.5
            let centre = CGPoint(x: size.width - r - 1.5, y: size.height / 2)

            var waves = Path()
            for line in -2...2 {
                let y = centre.y + Double(line) * r * 0.3
                waves.move(to: CGPoint(x: 1, y: y))
                for x in stride(from: 1.0, through: centre.x - r - 3, by: 2) {
                    waves.addLine(to: CGPoint(x: x, y: y + sin(x / 5) * 2.2))
                }
            }
            ctx.stroke(waves, with: ink, style: StrokeStyle(lineWidth: 1.4, lineCap: .round))

            for (radius, width) in [(r, 1.8), (r * 0.66, 1.0)] {
                ctx.stroke(Path(ellipseIn: CGRect(x: centre.x - radius, y: centre.y - radius, width: radius * 2, height: radius * 2)),
                           with: ink, lineWidth: width)
            }

            // The place runs around the top of the ring, letter by letter.
            let letters = place.uppercased().map { String($0) }
            let step = min(0.27, 4.4 / Double(max(letters.count, 1)))   // radians, tighter for long names
            let ring = r * 0.83
            for (i, letter) in letters.enumerated() {
                let angle = (Double(i) - Double(letters.count - 1) / 2) * step
                var c = ctx
                c.translateBy(x: centre.x + sin(angle) * ring, y: centre.y - cos(angle) * ring)
                c.rotate(by: .radians(angle))
                c.draw(Text(verbatim: letter).font(.system(size: r * 0.22, weight: .bold)).foregroundStyle(Self.ink), at: .zero)
            }

            let day = date.formatted(.dateTime.day(.twoDigits).month(.twoDigits))
            let year = date.formatted(.dateTime.year())
            for (text, offset) in [(day, -0.15), (year, 0.2)] {
                ctx.draw(Text(verbatim: text).font(.system(size: r * 0.28, weight: .bold, design: .monospaced)).foregroundStyle(Self.ink),
                         at: CGPoint(x: centre.x, y: centre.y + r * offset))
            }
        }
        .frame(width: 132, height: 72)
        // Stamped by hand: never quite straight, and the ink lets the picture through.
        .rotationEffect(.degrees(-9))
        .opacity(0.72)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
