package io.github.nitrean.stitchyaid.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Looper
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.withTranslation
import androidx.test.core.app.ApplicationProvider
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.core.image.BrushKind
import io.github.nitrean.stitchyaid.core.image.ColourEdit
import io.github.nitrean.stitchyaid.core.image.EditKind
import io.github.nitrean.stitchyaid.core.image.NormRect
import io.github.nitrean.stitchyaid.core.image.PictureSettings
import io.github.nitrean.stitchyaid.core.io.Draft
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.io.PictureDraft
import io.github.nitrean.stitchyaid.core.io.ScanDraft
import io.github.nitrean.stitchyaid.core.scan.Quad
import io.github.nitrean.stitchyaid.core.model.DayProgress
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.progress.History
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.data.SquareSize
import io.github.nitrean.stitchyaid.data.TextSize
import io.github.nitrean.stitchyaid.data.ThemeChoice
import io.github.nitrean.stitchyaid.ui.app.LastSession
import io.github.nitrean.stitchyaid.ui.app.SettingsSection
import io.github.nitrean.stitchyaid.ui.theme.StitchyTheme
import io.github.nitrean.stitchyaid.ui.app.Screen
import io.github.nitrean.stitchyaid.ui.picture.PictureStep
import io.github.nitrean.stitchyaid.ui.scan.ScanStep
import io.github.nitrean.stitchyaid.data.ImageLoader
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        vm = AppViewModel(app).also { it.open(comingBack = false) }
        compose.setContent { StitchyTheme(vm.settings) { StitchyRoot(vm) } }
        // Loading reads files on a background thread and finishes on the main thread: keep the
        // main thread's queue moving while waiting, or the last step can sit there unrun.
        compose.waitUntil(60_000) {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (!vm.opened) Thread.sleep(20)
            vm.opened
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
    fun homeAfterUnfinishedWork() {
        val choices = PictureSettings()
        runBlocking {
            vm.drafts.save(Draft("scan", 1_760_000_000_000, scan = ScanDraft("Sampler page 2", listOf(ScanDraft.Shot("a", Quad.inset(0.1f))))))
            vm.drafts.save(Draft("photo", 1_760_000_500_000, picture = PictureDraft("Pink flower", "a", choices)))
        }
        compose.runOnUiThread { vm.nav.working(LastSession.Kind.PHOTO, "photo") }
        shows("Continue where you left off")
        shows("Pink flower")
        shows("Throw away")
        shoot("home-unfinished")
        seeEverythingBig()
        shows("Continue where you left off")
        shoot("home-unfinished-big")
    }

    @Test
    fun homeAfterStitching() {
        openStitcher()
        compose.runOnUiThread { vm.stitching.session!!.highlight = 1; vm.nav.home() }
        shows("Continue where you left off")
        shows("only")
        shoot("home-last-session")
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

    /** A flower on a meadow: soft shading, a clear subject and a sky. */
    private fun photo(): ByteArray {
        val bmp = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            fun ball(x: Float, y: Float, r: Float, light: Int, dark: Int) {
                paint.shader = RadialGradient(x - r / 3, y - r / 3, r * 1.4f, light, dark, Shader.TileMode.CLAMP)
                drawCircle(x, y, r, paint)
            }
            paint.shader = LinearGradient(0f, 0f, 0f, 900f, intArrayOf(0xFF7FB4DC.toInt(), 0xFFDDEBF0.toInt(), 0xFF8DB760.toInt(), 0xFF3C6B2C.toInt()), floatArrayOf(0f, 0.55f, 0.6f, 1f), Shader.TileMode.CLAMP)
            drawRect(0f, 0f, 1200f, 900f, paint)
            paint.shader = null; paint.color = 0xFF2F6B2F.toInt()
            drawRect(585f, 500f, 615f, 900f, paint)
            for (i in 0 until 8) {
                val a = Math.PI * i / 4
                ball(600f + (190 * Math.cos(a)).toFloat(), 400f + (190 * Math.sin(a)).toFloat(), 115f, 0xFFF08A9A.toInt(), 0xFF8E1230.toInt())
            }
            ball(600f, 400f, 105f, 0xFFFFE27A.toInt(), 0xFFB06A10.toInt())
        }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** Waits for the pattern to be worked out again after the last change. */
    private fun waitForPattern() {
        compose.waitUntil(60_000) {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(50, java.util.concurrent.TimeUnit.MILLISECONDS)
            val busy = vm.pictures.session!!.let { it.working || it.pattern == null }
            if (busy) Thread.sleep(20)
            !busy
        }
        compose.waitForIdle()
    }

    private fun openPhoto() {
        compose.runOnUiThread { vm.pictures.open() }
        compose.waitForIdle()
        val image = ImageLoader.decodePicture(photo())!!
        compose.runOnUiThread { vm.pictures.session!!.start(image, "Pink flower") }
        waitForPattern()
    }

    @Test
    fun photoToPattern() {
        compose.runOnUiThread { vm.pictures.open() }
        shows("Choose a picture")
        shoot("photo-start")
        openPhoto()
        val session = vm.pictures.session!!
        for (step in PictureStep.entries) {
            tap(step.label)
            shows("Make the pattern")
            shoot("photo-${step.name.lowercase()}")
        }
        // Another colour for the petals, with their shades.
        val petal = session.pattern!!.colorAt(50, 14)
        compose.runOnUiThread { session.go(PictureStep.COLOURS); session.pickAt(50.5f / 100, 14.5f / 75) }
        assertEquals(petal, session.changing)
        shoot("photo-change-thread")
        tap("Use another thread")
        shoot("photo-choose-thread")
        val before = session.pattern!!.palette.size
        compose.runOnUiThread { session.changing = -1; session.edit(ColourEdit(EditKind.SWAP, session.pattern!!.palette[petal].thread.code, "798", shades = true)) }
        waitForPattern()
        assertEquals(before, session.pattern!!.palette.size)
        assertEquals("798", session.pattern!!.run { palette[colorAt(50, 14)].thread.code })
        shoot("photo-recoloured")
        tap("Undo")
        waitForPattern()
        assertTrue(session.pattern!!.palette.none { it.thread.code == "798" })
        assertFalse(session.canUndo)
        val made = session.pattern!!
        tap("Make the pattern")
        compose.waitUntil(20_000) {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.nav.current is Screen.Project
        }
        val saved = vm.store.all.first { it.id == (vm.nav.current as Screen.Project).projectId }
        assertEquals("Pink flower", saved.pattern.title)
        assertEquals(made.totalStitches, saved.pattern.totalStitches)
        shoot("photo-made")
    }

    /** Strokes over the picture with a finger, at 0..1 of the view. */
    private fun strokeOver(vararg at: Pair<Float, Float>) {
        compose.onNodeWithContentDescription("Stroke over it", substring = true).performTouchInput {
            fun spot(p: Pair<Float, Float>) = androidx.compose.ui.geometry.Offset(width * p.first, height * p.second)
            down(spot(at[0]))
            for (p in at.drop(1)) moveTo(spot(p))
            up()
        }
    }

    @Test
    fun photoBrushes() {
        openPhoto()
        val session = vm.pictures.session!!
        tap("Picture")
        val before = session.filteredBitmap
        tap("Change a part with a brush")
        shows("Done")
        waitForPattern()
        shoot("photo-brush")
        // The finger is on the spot that changes, also on a turned and cropped picture.
        strokeOver(0.45f to 0.5f, 0.5f to 0.5f, 0.55f to 0.5f)
        val stroke = session.settings.strokes.single()
        assertEquals(BrushKind.CONTRAST, stroke.kind)
        assertEquals(0.5f, stroke.points[2], 0.01f)
        assertEquals(0.5f, stroke.points[3], 0.01f)
        waitForPattern()
        assertTrue(session.filteredBitmap !== before)
        compose.runOnUiThread { session.update { it.copy(crop = NormRect(0f, 0f, 0.5f, 0.5f)) } }
        waitForPattern()
        strokeOver(0.5f to 0.5f)
        assertEquals(0.25f, session.settings.strokes.last().points[0], 0.01f)
        waitForPattern()
        // Each stroke is one Undo.
        tap("Undo")
        waitForPattern()
        assertEquals(1, session.settings.strokes.size)
        tap("Undo")
        waitForPattern()

        compose.runOnUiThread { session.pickBrush(BrushKind.HUE); session.brushSize = 0.09f }
        strokeOver(0.4f to 0.4f, 0.6f to 0.4f, 0.6f to 0.55f)
        waitForPattern()
        shoot("photo-brush-hue")
        compose.onAllNodesWithText("Rub out").onFirst().performScrollTo()
        tap("Rub out")
        shoot("photo-brush-rub-out")

        // Merging makes fewer colours in the sky and shows on the pattern.
        compose.runOnUiThread { session.go(PictureStep.COLOURS); session.update { it.copy(strokes = emptyList()) } }
        waitForPattern()
        fun sky() = session.pattern!!.let { p -> (0 until 12).flatMap { y -> (5 until 95).map { x -> p.colorAt(x, y) } }.distinct().size }
        val had = sky()
        compose.runOnUiThread { session.paint(BrushKind.MERGE); session.changeBrushAmount(0.6f); session.brushSize = 0.2f }
        assertFalse(session.showPhoto)
        compose.runOnUiThread { session.stroke((0..20).map { it / 20f to 0.1f }) }
        waitForPattern()
        assertTrue("$had colours became ${sky()}", sky() < had)
        shoot("photo-brush-merge")

        seeEverythingBig()
        shows("Done")
        shoot("photo-brush-big")
        tap("Back")
        assertFalse(session.painting)
        shows("Make the pattern")
    }

    @Test
    fun photoSpecialStitches() {
        openPhoto()
        val session = vm.pictures.session!!
        compose.runOnUiThread {
            session.go(PictureStep.STITCHES)
            session.update { it.copy(crop = NormRect(0.2f, 0f, 0.8f, 1f), widthStitches = 60, outline = true, roundEdges = true, halfBackground = true, subject = NormRect(0.02f, 0.05f, 0.98f, 0.85f)) }
        }
        waitForPattern()
        assertTrue(session.pattern!!.run { partials.isNotEmpty() && backstitches.isNotEmpty() })
        shoot("photo-special")
        compose.runOnUiThread { session.placeSubject(true) }
        waitForPattern()
        shoot("photo-subject")
        compose.runOnUiThread { vm.pictures.create() }
        compose.waitUntil(20_000) { org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle(); vm.nav.current is Screen.Project }
        shoot("photo-special-made")
    }

    @Test
    fun photoFoldsAndBigWords() {
        openPhoto()
        val session = vm.pictures.session!!
        tap("Picture")
        tap("Fix the light for me")
        waitForPattern()
        for (fold in listOf("One colour at a time", "Levels", "Background", "Look")) {
            compose.onAllNodesWithText(fold).onFirst().performScrollTo()
            tap(fold)
            shoot("photo-fold-${fold.lowercase().replace(' ', '-')}")
            tap(fold)
        }
        seeEverythingBig()
        for (step in PictureStep.entries) {
            compose.runOnUiThread { session.go(step) }
            shows("Make the pattern")
            shoot("photo-big-${step.name.lowercase()}")
        }
        compose.runOnUiThread { session.go(PictureStep.COLOURS); session.changing = 0 }
        shoot("photo-big-change")
        compose.runOnUiThread { session.changing = -1 }
        tap("Back")
        assertEquals(null, vm.pictures.session)
    }
}
