package io.github.vivekg7.badal

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** A colour harmony (plan 014): inks whose hues stand in a fixed relation to one colour's. */
enum class Harmony(
    val label: String,
    /** Each ink's hue turn from the base, in degrees, and how much nearer the background's lightness it comes. */
    val inks: List<Pair<Int, Float>>,
) {
    COMPLEMENTARY("Complementary", listOf(180 to 0f, 0 to 0f)),
    ANALOGOUS("Analogous", listOf(-30 to 0f, 30 to 0f, 60 to 0f)),
    TRIADIC("Triadic", listOf(120 to 0f, 240 to 0f)),
    SPLIT("Split complementary", listOf(150 to 0f, 210 to 0f)),
    SHADES("Shades of one hue", listOf(0 to 0f, 0 to 0.12f, 0 to 0.24f)),
}

/**
 * Colours worked out in OKLab, whose distances match how different colours
 * look, and its polar form OKLCH, whose lightness is the lightness we see:
 * a palette from a photo, and harmonies. Pure, so PaletteTest covers it.
 */
object Palette {
    /** [argb] as OKLab: lightness 0–1, then a and b. */
    fun lab(argb: Int): DoubleArray {
        val r = linear(argb shr 16 and 255)
        val g = linear(argb shr 8 and 255)
        val b = linear(argb and 255)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return doubleArrayOf(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    /** The opaque colour nearest OKLab (l, a, b), or null if it lies outside sRGB by more than a rounding. */
    fun argb(
        l: Double,
        a: Double,
        b: Double,
        clip: Boolean = true,
    ): Int? {
        val lms = doubleArrayOf(l + 0.3963377774 * a + 0.2158037573 * b, l - 0.1055613458 * a - 0.0638541728 * b, l - 0.0894841775 * a - 1.2914855480 * b)
        val (x, y, z) = lms.map { it * it * it }
        val rgb =
            doubleArrayOf(
                4.0767416621 * x - 3.3077115913 * y + 0.2309699292 * z,
                -1.2684380046 * x + 2.6097574011 * y - 0.3413193965 * z,
                -0.0041960863 * x - 0.7034186147 * y + 1.7076147010 * z,
            )
        if (!clip && rgb.any { it < -0.001 || it > 1.001 }) return null
        val (r, g, bl) = rgb.map { (gamma(it.coerceIn(0.0, 1.0)) * 255).roundToInt() }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }

    /**
     * The [k] colours a picture is made of, darkest first: k-means over its
     * [pixels] (ARGB; nearly transparent ones are skipped). Clusters that end
     * empty, or the same as another, are dropped, so a plain picture gives
     * fewer. Starts from the lightness quantiles, so a picture always gives the
     * same palette.
     */
    fun of(
        pixels: IntArray,
        k: Int = 5,
    ): List<Int> {
        val points = pixels.filter { it ushr 24 >= 128 }.map { lab(it) }
        if (points.isEmpty()) return emptyList()
        val sorted = points.sortedBy { it[0] }
        var centres = List(k) { sorted[((it + 0.5) * sorted.size / k).toInt()].copyOf() }
        var members = IntArray(points.size)
        repeat(16) {
            members = IntArray(points.size) { i -> centres.indices.minBy { distance(points[i], centres[it]) } }
            centres =
                centres.mapIndexed { c, old ->
                    val mine = points.indices.filter { members[it] == c }
                    if (mine.isEmpty()) old else DoubleArray(3) { d -> mine.sumOf { points[it][d] } / mine.size }
                }
        }
        val used = centres.filterIndexed { c, _ -> members.any { it == c } }
        val distinct = mutableListOf<DoubleArray>()
        used.sortedBy { it[0] }.forEach { c -> if (distinct.none { distance(it, c) < 0.03 * 0.03 }) distinct += c }
        return distinct.map { argb(it[0], it[1], it[2])!! }
    }

    /**
     * Inks in [kind]'s harmony with [base]'s hue, all of one lightness (but
     * Shades, which steps it), far enough from [back]'s to read over it.
     * Their chroma is the base's, kept between 0.1 and 0.2 so they are neither
     * dull nor garish; a grey base gives greys.
     */
    fun harmony(
        kind: Harmony,
        base: Int,
        back: Int,
    ): List<Int> {
        val (_, a, b) = lab(base)
        val hue = Math.toDegrees(atan2(b, a))
        val chroma = hypot(a, b).let { if (it < 0.02) it else it.coerceIn(0.1, 0.2) }
        val behind = lab(back)[0]
        // Light over dark, dark over light: whichever end is farther from the background.
        val toward = if (behind < 0.58) -1 else 1
        val ink = if (toward < 0) (behind + 0.45).coerceIn(0.75, 0.9) else (behind - 0.45).coerceIn(0.25, 0.4)
        return kind.inks.map { (turn, step) -> lch(ink + toward * step, chroma, hue + turn) }
    }

    /** OKLCH to the nearest colour in sRGB: chroma is cut until it fits, so the lightness and hue stay. */
    fun lch(
        l: Double,
        c: Double,
        h: Double,
    ): Int {
        val r = Math.toRadians(h)
        if (argb(l, c * cos(r), c * sin(r), clip = false) != null) return argb(l, c * cos(r), c * sin(r))!!
        var lo = 0.0
        var hi = c
        repeat(20) {
            val mid = (lo + hi) / 2
            if (argb(l, mid * cos(r), mid * sin(r), clip = false) != null) lo = mid else hi = mid
        }
        return argb(l, lo * cos(r), lo * sin(r))!!
    }

    private fun distance(
        p: DoubleArray,
        q: DoubleArray,
    ) = (p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2])

    private fun linear(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun gamma(v: Double) = if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1 / 2.4) - 0.055
}
