package io.github.nitrean.stitchyaid.core.io

import io.github.nitrean.stitchyaid.core.model.PaletteEntry
import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Symbols
import io.github.nitrean.stitchyaid.core.threads.ThreadCatalog

/**
 * A chart saved as a spreadsheet: one row per chart row, one DMC number per cell
 * ("310", "DMC 310", "B5200", "Blanc"). Empty cells, "-" and "." stay unstitched.
 * Many free pattern generators and spreadsheets can save charts this way.
 */
object CsvGridFormat {
    private val EMPTY_TOKENS = setOf("", "-", ".", "_", "x0", "none", "empty")

    fun looksLikeGrid(text: String): Boolean {
        val rows = rows(text).take(20).toList()
        if (rows.size < 2) return false
        val tokens = rows.flatten().map { clean(it) }.filter { it !in EMPTY_TOKENS }
        if (tokens.size < 4) return false
        val known = tokens.count { ThreadCatalog.DMC.find(it) != null }
        return known * 10 >= tokens.size * 8
    }

    fun read(bytes: ByteArray, title: String): Pattern {
        val text = bytes.toString(Charsets.UTF_8).removePrefix("﻿")
        val rows = rows(text).toList()
        if (rows.isEmpty()) throw PatternReadException("This file has no chart in it.")
        val width = rows.maxOf { it.size }
        val height = rows.size
        if (width.toLong() * height > 4_000_000L) throw PatternReadException("This chart is too big to open.")
        val paletteIndex = LinkedHashMap<String, Int>()
        val entries = ArrayList<PaletteEntry>()
        val cells = IntArray(width * height) { Pattern.EMPTY }
        var unknown = 0
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, raw ->
                val token = clean(raw)
                if (token in EMPTY_TOKENS) return@forEachIndexed
                val thread = ThreadCatalog.DMC.find(token)
                if (thread == null) { unknown++; return@forEachIndexed }
                val idx = paletteIndex.getOrPut(thread.code) {
                    entries += PaletteEntry(thread, "", 2)
                    entries.size - 1
                }
                cells[y * width + x] = idx
            }
        }
        if (entries.isEmpty()) throw PatternReadException("No DMC thread numbers were found in this file.")
        val symbols = Symbols.pick(entries.size)
        return Pattern(
            title = title,
            width = width,
            height = height,
            palette = entries.mapIndexed { i, e -> e.copy(symbol = symbols[i]) },
            cells = cells,
            notes = if (unknown > 0) "$unknown cells had a thread number that isn't a DMC colour and were left empty." else "",
        )
    }

    private fun rows(text: String): Sequence<List<String>> {
        val lines = text.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }
        val sample = text.take(2000)
        val sep = when {
            sample.count { it == '\t' } > sample.count { it == ',' } -> '\t'
            sample.count { it == ';' } > sample.count { it == ',' } -> ';'
            else -> ','
        }
        return lines.map { line -> line.split(sep) }
    }

    private fun clean(token: String): String {
        val t = token.trim().trim('"').trim().lowercase().removePrefix("dmc").trim()
        // The thread list has no separate "Blanc"; B5200 (snow white) is the nearest.
        return if (t == "blanc" || t == "white") "b5200" else t
    }
}
