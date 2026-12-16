package io.github.vivekg7.badal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class PaletteTest {
    private fun channels(c: Int) = listOf(c shr 16 and 255, c shr 8 and 255, c and 255)

    private fun hue(c: Int) = Palette.lab(c).let { Math.toDegrees(atan2(it[2], it[1])) }

    private fun apart(
        a: Double,
        b: Double,
    ) = abs(((a - b) % 360 + 540) % 360 - 180)

    @Test
    fun okLabGoesThereAndBack() {
        for (c in listOf(INK_BLACK, INK_WHITE, 0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFF7A4C2E.toInt(), 0xFF808080.toInt())) {
            val (l, a, b) = Palette.lab(c)
            assertEquals(channels(c), channels(Palette.argb(l, a, b)!!))
        }
        assertEquals(1.0, Palette.lab(INK_WHITE)[0], 1e-3)
        assertEquals(0.0, Palette.lab(INK_BLACK)[0], 1e-3)
    }

    @Test
    fun aPhotoGivesItsColoursDarkestFirst() {
        val navy = 0xFF14213D.toInt()
        val orange = 0xFFFCA311.toInt()
        val cream = 0xFFF2E9D8.toInt()
        // Mostly navy, with noise, so the clusters have something to average.
        val pixels =
            IntArray(64 * 64) { i ->
                val base =
                    if (i % 64 < 40) {
                        navy
                    } else if (i % 64 < 52) {
                        orange
                    } else {
                        cream
                    }
                val n = (i * 7919 % 9) - 4
                (base and 0xFF000000.toInt()) or channels(base).map { (it + n).coerceIn(0, 255) }.let { (r, g, b) -> (r shl 16) or (g shl 8) or b }
            }
        val p = Palette.of(pixels)
        assertEquals(p, Palette.of(pixels))
        assertTrue(p.size in 3..5)
        val ls = p.map { Palette.lab(it)[0] }
        assertEquals(ls.sorted(), ls)
        for (c in listOf(navy, orange, cream)) {
            val near = p.minOf { q -> channels(q).zip(channels(c)).maxOf { (x, y) -> abs(x - y) } }
            assertTrue("${"%06X".format(c and 0xFFFFFF)} missing from ${p.map { "%06X".format(it and 0xFFFFFF) }}", near <= 8)
        }
    }

    @Test
    fun aPlainPhotoGivesOneColour() {
        assertEquals(listOf(0xFF336699.toInt()), Palette.of(IntArray(100) { 0xFF336699.toInt() }))
        assertEquals(emptyList<Int>(), Palette.of(IntArray(100) { 0x00FFFFFF }))
    }

    @Test
    fun harmoniesKeepTheirHuesAndOneLightness() {
        val bases = listOf(0xFF1B3A6B.toInt(), 0xFFE63946.toInt(), 0xFF2A9D8F.toInt(), 0xFFF4E285.toInt())
        for (base in bases) {
            for (back in listOf(INK_BLACK, base, INK_WHITE)) {
                val behind = Palette.lab(back)[0]
                for (kind in Harmony.entries) {
                    val inks = Palette.harmony(kind, base, back)
                    assertEquals(kind.inks.size, inks.size)
                    inks.zip(kind.inks).forEach { (ink, rule) ->
                        val (l, a, b) = Palette.lab(ink)
                        assertTrue("$kind over ${"%06X".format(back)} too close: $l vs $behind", abs(l - behind) >= 0.3 - rule.second)
                        if (hypot(a, b) > 0.03) assertTrue("$kind hue", apart(hue(ink), hue(base) + rule.first) < 8)
                    }
                    if (kind != Harmony.SHADES) {
                        val ls = inks.map { Palette.lab(it)[0] }
                        assertTrue("$kind lightness $ls", ls.max() - ls.min() < 0.02)
                    }
                }
            }
        }
    }

    @Test
    fun aGreyBaseGivesGreys() {
        for (ink in Palette.harmony(Harmony.TRIADIC, 0xFF777777.toInt(), INK_BLACK)) {
            val (_, a, b) = Palette.lab(ink)
            assertTrue(hypot(a, b) < 0.03)
        }
    }
}
