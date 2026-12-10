package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.io.FileKind
import io.github.nitrean.stitchyaid.core.io.FormatDetector
import io.github.nitrean.stitchyaid.core.io.ImportResult
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.io.PatternReadException
import io.github.nitrean.stitchyaid.core.io.PcStitchFormat
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.Pattern
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Builds small PCStitch files following the layout KXStitch reads. */
private class PatWriter {
    private val out = ByteArrayOutputStream()
    fun u8(v: Int) = apply { out.write(v and 0xFF) }
    fun u16(v: Int) = apply { u8(v); u8(v shr 8) }
    fun u32(v: Int) = apply { u16(v); u16(v shr 16) }
    fun raw(b: ByteArray) = apply { out.write(b) }
    fun fixed(s: String, n: Int) = apply { raw(s.toByteArray(Charsets.ISO_8859_1).copyOf(n).also { b -> for (i in s.length until n) b[i] = ' '.code.toByte() }) }
    fun zeros(n: Int) = apply { raw(ByteArray(n)) }
    fun pstr(s: String) = apply { val b = s.toByteArray(Charsets.ISO_8859_1); u16(b.size); raw(b) }
    fun rgba(rgb: Int) = apply { u8(rgb shr 16); u8(rgb shr 8); u8(rgb); u8(0) }
    fun bytes(): ByteArray = out.toByteArray()
}

class PcStitchTest {
    private val rtf = "{\\rtf1\\ansi\\deff0{\\fonttbl{\\f0\\fnil Arial;}}\r\n{\\colortbl ;\\red0\\green0\\blue0;}\r\n\\viewkind4\\pard\\f0\\fs20 Start in the centre.\\par Use 2 strands.\\par\r\n}"

    /** A 3 x 2 chart: column 0 DMC 310, column 1 DMC White, column 2 empty, with extras, a knot and a backstitch. */
    private fun build(version: Int): ByteArray {
        val w = PatWriter()
        w.raw("PCStitch $version Pattern File".toByteArray()).zeros(256 - 23)
        w.zeros(8).u16(3).u16(2).u16(16).u16(16)
        if (version >= 7) w.rgba(0xF0EADA)
        w.pstr("Ann Designer").pstr("(c) 2026").pstr("Little sampler").pstr("Aida").pstr(rtf)
        if (version >= 7) w.pstr("keywords").pstr("example.com").u16(3).u16(1)
        val colours = listOf(Triple("310", "Black", 0x000000), Triple("Blanc", "White", 0xFCFBF8))
        when (version) {
            5 -> {
                w.fixed("PCStitch 5 Floss Palette!", 25).u16(colours.size).fixed("DMC       Anchor    Coates    ", 30).pstr("PCStitch Symbols").zeros(4)
                for ((code, name, rgb) in colours) w.rgba(rgb).fixed(code, 10).zeros(20).fixed(name, 50).u8('A'.code).u16(3).u16(1)
            }
            6 -> {
                w.fixed("PCStitch 6 Floss Palette!", 25).u16(0).fixed("DMC", 30).fixed("DMC", 10).u16(colours.size).pstr("PCStitch Symbols").zeros(4)
                for ((code, name, rgb) in colours) w.fixed(name, 30).rgba(rgb).fixed(code, 10).zeros(59).u16(3).u16(1).u16(1).fixed(name, 30).zeros(5).fixed("Black", 25)
            }
            else -> {
                w.fixed("PCStitch Floss Palette!!!", 25).zeros(4).u16(colours.size)
                for ((code, name, rgb) in colours) w.fixed("DMC", 33).fixed(code, 10).fixed(name, 30).zeros(4).rgba(rgb).zeros(81).fixed("PCStitch Symbols", 30).zeros(7).fixed(name, 30).rgba(rgb).fixed(code, 10).zeros(7)
            }
        }
        // Column by column: (0,0),(0,1) full 310; (1,0) full White, (1,1) half "/" White; column 2 empty.
        w.u16(2).u8(1).u8(1)
        w.u16(1).u8(2).u8(1)
        w.u16(1).u8(2).u8(7)
        w.u16(2).u8(0xFF).u8(0xFF)
        // One extra cell at (3,1) 1-based: a top-left quarter in 310 and a bottom-right quarter in White.
        w.u32(1).u16(3).u16(1).u8(1).u8(9).u8(2).u8(12).u8(0xFF).u8(0xFF).u8(0xFF).u8(0xFF)
        if (version >= 7) w.u32(1).u16(3).u16(3).u16(1) else w.u32(1).u16(3).u16(3).u8(1)
        // Backstitch from the top left of cell (1,1) to the centre of cell (2,2).
        w.u32(1).u16(1).u16(1).u16(1).u16(2).u16(2).u16(5)
        if (version >= 6) w.u16(2) else w.u8(2)
        w.zeros(8)
        return w.bytes()
    }

    @Test fun readsEveryVersion() {
        for (v in 5..7) {
            val bytes = build(v)
            assertEquals(FileKind.PCSTITCH, FormatDetector.detect(bytes, "sampler.dat"), "v$v")
            val p = PcStitchFormat.read(bytes)
            assertEquals("Little sampler", p.title, "v$v")
            assertEquals("Ann Designer", p.designer)
            assertEquals(3, p.width); assertEquals(2, p.height)
            assertEquals(16, p.fabricCount)
            assertEquals(listOf("DMC 310", "DMC White"), p.palette.map { it.thread.label })
            assertEquals(3, p.palette[0].strands)
            assertEquals(0, p.colorAt(0, 0)); assertEquals(0, p.colorAt(0, 1))
            assertEquals(1, p.colorAt(1, 0)); assertEquals(Pattern.EMPTY, p.colorAt(1, 1))
            assertEquals(Pattern.EMPTY, p.colorAt(2, 0))
            assertTrue(p.partials.any { it.x == 1 && it.y == 1 && it.kind == PartialKind.HALF_FORWARD && it.color == 1 })
            assertTrue(p.partials.any { it.x == 2 && it.y == 0 && it.kind == PartialKind.QUARTER_TOP_LEFT && it.color == 0 })
            assertTrue(p.partials.any { it.x == 2 && it.y == 0 && it.kind == PartialKind.QUARTER_BOTTOM_RIGHT && it.color == 1 })
            assertEquals(1, p.knots.size); assertEquals(1f, p.knots[0].x); assertEquals(1f, p.knots[0].y)
            val b = p.backstitches.single()
            assertEquals(listOf(0f, 0f, 1.5f, 1.5f), listOf(b.x1, b.y1, b.x2, b.y2))
            assertEquals(1, b.color)
            assertTrue(p.notes.contains("Start in the centre.\nUse 2 strands."), p.notes)
            assertTrue(!p.notes.contains("Arial"))
            if (v == 7) assertEquals(0xF0EADA, p.fabricColor)
        }
    }

    @Test fun importsThroughTheImportButton() {
        val r = PatternImporter.import(build(6), "Little_sampler.pat")
        assertIs<ImportResult.Success>(r)
        assertEquals(3, r.project.pattern.width)
    }

    @Test fun newerVersionsAskForAnExport() {
        val bytes = "PCStitch 11 Pattern File".toByteArray() + ByteArray(400)
        val r = PatternImporter.import(bytes, "roses.pat")
        assertIs<ImportResult.Failed>(r)
        assertTrue(r.message.contains("PCStitch 11") && r.message.contains("OXS"), r.message)
    }

    @Test fun cutShortFilesFailPolitely() {
        val bytes = build(5)
        assertFailsWith<PatternReadException> { PcStitchFormat.read(bytes.copyOf(bytes.size - 30)) }
        assertIs<ImportResult.Failed>(PatternImporter.import(bytes.copyOf(300), "x.pat"))
    }
}
