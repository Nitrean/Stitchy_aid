package io.github.nitrean.stitchyaid.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.DayProgress
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.ui.theme.StitchyTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Draws every main screen of Needlework without a phone, as it looks on one screen size, checks
 * the main buttons are on screen, and saves a picture of each to app/build/screenshots.
 * The subclasses below pick the size: a phone, an open foldable (both ways round) and a tablet.
 */
abstract class ScreenTest(private val sizeName: String) {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var vm: AppViewModel
    private lateinit var started: Project

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<StitchyApp>()
        // Every test starts from the same projects: one half stitched, one not started.
        val now = System.currentTimeMillis()
        val today = History.today(now)
        val cat = PatternImporter.newProject(DemoPatterns.find("cat")!!.pattern, now - 40 * 86_400_000L, "Ginger cat")
        val tracker = ProgressTracker(cat)
        val half = cat.pattern.cells.indices.filter { cat.pattern.cells[it] >= 0 }.let { it.take(it.size / 2) }
        tracker.mark(half.toIntArray(), true)
        val history = (0 until 20).map { d -> DayProgress(today - 30 + d, (half.size * (d + 1)) / 20, minutes = 35) }
        started = tracker.writeTo(cat, now).copy(
            history = history,
            dailyGoal = 50,
            plan = cat.plan.copy(confirmed = true),
        )
        val cottage = PatternImporter.newProject(DemoPatterns.find("cottage")!!.pattern, now - 1000, "Cottage")
        runBlocking {
            app.repository.save(started)
            app.repository.save(cottage)
        }
        app.getSharedPreferences("navigation", 0).edit().clear().commit()
        vm = AppViewModel(app)
        compose.setContent { StitchyTheme(dark = false) { StitchyRoot(vm) } }
        // Loading reads files on a background thread and finishes on the main thread: keep the
        // main thread's queue moving while waiting, or the last step can sit there unrun.
        compose.waitUntil(60_000) {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (!vm.store.loaded) Thread.sleep(20)
            vm.store.loaded
        }
        compose.waitForIdle()
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        File(dir, "$sizeName-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text, substring = true).onFirst().assertIsDisplayed()

    @Test
    fun home() {
        shows("Continue stitching")
        shows("Ginger cat")
        shoot("home")
    }

    @Test
    fun project() {
        compose.runOnUiThread { vm.nav.openProject(started.id) }
        shows("Continue stitching")
        shoot("project")
    }

    @Test
    fun stitcher() {
        compose.runOnUiThread { vm.nav.openProject(started.id); vm.stitching.open(started.id) }
        compose.waitForIdle()
        shows("Undo")
        shoot("stitcher")
    }

    @Test
    fun stitcherFirstTime() {
        val cottage = vm.store.all.first { it.pattern.title == "Cottage" }
        compose.runOnUiThread { vm.nav.openProject(cottage.id); vm.stitching.open(cottage.id) }
        compose.waitForIdle()
        assertTrue(vm.stitching.session!!.showStartGuide)
        shoot("stitcher-first-time")
    }

    @Test
    fun marking() {
        compose.runOnUiThread { vm.nav.openProject(started.id); vm.stitching.open(started.id) }
        compose.waitForIdle()
        val session = vm.stitching.session!!
        val before = session.tracker.doneStitches
        val p = session.project.pattern
        val cell = p.cells.indices.first { p.cells[it] >= 0 && !session.tracker.isDone(it) }
        compose.runOnUiThread { vm.stitching.tap(cell % p.width + 0.5f, cell / p.width + 0.5f, 0.2f) }
        assertEquals(before + 1, session.tracker.doneStitches)
        compose.runOnUiThread { vm.stitching.undo() }
        assertEquals(before, session.tracker.doneStitches)
    }

    @Test
    fun editor() {
        compose.runOnUiThread { vm.nav.openProject(started.id); vm.editing.open(started.id) }
        compose.waitForIdle()
        shows("Undo")
        shoot("fix-or-recolour")
    }

    @Test
    fun threads() {
        compose.runOnUiThread { vm.nav.openLibrary() }
        compose.waitForIdle()
        shoot("threads")
    }

    @Test
    fun settings() {
        compose.runOnUiThread { vm.nav.openSettings() }
        compose.waitForIdle()
        shoot("settings")
    }

    @Test
    fun freePatterns() {
        compose.runOnUiThread { vm.nav.openDemos() }
        compose.waitForIdle()
        shows("Little heart")
        shoot("free-patterns")
    }
}
