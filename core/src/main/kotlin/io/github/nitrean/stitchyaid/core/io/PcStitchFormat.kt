package io.github.nitrean.stitchyaid.core.io

import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.Knot
import io.github.nitrean.stitchyaid.core.model.KnotKind
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.PartialStitch
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Symbols
import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog
import java.nio.charset.Charset

/**
 * Reads PCStitch pattern files (.pat) saved by PCStitch 5, 6 and 7.
 *
 * PCStitch is a closed, binary format. This reader is a port of the PCStitch
 * reader in KXStitch (https://invent.kde.org/graphics/kxstitch, src/Document.cpp,
 * Copyright Stephen Allewell, GPL-2.0-or-later), which worked out the layout.
 * Files from later PCStitch versions use a layout nobody has documented yet, so
 * they get a clear message asking for an OXS export instead.
 */
object PcStitchFormat {
    private const val HEADER = 256
    private val WINDOWS_1252: Charset = Charset.forName("windows-1252")

    /** PCStitch files start with "PCStitch <version> Pattern File". */
    fun isPcStitch(bytes: ByteArray): Boolean =
        bytes.size >= 9 && String(bytes, 0, 9, Charsets.US_ASCII) == "PCStitch "

    /** The PCStitch version that saved the file, or null if it can't be told. */
    fun version(bytes: ByteArray): Int? {
        if (!isPcStitch(bytes)) return null
        val head = String(bytes, 0, minOf(bytes.size, 40), Charsets.ISO_8859_1)
        return Regex("^PCStitch (\\d+) Pattern File").find(head)?.groupValues?.get(1)?.toIntOrNull()
    }

    fun read(bytes: ByteArray, fallbackTitle: String = "My pattern"): Pattern {
        val version = version(bytes)
        if (version == null || version !in 5..7) {
            val which = version?.let { "PCStitch $it" } ?: "this version of PCStitch"
            throw PatternReadException(
                "This pattern was saved by $which, which Needlework can't read yet. It reads files from PCStitch 5, 6 and 7. " +
                    "Whoever has PCStitch can save it for you: File, then Export, then \"OXS\". Then add that file here."
            )
        }
        try {
            return readInner(bytes, version, fallbackTitle)
        } catch (e: PatternReadException) {
            throw e
        } catch (e: Exception) {
            throw PatternReadException("This PCStitch file could not be read. It may be damaged.", e)
        }
    }

    private fun readInner(bytes: ByteArray, version: Int, fallbackTitle: String): Pattern {
        val r = Reader(bytes)
        r.seek(HEADER)
        r.skip(8) // unknown

        val width = r.u16()
        val height = r.u16()
        if (width <= 0 || height <= 0 || width.toLong() * height > 4_000_000L) throw PatternReadException("This chart's size could not be read.")
        val clothCount = r.u16()
        r.skip(2) // vertical cloth count

        var fabricRgb = 0xFFFFFF
        if (version >= 7) fabricRgb = r.rgba()

        val author = r.pstr()
        val copyright = r.pstr()
        val title = r.pstr()
        val fabric = r.pstr()
        val instructions = rtfToText(r.pstr())

        var defaultStrands = 2
        if (version >= 7) {
            r.pstr() // keywords
            r.pstr() // website
            defaultStrands = r.u16()
            r.skip(2) // default backstitch strands
        }

        val marker = r.text(25)
        val expected = when (version) {
            5 -> "PCStitch 5 Floss Palette!"
            6 -> "PCStitch 6 Floss Palette!"
            else -> "PCStitch Floss Palette!!!"
        }
        if (marker != expected) throw PatternReadException("This chart's colours could not be read.")

        val threads = ArrayList<ThreadColor>()
        val strands = ArrayList<Int>()
        when (version) {
            5 -> {
                val colors = r.u16()
                r.skip(30) // "DMC       Anchor    Coates    "
                r.pstr() // symbol font
                r.skip(4)
                repeat(colors) {
                    val rgb = r.rgba()
                    val name = r.text(10)
                    r.skip(20) // Anchor and Coats numbers
                    val description = r.text(50)
                    r.skip(1) // symbol, a code in PCStitch's own symbol font
                    val s = r.u16()
                    r.skip(2) // backstitch strands
                    threads += thread("", name, description, rgb)
                    strands += s
                }
            }
            6 -> {
                r.skip(2 + 40) // unknown, scheme names
                val colors = r.u16()
                r.pstr() // symbol font
                r.skip(4)
                repeat(colors) {
                    val description = r.text(30)
                    val rgb = r.rgba()
                    val name = r.text(10)
                    r.skip(59)
                    val s = r.u16()
                    r.skip(2 + 2 + 30 + 5 + 25) // backstitch strands, index, description, unknown, symbol colour
                    threads += thread("", name, description, rgb)
                    strands += s
                }
            }
            else -> {
                r.skip(4)
                val colors = r.u16()
                repeat(colors) {
                    val scheme = r.text(33)
                    val name = r.text(10)
                    val description = r.text(30)
                    r.skip(4)
                    val rgb = r.rgba()
                    r.skip(81 + 30 + 7 + 30 + 4 + 10 + 7)
                    threads += thread(scheme, name, description, rgb)
                    strands += defaultStrands
                }
            }
        }
        val paletteSize = threads.size
        if (paletteSize == 0) throw PatternReadException("This chart has no colours in it.")
        fun color(c: Int): Int? = (c - 1).takeIf { it in 0 until paletteSize } // 1-based in the file

        // Stitches, run-length packed, column by column from the top left.
        val cells = IntArray(width * height) { Pattern.EMPTY }
        val partials = ArrayList<PartialStitch>()
        val total = width * height
        var i = 0
        while (i < total) {
            val count = r.u16()
            if (count == 0) throw PatternReadException("This PCStitch file is damaged.")
            val c = r.u8()
            val type = r.u8()
            if (type != 0xFF) {
                val idx = color(c)
                if (idx != null) {
                    for (k in 0 until minOf(count, total - i)) {
                        val x = (i + k) / height
                        val y = (i + k) % height
                        addStitch(x, y, type, idx, width, cells, partials)
                    }
                }
            }
            i += count
        }

        // Cells holding more than one kind of stitch: four (colour, type) pairs each.
        val extras = r.u32()
        if (extras * 12 > r.remaining) throw PatternReadException("This PCStitch file is damaged.")
        repeat(extras.toInt()) {
            val x = r.u16() - 1
            val y = r.u16() - 1
            repeat(4) {
                val c = r.u8()
                val type = r.u8()
                val idx = color(c)
                if (type != 0xFF && idx != null && x in 0 until width && y in 0 until height) {
                    addStitch(x, y, type, idx, width, cells, partials)
                }
            }
        }

        // French knots, on half-cell snap points counted from 1.
        val knots = ArrayList<Knot>()
        val knotCount = r.u32()
        val knotSize = if (version >= 7) 6 else 5
        if (knotCount * knotSize > r.remaining) throw PatternReadException("This PCStitch file is damaged.")
        repeat(knotCount.toInt()) {
            val x = (r.u16() - 1) / 2f
            val y = (r.u16() - 1) / 2f
            val c = if (version >= 7) r.u16() else r.u8()
            color(c)?.let { knots += Knot(x, y, it, KnotKind.FRENCH_KNOT) }
        }

        // Backstitches: a cell counted from 1, and one of nine points in it (1-9, row by row).
        val backstitches = ArrayList<Backstitch>()
        val backCount = r.u32()
        val backSize = if (version >= 6) 14 else 13
        if (backCount * backSize > r.remaining) throw PatternReadException("This PCStitch file is damaged.")
        repeat(backCount.toInt()) {
            val sx = r.u16(); val sy = r.u16(); val sp = r.u16()
            val ex = r.u16(); val ey = r.u16(); val ep = r.u16()
            val c = if (version >= 6) r.u16() else r.u8()
            val idx = color(c) ?: return@repeat
            if (sp !in 1..9 || ep !in 1..9) return@repeat
            backstitches += Backstitch(
                x1 = (sx - 1) + ((sp - 1) % 3) / 2f,
                y1 = (sy - 1) + ((sp - 1) / 3) / 2f,
                x2 = (ex - 1) + ((ep - 1) % 3) / 2f,
                y2 = (ey - 1) + ((ep - 1) / 3) / 2f,
                color = idx,
            )
        }

        if (cells.none { it >= 0 } && partials.isEmpty() && backstitches.isEmpty() && knots.isEmpty()) {
            throw PatternReadException("This chart has no stitches in it.")
        }

        // PCStitch symbols are codes in its own symbol font, which phones don't have, so use clear symbols instead.
        val symbols = Symbols.pick(paletteSize)
        val notes = buildList {
            if (fabric.isNotBlank()) add("Fabric: ${fabric.trim()}")
            if (instructions.isNotBlank()) add(instructions.trim())
            if (copyright.isNotBlank()) add(copyright.trim())
        }.joinToString("\n\n")

        return Pattern(
            title = title.trim().ifBlank { fallbackTitle },
            width = width,
            height = height,
            palette = threads.mapIndexed { n, t -> PaletteEntry(t, symbols[n], strands[n].takeIf { it in 1..6 } ?: 2) },
            cells = cells,
            partials = partials,
            backstitches = backstitches,
            knots = knots,
            designer = author.trim(),
            fabricCount = clothCount.takeIf { it in 6..40 } ?: 14,
            fabricColor = fabricRgb,
            notes = notes,
        )
    }

    /**
     * PCStitch stitch types: 1 full, 2-5 three-quarters (top left, top right, bottom left,
     * bottom right), 6 half "\", 7 half "/", 9-12 quarters. A three-quarter stitch is a
     * half stitch plus the quarter on the named corner.
     */
    private fun addStitch(x: Int, y: Int, type: Int, color: Int, width: Int, cells: IntArray, partials: MutableList<PartialStitch>) {
        fun part(kind: PartialKind) { partials += PartialStitch(x, y, kind, color) }
        when (type) {
            1 -> cells[y * width + x] = color
            2 -> { part(PartialKind.HALF_FORWARD); part(PartialKind.QUARTER_TOP_LEFT) }
            3 -> { part(PartialKind.HALF_BACK); part(PartialKind.QUARTER_TOP_RIGHT) }
            4 -> { part(PartialKind.HALF_BACK); part(PartialKind.QUARTER_BOTTOM_LEFT) }
            5 -> { part(PartialKind.HALF_FORWARD); part(PartialKind.QUARTER_BOTTOM_RIGHT) }
            6 -> part(PartialKind.HALF_BACK)
            7 -> part(PartialKind.HALF_FORWARD)
            9 -> part(PartialKind.QUARTER_TOP_LEFT)
            10 -> part(PartialKind.QUARTER_TOP_RIGHT)
            11 -> part(PartialKind.QUARTER_BOTTOM_LEFT)
            12 -> part(PartialKind.QUARTER_BOTTOM_RIGHT)
            else -> Unit // not drawn
        }
    }

    private fun thread(scheme: String, number: String, description: String, rgb: Int): ThreadColor {
        val brand = scheme.trim().ifBlank { "DMC" }
        val code = when (number.trim()) {
            "Blanc" -> "White"
            "5200" -> "B5200"
            else -> number.trim()
        }
        if (brand.equals("DMC", ignoreCase = true)) {
            val known = ThreadCatalog.DMC.find(code)
            if (known != null) return ThreadColor("DMC", known.code, description.trim().ifBlank { known.name }, rgb)
            if (code.isBlank()) return ThreadCatalog.DMC.nearest(rgb)
        }
        val shownBrand = if (brand.equals("DMC", ignoreCase = true)) "Thread" else brand
        return ThreadColor(shownBrand, code.ifBlank { "%06X".format(rgb) }, description.trim().ifBlank { code }, rgb)
    }

    /** The plain text of PCStitch's instructions, which are stored as RTF. */
    internal fun rtfToText(rtf: String): String {
        if (!rtf.trimStart().startsWith("{\\rtf")) return rtf.trim()
        val out = StringBuilder()
        val skipStack = ArrayDeque<Boolean>()
        var skipping = false
        var groupStart = false
        var i = 0
        val skipDestinations = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "header", "footer", "listtable", "listoverridetable", "generator")
        while (i < rtf.length) {
            val ch = rtf[i]
            when (ch) {
                '{' -> { skipStack.addLast(skipping); groupStart = true; i++; continue }
                '}' -> { skipping = skipStack.removeLastOrNull() ?: false; i++ }
                '\\' -> {
                    val next = rtf.getOrNull(i + 1) ?: break
                    when {
                        next == '\\' || next == '{' || next == '}' -> { if (!skipping) out.append(next); i += 2 }
                        next == '\'' -> {
                            val hex = rtf.substring(i + 2, minOf(i + 4, rtf.length))
                            hex.toIntOrNull(16)?.let { if (!skipping) out.append(String(byteArrayOf(it.toByte()), WINDOWS_1252)) }
                            i += 4
                        }
                        next == '*' -> { skipping = true; i += 2 }
                        next.isLetter() -> {
                            var j = i + 1
                            while (j < rtf.length && rtf[j].isLetter()) j++
                            val word = rtf.substring(i + 1, j)
                            if (j < rtf.length && (rtf[j] == '-' || rtf[j].isDigit())) { j++; while (j < rtf.length && rtf[j].isDigit()) j++ }
                            if (j < rtf.length && rtf[j] == ' ') j++
                            if (groupStart && word in skipDestinations) skipping = true
                            if (!skipping) when (word) {
                                "par", "line" -> out.append('\n')
                                "tab" -> out.append('\t')
                            }
                            i = j
                        }
                        else -> i += 2
                    }
                }
                '\r', '\n' -> i++
                else -> { if (!skipping) out.append(ch); i++ }
            }
            groupStart = false
        }
        return out.toString().lines().joinToString("\n") { it.trimEnd() }.trim()
    }

    /** Little-endian reader over the file. */
    private class Reader(private val b: ByteArray) {
        private var pos = 0
        val remaining: Int get() = b.size - pos

        private fun need(n: Int) { if (n < 0 || pos + n > b.size) throw PatternReadException("This PCStitch file ends too early. It may be damaged.") }
        fun seek(at: Int) { pos = 0; skip(at) }
        fun skip(n: Int) { need(n); pos += n }
        fun u8(): Int { need(1); return b[pos++].toInt() and 0xFF }
        fun u16(): Int { need(2); val v = (b[pos].toInt() and 0xFF) or ((b[pos + 1].toInt() and 0xFF) shl 8); pos += 2; return v }
        fun u32(): Long { val lo = u16().toLong(); val hi = u16().toLong(); return lo or (hi shl 16) }
        fun rgba(): Int { val r = u8(); val g = u8(); val bl = u8(); skip(1); return (r shl 16) or (g shl 8) or bl }

        /** A fixed-size text field, padded with spaces or zeros. */
        fun text(n: Int): String {
            need(n)
            val raw = b.copyOfRange(pos, pos + n).also { pos += n }
            val end = raw.indexOf(0).let { if (it < 0) raw.size else it }
            return String(raw, 0, end, WINDOWS_1252).trim()
        }

        /** Text with a 16-bit length in front. */
        fun pstr(): String {
            val n = u16()
            need(n)
            return String(b, pos, n, WINDOWS_1252).also { pos += n }
        }
    }
}
