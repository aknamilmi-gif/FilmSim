package com.filmsim.app.model

enum class FilmKind { COLOR, BLACK_WHITE }

/** Three per-channel values (red, green, blue). */
data class Rgb(val r: Double, val g: Double, val b: Double) {
    companion object {
        val ZERO = Rgb(0.0, 0.0, 0.0)
    }
}

/**
 * How a film stock responds to light. Curve and colour values are in stops relative to middle grey.
 * The presets mirror FilmSim/Models/FilmStock.swift: change both to keep the iOS and Android looks equal.
 */
data class FilmStock(
    val id: String,
    val name: String,
    val iso: Double,
    val kind: FilmKind = FilmKind.COLOR,
    /** How many stops under / over box speed still give a usable negative. */
    val latitudeUnder: Double = 2.0,
    val latitudeOver: Double = 3.0,
    /** Slope of the straight-line part of the characteristic curve (1 = neutral). */
    val contrast: Double = 1.0,
    /** Where shadows start to compress (stops below grey). */
    val toe: Double = -2.0,
    /** Where highlights start to roll off (stops above grey). */
    val shoulder: Double = 1.6,
    val saturation: Double = 1.0,
    /** Per-channel colour balance in stops. */
    val balance: Rgb = Rgb.ZERO,
    /** Extra colour shift in the shadows / highlights, in stops. */
    val shadowTint: Rgb = Rgb.ZERO,
    val highlightTint: Rgb = Rgb.ZERO,
    /** Channel mix used for black & white stocks. */
    val mono: Rgb = Rgb(0.30, 0.59, 0.11),
    /** Grain strength (0 = none). */
    val grain: Double = 0.04,
    /** Red glow around bright highlights (CineStill-style), 0 = none. */
    val halation: Double = 0.0,
    /** Raises the black point (display value, 0-1). */
    val blackLift: Double = 0.02,
    val note: String = "",
) {
    companion object {
        val SUPERIA_XTRA400 = FilmStock(
            id = "fuji-superia-xtra-400", name = "Fujifilm Superia X-TRA 400", iso = 400.0,
            latitudeUnder = 2.0, latitudeOver = 3.0, contrast = 1.05, toe = -2.0, shoulder = 1.6, saturation = 1.15,
            balance = Rgb(-0.04, 0.03, 0.04),
            shadowTint = Rgb(-0.10, 0.12, 0.02), highlightTint = Rgb(0.03, 0.0, -0.04),
            grain = 0.05,
            note = "Warna tajam khas Fuji, hijau & cyan kuat, bayangan sedikit kehijauan. Toleran overexposure.",
        )

        val FUJI200 = FilmStock(
            id = "fuji-200", name = "Fujifilm 200 (C200)", iso = 200.0,
            latitudeUnder = 1.5, latitudeOver = 3.0, contrast = 1.0, saturation = 1.05,
            balance = Rgb(-0.02, 0.04, 0.02),
            shadowTint = Rgb(-0.06, 0.08, 0.04), highlightTint = Rgb(0.02, 0.01, -0.02),
            grain = 0.035,
            note = "Netral-dingin, hijau lembut. Butuh cahaya cukup.",
        )

        val KODAK_GOLD200 = FilmStock(
            id = "kodak-gold-200", name = "Kodak Gold 200", iso = 200.0,
            latitudeUnder = 1.5, latitudeOver = 3.0, contrast = 1.05, saturation = 1.15,
            balance = Rgb(0.08, 0.03, -0.10),
            shadowTint = Rgb(0.02, 0.0, -0.06), highlightTint = Rgb(0.06, 0.03, -0.08),
            grain = 0.04,
            note = "Hangat keemasan, kuning kuat. Paling enak di siang hari cerah.",
        )

        val COLOR_PLUS200 = FilmStock(
            id = "kodak-colorplus-200", name = "Kodak ColorPlus 200", iso = 200.0,
            latitudeUnder = 1.5, latitudeOver = 3.0, contrast = 0.95, saturation = 1.1,
            balance = Rgb(0.09, 0.02, -0.07),
            shadowTint = Rgb(0.04, 0.0, -0.04), highlightTint = Rgb(0.05, 0.02, -0.06),
            grain = 0.05, blackLift = 0.03,
            note = "Hangat, sedikit pudar/vintage, kontras lebih rendah.",
        )

        val ULTRA_MAX400 = FilmStock(
            id = "kodak-ultramax-400", name = "Kodak UltraMax 400", iso = 400.0,
            latitudeUnder = 2.0, latitudeOver = 3.0, contrast = 1.1, saturation = 1.2,
            balance = Rgb(0.06, 0.02, -0.07),
            shadowTint = Rgb(0.0, 0.02, -0.03), highlightTint = Rgb(0.05, 0.02, -0.05),
            grain = 0.05,
            note = "Hangat dan saturasi tinggi, kontras kuat. Serbaguna.",
        )

        val PORTRA400 = FilmStock(
            id = "kodak-portra-400", name = "Kodak Portra 400", iso = 400.0,
            latitudeUnder = 2.0, latitudeOver = 4.0, contrast = 0.9, toe = -2.3, shoulder = 1.8, saturation = 0.92,
            balance = Rgb(0.04, 0.01, -0.03),
            shadowTint = Rgb(0.0, 0.01, 0.02), highlightTint = Rgb(0.03, 0.01, -0.02),
            grain = 0.035,
            note = "Warna kulit natural, kontras lembut, latitude sangat lebar (+4 stop).",
        )

        val PORTRA800 = FilmStock(
            id = "kodak-portra-800", name = "Kodak Portra 800", iso = 800.0,
            latitudeUnder = 2.0, latitudeOver = 3.0, contrast = 0.95, toe = -2.2, shoulder = 1.7, saturation = 0.98,
            balance = Rgb(0.05, 0.01, -0.04),
            highlightTint = Rgb(0.03, 0.01, -0.03),
            grain = 0.055,
            note = "Portra untuk cahaya rendah, sedikit lebih hangat dan grain lebih terlihat.",
        )

        val CINESTILL800_T = FilmStock(
            id = "cinestill-800t", name = "CineStill 800T", iso = 800.0,
            latitudeUnder = 2.0, latitudeOver = 3.0, contrast = 1.05, saturation = 1.05,
            balance = Rgb(-0.20, 0.0, 0.22),
            shadowTint = Rgb(-0.04, 0.02, 0.06), highlightTint = Rgb(0.06, 0.0, -0.02),
            grain = 0.06, halation = 0.6,
            note = "Film tungsten (3200K): di siang hari kebiruan. Halasi merah di sekitar lampu.",
        )

        val LOMO400 = FilmStock(
            id = "lomo-cn-400", name = "Lomography Color Negative 400", iso = 400.0,
            latitudeUnder = 2.0, latitudeOver = 3.0, contrast = 1.12, saturation = 1.25,
            balance = Rgb(0.04, 0.0, -0.03),
            shadowTint = Rgb(-0.02, 0.0, 0.06), highlightTint = Rgb(0.04, 0.02, -0.04),
            grain = 0.06, blackLift = 0.025,
            note = "Saturasi tinggi, kontras kuat, karakter lo-fi.",
        )

        val LOMO800 = FilmStock(
            id = "lomo-cn-800", name = "Lomography Color Negative 800", iso = 800.0,
            latitudeUnder = 2.0, latitudeOver = 3.0, contrast = 1.1, saturation = 1.2,
            balance = Rgb(0.06, 0.01, -0.05),
            shadowTint = Rgb(-0.02, 0.02, 0.05), highlightTint = Rgb(0.05, 0.02, -0.04),
            grain = 0.08, blackLift = 0.025,
            note = "Untuk cahaya rendah, hangat, grain jelas.",
        )

        val TRI_X400 = FilmStock(
            id = "kodak-tri-x-400", name = "Kodak Tri-X 400", iso = 400.0, kind = FilmKind.BLACK_WHITE,
            latitudeUnder = 2.0, latitudeOver = 3.0, contrast = 1.12, toe = -1.8, shoulder = 1.6,
            mono = Rgb(0.25, 0.62, 0.13), grain = 0.08,
            note = "Hitam-putih klasik, kontras tinggi, grain tegas.",
        )

        val HP5 = FilmStock(
            id = "ilford-hp5-400", name = "Ilford HP5 Plus 400", iso = 400.0, kind = FilmKind.BLACK_WHITE,
            latitudeUnder = 2.0, latitudeOver = 3.0, contrast = 0.95,
            mono = Rgb(0.27, 0.60, 0.13), grain = 0.07,
            note = "Hitam-putih lembut, toleran, mudah di-push.",
        )

        val TMAX400 = FilmStock(
            id = "kodak-tmax-400", name = "Kodak T-Max 400", iso = 400.0, kind = FilmKind.BLACK_WHITE,
            latitudeUnder = 1.5, latitudeOver = 3.0, contrast = 1.05,
            mono = Rgb(0.28, 0.60, 0.12), grain = 0.04,
            note = "Hitam-putih modern, grain halus, tajam.",
        )

        val XP2 = FilmStock(
            id = "ilford-xp2-400", name = "Ilford XP2 Super 400", iso = 400.0, kind = FilmKind.BLACK_WHITE,
            latitudeUnder = 1.0, latitudeOver = 4.0, contrast = 0.88, toe = -1.6, shoulder = 2.0,
            grain = 0.025,
            note = "Hitam-putih proses C-41, sangat toleran overexposure, kurang suka underexposure.",
        )

        val ALL: List<FilmStock> = listOf(
            SUPERIA_XTRA400,
            FUJI200,
            KODAK_GOLD200,
            COLOR_PLUS200,
            ULTRA_MAX400,
            PORTRA400,
            PORTRA800,
            CINESTILL800_T,
            LOMO400,
            LOMO800,
            TRI_X400,
            HP5,
            TMAX400,
            XP2,
        )

        val DEFAULT = SUPERIA_XTRA400

        fun find(id: String?): FilmStock? = ALL.firstOrNull { it.id == id }
    }
}
