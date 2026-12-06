package de.taymaerz.foundlist

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.taymaerz.foundlist.data.Subtask
import de.taymaerz.foundlist.data.Template
import de.taymaerz.foundlist.data.Todo
import de.taymaerz.foundlist.data.TodoRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Backups are the only safety net for an app that stays on the device. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repo = TodoRepository(context)

    @Test
    fun aBackupCarriesStepsTemplatesAndTheLaterFlag() = runBlocking {
        val id = repo.save(Todo(title = "Pack bag", someday = true))
        repo.upsertSubtask(Subtask(todoId = id, title = "Charger", position = 0))
        repo.upsertTemplate(Template(title = "Pack bag", steps = "[\"Charger\"]"))

        val json = repo.exportJson()
        assertTrue("backup mentions templates", json.contains("\"templates\""))

        // wipe the app's copy, then restore from the file
        repo.open.first().filter { it.title == "Pack bag" }.forEach { repo.delete(it) }
        repo.templates.first().filter { it.title == "Pack bag" }.forEach { repo.deleteTemplate(it) }

        val report = repo.importJson(json)
        assertTrue("at least the task was imported", report.imported >= 1)
        assertTrue("the template came back", report.templates >= 1)

        val restored = repo.open.first().first { it.title == "Pack bag" }
        assertTrue("the Later flag survived", restored.someday)
        assertEquals(listOf("Charger"), repo.stepsOnce(restored.id).map { it.title })
    }

    @Test
    fun importingTheSameBackupTwiceDoesNotDuplicateAnything() = runBlocking {
        repo.save(Todo(title = "Water the plants"))

        val json = repo.exportJson()
        val second = repo.importJson(json)

        assertEquals(0, second.imported)
        assertTrue("existing tasks are skipped", second.skipped >= 1)
        assertEquals(
            1,
            repo.open.first().count { it.title == "Water the plants" },
        )
    }
}
