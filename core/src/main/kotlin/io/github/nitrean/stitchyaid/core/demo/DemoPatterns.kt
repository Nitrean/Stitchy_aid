package io.github.nitrean.stitchyaid.core.demo

import io.github.nitrean.stitchyaid.core.model.Backstitch
import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Symbols
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog

/** A small pattern that comes with the app, to try things out with. */
class DemoPattern(val id: String, val title: String, val description: String, private val make: () -> Pattern) {
    val pattern: Pattern by lazy { make() }
}

/**
 * Patterns that come with Needlework. They are original designs made for the
 * app in classic beginner styles (well-known free patterns online are owned by
 * their designers and may not be shared inside an app), and are free to use
 * under the app's own licence.
 */
object DemoPatterns {
    val ALL: List<DemoPattern> = listOf(
        DemoPattern("heart", "Little heart", "A first project: one evening, 2 colours") {
            grid("Little heart", mapOf('X' to "321", 'H' to "3708"), """
                ...XXX...XXX...
                ..XXXXX.XXXXX..
                .XXHXXXXXXXXXX.
                .XHHXXXXXXXXXX.
                .XXXXXXXXXXXXX.
                ..XXXXXXXXXXX..
                ...XXXXXXXXX...
                ....XXXXXXX....
                .....XXXXX.....
                ......XXX......
                .......X.......
            """)
        },
        DemoPattern("strawberry", "Strawberry", "Bright and simple, 4 colours") {
            grid("Strawberry", mapOf('G' to "699", 'g' to "703", 'R' to "666", 'Y' to "726"), """
                .......G.G.......
                .....GGGGGGG.....
                ....GGgGGGgGG....
                ...RRGGRRRGGRR...
                ..RRRRRRRRRRRRR..
                ..RRYRRRRRYRRRR..
                ..RRRRRRYRRRRRR..
                ..RRRRRRRRRRYRR..
                ...RYRRRRRRRRR...
                ...RRRRRYRRRRR...
                ....RRRRRRRYR....
                ....RRYRRRRRR....
                .....RRRRRRR.....
                ......RRYRR......
                .......RRR.......
                ........R........
            """)
        },
        DemoPattern("cottage", "Cottage", "A little house with a garden, 9 colours") {
            grid("Cottage", mapOf(
                'R' to "920", 'S' to "413", 'W' to "712", 'B' to "813", 'D' to "433", 'd' to "725",
                'G' to "702", 'g' to "704", 'F' to "3708",
            ), """
                ..............SS.......
                ..........RRRRSSRRR....
                .........RRRRRRRRRRR...
                ........RRRRRRRRRRRRR..
                .......RRRRRRRRRRRRRRR.
                ......RRRRRRRRRRRRRRRRR
                .......WWWWWWWWWWWWWWW.
                .......WBBWWWWWWWWWBBW.
                .......WBBWWWWWWWWWBBW.
                .......WWWWWWDDDWWWWWW.
                .......WBBWWWDDDWWWBBW.
                .......WBBWWWDDdWWWBBW.
                .......WWWWWWDDDWWWWWW.
                ..F..F.WWWWWWDDDWWWWWW.F
                .FgF.gGGGGGGGGGGGGGGGGgF
                GGgGGgGGGgGGGGgGGGGgGGgG
            """)
        },
        DemoPattern("cat", "Ginger cat", "A friendly cat with backstitch whiskers, 6 colours") {
            val p = grid("Ginger cat", mapOf('O' to "976", 'o' to "975", 'k' to "310", 'P' to "3354", 'W' to "B5200"), """
                ..O.......O.........
                .OOO.....OOO........
                .OOOOOOOOOOO........
                .OOkOOOOOkOO........
                .OOOOOPOOOOO........
                .OOOWWWWWOOO........
                ..OOOOOOOOO.........
                ...OOOOOOO..........
                ..OOOOOOOOO.........
                .OOoOOOOOoOO........
                .OOOOOOOOOOO.....OO.
                .OOoOOWOOoOO....OO..
                .OOOOWWWOOOOO..OO...
                ..OOOWWWOOOOOOOO....
                ..WW.......WW.......
            """)
            val black = p.palette.indexOfFirst { it.thread.code == "310" }
            p.withBackstitches(listOf(
                Backstitch(1f, 5f, 4f, 5.5f, black), Backstitch(1f, 6.5f, 4f, 6f, black),
                Backstitch(8f, 5.5f, 11f, 5f, black), Backstitch(8f, 6f, 11f, 6.5f, black),
            ))
        },
        DemoPattern("sampler", "Home sampler", "A classic sampler with letters and hearts, 3 colours") { sampler() },
    )

    fun find(id: String): DemoPattern? = ALL.firstOrNull { it.id == id }

    /** Builds a pattern from rows of characters; '.' is unstitched. */
    private fun grid(title: String, colors: Map<Char, String>, art: String): Pattern {
        val rows = art.trimIndent().lines().filter { it.isNotBlank() }
        val width = rows.maxOf { it.length }
        val keys = colors.keys.toList()
        val symbols = Symbols.pick(keys.size)
        val palette = keys.mapIndexed { i, k ->
            val thread = ThreadCatalog.DMC.find(colors.getValue(k)) ?: error("Unknown DMC ${colors[k]}")
            PaletteEntry(thread, symbols[i], 2)
        }
        val cells = IntArray(width * rows.size) { Pattern.EMPTY }
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch -> keys.indexOf(ch).takeIf { it >= 0 }?.let { cells[y * width + x] = it } }
        }
        return Pattern(title = title, width = width, height = rows.size, palette = palette, cells = cells,
            designer = "Needlework", notes = "A demo pattern that comes with Needlework.")
    }

    private fun Pattern.withBackstitches(lines: List<Backstitch>) = Pattern(
        title, width, height, palette, cells, partials, backstitches + lines, knots, designer, fabricCount, fabricColor, notes,
    )

    private val FONT = mapOf(
        'H' to listOf("X...X", "X...X", "X...X", "XXXXX", "X...X", "X...X", "X...X"),
        'O' to listOf(".XXX.", "X...X", "X...X", "X...X", "X...X", "X...X", ".XXX."),
        'M' to listOf("X...X", "XX.XX", "X.X.X", "X.X.X", "X...X", "X...X", "X...X"),
        'E' to listOf("XXXXX", "X....", "X....", "XXXX.", "X....", "X....", "XXXXX"),
    )
    private val HEART = listOf(".X.X.", "XXXXX", "XXXXX", ".XXX.", "..X..")

    private fun sampler(): Pattern {
        val w = 37; val h = 23
        val rows = Array(h) { CharArray(w) { '.' } }
        // Border with a one-stitch gap.
        for (x in 0 until w) { rows[0][x] = 'G'; rows[h - 1][x] = 'G' }
        for (y in 0 until h) { rows[y][0] = 'G'; rows[y][w - 1] = 'G' }
        // The word, centred.
        val word = "HOME"
        val textW = word.length * 5 + (word.length - 1) * 2
        var x0 = (w - textW) / 2
        for (ch in word) {
            FONT.getValue(ch).forEachIndexed { dy, line -> line.forEachIndexed { dx, c -> if (c == 'X') rows[4 + dy][x0 + dx] = 'B' } }
            x0 += 7
        }
        // Three hearts underneath.
        for (i in 0 until 3) {
            val hx = 7 + i * 10
            HEART.forEachIndexed { dy, line -> line.forEachIndexed { dx, c -> if (c == 'X') rows[14 + dy][hx + dx] = 'R' } }
        }
        val art = rows.joinToString("\n") { String(it) }
        return grid("Home sampler", mapOf('G' to "3346", 'B' to "813", 'R' to "321"), art)
    }
}
