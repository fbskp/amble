import SwiftUI

/// The alternate app icons: the companion's face on the colours and belt stripes of the standard icon.
/// Drawn in code, so the picker can show them; the asset catalog holds the same drawing rendered at 1024 px.
struct AppIconArt: View {
    let companion: Companion

    var body: some View {
        GeometryReader { geo in
            let side = geo.size.width
            ZStack {
                LinearGradient(colors: [Color(red: 0, green: 0.424, blue: 0.475), Color(red: 0.349, green: 0.804, blue: 0.522)],
                               startPoint: .topLeading, endPoint: .bottomTrailing)
                // The belt, as on the standard icon.
                VStack(spacing: side * 0.035) {
                    ForEach(0..<5, id: \.self) { _ in Color.white.opacity(0.08).frame(height: side * 0.025) }
                }
                .frame(maxHeight: .infinity, alignment: .bottom)
                .padding(.bottom, side * 0.07)
                // The face stands on the background itself; a drop shadow lifts it off.
                Canvas { ctx, size in
                    var c = ctx
                    c.addFilter(.shadow(color: .black.opacity(0.38), radius: side * 0.035, x: side * 0.012, y: side * 0.035))
                    // One layer, so the whole animal casts one shadow rather than every shape its own.
                    c.drawLayer { layer in
                        let face = size.width * 0.76
                        layer.translateBy(x: (size.width - face) / 2, y: (size.height - face) / 2)
                        companion.drawFace(&layer, size: CGSize(width: face, height: face))
                    }
                }
            }
        }
        .aspectRatio(1, contentMode: .fit)
    }
}
