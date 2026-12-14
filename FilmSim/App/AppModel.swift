import Photos
import SwiftUI
import UIKit

/// App state shared by all views. Lives on the main thread.
final class AppModel: ObservableObject {
    enum CameraStatus {
        case idle, running, denied
    }

    struct Verdict {
        let text: String
        let color: Color
    }

    let renderer: FilmRenderer
    private let camera: CameraController
    private let defaults = UserDefaults.standard

    @Published var film: FilmStock {
        didSet { defaults.set(film.id, forKey: Keys.film); pushParams() }
    }
    @Published var aperture: Double {
        didSet { defaults.set(aperture, forKey: Keys.aperture); pushParams() }
    }
    @Published var shutter: Double {
        didSet { defaults.set(shutter, forKey: Keys.shutter); pushParams() }
    }
    @Published var focalLength: Double {
        didSet { defaults.set(focalLength, forKey: Keys.focal); camera.setFocalLength(focalLength) }
    }
    /// EV offset to match a real light meter (+ = treat the scene as brighter).
    @Published var calibration: Double {
        didSet { defaults.set(calibration, forKey: Keys.calibration); pushParams() }
    }
    /// While true the preview shows the plain iPhone image.
    @Published var bypass = false {
        didSet { pushParams() }
    }

    @Published private(set) var rawSceneEV: Double?
    @Published private(set) var histogram = Histogram.empty
    @Published private(set) var achievedFocalLength: Double?
    @Published private(set) var cameraStatus: CameraStatus = .idle
    @Published private(set) var iphoneReadout = ""
    @Published private(set) var renderIssue: String?
    @Published var toast: String?

    private enum Keys {
        static let film = "film"
        static let aperture = "aperture"
        static let shutter = "shutter"
        static let focal = "focalLength"
        static let calibration = "calibration"
    }

    init() {
        let stored = UserDefaults.standard
        film = FilmStock.find(id: stored.string(forKey: Keys.film)) ?? FilmStock.defaultStock
        aperture = stored.object(forKey: Keys.aperture) as? Double ?? ExposureMath.defaultAperture
        shutter = stored.object(forKey: Keys.shutter) as? Double ?? ExposureMath.defaultShutter
        focalLength = stored.object(forKey: Keys.focal) as? Double ?? ExposureMath.defaultFocalLength
        calibration = stored.object(forKey: Keys.calibration) as? Double ?? 0
        let filmRenderer = FilmRenderer()
        renderer = filmRenderer
        camera = CameraController(renderer: filmRenderer)

        camera.onStats = { [weak self] stats in self?.handle(stats) }
        camera.onFocalLength = { [weak self] mm in self?.achievedFocalLength = mm }
        pushParams()
    }

    // MARK: - Derived values

    var sceneEV100: Double? {
        rawSceneEV.map { $0 + calibration }
    }

    /// Stops of over (+) / under (−) exposure the film camera would give.
    var exposureError: Double? {
        sceneEV100.map {
            ExposureMath.exposureError(sceneEV100: $0, filmISO: film.iso, aperture: aperture, shutter: shutter)
        }
    }

    var idealShutterText: String {
        guard let ev = sceneEV100 else { return "--" }
        return ExposureMath.formatShutter(ExposureMath.idealShutter(sceneEV100: ev, filmISO: film.iso, aperture: aperture))
    }

    var idealApertureText: String {
        guard let ev = sceneEV100 else { return "--" }
        return ExposureMath.formatAperture(ExposureMath.idealAperture(sceneEV100: ev, filmISO: film.iso, shutter: shutter))
    }

    var verdict: Verdict {
        guard let e = exposureError else {
            return Verdict(text: "Mengukur cahaya…", color: .gray)
        }
        if abs(e) <= 0.34 {
            return Verdict(text: "Exposure pas", color: .green)
        }
        if e < 0 {
            return -e <= film.latitudeUnder
                ? Verdict(text: "Agak gelap, masih bisa", color: .yellow)
                : Verdict(text: "Terlalu gelap (underexposed)", color: .red)
        }
        return e <= film.latitudeOver
            ? Verdict(text: "Agak terang, masih aman", color: .yellow)
            : Verdict(text: "Terlalu terang (overexposed)", color: .red)
    }

    var focalLengthNote: String? {
        guard let achieved = achievedFocalLength, abs(achieved - focalLength) > 1 else { return nil }
        return "iPhone hanya bisa ≈\(Int(achieved.rounded()))mm"
    }

    // MARK: - Actions

    func start() {
        CameraController.requestAccess { [weak self] granted in
            guard let self else { return }
            if granted {
                cameraStatus = .running
                camera.start(focalLength: focalLength)
            } else {
                cameraStatus = .denied
            }
        }
    }

    func stop() {
        camera.stop()
    }

    func resetToDefaults() {
        aperture = ExposureMath.defaultAperture
        shutter = ExposureMath.defaultShutter
        focalLength = ExposureMath.defaultFocalLength
        calibration = 0
    }

    /// Saves the current simulated frame to the photo library.
    func capture() {
        guard let image = renderer.latestImage() else { return }
        PHPhotoLibrary.requestAuthorization(for: .addOnly) { [weak self] status in
            guard let self else { return }
            guard status == .authorized || status == .limited else {
                showToast("Izin Foto ditolak. Aktifkan di Pengaturan.")
                return
            }
            DispatchQueue.global(qos: .userInitiated).async {
                guard let cgImage = self.renderer.makeCGImage(from: image) else {
                    self.showToast("Gagal membuat foto")
                    return
                }
                let uiImage = UIImage(cgImage: cgImage)
                PHPhotoLibrary.shared().performChanges({
                    PHAssetChangeRequest.creationRequestForAsset(from: uiImage)
                }) { ok, _ in
                    self.showToast(ok ? "Tersimpan ke Foto" : "Gagal menyimpan")
                }
            }
        }
    }

    // MARK: - Private

    private func pushParams() {
        renderer.update(FilmRenderer.Params(
            film: film,
            aperture: aperture,
            shutter: shutter,
            calibration: calibration,
            bypass: bypass
        ))
    }

    private func handle(_ stats: CameraController.FrameStats) {
        rawSceneEV = stats.rawSceneEV
        if renderIssue != stats.renderIssue { renderIssue = stats.renderIssue }
        if let h = stats.histogram {
            histogram = h
        }
        if let iso = stats.iphoneISO, let t = stats.iphoneShutter, let n = stats.iphoneAperture {
            iphoneReadout = "iPhone ISO \(Int(iso.rounded())) · \(ExposureMath.formatShutter(t)) · \(ExposureMath.formatAperture(n))"
        }
    }

    private func showToast(_ text: String) {
        DispatchQueue.main.async {
            self.toast = text
            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
                if self?.toast == text { self?.toast = nil }
            }
        }
    }
}
