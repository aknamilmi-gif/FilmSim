import Foundation

enum FilmKind: String {
    case color
    case blackWhite
}

/// Parameters describing how a film stock responds to light.
/// Curve and colour values are in stops relative to middle grey.
struct FilmStock: Identifiable, Hashable {
    var id: String
    var name: String
    var iso: Double
    var kind: FilmKind = .color
    /// How many stops under / over box speed still give a usable negative.
    var latitudeUnder: Double = 2
    var latitudeOver: Double = 3
    /// Slope of the straight-line part of the characteristic curve (1 = neutral).
    var contrast: Double = 1.0
    /// Where shadows start to compress (stops below grey).
    var toe: Double = -2.0
    /// Where highlights start to roll off (stops above grey).
    var shoulder: Double = 1.6
    var saturation: Double = 1.0
    /// Per-channel colour balance in stops (R, G, B).
    var balance: SIMD3<Double> = .zero
    /// Extra colour shift in the shadows / highlights, in stops (R, G, B).
    var shadowTint: SIMD3<Double> = .zero
    var highlightTint: SIMD3<Double> = .zero
    /// Channel mix used for black & white stocks.
    var mono: SIMD3<Double> = SIMD3(0.30, 0.59, 0.11)
    /// Grain strength (0 = none).
    var grain: Double = 0.04
    /// Red glow around bright highlights (CineStill-style), 0 = none.
    var halation: Double = 0
    /// Raises the black point (display value, 0–1).
    var blackLift: Double = 0.02
    var note: String = ""

    var isoLabel: String { "ISO \(Int(iso))" }
}

extension FilmStock {
    static let superiaXtra400 = FilmStock(
        id: "fuji-superia-xtra-400", name: "Fujifilm Superia X-TRA 400", iso: 400,
        latitudeUnder: 2, latitudeOver: 3, contrast: 1.05, toe: -2.0, shoulder: 1.6, saturation: 1.15,
        balance: SIMD3(-0.04, 0.03, 0.04),
        shadowTint: SIMD3(-0.10, 0.12, 0.02), highlightTint: SIMD3(0.03, 0.0, -0.04),
        grain: 0.05,
        note: "Warna tajam khas Fuji, hijau & cyan kuat, bayangan sedikit kehijauan. Toleran overexposure."
    )

    static let fuji200 = FilmStock(
        id: "fuji-200", name: "Fujifilm 200 (C200)", iso: 200,
        latitudeUnder: 1.5, latitudeOver: 3, contrast: 1.0, saturation: 1.05,
        balance: SIMD3(-0.02, 0.04, 0.02),
        shadowTint: SIMD3(-0.06, 0.08, 0.04), highlightTint: SIMD3(0.02, 0.01, -0.02),
        grain: 0.035,
        note: "Netral-dingin, hijau lembut. Butuh cahaya cukup."
    )

    static let kodakGold200 = FilmStock(
        id: "kodak-gold-200", name: "Kodak Gold 200", iso: 200,
        latitudeUnder: 1.5, latitudeOver: 3, contrast: 1.05, saturation: 1.15,
        balance: SIMD3(0.08, 0.03, -0.10),
        shadowTint: SIMD3(0.02, 0.0, -0.06), highlightTint: SIMD3(0.06, 0.03, -0.08),
        grain: 0.04,
        note: "Hangat keemasan, kuning kuat. Paling enak di siang hari cerah."
    )

    static let colorPlus200 = FilmStock(
        id: "kodak-colorplus-200", name: "Kodak ColorPlus 200", iso: 200,
        latitudeUnder: 1.5, latitudeOver: 3, contrast: 0.95, saturation: 1.1,
        balance: SIMD3(0.09, 0.02, -0.07),
        shadowTint: SIMD3(0.04, 0.0, -0.04), highlightTint: SIMD3(0.05, 0.02, -0.06),
        grain: 0.05, blackLift: 0.03,
        note: "Hangat, sedikit pudar/vintage, kontras lebih rendah."
    )

    static let ultraMax400 = FilmStock(
        id: "kodak-ultramax-400", name: "Kodak UltraMax 400", iso: 400,
        latitudeUnder: 2, latitudeOver: 3, contrast: 1.1, saturation: 1.2,
        balance: SIMD3(0.06, 0.02, -0.07),
        shadowTint: SIMD3(0.0, 0.02, -0.03), highlightTint: SIMD3(0.05, 0.02, -0.05),
        grain: 0.05,
        note: "Hangat dan saturasi tinggi, kontras kuat. Serbaguna."
    )

    static let portra400 = FilmStock(
        id: "kodak-portra-400", name: "Kodak Portra 400", iso: 400,
        latitudeUnder: 2, latitudeOver: 4, contrast: 0.9, toe: -2.3, shoulder: 1.8, saturation: 0.92,
        balance: SIMD3(0.04, 0.01, -0.03),
        shadowTint: SIMD3(0.0, 0.01, 0.02), highlightTint: SIMD3(0.03, 0.01, -0.02),
        grain: 0.035,
        note: "Warna kulit natural, kontras lembut, latitude sangat lebar (+4 stop)."
    )

    static let portra800 = FilmStock(
        id: "kodak-portra-800", name: "Kodak Portra 800", iso: 800,
        latitudeUnder: 2, latitudeOver: 3, contrast: 0.95, toe: -2.2, shoulder: 1.7, saturation: 0.98,
        balance: SIMD3(0.05, 0.01, -0.04),
        highlightTint: SIMD3(0.03, 0.01, -0.03),
        grain: 0.055,
        note: "Portra untuk cahaya rendah, sedikit lebih hangat dan grain lebih terlihat."
    )

    static let cinestill800T = FilmStock(
        id: "cinestill-800t", name: "CineStill 800T", iso: 800,
        latitudeUnder: 2, latitudeOver: 3, contrast: 1.05, saturation: 1.05,
        balance: SIMD3(-0.20, 0.0, 0.22),
        shadowTint: SIMD3(-0.04, 0.02, 0.06), highlightTint: SIMD3(0.06, 0.0, -0.02),
        grain: 0.06, halation: 0.6,
        note: "Film tungsten (3200K): di siang hari kebiruan. Halasi merah di sekitar lampu."
    )

    static let lomo400 = FilmStock(
        id: "lomo-cn-400", name: "Lomography Color Negative 400", iso: 400,
        latitudeUnder: 2, latitudeOver: 3, contrast: 1.12, saturation: 1.25,
        balance: SIMD3(0.04, 0.0, -0.03),
        shadowTint: SIMD3(-0.02, 0.0, 0.06), highlightTint: SIMD3(0.04, 0.02, -0.04),
        grain: 0.06, blackLift: 0.025,
        note: "Saturasi tinggi, kontras kuat, karakter lo-fi."
    )

    static let lomo800 = FilmStock(
        id: "lomo-cn-800", name: "Lomography Color Negative 800", iso: 800,
        latitudeUnder: 2, latitudeOver: 3, contrast: 1.1, saturation: 1.2,
        balance: SIMD3(0.06, 0.01, -0.05),
        shadowTint: SIMD3(-0.02, 0.02, 0.05), highlightTint: SIMD3(0.05, 0.02, -0.04),
        grain: 0.08, blackLift: 0.025,
        note: "Untuk cahaya rendah, hangat, grain jelas."
    )

    static let triX400 = FilmStock(
        id: "kodak-tri-x-400", name: "Kodak Tri-X 400", iso: 400, kind: .blackWhite,
        latitudeUnder: 2, latitudeOver: 3, contrast: 1.12, toe: -1.8, shoulder: 1.6,
        mono: SIMD3(0.25, 0.62, 0.13), grain: 0.08,
        note: "Hitam-putih klasik, kontras tinggi, grain tegas."
    )

    static let hp5 = FilmStock(
        id: "ilford-hp5-400", name: "Ilford HP5 Plus 400", iso: 400, kind: .blackWhite,
        latitudeUnder: 2, latitudeOver: 3, contrast: 0.95,
        mono: SIMD3(0.27, 0.60, 0.13), grain: 0.07,
        note: "Hitam-putih lembut, toleran, mudah di-push."
    )

    static let tmax400 = FilmStock(
        id: "kodak-tmax-400", name: "Kodak T-Max 400", iso: 400, kind: .blackWhite,
        latitudeUnder: 1.5, latitudeOver: 3, contrast: 1.05,
        mono: SIMD3(0.28, 0.60, 0.12), grain: 0.04,
        note: "Hitam-putih modern, grain halus, tajam."
    )

    static let xp2 = FilmStock(
        id: "ilford-xp2-400", name: "Ilford XP2 Super 400", iso: 400, kind: .blackWhite,
        latitudeUnder: 1, latitudeOver: 4, contrast: 0.88, toe: -1.6, shoulder: 2.0,
        grain: 0.025,
        note: "Hitam-putih proses C-41, sangat toleran overexposure, kurang suka underexposure."
    )

    static let all: [FilmStock] = [
        superiaXtra400, fuji200, kodakGold200, colorPlus200, ultraMax400,
        portra400, portra800, cinestill800T, lomo400, lomo800,
        triX400, hp5, tmax400, xp2,
    ]

    static let defaultStock = superiaXtra400

    static func find(id: String?) -> FilmStock? {
        guard let id else { return nil }
        return all.first { $0.id == id }
    }
}
