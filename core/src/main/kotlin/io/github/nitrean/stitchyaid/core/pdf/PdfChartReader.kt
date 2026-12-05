package io.github.nitrean.stitchyaid.core.pdf

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.image.RgbImage
import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Symbols
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.scan.KeyFinder
import io.github.nitrean.stitchyaid.core.scan.StitchShapes
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import kotlin.math.max
import kotlin.math.sqrt

/** How a PDF was read, in plain words, with the checks that were made. */
class PdfReadReport(
    val chartPages: List<Int>,
    val gridAgreement: List<List<String>>,
    val symbols: Int,
    val fromKey: Int,
    val fromColour: Int,
    val guessed: Int,
    val keyColourDisagree: Int,
    val symbolColourMismatches: Int,
    val join: JoinResult,
    var pictureAgreement: Float? = null,
) {
    /** A short, friendly summary for the person, with anything worth checking. */
    fun summary(): String = buildString {
        val pages = chartPages.size
        append(if (pages == 1) "Read the chart exactly from the PDF (page ${chartPages[0] + 1})." else "Read the chart exactly from $pages pages of the PDF and joined them.")
        if (pages > 1) {
            val hows = join.placements.map { it.how }.distinct()
            append(" Joined by ${hows.joinToString(" and ")}.")
            if (join.overlapCells > 0) append(" ${pct(join.overlapMatches, join.overlapCells)} of the repeated squares on the overlaps match.")
        }
        append("\n\n")
        append("$symbols thread ${if (symbols == 1) "colour" else "colours"}: ")
        val parts = ArrayList<String>()
        if (fromKey > 0) parts += "$fromKey from the colour key"
        if (fromColour > 0) parts += "$fromColour from the square colours"
        if (guessed > 0) parts += "$guessed not in the key (given a clear colour, check them)"
        append(parts.joinToString(", ")).append('.')
        pictureAgreement?.let { append("\n\nChecked against a picture of the pages: ${(it * 100).toInt()}% of the squares agree.") }
        val warn = ArrayList<String>()
        if (gridAgreement.any { it.size < 2 }) warn += "On some pages the grid could only be found one way."
        if (keyColourDisagree > 0) warn += "$keyColourDisagree key ${if (keyColourDisagree == 1) "entry doesn't" else "entries don't"} match the colour drawn on the chart."
        if (symbolColourMismatches > 0) warn += "$symbolColourMismatches ${if (symbolColourMismatches == 1) "square has" else "squares have"} a symbol and a colour that disagree."
        if (join.conflicts > 0) warn += "${join.conflicts} squares differ where pages overlap."
        warn += join.notes.filter { "check" in it }
        if (warn.isNotEmpty()) append("\n\nWorth a look: ").append(warn.joinToString(" "))
    }

    private fun pct(a: Int, b: Int) = "${if (b == 0) 100 else a * 100 / b}%"
}

class PdfReadResult(
    val pattern: Pattern,
    val report: PdfReadReport,
    val pieces: List<PagePiece>,
    /** For each palette colour, up to three squares on the pages where its printed symbol can be copied from. */
    val symbolSamples: Map<Int, List<SymbolSample>> = emptyMap(),
)

/** One chart square on a page, in PDF units from the top left, to copy its printed symbol from. */
data class SymbolSample(val page: Int, val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * Reads a designer's PDF pattern exactly, from what the PDF draws (squares, symbols, lines and
 * the colour key), rather than from a picture of it. Returns null when the PDF has no drawn
 * chart (a scanned PDF), so the picture scanner can take over.
 */
object PdfChartReader {
    fun read(pages: List<VectorPage>, title: String, text: String? = null, catalog: ThreadCatalog = ThreadCatalog.DMC): PdfReadResult? {
        val pieces = ArrayList<PagePiece>()
        for (page in pages) {
            val grid = GridFinder.find(page) ?: continue
            if (grid.cols < 5 || grid.rows < 5) continue
            val piece = PageReader.read(page, grid)
            if (piece.stitched >= 10) pieces += piece
        }
        if (pieces.isEmpty()) return null
        val join = PageJoiner.join(pieces)
        val w = join.width; val h = join.height
        if (w > 1000 || h > 1000) return null

        // The whole chart as thread ids.
        val ids = arrayOfNulls<String>(w * h)
        val parts = ArrayList<Triple<Int, Int, PiecePart>>()
        val lines = ArrayList<PieceLine>()
        val colourOf = HashMap<String, Int>()
        for (p in join.placements) {
            val pc = p.piece
            for (y in 0 until pc.rows) for (x in 0 until pc.cols) {
                val id = pc.ids[y * pc.cols + x] ?: continue
                val i = (p.y + y) * w + p.x + x
                if (ids[i] == null) ids[i] = id
            }
            for (pt in pc.parts) parts += Triple(p.x + pt.x, p.y + pt.y, pt)
            for (l in pc.lines) lines += PieceLine(l.x1 + p.x, l.y1 + p.y, l.x2 + p.x, l.y2 + p.y, l.rgb)
            for ((k, v) in pc.colourOf) colourOf.putIfAbsent(k, v)
        }
        val usedIds = (ids.filterNotNull() + parts.map { it.third.id }).toSet()

        // The colour key: each symbol next to its thread number. Also all thread numbers in the text.
        val keyMap = readKey(pages, pieces, usedIds.filter { it.startsWith("g:") }.toSet(), catalog)
        val textCodes = if (text.isNullOrBlank()) emptyList() else KeyFinder.find(text, catalog)
        val allowed = (keyMap.values + textCodes).mapNotNull { t -> catalog.threads.indexOfFirst { it.code == t.code }.takeIf { it >= 0 } }.distinct()

        // A thread for every id, by the key first, then by colour; checking the two against each other.
        val threadOf = HashMap<String, ThreadColor>()
        var fromKey = 0; var fromColour = 0; var guessed = 0; var disagree = 0
        val distinct = DISTINCT.mapNotNull { catalog.find(it) }.filter { d -> keyMap.values.none { it.code == d.code } }.toMutableList()
        val idColour = { id: String -> colourOf[id] ?: if (id.startsWith("c:")) id.removePrefix("c:").toInt(16) else null }
        // Part stitches drawn as plain colour belong to the symbol drawn in that colour, when there is one.
        val symbolByColour = HashMap<Int, String>()
        for ((id, rgb) in colourOf) if (id.startsWith("g:") || id.startsWith("p:")) symbolByColour.putIfAbsent(rgb, id)
        fun canonical(id: String): String = if (id.startsWith("c:")) symbolByColour[id.removePrefix("c:").toInt(16)] ?: id else id

        val ordered = usedIds.map(::canonical).distinct()
        for (id in ordered) {
            val keyed = keyMap[id]
            val rgb = idColour(id)
            when {
                keyed != null -> {
                    threadOf[id] = keyed; fromKey++
                    if (rgb != null && deltaE(keyed.rgb, rgb) > 30.0) disagree++
                }
                rgb != null -> { threadOf[id] = catalog.threads[catalog.nearestIndex(rgb, allowed.ifEmpty { null })]; fromColour++ }
                else -> { threadOf[id] = distinct.removeFirstOrNull() ?: catalog.threads[guessed % catalog.threads.size]; guessed++ }
            }
        }

        // One palette entry per thread.
        val palette = ArrayList<ThreadColor>()
        val paletteIndex = HashMap<String, Int>()
        fun indexOf(t: ThreadColor): Int = paletteIndex.getOrPut(t.code) { palette += t; palette.size - 1 }
        val cells = IntArray(w * h) { i -> ids[i]?.let { indexOf(threadOf.getValue(canonical(it))) } ?: Pattern.EMPTY }
        val partials = parts.mapNotNull { (x, y, pt) ->
            val t = threadOf[canonical(pt.id)] ?: return@mapNotNull null
            PartialStitch(x, y, pt.kind, indexOf(t))
        }.distinctBy { listOf(it.x, it.y, it.kind) }
        val backAllowed = (palette.map { t -> catalog.threads.indexOfFirst { it.code == t.code } } + allowed).filter { it >= 0 }.distinct()
        val pieces2 = lines.map { l -> Backstitch(l.x1, l.y1, l.x2, l.y2, indexOf(catalog.threads[catalog.nearestIndex(l.rgb, backAllowed.ifEmpty { null })])) }
        val backstitches = StitchShapes.join(pieces2, { it.x1 }, { it.y1 }, { it.x2 }, { it.y2 }, { it.color }) { a, b, c, d, col -> Backstitch(a, b, c, d, col) }

        val symbols = Symbols.pick(palette.size)
        val pattern = Pattern(
            title = title,
            width = w,
            height = h,
            palette = palette.mapIndexed { i, t -> PaletteEntry(t, symbols[i]) },
            cells = cells,
            partials = partials,
            backstitches = backstitches,
            notes = if (guessed > 0) "Some symbols weren't in the PDF's colour key and were given a clear colour. Check them against the key." else "",
        )
        val report = PdfReadReport(
            chartPages = join.placements.map { it.piece.page },
            gridAgreement = pieces.map { it.grid.agreeing },
            symbols = palette.size,
            fromKey = fromKey,
            fromColour = fromColour,
            guessed = guessed,
            keyColourDisagree = disagree,
            symbolColourMismatches = pieces.sumOf { it.mismatches },
            join = join,
        )
        // Where each colour's printed symbol can be copied from: full squares drawn with a symbol.
        val samples = HashMap<Int, MutableList<SymbolSample>>()
        for (pl in join.placements) {
            val pc = pl.piece
            for (y in 0 until pc.rows) for (x in 0 until pc.cols) {
                val id = pc.ids[y * pc.cols + x] ?: continue
                val c = canonical(id)
                if (!(c.startsWith("g:") || c.startsWith("p:"))) continue
                val index = paletteIndex[threadOf[c]?.code ?: continue] ?: continue
                val list = samples.getOrPut(index) { ArrayList() }
                if (list.size >= 3) continue
                val g = pc.grid
                list += SymbolSample(pc.page, g.x0 + x * g.pitchX, g.y0 + y * g.pitchY, g.pitchX, g.pitchY)
            }
        }
        return PdfReadResult(pattern, report, pieces, samples)
    }

    /**
     * The colour key: on any page, a chart symbol followed on the same line by a thread number.
     * When a symbol appears in the key more than once, the most common answer wins.
     */
    fun readKey(pages: List<VectorPage>, pieces: List<PagePiece>, symbolIds: Set<String>, catalog: ThreadCatalog): Map<String, ThreadColor> {
        val votes = HashMap<String, HashMap<String, Int>>()
        for (page in pages) {
            val grid = pieces.firstOrNull { it.page == page.index }?.grid
            val outside = page.glyphs.filter { grid == null || !grid.inside(it.cx, it.cy) }
            for (line in PageReader.lines(outside)) {
                val lineText = line.joinToString("") { it.text }.lowercase()
                val symbolsHere = line.withIndex().filter { "g:${it.value.key}" in symbolIds }
                for ((k, sv) in symbolsHere.withIndex()) {
                    val startX = sv.value.x + sv.value.w
                    val endX = symbolsHere.getOrNull(k + 1)?.value?.x ?: Float.MAX_VALUE
                    val after = line.filter { it.x >= startX - 0.1f && it.x < endX && "g:${it.key}" !in symbolIds }
                    val code = bestCode(PageReader.words(after).map { it.text }, lineText, catalog) ?: continue
                    votes.getOrPut("g:${sv.value.key}") { HashMap() }.merge(code.code, 1, Int::plus)
                }
            }
        }
        return votes.mapValues { (_, v) -> catalog.find(v.maxBy { it.value }.key)!! }
    }

    /** The thread number among these words: one whose colour name is on the line wins, then longer numbers. */
    private fun bestCode(words: List<String>, lineText: String, catalog: ThreadCatalog): ThreadColor? {
        val candidates = words.flatMap { it.split('/', ',', ';') }.map { it.trim().trimEnd('.', ':') }.filter { it.isNotEmpty() }
            .mapNotNull { w ->
                val t = when (w.lowercase()) {
                    "blanc", "white" -> catalog.find("White")
                    "dmc" -> null
                    else -> if (w.length <= 5) catalog.find(w) else null
                }
                t
            }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { t -> t.name.lowercase().split(' ', '-', '/').filter { it.length >= 3 }.any { it in lineText } }
            ?: candidates.firstOrNull { it.code.length >= 3 } ?: candidates.first()
    }

    private fun deltaE(a: Int, b: Int): Double {
        val la = ColorMath.toLab(a); val lb = ColorMath.toLab(b)
        val dl = la.l - lb.l; val da = la.a - lb.a; val db = la.b - lb.b
        return sqrt(dl * dl + da * da + db * db)
    }

    /**
     * The picture check: compares the chart read from the drawing with a picture of the same page.
     * Returns the share of squares where both agree on whether there is a stitch.
     * [scale] is picture pixels per PDF point.
     */
    fun pictureAgreement(piece: PagePiece, image: RgbImage, scale: Float): Float {
        val g = piece.grid
        val lum = IntArray(image.pixels.size) { val p = image.pixels[it]; (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000 }
        var agree = 0; var total = 0
        for (r in 0 until piece.rows) for (c in 0 until piece.cols) {
            val x0 = ((g.x0 + (c + 0.2f) * g.pitchX) * scale).toInt(); val x1 = ((g.x0 + (c + 0.8f) * g.pitchX) * scale).toInt()
            val y0 = ((g.y0 + (r + 0.2f) * g.pitchY) * scale).toInt(); val y1 = ((g.y0 + (r + 0.8f) * g.pitchY) * scale).toInt()
            if (x0 < 0 || y0 < 0 || x1 >= image.width || y1 >= image.height || x1 <= x0 || y1 <= y0) continue
            var marked = 0; var n = 0
            for (y in y0..y1) for (x in x0..x1) {
                val i = y * image.width + x
                val p = image.pixels[i]
                val r8 = (p shr 16) and 0xFF; val g8 = (p shr 8) and 0xFF; val b8 = p and 0xFF
                val chroma = max(r8, max(g8, b8)) - minOf(r8, g8, b8)
                if (lum[i] < 200 || chroma > 40) marked++
                n++
            }
            val picture = marked > n * 0.05
            val drawn = piece.ids[r * piece.cols + c] != null
            total++
            if (picture == drawn) agree++
        }
        return if (total == 0) 1f else agree.toFloat() / total
    }

    private val DISTINCT = listOf("310", "666", "797", "699", "444", "947", "553", "3846", "3371", "818", "906", "602", "3865", "437", "3799", "996", "721", "209", "3812", "839", "321", "995", "307", "905", "3607", "740", "3766", "986", "415", "898")
}
