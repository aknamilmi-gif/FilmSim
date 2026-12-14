import SwiftUI

/// Light-meter style scale from −3 to +3 stops. The light green band is the film's latitude,
/// the bright green band is ±1/3 stop, and the needle is the current exposure error.
struct ExposureMeterView: View {
    let error: Double?
    let film: FilmStock
    let color: Color

    private let range = 3.0

    var body: some View {
        VStack(spacing: 2) {
            GeometryReader { geo in
                let width = geo.size.width
                let x: (Double) -> CGFloat = { value in
                    CGFloat((min(max(value, -range), range) + range) / (2 * range)) * width
                }

                ZStack(alignment: .topLeading) {
                    Rectangle()
                        .fill(Color.green.opacity(0.22))
                        .frame(width: x(film.latitudeOver) - x(-film.latitudeUnder), height: 10)
                        .offset(x: x(-film.latitudeUnder), y: 4)
                    Rectangle()
                        .fill(Color.green.opacity(0.65))
                        .frame(width: x(1.0 / 3) - x(-1.0 / 3), height: 10)
                        .offset(x: x(-1.0 / 3), y: 4)

                    ForEach(-9...9, id: \.self) { i in
                        let major = i % 3 == 0
                        Rectangle()
                            .fill(Color.white.opacity(major ? 0.9 : 0.4))
                            .frame(width: 1, height: major ? 14 : 8)
                            .offset(x: x(Double(i) / 3) - 0.5, y: major ? 2 : 5)
                    }

                    if let error {
                        NeedleShape()
                            .fill(color)
                            .frame(width: 12, height: 10)
                            .offset(x: x(error) - 6, y: 17)
                            .animation(.easeOut(duration: 0.15), value: error)
                        if abs(error) > range {
                            Text(error > 0 ? "▶" : "◀")
                                .font(.caption2)
                                .foregroundStyle(color)
                                .offset(x: error > 0 ? width - 10 : 0, y: 15)
                        }
                    }
                }
            }
            .frame(height: 28)

            HStack {
                ForEach(-3...3, id: \.self) { v in
                    Text(v > 0 ? "+\(v)" : "\(v)")
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(.secondary)
                    if v < 3 { Spacer(minLength: 0) }
                }
            }
        }
    }
}

private struct NeedleShape: Shape {
    func path(in rect: CGRect) -> Path {
        var p = Path()
        p.move(to: CGPoint(x: rect.midX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        p.closeSubpath()
        return p
    }
}
