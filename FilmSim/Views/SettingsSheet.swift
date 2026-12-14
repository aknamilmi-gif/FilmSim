import SwiftUI

struct SettingsSheet: View {
    @ObservedObject var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Stepper(value: $model.calibration, in: -3...3, step: 1.0 / 3) {
                        HStack {
                            Text("Koreksi meter")
                            Spacer()
                            Text(String(format: "%+.1f EV", model.calibration))
                                .monospacedDigit()
                                .foregroundStyle(.secondary)
                        }
                    }
                } header: {
                    Text("Kalibrasi")
                } footer: {
                    Text("Bandingkan EV di aplikasi dengan lightmeter asli pada objek yang sama. Kalau lightmeter menunjukkan EV lebih tinggi, naikkan nilai ini.")
                }

                Section("Film: \(model.film.name)") {
                    LabeledContent("ISO", value: "\(Int(model.film.iso))")
                    LabeledContent("Latitude", value: String(format: "−%.1f / +%.1f stop", model.film.latitudeUnder, model.film.latitudeOver))
                    Text(model.film.note)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }

                Section("Kamera film") {
                    LabeledContent("Aperture", value: ExposureMath.formatAperture(model.aperture))
                    LabeledContent("Shutter", value: ExposureMath.formatShutter(model.shutter))
                    LabeledContent("Focal length", value: ExposureMath.formatFocal(model.focalLength))
                    if let ev = model.sceneEV100 {
                        LabeledContent("EV scene (ISO 100)", value: String(format: "%.1f", ev))
                    }
                    Button("Reset ke f/9.0 · 1/120 · 31mm") {
                        model.resetToDefaults()
                    }
                }

                Section {
                    Text("• Kotak hijau terang pada meter = exposure pas (±⅓ stop).\n• Hijau samar = masih dalam latitude film.\n• Tahan tombol A/B untuk melihat gambar asli iPhone.\n• Tombol bulat menyimpan frame simulasi ke Foto.")
                        .font(.footnote)
                } header: {
                    Text("Cara pakai")
                }
            }
            .navigationTitle("Pengaturan")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Selesai") { dismiss() }
                }
            }
        }
        .preferredColorScheme(.dark)
    }
}
