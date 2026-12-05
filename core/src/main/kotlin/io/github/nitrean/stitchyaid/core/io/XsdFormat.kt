package io.github.nitrean.stitchyaid.core.io

import io.github.nitrean.stitchyaid.core.color.ColorMath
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

/**
 * Reads Pattern Maker for Cross Stitch (.xsd) charts, version 4.
 *
 * XSD is a closed, binary format. This reader follows the layout worked out by
 * the Embroiderly project (https://github.com/embroidery-space/embroiderly,
 * GPL-3.0) and its format notes (https://github.com/embroidery-space/xsp-specs,
 * MIT). Only what is needed to stitch is read: size, threads, full, half and
 * quarter stitches, backstitches, French knots and beads.
 */
object XsdFormat {
    private const val SIGNATURE = 0x0510
    private const val FORMAT_SLOTS = 240
    private const val STITCH_KINDS_WITH_NOTES = 9

    fun isXsd(bytes: ByteArray): Boolean =
        bytes.size > 0x300 && (bytes[0].toInt() and 0xFF) == 0x10 && (bytes[1].toInt() and 0xFF) == 0x05

    fun read(bytes: ByteArray, fallbackTitle: String = "My pattern"): Pattern {
        try {
            return readInner(bytes, fallbackTitle)
        } catch (e: PatternReadException) {
            throw e
        } catch (e: Exception) {
            throw PatternReadException("This Pattern Maker file could not be read. It may be from a different version of Pattern Maker, or damaged.", e)
        }
    }

    private fun readInner(bytes: ByteArray, fallbackTitle: String): Pattern {
        val r = Reader(bytes)
        if (r.u16() != SIGNATURE) throw PatternReadException("This is not a Pattern Maker version 4 file.")
        r.skip(4 + 8 + 727) // unknown, program version, unknown

        val width = r.u16()
        val height = r.u16()
        if (width <= 0 || height <= 0 || width.toLong() * height > 4_000_000L) throw PatternReadException("This chart's size could not be read.")
        val smallStitches = r.u32().toInt()
        val joints = r.u16()
        val fabricCount = r.u16()
        r.skip(2 + 6) // vertical count, change counter, family id

        // Palette
        val paletteSize = r.u16()
        if (paletteSize !in 0..FORMAT_SLOTS) throw PatternReadException("This chart's colours could not be read.")
        val threads = ArrayList<ThreadColor>()
        repeat(paletteSize) {
            r.skip(2)
            val brandId = r.u8()
            val number = r.cstr(10)
            val name = r.cstr(40)
            val rgb = r.rgb()
            r.skip(1)
            r.skip(2 + 4 * 12 + 4) // blends: count, up to 4 threads, their strands
            r.skip(4 + 4 + 2) // bead flag, bead size, padding
            threads += thread(brandId, number, name, rgb)
        }
        r.skip(paletteSize * 2) // positions
        repeat(paletteSize * STITCH_KINDS_WITH_NOTES) { r.skip(r.u16()) } // notes
        val strands = IntArray(paletteSize)
        for (i in 0 until paletteSize) {
            val full = r.u16()
            r.skip(14)
            strands[i] = if (full in 1..12) full else 2
        }

        // Display formats for every colour slot: symbol, back, unknown, special, straight, knot, bead, font.
        r.skip(FORMAT_SLOTS * 10 * 2 + FORMAT_SLOTS * 4 + FORMAT_SLOTS * 10 * 4 + FORMAT_SLOTS * 53)

        val symbolCodes = IntArray(paletteSize)
        for (i in 0 until paletteSize) {
            symbolCodes[i] = r.u16()
            r.skip(10)
        }

        r.skip(380) // pattern and print settings
        r.skip(56) // grid
        r.cstr(40) // fabric colour name
        val fabricRgb = r.rgb()
        r.skip(65)
        val title = r.cstr(40)
        val author = r.cstr(40)
        r.cstr(40) // company
        r.cstr(200) // copyright
        val notes = r.cstr(2048)
        r.skip(6)
        r.cstr(40) // fabric kind
        r.skip(206)
        r.skip(52) // stitch settings
        r.skip(32) // symbol settings
        r.skip(16412 + 512) // stitch library, machine embroidery export

        // Stitches: one 32-bit value per cell, scrambled and run-length packed.
        val data = readStitchData(r, width * height)
        val small = Array(smallStitches) { r.bytes(10) }

        val cells = IntArray(width * height) { Pattern.EMPTY }
        val partials = ArrayList<PartialStitch>()
        for (i in data.indices) {
            val v = data[i]
            val kind = (v ushr 24) and 0xFF
            if (kind == 15) continue
            val x = i % width
            val y = i / width
            if (kind == 0) {
                val c = (v ushr 16) and 0xFF
                if (c < paletteSize) cells[i] = c
                continue
            }
            val buf = small.getOrNull((v shr 16) and 0x7FFF) ?: continue
            fun color(at: Int) = (buf[at].toInt() and 0xFF).takeIf { it < paletteSize }
            val flags = buf[0].toInt() and 0xFF
            val petite = buf[1].toInt() and 0xFF
            // Half stitches
            if (flags and 1 != 0) color(2)?.let { partials += PartialStitch(x, y, PartialKind.HALF_BACK, it) }
            if (flags and 2 != 0) color(3)?.let { partials += PartialStitch(x, y, PartialKind.HALF_FORWARD, it) }
            // Quarter stitches (and petite stitches, shown as quarters)
            if (flags and 4 != 0 || petite and 1 != 0) color(4)?.let { partials += PartialStitch(x, y, PartialKind.QUARTER_TOP_LEFT, it) }
            if (flags and 8 != 0 || petite and 2 != 0) color(5)?.let { partials += PartialStitch(x, y, PartialKind.QUARTER_BOTTOM_LEFT, it) }
            if (flags and 16 != 0 || petite and 4 != 0) color(6)?.let { partials += PartialStitch(x, y, PartialKind.QUARTER_TOP_RIGHT, it) }
            if (flags and 32 != 0 || petite and 8 != 0) color(7)?.let { partials += PartialStitch(x, y, PartialKind.QUARTER_BOTTOM_RIGHT, it) }
        }

        skipSpecialStitchModels(r)
        val backstitches = ArrayList<Backstitch>()
        val knots = ArrayList<Knot>()
        readJoints(r, joints, paletteSize, backstitches, knots)

        if (paletteSize == 0 || (cells.none { it >= 0 } && partials.isEmpty() && backstitches.isEmpty())) {
            throw PatternReadException("This chart has no stitches in it.")
        }

        // Pattern Maker symbols are codes in a symbol font that phones don't have, so use clear symbols instead.
        val symbols = Symbols.pick(paletteSize)
        return Pattern(
            title = title.ifBlank { fallbackTitle },
            width = width,
            height = height,
            palette = threads.mapIndexed { i, t -> PaletteEntry(t, symbols[i], strands[i]) },
            cells = cells,
            partials = partials,
            backstitches = backstitches,
            knots = knots,
            designer = author,
            fabricCount = fabricCount.takeIf { it in 6..40 } ?: 14,
            fabricColor = fabricRgb,
            notes = notes,
        )
    }

    private fun readStitchData(r: Reader, total: Int): IntArray {
        val out = IntArray(total) { 15 shl 24 }
        val rnd = IntArray(4) { r.i32() }
        val keyBytes = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply { rnd.forEach { putInt(it) } }.array()
        var key = (((((rnd[0] shl 8) or ((rnd[1] ushr 8) and 0xFF)) shl 8) or ((rnd[2] ushr 16) and 0xFF)) shl 8) or (rnd[3] and 0xFF)
        val rotations = IntArray(16) { i ->
            val word = ByteBuffer.wrap(keyBytes, (i / 4) * 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            ((word ushr (i % 4)) % 32).toInt()
        }
        var rot = 0
        var index = 0
        while (index < total) {
            if (r.remaining < 4) break
            val length = r.u32().toInt()
            if (length == 0) continue
            if (length < 0 || length.toLong() * 4 > r.remaining) throw PatternReadException("This Pattern Maker file is damaged.")
            val decoded = IntArray(length)
            for (k in 0 until length) {
                decoded[k] = r.i32() xor key xor rnd[0]
                key = Integer.rotateLeft(key, rotations[rot])
                rnd[0] += rnd[1]
                rot = (rot + 1) % 16
            }
            var k = 0
            while (k < length) {
                var copies = 1
                val e = decoded[k]
                if (e and 0x40000000 != 0) {
                    copies = (e and 0x3FFFFFFF) shr 16
                    k++
                }
                val value = decoded.getOrElse(k) { 15 shl 24 }
                while (copies > 0 && index < total) { out[index++] = value; copies-- }
                k++
            }
        }
        return out
    }

    private fun skipSpecialStitchModels(r: Reader) {
        if (r.remaining < 4) return
        r.skip(2)
        val models = r.u16()
        repeat(models) {
            if (r.u16() != 4) return@repeat
            r.skip(2)
            if (String(r.bytes(4), Charsets.US_ASCII) != "sps1") return@repeat
            r.skip(256 * 2 + 2)
            for (i in 0 until 3) {
                r.skip(10)
                if (r.u16() != SIGNATURE) break
                val count = r.u16()
                if (count > 0) readJoints(r, count, Int.MAX_VALUE, ArrayList(), ArrayList())
            }
        }
    }

    private fun readJoints(r: Reader, count: Int, paletteSize: Int, back: MutableList<Backstitch>, knots: MutableList<Knot>) {
        repeat(count) {
            if (r.remaining < 2) return
            when (r.u16()) {
                1 -> { // French knot
                    r.skip(2)
                    val x = r.u16() / 2f; val y = r.u16() / 2f
                    r.skip(4)
                    val c = r.u8(); r.skip(1)
                    if (c < paletteSize) knots += Knot(x, y, c, KnotKind.FRENCH_KNOT)
                }
                2, 5 -> { // backstitch, straight stitch
                    r.skip(2)
                    val x1 = r.u16() / 2f; val y1 = r.u16() / 2f
                    val x2 = r.u16() / 2f; val y2 = r.u16() / 2f
                    val c = r.u8(); r.skip(1)
                    if (c < paletteSize) back += Backstitch(x1, y1, x2, y2, c)
                }
                3 -> { r.skip(3); val points = r.u16(); r.skip(points * 4) } // curve: not shown
                4 -> r.skip(23) // special stitch: not shown
                6 -> { // bead
                    r.skip(2)
                    val x = r.u16() / 2f; val y = r.u16() / 2f
                    val c = r.u8(); r.skip(1)
                    r.skip(2)
                    if (c < paletteSize) knots += Knot(x, y, c, KnotKind.BEAD)
                }
                else -> return // unknown: stop rather than misread
            }
        }
    }

    private val BRANDS = mapOf(0 to "DMC", 1 to "Anchor", 2 to "Madeira", 4 to "J&P Coats")

    private fun thread(brandId: Int, number: String, name: String, rgb: Int): ThreadColor {
        val dmc = ThreadCatalog.DMC.find(number)
        // Some files use another id for DMC; the number with a matching name or colour gives it away.
        val brand = BRANDS[brandId] ?: if (dmc != null && (dmc.name.equals(name.trim(), ignoreCase = true) || ColorMath.deltaE(dmc.rgb, rgb) < 8.0)) "DMC" else "Thread"
        val known = if (brand == "DMC") dmc else null
        return ThreadColor(brand, number.ifBlank { ColorMath.toHex(rgb) }, name.ifBlank { known?.name ?: number }, rgb)
    }

    /** Little-endian reader over the file. */
    private class Reader(private val b: ByteArray) {
        private var pos = 0
        val remaining: Int get() = b.size - pos

        private fun need(n: Int) { if (n < 0 || pos + n > b.size) throw PatternReadException("This Pattern Maker file ends too early. It may be damaged.") }
        fun skip(n: Int) { need(n); pos += n }
        fun u8(): Int { need(1); return b[pos++].toInt() and 0xFF }
        fun u16(): Int { need(2); val v = (b[pos].toInt() and 0xFF) or ((b[pos + 1].toInt() and 0xFF) shl 8); pos += 2; return v }
        fun i32(): Int { need(4); val v = ByteBuffer.wrap(b, pos, 4).order(ByteOrder.LITTLE_ENDIAN).int; pos += 4; return v }
        fun u32(): Long = i32().toLong() and 0xFFFFFFFFL
        fun bytes(n: Int): ByteArray { need(n); return b.copyOfRange(pos, pos + n).also { pos += n } }
        fun rgb(): Int { val r = u8(); val g = u8(); val bl = u8(); return (r shl 16) or (g shl 8) or bl }

        /** A fixed-size text field of [length] characters plus its terminating zero. */
        fun cstr(length: Int): String {
            val raw = bytes(length + 1)
            val end = raw.indexOf(0).let { if (it < 0) raw.size else it }
            val slice = raw.copyOf(end)
            val utf8 = String(slice, Charsets.UTF_8)
            return if (utf8.contains('�')) String(slice, Charset.forName("windows-1252")) else utf8
        }
    }
}
