package io.github.nitrean.stitchyaid.core.pdf

import io.github.nitrean.stitchyaid.core.model.PartialKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One part stitch read from a chart page, in page squares. */
class PiecePart(val x: Int, val y: Int, val kind: PartialKind, val id: String)

/** One backstitch line, in page squares (halves allowed), with its colour. */
class PieceLine(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val rgb: Int)

/**
 * What one chart page holds: a grid of squares, each naming its thread by an id
 * ("g:" + glyph for a symbol, "c:" + colour for a plain coloured square), plus part
 * stitches, backstitch, the row and column numbers printed round it, and checks.
 */
class PagePiece(
    val page: Int,
    val grid: ChartGrid,
    val cols: Int,
    val rows: Int,
    val ids: Array<String?>,
    val parts: List<PiecePart>,
    val lines: List<PieceLine>,
    /** Square colour seen under each symbol, to cross-check symbols against colours. */
    val colourOf: Map<String, Int>,
    /** Column and row of this page's first square in the whole chart, from the printed numbers; null when not printed. */
    val colOffset: Int?,
    val rowOffset: Int?,
    /** Squares where the symbol and the square colour disagree with the rest of that symbol. */
    val mismatches: Int,
) {
    val stitched: Int get() = ids.count { it != null }
}

/** Rebuilds one chart page from its drawing. */
object PageReader {
    private const val S = 4 // samples per square side

    fun read(page: VectorPage, grid: ChartGrid): PagePiece {
        val cols = grid.cols; val rows = grid.rows
        val px = grid.pitchX; val py = grid.pitchY
        val gridArea = (cols * px) * (rows * py)

        // Small shapes wholly inside one square are symbols drawn as shapes, not colour.
        val pathSig = HashMap<Int, StringBuilder>()
        fun insideOneSquare(l: Float, t: Float, r: Float, b: Float): Int? {
            val c = grid.col((l + r) / 2); val rr = grid.row((t + b) / 2)
            if (c !in 0 until cols || rr !in 0 until rows) return null
            val cl = grid.x0 + c * px; val ct = grid.y0 + rr * py
            val m = 0.06f
            return if (l > cl + px * m && r < cl + px * (1 - m) && t > ct + py * m && b < ct + py * (1 - m)) rr * cols + c else null
        }
        fun addSig(cell: Int, xs: FloatArray, ys: FloatArray, tag: Char) {
            val c = cell % cols; val r = cell / cols
            val cl = grid.x0 + c * px; val ct = grid.y0 + r * py
            val sb = pathSig.getOrPut(cell) { StringBuilder() }
            sb.append(tag)
            for (i in xs.indices) sb.append(((xs[i] - cl) / px * 8).roundToInt()).append(',').append(((ys[i] - ct) / py * 8).roundToInt()).append(';')
        }

        // Colour under every sample point, painted in drawing order so later shapes cover earlier ones.
        val samples = IntArray(cols * rows * S * S) { -1 }
        val sw = cols * S
        for (f in page.fills) {
            if (f.right <= grid.x0 || f.left >= grid.right || f.bottom <= grid.y0 || f.top >= grid.bottom) continue
            // Grid lines drawn as thin boxes, and backgrounds behind the whole chart, are not stitches.
            if (f.isRect && (f.width < min(px, py) * 0.25f || f.height < min(px, py) * 0.25f)) continue
            if (f.isRect && f.width * f.height > gridArea * 0.5f && !GridFinder.isPaper(f.rgb)) continue
            val area = f.width * f.height
            val one = insideOneSquare(f.left, f.top, f.right, f.bottom)
            if (one != null && area < px * py * 0.45f) { addSig(one, f.xs, f.ys, 'f'); continue }
            val sx0 = max(0, ((f.left - grid.x0) / px * S).toInt()); val sx1 = min(sw - 1, ((f.right - grid.x0) / px * S).toInt())
            val sy0 = max(0, ((f.top - grid.y0) / py * S).toInt()); val sy1 = min(rows * S - 1, ((f.bottom - grid.y0) / py * S).toInt())
            val value = if (GridFinder.isPaper(f.rgb)) -1 else f.rgb
            for (sy in sy0..sy1) {
                val y = grid.y0 + (sy + 0.5f) * py / S
                for (sx in sx0..sx1) {
                    val x = grid.x0 + (sx + 0.5f) * px / S
                    if (f.contains(x, y)) samples[sy * sw + sx] = value
                }
            }
        }

        // Lines: the grid's own lines are left out; the rest is backstitch or part of a symbol.
        val gridStyles = gridLineStyles(page, grid)
        val lines = ArrayList<PieceLine>()
        for (s in page.strokes) {
            if (s.right < grid.x0 - 1 || s.left > grid.right + 1 || s.bottom < grid.y0 - 1 || s.top > grid.bottom + 1) continue
            if (s.length < min(px, py) * 0.2f) continue
            val one = insideOneSquare(s.left, s.top, s.right, s.bottom)
            if (one != null) { addSig(one, floatArrayOf(s.x1, s.x2), floatArrayOf(s.y1, s.y2), 's'); continue }
            if (isGridLine(s, grid, gridStyles)) continue
            val ax = (s.x1 - grid.x0) / px; val ay = (s.y1 - grid.y0) / py
            val bx = (s.x2 - grid.x0) / px; val by = (s.y2 - grid.y0) / py
            fun snap(v: Float) = (v * 2).roundToInt() / 2f
            if (abs(ax - snap(ax)) > 0.2f || abs(ay - snap(ay)) > 0.2f || abs(bx - snap(bx)) > 0.2f || abs(by - snap(by)) > 0.2f) continue
            if (snap(ax) == snap(bx) && snap(ay) == snap(by)) continue
            lines += PieceLine(snap(ax), snap(ay), snap(bx), snap(by), s.rgb)
        }

        // Symbols: one per square, or a small one tucked into a corner for a quarter stitch.
        val ids = arrayOfNulls<String>(cols * rows)
        val glyphAt = arrayOfNulls<VGlyph>(cols * rows)
        val parts = ArrayList<PiecePart>()
        for (g in page.glyphs) {
            if (!grid.inside(g.cx, g.cy) || max(g.w, g.h) > max(px, py) * 1.35f) continue
            val c = grid.col(g.cx); val r = grid.row(g.cy)
            val i = r * cols + c
            val ux = (g.cx - grid.x0) / px - c; val uy = (g.cy - grid.y0) / py - r
            val small = max(g.w / px, g.h / py) < 0.62f
            if (small && abs(ux - 0.5f) > 0.12f && abs(uy - 0.5f) > 0.12f) {
                parts += PiecePart(c, r, quarter(ux >= 0.5f, uy >= 0.5f), "g:${g.key}")
                continue
            }
            val prev = glyphAt[i]
            if (prev == null || dist2(g, grid, c, r) < dist2(prev, grid, c, r)) glyphAt[i] = g
        }

        // Each square: its symbol, its colour coverage, or a symbol drawn with shapes.
        val colourVotes = HashMap<String, HashMap<Int, Int>>()
        for (r in 0 until rows) for (c in 0 until cols) {
            val i = r * cols + c
            val shape = classify(samples, sw, c, r)
            val g = glyphAt[i]
            val sig = pathSig[i]?.toString()
            when {
                g != null -> {
                    val id = "g:${g.key}"
                    if (shape is Shape.Full || shape == null) {
                        ids[i] = id
                        if (shape is Shape.Full) colourVotes.getOrPut(id) { HashMap() }.merge(shape.rgb, 1, Int::plus)
                    } else {
                        // A symbol on a part-filled square: a part stitch of that symbol's thread.
                        for ((kind, _) in (shape as Shape.Parts).parts) parts += PiecePart(c, r, kind, id)
                    }
                }
                shape is Shape.Full -> ids[i] = if (sig != null) "p:${sig.hashCode()}" else "c:${hex(shape.rgb)}"
                shape is Shape.Parts -> for ((kind, rgb) in shape.parts) parts += PiecePart(c, r, kind, "c:${hex(rgb)}")
                sig != null -> ids[i] = "p:${sig.hashCode()}"
            }
            if (ids[i] != null && shape is Shape.Full && sig != null) colourVotes.getOrPut(ids[i]!!) { HashMap() }.merge(shape.rgb, 1, Int::plus)
        }
        // Cross-check: each symbol should sit on one colour. Squares that disagree are counted.
        val colourOf = HashMap<String, Int>()
        var mismatches = 0
        for ((id, votes) in colourVotes) {
            val top = votes.maxBy { it.value }
            colourOf[id] = top.key
            mismatches += votes.values.sum() - top.value
        }

        val (colOff, rowOff) = rulerOffsets(page, grid)
        return PagePiece(page.index, grid, cols, rows, ids, parts, lines, colourOf, colOff, rowOff, mismatches)
    }

    private sealed interface Shape {
        class Full(val rgb: Int) : Shape
        class Parts(val parts: List<Pair<PartialKind, Int>>) : Shape
    }

    private val QUARTERS = arrayOf(PartialKind.QUARTER_TOP_LEFT, PartialKind.QUARTER_TOP_RIGHT, PartialKind.QUARTER_BOTTOM_LEFT, PartialKind.QUARTER_BOTTOM_RIGHT)
    private fun quarter(right: Boolean, bottom: Boolean) = QUARTERS[(if (right) 1 else 0) + (if (bottom) 2 else 0)]

    /** Reads the 4 x 4 colour samples of one square: full, empty, or which part stitches. */
    private fun classify(samples: IntArray, sw: Int, c: Int, r: Int): Shape? {
        val v = IntArray(S * S) { k -> samples[(r * S + k / S) * sw + c * S + k % S] }
        val filled = v.count { it != -1 }
        if (filled == 0) return null
        fun majority(idx: List<Int>): Int? = idx.map { v[it] }.filter { it != -1 }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        if (filled >= 13) return Shape.Full(majority(v.indices.toList())!!)
        // Sample k sits at u = (k % 4 + 0.5) / 4, v = (k / 4 + 0.5) / 4.
        val ul = v.indices.filter { (it % S) + (it / S) < S - 1 }       // above the "/" diagonal
        val lr = v.indices.filter { (it % S) + (it / S) > S - 1 }
        val ur = v.indices.filter { (it % S) > (it / S) }               // above the "\" diagonal
        val ll = v.indices.filter { (it % S) < (it / S) }
        fun fill(idx: List<Int>) = idx.count { v[it] != -1 }.toFloat() / idx.size
        fun halfOf(a: List<Int>, b: List<Int>, kind: PartialKind): Shape? = when {
            fill(a) >= 0.83f && fill(b) <= 0.17f -> Shape.Parts(listOf(kind to majority(a)!!))
            fill(b) >= 0.83f && fill(a) <= 0.17f -> Shape.Parts(listOf(kind to majority(b)!!))
            else -> null
        }
        halfOf(ul, lr, PartialKind.HALF_FORWARD)?.let { return it }
        halfOf(ur, ll, PartialKind.HALF_BACK)?.let { return it }
        val quads = (0 until 4).map { q -> v.indices.filter { (if (it % S >= S / 2) 1 else 0) + (if (it / S >= S / 2) 2 else 0) == q } }
        val qFill = quads.map { fill(it) }
        val solid = qFill.map { it >= 0.75f }; val empty = qFill.map { it <= 0.25f }
        if (solid.count { it } == 1 && empty.count { it } == 3) {
            val q = solid.indexOf(true)
            return Shape.Parts(listOf(QUARTERS[q] to majority(quads[q])!!))
        }
        if (solid.count { it } == 3 && empty.count { it } == 1) {
            val e = empty.indexOf(true); val opposite = 3 - e
            val halfKind = if (e == 1 || e == 2) PartialKind.HALF_BACK else PartialKind.HALF_FORWARD
            val rgb = majority(quads[opposite])!!
            return Shape.Parts(listOf(halfKind to rgb, QUARTERS[opposite] to rgb))
        }
        return if (filled >= 10) Shape.Full(majority(v.indices.toList())!!) else null
    }

    private fun dist2(g: VGlyph, grid: ChartGrid, c: Int, r: Int): Float {
        val dx = g.cx - (grid.x0 + (c + 0.5f) * grid.pitchX); val dy = g.cy - (grid.y0 + (r + 0.5f) * grid.pitchY)
        return dx * dx + dy * dy
    }

    /** The look (colour and width) of the grid's own lines: whatever most lines on the grid share. */
    private fun gridLineStyles(page: VectorPage, grid: ChartGrid): Set<Pair<Int, Int>> {
        val len = HashMap<Pair<Int, Int>, Float>()
        var total = 0f
        for (s in page.strokes) {
            if (!onGridLine(s, grid)) continue
            val key = s.rgb to (s.width * 4).roundToInt()
            len.merge(key, s.length, Float::plus); total += s.length
        }
        return len.filter { it.value >= total * 0.12f }.keys
    }

    private fun onGridLine(s: VStroke, grid: ChartGrid): Boolean = when {
        s.horizontal -> abs(((s.y1 - grid.y0) / grid.pitchY).let { it - it.roundToInt() }) < 0.12f
        s.vertical -> abs(((s.x1 - grid.x0) / grid.pitchX).let { it - it.roundToInt() }) < 0.12f
        else -> false
    }

    private fun isGridLine(s: VStroke, grid: ChartGrid, styles: Set<Pair<Int, Int>>): Boolean {
        if (!onGridLine(s, grid)) return false
        val key = s.rgb to (s.width * 4).roundToInt()
        if (key in styles) return true
        // Plain grey or black lines no thicker than the grid's are grid too.
        val maxGridWidth = styles.maxOfOrNull { it.second / 4f } ?: 1.5f
        return chroma(s.rgb) < 30 && s.width <= maxGridWidth * 1.25f
    }

    /**
     * Where this page sits in the whole chart, from the numbers printed along its top and left edges
     * (usually every 10 squares). Each number gives an answer; the most common answer wins when most agree.
     */
    fun rulerOffsets(page: VectorPage, grid: ChartGrid): Pair<Int?, Int?> {
        val words = words(page.glyphs.filter { !grid.inside(it.cx, it.cy) })
        val colVotes = ArrayList<Int>(); val rowVotes = ArrayList<Int>()
        for (w in words) {
            val n = w.text.toIntOrNull() ?: continue
            if (n <= 0 || n > 5000) continue
            val nearTop = w.cy < grid.y0 && w.cy > grid.y0 - 3 * grid.pitchY
            val nearBottom = w.cy > grid.bottom && w.cy < grid.bottom + 3 * grid.pitchY
            val nearLeft = w.cx < grid.x0 && w.cx > grid.x0 - 4 * grid.pitchX
            val nearRight = w.cx > grid.right && w.cx < grid.right + 4 * grid.pitchX
            if ((nearTop || nearBottom) && w.cx >= grid.x0 - grid.pitchX && w.cx <= grid.right + grid.pitchX) {
                colVotes += offsetFor(n, (w.cx - grid.x0) / grid.pitchX)
            } else if ((nearLeft || nearRight) && w.cy >= grid.y0 - grid.pitchY && w.cy <= grid.bottom + grid.pitchY) {
                rowVotes += offsetFor(n, (w.cy - grid.y0) / grid.pitchY)
            }
        }
        return vote(colVotes) to vote(rowVotes)
    }

    /** A number printed at a line labels that line; one printed over a square labels that square (counting from 1). */
    private fun offsetFor(n: Int, pos: Float): Int {
        val line = pos.roundToInt()
        return if (abs(pos - line) < 0.25f) n - line else n - 1 - kotlin.math.floor(pos).toInt()
    }

    private fun vote(v: List<Int>): Int? {
        if (v.isEmpty()) return null
        if (v.size == 1) return v[0]
        val top = v.groupingBy { it }.eachCount().maxBy { it.value }
        return if (top.value >= v.size * 0.6) top.key else null
    }

    /** A run of characters on one line. */
    class Word(val text: String, val x: Float, val y: Float, val w: Float, val h: Float, val glyphs: List<VGlyph>) {
        val cx: Float get() = x + w / 2
        val cy: Float get() = y + h / 2
    }

    /** Groups characters into words: same line, close together. */
    fun words(glyphs: List<VGlyph>): List<Word> {
        val out = ArrayList<Word>()
        val lines = lines(glyphs)
        for (line in lines) {
            var cur = ArrayList<VGlyph>()
            for (g in line) {
                val last = cur.lastOrNull()
                if (last != null && (g.x - (last.x + last.w) > max(last.h, g.h) * 0.3f || g.text.isBlank())) { out += word(cur); cur = ArrayList() }
                if (g.text.isNotBlank()) cur += g
            }
            if (cur.isNotEmpty()) out += word(cur)
        }
        return out.filter { it.glyphs.isNotEmpty() }
    }

    /** Groups characters into lines of text, left to right. */
    fun lines(glyphs: List<VGlyph>): List<List<VGlyph>> {
        val sorted = glyphs.sortedBy { it.cy }
        val lines = ArrayList<ArrayList<VGlyph>>()
        for (g in sorted) {
            val line = lines.lastOrNull()
            if (line != null && abs(line.last().cy - g.cy) <= max(line.last().h, g.h) * 0.4f) line += g else lines += arrayListOf(g)
        }
        return lines.map { l -> l.sortedBy { it.x } }
    }

    private fun word(gs: List<VGlyph>): Word {
        if (gs.isEmpty()) return Word("", 0f, 0f, 0f, 0f, gs)
        val l = gs.minOf { it.x }; val t = gs.minOf { it.y }
        return Word(gs.joinToString("") { it.text }, l, t, gs.maxOf { it.x + it.w } - l, gs.maxOf { it.y + it.h } - t, gs)
    }

    fun hex(rgb: Int): String = "%06X".format(rgb and 0xFFFFFF)

    fun chroma(rgb: Int): Int {
        val r = (rgb shr 16) and 0xFF; val g = (rgb shr 8) and 0xFF; val b = rgb and 0xFF
        return max(r, max(g, b)) - min(r, min(g, b))
    }
}
