// Renders a synthetic frame through every FilmRenderer stage on macOS and reports the result
// as GitHub Actions annotations (::notice:: / ::error::), which are visible without logging in.
//
// Build & run (see .github/workflows/build-ipa.yml):
//   swiftc FilmSim/Models/*.swift FilmSim/Rendering/FilmRenderer.swift Tools/RenderCheck/main.swift -o rendercheck
//   ./rendercheck

import CoreImage
import CoreVideo
import Foundation

let renderer = FilmRenderer()
var failures = 0

func makeTestFrame(width: Int, height: Int) -> CVPixelBuffer {
    var buffer: CVPixelBuffer?
    let attrs = [kCVPixelBufferIOSurfacePropertiesKey as String: [String: Any]()] as CFDictionary
    CVPixelBufferCreate(nil, width, height, kCVPixelFormatType_32BGRA, attrs, &buffer)
    guard let pb = buffer else { fatalError("CVPixelBufferCreate failed") }
    CVPixelBufferLockBaseAddress(pb, [])
    let base = CVPixelBufferGetBaseAddress(pb)!.assumingMemoryBound(to: UInt8.self)
    let rowBytes = CVPixelBufferGetBytesPerRow(pb)
    for y in 0..<height {
        for x in 0..<width {
            let p = base + y * rowBytes + x * 4
            p[0] = UInt8(255 * x / width)          // B
            p[1] = UInt8(255 * y / height)         // G
            p[2] = UInt8(255 - 255 * x / width)    // R
            p[3] = 255
        }
    }
    CVPixelBufferUnlockBaseAddress(pb, [])
    return pb
}

func makeGreyFrame(linear: Double) -> CVPixelBuffer {
    let pb = makeTestFrame(width: 300, height: 400)
    let level = UInt8((FilmLook.linearToSRGB(linear) * 255).rounded())
    CVPixelBufferLockBaseAddress(pb, [])
    let bytes = CVPixelBufferGetBaseAddress(pb)!.assumingMemoryBound(to: UInt8.self)
    for i in 0..<(CVPixelBufferGetBytesPerRow(pb) * 400) where i % 4 != 3 {  // keep alpha at 255
        bytes[i] = level
    }
    CVPixelBufferUnlockBaseAddress(pb, [])
    return pb
}

/// Green level (0–255) at the centre of an image.
func centreLevel(_ image: CIImage) -> Int {
    var px = [UInt8](repeating: 0, count: 4)
    renderer.context.render(
        image,
        toBitmap: &px,
        rowBytes: 4,
        bounds: CGRect(x: image.extent.midX.rounded(.down), y: image.extent.midY.rounded(.down), width: 1, height: 1),
        format: .RGBA8,
        colorSpace: renderer.srgb
    )
    return Int(px[1])
}

func report(_ stage: String, _ image: CIImage?) {
    guard let image, FilmRenderer.isUsable(image) else {
        failures += 1
        print("::error title=RenderCheck::\(stage): EMPTY image (extent \(image.map { "\($0.extent)" } ?? "nil"))")
        return
    }
    var px = [UInt8](repeating: 0, count: 4)
    let e = image.extent
    renderer.context.render(
        image,
        toBitmap: &px,
        rowBytes: 4,
        bounds: CGRect(x: e.midX.rounded(.down), y: e.midY.rounded(.down), width: 1, height: 1),
        format: .RGBA8,
        colorSpace: renderer.srgb
    )
    print("::notice title=RenderCheck::\(stage): OK extent=\(e) centre RGBA=\(px)")
}

let frame = makeTestFrame(width: 1440, height: 1920)
let source = FilmRenderer.cropToFilmFrame(CIImage(cvPixelBuffer: frame))
report("crop", source)

let start = Date()
let film = FilmStock.superiaXtra400
let look = renderer.applyFilmLook(to: source, film: film, stops: 0.5)
print("::notice title=RenderCheck::LUT build+apply took \(Int(Date().timeIntervalSince(start) * 1000)) ms")
report("film LUT", look)
report("grain", renderer.addGrain(to: look ?? source, amount: 0.05))
report("halation", renderer.addHalation(to: look ?? source, strength: 0.6))

let processed = renderer.process(pixelBuffer: frame, rawSceneEV: 12, frameEV: 12)
report("process (full chain)", processed)
if let issue = renderer.currentIssue() {
    failures += 1
    print("::error title=RenderCheck::process reported: \(issue)")
}
let histogram = renderer.histogram(of: processed)
print("::notice title=RenderCheck::histogram luma sum=\(histogram.luma.reduce(0, +)) clippedShadows=\(histogram.clippedShadows)")

// Same grey wall, dim enough that the iPhone ends up 3 stops under. The preview must match the
// one from an iPhone that exposed the same wall correctly.
var plainFilm = film
plainFilm.grain = 0
plainFilm.halation = 0
let wallEV = 3.0
let shortfall = -3.0
renderer.update(FilmRenderer.Params(film: plainFilm, aperture: 2, shutter: 1.0 / 8, calibration: 0, bypass: false))
let wellExposed = centreLevel(renderer.process(
    pixelBuffer: makeGreyFrame(linear: FilmLook.middleGrey), rawSceneEV: wallEV, frameEV: wallEV))
let tooDark = centreLevel(renderer.process(
    pixelBuffer: makeGreyFrame(linear: FilmLook.middleGrey * pow(2, shortfall)), rawSceneEV: wallEV, frameEV: wallEV - shortfall))
if abs(wellExposed - tooDark) <= 6 {
    print("::notice title=RenderCheck::dark scene: OK level \(tooDark), expected \(wellExposed)")
} else {
    failures += 1
    print("::error title=RenderCheck::dark scene: level \(tooDark), expected \(wellExposed)")
}

exit(failures == 0 ? 0 : 1)
