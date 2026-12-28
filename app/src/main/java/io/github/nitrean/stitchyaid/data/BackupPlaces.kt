package io.github.nitrean.stitchyaid.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import io.github.nitrean.stitchyaid.core.io.AutoBackup
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** A place that keeps automatic backups. Every function reads or writes storage: call them off the main thread. */
interface BackupPlace {
    /** Where it is, in words the person can follow in their files app. */
    val label: String
    /** Whether backups there are still there after the app is removed. */
    val outlivesApp: Boolean

    fun list(): List<AutoBackup.Saved<Uri>>

    /** Saves a new file. [check] reads it back; the file only stays when neither throws. */
    fun write(name: String, use: (OutputStream) -> Unit, check: (Uri) -> Unit)
    fun delete(ref: Uri)
}

class BackupPlaces(
    private val context: Context,
    private val settings: AppSettings,
    /** Where backups go when no folder was picked. */
    private val usual: BackupPlace = if (Build.VERSION.SDK_INT >= 29) DownloadsPlace(context) else AppFolderPlace(context),
) {
    /** The folder the person picked, or null when there is none or the app may no longer use it. */
    private fun picked(): BackupPlace? {
        val tree = settings.backupFolder.takeIf { it.isNotEmpty() }?.let(Uri::parse) ?: return null
        val allowed = context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission && it.isReadPermission }
        return if (allowed) FolderPlace(context, tree) else null
    }

    /** Where the next automatic backup goes. */
    fun current(): BackupPlace = picked() ?: usual

    /** A folder was picked but can't be used any more. */
    fun pickedIsLost(): Boolean = settings.backupFolder.isNotEmpty() && picked() == null

    /** Every automatic backup the app can still reach, newest first. */
    fun allSaved(): List<AutoBackup.Saved<Uri>> =
        listOfNotNull(picked(), usual).flatMap { runCatching { it.list() }.getOrDefault(emptyList()) }.sortedByDescending { it.at }

    fun pick(tree: Uri?) {
        settings.backupFolder.takeIf { it.isNotEmpty() && it != tree?.toString() }?.let {
            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(it), READ_WRITE) }
        }
        if (tree != null) context.contentResolver.takePersistableUriPermission(tree, READ_WRITE)
        settings.changeBackupFolder(tree?.toString().orEmpty())
    }

    private companion object {
        const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}

/** Not a zip as far as Android is concerned, or it would add ".zip" to the name. */
private const val ANY_FILE = "application/octet-stream"

/** Writes to a file that was just made, and takes it away again when that fails. */
private fun BackupPlace.fill(context: Context, ref: Uri, use: (OutputStream) -> Unit, check: (Uri) -> Unit) {
    try {
        val out = context.contentResolver.openOutputStream(ref, "w") ?: throw IOException("Can't write to $label")
        out.use(use)
        check(ref)
    } catch (e: Exception) {
        runCatching { delete(ref) }
        throw e
    }
}

/** Download/Needlework on the device itself: needs no permission, and stays when the app is removed. */
@RequiresApi(29)
private class DownloadsPlace(private val context: Context) : BackupPlace {
    override val label = "Download, in the folder Needlework"
    override val outlivesApp = true
    private val files get() = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val folder = "${Environment.DIRECTORY_DOWNLOADS}/Needlework/"

    override fun list(): List<AutoBackup.Saved<Uri>> {
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.SIZE)
        // Android only shows the app its own files here, which are the ones wanted.
        return context.contentResolver.query(files, columns, "${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(folder), null)?.use { c ->
            buildList {
                while (c.moveToNext()) add(AutoBackup.Saved(ContentUris.withAppendedId(files, c.getLong(0)), c.getString(1).orEmpty(), c.getLong(2) * 1000, c.getLong(3)))
            }
        }.orEmpty().filter { AutoBackup.isOne(it.name) }
    }

    override fun write(name: String, use: (OutputStream) -> Unit, check: (Uri) -> Unit) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, ANY_FILE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val ref = context.contentResolver.insert(files, values) ?: throw IOException("Can't make a file in $label")
        fill(context, ref, use, check)
        context.contentResolver.update(ref, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }

    override fun delete(ref: Uri) { context.contentResolver.delete(ref, null, null) }
}

/** A folder the person picked: on the device, a memory card, or a cloud app that offers its folders. */
private class FolderPlace(private val context: Context, private val tree: Uri) : BackupPlace {
    private val root = DocumentsContract.getTreeDocumentId(tree)
    override val outlivesApp = true
    override val label: String by lazy {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, root)
        val name = runCatching {
            context.contentResolver.query(doc, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        "the folder ${name ?: "you picked"}"
    }

    override fun list(): List<AutoBackup.Saved<Uri>> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        return context.contentResolver.query(children, columns, null, null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) add(AutoBackup.Saved(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)), c.getString(1).orEmpty(), c.getLong(2), c.getLong(3)))
            }
        }.orEmpty().filter { AutoBackup.isOne(it.name) }
    }

    override fun write(name: String, use: (OutputStream) -> Unit, check: (Uri) -> Unit) {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, root)
        val ref = DocumentsContract.createDocument(context.contentResolver, parent, ANY_FILE, name) ?: throw IOException("Can't make a file in $label")
        fill(context, ref, use, check)
    }

    override fun delete(ref: Uri) { DocumentsContract.deleteDocument(context.contentResolver, ref) }
}

/** Android 8 and 9 without a picked folder: the app's own storage, which goes when the app is removed. */
internal class AppFolderPlace(private val context: Context) : BackupPlace {
    override val label = "Needlework's own storage"
    override val outlivesApp = false
    private val dir get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "backups")

    override fun list() = dir.listFiles().orEmpty().filter { AutoBackup.isOne(it.name) }.map { AutoBackup.Saved(Uri.fromFile(it), it.name, it.lastModified(), it.length()) }

    override fun write(name: String, use: (OutputStream) -> Unit, check: (Uri) -> Unit) {
        if (!dir.exists() && !dir.mkdirs()) throw IOException("Can't make $dir")
        // Beside the one of earlier today, not over it.
        val file = generateSequence(1) { it + 1 }.map { File(dir, if (it == 1) name else name.replace(".", " ($it).")) }.first { !it.exists() }
        fill(context, Uri.fromFile(file), use, check)
    }

    override fun delete(ref: Uri) { File(ref.path!!).delete() }
}
