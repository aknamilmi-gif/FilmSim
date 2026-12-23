import Foundation

/// Light-meter maths. All EV values use the usual definition EV = log2(N² / t).
enum ExposureMath {
    static let apertures: [Double] = [1.4, 1.8, 2, 2.8, 3.5, 4, 4.5, 5.6, 6.3, 8, 9, 10, 11, 13, 16, 22]
    static let shutters: [Double] = [
        1.0 / 2000, 1.0 / 1000, 1.0 / 500, 1.0 / 250, 1.0 / 125, 1.0 / 120, 1.0 / 100,
        1.0 / 60, 1.0 / 30, 1.0 / 15, 1.0 / 8, 1.0 / 4, 1.0 / 2, 1,
    ]
    static let focalLengths: [Double] = [24, 28, 31, 35, 40, 50, 85, 105]

    static let defaultAperture = 9.0
    static let defaultShutter = 1.0 / 120
    static let defaultFocalLength = 31.0

    /// EV of an aperture / shutter pair (independent of ISO).
    static func ev(aperture: Double, shutter: Double) -> Double {
        log2(aperture * aperture / shutter)
    }

    /// Exposure the iPhone gave a frame, as EV at ISO 100: a scene this bright lands on middle
    /// grey in that frame. Equals `sceneEV100` unless auto-exposure is off target.
    static func frameEV100(aperture: Double, shutter: Double, iso: Double) -> Double {
        ev(aperture: aperture, shutter: shutter) - log2(iso / 100)
    }

    /// Scene brightness expressed as EV at ISO 100, derived from what the iPhone camera used.
    /// `targetOffset` is AVCaptureDevice.exposureTargetOffset (positive = scene brighter than
    /// the current exposure), so it corrects for auto-exposure that has not settled or hit a limit.
    static func sceneEV100(aperture: Double, shutter: Double, iso: Double, targetOffset: Double) -> Double {
        frameEV100(aperture: aperture, shutter: shutter, iso: iso) + targetOffset
    }

    /// Exposure error of the film camera in stops. Positive = overexposed, negative = underexposed.
    static func exposureError(sceneEV100: Double, filmISO: Double, aperture: Double, shutter: Double) -> Double {
        requiredEV(sceneEV100: sceneEV100, filmISO: filmISO) - ev(aperture: aperture, shutter: shutter)
    }

    static func requiredEV(sceneEV100: Double, filmISO: Double) -> Double {
        sceneEV100 + log2(filmISO / 100)
    }

    /// Shutter time that gives a correct exposure at the given aperture.
    static func idealShutter(sceneEV100: Double, filmISO: Double, aperture: Double) -> Double {
        aperture * aperture / pow(2, requiredEV(sceneEV100: sceneEV100, filmISO: filmISO))
    }

    /// Aperture that gives a correct exposure at the given shutter time.
    static func idealAperture(sceneEV100: Double, filmISO: Double, shutter: Double) -> Double {
        (shutter * pow(2, requiredEV(sceneEV100: sceneEV100, filmISO: filmISO))).squareRoot()
    }

    static func formatShutter(_ t: Double) -> String {
        if t >= 1 {
            return t.rounded() == t ? String(format: "%.0fs", t) : String(format: "%.1fs", t)
        }
        return "1/\(Int((1 / t).rounded()))"
    }

    static func formatAperture(_ n: Double) -> String {
        n < 10 ? String(format: "f/%.1f", n) : String(format: "f/%.0f", n)
    }

    static func formatFocal(_ mm: Double) -> String {
        String(format: "%.0fmm", mm)
    }
}
