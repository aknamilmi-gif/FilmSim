import CoreImage
import MetalKit
import SwiftUI

/// Draws the renderer's latest simulated frame with Metal (aspect fill).
struct FilmPreview: UIViewRepresentable {
    let renderer: FilmRenderer

    func makeCoordinator() -> Coordinator {
        Coordinator(renderer: renderer)
    }

    func makeUIView(context: Context) -> MTKView {
        let view = MTKView(frame: .zero, device: renderer.device)
        view.framebufferOnly = false  // Core Image writes into the drawable
        view.colorPixelFormat = .bgra8Unorm
        view.preferredFramesPerSecond = 30
        view.enableSetNeedsDisplay = false
        view.isPaused = false
        view.autoResizeDrawable = true
        view.clearColor = MTLClearColor(red: 0, green: 0, blue: 0, alpha: 1)
        view.backgroundColor = .black
        view.delegate = context.coordinator
        return view
    }

    func updateUIView(_ uiView: MTKView, context: Context) {}

    final class Coordinator: NSObject, MTKViewDelegate {
        private let renderer: FilmRenderer
        private let queue: MTLCommandQueue?

        init(renderer: FilmRenderer) {
            self.renderer = renderer
            self.queue = renderer.device?.makeCommandQueue()
            super.init()
        }

        func mtkView(_ view: MTKView, drawableSizeWillChange size: CGSize) {}

        func draw(in view: MTKView) {
            let size = view.drawableSize
            guard size.width > 0, size.height > 0,
                  let image = renderer.latestImage(),
                  image.extent.width > 0, image.extent.height > 0,
                  let drawable = view.currentDrawable,
                  let buffer = queue?.makeCommandBuffer()
            else { return }

            let scale = max(size.width / image.extent.width, size.height / image.extent.height)
            let scaled = image.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
            let dx = (size.width - scaled.extent.width) / 2 - scaled.extent.minX
            let dy = (size.height - scaled.extent.height) / 2 - scaled.extent.minY
            let bounds = CGRect(origin: .zero, size: size)
            let frame = scaled
                .transformed(by: CGAffineTransform(translationX: dx, y: dy))
                .composited(over: CIImage(color: .black).cropped(to: bounds))

            renderer.context.render(frame, to: drawable.texture, commandBuffer: buffer, bounds: bounds, colorSpace: renderer.srgb)
            buffer.present(drawable)
            buffer.commit()
        }
    }
}
