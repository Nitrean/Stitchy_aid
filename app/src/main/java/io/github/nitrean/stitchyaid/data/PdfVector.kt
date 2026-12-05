package io.github.nitrean.stitchyaid.data

import android.content.Context
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDTrueTypeFont
import com.tom_roush.pdfbox.pdmodel.font.PDVectorFont
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import com.tom_roush.pdfbox.util.Vector
import io.github.nitrean.stitchyaid.core.pdf.VFill
import io.github.nitrean.stitchyaid.core.pdf.VGlyph
import io.github.nitrean.stitchyaid.core.pdf.VStroke
import io.github.nitrean.stitchyaid.core.pdf.VectorPage
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Reads what each page of a PDF draws (filled shapes, lines and characters) so the chart can be
 * rebuilt exactly. Needlework's own reader on top of PDFBox's page parser.
 */
object PdfVector {
    @Volatile private var ready = false

    class Document(val pages: List<VectorPage>, val text: String?)

    fun read(context: Context, bytes: ByteArray, maxPages: Int = 60): Document? = runCatching {
        if (!ready) { PDFBoxResourceLoader.init(context.applicationContext); ready = true }
        PDDocument.load(bytes).use { doc ->
            val pages = ArrayList<VectorPage>()
            for (i in 0 until minOf(doc.numberOfPages, maxPages)) {
                val page = doc.getPage(i)
                val c = Collector(page, i)
                runCatching { c.processPage(page) }
                pages += c.result()
            }
            val text = runCatching { PDFTextStripper().apply { sortByPosition = true }.getText(doc) }.getOrNull()
            Document(pages, text)
        }
    }.getOrNull()

    private class Collector(page: PDPage, private val index: Int) : PDFGraphicsStreamEngine(page) {
        private val box = page.cropBox
        private val left = box.lowerLeftX
        private val top = box.upperRightY
        private val fills = ArrayList<VFill>()
        private val strokes = ArrayList<VStroke>()
        private val glyphs = ArrayList<VGlyph>()
        private val subpaths = ArrayList<ArrayList<Float>>()
        private var current: ArrayList<Float>? = null
        private val point = PointF()
        private var count = 0

        fun result() = VectorPage(index, box.width, box.height, fills, strokes, glyphs)

        // Points arrive in PDF space (y up); the chart reader wants y down from the top-left corner.
        private fun px(x: Float) = x - left
        private fun py(y: Float) = top - y

        private fun full() = count > MAX_ITEMS

        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            val sp = arrayListOf(p0.x, p0.y, p1.x, p1.y, p2.x, p2.y, p3.x, p3.y, p0.x, p0.y)
            subpaths += sp
            current = null
            point.set(p0.x, p0.y)
        }

        override fun drawImage(pdImage: PDImage) {}
        override fun clip(windingRule: Path.FillType) {}
        override fun shadingFill(shadingName: COSName) {}

        override fun moveTo(x: Float, y: Float) {
            val sp = arrayListOf(x, y)
            subpaths += sp
            current = sp
            point.set(x, y)
        }

        override fun lineTo(x: Float, y: Float) {
            val sp = current ?: arrayListOf(point.x, point.y).also { subpaths += it; current = it }
            sp += x; sp += y
            point.set(x, y)
        }

        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            // Curves become short straight pieces.
            val x0 = point.x; val y0 = point.y
            for (k in 1..8) {
                val t = k / 8f; val u = 1 - t
                lineTo(
                    u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3,
                    u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3,
                )
            }
        }

        override fun getCurrentPoint(): PointF = PointF(point.x, point.y)

        override fun closePath() {
            val sp = current ?: return
            if (sp.size >= 2) { sp += sp[0]; sp += sp[1] }
            point.set(sp[0], sp[1])
        }

        override fun endPath() { subpaths.clear(); current = null }

        override fun strokePath() { addStrokes(); endPath() }

        override fun fillPath(windingRule: Path.FillType) { addFills(); endPath() }

        override fun fillAndStrokePath(windingRule: Path.FillType) { addFills(); addStrokes(); endPath() }

        private fun colour(stroking: Boolean): Int = runCatching {
            val c = if (stroking) graphicsState.strokingColor else graphicsState.nonStrokingColor
            c.toRGB() and 0xFFFFFF
        }.getOrDefault(0)

        private fun addFills() {
            if (full()) return
            val rgb = colour(false)
            for (sp in subpaths) {
                val n = sp.size / 2
                if (n < 3) continue
                // Drop the repeated closing point.
                val m = if (n > 3 && sp[0] == sp[sp.size - 2] && sp[1] == sp[sp.size - 1]) n - 1 else n
                val xs = FloatArray(m) { px(sp[it * 2]) }
                val ys = FloatArray(m) { py(sp[it * 2 + 1]) }
                fills += VFill(xs, ys, rgb); count++
            }
        }

        private fun addStrokes() {
            if (full()) return
            val rgb = colour(true)
            val ctm = graphicsState.currentTransformationMatrix
            val scale = (abs(ctm.scalingFactorX) + abs(ctm.scalingFactorY)) / 2
            val width = max(0.3f, graphicsState.lineWidth * scale)
            for (sp in subpaths) {
                val n = sp.size / 2
                for (k in 1 until n) {
                    val x1 = px(sp[(k - 1) * 2]); val y1 = py(sp[(k - 1) * 2 + 1])
                    val x2 = px(sp[k * 2]); val y2 = py(sp[k * 2 + 1])
                    if (x1 == x2 && y1 == y2) continue
                    strokes += VStroke(x1, y1, x2, y2, width, rgb); count++
                }
            }
        }

        @Deprecated("PDFBox calls this for every character")
        override fun showGlyph(textRenderingMatrix: Matrix, font: PDFont, code: Int, unicode: String?, displacement: Vector) {
            if (!full()) runCatching { addGlyph(textRenderingMatrix, font, code, unicode) }
            @Suppress("DEPRECATION")
            super.showGlyph(textRenderingMatrix, font, code, unicode, displacement)
        }

        private fun addGlyph(trm: Matrix, font: PDFont, code: Int, unicode: String?) {
            val sx = trm.scalingFactorX; val sy = trm.scalingFactorY
            val ox = trm.translateX; val oy = trm.translateY
            var gx0: Float; var gx1: Float; var gy0: Float; var gy1: Float
            val bounds = (font as? PDVectorFont)?.let { vf ->
                runCatching {
                    val r = RectF()
                    vf.getPath(code).computeBounds(r, true)
                    r
                }.getOrNull()
            }
            if (bounds != null && !bounds.isEmpty) {
                // Glyph outlines are in 1000ths of the font size; TrueType fonts use their own units.
                var k = 1f / 1000f
                if (font is PDTrueTypeFont) runCatching { k = 1f / font.trueTypeFont.unitsPerEm }
                else if (max(abs(bounds.top), abs(bounds.bottom)) > 1500f) k = 1f / 2048f
                gx0 = bounds.left * k; gx1 = bounds.right * k; gy0 = bounds.top * k; gy1 = bounds.bottom * k
            } else {
                // No outline (or a space): use the advance width and the font's usual height.
                val adv = runCatching { font.getWidth(code) / 1000f }.getOrDefault(0.6f)
                if (adv <= 0f) return
                gx0 = 0f; gx1 = adv; gy0 = 0f; gy1 = 0.7f
            }
            val x0 = px(ox + gx0 * sx); val x1 = px(ox + gx1 * sx)
            val yA = py(oy + gy0 * sy); val yB = py(oy + gy1 * sy)
            val w = abs(x1 - x0); val h = abs(yB - yA)
            if (w <= 0f || h <= 0f) return
            val name = (font.name ?: "font${System.identityHashCode(font)}").substringAfter('+')
            glyphs += VGlyph(minOf(x0, x1), minOf(yA, yB), w, h, unicode.orEmpty(), "$name|$code", colour(false))
            count++
        }

        companion object {
            const val MAX_ITEMS = 600_000
        }
    }

    @Suppress("unused")
    private fun len(x: Float, y: Float) = sqrt(x * x + y * y)
}
