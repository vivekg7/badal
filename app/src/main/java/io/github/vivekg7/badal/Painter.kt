package io.github.vivekg7.badal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Draws a [Design] (docs/plans/005_designs.md). Every size is a fraction of
 * the width, so the same design drawn small for a thumbnail is the wallpaper
 * in miniature, and the same seed always gives the same picture.
 */
object Painter {
    fun render(
        d: Design,
        w: Int,
        h: Int,
    ): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        background(c, d, w.toFloat(), h.toFloat())
        if (d.motif != Motif.NONE) Pen(c, d, w.toFloat(), h.toFloat(), out).draw()
        if (d.flutes > 0) flutes(out, d.flutes)
        if (d.vignette > 0) {
            val r = hypot(w / 2f, h / 2f)
            val dark = Color.argb(d.vignette * 255 / 100, 0, 0, 0)
            val p = Paint().apply { shader = RadialGradient(w / 2f, h / 2f, r, intArrayOf(0, 0, dark), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP) }
            c.drawPaint(p)
        }
        if (d.grain > 0) grain(out, d.grain, d.seed)
        return out
    }

    private fun background(
        c: Canvas,
        d: Design,
        w: Float,
        h: Float,
    ) {
        val cols = d.colors.ifEmpty { listOf(INK_BLACK) }.toIntArray()
        val ox = d.x * w
        val oy = d.y * h
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        if (cols.size == 1 || d.fill == Fill.SOLID) return c.drawColor(cols[0])
        when (d.fill) {
            Fill.LINEAR -> {
                val a = Math.toRadians(d.angle.toDouble())
                val dx = cos(a).toFloat()
                val dy = sin(a).toFloat()
                // Long enough that the first and last colours just reach opposite corners.
                val half = abs(w / 2 * dx) + abs(h / 2 * dy)
                p.shader = LinearGradient(w / 2 - dx * half, h / 2 - dy * half, w / 2 + dx * half, h / 2 + dy * half, cols, null, Shader.TileMode.CLAMP)
            }

            Fill.RADIAL -> {
                p.shader = RadialGradient(ox, oy, max(1f, farthest(ox, oy, w, h)), cols, null, Shader.TileMode.CLAMP)
            }

            Fill.SWEEP -> {
                p.shader =
                    SweepGradient(ox, oy, cols + cols[0], null).apply {
                        setLocalMatrix(Matrix().apply { setRotate(d.angle.toFloat(), ox, oy) })
                    }
            }

            else -> {
                return mesh(c, cols, d.seed, w, h)
            }
        }
        c.drawPaint(p)
    }

    /**
     * Soft blobs: a few points, each a colour, blended by distance. Worked out on
     * a grid a sixth of the size and smoothed on the way up; the field is smooth
     * enough that nothing shows of the grid.
     */
    private fun mesh(
        c: Canvas,
        cols: IntArray,
        seed: Int,
        w: Float,
        h: Float,
    ) {
        val rnd = Random(seed)
        val n = max(4, cols.size + 2)
        val aspect = h / w
        val px = FloatArray(n) { rnd.nextFloat() * 1.1f - 0.05f }
        val py = FloatArray(n) { (rnd.nextFloat() * 1.1f - 0.05f) * aspect }
        val pc = IntArray(n) { cols[(it + seed).mod(cols.size)] }
        val gw = max(8, (w / 6).toInt())
        val gh = max(8, (h / 6).toInt())
        val out = IntArray(gw * gh)
        val sigma2 = 2 * 0.4f * 0.4f
        for (j in 0 until gh) {
            for (i in 0 until gw) {
                val x = i / (gw - 1f)
                val y = j / (gh - 1f) * aspect
                var r = 0f
                var g = 0f
                var b = 0f
                var sum = 1e-6f
                for (q in 0 until n) {
                    val dx = x - px[q]
                    val dy = y - py[q]
                    val wt = exp(-(dx * dx + dy * dy) / sigma2)
                    r += wt * Color.red(pc[q])
                    g += wt * Color.green(pc[q])
                    b += wt * Color.blue(pc[q])
                    sum += wt
                }
                out[j * gw + i] = Color.rgb((r / sum).toInt(), (g / sum).toInt(), (b / sum).toInt())
            }
        }
        val small = Bitmap.createBitmap(out, gw, gh, Bitmap.Config.ARGB_8888)
        c.drawBitmap(small, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
        small.recycle()
    }

    /** Monochrome noise, as much lighter as darker, so the picture's brightness doesn't move. */
    private fun grain(
        b: Bitmap,
        amount: Int,
        seed: Int,
    ) {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val rnd = Random(seed * 31 + 7)
        val a = amount * 0.8f
        for (i in px.indices) {
            val n = ((rnd.nextFloat() - 0.5f) * a).toInt()
            val c = px[i]
            val r = ((c shr 16 and 0xFF) + n).coerceIn(0, 255)
            val g = ((c shr 8 and 0xFF) + n).coerceIn(0, 255)
            val bl = ((c and 0xFF) + n).coerceIn(0, 255)
            px[i] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
    }

    /**
     * Fluted glass (plan 014): upright reeds, each a cylinder lens showing a
     * wider slice of what is under it, squeezed and mirrored, lit from the
     * left. It goes the screen's way, whatever the pattern's rotation.
     */
    private fun flutes(
        b: Bitmap,
        amount: Int,
    ) {
        val w = b.width
        val h = b.height
        val reed = w / (3f + 0.25f * amount)
        val from = IntArray(w)
        val light = FloatArray(w)
        val shine = FloatArray(w)
        for (x in 0 until w) {
            val mid = (floor(x / reed) + 0.5f) * reed
            // -1 at a reed's left edge, 1 at its right.
            val t = (x + 0.5f - mid) / (reed / 2)
            from[x] = (mid - t * reed * 0.8f).roundToInt().coerceIn(0, w - 1)
            light[x] = 1f - 0.22f * exp(-((t - 0.9f) / 0.2f).pow(2)) - 0.05f * t
            // Light added, not only scaled, so it shows on black too.
            shine[x] = 34f * exp(-((t + 0.65f) / 0.16f).pow(2))
        }
        val row = IntArray(w)
        val out = IntArray(w)
        for (y in 0 until h) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val c = row[from[x]]
                val l = light[x]
                val add = shine[x]
                val r = ((c shr 16 and 0xFF) * l + add).toInt().coerceIn(0, 255)
                val g = ((c shr 8 and 0xFF) * l + add).toInt().coerceIn(0, 255)
                val bl = ((c and 0xFF) * l + add).toInt().coerceIn(0, 255)
                out[x] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
            }
            b.setPixels(out, 0, w, 0, y, w, 1)
        }
    }

    fun farthest(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
    ) = maxOf(hypot(x, y), hypot(w - x, y), hypot(x, h - y), hypot(w - x, h - y))
}

/** One pattern on one canvas. */
private class Pen(
    val c: Canvas,
    val d: Design,
    val w: Float,
    val h: Float,
    val bg: Bitmap,
) {
    /** A pixel of a 1080-wide screen. */
    val u = w / 1080f

    /** The pattern's spacing: 2% of the width at Size 0, 24% at 100. */
    val s = w * 0.02f * 12f.pow(d.scale / 100f)

    /** Weight, 0 to 1. */
    val k = d.weight / 100f
    val ox = d.x * w
    val oy = d.y * h
    val rnd = Random(d.seed)
    val inks = d.inks.ifEmpty { listOf(INK_WHITE) }

    /** From the point to the farthest corner, and a step more: drawing this far out covers the screen at any rotation. */
    val reach = Painter.farthest(ox, oy, w, h) + s * 2
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val line =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

    /** Ink number [i], going round them. */
    fun ink(i: Int) = inks[i.mod(inks.size)]

    /** An ink at random. */
    fun anyInk() = if (inks.size == 1) inks[0] else inks[rnd.nextInt(inks.size)]

    fun Paint.ink(
        color: Int,
        alpha: Float = 1f,
    ) = apply {
        this.color = color
        this.alpha = (alpha.coerceIn(0f, 1f) * 255).roundToInt()
    }

    fun draw() {
        // The pattern is drawn whole and then laid over at its opacity, so where
        // its own marks overlap they don't add up.
        val layered = !d.motif.samples
        if (layered) c.saveLayerAlpha(null, d.opacity.coerceIn(0, 100) * 255 / 100)
        c.save()
        if (d.motif.turns) c.rotate(d.turn.toFloat(), ox, oy)
        when (d.motif) {
            Motif.NONE -> Unit
            Motif.DOTS -> lattice(s, s) { x, y, _, _ -> dot(x, y, s * (0.05f + 0.4f * k)) }
            Motif.HEX_DOTS -> lattice(s, s * 0.866f, stagger = true) { x, y, _, _ -> dot(x, y, s * (0.05f + 0.4f * k)) }
            Motif.HALFTONE -> halftone()
            Motif.BURST -> burst()
            Motif.DOT_RINGS -> dotRings()
            Motif.SUNFLOWER -> sunflower()
            Motif.DOT_RAYS -> rays(twist = false)
            Motif.VORTEX -> rays(twist = true)
            Motif.DOT_WAVE -> dotWave()
            Motif.SCATTER -> scatter()
            Motif.STARS -> stars()
            Motif.STRIPES -> stripes()
            Motif.GRID -> grid()
            Motif.CROSSHATCH -> crosshatch()
            Motif.PLAID -> plaid()
            Motif.WAVES -> waves()
            Motif.ZIGZAG -> zigzag()
            Motif.RINGS -> rings()
            Motif.SUNBURST -> sunburst()
            Motif.SPIRAL -> spiral()
            Motif.MOIRE -> moire()
            Motif.CHECKER -> checker()
            Motif.TRIANGLES -> triangles()
            Motif.HEXAGONS -> hexagons()
            Motif.CUBES -> cubes()
            Motif.DIAMONDS -> diamonds()
            Motif.PLUSES -> pluses(0f)
            Motif.CROSSES -> pluses(45f)
            Motif.CIRCLES -> circles()
            Motif.SCALES -> scales()
            Motif.BRICKS -> bricks()
            Motif.TRUCHET -> truchet()
            Motif.MAZE -> maze()
            Motif.CONFETTI -> confetti()
            Motif.BUBBLES -> bubbles()
            Motif.SUN -> sun()
            Motif.RAINBOW -> rainbow()
            Motif.LAYERS -> layers(ridged = false)
            Motif.RIDGES -> layers(ridged = true)
            Motif.BOKEH -> bokeh()
            Motif.LOW_POLY -> lowPoly()
            Motif.VORONOI -> voronoi()
            Motif.CONTOURS -> contours()
            Motif.FLOW -> flow(swirl = false)
            Motif.BLOBS -> blobs()
            Motif.GRAPH -> graph()
            Motif.ISO_GRID -> isoGrid()
            Motif.SQUARES -> squares()
            Motif.WEAVE -> weave()
            Motif.BAUHAUS -> bauhaus()
            Motif.ARCH -> arches()
            Motif.PEBBLES -> pebbles()
            Motif.SWIRL -> flow(swirl = true)
            Motif.MARBLE -> marble()
            Motif.RIDGELINES -> ridgelines()
            Motif.AURORA -> aurora()
            Motif.HILBERT -> curve(Figures.Curve.HILBERT, round = false)
            Motif.MOORE -> curve(Figures.Curve.MOORE, round = true)
            Motif.PEANO -> curve(Figures.Curve.PEANO, round = false)
            Motif.SIERPINSKI -> curve(Figures.Curve.SIERPINSKI, round = false)
            Motif.GOSPER -> curve(Figures.Curve.GOSPER, round = true)
            Motif.DRAGON -> dragons()
            Motif.MEANDER -> meander()
            Motif.APOLLONIAN -> apollonian()
            Motif.CARPET -> carpet()
            Motif.PENROSE -> penrose()
            Motif.PACKING -> packing()
            Motif.BLOCKS -> blocks()
            Motif.SPIROGRAPH -> spirograph(outside = false)
            Motif.LOOPS -> spirograph(outside = true)
            Motif.ROSETTES -> rosettes()
            Motif.GUILLOCHE -> guilloche()
            Motif.WHIRL -> whirl()
            Motif.WHIRLS -> whirls()
            Motif.HARMONOGRAPH -> harmonograph()
            Motif.STAR_TILES -> starTiles()
            Motif.ASANOHA -> asanoha()
            Motif.HOUNDSTOOTH -> houndstooth()
            Motif.MULTI_TRUCHET -> multiTruchet()
            Motif.CIRCUIT -> circuit()
            Motif.SOFT_SHAPES -> softShapes()
            Motif.BULGE -> bulge()
            Motif.CHLADNI -> chladni()
            Motif.DITHER -> dither()
        }
        c.restore()
        if (layered) c.restore()
    }

    // --- helpers

    /** Every point of a grid [dx] by [dy] through the design's point, out to [reach]; [stagger] shifts odd rows by half. */
    inline fun lattice(
        dx: Float,
        dy: Float,
        stagger: Boolean = false,
        f: (x: Float, y: Float, i: Int, j: Int) -> Unit,
    ) {
        val nx = (reach / dx).toInt() + 1
        val ny = (reach / dy).toInt() + 1
        for (j in -ny..ny) {
            val shift = if (stagger && j % 2 != 0) dx / 2 else 0f
            for (i in -nx..nx) f(ox + i * dx + shift, oy + j * dy, i, j)
        }
    }

    /** Random points about [cell] apart that cover the screen, never two in a clump. */
    inline fun jittered(
        cell: Float,
        f: (x: Float, y: Float) -> Unit,
    ) {
        var y = -cell
        while (y < h + cell) {
            var x = -cell
            while (x < w + cell) {
                f(x + rnd.nextFloat() * cell, y + rnd.nextFloat() * cell)
                x += cell
            }
            y += cell
        }
    }

    fun dot(
        x: Float,
        y: Float,
        r: Float,
        color: Int = anyInk(),
    ) {
        if (r > 0.25f * u) c.drawCircle(x, y, r, fill.ink(color))
    }

    fun poly(vararg p: Float) =
        Path().apply {
            moveTo(p[0], p[1])
            for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
            close()
        }

    fun stroke(width: Float) = line.apply { strokeWidth = max(u * 0.75f, width) }

    // --- dots

    /** Dots that shrink away down the screen, from full at the top to none at the bottom. */
    fun halftone() =
        lattice(s, s * 0.866f, stagger = true) { x, y, _, _ ->
            val t = ((y - oy) / h + 0.5f).coerceIn(0f, 1f)
            dot(x, y, s * (0.08f + 0.5f * k) * (1 - t), ink(0))
        }

    /** Dots largest at the point, shrinking outward. */
    fun burst() =
        lattice(s, s * 0.866f, stagger = true) { x, y, _, _ ->
            val t = (hypot(x - ox, y - oy) / (max(w, h) * 0.7f)).coerceIn(0f, 1f)
            dot(x, y, s * (0.08f + 0.5f * k) * (1 - t), ink(0))
        }

    fun dotRings() {
        val r = s * (0.05f + 0.35f * k)
        dot(ox, oy, r, ink(0))
        var n = 1
        while (n * s < reach) {
            val rho = n * s
            val m = max(6, (2 * PI * rho / s).roundToInt())
            for (q in 0 until m) {
                val a = 2 * PI * q / m
                dot(ox + rho * cos(a).toFloat(), oy + rho * sin(a).toFloat(), r, ink(n))
            }
            n++
        }
    }

    /** The golden-angle spiral of a sunflower's seeds, growing outward. */
    fun sunflower() {
        val step = s * 0.5f
        var n = 0
        while (true) {
            val rho = step * sqrt(n.toFloat())
            if (rho > reach) break
            val a = n * 2.399963
            val grow = 0.35f + 0.65f * min(1f, rho / (w * 0.7f))
            dot(ox + rho * cos(a).toFloat(), oy + rho * sin(a).toFloat(), s * (0.06f + 0.3f * k) * grow)
            n++
        }
    }

    /** Dots running out from the point along rays, growing as they go; [twist] turns each ring half a step, into spiral arms. */
    fun rays(twist: Boolean) {
        val m = (2 * PI * w * 0.35f / s).roundToInt().coerceIn(8, 160)
        val q = sin(PI / m).toFloat()
        var rho = s * 0.8f
        var ring = 0
        while (rho < reach) {
            val phase = if (twist) ring * PI / m else 0.0
            for (i in 0 until m) {
                val a = 2 * PI * i / m + phase
                dot(ox + rho * cos(a).toFloat(), oy + rho * sin(a).toFloat(), rho * q * (0.2f + 0.75f * k), ink(ring))
            }
            rho *= 1 + 2.1f * q
            ring++
        }
    }

    fun dotWave() =
        lattice(s, s) { x, y, _, j ->
            val yy = y + s * 1.1f * sin(2 * PI * x / (s * 9) + j * 0.35).toFloat()
            val r = s * (0.05f + 0.35f * k) * (0.65f + 0.35f * sin(2 * PI * (x + y) / (s * 14)).toFloat())
            dot(x, yy, r)
        }

    fun scatter() =
        jittered(s * 1.2f) { x, y ->
            if (rnd.nextFloat() < 0.8f) dot(x, y, s * (0.05f + 0.35f * k) * (0.3f + 0.7f * rnd.nextFloat()))
        }

    fun stars() {
        val n = (w * h / (s * s) * 2).toInt()
        repeat(n) {
            val r = u * (0.7f + 2.4f * rnd.nextFloat().pow(3)) * (0.5f + k)
            fill.ink(anyInk(), 0.25f + 0.75f * rnd.nextFloat())
            c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, r, fill)
        }
        repeat(max(3, n / 60)) {
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            val r = u * (2.5f + 3f * rnd.nextFloat()) * (0.5f + k)
            val col = anyInk()
            val glow = Paint(Paint.ANTI_ALIAS_FLAG)
            glow.shader = RadialGradient(x, y, r * 7, intArrayOf(withAlpha(col, 0.45f), withAlpha(col, 0f)), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r * 7, glow)
            c.drawCircle(x, y, r, fill.ink(col))
        }
    }

    // --- lines

    fun stripes() {
        val band = s * (0.08f + 0.84f * k)
        val n = (reach / s).toInt() + 1
        for (j in -n..n) {
            val y = oy + j * s
            c.drawRect(ox - reach, y, ox + reach, y + band, fill.ink(ink(j)))
        }
    }

    fun grid() {
        val p = stroke(s * (0.015f + 0.12f * k)).ink(ink(0))
        p.strokeCap = Paint.Cap.BUTT
        val n = (reach / s).toInt() + 1
        for (i in -n..n) {
            c.drawLine(ox + i * s, oy - reach, ox + i * s, oy + reach, p.ink(ink(i)))
            c.drawLine(ox - reach, oy + i * s, ox + reach, oy + i * s, p.ink(ink(i + 1)))
        }
        p.strokeCap = Paint.Cap.ROUND
    }

    fun crosshatch() {
        val gap = s * 0.6f
        val p = stroke(gap * (0.04f + 0.3f * k))
        val n = (reach / gap).toInt() + 1
        for (turn in listOf(45f, -90f)) {
            c.rotate(turn, ox, oy)
            for (i in -n..n) c.drawLine(ox - reach, oy + i * gap, ox + reach, oy + i * gap, p.ink(ink(i)))
        }
    }

    /** Tartan: bands of several widths both ways, half see-through, so they weave where they cross. */
    fun plaid() {
        val period = s * 4
        val bands = listOf(0f to 0.28f, 0.38f to 0.07f, 0.5f to 0.025f, 0.56f to 0.025f, 0.75f to 0.12f)
        val n = (reach / period).toInt() + 1
        for (vertical in listOf(false, true)) {
            for (j in -n..n) {
                bands.forEachIndexed { b, (at, wide) ->
                    val a = (j * period) + at * period
                    val bw = wide * period * (0.4f + 1.2f * k)
                    fill.ink(ink(b), 0.5f)
                    if (vertical) {
                        c.drawRect(ox + a, oy - reach, ox + a + bw, oy + reach, fill)
                    } else {
                        c.drawRect(ox - reach, oy + a, ox + reach, oy + a + bw, fill)
                    }
                }
            }
        }
    }

    fun waves() {
        val p = stroke(s * (0.02f + 0.35f * k))
        val amp = s * 0.45f
        val len = s * 7
        val n = (reach / s).toInt() + 1
        for (j in -n..n) {
            val path = Path()
            var x = ox - reach
            path.moveTo(x, oy + j * s + amp * sin(2 * PI * x / len + j * 0.6).toFloat())
            while (x < ox + reach) {
                x += u * 6
                path.lineTo(x, oy + j * s + amp * sin(2 * PI * x / len + j * 0.6).toFloat())
            }
            c.drawPath(path, p.ink(ink(j)))
        }
    }

    fun zigzag() {
        val p = stroke(s * (0.03f + 0.3f * k))
        p.strokeJoin = Paint.Join.MITER
        p.strokeCap = Paint.Cap.BUTT
        val half = s * 0.6f
        val amp = s * 0.32f
        val n = (reach / s).toInt() + 1
        for (j in -n..n) {
            val path = Path()
            var i = -((reach / half).toInt() + 1)
            path.moveTo(ox + i * half, oy + j * s)
            while (i * half < reach) {
                i++
                path.lineTo(ox + i * half, oy + j * s + if (i % 2 == 0) 0f else -amp * 2)
            }
            c.drawPath(path, p.ink(ink(j)))
        }
        p.strokeJoin = Paint.Join.ROUND
        p.strokeCap = Paint.Cap.ROUND
    }

    fun rings() {
        val p = stroke(s * (0.03f + 0.45f * k))
        var n = 1
        while (n * s < reach) {
            c.drawCircle(ox, oy, n * s, p.ink(ink(n)))
            n++
        }
    }

    fun sunburst() {
        val m = (2 * PI * w * 0.25f / s).roundToInt().coerceIn(6, 120)
        val each = 360f / m
        val oval = RectF(ox - reach, oy - reach, ox + reach, oy + reach)
        for (q in 0 until m) c.drawArc(oval, q * each, each * (0.08f + 0.6f * k), true, fill.ink(ink(q)))
    }

    /** One line wound out from the point, a turn every [s]. */
    fun spiral() {
        val b = s / (2 * PI.toFloat())
        val path = Path()
        path.moveTo(ox, oy)
        var a = 0f
        while (b * a < reach) {
            a += min(0.25f, u * 5 / (b * a + u))
            path.lineTo(ox + b * a * cos(a), oy + b * a * sin(a))
        }
        c.drawPath(path, stroke(s * (0.03f + 0.45f * k)).ink(ink(0)))
    }

    /** Two sets of rings a little apart: where they cross, they make the moiré's shimmering bands. */
    fun moire() {
        val gap = s * 0.35f
        val p = stroke(gap * (0.15f + 0.4f * k))
        for ((side, cx) in listOf(ox - s * 0.9f, ox + s * 0.9f).withIndex()) {
            var n = 1
            while (n * gap < reach + s) {
                c.drawCircle(cx, oy, n * gap, p.ink(ink(side)))
                n++
            }
        }
    }

    // --- shapes

    fun checker() =
        lattice(s, s) { x, y, i, j ->
            if ((i + j) % 2 == 0) c.drawRect(x, y, x + s, y + s, fill.ink(ink(i)))
        }

    /** A tiling of triangles, some filled, each at its own strength. */
    fun triangles() {
        val a = s * 1.2f
        val th = a * 0.866f
        val ny = (reach / th).toInt() + 1
        val nx = (reach / (a / 2)).toInt() + 2
        for (j in -ny..ny) {
            val y = oy + j * th
            for (i in -nx..nx) {
                val x = ox + i * a / 2
                val up = (i + j) % 2 == 0
                if (rnd.nextFloat() > 0.2f + 0.8f * k) continue
                fill.ink(anyInk(), 0.2f + 0.8f * rnd.nextFloat())
                val path = if (up) poly(x, y + th, x + a / 2, y, x + a, y + th) else poly(x, y, x + a, y, x + a / 2, y + th)
                c.drawPath(path, fill)
            }
        }
    }

    fun hexagon(
        cx: Float,
        cy: Float,
        r: Float,
    ) = Path().apply {
        for (q in 0 until 6) {
            val a = PI / 3 * q - PI / 2
            val x = cx + r * cos(a).toFloat()
            val y = cy + r * sin(a).toFloat()
            if (q == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    fun hexagons() {
        val r = s * 0.6f
        val p = stroke(s * (0.015f + 0.12f * k))
        lattice(r * sqrt(3f), r * 1.5f, stagger = true) { x, y, i, _ -> c.drawPath(hexagon(x, y, r), p.ink(ink(i))) }
    }

    /** Isometric cubes: each hexagon split into a light top and two shaded sides. */
    fun cubes() {
        val r = s * 0.6f
        val cx = r * 0.866f
        lattice(r * sqrt(3f), r * 1.5f, stagger = true) { x, y, i, _ ->
            val col = ink(i)
            c.drawPath(poly(x, y - r, x + cx, y - r / 2, x, y, x - cx, y - r / 2), fill.ink(col, 1f))
            c.drawPath(poly(x, y, x + cx, y - r / 2, x + cx, y + r / 2, x, y + r), fill.ink(col, 0.25f + 0.3f * k))
            c.drawPath(poly(x, y, x, y + r, x - cx, y + r / 2, x - cx, y - r / 2), fill.ink(col, 0.5f + 0.3f * k))
        }
    }

    /** Harlequin: a lattice of diamonds, alternately strong and faint. */
    fun diamonds() {
        val hw = s * 0.5f
        val hh = s * 0.8f
        lattice(s, hh, stagger = true) { x, y, i, j ->
            val strong = j % 2 == 0
            fill.ink(ink(i), if (strong) 1f else 0.25f + 0.5f * k)
            c.drawPath(poly(x, y - hh, x + hw, y, x, y + hh, x - hw, y), fill)
        }
    }

    fun pluses(turn: Float) {
        val arm = s * 0.2f
        val p = stroke(s * (0.03f + 0.12f * k))
        lattice(s, s) { x, y, _, _ ->
            c.save()
            c.rotate(turn, x, y)
            p.ink(anyInk())
            c.drawLine(x - arm, y, x + arm, y, p)
            c.drawLine(x, y - arm, x, y + arm, p)
            c.restore()
        }
    }

    /** Rings on a grid; heavy enough and they overlap into chains. */
    fun circles() {
        val p = stroke(s * 0.035f + u)
        val r = s * 0.5f * (0.45f + 1.1f * k)
        lattice(s, s) { x, y, _, _ -> c.drawCircle(x, y, r, p.ink(anyInk())) }
    }

    /** Seigaiha: rows of fans, each lower row over the one above it. Each fan first clears what it covers. */
    fun scales() {
        val r = s * 0.6f
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        val p = stroke(r * (0.04f + 0.1f * k))
        val ny = (reach / (r / 2)).toInt() + 2
        val nx = (reach / (2 * r)).toInt() + 2
        for (j in -ny..ny) {
            val y = oy + j * r / 2
            val shift = if (j % 2 != 0) r else 0f
            for (i in -nx..nx) {
                val x = ox + i * 2 * r + shift
                c.drawCircle(x, y, r, clear)
                val col = ink(j)
                for (q in 0 until 4) c.drawCircle(x, y, r * (1 - q * 0.24f) - p.strokeWidth / 2, p.ink(col))
            }
        }
    }

    fun bricks() {
        val bw = s * 1.2f
        val bh = s * 0.5f
        val gap = s * (0.02f + 0.12f * (1 - k))
        lattice(bw, bh, stagger = true) { x, y, _, _ ->
            fill.ink(anyInk(), 0.35f + 0.65f * rnd.nextFloat())
            c.drawRect(x + gap / 2, y + gap / 2, x + bw - gap / 2, y + bh - gap / 2, fill)
        }
    }

    /** Truchet tiles: quarter circles in opposite corners, each tile turned at random, joining into curves. */
    fun truchet() {
        val p = stroke(s * (0.04f + 0.3f * k))
        p.strokeCap = Paint.Cap.BUTT
        val half = s / 2
        lattice(s, s) { x, y, _, _ ->
            p.ink(ink(0))
            if (rnd.nextBoolean()) {
                c.drawArc(RectF(x - half, y - half, x + half, y + half), 0f, 90f, false, p)
                c.drawArc(RectF(x + s - half, y + s - half, x + s + half, y + s + half), 180f, 90f, false, p)
            } else {
                c.drawArc(RectF(x + s - half, y - half, x + s + half, y + half), 90f, 90f, false, p)
                c.drawArc(RectF(x - half, y + s - half, x + half, y + s + half), 270f, 90f, false, p)
            }
        }
        p.strokeCap = Paint.Cap.ROUND
    }

    /** One diagonal per tile, either way at random: the "10 PRINT" maze. */
    fun maze() {
        val p = stroke(s * (0.04f + 0.25f * k))
        lattice(s, s) { x, y, _, _ ->
            p.ink(anyInk())
            if (rnd.nextBoolean()) c.drawLine(x, y, x + s, y + s, p) else c.drawLine(x + s, y, x, y + s, p)
        }
    }

    fun confetti() {
        val size = s * (0.15f + 0.35f * k)
        jittered(s * 1.4f) { x, y ->
            if (rnd.nextFloat() > 0.8f) return@jittered
            val col = anyInk()
            c.save()
            c.rotate(rnd.nextFloat() * 360, x, y)
            val p = stroke(size * 0.28f).ink(col)
            when (rnd.nextInt(7)) {
                0 -> {
                    c.drawCircle(x, y, size * 0.5f, fill.ink(col))
                }

                1 -> {
                    c.drawCircle(x, y, size * 0.45f, p)
                }

                2 -> {
                    c.drawPath(poly(x, y - size * 0.6f, x + size * 0.55f, y + size * 0.4f, x - size * 0.55f, y + size * 0.4f), fill.ink(col))
                }

                3 -> {
                    c.drawRect(x - size * 0.4f, y - size * 0.4f, x + size * 0.4f, y + size * 0.4f, fill.ink(col))
                }

                4 -> {
                    val path = Path()
                    path.moveTo(x - size, y)
                    var t = -size
                    while (t < size) {
                        t += size / 8
                        path.lineTo(x + t, y + size * 0.25f * sin(t / size * 2 * PI * 1.5).toFloat())
                    }
                    c.drawPath(path, stroke(size * 0.2f).ink(col))
                }

                5 -> {
                    c.drawLine(x - size * 0.6f, y, x + size * 0.6f, y, p)
                }

                else -> {
                    c.drawLine(x - size * 0.45f, y, x + size * 0.45f, y, p)
                    c.drawLine(x, y - size * 0.45f, x, y + size * 0.45f, p)
                }
            }
            c.restore()
        }
    }

    fun bubbles() {
        val n = (w * h / (s * s) * 0.5f).toInt().coerceAtMost(4000)
        repeat(n) {
            val r = s * (0.15f + 2.2f * rnd.nextFloat().pow(2)) * (0.4f + 1.2f * k)
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            if (rnd.nextFloat() < 0.3f) {
                c.drawCircle(x, y, r, stroke(u * 2 + r * 0.04f).ink(anyInk(), 0.6f))
            } else {
                c.drawCircle(x, y, r, fill.ink(anyInk(), 0.12f + 0.4f * rnd.nextFloat()))
            }
        }
    }

    // --- art

    /** A disc at the point with a glow around it; Weight is how far the glow reaches. */
    fun sun() {
        val r = s * 3
        val col = ink(0)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        val far = r * (1.3f + 2.5f * k)
        glow.shader =
            RadialGradient(
                ox,
                oy,
                far,
                intArrayOf(withAlpha(col, 0.5f), withAlpha(col, 0.12f), withAlpha(col, 0f)),
                floatArrayOf(r / far, (r / far + 1) / 2, 1f),
                Shader.TileMode.CLAMP,
            )
        c.drawCircle(ox, oy, far, glow)
        c.drawCircle(ox, oy, r, fill.ink(col))
        // More inks: rings inside the disc, like a setting sun's bands.
        for (q in 1 until inks.size) c.drawCircle(ox, oy, r * (1 - q / (inks.size + 0.5f)), fill.ink(ink(q)))
    }

    /** Concentric arches over the point, one band per ink and round again. */
    fun rainbow() {
        val band = s * 0.7f
        val gap = band * 0.5f * (1 - k)
        val n = max(5, inks.size)
        val p = stroke(band - gap)
        p.strokeCap = Paint.Cap.BUTT
        for (q in 0 until n) {
            val r = s * 1.5f + q * band + band / 2
            c.drawArc(RectF(ox - r, oy - r, ox + r, oy + r), 180f, 180f, false, p.ink(ink(n - 1 - q)))
        }
        p.strokeCap = Paint.Cap.ROUND
    }

    /** Hills, one behind the other from the point's height down, each a little stronger: the last nearly solid. */
    fun layers(ridged: Boolean) {
        val noise = Noise(d.seed)
        val top = oy
        val n = ((h - top) / (s * 1.4f)).toInt().coerceIn(3, 30)
        val step = (h - top) / n
        val alpha = 1 - 0.08f.pow(1f / n)
        val amp = s * (0.3f + 1.5f * k)
        for (i in 0 until n) {
            val base = top + i * step
            val len = w * (0.6f + rnd.nextFloat())
            val phase = rnd.nextFloat() * 6.28f
            val path = Path()
            var x = -u * 8
            path.moveTo(x, h + 1)
            while (x < w + u * 8) {
                val y =
                    if (ridged) {
                        base - amp * 1.6f * (1 - abs(noise.fbm(x / (w * 0.35f), i * 3.1f, 4))) + amp * 0.6f
                    } else {
                        base + amp * sin(2 * PI * x / len + phase).toFloat() + amp * 0.35f * sin(2 * PI * x / (len / 2.3f) + phase * 1.7f).toFloat()
                    }
                path.lineTo(x, y)
                x += u * 6
            }
            path.lineTo(w + u * 8, h + 1)
            path.close()
            c.drawPath(path, fill.ink(ink(i), alpha))
        }
    }

    fun bokeh() {
        val n = (w * h / (s * s) * 0.3f).toInt().coerceIn(6, 1500)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(n) {
            val r = s * (0.3f + 2.5f * rnd.nextFloat().pow(2)) * (0.4f + 1.2f * k)
            val x = rnd.nextFloat() * w
            val y = rnd.nextFloat() * h
            val col = anyInk()
            val a = 0.15f + 0.45f * rnd.nextFloat()
            p.shader =
                RadialGradient(
                    x,
                    y,
                    r,
                    intArrayOf(withAlpha(col, a), withAlpha(col, a * 0.75f), withAlpha(col, 0f)),
                    floatArrayOf(0f, 0.8f, 1f),
                    Shader.TileMode.CLAMP,
                )
            c.drawCircle(x, y, r, p)
        }
    }

    /** The background under ([x], [y]), lighter or darker by [by], from -1 to 1. */
    fun shaded(
        x: Float,
        y: Float,
        by: Float,
    ): Int {
        val col = bg.getPixel(x.toInt().coerceIn(0, bg.width - 1), y.toInt().coerceIn(0, bg.height - 1))
        val toward = if (by > 0) 255 else 0
        val t = abs(by)

        fun mix(v: Int) = (v + (toward - v) * t).roundToInt()
        return Color.rgb(mix(Color.red(col)), mix(Color.green(col)), mix(Color.blue(col)))
    }

    /** The background cut into triangles, each one flat, a little lighter or darker; Weight draws their edges. */
    fun lowPoly() {
        val cell = s * 1.6f
        val nx = (w / cell).toInt() + 3
        val ny = (h / cell).toInt() + 3
        val px = Array(ny) { j -> FloatArray(nx) { i -> (i - 1) * cell + (rnd.nextFloat() - 0.5f) * cell * 0.8f } }
        val py = Array(ny) { j -> FloatArray(nx) { (j - 1) * cell + (rnd.nextFloat() - 0.5f) * cell * 0.8f } }
        val vary = d.opacity / 100f * 0.35f
        val tris = mutableListOf<Pair<Path, Int>>()
        for (j in 0 until ny - 1) {
            for (i in 0 until nx - 1) {
                val a = floatArrayOf(px[j][i], py[j][i])
                val b = floatArrayOf(px[j][i + 1], py[j][i + 1])
                val cc = floatArrayOf(px[j + 1][i + 1], py[j + 1][i + 1])
                val dd = floatArrayOf(px[j + 1][i], py[j + 1][i])
                val halves = if (rnd.nextBoolean()) listOf(listOf(a, b, cc), listOf(a, cc, dd)) else listOf(listOf(a, b, dd), listOf(b, cc, dd))
                for (t in halves) {
                    val mx = (t[0][0] + t[1][0] + t[2][0]) / 3
                    val my = (t[0][1] + t[1][1] + t[2][1]) / 3
                    tris += poly(t[0][0], t[0][1], t[1][0], t[1][1], t[2][0], t[2][1]) to shaded(mx, my, (rnd.nextFloat() * 2 - 1) * vary)
                }
            }
        }
        // A hairline in the same colour closes the seams that anti-aliasing leaves between triangles.
        val seam = stroke(u * 1.2f)
        for ((path, col) in tris) {
            c.drawPath(path, fill.ink(col))
            c.drawPath(path, seam.ink(col))
        }
        if (k > 0.02f) {
            val edge = stroke(u * (0.5f + 2.5f * k))
            for ((path, _) in tris) c.drawPath(path, edge.ink(ink(0), 0.15f + 0.5f * k))
        }
    }

    /** Stained glass: the background cut into cells around random points, each flat and shaded, with ink in the gaps. */
    fun voronoi() {
        val cell = s * 1.4f
        val nx = (w / cell).toInt() + 3
        val ny = (h / cell).toInt() + 3
        val sx = Array(ny) { FloatArray(nx) }
        val sy = Array(ny) { FloatArray(nx) }
        for (j in 0 until ny) {
            for (i in 0 until nx) {
                sx[j][i] = (i - 1 + rnd.nextFloat()) * cell
                sy[j][i] = (j - 1 + rnd.nextFloat()) * cell
            }
        }
        val gap = s * 0.12f * k
        val vary = d.opacity / 100f * 0.35f
        if (gap > 0) c.drawColor(ink(0))
        for (j in 1 until ny - 1) {
            for (i in 1 until nx - 1) {
                val x0 = sx[j][i]
                val y0 = sy[j][i]
                var poly =
                    listOf(x0 - 3 * cell to y0 - 3 * cell, x0 + 3 * cell to y0 - 3 * cell, x0 + 3 * cell to y0 + 3 * cell, x0 - 3 * cell to y0 + 3 * cell)
                for (jj in max(0, j - 2)..min(ny - 1, j + 2)) {
                    for (ii in max(0, i - 2)..min(nx - 1, i + 2)) {
                        if (ii == i && jj == j) continue
                        poly = clip(poly, x0, y0, sx[jj][ii], sy[jj][ii], gap / 2)
                    }
                }
                if (poly.size < 3) continue
                val path = Path()
                poly.forEachIndexed { q, (x, y) -> if (q == 0) path.moveTo(x, y) else path.lineTo(x, y) }
                path.close()
                val col = shaded(x0, y0, (rnd.nextFloat() * 2 - 1) * vary)
                c.drawPath(path, fill.ink(col))
                if (gap == 0f) c.drawPath(path, stroke(u * 1.2f).ink(col))
            }
        }
    }

    /** [poly] cut to the side of the bisector nearer ([x0], [y0]) than ([x1], [y1]), less [inset] (Sutherland–Hodgman). */
    fun clip(
        poly: List<Pair<Float, Float>>,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        inset: Float,
    ): List<Pair<Float, Float>> {
        val nx = x1 - x0
        val ny = y1 - y0
        val len = hypot(nx, ny)
        val mx = (x0 + x1) / 2 - nx / len * inset
        val my = (y0 + y1) / 2 - ny / len * inset

        fun side(p: Pair<Float, Float>) = (p.first - mx) * nx + (p.second - my) * ny
        val out = mutableListOf<Pair<Float, Float>>()
        for (q in poly.indices) {
            val a = poly[q]
            val b = poly[(q + 1) % poly.size]
            val sa = side(a)
            val sb = side(b)
            if (sa <= 0) out += a
            if ((sa < 0) != (sb < 0) && sa != sb) {
                val t = sa / (sa - sb)
                out += (a.first + (b.first - a.first) * t) to (a.second + (b.second - a.second) * t)
            }
        }
        return out
    }

    /** Topographic lines through a noise field (marching squares), every fifth one bolder. */
    fun contours() {
        val noise = Noise(d.seed)
        val g = max(2f, w / 160f)
        val gx = (w / g).toInt() + 2
        val gy = (h / g).toInt() + 2
        val f = s * 7
        val v = FloatArray(gx * gy) { noise.fbm((it % gx) * g / f, (it / gx) * g / f, 3) }
        val step = 0.045f
        val thin = stroke(u * (1f + 5f * k))
        val segs = HashMap<Int, Floats>()
        for (j in 0 until gy - 1) {
            for (i in 0 until gx - 1) {
                val a = v[j * gx + i]
                val b = v[j * gx + i + 1]
                val cc = v[(j + 1) * gx + i + 1]
                val dd = v[(j + 1) * gx + i]
                val lo = floor(minOf(a, b, cc, dd) / step).toInt() + 1
                val hi = floor(maxOf(a, b, cc, dd) / step).toInt()
                for (l in lo..hi) {
                    val lv = l * step
                    val list = segs.getOrPut(l) { Floats() }
                    march(a, b, cc, dd, lv, i * g, j * g, g, list)
                }
            }
        }
        for ((l, list) in segs) {
            val bold = l.mod(5) == 0
            thin.strokeWidth = u * (1f + 5f * k) * if (bold) 2.2f else 1f
            c.drawLines(list.a, 0, list.n, thin.ink(ink(l), if (bold) 1f else 0.7f))
        }
    }

    /** The segments where one square cell, corners [a] [b] (top) [cc] [dd] (bottom, right to left), crosses level [lv]. */
    fun march(
        a: Float,
        b: Float,
        cc: Float,
        dd: Float,
        lv: Float,
        x: Float,
        y: Float,
        g: Float,
        out: Floats,
    ) {
        val case = (if (a > lv) 1 else 0) or (if (b > lv) 2 else 0) or (if (cc > lv) 4 else 0) or (if (dd > lv) 8 else 0)

        fun t(
            p: Float,
            q: Float,
        ) = if (p == q) 0.5f else ((lv - p) / (q - p)).coerceIn(0f, 1f)

        fun edge(e: Int) {
            when (e) {
                0 -> out.add(x + t(a, b) * g, y)
                1 -> out.add(x + g, y + t(b, cc) * g)
                2 -> out.add(x + t(dd, cc) * g, y + g)
                else -> out.add(x, y + t(a, dd) * g)
            }
        }

        fun seg(
            e1: Int,
            e2: Int,
        ) {
            edge(e1)
            edge(e2)
        }
        when (case) {
            1, 14 -> {
                seg(3, 0)
            }

            2, 13 -> {
                seg(0, 1)
            }

            3, 12 -> {
                seg(3, 1)
            }

            4, 11 -> {
                seg(1, 2)
            }

            5 -> {
                seg(3, 0)
                seg(1, 2)
            }

            6, 9 -> {
                seg(0, 2)
            }

            7, 8 -> {
                seg(2, 3)
            }

            10 -> {
                seg(0, 1)
                seg(2, 3)
            }
        }
    }

    /** Lines that drift along a noise field, like hair or wind; [swirl] winds them round the point instead. */
    fun flow(swirl: Boolean) {
        val noise = Noise(d.seed)
        val f = s * 6
        val len = s * 0.12f
        val p = stroke(u * (1f + 5f * k))
        jittered(s * 0.8f) { x0, y0 ->
            val path = Path()
            var x = x0
            var y = y0
            path.moveTo(x, y)
            repeat(60) {
                val n = noise.fbm(x / f, y / f, 2)
                val a =
                    if (swirl) {
                        // Round the point, drifting a little inward, wavering with the noise.
                        kotlin.math.atan2(y - oy, x - ox) + PI.toFloat() * 0.56f + n * 0.7f
                    } else {
                        n * 2 * PI.toFloat() * 1.5f
                    }
                x += cos(a) * len
                y += sin(a) * len
                path.lineTo(x, y)
            }
            c.drawPath(path, p.ink(anyInk(), 0.5f + 0.5f * rnd.nextFloat()))
        }
    }

    /** Graph paper: fine lines, every fifth one bolder. */
    fun graph() {
        val p = stroke(s * (0.01f + 0.06f * k))
        p.strokeCap = Paint.Cap.BUTT
        val n = (reach / s).toInt() + 1
        for (i in -n..n) {
            val major = i.mod(5) == 0
            p.strokeWidth = max(u * 0.75f, s * (0.01f + 0.06f * k)) * if (major) 2.5f else 1f
            p.ink(ink(if (major) 0 else 1), if (major) 1f else 0.5f)
            c.drawLine(ox + i * s, oy - reach, ox + i * s, oy + reach, p)
            c.drawLine(ox - reach, oy + i * s, ox + reach, oy + i * s, p)
        }
        p.strokeCap = Paint.Cap.ROUND
    }

    /** Three sets of lines at sixty degrees: the triangular grid of isometric drawings. */
    fun isoGrid() {
        val gap = s * 0.866f
        val p = stroke(s * (0.01f + 0.08f * k))
        val n = (reach / gap).toInt() + 1
        for ((q, turn) in listOf(0f, 60f, 60f).withIndex()) {
            c.rotate(turn, ox, oy)
            for (i in -n..n) c.drawLine(ox - reach, oy + i * gap, ox + reach, oy + i * gap, p.ink(ink(q)))
        }
    }

    fun squares() {
        val p = stroke(s * (0.03f + 0.45f * k))
        p.strokeJoin = Paint.Join.MITER
        var n = 1
        while (n * s / 2 < reach * 1.5f) {
            val r = n * s / 2
            c.drawRect(ox - r, oy - r, ox + r, oy + r, p.ink(ink(n)))
            n++
        }
        p.strokeJoin = Paint.Join.ROUND
    }

    /** Basket weave: three bars to a square, across and down in turn. */
    fun weave() {
        val cell = s * 1.2f
        val bar = cell / 3
        val gap = bar * (0.08f + 0.5f * (1 - k))
        lattice(cell, cell) { x, y, i, j ->
            fill.ink(ink(i + j))
            for (q in 0 until 3) {
                if ((i + j) % 2 == 0) {
                    c.drawRect(x + gap / 2, y + q * bar + gap / 2, x + cell - gap / 2, y + (q + 1) * bar - gap / 2, fill)
                } else {
                    c.drawRect(x + q * bar + gap / 2, y + gap / 2, x + (q + 1) * bar - gap / 2, y + cell - gap / 2, fill)
                }
            }
        }
    }

    /**
     * Bauhaus tiles: each square a block of colour with a quarter circle, half
     * circle, circle or triangle on it in another. The background's colour is
     * one of the choices, so some shapes read as holes.
     */
    fun bauhaus() {
        val cell = s * 1.6f
        val choices = inks + d.colors.take(1)

        fun pick() = choices[rnd.nextInt(choices.size)]
        lattice(cell, cell) { x, y, _, _ ->
            val back = pick()
            var front = pick()
            if (front == back) front = choices[(choices.indexOf(back) + 1) % choices.size]
            if (rnd.nextFloat() < 0.3f + 0.7f * k) c.drawRect(x, y, x + cell, y + cell, fill.ink(back))
            fill.ink(front)
            c.save()
            c.clipRect(x, y, x + cell, y + cell)
            c.rotate(90f * rnd.nextInt(4), x + cell / 2, y + cell / 2)
            when (rnd.nextInt(5)) {
                0 -> c.drawCircle(x, y, cell, fill)
                1 -> c.drawCircle(x + cell / 2, y, cell / 2, fill)
                2 -> c.drawCircle(x + cell / 2, y + cell / 2, cell * 0.36f, fill)
                3 -> c.drawPath(poly(x, y, x + cell, y, x, y + cell), fill)
                else -> c.drawRect(x, y, x + cell / 2, y + cell, fill)
            }
            c.restore()
        }
    }

    /** Nested arches standing on the bottom edge, their tops near the point. */
    fun arches() {
        val n = max(4, inks.size)
        val outer = s * 8f
        val band = outer / (n + 1) * (0.5f + 0.5f * k)
        for (q in 0 until n) {
            val half = outer / 2 - q * band
            if (half <= 0) break
            val top = oy + q * band
            val path = Path()
            path.moveTo(ox - half, h + 1)
            path.lineTo(ox - half, top + half)
            path.arcTo(RectF(ox - half, top, ox + half, top + 2 * half), 180f, 180f)
            path.lineTo(ox + half, h + 1)
            path.close()
            c.drawPath(path, fill.ink(ink(q)))
        }
    }

    /** A few large, soft-edged organic shapes. */
    fun pebbles() {
        val noise = Noise(d.seed)
        val n = 3 + rnd.nextInt(4)
        repeat(n) { q ->
            val cx = rnd.nextFloat() * w
            val cy = rnd.nextFloat() * h
            val r = s * (1.5f + 3f * rnd.nextFloat()) * (0.5f + k)
            val pts = 24
            val xs = FloatArray(pts)
            val ys = FloatArray(pts)
            for (i in 0 until pts) {
                val a = 2 * PI * i / pts
                val rr = r * (1 + 0.35f * noise.at(cos(a).toFloat() * 1.2f + q * 7, sin(a).toFloat() * 1.2f + q * 3))
                xs[i] = cx + rr * cos(a).toFloat()
                ys[i] = cy + rr * sin(a).toFloat() * 0.85f
            }
            // Through the midpoints, with the points as control points: a closed curve with no corners.
            val path = Path()
            path.moveTo((xs[0] + xs[1]) / 2, (ys[0] + ys[1]) / 2)
            for (i in 1..pts) {
                val a = i % pts
                val b = (i + 1) % pts
                path.quadTo(xs[a], ys[a], (xs[a] + xs[b]) / 2, (ys[a] + ys[b]) / 2)
            }
            path.close()
            c.drawPath(path, fill.ink(ink(q)))
        }
    }

    /** Veins through stone: thin bright lines along a warped wave. Weight thickens them. */
    fun marble() {
        val noise = Noise(d.seed)
        val gw = max(8, (w / 2).toInt())
        val gh = max(8, (h / 2).toInt())
        val cw = w / gw
        val f = s * 4
        val sharp = 3f + 20f * (1 - k)
        val dst = Rect(0, 0, w.roundToInt(), h.roundToInt())
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        inks.forEachIndexed { q, col ->
            val freq = 1f + q * 0.7f
            val px =
                IntArray(gw * gh) { idx ->
                    val x = (idx % gw) * cw
                    val y = (idx / gw) * cw
                    val warp = noise.fbm(x / (f * 2.5f) + q * 5, y / (f * 2.5f), 3) * 3f
                    val v = abs(sin((x + y * 0.3f) / (f * 1.5f) * freq + warp))
                    withAlpha(col, (1 - v).pow(sharp) * (0.6f + 0.4f / (q + 1)))
                }
            val b = Bitmap.createBitmap(px, gw, gh, Bitmap.Config.ARGB_8888)
            c.drawBitmap(b, null, dst, paint)
            b.recycle()
        }
    }

    /** Lines stacked down the screen, each lifted by peaks near the middle, each hiding the ones behind it. */
    fun ridgelines() {
        val noise = Noise(d.seed)
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        val p = stroke(u * (1.5f + 5f * k))
        val gap = s * 0.5f
        val top = oy
        val n = ((h - top) / gap).toInt()
        val amp = s * 3
        for (i in 0..n) {
            val base = top + i * gap
            val path = Path()
            var x = -u * 4
            var first = true
            while (x < w + u * 8) {
                val env = exp(-((x - ox) / (w * 0.2f)).pow(2))
                val y = base - amp * env * max(0f, noise.fbm(x / (s * 1.6f), i * 0.37f, 3) + 0.25f)
                if (first) path.moveTo(x, y) else path.lineTo(x, y)
                first = false
                x += u * 4
            }
            val fillPath = Path(path)
            fillPath.lineTo(w + u * 8, h + 1)
            fillPath.lineTo(-u * 4, h + 1)
            fillPath.close()
            c.drawPath(fillPath, clear)
            c.drawPath(path, p.ink(ink(i)))
        }
    }

    /** Curtains of light hanging from wavy lines across the sky, streaked downward. */
    fun aurora() {
        val noise = Noise(d.seed)
        val gw = max(8, (w / 4).toInt())
        val gh = max(8, (h / 4).toInt())
        val cw = w / gw
        val dst = Rect(0, 0, w.roundToInt(), h.roundToInt())
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val tall = s * (2f + 4f * k)
        inks.forEachIndexed { q, col ->
            val base = oy + q * s * 1.2f
            val edge = FloatArray(gw) { i -> base + s * 2.5f * noise.fbm(i * cw / (w * 0.5f), q * 4.1f, 3) }
            val streak = FloatArray(gw) { i -> 0.55f + 0.45f * noise.at(i * cw / (s * 0.35f), q * 9.7f) }
            val px =
                IntArray(gw * gh) { idx ->
                    val i = idx % gw
                    val y = (idx / gw) * cw
                    val dy = y - edge[i]
                    // Bright along the lower edge, fading up into the curtain, sharp below it.
                    val a = if (dy < 0) exp(dy / tall) else exp(-(dy / (s * 0.5f)).pow(2))
                    withAlpha(col, a * streak[i] * 0.9f)
                }
            val b = Bitmap.createBitmap(px, gw, gh, Bitmap.Config.ARGB_8888)
            c.drawBitmap(b, null, dst, paint)
            b.recycle()
        }
    }

    /** Organic shapes where a noise field is high; with several inks, stacked like camouflage. Weight is how much they cover. */
    fun blobs() {
        val noise = Noise(d.seed)
        val gw = max(8, (w / 3).toInt())
        val gh = max(8, (h / 3).toInt())
        val cw = w / gw
        val f = s * 5
        val v = FloatArray(gw * gh) { noise.fbm((it % gw) * cw / f, (it / gw) * cw / f, 3) }
        val dst = Rect(0, 0, w.roundToInt(), h.roundToInt())
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val base = 0.3f - 0.6f * k
        inks.forEachIndexed { q, col ->
            val at = base + q * 0.14f
            // Each edge a pixel wide however steep the field is there, so it doesn't step when drawn larger.
            val px =
                IntArray(gw * gh) { idx ->
                    val e = max(abs(v[min(idx + 1, v.size - 1)] - v[idx]), abs(v[min(idx + gw, v.size - 1)] - v[idx])) * 0.7f + 1e-4f
                    withAlpha(col, smooth(at - e, at + e, v[idx]))
                }
            val b = Bitmap.createBitmap(px, gw, gh, Bitmap.Config.ARGB_8888)
            c.drawBitmap(b, null, dst, paint)
            b.recycle()
        }
    }

    // --- curves, fractals and spirographs (docs/plans/012_curves_spirographs.md)

    private val tilt = Math.toRadians(if (d.motif.turns) d.turn.toDouble() else 0.0)
    private val tiltCos = cos(tilt).toFloat()
    private val tiltSin = sin(tilt).toFloat()

    /** Whether ([x], [y]), as drawn before the canvas turns, lands on the screen or within [margin] of it. */
    fun seen(
        x: Float,
        y: Float,
        margin: Float,
    ): Boolean {
        val dx = x - ox
        val dy = y - oy
        val sx = ox + dx * tiltCos - dy * tiltSin
        val sy = oy + dx * tiltSin + dy * tiltCos
        return sx > -margin && sx < w + margin && sy > -margin && sy < h + margin
    }

    /** [a] blended [t] of the way to [b]. */
    fun blend(
        a: Int,
        b: Int,
        t: Float,
    ): Int {
        fun ch(sh: Int) = ((a shr sh and 0xFF) + ((b shr sh and 0xFF) - (a shr sh and 0xFF)) * t).roundToInt() shl sh
        return ch(24) or ch(16) or ch(8) or ch(0)
    }

    /** A colour [t] of the way round the inks, each blending into the next and the last back into the first. */
    fun along(t: Float): Int {
        if (inks.size == 1) return inks[0]
        val x = t.mod(1f) * inks.size
        val i = x.toInt()
        return blend(ink(i), ink(i + 1), x - i)
    }

    /**
     * One line through [p] (x, y pairs on the canvas), [width] wide, its
     * corners rounded by [round]. In one [color], or else changing through the
     * inks along the part of it that is on screen, so a line much larger
     * than the screen still shows every ink.
     */
    fun trail(
        p: FloatArray,
        width: Float,
        round: Float = 0f,
        color: Int? = null,
    ) {
        val margin = width + round
        val steps = p.size / 2 - 1
        val shown = BooleanArray(max(0, steps)) { seen(p[it * 2], p[it * 2 + 1], margin) || seen(p[it * 2 + 2], p[it * 2 + 3], margin) }
        val total = shown.count { it }
        if (total == 0) return
        // The stroke paint is shared: the corner effect comes off again at the end.
        val paint = stroke(width)
        paint.pathEffect = if (round > 0) CornerPathEffect(round) else null
        val chunks = if (color != null || inks.size == 1) 1 else min(total, 40 * inks.size)
        val path = Path()
        var open = false
        var chunk = 0
        var done = 0

        fun flush() {
            if (open) c.drawPath(path, paint.ink(color ?: along((chunk + 0.5f) / chunks)))
            path.reset()
            open = false
        }
        for (i in 0 until steps) {
            if (!shown[i]) {
                flush()
                continue
            }
            val q = done++ * chunks / total
            val x1 = p[i * 2 + 2]
            val y1 = p[i * 2 + 3]
            if (open && q != chunk) {
                // Change colour halfway along a step, where the line is straight, so no corner is cut.
                val mx = (p[i * 2] + x1) / 2
                val my = (p[i * 2 + 1] + y1) / 2
                path.lineTo(mx, my)
                flush()
                path.moveTo(mx, my)
                open = true
            } else if (!open) {
                path.moveTo(p[i * 2], p[i * 2 + 1])
                open = true
            }
            chunk = q
            path.lineTo(x1, y1)
        }
        flush()
        paint.pathEffect = null
    }

    /** Points in cells laid onto the canvas: a cell [cell] pixels wide, cell ([cx], [cy]) on the design's point. */
    fun place(
        p: FloatArray,
        cell: Float,
        cx: Float,
        cy: Float,
    ) = FloatArray(p.size) { if (it % 2 == 0) ox + (p[it] - cx) * cell else oy + (p[it] - cy) * cell }

    /** A space-filling curve at the order that covers the screen, its middle on the point, a step every half [s]. */
    fun curve(
        curve: Figures.Curve,
        round: Boolean,
    ) {
        val cell = s * 0.5f
        val need = reach * 2 / cell
        var order = 1
        var p = Figures.curve(curve, order)
        while (span(p) < need && p.size < 300_000) p = Figures.curve(curve, ++order)
        val (x0, y0, x1, y1) = box(p)
        trail(place(p, cell, (x0 + x1) / 2, (y0 + y1) / 2), cell * (0.06f + 0.6f * k), if (round) cell * 0.5f else 0f)
    }

    /** The box round x, y pairs [p]: left, top, right, bottom. */
    fun box(p: FloatArray): FloatArray {
        val b = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (i in p.indices step 2) {
            b[0] = min(b[0], p[i])
            b[1] = min(b[1], p[i + 1])
            b[2] = max(b[2], p[i])
            b[3] = max(b[3], p[i + 1])
        }
        return b
    }

    /** The narrower side of the box round [p]. */
    fun span(p: FloatArray) = box(p).let { min(it[2] - it[0], it[3] - it[1]) }

    /** Four dragon curves out from the point, a quarter turn apart, one ink each (or one ink, every other fainter): together they fill the plane. */
    fun dragons() {
        val cell = s
        var order = 1
        var p = Figures.curve(Figures.Curve.DRAGON, order)
        while (span(p) < reach * 4 / cell && p.size < 400_000) p = Figures.curve(Figures.Curve.DRAGON, ++order)
        for (q in 0 until 4) {
            val a = q * PI / 2
            val ca = cos(a).toFloat()
            val sa = sin(a).toFloat()
            val turned = FloatArray(p.size) { if (it % 2 == 0) p[it] * ca - p[it + 1] * sa else p[it - 1] * sa + p[it] * ca }
            val col = if (inks.size == 1) withAlpha(ink(0), if (q % 2 == 0) 1f else 0.5f) else ink(q)
            trail(place(turned, cell, 0f, 0f), cell * (0.05f + 0.45f * k), cell * 0.35f, col)
        }
    }

    /** One closed line winding at random through every point of a grid, its corners rounded. */
    fun meander() {
        val cell = s * 0.5f
        val n = (reach / cell).toInt() + 1
        val p = Figures.meander(n, n, d.seed)
        trail(place(p, cell, n - 0.5f, n - 0.5f), cell * (0.08f + 0.55f * k), cell * 0.5f)
    }

    /** A circle as a ring inside its edge, [gap] in from it: thicker with Weight, a disc at full. */
    fun ring(
        x: Float,
        y: Float,
        r: Float,
        color: Int,
        gap: Float,
    ) {
        val rr = r - gap
        if (rr < u * 0.5f) return
        val t = rr * (0.05f + 0.95f * k * k)
        if (t > rr * 0.9f) {
            c.drawCircle(x, y, rr, fill.ink(color))
        } else {
            c.drawCircle(x, y, rr - t / 2, stroke(t).ink(color))
        }
    }

    /** An Apollonian gasket round the point: circles in the gaps between circles, inked by how deep they are. */
    fun apollonian() {
        val big = s * 6
        val split = listOf(0.5, 0.4, 0.3, 0.45, 0.35, 0.25)[d.seed.mod(6)]
        val cs = Figures.apollonian(split, (u * 2 / big).toDouble())
        val gap = u * 0.75f + big * 0.004f
        val edge = u + big * 0.03f * k
        c.drawCircle(ox, oy, big + gap + edge / 2, stroke(edge).ink(ink(0)))
        for (cc in cs) {
            ring(
                ox + cc.x.toFloat() * big,
                oy + cc.y.toFloat() * big,
                cc.r.toFloat() * big,
                ink(cc.depth + 1),
                min(gap, cc.r.toFloat() * big * 0.15f),
            )
        }
    }

    /** The holes of a Sierpiński carpet, the middle ninth of every square at every size, the largest on the point. */
    fun carpet() {
        val fit = 0.72f + 0.28f * k
        var hole = s / 3
        var level = 0
        // Up to a hole half the screen wide: one larger would only be a block of colour.
        while (hole < w * 0.5f) {
            val period = hole * 3
            val n = (reach / period).toInt() + 1
            val half = hole * fit / 2
            fill.ink(ink(level))
            for (j in -n..n) {
                for (i in -n..n) {
                    val x = ox + i * period
                    val y = oy + j * period
                    if (seen(x, y, hole)) c.drawRect(x - half, y - half, x + half, y + half, fill)
                }
            }
            hole *= 3
            level++
        }
    }

    /** A Penrose tiling of fat and thin rhombs, never repeating; Weight closes the gaps between them. */
    fun penrose() {
        val edge = max(s * 0.7f, u * 8)
        val tiles = Figures.penrose(d.seed, (reach / edge).toDouble())
        val edges = Path()
        for (t in tiles) {
            val p = FloatArray(8) { (if (it % 2 == 0) ox else oy) + t.p[it].toFloat() * edge }
            if (!seen((p[0] + p[4]) / 2, (p[1] + p[5]) / 2, edge * 2)) continue
            val shape = poly(*p)
            c.drawPath(
                shape,
                fill.ink(
                    ink(
                        if (inks.size < 3) {
                            if (t.thick) {
                                0
                            } else {
                                1
                            }
                        } else {
                            t.a + t.b
                        },
                    ),
                ),
            )
            edges.addPath(shape)
        }
        // The gaps cut through the layer, so the background shows in them.
        val cut = stroke(u * 1.5f + edge * 0.14f * (1 - k))
        cut.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        c.drawPath(edges, cut)
        cut.xfermode = null
    }

    /** Circles packed close without touching, large and small. */
    fun packing() {
        val gap = u * 2 + s * 0.06f
        val cs = Figures.packing(w.toDouble(), h.toDouble(), (s * 1.2f).toDouble(), max(u * 3, s * 0.05f).toDouble(), gap.toDouble(), d.seed)
        for (cc in cs) ring(cc.x.toFloat(), cc.y.toFloat(), cc.r.toFloat(), anyInk(), 0f)
    }

    /** The screen cut in two again and again at random, Mondrian-style; some blocks inked, the rest left empty. */
    fun blocks() {
        val gap = u * 2 + s * 0.2f * (1 - k)

        fun cut(
            x0: Float,
            y0: Float,
            x1: Float,
            y1: Float,
        ) {
            val bw = x1 - x0
            val bh = y1 - y0
            val big = max(bw, bh)
            if (big < s * 1.2f || (big < s * 6 && rnd.nextFloat() < 0.35f)) {
                if (rnd.nextFloat() < 0.7f) c.drawRoundRect(x0 + gap / 2, y0 + gap / 2, x1 - gap / 2, y1 - gap / 2, gap / 2, gap / 2, fill.ink(anyInk()))
                return
            }
            val t = 0.25f + 0.5f * rnd.nextFloat()
            if (bw > bh) {
                cut(x0, y0, x0 + bw * t, y1)
                cut(x0 + bw * t, y0, x1, y1)
            } else {
                cut(x0, y0, x1, y0 + bh * t)
                cut(x0, y0 + bh * t, x1, y1)
            }
        }
        cut(gap / 2, gap / 2, w - gap / 2, h - gap / 2)
    }

    /**
     * Spirograph rings and wheels (tooth counts) that close in 5 to 40 petals,
     * after 4 to 20 laps: fewer laps leave it sparse. [outside]: wheels rolled round another wheel, at most
     * seven times smaller, so its loops are petals rather than a fringe.
     */
    fun gears(outside: Boolean): List<Pair<Int, Int>> {
        val wheels = listOf(24, 30, 32, 36, 40, 42, 45, 48, 52, 56, 60, 63, 64, 72, 75, 80, 84)
        val rings = if (outside) wheels else listOf(96, 105, 144, 150)
        return rings.flatMap { ring -> wheels.map { ring to it } }.filter { (ring, wheel) ->
            val g = gcd(ring, wheel)
            ring / g in 5..40 && wheel / g in (if (outside) 2 else 4)..20 && (!outside || (ring > wheel && ring <= wheel * 7))
        }
    }

    fun gcd(
        a: Int,
        b: Int,
    ): Int = if (b == 0) a else gcd(b, a % b)

    /**
     * A wheel of [wheel] teeth rolling round inside a ring of [ring] (or round
     * outside it, when [outside]), the pen [pen] of the wheel's radius from its
     * middle: points fitted into radius [size] round ([x], [y]), turned [turn].
     */
    fun trochoid(
        ring: Int,
        wheel: Int,
        pen: Float,
        outside: Boolean,
        x: Float,
        y: Float,
        size: Float,
        turn: Double,
    ): FloatArray {
        val laps = wheel / gcd(ring, wheel)
        val big = ring.toDouble()
        val r = wheel.toDouble()
        val dd = r * pen
        val arm = if (outside) big + r else big - r
        val scale = size / (arm + dd)
        val ratio = arm / r
        val n = (laps * max(400, ring / gcd(ring, wheel) * 24)).coerceAtMost(40_000)
        // The wheel's middle goes round at the arm; the pen round the wheel's middle, backwards inside the ring.
        val pen = if (outside) -dd else dd
        return FloatArray(n * 2 + 2) {
            val t = 2 * PI * laps * (it / 2) / n
            val a = turn + t
            val b = turn + if (outside) ratio * t else -ratio * t
            if (it % 2 == 0) x + (scale * (arm * cos(a) + pen * cos(b))).toFloat() else y + (scale * (arm * sin(a) + pen * sin(b))).toFloat()
        }
    }

    /** One spirograph on the point, drawn once per ink, each a little turned and its pen a little moved, so the colours weave. */
    fun spirograph(outside: Boolean) {
        val gears = gears(outside)
        // Neighbouring seeds pick gears far apart in the list, which differ more.
        val (ring, wheel) = gears[(d.seed * 37).mod(gears.size)]
        val petals = ring / gcd(ring, wheel)
        val pens = if (outside) listOf(0.8f, 1.2f, 1.6f, 2f) else listOf(0.5f, 0.65f, 0.8f, 0.9f, 1f)
        val pen = pens[(d.seed * 7).mod(pens.size)]
        for (q in inks.indices) {
            val p = trochoid(ring, wheel, pen * (1 - 0.06f * q), outside, ox, oy, s * 5, 2 * PI * q / (petals * inks.size))
            trail(p, u * (1f + 6 * k), color = ink(q))
        }
    }

    /** Small spirographs over the screen, each its own. */
    fun rosettes() {
        val spiros = gears(false)
        val loops = gears(true)
        lattice(s, s * 0.866f, stagger = true) { x, y, _, _ ->
            if (!seen(x, y, s)) return@lattice
            val outside = rnd.nextInt(3) == 0
            val gears = if (outside) loops else spiros
            val (ring, wheel) = gears[rnd.nextInt(gears.size)]
            val pen = if (outside) 0.8f + rnd.nextFloat() else 0.5f + 0.5f * rnd.nextFloat()
            val p = trochoid(ring, wheel, pen, outside, x, y, s * 0.46f, rnd.nextDouble() * 2 * PI)
            trail(p, u * (0.6f + 3 * k), color = anyInk())
        }
    }

    /** A banknote's rosette: bands of waves, each band many waves a little out of step, so they cross into a lattice. */
    fun guilloche() {
        val r = Random(d.seed)
        val size = s * 5
        val bands = 2 + r.nextInt(3)
        val p = stroke(u * (0.6f + 3 * k))
        for (b in 0 until bands) {
            val mid = size * (0.25f + 0.75f * (b + 0.5f) / bands)
            val amp = size * (0.35f / bands) * (0.6f + 0.4f * r.nextFloat())
            val lobes = listOf(6, 8, 9, 10, 12, 15, 16, 18, 20, 24)[r.nextInt(10)]
            val twist = 1 + r.nextInt(3)
            val copies = 16 + r.nextInt(4) * 6
            p.ink(ink(b))
            for (i in 0 until copies) {
                val phase = 2 * PI * i / copies
                val path = Path()
                val n = lobes * 48
                for (j in 0..n) {
                    val a = 2 * PI * j / n
                    val rho = mid + amp * (0.6 * sin(lobes * a + phase) + 0.4 * sin(lobes * twist * a - phase * twist)).toFloat()
                    val px = ox + rho * cos(a).toFloat()
                    val py = oy + rho * sin(a).toFloat()
                    if (j == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                c.drawPath(path, p)
            }
        }
    }

    /** The corners of a regular polygon (or star, stepping [step] corners round) of radius [r] round ([x], [y]). */
    fun corners(
        sides: Int,
        step: Int,
        r: Float,
        x: Float,
        y: Float,
        turn: Double,
    ) = FloatArray(sides * 2) {
        val a = turn + 2 * PI * (it / 2) * step / sides
        if (it % 2 == 0) x + r * cos(a).toFloat() else y + r * sin(a).toFloat()
    }

    /** Each corner moved [t] of the way to the next ([flip]: the one before), which turns the shape a little and shrinks it. */
    fun twist(
        p: FloatArray,
        t: Float,
        flip: Boolean,
    ): FloatArray {
        val n = p.size / 2
        return FloatArray(p.size) {
            val i = it / 2
            val j = (if (flip) i - 1 else i + 1).mod(n) * 2 + it % 2
            p[it] + (p[j] - p[it]) * t
        }
    }

    /** A polygon or star drawn again and again, each time a little turned and smaller: its corners trace spiral arms. */
    fun whirl() {
        val (sides, step) = listOf(3 to 1, 4 to 1, 5 to 1, 6 to 1, 8 to 1, 5 to 2, 7 to 2, 7 to 3, 8 to 3)[d.seed.mod(9)]
        val t = listOf(0.03f, 0.05f, 0.08f)[(d.seed / 9).mod(3)]
        var p = corners(sides, step, s * 5, ox, oy, -PI / 2)
        val shapes = mutableListOf<FloatArray>()
        while (shapes.size < 400 && span(p) > u * 4) {
            shapes += p
            p = twist(p, t, flip = false)
        }
        val pen = stroke(u * (0.6f + 3 * k))
        shapes.forEachIndexed { i, q -> c.drawPath(poly(*q), pen.ink(along(i.toFloat() / shapes.size * 0.999f))) }
    }

    /** Squares across the screen, each whirled in, the next one the other way, so their spirals meet at the edges. */
    fun whirls() {
        val t = listOf(0.08f, 0.1f, 0.12f, 0.15f)[d.seed.mod(4)]
        val side = s * 2
        val half = side / 2
        val depth = 60
        val paths = List(depth) { Path() }
        lattice(side, side) { x, y, i, j ->
            if (!seen(x, y, side)) return@lattice
            var p = floatArrayOf(x - half, y - half, x + half, y - half, x + half, y + half, x - half, y + half)
            for (q in 0 until depth) {
                if (span(p) < u * 3) break
                paths[q].addPath(poly(*p))
                p = twist(p, t, flip = (i + j) % 2 != 0)
            }
        }
        val pen = stroke(u * (0.6f + 2.5f * k))
        paths.forEachIndexed { q, path -> c.drawPath(path, pen.ink(along(q.toFloat() / depth))) }
    }

    /**
     * A harmonograph's trace: a pendulum swinging each way, in a simple ratio
     * but a little out of tune, so the figure turns as it dies away; and a
     * third that circles, which winds it into loops.
     */
    fun harmonograph() {
        val r = Random(d.seed)
        val (a, b) = listOf(2 to 3, 1 to 2, 3 to 4, 1 to 1, 3 to 5, 2 to 5, 1 to 3)[d.seed.mod(7)]
        val fx = a + 0.004 + r.nextDouble() * 0.01
        val fy = b.toDouble()
        val fr = (1 + r.nextInt(3)) * (if (r.nextBoolean()) 1 else -1) + 0.003
        val px = r.nextDouble() * 2 * PI
        val swing = 0.25 + 0.3 * r.nextDouble()
        val damp = 0.004 + r.nextDouble() * 0.003
        // Stopped while still a fifth of its size: smaller, the lines only crowd into a blot.
        val end = 1.6 / damp
        val n = (end * 30).toInt()
        val size = s * 4.5f / (1 + swing).toFloat()
        val p =
            FloatArray(n * 2) {
                val t = end * (it / 2) / n
                val fade = exp(-damp * t)
                val v = if (it % 2 == 0) sin(fx * t + px) + swing * cos(fr * t) else sin(fy * t) + swing * sin(fr * t)
                (if (it % 2 == 0) ox else oy) + (size * v * fade).toFloat()
            }
        trail(p, u * (0.7f + 4 * k))
    }

    // --- plan 014: star tiles, asanoha, houndstooth, Truchet, circuit, soft shapes, op art

    /** Islamic stars and rosettes over a tiling (Figures.hankin): the seed picks the tiling and how sharp the stars are. */
    fun starTiles() {
        val tiling = Figures.Tiling.entries[(d.seed - 1).mod(3)]
        val contact = listOf(45.0, 54.0, 60.0, 67.5, 72.0)[((d.seed - 1) / 3).mod(5)]
        val edge =
            s *
                when (tiling) {
                    Figures.Tiling.T488 -> 0.55f
                    Figures.Tiling.T666 -> 0.7f
                    Figures.Tiling.T31212 -> 0.42f
                }
        val polys =
            Figures.tiling(tiling, (reach / edge + 3).toDouble()).filter { p ->
                seen(ox + p[0].toFloat() * edge, oy + p[1].toFloat() * edge, edge * 4)
            }
        // Each kind of polygon in its own ink: the rosettes in one, the stars between them in the next.
        val sides = polys.map { it.size / 2 }.distinct().sortedDescending()
        val p = stroke(edge * (0.03f + 0.2f * k))
        for ((q, n) in sides.withIndex()) {
            val seg = Figures.hankin(polys.filter { it.size / 2 == n }, Math.toRadians(contact))
            val pts = FloatArray(seg.size) { (if (it % 2 == 0) ox else oy) + seg[it].toFloat() * edge }
            c.drawLines(pts, p.ink(ink(q)))
        }
    }

    /** Asanoha, the hemp leaf: a grid of triangles, each joined from its middle to its corners, so six-pointed leaves meet at every corner. */
    fun asanoha() {
        val a = s * 1.2f
        val th = a * 0.866f
        val ny = (reach / th).toInt() + 1
        val nx = (reach / (a / 2)).toInt() + 2
        val edges = Floats()
        val spokes = Floats()
        for (j in -ny..ny) {
            val y = oy + j * th
            for (i in -nx..nx) {
                val x = ox + i * a / 2
                if (!seen(x + a / 2, y + th / 2, a)) continue
                val up = (i + j).mod(2) == 0
                val px = floatArrayOf(x, x + a / 2, x + a)
                val py = if (up) floatArrayOf(y + th, y, y + th) else floatArrayOf(y, y + th, y)
                val mx = x + a / 2
                val my = if (up) y + th * 2 / 3 else y + th / 3
                for (q in 0 until 3) {
                    spokes.add(mx, my)
                    spokes.add(px[q], py[q])
                }
                // Each edge once: the up triangles draw all three, the down ones none.
                if (up) {
                    for (q in 0 until 3) {
                        edges.add(px[q], py[q])
                        edges.add(px[(q + 1) % 3], py[(q + 1) % 3])
                    }
                }
            }
        }
        val width = a * (0.012f + 0.08f * k)
        c.drawLines(edges.a, 0, edges.n, stroke(width).ink(ink(0)))
        c.drawLines(spokes.a, 0, spokes.n, stroke(width * 0.8f).ink(ink(1)))
    }

    /**
     * Houndstooth, as it is woven: four dark threads then four light, both
     * ways, in a 2/2 twill. Where dark crosses dark it is solid, light on
     * light empty, and where they cross each other the twill shows as
     * diagonal bands, drawn here as straight ones. Weight widens the bands.
     */
    fun houndstooth() {
        val q = s * 0.25f
        val band = 1 + 2 * k

        // Bands across the quarter at (x0, y0), centred where x + y = mid (mod 4), in threads.
        fun bands(
            x0: Float,
            y0: Float,
            mid: Float,
        ): Path {
            val strips = Path()
            var lo = x0 + y0 - 8 + (mid - band / 2 - (x0 + y0)).mod(4f)
            while (lo < x0 + y0 + 8) {
                val ya = y0 - 1
                val yb = y0 + 5
                strips.addPath(poly(lo - ya, ya, lo + band - ya, ya, lo + band - yb, yb, lo - yb, yb))
                lo += 4
            }
            strips.op(Path().apply { addRect(x0, y0, x0 + 4, y0 + 4, Path.Direction.CW) }, Path.Op.INTERSECT)
            return strips
        }
        val tile = Path()
        tile.addRect(0f, 0f, 4f, 4f, Path.Direction.CW)
        tile.op(bands(4f, 0f, 3.5f), Path.Op.UNION)
        tile.op(bands(0f, 4f, 1.5f), Path.Op.UNION)
        tile.transform(Matrix().apply { setScale(q, q) })
        // One path for every tile, so where they meet no seam shows.
        val all = Path()
        lattice(q * 8, q * 8) { x, y, _, _ -> if (seen(x + q * 4, y + q * 4, q * 8)) all.addPath(tile, x, y) }
        c.drawPath(all, fill.ink(ink(0)))
    }

    /**
     * Christopher Carlson's multi-scale Truchet tiles: arcs a third of a tile
     * wide, tiles split into four smaller ones at random, each size in the
     * other's colours. Every tile has "wings", discs a third of its size on its
     * corners, so where a large and a small tile meet, the lines still join.
     * Weight is how often a tile splits.
     */
    fun multiTruchet() {
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        val col = ink(0)
        val split = 0.08f + 0.4f * k
        var size = s * 2
        var tiles = mutableListOf<Pair<Float, Float>>()
        lattice(size, size) { x, y, _, _ -> if (seen(x + size / 2, y + size / 2, size)) tiles += x to y }
        for (depth in 0 until 3) {
            val next = mutableListOf<Pair<Float, Float>>()
            val ink = Paint(fill).ink(col)
            val (fore, back) = if (depth % 2 == 0) ink to clear else clear to ink
            for ((x, y) in tiles) {
                if (depth < 2 && rnd.nextFloat() < split) {
                    val half = size / 2
                    next += listOf(x to y, x + half to y, x to y + half, x + half to y + half)
                    continue
                }
                c.drawRect(x, y, x + size, y + size, back)
                val arc =
                    Paint(fore).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = size / 3
                    }
                val r = size / 2
                if (rnd.nextBoolean()) {
                    c.drawArc(x - r, y - r, x + r, y + r, 0f, 90f, false, arc)
                    c.drawArc(x + size - r, y + size - r, x + size + r, y + size + r, 180f, 90f, false, arc)
                } else {
                    c.drawArc(x + size - r, y - r, x + size + r, y + r, 90f, 90f, false, arc)
                    c.drawArc(x - r, y + size - r, x + r, y + size + r, 270f, 90f, false, arc)
                }
                for ((cx, cy) in listOf(x to y, x + size to y, x to y + size, x + size to y + size)) c.drawCircle(cx, cy, size / 6, back)
            }
            tiles = next
            size /= 2
        }
    }

    /**
     * A circuit board: traces that run on, bend at 45° and end in pads
     * (Figures.circuit), on a grid round the point. Weight is how heavy the
     * traces are; the second ink, if any, colours the pads.
     */
    fun circuit() {
        val g = s * 0.5f
        val n = min(600, (reach * 2 / g).toInt() + 2)
        val grid = Figures.circuit(n, n, 0.12 + 0.3 * k, d.seed)
        val x0 = ox - n / 2 * g
        val y0 = oy - n / 2 * g
        val tw = g * (0.07f + 0.12f * k)
        val lines = Floats()
        val pads = mutableListOf<Float>()
        val joins = mutableListOf<Float>()
        val half = g / 2
        for (j in 0 until n) {
            for (i in 0 until n) {
                val t = grid[j * n + i]
                if (t == 0) continue
                val cx = x0 + i * g + half
                val cy = y0 + j * g + half
                if (!seen(cx, cy, g)) continue
                val sides = listOf(Figures.UP, Figures.RIGHT, Figures.DOWN, Figures.LEFT).filter { t and it != 0 }
                val mx =
                    sides.map {
                        cx +
                            if (it == Figures.RIGHT) {
                                half
                            } else if (it == Figures.LEFT) {
                                -half
                            } else {
                                0f
                            }
                    }
                val my =
                    sides.map {
                        cy +
                            if (it == Figures.DOWN) {
                                half
                            } else if (it == Figures.UP) {
                                -half
                            } else {
                                0f
                            }
                    }
                when (sides.size) {
                    1 -> {
                        lines.add(mx[0], my[0])
                        lines.add(cx, cy)
                        pads += cx
                        pads += cy
                    }

                    2 -> {
                        // Straight through, or a bend: the 45° line from one side's middle to the other's.
                        lines.add(mx[0], my[0])
                        lines.add(mx[1], my[1])
                    }

                    else -> {
                        for (q in sides.indices) {
                            lines.add(mx[q], my[q])
                            lines.add(cx, cy)
                        }
                        joins += cx
                        joins += cy
                    }
                }
            }
        }
        c.drawLines(lines.a, 0, lines.n, stroke(tw).ink(ink(0)))
        val padInk = fill.ink(ink(1))
        for (q in joins.indices step 2) c.drawRect(joins[q] - tw * 1.6f, joins[q + 1] - tw * 1.6f, joins[q] + tw * 1.6f, joins[q + 1] + tw * 1.6f, padInk)
        for (q in pads.indices step 2) c.drawCircle(pads[q], pads[q + 1], tw * 1.9f, padInk)
        // Vias: each pad drilled through.
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        for (q in pads.indices step 2) c.drawCircle(pads[q], pads[q + 1], tw * 0.8f, clear)
    }

    /** A soft shape round ([cx], [cy]) reaching [r]: r(θ) = R(1 + a cos nθ), [n] lobes [a] deep, turned [turn] radians. */
    fun soft(
        cx: Float,
        cy: Float,
        r: Float,
        n: Int,
        a: Float,
        turn: Float,
    ) = Path().apply {
        val big = r / (1 + a)
        val steps = 24 * n
        for (q in 0..steps) {
            val t = 2 * PI.toFloat() * q / steps
            val rr = big * (1 + a * cos(n * t))
            val x = cx + rr * cos(t + turn)
            val y = cy + rr * sin(t + turn)
            if (q == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /**
     * Rounded shapes like stickers: cookies, clovers, flowers and bursts.
     * Mostly scattered close without touching; one seed in four, a single
     * large shape at the point with echoes round it. Weight packs them closer.
     */
    fun softShapes() {
        // Lobes and how deep they go: cookie, clover, flower, burst, gem, scallop.
        val kinds = listOf(9 to 0.07f, 4 to 0.24f, 6 to 0.17f, 12 to 0.06f, 5 to 0.05f, 3 to 0.14f)
        if (d.seed % 4 == 0) {
            val (n, a) = kinds[rnd.nextInt(kinds.size)]
            val r = s * 2.4f
            val turn = rnd.nextFloat() * 2 * PI.toFloat()
            val p = stroke(r * (0.015f + 0.06f * k))
            for (q in 6 downTo 1) c.drawPath(soft(ox, oy, r * (1 + q * 0.32f), n, a, turn), p.ink(ink(q)))
            c.drawPath(soft(ox, oy, r, n, a, turn), fill.ink(ink(0)))
            return
        }
        val gap = s * (0.45f - 0.38f * k)
        val cs = Figures.packing(w.toDouble(), h.toDouble(), (s * 1.3f).toDouble(), (s * 0.3f).toDouble(), gap.toDouble(), d.seed)
        for (cc in cs) {
            val (n, a) = kinds[rnd.nextInt(kinds.size)]
            val path = soft(cc.x.toFloat(), cc.y.toFloat(), cc.r.toFloat(), n, a, rnd.nextFloat() * 2 * PI.toFloat())
            if (rnd.nextInt(5) == 0) c.drawPath(path, stroke(cc.r.toFloat() * 0.12f).ink(anyInk())) else c.drawPath(path, fill.ink(anyInk()))
        }
    }

    /**
     * Op art after Vasarely: checks seen through a lens round the point, so
     * the middle swells like a sphere and its rim is squeezed. Weight is how
     * much it swells.
     */
    fun bulge() {
        val cell = s * 0.5f
        val lens = w * 0.42f
        val swell = 0.3f + 0.65f * k

        // A point moved out from the point, the most near the middle, not at all past the rim.
        fun warp(
            x: Float,
            y: Float,
            out: FloatArray,
            at: Int,
        ) {
            val dx = x - ox
            val dy = y - oy
            val dd = hypot(dx, dy) / lens
            val f = if (dd >= 1f) 1f else 1f + swell * (1 - dd)
            out[at] = ox + dx * f
            out[at + 1] = oy + dy * f
        }
        val path = Path()
        val m = 6
        val edge = FloatArray(m * 8)
        val n = (reach / cell).toInt() + 2
        for (j in -n..n) {
            for (i in -n..n) {
                if ((i + j).mod(2) != 0) continue
                val x = ox + i * cell
                val y = oy + j * cell
                if (!seen(x, y, cell * 2)) continue
                if (hypot(x - ox, y - oy) > lens + cell * 2) {
                    path.addRect(x, y, x + cell, y + cell, Path.Direction.CW)
                    continue
                }
                // Inside the lens the sides bend: each is cut in [m] steps.
                for (q in 0 until m) {
                    val t = q.toFloat() / m * cell
                    warp(x + t, y, edge, q * 2)
                    warp(x + cell, y + t, edge, (m + q) * 2)
                    warp(x + cell - t, y + cell, edge, (2 * m + q) * 2)
                    warp(x, y + cell - t, edge, (3 * m + q) * 2)
                }
                path.addPath(poly(*edge))
            }
        }
        c.drawPath(path, fill.ink(ink(0)))
    }

    /**
     * Chladni figures: where sand gathers on a square plate ringing at one of
     * its notes, the lines where cos(nπx)cos(mπy) ± cos(mπx)cos(nπy) is 0.
     * The seed picks the note. Size is the plate; it repeats past its edges.
     */
    fun chladni() {
        val n = 3 + rnd.nextInt(5)
        val m = n + 1 + rnd.nextInt(5)
        val sign = if (rnd.nextBoolean()) 1f else -1f
        val plate = s * 7
        val g = max(2f, w / 120f)
        val gx = (w / g).toInt() + 2
        val gy = (h / g).toInt() + 2
        val pi = PI.toFloat()
        val v =
            FloatArray(gx * gy) {
                val x = ((it % gx) * g - ox) / plate + 0.5f
                val y = ((it / gx) * g - oy) / plate + 0.5f
                cos(n * pi * x) * cos(m * pi * y) + sign * cos(m * pi * x) * cos(n * pi * y)
            }
        val segs = Floats()
        for (j in 0 until gy - 1) {
            for (i in 0 until gx - 1) march(v[j * gx + i], v[j * gx + i + 1], v[(j + 1) * gx + i + 1], v[(j + 1) * gx + i], 0f, i * g, j * g, g, segs)
        }
        c.drawLines(segs.a, 0, segs.n, stroke(u * (1.5f + 12 * k)).ink(ink(0)))
    }

    /**
     * Ordered dithering, the 1-bit look: the background's light and dark
     * redrawn in chunky pixels of ink through a Bayer matrix. Over one plain
     * colour it fades out from the point instead. With more inks, each is a
     * step darker or lighter. Weight is how much is inked.
     */
    fun dither() {
        val px = max(u * 4, s * 0.3f)
        val gw = (w / px).toInt() + 1
        val gh = (h / px).toInt() + 1
        val lum = FloatArray(gw * gh)
        for (j in 0 until gh) {
            for (i in 0 until gw) {
                val col = bg.getPixel(((i + 0.5f) * px).toInt().coerceIn(0, bg.width - 1), ((j + 0.5f) * px).toInt().coerceIn(0, bg.height - 1))
                lum[j * gw + i] = (0.2126f * Color.red(col) + 0.7152f * Color.green(col) + 0.0722f * Color.blue(col)) / 255
            }
        }
        val lo = lum.min()
        val hi = lum.max()
        val far = Painter.farthest(ox, oy, w, h)
        val levels = inks.size
        val pixels = IntArray(gw * gh)
        for (j in 0 until gh) {
            for (i in 0 until gw) {
                val tone =
                    if (hi - lo < 0.06f) {
                        1 - hypot((i + 0.5f) * px - ox, (j + 0.5f) * px - oy) / far
                    } else {
                        (lum[j * gw + i] - lo) / (hi - lo)
                    }
                val v = ((tone + (k - 0.5f) * 1.2f).coerceIn(0f, 1f)) * levels
                var level = v.toInt()
                if (v - level > bayer(i, j)) level++
                if (level > 0) pixels[j * gw + i] = ink(levels - level.coerceAtMost(levels))
            }
        }
        val small = Bitmap.createBitmap(pixels, gw, gh, Bitmap.Config.ARGB_8888)
        c.drawBitmap(small, null, RectF(0f, 0f, gw * px, gh * px), Paint())
        small.recycle()
    }

    /** The 8 by 8 Bayer threshold at ([i], [j]), from 0 to just under 1. */
    fun bayer(
        i: Int,
        j: Int,
    ): Float {
        var v = 0
        for (bit in 0 until 3) v = (v shl 2) or (((i xor j) shr bit and 1) shl 1) or (i shr bit and 1)
        return (v + 0.5f) / 64
    }

    fun smooth(
        e0: Float,
        e1: Float,
        x: Float,
    ): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    fun withAlpha(
        col: Int,
        a: Float,
    ) = (col and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * (col ushr 24)).roundToInt() shl 24)
}

/** Perlin's improved gradient noise in two dimensions, about -1 to 1, the same for the same seed. */
private class Noise(
    seed: Int,
) {
    private val p = IntArray(512)

    init {
        val perm = (0 until 256).shuffled(Random(seed))
        for (i in 0 until 512) p[i] = perm[i and 255]
    }

    fun at(
        x: Float,
        y: Float,
    ): Float {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        val xf = x - xi
        val yf = y - yi
        val u = fade(xf)
        val v = fade(yf)
        val x0 = xi and 255
        val y0 = yi and 255
        val aa = p[p[x0] + y0]
        val ab = p[p[x0] + y0 + 1]
        val ba = p[p[x0 + 1] + y0]
        val bb = p[p[x0 + 1] + y0 + 1]
        val top = lerp(grad(aa, xf, yf), grad(ba, xf - 1, yf), u)
        val bottom = lerp(grad(ab, xf, yf - 1), grad(bb, xf - 1, yf - 1), u)
        return lerp(top, bottom, v)
    }

    /** Several octaves, each half as strong and twice as fine. */
    fun fbm(
        x: Float,
        y: Float,
        octaves: Int,
    ): Float {
        var sum = 0f
        var amp = 1f
        var f = 1f
        var norm = 0f
        repeat(octaves) {
            sum += amp * at(x * f + it * 17.3f, y * f + it * 9.1f)
            norm += amp
            amp *= 0.5f
            f *= 2f
        }
        return sum / norm * 1.4f
    }

    private fun fade(t: Float) = t * t * t * (t * (t * 6 - 15) + 10)

    private fun lerp(
        a: Float,
        b: Float,
        t: Float,
    ) = a + (b - a) * t

    private fun grad(
        hash: Int,
        x: Float,
        y: Float,
    ) = when (hash and 7) {
        0 -> x + y
        1 -> -x + y
        2 -> x - y
        3 -> -x - y
        4 -> x
        5 -> -x
        6 -> y
        else -> -y
    }
}
