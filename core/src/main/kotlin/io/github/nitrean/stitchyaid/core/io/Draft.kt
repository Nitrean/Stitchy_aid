package io.github.nitrean.stitchyaid.core.io

import io.github.nitrean.stitchyaid.core.image.PictureSettings
import io.github.nitrean.stitchyaid.core.scan.ColourSettings
import io.github.nitrean.stitchyaid.core.scan.Quad
import io.github.nitrean.stitchyaid.core.scan.ScanSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Work that isn't a pattern yet: a photo being turned into one ([picture]) or a scan ([scan]), with
 * every choice made so far. The pictures themselves are files kept beside it, named here.
 */
@Serializable
data class Draft(val id: String, val savedAt: Long, val picture: PictureDraft? = null, val scan: ScanDraft? = null) {
    val title: String get() = picture?.title ?: scan?.title ?: ""

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }

        fun encode(draft: Draft): String = json.encodeToString(serializer(), draft)

        /** Null when [text] is damaged. */
        fun decode(text: String): Draft? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()?.takeIf { it.picture != null || it.scan != null }
    }
}

@Serializable
data class PictureDraft(
    val title: String,
    val file: String,
    val settings: PictureSettings,
    val onlyThreads: Set<String>? = null,
    /** The tab that was open, by its place. */
    val step: Int = 0,
)

/** Photos ([shots]), or one page of a PDF ([pdf], [page]) with the chart's corners in the only shot. */
@Serializable
data class ScanDraft(
    val title: String,
    val shots: List<Shot>,
    val pdf: String? = null,
    val page: Int = -1,
    val settings: ScanSettings = ScanSettings(),
    val colour: ColourSettings = ColourSettings(),
    val selected: Int = 0,
    val step: Int = 0,
) {
    /** [file] is empty for a PDF page. */
    @Serializable
    data class Shot(val file: String, val quad: Quad)
}
