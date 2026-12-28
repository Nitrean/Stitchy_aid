package io.github.nitrean.stitchyaid.ui.picture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import io.github.nitrean.stitchyaid.core.color.ColorMath
import io.github.nitrean.stitchyaid.core.model.KnotKind
import io.github.nitrean.stitchyaid.core.model.PartialKind
import io.github.nitrean.stitchyaid.core.model.Pattern

/** How the finished piece will look: full and part stitches, outlines, knots and beads, several pixels per stitch. */
fun stitchedBitmap(p: Pattern): Bitmap {
    val k = (1600 / maxOf(p.width, p.height)).coerceIn(4, 16)
    val bmp = Bitmap.createBitmap(p.width * k, p.height * k, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(0xFF000000.toInt() or p.fabricColor)
    fun rgb(color: Int) = 0xFF000000.toInt() or p.palette[color].thread.rgb
    val fill = Paint()
    for (y in 0 until p.height) for (x in 0 until p.width) {
        val c = p.colorAt(x, y)
        if (c < 0) {
            // A faint check shows where the fabric stays bare.
            if ((x + y) % 2 == 0) { fill.color = 0xFFE9E9E9.toInt(); canvas.drawRect(x * k.toFloat(), y * k.toFloat(), (x + 1f) * k, (y + 1f) * k, fill) }
            continue
        }
        fill.color = rgb(c)
        canvas.drawRect(x * k.toFloat(), y * k.toFloat(), (x + 1f) * k, (y + 1f) * k, fill)
    }
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    // A quarter next to a half of the same colour is a three-quarter stitch: together they fill a triangle.
    val quarters = p.partials.filter { it.kind != PartialKind.HALF_FORWARD && it.kind != PartialKind.HALF_BACK }.associateBy { Triple(it.x, it.y, it.color) }
    for (s in p.partials) {
        val l = s.x * k.toFloat(); val t = s.y * k.toFloat(); val r = l + k; val b = t + k
        shape.color = rgb(s.color); line.color = rgb(s.color)
        fun triangle(kind: PartialKind) {
            val path = Path()
            when (kind) {
                PartialKind.QUARTER_TOP_LEFT -> { path.moveTo(l, t); path.lineTo(r, t); path.lineTo(l, b) }
                PartialKind.QUARTER_TOP_RIGHT -> { path.moveTo(l, t); path.lineTo(r, t); path.lineTo(r, b) }
                PartialKind.QUARTER_BOTTOM_LEFT -> { path.moveTo(l, t); path.lineTo(l, b); path.lineTo(r, b) }
                else -> { path.moveTo(r, t); path.lineTo(r, b); path.lineTo(l, b) }
            }
            path.close()
            canvas.drawPath(path, shape)
        }
        if (s.kind == PartialKind.HALF_FORWARD || s.kind == PartialKind.HALF_BACK) {
            if (Triple(s.x, s.y, s.color) in quarters) continue
            line.strokeWidth = k * 0.4f
            if (s.kind == PartialKind.HALF_FORWARD) canvas.drawLine(l + 1, b - 1, r - 1, t + 1, line) else canvas.drawLine(l + 1, t + 1, r - 1, b - 1, line)
        } else triangle(s.kind)
    }
    line.strokeWidth = maxOf(2f, k * 0.28f)
    for (b in p.backstitches) {
        line.color = rgb(b.color)
        canvas.drawLine(b.x1 * k, b.y1 * k, b.x2 * k, b.y2 * k, line)
    }
    for (n in p.knots) {
        val rgb = p.palette[n.color].thread.rgb
        shape.color = 0xFF000000.toInt() or rgb
        canvas.drawCircle(n.x * k, n.y * k, k * 0.42f, shape)
        if (n.kind == KnotKind.BEAD) {
            shape.color = 0xFF000000.toInt() or ColorMath.tint(rgb, 0.7f)
            canvas.drawCircle((n.x - 0.12f) * k, (n.y - 0.12f) * k, k * 0.14f, shape)
        }
    }
    return bmp
}
