package de.taymaerz.foundlist.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import de.taymaerz.foundlist.data.TodoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Keeps a backup in a folder the user picked through the system file picker.
 * No server, no account: if they point it at a folder their own cloud syncs,
 * that is their backup - FoundList never talks to anything.
 */
object AutoBackup {
    const val FILE_NAME = "foundlist-backup.json"

    /** Rewriting the file on every keystroke isn't worth the storage churn. */
    private const val THROTTLE_MS = 60_000L

    private const val PERMISSIONS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    fun folder(context: Context): Uri? =
        Prefs.autoBackupUri.value.takeIf { it.isNotBlank() }?.let(Uri::parse)

    /** The friendly name of the chosen folder, for the settings row. */
    fun folderName(context: Context): String? = folder(context)?.let { uri ->
        runCatching {
            val dir = DocumentsContract.buildDocumentUriUsingTree(
                uri, DocumentsContract.getTreeDocumentId(uri)
            )
            context.contentResolver.query(
                dir, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }

    /** Persist access to the tree so the backup keeps working after a reboot. */
    fun setFolder(context: Context, tree: Uri): Boolean = runCatching {
        context.contentResolver.takePersistableUriPermission(tree, PERMISSIONS)
        Prefs.autoBackupUri.value = tree.toString()
        Prefs.save(context)
        true
    }.getOrDefault(false)

    fun clear(context: Context) {
        folder(context)?.let { uri ->
            runCatching { context.contentResolver.releasePersistableUriPermission(uri, PERMISSIONS) }
        }
        Prefs.autoBackupUri.value = ""
        Prefs.save(context)
    }

    /** Best effort: false when no folder is set or the provider refused the write. */
    suspend fun writeNow(context: Context, repo: TodoRepository): Boolean = withContext(Dispatchers.IO) {
        val tree = folder(context) ?: return@withContext false
        runCatching {
            val resolver = context.contentResolver
            val dir = DocumentsContract.buildDocumentUriUsingTree(
                tree, DocumentsContract.getTreeDocumentId(tree)
            )
            val file = findFile(context, tree) ?: DocumentsContract.createDocument(
                resolver, dir, "application/json", FILE_NAME
            ) ?: return@runCatching false
            val json = repo.exportJson()
            // "wt" truncates; some providers only know "w", so fall back to it
            val out = resolver.openOutputStream(file, "wt") ?: resolver.openOutputStream(file)
                ?: return@runCatching false
            out.use { it.write(json.toByteArray()) }
            val now = System.currentTimeMillis()
            Prefs.lastAutoBackupAt.value = now
            Prefs.lastBackupAt.value = now
            Prefs.save(context)
            true
        }.getOrDefault(false)
    }

    /** Called after edits; the throttle keeps a burst of taps to one write. */
    suspend fun maybeWrite(context: Context, repo: TodoRepository) {
        if (folder(context) == null) return
        if (System.currentTimeMillis() - Prefs.lastAutoBackupAt.value < THROTTLE_MS) return
        writeNow(context, repo)
    }

    suspend fun readLatest(context: Context): String? = withContext(Dispatchers.IO) {
        val tree = folder(context) ?: return@withContext null
        runCatching {
            val file = findFile(context, tree) ?: return@runCatching null
            context.contentResolver.openInputStream(file)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
    }

    private fun findFile(context: Context, tree: Uri): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree)
        )
        context.contentResolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == FILE_NAME) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                }
            }
        }
        return null
    }
}
