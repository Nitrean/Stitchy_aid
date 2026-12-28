package io.github.nitrean.stitchyaid.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nitrean.stitchyaid.core.model.Pattern
import kotlin.math.max

/**
 * A picture filling the whole screen. Pinch to zoom, drag to move, double tap to zoom in or back out.
 * Used for patterns and for scan results.
 */
@Composable
fun FullScreenPreview(image: ImageBitmap, title: String, onClose: () -> Unit, pixelated: Boolean = true) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Surface(Modifier.fillMaxSize(), color = Color(0xFF14201B)) {
            Box(Modifier.fillMaxSize()) {
                Image(
                    image,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    filterQuality = if (pixelated) FilterQuality.None else FilterQuality.Medium,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 40f)
                                offset = if (scale == 1f) Offset.Zero else offset + pan
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                if (scale > 1.5f) { scale = 1f; offset = Offset.Zero } else scale = 3f
                            })
                        }
                        .graphicsLayer {
                            scaleX = scale; scaleY = scale
                            translationX = offset.x; translationY = offset.y
                        },
                )
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).widthIn(max = 560.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ControlButton("Whole picture", Icons.Filled.FitScreen, Modifier.weight(1f)) { scale = 1f; offset = Offset.Zero }
                    ControlButton("Close", Icons.Filled.Close, Modifier.weight(1f), onClick = onClose)
                }
            }
        }
    }
}

/** Full screen view of a pattern, done stitches in full colour and the rest faded. */
@Composable
fun PatternPreview(p: Pattern, key: Any, done: LongArray?, doneParts: LongArray?, onClose: () -> Unit) {
    val image = remember(key) { patternBitmap(p, done, doneParts).asImageBitmap() }
    FullScreenPreview(image, p.title, onClose)
}
