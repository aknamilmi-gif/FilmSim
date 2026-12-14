import SwiftUI

/// Live RGB histogram (additive colours) with a white luminance line and clipping warnings.
struct HistogramView: View {
    let histogram: Histogram

    var body: some View {
        Canvas { ctx, size in
            func path(_ values: [Float], closed: Bool) -> Path {
                var p = Path()
                guard values.count > 1 else { return p }
                let step = size.width / CGFloat(values.count - 1)
                for (i, v) in values.enumerated() {
                    let point = CGPoint(x: CGFloat(i) * step, y: size.height * (1 - CGFloat(v)))
                    if i == 0 {
                        if closed {
                            p.move(to: CGPoint(x: 0, y: size.height))
                            p.addLine(to: point)
                        } else {
                            p.move(to: point)
                        }
                    } else {
                        p.addLine(to: point)
                    }
                }
                if closed {
                    p.addLine(to: CGPoint(x: size.width, y: size.height))
                    p.closeSubpath()
                }
                return p
            }

            // Quarter grid lines.
            for q in 1...3 {
                let x = size.width * CGFloat(q) / 4
                var grid = Path()
                grid.move(to: CGPoint(x: x, y: 0))
                grid.addLine(to: CGPoint(x: x, y: size.height))
                ctx.stroke(grid, with: .color(.white.opacity(0.15)), lineWidth: 0.5)
            }

            ctx.blendMode = .screen
            ctx.fill(path(histogram.red, closed: true), with: .color(Color(red: 1, green: 0.15, blue: 0.15).opacity(0.8)))
            ctx.fill(path(histogram.green, closed: true), with: .color(Color(red: 0.15, green: 1, blue: 0.2).opacity(0.8)))
            ctx.fill(path(histogram.blue, closed: true), with: .color(Color(red: 0.2, green: 0.4, blue: 1).opacity(0.9)))
            ctx.blendMode = .normal
            ctx.stroke(path(histogram.luma, closed: false), with: .color(.white.opacity(0.9)), lineWidth: 1)
        }
        .background(Color.black.opacity(0.55))
        .overlay(alignment: .topLeading) {
            if histogram.clippedShadows > 0.02 {
                clipLabel("▼\(percent(histogram.clippedShadows))", color: .blue)
            }
        }
        .overlay(alignment: .topTrailing) {
            if histogram.clippedHighlights > 0.02 {
                clipLabel("▲\(percent(histogram.clippedHighlights))", color: .red)
            }
        }
    }

    private func percent(_ v: Float) -> String {
        "\(Int((v * 100).rounded()))%"
    }

    private func clipLabel(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.system(size: 9, weight: .bold).monospacedDigit())
            .foregroundStyle(.white)
            .padding(.horizontal, 3)
            .background(color.opacity(0.8), in: RoundedRectangle(cornerRadius: 3))
            .padding(3)
    }
}
