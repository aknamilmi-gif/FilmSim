import SwiftUI
import UIKit

struct ContentView: View {
    @StateObject private var model = AppModel()
    @Environment(\.scenePhase) private var scenePhase
    @State private var showSettings = false
    @State private var flash = false

    var body: some View {
        VStack(spacing: 10) {
            topBar
            preview
            meter
            controls
            bottomBar
        }
        .padding(.horizontal, 12)
        .padding(.top, 4)
        .background(Color.black.ignoresSafeArea())
        .overlay(alignment: .top) { toast }
        .onAppear { model.start() }
        .onChange(of: scenePhase) { _, phase in
            switch phase {
            case .active: model.start()
            case .background: model.stop()
            default: break
            }
        }
        .sheet(isPresented: $showSettings) {
            SettingsSheet(model: model)
        }
    }

    // MARK: - Top bar

    private var topBar: some View {
        HStack(alignment: .center) {
            Menu {
                Section("Film warna") {
                    ForEach(FilmStock.all.filter { $0.kind == .color }) { stock in
                        filmButton(stock)
                    }
                }
                Section("Film hitam-putih") {
                    ForEach(FilmStock.all.filter { $0.kind == .blackWhite }) { stock in
                        filmButton(stock)
                    }
                }
            } label: {
                VStack(alignment: .leading, spacing: 1) {
                    HStack(spacing: 4) {
                        Text(model.film.name)
                            .font(.headline)
                            .lineLimit(1)
                            .minimumScaleFactor(0.7)
                        Image(systemName: "chevron.down")
                            .font(.caption.weight(.bold))
                    }
                    Text(model.film.isoLabel)
                        .font(.caption)
                        .foregroundStyle(.orange)
                }
            }
            .foregroundStyle(.white)

            Spacer(minLength: 8)

            VStack(alignment: .trailing, spacing: 1) {
                Text(model.sceneEV100.map { String(format: "EV %.1f", $0) } ?? "EV --")
                    .font(.headline.monospacedDigit())
                    .foregroundStyle(.white)
                Text(model.iphoneReadout)
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        }
        .frame(height: 44)
    }

    private func filmButton(_ stock: FilmStock) -> some View {
        Button {
            model.film = stock
        } label: {
            if stock == model.film {
                Label("\(stock.name) · \(Int(stock.iso))", systemImage: "checkmark")
            } else {
                Text("\(stock.name) · \(Int(stock.iso))")
            }
        }
    }

    // MARK: - Preview

    private var preview: some View {
        ZStack {
            FilmPreview(renderer: model.renderer)

            VStack {
                HStack(alignment: .top) {
                    Text("\(ExposureMath.formatAperture(model.aperture)) · \(ExposureMath.formatShutter(model.shutter)) · \(ExposureMath.formatFocal(model.focalLength))")
                        .font(.caption.monospacedDigit().weight(.semibold))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(.black.opacity(0.55), in: RoundedRectangle(cornerRadius: 5))
                    Spacer()
                    HistogramView(histogram: model.histogram)
                        .frame(width: 128, height: 64)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                }
                Spacer()
                HStack {
                    if model.bypass {
                        badge("ASLI iPhone", color: .gray)
                    } else if let issue = model.renderIssue {
                        badge(issue, color: .red)
                    } else if let note = model.focalLengthNote {
                        badge(note, color: .orange)
                    }
                    Spacer()
                    if let e = model.exposureError {
                        badge(String(format: "%+.1f EV", e), color: model.verdict.color)
                    }
                }
            }
            .foregroundStyle(.white)
            .padding(8)

            if model.cameraStatus == .denied {
                VStack(spacing: 10) {
                    Image(systemName: "camera.fill").font(.largeTitle)
                    Text("Akses kamera ditolak")
                        .font(.headline)
                    Button("Buka Pengaturan") {
                        if let url = URL(string: UIApplication.openSettingsURLString) {
                            UIApplication.shared.open(url)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                }
                .foregroundStyle(.white)
            }

            if flash {
                Color.white.opacity(0.7)
            }
        }
        .aspectRatio(2.0 / 3.0, contentMode: .fit)
        .background(Color(white: 0.08))
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .frame(maxWidth: .infinity)
    }

    private func badge(_ text: String, color: Color) -> some View {
        Text(text)
            .font(.caption.monospacedDigit().weight(.bold))
            .padding(.horizontal, 6)
            .padding(.vertical, 3)
            .background(color.opacity(0.75), in: RoundedRectangle(cornerRadius: 5))
    }

    // MARK: - Meter

    private var meter: some View {
        let verdict = model.verdict
        return VStack(spacing: 4) {
            HStack {
                Text(verdict.text)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(verdict.color)
                Spacer()
                Text("Ideal: \(model.idealShutterText) @ \(ExposureMath.formatAperture(model.aperture))  ·  \(model.idealApertureText) @ \(ExposureMath.formatShutter(model.shutter))")
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
            ExposureMeterView(error: model.exposureError, film: model.film, color: verdict.color)
        }
    }

    // MARK: - Settings chips

    private var controls: some View {
        HStack(spacing: 8) {
            chip(
                caption: "Aperture",
                value: ExposureMath.formatAperture(model.aperture),
                options: ExposureMath.apertures,
                current: model.aperture,
                format: ExposureMath.formatAperture
            ) { model.aperture = $0 }

            chip(
                caption: "Shutter",
                value: ExposureMath.formatShutter(model.shutter),
                options: ExposureMath.shutters,
                current: model.shutter,
                format: ExposureMath.formatShutter
            ) { model.shutter = $0 }

            chip(
                caption: "Focal",
                value: ExposureMath.formatFocal(model.focalLength),
                options: ExposureMath.focalLengths,
                current: model.focalLength,
                format: ExposureMath.formatFocal
            ) { model.focalLength = $0 }
        }
    }

    private func chip(
        caption: String,
        value: String,
        options: [Double],
        current: Double,
        format: @escaping (Double) -> String,
        select: @escaping (Double) -> Void
    ) -> some View {
        Menu {
            ForEach(options, id: \.self) { option in
                Button {
                    select(option)
                } label: {
                    if abs(option - current) < 1e-9 {
                        Label(format(option), systemImage: "checkmark")
                    } else {
                        Text(format(option))
                    }
                }
            }
        } label: {
            VStack(spacing: 1) {
                Text(caption)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                Text(value)
                    .font(.callout.monospacedDigit().weight(.semibold))
                    .foregroundStyle(.white)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 6)
            .background(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
        }
    }

    // MARK: - Bottom bar

    private var bottomBar: some View {
        HStack {
            Text("A/B")
                .font(.subheadline.weight(.bold))
                .foregroundStyle(model.bypass ? Color.black : Color.white)
                .frame(width: 56, height: 44)
                .background(model.bypass ? Color.white : Color.white.opacity(0.12), in: RoundedRectangle(cornerRadius: 10))
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { _ in if !model.bypass { model.bypass = true } }
                        .onEnded { _ in model.bypass = false }
                )
                .accessibilityLabel("Tahan untuk melihat gambar asli iPhone")

            Spacer()

            Button {
                UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                withAnimation(.easeOut(duration: 0.05)) { flash = true }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) {
                    withAnimation(.easeIn(duration: 0.2)) { flash = false }
                }
                model.capture()
            } label: {
                ZStack {
                    Circle().stroke(Color.white, lineWidth: 4).frame(width: 66, height: 66)
                    Circle().fill(Color.white).frame(width: 54, height: 54)
                }
            }
            .accessibilityLabel("Simpan foto simulasi")

            Spacer()

            Button {
                showSettings = true
            } label: {
                Image(systemName: "slider.horizontal.3")
                    .font(.title3)
                    .foregroundStyle(.white)
                    .frame(width: 56, height: 44)
                    .background(Color.white.opacity(0.12), in: RoundedRectangle(cornerRadius: 10))
            }
            .accessibilityLabel("Pengaturan")
        }
        .padding(.bottom, 4)
    }

    // MARK: - Toast

    @ViewBuilder
    private var toast: some View {
        if let text = model.toast {
            Text(text)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.white)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(.black.opacity(0.8), in: Capsule())
                .padding(.top, 60)
                .transition(.opacity)
        }
    }
}
