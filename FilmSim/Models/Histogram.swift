import Foundation

/// RGB + luminance histogram of the simulated frame, normalised to 0...1 for drawing.
struct Histogram: Equatable {
    static let binCount = 64

    var red: [Float]
    var green: [Float]
    var blue: [Float]
    var luma: [Float]
    /// Fraction of pixels with a clipped channel (>= 250).
    var clippedHighlights: Float
    /// Fraction of pixels that are almost black (luma <= 5).
    var clippedShadows: Float

    static let empty = Histogram(
        red: Array(repeating: 0, count: binCount),
        green: Array(repeating: 0, count: binCount),
        blue: Array(repeating: 0, count: binCount),
        luma: Array(repeating: 0, count: binCount),
        clippedHighlights: 0,
        clippedShadows: 0
    )
}

extension Histogram {
    /// Builds a histogram from 8-bit RGBA pixels (sRGB encoded).
    init(rgbaPixels p: [UInt8]) {
        var r = [Float](repeating: 0, count: Self.binCount)
        var g = r, b = r, l = r
        var hi = 0, lo = 0
        var i = 0
        while i + 3 < p.count {
            let R = Int(p[i]), G = Int(p[i + 1]), B = Int(p[i + 2])
            r[R >> 2] += 1
            g[G >> 2] += 1
            b[B >> 2] += 1
            let Y = (54 * R + 183 * G + 19 * B) >> 8
            l[Y >> 2] += 1
            if R >= 250 || G >= 250 || B >= 250 { hi += 1 }
            if Y <= 5 { lo += 1 }
            i += 4
        }
        let count = Float(max(p.count / 4, 1))

        // Normalise by the tallest inner bin so a spike at pure black/white does not flatten the rest.
        func innerMax(_ v: [Float]) -> Float { v[1..<(v.count - 1)].max() ?? 1 }
        let rgbPeak = max(innerMax(r), innerMax(g), innerMax(b), 1)
        let lumaPeak = max(innerMax(l), 1)
        func norm(_ v: [Float], _ peak: Float) -> [Float] { v.map { min($0 / peak, 1) } }

        self.init(
            red: norm(r, rgbPeak),
            green: norm(g, rgbPeak),
            blue: norm(b, rgbPeak),
            luma: norm(l, lumaPeak),
            clippedHighlights: Float(hi) / count,
            clippedShadows: Float(lo) / count
        )
    }
}
