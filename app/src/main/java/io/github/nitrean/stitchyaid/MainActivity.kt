package io.github.nitrean.stitchyaid

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import io.github.nitrean.stitchyaid.ui.common.ConfirmDialog
import io.github.nitrean.stitchyaid.ui.AppViewModel
import io.github.nitrean.stitchyaid.ui.StitchyRoot
import io.github.nitrean.stitchyaid.ui.theme.StitchyTheme
import io.github.nitrean.stitchyaid.data.ThemeChoice
import androidx.compose.foundation.isSystemInDarkTheme
import io.github.nitrean.stitchyaid.update.AppUpdater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()
    private val updater: AppUpdater get() = (application as StitchyApp).updater

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIncoming(intent)
        setContent {
            val dark = when (viewModel.settings.theme) {
                ThemeChoice.LIGHT -> false
                ThemeChoice.DARK -> true
                ThemeChoice.SYSTEM -> isSystemInDarkTheme()
            }
            StitchyTheme(dark = dark) {
                StitchyRoot(viewModel)
                updater.ready?.let { u ->
                    ConfirmDialog(
                        title = "Update ready",
                        text = "${u.versionName} has been downloaded. Install it now? Your projects and progress are kept.",
                        confirmText = "Install",
                        cancelText = "Later",
                        onConfirm = { viewModel.saveNow(); updater.install() },
                        onCancel = updater::later,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.stitching.setForeground(true)
        lifecycleScope.launch { updater.checkIfDue() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    override fun onStop() {
        super.onStop()
        viewModel.stitching.setForeground(false)
        viewModel.saveNow()
    }

    /** A file opened with or shared to Needlework from another app. */
    private fun handleIncoming(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        if (uri != null) viewModel.importing.importFile(uri)
    }
}
