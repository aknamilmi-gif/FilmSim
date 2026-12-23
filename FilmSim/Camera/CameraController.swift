import AVFoundation
import CoreImage
import ImageIO

/// Runs the back camera, meters the scene from frame metadata, and feeds frames to the renderer.
final class CameraController: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    struct FrameStats {
        /// Smoothed scene brightness, EV at ISO 100 (no user calibration applied).
        let rawSceneEV: Double?
        let histogram: Histogram?
        let iphoneISO: Double?
        let iphoneShutter: Double?
        let iphoneAperture: Double?
        let renderIssue: String?
    }

    private struct Meter {
        let iso: Double
        let shutter: Double
        let aperture: Double
        /// Scene brightness, for the meter reading.
        let sceneEV: Double
        /// Exposure the frame itself received, for the preview.
        let frameEV: Double
    }

    let session = AVCaptureSession()
    private let sessionQueue = DispatchQueue(label: "filmsim.camera.session")
    private let videoQueue = DispatchQueue(label: "filmsim.camera.video", qos: .userInteractive)
    private let output = AVCaptureVideoDataOutput()
    private let renderer: FilmRenderer
    private var device: AVCaptureDevice?
    private var configured = false

    // Video queue state.
    private var smoothedSceneEV: Double?
    private var smoothedFrameEV: Double?
    private var frameCount = 0

    /// Called on the main queue.
    var onStats: ((FrameStats) -> Void)?
    /// Called on the main queue with the 35mm-equivalent focal length actually achieved.
    var onFocalLength: ((Double) -> Void)?

    init(renderer: FilmRenderer) {
        self.renderer = renderer
        super.init()
    }

    static func requestAccess(_ completion: @escaping (Bool) -> Void) {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            completion(true)
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { granted in
                DispatchQueue.main.async { completion(granted) }
            }
        default:
            completion(false)
        }
    }

    func start(focalLength: Double) {
        sessionQueue.async { [self] in
            if !configured {
                configured = configure()
            }
            guard configured else { return }
            applyFocalLength(focalLength)
            if !session.isRunning {
                session.startRunning()
            }
        }
    }

    func stop() {
        sessionQueue.async { [self] in
            if session.isRunning {
                session.stopRunning()
            }
        }
    }

    func setFocalLength(_ mm: Double) {
        sessionQueue.async { [self] in
            applyFocalLength(mm)
        }
    }

    // MARK: - Configuration (session queue)

    private func configure() -> Bool {
        // Dual Wide = ultra wide + wide, so focal lengths below the main camera (e.g. 24mm) work too.
        guard let device = AVCaptureDevice.default(.builtInDualWideCamera, for: .video, position: .back)
            ?? AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back),
            let input = try? AVCaptureDeviceInput(device: device)
        else { return false }

        session.beginConfiguration()
        defer { session.commitConfiguration() }

        guard session.canAddInput(input) else { return false }
        session.addInput(input)

        output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
        output.alwaysDiscardsLateVideoFrames = true
        output.setSampleBufferDelegate(self, queue: videoQueue)
        guard session.canAddOutput(output) else { return false }
        session.addOutput(output)

        if let connection = output.connection(with: .video),
           connection.isVideoRotationAngleSupported(90) {
            connection.videoRotationAngle = 90  // portrait
        }

        do {
            try device.lockForConfiguration()
            if let format = Self.preferredFormat(for: device) {
                device.activeFormat = format
            }
            if device.isExposureModeSupported(.continuousAutoExposure) {
                device.exposureMode = .continuousAutoExposure
            }
            if device.isFocusModeSupported(.continuousAutoFocus) {
                device.focusMode = .continuousAutoFocus
            }
            if device.isWhiteBalanceModeSupported(.continuousAutoWhiteBalance) {
                device.whiteBalanceMode = .continuousAutoWhiteBalance
            }
            device.unlockForConfiguration()
        } catch {
            // Keep the default format.
        }

        self.device = device
        return true
    }

    /// A 4:3 format around 1920x1440 at 30 fps: full sensor width, light enough for live filtering.
    private static func preferredFormat(for device: AVCaptureDevice) -> AVCaptureDevice.Format? {
        let candidates = device.formats.filter { format in
            let d = CMVideoFormatDescriptionGetDimensions(format.formatDescription)
            guard d.height > 0 else { return false }
            let subtype = CMFormatDescriptionGetMediaSubType(format.formatDescription)
            let isYUV = subtype == kCVPixelFormatType_420YpCbCr8BiPlanarFullRange
                || subtype == kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
            let isFourThree = abs(Double(d.width) / Double(d.height) - 4.0 / 3.0) < 0.01
            let does30 = format.videoSupportedFrameRateRanges.contains { $0.maxFrameRate >= 30 }
            return isYUV && isFourThree && does30 && d.width >= 1280 && d.width <= 2112
        }
        return candidates.min { a, b in
            let wa = CMVideoFormatDescriptionGetDimensions(a.formatDescription).width
            let wb = CMVideoFormatDescriptionGetDimensions(b.formatDescription).width
            return abs(Int(wa) - 1920) < abs(Int(wb) - 1920)
        }
    }

    /// 35mm-equivalent focal length of the cropped 2:3 frame at zoom factor 1.
    private static func baseFocalLength(of device: AVCaptureDevice) -> Double {
        let format = device.activeFormat
        let fov = Double(format.videoFieldOfView) * .pi / 180  // horizontal = long side
        let d = CMVideoFormatDescriptionGetDimensions(format.formatDescription)
        let aspect = Double(max(d.width, d.height)) / Double(max(min(d.width, d.height), 1))
        var halfTan = tan(fov / 2)
        if aspect > 1.5 {
            halfTan *= 1.5 / aspect  // the 2:3 crop shortens the long side
        }
        return 18.0 / max(halfTan, 0.01)  // 36mm long side / 2
    }

    private func applyFocalLength(_ mm: Double) {
        guard let device else { return }
        let base = Self.baseFocalLength(of: device)
        let lower = device.minAvailableVideoZoomFactor
        let upper = min(device.maxAvailableVideoZoomFactor, 20)
        let zoom = min(max(CGFloat(mm / base), lower), upper)
        do {
            try device.lockForConfiguration()
            device.videoZoomFactor = zoom
            device.unlockForConfiguration()
        } catch {
            return
        }
        let achieved = Double(zoom) * base
        DispatchQueue.main.async { [weak self] in
            self?.onFocalLength?(achieved)
        }
    }

    // MARK: - Frames (video queue)

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }

        let meter = readMeter(sampleBuffer)
        if let meter {
            smoothedSceneEV = Self.smooth(meter.sceneEV, after: smoothedSceneEV)
            smoothedFrameEV = Self.smooth(meter.frameEV, after: smoothedFrameEV)
        }

        let image = renderer.process(pixelBuffer: pixelBuffer, rawSceneEV: smoothedSceneEV, frameEV: smoothedFrameEV)

        frameCount += 1
        guard frameCount % 3 == 0 else { return }  // ~10 UI updates per second
        let stats = FrameStats(
            rawSceneEV: smoothedSceneEV,
            histogram: renderer.histogram(of: image),
            iphoneISO: meter?.iso,
            iphoneShutter: meter?.shutter,
            iphoneAperture: meter?.aperture,
            renderIssue: renderer.currentIssue()
        )
        DispatchQueue.main.async { [weak self] in
            self?.onStats?(stats)
        }
    }

    private static func smooth(_ ev: Double, after current: Double?) -> Double {
        guard let current, abs(ev - current) < 3 else {
            return ev  // first reading or a big jump: follow at once
        }
        return current + (ev - current) * 0.15
    }

    private func readMeter(_ sampleBuffer: CMSampleBuffer) -> Meter? {
        var iso: Double?
        var shutter: Double?
        var aperture: Double?

        if let exif = CMGetAttachment(sampleBuffer, key: kCGImagePropertyExifDictionary, attachmentModeOut: nil) as? [String: Any] {
            shutter = (exif[kCGImagePropertyExifExposureTime as String] as? NSNumber)?.doubleValue
            aperture = (exif[kCGImagePropertyExifFNumber as String] as? NSNumber)?.doubleValue
            if let ratings = exif[kCGImagePropertyExifISOSpeedRatings as String] as? [NSNumber] {
                iso = ratings.first?.doubleValue
            }
        }
        if let device {
            if shutter == nil {
                let s = CMTimeGetSeconds(device.exposureDuration)
                if s.isFinite, s > 0 { shutter = s }
            }
            if iso == nil { iso = Double(device.iso) }
            if aperture == nil { aperture = Double(device.lensAperture) }
        }
        guard let iso, let shutter, let aperture, iso > 0, shutter > 0, aperture > 0 else { return nil }

        var offset = Double(device?.exposureTargetOffset ?? 0)
        if !offset.isFinite { offset = 0 }
        offset = min(max(offset, -6), 6)

        return Meter(
            iso: iso,
            shutter: shutter,
            aperture: aperture,
            sceneEV: ExposureMath.sceneEV100(aperture: aperture, shutter: shutter, iso: iso, targetOffset: offset),
            frameEV: ExposureMath.frameEV100(aperture: aperture, shutter: shutter, iso: iso)
        )
    }
}
