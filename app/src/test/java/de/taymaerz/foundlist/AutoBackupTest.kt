package de.taymaerz.foundlist

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import de.taymaerz.foundlist.data.Todo
import de.taymaerz.foundlist.data.TodoRepository
import de.taymaerz.foundlist.util.AutoBackup
import de.taymaerz.foundlist.util.Prefs
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Automatic backups against a stand-in SAF folder.
 *
 * AutoBackup only touches the folder through DocumentsContract, so a small
 * content provider standing in for the picker's tree exercises the real code
 * path: the file is created on the first write, rewritten in place afterwards,
 * and read back for the restore prompt.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutoBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repo = TodoRepository(context)

    @Before
    fun chooseBackupFolder() {
        val root = File(context.cacheDir, "backup-folder").apply { mkdirs() }
        FakeDocumentProvider.reset(root)
        Robolectric.setupContentProvider(FakeDocumentProvider::class.java, FakeDocumentProvider.AUTHORITY)
        Prefs.init(context)
        Prefs.autoBackupUri.value = FakeDocumentProvider.treeUri().toString()
        Prefs.lastAutoBackupAt.value = 0L
        Prefs.save(context)
    }

    @Test
    fun editsCreateRewriteAndRestoreTheBackupFile() = runBlocking {
        val first = "Pack the bag"
        repo.save(Todo(title = first))

        // saving a task is enough: repository writes poke the backup
        assertEquals("one backup file in the folder", 1, FakeDocumentProvider.fileCount())
        assertTrue("the task made it into the file", FakeDocumentProvider.contents().contains(first))
        assertTrue("the write timestamp is recorded", Prefs.lastAutoBackupAt.value > 0)
        val document = FakeDocumentProvider.documentIds().single()

        // a second edit inside the throttle window waits
        val second = "Charge the phone"
        repo.save(Todo(title = second))
        assertFalse("the throttle held the write back", FakeDocumentProvider.contents().contains(second))

        // the next write replaces the file instead of leaving a second copy
        Prefs.lastAutoBackupAt.value = 0L
        assertTrue("the rewrite succeeded", AutoBackup.writeNow(context, repo))
        assertEquals("still the same single file", listOf(document), FakeDocumentProvider.documentIds())
        assertTrue(FakeDocumentProvider.contents().contains(first))
        assertTrue(FakeDocumentProvider.contents().contains(second))

        // a fresh install: the app's list is empty, the backup is still on disk
        repo.open.first().filter { it.title == first || it.title == second }.forEach { repo.delete(it) }
        val json = AutoBackup.readLatest(context)
        assertNotNull("the restore prompt has something to read", json)
        val report = repo.importJson(json!!)
        assertEquals("both tasks came back", 2, report.imported)
        assertEquals(
            setOf(first, second),
            repo.open.first().filter { it.title == first || it.title == second }.map { it.title }.toSet(),
        )
    }
}

/**
 * A folder the system file picker would normally hand out, backed by real files
 * in the test's cache dir. It speaks just enough of the DocumentsContract
 * protocol for AutoBackup: listing children, creating a document and opening it.
 */
class FakeDocumentProvider : ContentProvider() {

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val columns = projection?.toList()
            ?: listOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        val cursor = MatrixCursor(columns.toTypedArray())
        if (uri.pathSegments.lastOrNull() == "children") {
            for ((id, file) in documents) cursor.newRow().fill(columns, id, file)
        } else {
            val id = documentId(uri)
            cursor.newRow().fill(columns, id, documents[id])
        }
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = documents[documentId(uri)] ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_CREATE_DOCUMENT) return null
        val parent = extras?.getParcelable(EXTRA_URI, Uri::class.java) ?: treeUri()
        val name = extras?.getString(Document.COLUMN_DISPLAY_NAME) ?: AutoBackup.FILE_NAME
        val id = "document-${nextId++}"
        documents[id] = File(root, name).apply { createNewFile() }
        val created = DocumentsContract.buildDocumentUriUsingTree(parent, id)
        return Bundle().apply { putParcelable(EXTRA_URI, created) }
    }

    override fun getType(uri: Uri): String = "application/json"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun MatrixCursor.RowBuilder.fill(columns: List<String>, id: String, file: File?) {
        for (column in columns) add(
            column,
            when (column) {
                Document.COLUMN_DOCUMENT_ID -> id
                Document.COLUMN_DISPLAY_NAME -> if (id == TREE_ID) "Backups" else file?.name
                Document.COLUMN_MIME_TYPE ->
                    if (file == null) Document.MIME_TYPE_DIR else "application/json"
                else -> null
            },
        )
    }

    private fun documentId(uri: Uri): String {
        val segments = uri.pathSegments
        return if (segments.size >= 4 && segments[2] == "document") segments[3] else TREE_ID
    }

    companion object {
        const val AUTHORITY = "de.taymaerz.foundlist.test.backups"
        private const val TREE_ID = "backups"
        // hidden in the SDK stubs but part of the DocumentsContract wire format
        private const val METHOD_CREATE_DOCUMENT = "android:createDocument"
        private const val EXTRA_URI = "uri"

        private val documents = linkedMapOf<String, File>()
        private var nextId = 1
        private lateinit var root: File

        fun reset(folder: File) {
            documents.clear()
            nextId = 1
            root = folder.apply { mkdirs() }
        }

        fun treeUri(): Uri = Uri.parse("content://$AUTHORITY/tree/$TREE_ID")

        fun documentIds(): List<String> = documents.keys.toList()

        fun fileCount(): Int = documents.values.map { it.absolutePath }.distinct().size

        fun contents(): String = documents.values.distinct().joinToString("\n") { it.readText() }
    }
}
