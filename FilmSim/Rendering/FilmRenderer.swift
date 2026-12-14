import CoreImage
import CoreVideo
import Metal

/// Turns camera frames into simulated film frames. Thread-safe: `process` runs on the
/// camera's video queue, `latestImage` is read by the Metal view on the main thread.
final class FilmRenderer {
    struct Params {
        var film: FilmStock
        var aperture: Double
        var shutter: Double
        /// User EV offset to match a real hand-held light meter.
        var calibration: Double
        /// Show the plain iPhone image (for A/B comparison).
        var bypass: Bool
    }

    static let cubeDimension = 33

    let device: MTLDevice?
    let context: CIContext
    let srgb: CGColorSpace = CGColorSpace(name: CGColorSpace.sRGB)!

    private let lock = NSLock()
    private var params: Params
    private var latest: CIImage?

    // Only touched from the video queue.
    private var cubeCache: [String: Data] = [:]
    private let noiseSource: CIImage

    init() {
        let metalDevice = MTLCreateSystemDefaultDevice()
        device = metalDevice
        if let metalDevice {
            context = CIContext(mtlDevice: metalDevice, options: [.cacheIntermediates: false])
        } else {
            context = CIContext(options: [.cacheIntermediates: false])
        }
        params = Params(
            film: FilmStock.defaultStock,
            aperture: ExposureMath.defaultAperture,
            shutter: ExposureMath.defaultShutter,
            calibration: 0,
            bypass: false
        )
        noiseSource = CIFilter(name: "CIRandomGenerator")?.outputImage
            ?? CIImage(color: CIColor(red: 0.5, green: 0.5, blue: 0.5))
    }

    func update(_ newParams: Params) {
        lock.lock()
        params = newParams
        lock.unlock()
    }

    func latestImage() -> CIImage? {
        lock.lock()
        defer { lock.unlock() }
        return latest
    }

    private func currentParams() -> Params {
        lock.lock()
        defer { lock.unlock() }
        return params
    }

    // MARK: - Frame processing

    /// `rawSceneEV` is the metered scene brightness (EV at ISO 100) before user calibration.
    func process(pixelBuffer: CVPixelBuffer, rawSceneEV: Double?) -> CIImage {
        let p = currentParams()
        var image = Self.cropToFilmFrame(CIImage(cvPixelBuffer: pixelBuffer))

        if !p.bypass {
            var stops = 0.0
            if let ev = rawSceneEV {
                stops = ExposureMath.exposureError(
                    sceneEV100: ev + p.calibration,
                    filmISO: p.film.iso,
                    aperture: p.aperture,
                    shutter: p.shutter
                )
            }
            stops = min(max(stops, -8), 8)

            image = image.applyingFilter("CIColorCubeWithColorSpace", parameters: [
                "inputCubeDimension": Self.cubeDimension,
                "inputCubeData": cube(for: p.film, stops: stops),
                "inputColorSpace": srgb,
            ])
            if p.film.halation > 0 {
                image = addHalation(to: image, strength: p.film.halation)
            }
            // Underexposed negatives look grainier.
            let grain = min(0.25, p.film.grain * (1 + 0.4 * max(0, -stops)))
            if grain > 0 {
                image = addGrain(to: image, amount: grain)
            }
        }

        lock.lock()
        latest = image
        lock.unlock()
        return image
    }

    /// Centre-crops to a portrait 2:3 frame (a 35mm negative held vertically).
    static func cropToFilmFrame(_ image: CIImage) -> CIImage {
        let e = image.extent
        let target: CGFloat = 2.0 / 3.0
        var r = e
        if e.width / e.height > target {
            r.size.width = e.height * target
            r.origin.x = e.midX - r.width / 2
        } else {
            r.size.height = e.width / target
            r.origin.y = e.midY - r.height / 2
        }
        r = r.integral
        return image
            .cropped(to: r)
            .transformed(by: CGAffineTransform(translationX: -r.minX, y: -r.minY))
    }

    private func cube(for film: FilmStock, stops: Double) -> Data {
        let q = Int((stops * 8).rounded())  // 1/8-stop steps
        let key = "\(film.id)|\(q)"
        if let cached = cubeCache[key] { return cached }
        if cubeCache.count > 48 { cubeCache.removeAll() }
        let data = FilmLook.makeCube(film: film, stops: Double(q) / 8, dimension: Self.cubeDimension)
        cubeCache[key] = data
        return data
    }

    private func addGrain(to image: CIImage, amount: Double) -> CIImage {
        let e = image.extent
        let k = CGFloat(min(amount * 4, 0.9))
        let dx = CGFloat.random(in: 0..<512)
        let dy = CGFloat.random(in: 0..<512)
        let noise = noiseSource
            .transformed(by: CGAffineTransform(translationX: dx, y: dy))
            .transformed(by: CGAffineTransform(scaleX: 1.5, y: 1.5))
            .cropped(to: e)
            .settingAlphaOne(in: e)
            .applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 0, y: k, z: 0, w: 0),
                "inputGVector": CIVector(x: 0, y: k, z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: k, z: 0, w: 0),
                "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                "inputBiasVector": CIVector(x: 0.5 - k / 2, y: 0.5 - k / 2, z: 0.5 - k / 2, w: 1),
            ])
            .applyingFilter("CIColorClamp", parameters: [
                "inputMinComponents": CIVector(x: 0, y: 0, z: 0, w: 1),
                "inputMaxComponents": CIVector(x: 1, y: 1, z: 1, w: 1),
            ])
        // Soft light around 50% grey: neutral where noise = 0.5, strongest in the mid-tones.
        return noise.applyingFilter("CISoftLightBlendMode", parameters: [kCIInputBackgroundImageKey: image])
    }

    private func addHalation(to image: CIImage, strength: Double) -> CIImage {
        let e = image.extent
        let k = CGFloat(strength)
        let glow = image
            .applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 0.2126, y: 0.7152, z: 0.0722, w: 0),
                "inputGVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                "inputBVector": CIVector(x: 0, y: 0, z: 0, w: 0),
                "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1),
                "inputBiasVector": CIVector(x: -0.7, y: 0, z: 0, w: 0),
            ])
            .applyingFilter("CIColorClamp", parameters: [
                "inputMinComponents": CIVector(x: 0, y: 0, z: 0, w: 1),
                "inputMaxComponents": CIVector(x: 1, y: 1, z: 1, w: 1),
            ])
            .clampedToExtent()
            .applyingGaussianBlur(sigma: Double(e.height) * 0.012)
            .cropped(to: e)
            .applyingFilter("CIColorMatrix", parameters: [
                "inputRVector": CIVector(x: 3 * k, y: 0, z: 0, w: 0),
                "inputGVector": CIVector(x: 0.6 * k, y: 0, z: 0, w: 0),
                "inputBVector": CIVector(x: 0.2 * k, y: 0, z: 0, w: 0),
                "inputAVector": CIVector(x: 0, y: 0, z: 0, w: 1),
            ])
        return glow.applyingFilter("CIScreenBlendMode", parameters: [kCIInputBackgroundImageKey: image])
    }

    // MARK: - Histogram

    func histogram(of image: CIImage) -> Histogram {
        let w = 90, h = 135
        let e = image.extent
        guard e.width > 0, e.height > 0, !e.isInfinite else { return .empty }
        let small = image
            .transformed(by: CGAffineTransform(translationX: -e.minX, y: -e.minY))
            .transformed(by: CGAffineTransform(scaleX: CGFloat(w) / e.width, y: CGFloat(h) / e.height))
        var pixels = [UInt8](repeating: 0, count: w * h * 4)
        context.render(
            small,
            toBitmap: &pixels,
            rowBytes: w * 4,
            bounds: CGRect(x: 0, y: 0, width: w, height: h),
            format: .RGBA8,
            colorSpace: srgb
        )
        return Histogram(rgbaPixels: pixels)
    }

    // MARK: - Still capture

    func makeCGImage(from image: CIImage) -> CGImage? {
        context.createCGImage(image, from: image.extent, format: .RGBA8, colorSpace: srgb)
    }
}
