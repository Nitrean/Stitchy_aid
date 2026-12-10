package io.github.nitrean.stitchyaid.core

import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.KnotKind
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.Pattern
import org.w3c.dom.Element
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Writes a pattern as an OXS file, for tests only: it round-trips the OXS reader. Needlework
 * itself never saves patterns in other programs' formats (see docs/ARCHITECTURE.md).
 */
object OxsWriter {
    fun write(pattern: Pattern): ByteArray {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val chart = doc.createElement("chart").also { doc.appendChild(it) }
        fun el(parent: Element, name: String, vararg attrs: Pair<String, Any>): Element =
            doc.createElement(name).also { e -> attrs.forEach { (k, v) -> e.setAttribute(k, v.toString()) }; parent.appendChild(e) }

        el(chart, "format", "comments01" to "Designed to allow interchange of basic pattern data between any cross stitch style software",
            "comments02" to "the 'properties' section establishes size, copyright, authorship and software used")
        el(chart, "properties",
            "oxsversion" to "1.0", "software" to "Needlework tests", "software_version" to "1",
            "chartheight" to pattern.height, "chartwidth" to pattern.width,
            "charttitle" to pattern.title, "author" to pattern.designer, "copyright" to "",
            "instructions" to pattern.notes, "stitchesperinch" to pattern.fabricCount, "stitchesperinch_y" to pattern.fabricCount,
            "palettecount" to pattern.palette.size + 1)
        val pal = el(chart, "palette")
        el(pal, "palette_item", "index" to 0, "number" to "cloth", "name" to "cloth", "color" to ColorMath.toHex(pattern.fabricColor),
            "printcolor" to ColorMath.toHex(pattern.fabricColor), "blendcolor" to "nil", "comments" to "aida", "strands" to 2, "symbol" to "0")
        pattern.palette.forEachIndexed { i, p ->
            el(pal, "palette_item", "index" to i + 1, "number" to "${p.thread.brand} ${p.thread.code}".trim(), "name" to p.thread.name,
                "color" to ColorMath.toHex(p.thread.rgb), "printcolor" to ColorMath.toHex(p.thread.rgb), "blendcolor" to "nil",
                "strands" to p.strands, "symbol" to p.symbol)
        }
        val full = el(chart, "fullstitches")
        for (y in 0 until pattern.height) for (x in 0 until pattern.width) {
            val c = pattern.colorAt(x, y)
            if (c >= 0) el(full, "stitch", "x" to x, "y" to y, "palindex" to c + 1)
        }
        val parts = el(chart, "partstitches")
        for (p in pattern.partials) {
            val (dir, first) = when (p.kind) {
                PartialKind.QUARTER_TOP_LEFT -> 1 to true
                PartialKind.QUARTER_BOTTOM_RIGHT -> 1 to false
                PartialKind.QUARTER_TOP_RIGHT -> 2 to true
                PartialKind.QUARTER_BOTTOM_LEFT -> 2 to false
                PartialKind.HALF_BACK -> 3 to true
                PartialKind.HALF_FORWARD -> 4 to true
            }
            el(parts, "partstitch", "x" to p.x, "y" to p.y,
                "palindex1" to if (first) p.color + 1 else 0, "palindex2" to if (first) 0 else p.color + 1, "direction" to dir)
        }
        val backs = el(chart, "backstitches")
        pattern.backstitches.forEachIndexed { i, b ->
            el(backs, "backstitch", "x1" to fmt(b.x1), "y1" to fmt(b.y1), "x2" to fmt(b.x2), "y2" to fmt(b.y2),
                "palindex" to b.color + 1, "objecttype" to "backstitch", "sequence" to i, "strands" to b.strands)
        }
        val orn = el(chart, "ornaments_inc_knots_and_beads")
        for (k in pattern.knots) {
            el(orn, "object", "x1" to fmt(k.x), "y1" to fmt(k.y), "palindex" to k.color + 1,
                "objecttype" to if (k.kind == KnotKind.BEAD) "bead" else "knot")
        }
        el(chart, "commentboxes")

        val out = StringWriter()
        TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }.transform(DOMSource(doc), StreamResult(out))
        return out.toString().toByteArray(Charsets.UTF_8)
    }

    private fun fmt(f: Float): String = if (f == f.toInt().toFloat()) f.toInt().toString() else f.toString()


}
