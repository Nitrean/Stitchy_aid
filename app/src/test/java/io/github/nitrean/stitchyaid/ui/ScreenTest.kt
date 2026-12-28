package io.github.nitrean.stitchyaid.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.graphics.withTranslation
import androidx.test.core.app.ApplicationProvider
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.model.DayProgress
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.data.SquareSize
import io.github.nitrean.stitchyaid.data.TextSize
import io.github.nitrean.stitchyaid.data.ThemeChoice
import io.github.nitrean.stitchyaid.ui.app.SettingsSection
import io.github.nitrean.stitchyaid.ui.theme.StitchyTheme
import io.github.nitrean.stitchyaid.ui.scan.ScanStep
import java.io.ByteArrayOutputStream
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
        app.getSharedPreferences("settings", 0).edit().clear().putBoolean("seeingAsked", true).commit()
        vm = AppViewModel(app)
        compose.setContent { StitchyTheme(vm.settings) { StitchyRoot(vm) } }
        // Loading reads files on a background thread and finishes on the main thread: keep the
        // main thread's queue moving while waiting, or the last step can sit there unrun.
        compose.waitUntil(60_000) {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (!vm.store.loaded) Thread.sleep(20)
            vm.store.loaded
        }
        compose.waitForIdle()
    }

    /** Every open window: the app's own and any sheet or dialog over it. */
    private fun shoot(name: String) {
        compose.waitForIdle()
        val main = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(main.width, main.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        for (view in WindowInspector.getGlobalWindowViews()) {
            if (view !== main) canvas.drawColor(0x66000000)
            val at = IntArray(2).also(view::getLocationOnScreen)
            canvas.withTranslation(at[0].toFloat(), at[1].toFloat()) { view.draw(this) }
        }
        val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
        File(dir, "$sizeName-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openStitcher() {
        compose.runOnUiThread { vm.nav.openProject(started.id); vm.stitching.open(started.id) }
        compose.waitForIdle()
        // The plan is worked out on a background thread a moment after opening.
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (!vm.stitching.session!!.planReady) Thread.sleep(20)
            vm.stitching.session!!.planReady
        }
    }

    private fun tap(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }

    /** The largest words, bold, the strongest contrast, big symbols and squares, and zoom buttons. */
    private fun seeEverythingBig() = compose.runOnUiThread {
        vm.settings.changeTextSize(TextSize.LARGEST)
        vm.settings.changeBoldText(true)
        vm.settings.changeHighContrast(true)
        vm.settings.changeBigSymbols(true)
        vm.settings.changeStrongGrid(true)
        vm.settings.changeSquareSize(SquareSize.entries.last())
        vm.settings.changeZoomButtons(true)
    }

    private fun shows(text: String) = compose.onAllNodesWithText(text, substring = true).onFirst().assertIsDisplayed()

    @Test
    fun home() {
        shows("Continue")
        shows("Ginger cat")
        for (place in listOf("Patterns", "Add", "Threads", "Settings")) shows(place)
        shoot("home")
        seeEverythingBig()
        for (place in listOf("Patterns", "Add", "Threads", "Settings")) shows(place)
        shoot("home-big")
    }

    @Test
    fun firstOpenAsksAboutTheWords() {
        compose.runOnUiThread { vm.settings.changeSeeingAsked(false) }
        shoot("easier-to-see")
        seeEverythingBig()
        shoot("easier-to-see-big")
    }

    @Test
    fun project() {
        compose.runOnUiThread { vm.nav.openProject(started.id) }
        shows("Continue")
        for (tab in listOf("Progress", "Colours", "Diary", "Details")) {
            tap(tab)
            shows("Continue")
            shoot("project-${tab.lowercase()}")
        }
        seeEverythingBig()
        shows("Continue")
        shoot("project-big")
    }

    @Test
    fun stitcher() {
        openStitcher()
        shows("Undo")
        shoot("stitcher")
        for (pane in listOf("Plan", "Tools", "Colours")) {
            tap(pane)
            shoot("stitcher-${pane.lowercase()}")
            // On a phone the pane opens over the chart; on a wide screen it is a tab.
            compose.onAllNodesWithText("Close").fetchSemanticsNodes().firstOrNull()?.let { tap("Close") }
        }
    }

    @Test
    fun stitcherEasierToSee() {
        openStitcher()
        seeEverythingBig()
        shows("Undo")
        val session = vm.stitching.session!!
        compose.runOnUiThread { session.highlight = session.plan.first().color.coerceAtLeast(0) }
        // With little room the Now line steps aside for the chart; Plan has the same button.
        if (compose.onAllNodesWithText("Show me").fetchSemanticsNodes().isEmpty()) tap("Plan")
        tap("Show me")
        shoot("stitcher-big")
        compose.runOnUiThread { vm.settings.changeTheme(ThemeChoice.DARK) }
        shoot("stitcher-big-dark")
    }

    @Test
    fun dark() {
        compose.runOnUiThread { vm.settings.changeTheme(ThemeChoice.DARK) }
        shoot("home-dark")
        openStitcher()
        shoot("stitcher-dark")
    }

    @Test
    fun markingAnAreaAndFullScreen() {
        openStitcher()
        val session = vm.stitching.session!!
        compose.runOnUiThread { session.panelOpen = false; vm.stitching.startAreaSelection() }
        shoot("stitcher-area")
        compose.runOnUiThread { vm.stitching.cancelTool(); session.fullScreen = true; session.highlight = 0 }
        shoot("stitcher-full-screen")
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
    fun editorTabs() {
        compose.runOnUiThread { vm.nav.openProject(started.id); vm.editing.open(started.id) }
        compose.waitForIdle()
        tap("Rows")
        shoot("fix-or-recolour-rows")
        tap("Pattern")
        shoot("fix-or-recolour-pattern")
        seeEverythingBig()
        shows("Undo")
        shoot("fix-or-recolour-big")
    }

    @Test
    fun threads() {
        compose.runOnUiThread { vm.nav.openLibrary() }
        compose.waitForIdle()
        shoot("threads")
        seeEverythingBig()
        shoot("threads-big")
    }

    @Test
    fun settings() {
        compose.runOnUiThread { vm.nav.openSettings() }
        compose.waitForIdle()
        shoot("settings")
        for (section in SettingsSection.entries) {
            compose.runOnUiThread { vm.nav.openSettings(); vm.nav.openSettings(section) }
            shoot("settings-${section.name.lowercase()}")
        }
        seeEverythingBig()
        compose.runOnUiThread { vm.nav.openSettings(SettingsSection.SEEING) }
        shoot("settings-big")
    }

    @Test
    fun addPattern() {
        compose.runOnUiThread { vm.nav.openAdd() }
        compose.waitForIdle()
        shows("Little heart")
        shoot("add")
        seeEverythingBig()
        shoot("add-big")
    }

    @Test
    fun scanner() {
        compose.runOnUiThread { vm.importing.openScanner() }
        compose.waitForIdle()
        shoot("scan-start")
        // A drawn chart of 20 by 20 squares, as a photo would give it.
        val chart = Bitmap.createBitmap(440, 440, Bitmap.Config.ARGB_8888)
        Canvas(chart).apply {
            drawColor(-1)
            val paint = Paint()
            for (y in 0 until 20) for (x in 0 until 20) {
                paint.color = if ((x + y) % 3 == 0) 0xFFC82838.toInt() else 0xFF2E7D4F.toInt()
                drawRect(20f + x * 20, 20f + y * 20, 40f + x * 20, 40f + y * 20, paint)
            }
            paint.color = 0xFF000000.toInt()
            for (i in 0..20) {
                drawLine(20f + i * 20, 20f, 20f + i * 20, 420f, paint)
                drawLine(20f, 20f + i * 20, 420f, 20f + i * 20, paint)
            }
        }
        val png = ByteArrayOutputStream().also { chart.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val session = vm.importing.scan!!
        assertTrue(runBlocking { session.addPicture(png) })
        compose.waitUntil(30_000) {
            // The scan starts a moment after the last change: let that moment pass.
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(50, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (session.resultBitmap == null) Thread.sleep(20)
            session.resultBitmap != null
        }
        assertEquals(20, session.settings.across)
        for (step in ScanStep.entries) {
            compose.runOnUiThread { session.step = step }
            shoot("scan-${step.name.lowercase()}")
        }
        seeEverythingBig()
        compose.runOnUiThread { session.step = ScanStep.GRID }
        shoot("scan-big")
        tap("Full screen")
        shoot("scan-full-screen")
    }
}
