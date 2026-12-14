import Foundation

/// Builds the colour lookup table that turns an iPhone frame into a simulated film frame.
///
/// Pipeline per colour: sRGB -> linear -> exposure gain (film error in stops) -> saturation ->
/// per-channel log exposure + colour shifts -> characteristic curve (toe / straight line / shoulder)
/// -> sRGB -> black lift.
enum FilmLook {
    static let middleGrey = 0.18
    /// Upper asymptote of the shoulder, in stops above grey (2.47 = pure white).
    static let shoulderCeiling = 2.6
    /// How deep the toe can go below its start, in stops.
    static let toeDepth = 3.5

    static func srgbToLinear(_ v: Double) -> Double {
        v <= 0.04045 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4)
    }

    static func linearToSRGB(_ v: Double) -> Double {
        let c = min(max(v, 0), 1)
        return c <= 0.0031308 ? c * 12.92 : 1.055 * pow(c, 1 / 2.4) - 0.055
    }

    /// Characteristic curve: scene exposure in stops relative to grey -> display linear value.
    static func tone(_ stops: Double, film: FilmStock) -> Double {
        let a = film.contrast
        let s = film.shoulder
        let t = film.toe
        let out: Double
        if stops > s {
            let h = max(0.3, shoulderCeiling - a * s)
            out = a * s + h * (1 - exp(-a * (stops - s) / h))
        } else if stops < t {
            out = a * t - toeDepth * (1 - exp(-a * (t - stops) / toeDepth))
        } else {
            out = a * stops
        }
        return min(1, middleGrey * pow(2, out))
    }

    /// Maps one linear RGB colour to an sRGB-encoded output colour.
    static func render(_ linear: SIMD3<Double>, film: FilmStock, gain: Double) -> SIMD3<Double> {
        let lin = linear * gain
        let lift = film.blackLift

        switch film.kind {
        case .blackWhite:
            let y = max((lin * film.mono).sum(), 1e-6)
            let d = tone(log2(y / middleGrey), film: film)
            return SIMD3(repeating: lift + (1 - lift) * linearToSRGB(d))

        case .color:
            let lumaWeights = SIMD3<Double>(0.2126, 0.7152, 0.0722)
            let luma = max((lin * lumaWeights).sum(), 1e-6)
            let grey = SIMD3<Double>(repeating: luma)
            let saturated = pointwiseMax(grey + (lin - grey) * film.saturation, SIMD3(repeating: 1e-6))

            let lumaStops = log2(luma / middleGrey)
            let wShadow = min(max(-lumaStops / 3, 0), 1)
            let wHigh = min(max(lumaStops / 3, 0), 1)

            var out = SIMD3<Double>()
            for k in 0..<3 {
                let stops = log2(saturated[k] / middleGrey)
                    + film.balance[k]
                    + film.shadowTint[k] * wShadow
                    + film.highlightTint[k] * wHigh
                out[k] = lift + (1 - lift) * linearToSRGB(tone(stops, film: film))
            }
            return out
        }
    }

    /// RGBA float cube for CIColorCubeWithColorSpace (sRGB in, sRGB out).
    static func makeCube(film: FilmStock, stops: Double, dimension n: Int) -> Data {
        let gain = pow(2, stops)
        let levels = (0..<n).map { srgbToLinear(Double($0) / Double(n - 1)) }
        var values = [Float](repeating: 0, count: n * n * n * 4)
        var i = 0
        for b in 0..<n {
            for g in 0..<n {
                for r in 0..<n {
                    let o = render(SIMD3(levels[r], levels[g], levels[b]), film: film, gain: gain)
                    values[i] = Float(o.x)
                    values[i + 1] = Float(o.y)
                    values[i + 2] = Float(o.z)
                    values[i + 3] = 1
                    i += 4
                }
            }
        }
        return values.withUnsafeBufferPointer { Data(buffer: $0) }
    }
}
