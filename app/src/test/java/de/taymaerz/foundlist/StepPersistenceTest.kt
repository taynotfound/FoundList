package de.taymaerz.foundlist

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.taymaerz.foundlist.data.Recurrence
import de.taymaerz.foundlist.data.Subtask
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

/**
 * Regression tests for "Steps dont save" (issue #3).
 *
 * Tasks used to be written with INSERT OR REPLACE, which SQLite runs as a DELETE
 * followed by an INSERT. Steps point at their task with ON DELETE CASCADE, so every
 * save, completion and un-completion of a task silently deleted its steps. These
 * tests fail if anyone puts REPLACE back on the todo insert.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StepPersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repo = TodoRepository(context)

    @Test
    fun stepsSurviveSavingTheTaskAgain() = runBlocking {
        val id = repo.save(Todo(title = "Shopping"))
        repo.upsertSubtask(Subtask(todoId = id, title = "Milk", position = 0))
        repo.upsertSubtask(Subtask(todoId = id, title = "Bread", position = 1))

        repo.save(repo.byId(id)!!.copy(title = "Shopping list"))

        assertEquals(listOf("Milk", "Bread"), repo.subtasks(id).first().map { it.title })
    }

    @Test
    fun stepsSurviveCompletingAndReopening() = runBlocking {
        val id = repo.save(Todo(title = "Dentist form"))
        repo.upsertSubtask(Subtask(todoId = id, title = "Find the envelope", position = 0))
        repo.upsertSubtask(Subtask(todoId = id, title = "Fill it in", position = 1))

        repo.setDone(repo.byId(id)!!, true)
        assertEquals(2, repo.stepsOnce(id).size)

        repo.setDone(repo.byId(id)!!, false)
        assertEquals(2, repo.stepsOnce(id).size)
    }

    @Test
    fun recurringTaskCarriesItsStepsIntoTheNextRound() = runBlocking {
        val id = repo.save(
            Todo(title = "Water plants", recurrence = Recurrence.WEEKLY, dueAt = System.currentTimeMillis())
        )
        repo.upsertSubtask(Subtask(todoId = id, title = "Kitchen", position = 0))
        repo.upsertSubtask(Subtask(todoId = id, title = "Balcony", position = 1))

        repo.setDone(repo.byId(id)!!, true)

        val nextRound = repo.open.first().first { it.title == "Water plants" }
        assertTrue("next instance should be a new row", nextRound.id != id)
        assertEquals(
            listOf("Kitchen", "Balcony"),
            repo.subtasks(nextRound.id).first().map { it.title },
        )
    }

    @Test
    fun clearingCompletedTasksKeepsStepsRestorable() = runBlocking {
        val id = repo.save(Todo(title = "Old chore", done = true, doneAt = System.currentTimeMillis()))
        repo.upsertSubtask(Subtask(todoId = id, title = "Step one", position = 0))

        val cleared = repo.clearCompleted()
        assertTrue(cleared.steps.any { it.title == "Step one" })

        repo.restore(cleared)
        val restored = repo.completed.first().first { it.title == "Old chore" }
        assertEquals(listOf("Step one"), repo.subtasks(restored.id).first().map { it.title })
    }
}
