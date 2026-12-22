package com.frameflow.studio.core.media.color

/** A `.cube` file that cannot be used as a look, and why. */
class InvalidLutException(val reason: Reason) : Exception("Not a usable .cube look: $reason") {
    enum class Reason {
        /** A 1D table, or numbers without a 3D size. */
        NOT_3D,

        /** A size other than 2..64. */
        BAD_SIZE,

        /** Something that is not a number, or not three of them, where three numbers belong. */
        BAD_NUMBER,

        /** Not size³ rows. */
        WRONG_COUNT,

        /** A domain whose maximum is not above its minimum. */
        BAD_DOMAIN,

        /** Over [CubeLutParser.MAX_BYTES]. */
        TOO_LARGE,

        /** Nothing but blank lines and comments. */
        EMPTY,
    }
}

/** A parsed look: its title, if the file names one, and its table at [Lut3d.RENDER_SIZE] over inputs 0..1. */
data class CubeLut(val title: String?, val lut: Lut3d)

/** Reads Adobe/Resolve `.cube` 3D tables. */
object CubeLutParser {
    const val MAX_BYTES = 16 * 1024 * 1024
    private const val MIN_SIZE = 2
    private const val MAX_SIZE = 64
    private val WHITESPACE = Regex("\\s+")
    private val KEYWORD = Regex("[A-Z][A-Z0-9_]*")

    fun parse(text: String): CubeLut {
        if (text.length > MAX_BYTES) fail(InvalidLutException.Reason.TOO_LARGE)
        var title: String? = null
        var size = 0
        val domainMin = floatArrayOf(0f, 0f, 0f)
        val domainMax = floatArrayOf(1f, 1f, 1f)
        var values = FloatArray(3 * 1024)
        var rows = 0

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val tokens = line.split(WHITESPACE)
            val first = tokens[0]
            if (first.toFloatOrNull() != null) {
                if (tokens.size != 3) fail(InvalidLutException.Reason.BAD_NUMBER)
                if (rows >= MAX_SIZE * MAX_SIZE * MAX_SIZE) fail(InvalidLutException.Reason.WRONG_COUNT)
                if ((rows + 1) * 3 > values.size) values = values.copyOf(values.size * 2)
                for (i in 0..2) values[rows * 3 + i] = number(tokens[i])
                rows++
                continue
            }
            when (first) {
                "TITLE" -> title = line.removePrefix("TITLE").trim().removeSurrounding("\"").ifBlank { null }
                "LUT_1D_SIZE", "LUT_1D_INPUT_RANGE" -> fail(InvalidLutException.Reason.NOT_3D)
                "LUT_3D_SIZE" -> {
                    size = tokens.getOrNull(1)?.toIntOrNull()?.takeIf { tokens.size == 2 }
                        ?: fail(InvalidLutException.Reason.BAD_SIZE)
                    if (size !in MIN_SIZE..MAX_SIZE) fail(InvalidLutException.Reason.BAD_SIZE)
                }
                "DOMAIN_MIN" -> numbers(tokens, 3).copyInto(domainMin)
                "DOMAIN_MAX" -> numbers(tokens, 3).copyInto(domainMax)
                "LUT_3D_INPUT_RANGE" -> {
                    val (low, high) = numbers(tokens, 2)
                    domainMin.fill(low)
                    domainMax.fill(high)
                }
                else -> if (!KEYWORD.matches(first)) fail(InvalidLutException.Reason.BAD_NUMBER)
            }
        }

        if (size == 0) fail(if (rows == 0) InvalidLutException.Reason.EMPTY else InvalidLutException.Reason.NOT_3D)
        if (rows != size * size * size) fail(InvalidLutException.Reason.WRONG_COUNT)
        if ((0..2).any { domainMax[it] <= domainMin[it] }) fail(InvalidLutException.Reason.BAD_DOMAIN)

        // Looks are mixed on pictures in 0..1, so their outputs are kept in 0..1 too.
        val data = FloatArray(rows * 3) { values[it].coerceIn(0f, 1f) }
        val table = Lut3d(size, data)
        val plainDomain = domainMin.all { it == 0f } && domainMax.all { it == 1f }
        val lut = if (plainDomain) {
            table.resampled(Lut3d.RENDER_SIZE)
        } else {
            Lut3d.bake(Lut3d.RENDER_SIZE) { pixel ->
                table.sample(
                    (pixel[0] - domainMin[0]) / (domainMax[0] - domainMin[0]),
                    (pixel[1] - domainMin[1]) / (domainMax[1] - domainMin[1]),
                    (pixel[2] - domainMin[2]) / (domainMax[2] - domainMin[2]),
                    pixel,
                )
            }
        }
        return CubeLut(title, lut)
    }

    private fun number(token: String): Float {
        val value = token.toFloatOrNull()
        if (value == null || !value.isFinite()) fail(InvalidLutException.Reason.BAD_NUMBER)
        return value
    }

    private fun numbers(tokens: List<String>, count: Int): FloatArray {
        if (tokens.size != count + 1) fail(InvalidLutException.Reason.BAD_NUMBER)
        return FloatArray(count) { number(tokens[it + 1]) }
    }

    private fun fail(reason: InvalidLutException.Reason): Nothing = throw InvalidLutException(reason)
}
