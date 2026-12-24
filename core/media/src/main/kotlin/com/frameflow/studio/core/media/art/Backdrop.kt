package com.frameflow.studio.core.media.art

/**
 * The background cards and canvas colours: twelve solid colours, then eight gradients that run
 * from [topArgb] at the top to [bottomArgb] at the bottom. A solid's two colours are the same.
 */
enum class Backdrop(val id: String, val topArgb: Int, val bottomArgb: Int) {
    INK("ink", 0xFF0E0E12.toInt()),
    GRAPHITE("graphite", 0xFF2B2D33.toInt()),
    SLATE("slate", 0xFF4A5566.toInt()),
    FOG("fog", 0xFFB8BEC8.toInt()),
    SNOW("snow", 0xFFF5F5F2.toInt()),
    SAND("sand", 0xFFE3D3B5.toInt()),
    BLUSH("blush", 0xFFF2C4C4.toInt()),
    CORAL("coral", 0xFFF0715F.toInt()),
    CRIMSON("crimson", 0xFFB3122E.toInt()),
    AMBER("amber", 0xFFF2A922.toInt()),
    MOSS("moss", 0xFF5D7A3A.toInt()),
    COBALT("cobalt", 0xFF1F4FD1.toInt()),
    SUNSET("sunset", 0xFFFF8A4C.toInt(), 0xFF7A1F5C.toInt()),
    OCEAN("ocean", 0xFF2BC0E4.toInt(), 0xFF0B3D91.toInt()),
    AURORA("aurora", 0xFF43E8A8.toInt(), 0xFF3A1C71.toInt()),
    PEACH("peach", 0xFFFFD3A5.toInt(), 0xFFFD6585.toInt()),
    DUSK("dusk", 0xFF5B4B8A.toInt(), 0xFF1A1433.toInt()),
    MINT("mint", 0xFFD4FCE0.toInt(), 0xFF4FB3A9.toInt()),
    EMBER("ember", 0xFFFFB347.toInt(), 0xFF8E0E00.toInt()),
    LILAC("lilac", 0xFFE0C3FC.toInt(), 0xFF8EC5FC.toInt()),
    ;

    constructor(id: String, argb: Int) : this(id, argb, argb)

    val isGradient: Boolean get() = topArgb != bottomArgb

    companion object {
        fun byId(id: String): Backdrop? = entries.firstOrNull { it.id == id }
    }
}
