package io.github.nitrean.stitchyaid.ui

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.nitrean.stitchyaid.StitchyApp
import io.github.nitrean.stitchyaid.core.demo.DemoPatterns
import io.github.nitrean.stitchyaid.core.image.CropShape
import io.github.nitrean.stitchyaid.core.io.Backup
import io.github.nitrean.stitchyaid.core.io.PatternImporter
import io.github.nitrean.stitchyaid.core.io.ProjectCodec
import io.github.nitrean.stitchyaid.core.model.Project
import io.github.nitrean.stitchyaid.core.model.ProgressPhoto
import io.github.nitrean.stitchyaid.core.model.ViewState
import io.github.nitrean.stitchyaid.core.progress.ProgressTracker
import io.github.nitrean.stitchyaid.core.progress.StitchFilter
import io.github.nitrean.stitchyaid.data.AppFolderPlace
import io.github.nitrean.stitchyaid.data.AutoBackups
import io.github.nitrean.stitchyaid.data.BackupPlaces
import io.github.nitrean.stitchyaid.data.TextSize
import io.github.nitrean.stitchyaid.ui.app.LastSession
import io.github.nitrean.stitchyaid.ui.app.Screen
import io.github.nitrean.stitchyaid.ui.picture.PictureStep
import io.github.nitrean.stitchyaid.ui.scan.ScanStep
import io.github.nitrean.stitchyaid.ui.theme.StitchyTheme
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Work survives (docs/ARCHITECTURE.md, rules S3 to S6): the app closed at any moment, a full device,
 * a damaged file, and backups. A new view model on the same storage stands for the app starting again.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w690dp-h830dp-port-xxhdpi")
class KeepingWorkTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<StitchyApp>()
    private lateinit var vm: AppViewModel
    private lateinit var cat: Project
    private val projects get() = File(app.filesDir, "projects")

    @Before
    fun setUp() {
        cat = PatternImporter.newProject(DemoPatterns.find("cat")!!.pattern, 1000L, "Ginger cat").let { it.copy(plan = it.plan.copy(confirmed = true)) }
        runBlocking { app.repository.save(cat) }
        app.getSharedPreferences("settings", 0).edit().putBoolean("seeingAsked", true).commit()
        vm = start()
        compose.setContent { StitchyTheme(vm.settings) { StitchyRoot(vm) } }
        settle { vm.opened }
    }

    private fun start(comingBack: Boolean = false, straight: Boolean = false): AppViewModel {
        app.settings.changeStraightBack(straight)
        return AppViewModel(app).also { it.open(comingBack) }
    }

    private fun settle(what: () -> Boolean) = compose.waitUntil(60_000) {
        shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
        what().also { if (!it) Thread.sleep(20) }
    }

    /** The app is closed by Android after going to the background, and opened again. */
    private fun startAgain(comingBack: Boolean = false, straight: Boolean = false) {
        compose.runOnUiThread { vm.saveNow() }
        settle { runBlocking { app.repository.loadAll() }.projects.associate { it.id to it.updatedAt } == vm.store.all.associate { it.id to it.updatedAt } }
        repeat(10) { settle { true }; Thread.sleep(20) } // Unfinished work is written the same way.
        vm = start(comingBack, straight)
        settle { vm.opened }
        settle { true }
    }

    private fun stitch(p: Project, cells: Int, at: Long) = ProgressTracker(p).also { t -> t.mark(p.pattern.cells.indices.filter { p.pattern.cells[it] >= 0 }.take(cells).toIntArray(), true) }.writeTo(p, at)
    private fun done(p: Project) = ProgressTracker(p).doneStitches

    /** A picture file of coloured squares with lines between them, which can be a photo or a chart. */
    private fun picture(): Uri {
        val bmp = Bitmap.createBitmap(440, 440, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawColor(-1)
            val paint = Paint()
            for (y in 0 until 20) for (x in 0 until 20) {
                paint.color = if ((x + y) % 3 == 0) 0xFFC82838.toInt() else 0xFF2E7D4F.toInt()
                drawRect(20f + x * 20, 20f + y * 20, 40f + x * 20, 40f + y * 20, paint)
            }
            paint.color = 0xFF000000.toInt()
            for (i in 0..20) { drawLine(20f + i * 20, 20f, 20f + i * 20, 420f, paint); drawLine(20f, 20f + i * 20, 420f, 20f + i * 20, paint) }
        }
        val file = File(app.cacheDir, "Rose garden.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    // ---- The last session ----------------------------------------------------

    @Test
    fun stitchingGoesOnWhereItWas() {
        compose.runOnUiThread { vm.goOn(); vm.nav.openProject(cat.id); vm.stitching.open(cat.id) }
        settle { vm.stitching.session?.planReady == true }
        compose.runOnUiThread {
            vm.stitching.session!!.highlight = 2
            vm.stitching.updateView(ViewState(7f, 9f, 44f))
        }
        startAgain()
        // Opened again by the person: Patterns, with an offer to continue.
        assertEquals(Screen.Home, vm.nav.current)
        assertEquals(LastSession(LastSession.Kind.STITCHING, cat.id), vm.nav.session)
        // Looking round the app doesn't change the offer.
        compose.runOnUiThread { vm.nav.openSettings(); vm.nav.home(); vm.goOn() }
        settle { vm.stitching.session != null }
        val s = vm.stitching.session!!
        assertEquals(2, s.highlight)
        assertEquals(7f, s.view.centerX)
        assertEquals(44f, s.view.cellSizeDp)
    }

    @Test
    fun closedByAndroidOpensTheSameScreen() {
        compose.runOnUiThread { vm.nav.openProject(cat.id); vm.stitching.open(cat.id) }
        startAgain(comingBack = true)
        assertEquals(Screen.Chart(cat.id), vm.nav.current)
        compose.runOnUiThread { vm.nav.home(); vm.nav.openProject(cat.id); vm.editing.open(cat.id) }
        startAgain(straight = true)
        assertEquals(Screen.Edit(cat.id), vm.nav.current)
    }

    @Test
    fun aFinishedColourIsNotShownAloneAgain() {
        val tracker = ProgressTracker(cat)
        tracker.mark(cat.pattern.cells.indices.filter { cat.pattern.cells[it] == 1 }.toIntArray(), true)
        compose.runOnUiThread { vm.store.put(tracker.writeTo(cat, 2000).copy(view = ViewState(highlight = 1, hiddenTypes = StitchFilter.entries))); vm.stitching.open(cat.id) }
        assertEquals(-1, vm.stitching.session!!.highlight)
        assertEquals(StitchFilter.EVERY, vm.stitching.session!!.visibleTypes)
    }

    // ---- Unfinished work ------------------------------------------------------

    @Test
    fun aPhotoComesBackWithEveryChoice() {
        compose.runOnUiThread { vm.pictures.open(); vm.pictures.pick(picture()) }
        settle { vm.pictures.session!!.pattern != null && vm.drafts.all.isNotEmpty() }
        compose.runOnUiThread {
            vm.pictures.session!!.go(PictureStep.STITCHES)
            vm.pictures.session!!.update { it.copy(shape = CropShape.OVAL, widthStitches = 60) }
        }
        startAgain()
        assertEquals(Screen.Home, vm.nav.current)
        assertEquals("Rose garden", vm.drafts.all.single().title)
        compose.runOnUiThread { vm.goOn() }
        settle { vm.pictures.session?.let { it.pattern != null && !it.working } == true }
        val s = vm.pictures.session!!
        assertEquals(CropShape.OVAL, s.settings.shape)
        assertEquals(PictureStep.STITCHES, s.step)
        assertEquals(60, s.pattern!!.width)
        // Leaving keeps it; making the pattern is what ends it.
        compose.runOnUiThread { vm.pictures.leave() }
        assertEquals(Screen.Home, vm.nav.current)
        assertEquals(1, vm.drafts.all.size)
        compose.runOnUiThread { vm.goOn() }
        settle { vm.pictures.session?.let { it.pattern != null && !it.working } == true }
        compose.runOnUiThread { vm.pictures.create() }
        settle { vm.nav.current is Screen.Project && vm.drafts.all.isEmpty() }
        startAgain()
        assertTrue(vm.drafts.all.isEmpty())
        assertEquals(2, vm.store.all.size)
    }

    @Test
    fun aScanComesBackWithItsPhotosAndCorners() {
        compose.runOnUiThread { vm.importing.openScanner(); vm.importing.scanAddPictures(listOf(picture())) }
        settle { vm.importing.scan!!.result != null }
        val corners = vm.importing.scan!!.shots[0].quad.let { it.with(0, it.topLeft.copy(x = 0.06f)) }
        compose.runOnUiThread { vm.importing.scan!!.apply { setQuad(0, corners); setCounts(20, 19); title = "Sampler"; step = ScanStep.GRID } }
        startAgain(comingBack = true)
        settle { vm.importing.scan?.result != null }
        val s = vm.importing.scan!!
        assertEquals(corners, s.shots.single().quad)
        assertEquals(19, s.settings.down)
        assertEquals("Sampler", s.title)
        assertEquals(ScanStep.GRID, s.step)
        compose.runOnUiThread { vm.importing.createFromScan() }
        settle { vm.nav.current is Screen.Project && vm.drafts.all.isEmpty() }
    }

    @Test
    fun aThrownAwayPhotoStaysAway() {
        compose.runOnUiThread { vm.pictures.open(); vm.pictures.pick(picture()) }
        settle { vm.drafts.all.isNotEmpty() }
        compose.runOnUiThread { vm.pictures.leave(); vm.throwAway(vm.drafts.all.single()) }
        settle { vm.drafts.all.isEmpty() }
        startAgain()
        assertTrue(vm.drafts.all.isEmpty())
    }

    /** Android closed the app while the camera was open: the photo waits for it. */
    private fun cameraTook(purpose: String) {
        // What DeviceFiles.newCameraUri writes down; Robolectric can't hand out the address itself in a second test.
        val file = File(app.filesDir, "camera/photo.jpg").apply { parentFile!!.mkdirs(); writeBytes(File(picture().path!!).readBytes()) }
        app.getSharedPreferences("camera", 0).edit().putString("file", file.path).putString("purpose", purpose).commit()
    }

    @Test
    fun aProgressPhotoIsKeptWhenTheAppWasClosedMeanwhile() {
        cameraTook("project:${cat.id}")
        startAgain(comingBack = true)
        settle { vm.store[cat.id]!!.photos.isNotEmpty() }
        assertEquals(Screen.Project(cat.id), vm.nav.current)
        startAgain()
        assertEquals(1, vm.store[cat.id]!!.photos.size)
    }

    @Test
    fun aPhotoToStitchIsKeptWhenTheAppWasClosedMeanwhile() {
        cameraTook("picture")
        startAgain(comingBack = true)
        settle { vm.pictures.session?.pattern != null }
        compose.runOnUiThread { vm.pictures.leave() }
        cameraTook("scan:")
        startAgain(comingBack = true)
        settle { vm.importing.scan?.shots?.size == 1 }
    }

    // ---- Saving goes wrong -----------------------------------------------------

    @Test
    fun aFailedSaveIsToldAndTriedAgain() {
        // A folder where the temporary file should go: writing fails, as on a full device.
        val inTheWay = File(projects, "${cat.id}.json.tmp").apply { mkdirs(); File(this, "x").writeText("x") }
        compose.runOnUiThread { vm.store.put(stitch(cat, 5, 2000)) }
        settle { vm.messages.notice?.title == "Couldn't save" }
        assertEquals(0, done(runBlocking { app.repository.loadAll() }.projects.single()))
        inTheWay.deleteRecursively()
        startAgain()
        assertEquals(5, done(vm.store[cat.id]!!))
    }

    // ---- Backups ---------------------------------------------------------------

    private fun automatic() = AutoBackups(app, app.repository, app.photos, app.settings, app.inventory, BackupPlaces(app, app.settings, AppFolderPlace(app)))

    private fun backupFile(vararg p: Project): Uri {
        val f = File(app.cacheDir, "b.needlework")
        f.outputStream().use { automatic().writeTo(it, p.toList(), automatic().deviceState()) }
        return Uri.fromFile(f)
    }

    @Test
    fun aBackupOpenedWhileStartingLosesNothing() {
        val other = PatternImporter.newProject(DemoPatterns.find("cottage")!!.pattern, 5000L, "Cottage")
        val file = backupFile(stitch(cat, 3, 1500), other)
        runBlocking { app.repository.save(stitch(cat, 40, 1200)) }
        vm = start()
        compose.runOnUiThread { vm.importing.importFile(file) }
        settle { vm.messages.notice?.title == "Backup opened" }
        assertEquals(2, vm.store.all.size)
        assertEquals(40, done(vm.store[cat.id]!!))
        assertEquals(2, runBlocking { app.repository.loadAll() }.projects.size)
    }

    @Test
    fun aNewDeviceGetsEverythingBack() {
        runBlocking { app.photos.put(cat.id, "a.jpg", byteArrayOf(1, 2, 3)) }
        app.settings.changeTextSize(TextSize.LARGE)
        app.settings.changeLineColor(0x1565C0)
        app.inventory.saveOwned(mapOf("DMC 321" to 2))
        val file = backupFile(stitch(cat, 7, 1500).copy(photos = listOf(ProgressPhoto("a.jpg", 5))))
        // The new device: nothing on it.
        runBlocking { app.photos.deleteAll(cat.id) }
        compose.runOnUiThread { vm.store.delete(cat.id) }
        app.settings.changeTextSize(TextSize.STANDARD)
        app.settings.changeLineColor(0)
        app.inventory.saveOwned(emptyMap())
        compose.runOnUiThread { vm.importing.importFile(file) }
        settle { vm.messages.notice?.title == "Backup opened" }
        assertEquals(7, done(vm.store[cat.id]!!))
        assertEquals(TextSize.LARGE, app.settings.textSize)
        assertEquals(0x1565C0, app.settings.lineColor)
        assertEquals(2, app.inventory.owned["DMC 321"])
        assertEquals(3, app.photos.read(cat.id, "a.jpg")!!.size)
    }

    @Test
    fun theAutomaticBackupIsMadeOnceForEachChange() {
        val auto = automatic()
        assertTrue(runBlocking { auto.run() })
        val first = runBlocking { auto.places.allSaved() }.single()
        assertEquals(1, Backup.read { app.contentResolver.openInputStream(first.ref)!! }.projects.size)
        assertTrue(app.settings.autoBackupAt > 0)
        assertTrue(runBlocking { auto.run() })
        assertEquals(listOf(first), auto.places.allSaved())
        // A change on the same day takes the place of the earlier one.
        runBlocking { app.repository.save(stitch(cat, 9, 3000)) }
        Thread.sleep(1100)
        assertTrue(runBlocking { auto.run() })
        val second = auto.places.allSaved().single()
        assertEquals(9, done(Backup.read { app.contentResolver.openInputStream(second.ref)!! }.projects.single()))
    }

    @Test
    fun anAutomaticBackupThatFailsKeepsTheOldOneAndSaysSo() {
        val auto = automatic()
        runBlocking { auto.run() }
        val dir = File(auto.places.allSaved().single().ref.path!!).parentFile!!
        val kept = File(dir.parentFile, "kept")
        dir.renameTo(kept)
        dir.writeText("in the way")
        assertFalse(runBlocking { auto.run() })
        assertTrue(app.settings.autoBackupProblem.isNotEmpty())
        assertEquals(1, kept.list()!!.size)
        startAgain()
        settle { vm.messages.notice?.title == "Automatic backup" }
        // Said once.
        startAgain()
        assertNull(vm.messages.notice)
    }

    /** Cuts the file of the cat off and adds another pattern, then lets the automatic backup run again. */
    private fun damageTheCat(): File {
        val file = File(projects, "${cat.id}.json")
        file.writeText(file.readText().take(200))
        runBlocking { app.repository.save(PatternImporter.newProject(DemoPatterns.find("cottage")!!.pattern, 5000L, "Cottage")) }
        return file
    }

    @Test
    fun aDamagedPatternIsPutBackFromTheAutomaticBackup() {
        Robolectric.buildContentProvider(FakeMediaStore::class.java).create("media")
        val auto = app.autoBackups
        runBlocking { app.repository.save(stitch(cat, 12, 1500)); assertTrue(app.settings.autoBackupProblem, auto.run()) }
        assertEquals("Needlework automatic ${java.time.LocalDate.now()}.needlework", auto.places.allSaved().single().name)
        val file = damageTheCat()
        // While it is damaged, the backup that still has it is not cleaned up.
        assertTrue(runBlocking { auto.run() })
        assertEquals(2, auto.places.allSaved().size)
        vm = start()
        settle { vm.messages.question != null }
        assertEquals(1, vm.store.all.size)
        compose.runOnUiThread { vm.messages.question!!.onYes() }
        settle { runCatching { ProjectCodec.decode(file.readText()) }.isSuccess }
        assertEquals(12, done(vm.store[cat.id]!!))
        assertTrue(File(projects, "${cat.id}.damaged").exists())
        // Everything is whole again: one backup of today is enough.
        assertTrue(runBlocking { auto.run() })
        assertEquals(1, auto.places.allSaved().size)
    }

    @Test
    fun aDamagedPatternWithoutABackupIsLeftOutButKept() {
        damageTheCat()
        vm = start()
        settle { vm.messages.question != null }
        assertEquals("Leave it out", vm.messages.question!!.no)
        compose.runOnUiThread { vm.messages.question!!.onNo() }
        settle { vm.store.damaged.isEmpty() }
        assertTrue(File(projects, "${cat.id}.damaged").exists())
    }
}

/** Android's list of downloads, as far as the automatic backup uses it. */
class FakeMediaStore : ContentProvider() {
    private class Row(val name: String, val folder: String, val file: File, var pending: Boolean)
    private val rows = LinkedHashMap<Long, Row>()

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    private fun row(uri: Uri) = rows.getValue(ContentUris.parseId(uri))

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val id = rows.size + 1L
        rows[id] = Row(values!!.getAsString("_display_name"), values.getAsString("relative_path"), File.createTempFile("media", null), values.getAsInteger("is_pending") == 1)
        return ContentUris.withAppendedId(uri, id)
    }

    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor {
        assertEquals("relative_path = ?", where)
        return MatrixCursor(columns).also { c ->
            for ((id, r) in rows) if (!r.pending && r.folder == args!!.single()) c.addRow(columns!!.map { col ->
                when (col) { "_id" -> id; "_display_name" -> r.name; "date_added" -> r.file.lastModified() / 1000; "_size" -> r.file.length(); else -> error(col) }
            })
        }
    }

    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?): Int { row(uri).pending = values!!.getAsInteger("is_pending") == 1; return 1 }
    override fun delete(uri: Uri, where: String?, args: Array<String>?): Int { rows.remove(ContentUris.parseId(uri)); return 1 }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(row(uri).file, ParcelFileDescriptor.parseMode(mode))
}
