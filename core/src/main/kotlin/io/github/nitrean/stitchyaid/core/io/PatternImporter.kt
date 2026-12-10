package io.github.nitrean.stitchyaid.core.io

import io.github.nitrean.stitchyaid.core.model.Pattern
import io.github.nitrean.stitchyaid.core.model.Project
import java.util.UUID

/** What happened when a file was imported. Every message is plain language. */
sealed interface ImportResult {
    data class Success(val project: Project) : ImportResult
    /** A Needlework backup or saved project: merged with what's here, keeping the newer progress. */
    data class Restore(val backup: Backup.Contents) : ImportResult
    /** A picture or PDF of a pattern: it opens in the pattern scanner, which reads the chart. */
    data class OpenInScanner(val kind: FileKind) : ImportResult
    data class NotYetSupported(val kind: FileKind) : ImportResult {
        val message: String get() = when (kind) {
            FileKind.PCSTITCH -> "This is a PCStitch pattern, which Needlework can't open yet. Whoever has PCStitch can save it for you: File, then Export, then \"OXS\". Then add that file here."
            FileKind.WINSTITCH -> "This is a WinStitch or MacStitch pattern, which Needlework can't open yet. Whoever has WinStitch can save it for you: File, then Export, then \"OXS\". Then add that file here."
            else -> "Reading a ${kind.friendlyName} is coming in a later version of Needlework."
        }
    }
    data class Failed(val message: String) : ImportResult
}

/** One file type on the Import screen. */
data class ImportFormat(
    val kind: FileKind,
    val title: String,
    val description: String,
    val extensions: List<String>,
    val mimeTypes: List<String>,
    val readable: Boolean = true,
)

/** The file types people can pick on the Import screen, most common first. */
object ImportFormats {
    val ALL = listOf(
        ImportFormat(FileKind.OXS, "Cross stitch chart (.oxs)",
            "Open Cross Stitch files from Pattern Keeper, KG-Chart, Ursa, Cross Stitch Saga, Stitch Fiddle and others",
            listOf("oxs", "xml"), listOf("application/xml", "text/xml", "application/octet-stream")),
        ImportFormat(FileKind.PDF, "PDF pattern",
            "The scanner finds the chart page and the colour key",
            listOf("pdf"), listOf("application/pdf")),
        ImportFormat(FileKind.IMAGE, "Photo of a pattern",
            "Photos and screenshots of a chart (JPG, PNG, WebP, GIF, BMP, HEIC)",
            listOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic"), listOf("image/*")),
        ImportFormat(FileKind.CSV_GRID, "Colour grid spreadsheet (.csv)",
            "A chart saved as a spreadsheet, one DMC number per cell",
            listOf("csv", "tsv", "txt"), listOf("text/csv", "text/comma-separated-values", "text/tab-separated-values", "text/plain")),
        ImportFormat(FileKind.STITCHY_PROJECT, "Needlework backup (.stitchy)",
            "A project saved from Needlework or Stitchy Aid, with its progress",
            listOf("stitchy", "json"), listOf("application/json", "application/octet-stream")),
        ImportFormat(FileKind.BACKUP, "Needlework backup (.needlework)",
            "Patterns, progress, history and photos saved from Needlework on this or another device",
            listOf("needlework", "zip"), listOf("application/zip", "application/octet-stream")),
        ImportFormat(FileKind.PATTERN_MAKER, "Pattern Maker (.xsd)",
            "Charts from Pattern Maker for Cross Stitch, version 4",
            listOf("xsd"), listOf("application/octet-stream")),
        ImportFormat(FileKind.PCSTITCH, "PCStitch (.pat)",
            "Not readable yet: export it as OXS from PCStitch first",
            listOf("pat"), listOf("application/octet-stream"), readable = false),
        ImportFormat(FileKind.WINSTITCH, "WinStitch / MacStitch (.chart)",
            "Not readable yet: export it as OXS from WinStitch first",
            listOf("chart"), listOf("application/octet-stream"), readable = false),
    )
}

/** The single entry point behind Import: give it any file and it works out the rest. */
object PatternImporter {
    fun import(bytes: ByteArray, fileName: String?, now: Long = System.currentTimeMillis()): ImportResult {
        val title = titleFrom(fileName)
        return try {
            when (val kind = FormatDetector.detect(bytes, fileName)) {
                FileKind.OXS -> ImportResult.Success(newProject(OxsFormat.read(bytes, title), now, fileName))
                FileKind.PATTERN_MAKER -> ImportResult.Success(newProject(XsdFormat.read(bytes, title), now, fileName))
                FileKind.CSV_GRID -> ImportResult.Success(newProject(CsvGridFormat.read(bytes, title), now, fileName))
                FileKind.STITCHY_PROJECT -> {
                    // Keeps its id, so opening the same project saved on another device updates it instead of adding a copy.
                    val p = ProjectCodec.decode(bytes.toString(Charsets.UTF_8))
                    ImportResult.Restore(Backup.Contents(listOf(p.copy(deletedAt = null)), emptyMap(), now))
                }
                FileKind.BACKUP -> ImportResult.Restore(Backup.read(bytes))
                FileKind.IMAGE, FileKind.PDF -> ImportResult.OpenInScanner(kind)
                FileKind.UNKNOWN -> ImportResult.Failed("Needlework doesn't recognise this file. Try a cross stitch pattern file, a PDF pattern or a picture.")
                else -> ImportResult.NotYetSupported(kind)
            }
        } catch (e: PatternReadException) {
            ImportResult.Failed(e.message ?: "This file could not be read.")
        } catch (e: Exception) {
            ImportResult.Failed("This file could not be read. It may be damaged.")
        }
    }

    fun titleFrom(fileName: String?): String =
        fileName?.substringBeforeLast('.')?.replace('_', ' ')?.trim()?.ifBlank { null } ?: "My pattern"

    fun newProject(pattern: Pattern, now: Long, fileName: String? = null) = Project(
        id = UUID.randomUUID().toString(),
        pattern = pattern,
        createdAt = now,
        updatedAt = now,
        sourceFileName = fileName.orEmpty(),
    )
}
