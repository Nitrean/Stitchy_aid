package io.github.nitrean.stitchyaid.core.scan

import io.github.nitrean.stitchyaid.core.model.ThreadColor
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog

/**
 * Reads the colour key of a PDF pattern from its text: the list of thread numbers
 * the chart needs. Only numbers that look like part of a key count (next to "DMC"
 * or the thread's own colour name), so page numbers and sizes are left out.
 */
object KeyFinder {
    private val token = Regex("""(?i)(?<![\w.,])(B5200|blanc|white|ecru|\d{1,4}[A-Za-z]?)(?![\w.,]\d)""")

    fun find(text: String, catalog: ThreadCatalog = ThreadCatalog.DMC): List<ThreadColor> {
        val found = LinkedHashMap<String, ThreadColor>()
        // Inside a key table (after a heading line that mentions DMC, a key or a legend), short rows count too.
        var inKey = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) { inKey = false; continue }
            val lower = line.lowercase()
            if ("page" in lower || "©" in line || "copyright" in lower) continue
            val heading = token.findAll(line).none { m -> catalog.find(m.value) != null } &&
                listOf("dmc", "key", "legend", "floss", "thread").any { it in lower }
            if (heading) { inKey = true; continue }
            if (line.length > 50) inKey = false
            val saysDmc = "dmc" in lower || inKey
            for (m in token.findAll(line)) {
                val t = m.value
                val thread = when (t.lowercase()) {
                    "blanc", "white" -> catalog.find("White")
                    else -> catalog.find(t)
                } ?: continue
                val isWord = t.first().isLetter() && t.lowercase() != "b5200"
                val nameInLine = thread.name.lowercase().split(' ', '-', '/').filter { it.length >= 3 }.any { it in lower.replace(t.lowercase(), "") }
                val ok = when {
                    isWord -> saysDmc || line.length <= 25
                    t.length <= 2 -> nameInLine || (saysDmc && line.length <= 40)
                    else -> saysDmc || nameInLine
                }
                if (ok) found.putIfAbsent(thread.code, thread)
            }
        }
        return found.values.toList()
    }
}
