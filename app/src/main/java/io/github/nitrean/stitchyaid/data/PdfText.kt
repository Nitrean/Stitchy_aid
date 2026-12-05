package io.github.nitrean.stitchyaid.data

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper

/** Reads the words in a PDF, to find its colour key. */
object PdfText {
    @Volatile private var ready = false

    /** All the text of the PDF, or null when it has none (a scanned PDF) or can't be read. */
    fun extract(context: Context, bytes: ByteArray): String? = runCatching {
        if (!ready) { PDFBoxResourceLoader.init(context.applicationContext); ready = true }
        PDDocument.load(bytes).use { doc ->
            PDFTextStripper().apply { sortByPosition = true }.getText(doc)
        }
    }.getOrNull()
}
