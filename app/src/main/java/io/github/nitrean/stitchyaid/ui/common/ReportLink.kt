package io.github.nitrean.stitchyaid.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import io.github.nitrean.stitchyaid.ui.Report

/**
 * "Report it": opens a new GitHub issue for a pattern that wouldn't open, already filled in with
 * what kind of file it was and what went wrong. The file itself stays on the phone; the stitcher
 * can attach it to the issue if they are happy to share it.
 */
object ReportLink {
    private const val NEW_ISSUE = "https://github.com/Nitrean/Stitchy_aid/issues/new"

    fun url(context: Context, report: Report): String {
        val ext = report.fileName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotBlank() && it.length <= 10 } ?: "unknown"
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
        val title = "A .$ext pattern won't open"
        val body = buildString {
            appendLine("Needlework couldn't open a pattern file.")
            appendLine()
            appendLine("- Kind of file: .$ext")
            appendLine("- Size: ${sizeText(report.size)}")
            appendLine("- What Needlework said: ${report.problem}")
            appendLine("- Needlework version: $version")
            appendLine("- Android: ${Build.VERSION.RELEASE}")
            appendLine()
            appendLine("Where is the pattern from (designer or shop)?")
            appendLine()
            appendLine("If you are happy to share the pattern, attach it here so it can be fixed. Please only attach patterns you are allowed to share.")
        }
        return "$NEW_ISSUE?title=${Uri.encode(title)}&body=${Uri.encode(body)}&labels=${Uri.encode("import")}"
    }

    fun open(context: Context, report: Report) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url(context, report))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun sizeText(bytes: Int): String = when {
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
        else -> "${(bytes + 1023) / 1024} KB"
    }
}
