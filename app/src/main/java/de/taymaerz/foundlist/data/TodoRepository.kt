package de.taymaerz.foundlist.data

import android.content.Context
import de.taymaerz.foundlist.reminders.Reminders
import java.util.Calendar

class TodoRepository(private val context: Context) {
    private val dao = TodoDatabase.get(context).todos()

    val open = dao.open()
    val completed = dao.completed()
    val categories = dao.categories()
    val templates = dao.templates()
    val allSubtasks = dao.allSubtasksFlow()

    fun completedSince(since: Long) = dao.completedSince(since)
    fun overdueCount() = dao.overdueCount(System.currentTimeMillis())
    fun completedCountFlow() = dao.completedCountFlow()
    fun subtasks(todoId: Long) = dao.subtasks(todoId)

    suspend fun upsertSubtask(s: Subtask) = dao.upsertSubtask(s)
    suspend fun deleteSubtask(s: Subtask) = dao.deleteSubtask(s)
    suspend fun stepsOnce(todoId: Long) = dao.subtasksOnce(todoId)

    /** Reorder steps by moving one entry, then renumber positions 0..n. */
    suspend fun moveStep(steps: List<Subtask>, from: Int, to: Int) {
        if (from == to || from !in steps.indices || to !in steps.indices) return
        val reordered = steps.toMutableList().apply { add(to, removeAt(from)) }
        reordered.forEachIndexed { i, s -> if (s.position != i) dao.upsertSubtask(s.copy(position = i)) }
    }

    suspend fun upsertTemplate(t: Template) = dao.upsertTemplate(t)
    suspend fun deleteTemplate(t: Template) = dao.deleteTemplate(t)
    suspend fun completedAll() = dao.completedAll()

    // --- Today / Later -----------------------------------------------------

    /** Move a task between the Today list and the calm Later list. */
    suspend fun moveToLater(todo: Todo, later: Boolean): Long =
        save(todo.copy(someday = later, deferredUntil = null))

    /** "Not today": hide it until tomorrow morning without touching the due date. */
    suspend fun notToday(todo: Todo): Long =
        save(todo.copy(deferredUntil = startOfTomorrow()))

    /** Skip one round of a recurring task: due and reminder move on, nothing is logged. */
    suspend fun skipRound(todo: Todo) {
        if (todo.recurrence == Recurrence.NONE) return
        val next = todo.copy(
            dueAt = todo.dueAt?.let { roll(it, todo.recurrence) },
            reminderAt = todo.reminderAt?.let { roll(it, todo.recurrence) },
            deferredUntil = null,
        )
        dao.update(next)
        Reminders.cancel(context, todo.id)
        if (next.reminderAt != null) Reminders.schedule(context, next)
        refreshWidget()
    }

    // --- backup ------------------------------------------------------------

    /** Import outcome, so the UI can be honest about what a backup did. */
    data class ImportReport(val imported: Int, val skipped: Int, val templates: Int)

    /** Export everything as JSON (via org.json - in the Android SDK). */
    suspend fun exportJson(): String {
        val root = org.json.JSONObject()
        root.put("version", 3)
        root.put("todos", org.json.JSONArray(dao.all().map { t ->
            org.json.JSONObject()
                .put("title", t.title).put("notes", t.notes).put("category", t.category)
                .put("priority", t.priority.name).put("energy", t.energy.name)
                .put("dueAt", t.dueAt ?: org.json.JSONObject.NULL)
                .put("reminderAt", t.reminderAt ?: org.json.JSONObject.NULL)
                .put("recurrence", t.recurrence.name).put("done", t.done)
                .put("doneAt", t.doneAt ?: org.json.JSONObject.NULL)
                .put("createdAt", t.createdAt).put("id", t.id)
                .put("someday", t.someday)
                .put("deferredUntil", t.deferredUntil ?: org.json.JSONObject.NULL)
        }))
        root.put("subtasks", org.json.JSONArray(dao.allSubtasks().map { s ->
            org.json.JSONObject().put("todoId", s.todoId).put("title", s.title)
                .put("done", s.done).put("position", s.position)
        }))
        // templates are part of the backup now: routines are half the app
        root.put("templates", org.json.JSONArray(dao.templatesOnce().map { t ->
            org.json.JSONObject().put("title", t.title).put("category", t.category)
                .put("priority", t.priority.name).put("energy", t.energy.name)
                .put("recurrence", t.recurrence.name).put("steps", t.steps)
        }))
        return root.toString(2)
    }

    /**
     * Import from exportJson() output. Appends what's new and skips what's already
     * here (same title + createdAt), so restoring the same backup twice is harmless.
     */
    suspend fun importJson(json: String): ImportReport {
        val root = org.json.JSONObject(json)
        val todos = root.getJSONArray("todos")
        val seen = dao.all().map { it.title to it.createdAt }.toHashSet()
        val idMap = mutableMapOf<Long, Long>()
        var imported = 0
        var skipped = 0

        for (i in 0 until todos.length()) {
            val o = todos.getJSONObject(i)
            val createdAt = o.optLong("createdAt", System.currentTimeMillis())
            val key = o.getString("title") to createdAt
            if (!seen.add(key)) {
                skipped++
                continue
            }
            val newId = dao.insert(Todo(
                title = o.getString("title"), notes = o.optString("notes"),
                category = o.optString("category"),
                priority = Priority.valueOf(o.optString("priority", "MEDIUM")),
                energy = Energy.valueOf(o.optString("energy", "ANY")),
                dueAt = if (o.isNull("dueAt")) null else o.getLong("dueAt"),
                reminderAt = if (o.isNull("reminderAt")) null else o.getLong("reminderAt"),
                recurrence = Recurrence.valueOf(o.optString("recurrence", "NONE")),
                done = o.optBoolean("done"),
                doneAt = if (o.isNull("doneAt")) null else o.getLong("doneAt"),
                createdAt = createdAt,
                someday = o.optBoolean("someday", false),
                deferredUntil = if (o.isNull("deferredUntil")) null else o.getLong("deferredUntil"),
            ))
            idMap[o.optLong("id")] = newId
            imported++
        }

        val subs = root.optJSONArray("subtasks") ?: org.json.JSONArray()
        for (i in 0 until subs.length()) {
            val o = subs.getJSONObject(i)
            idMap[o.getLong("todoId")]?.let { newId ->
                dao.upsertSubtask(Subtask(
                    todoId = newId, title = o.getString("title"),
                    done = o.optBoolean("done"), position = o.optInt("position"),
                ))
            }
        }

        var templateCount = 0
        val knownTemplates = dao.templatesOnce().map { it.title to it.steps }.toHashSet()
        root.optJSONArray("templates")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val steps = o.optString("steps", "")
                if (!knownTemplates.add(o.getString("title") to steps)) continue
                dao.upsertTemplate(Template(
                    title = o.getString("title"),
                    category = o.optString("category", ""),
                    priority = Priority.valueOf(o.optString("priority", "MEDIUM")),
                    energy = Energy.valueOf(o.optString("energy", "ANY")),
                    recurrence = Recurrence.valueOf(o.optString("recurrence", "NONE")),
                    steps = steps,
                ))
                templateCount++
            }
        }

        refreshWidget()
        return ImportReport(imported, skipped, templateCount)
    }

    // --- task writes -------------------------------------------------------

    suspend fun byId(id: Long) = dao.byId(id)

    suspend fun save(todo: Todo): Long {
        // Insert new tasks, update existing ones. Never REPLACE: that deletes the row
        // and cascades the task's subtasks away (issue: "Steps dont save").
        val saved = if (todo.id == 0L) todo.copy(id = dao.insert(todo))
        else todo.also { dao.update(it) }
        if (saved.reminderAt != null && !saved.done) Reminders.schedule(context, saved)
        else Reminders.cancel(context, saved.id)
        refreshWidget()
        return saved.id
    }

    suspend fun setDone(todo: Todo, done: Boolean) {
        if (done && todo.recurrence != Recurrence.NONE) {
            // recurring: complete this instance, roll due/reminder forward
            dao.update(todo.copy(done = true, doneAt = System.currentTimeMillis()))
            Reminders.cancel(context, todo.id)
            // the next round keeps the checklist (unchecked), so a weekly routine
            // doesn't silently lose its steps on every completion
            val carriedSteps = dao.subtasksOnce(todo.id)
            val next = todo.copy(
                id = 0,
                done = false,
                doneAt = null,
                dueAt = todo.dueAt?.let { roll(it, todo.recurrence) },
                reminderAt = todo.reminderAt?.let { roll(it, todo.recurrence) },
                createdAt = System.currentTimeMillis(),
                deferredUntil = null,
            )
            val nextId = save(next)
            carriedSteps.forEachIndexed { i, s ->
                dao.upsertSubtask(Subtask(todoId = nextId, title = s.title, done = false, position = i))
            }
        } else {
            dao.update(todo.copy(done = done, doneAt = if (done) System.currentTimeMillis() else null))
            if (done) Reminders.cancel(context, todo.id)
            else if (todo.reminderAt != null) Reminders.schedule(context, todo)
        }
        refreshWidget()
    }

    suspend fun delete(todo: Todo) {
        Reminders.cancel(context, todo.id)
        dao.delete(todo)
        refreshWidget()
    }

    /** What "clear completed" removed, so it can be put back. */
    data class Cleared(val todos: List<Todo>, val steps: List<Subtask>)

    /** Deletes finished tasks, returning them (with their steps) for an undo. */
    suspend fun clearCompleted(): Cleared {
        val todos = dao.completedAll()
        val steps = todos.flatMap { dao.subtasksOnce(it.id) }
        dao.clearCompleted()
        refreshWidget()
        return Cleared(todos, steps)
    }

    /** Puts a [Cleared] snapshot back. Ids change, the content doesn't. */
    suspend fun restore(cleared: Cleared) {
        cleared.todos.forEach { t ->
            val newId = dao.insert(t.copy(id = 0))
            cleared.steps.filter { it.todoId == t.id }.forEachIndexed { i, s ->
                dao.upsertSubtask(s.copy(id = 0, todoId = newId, position = i))
            }
        }
        refreshWidget()
    }

    /** Root fix for stale widget: every data mutation pokes Glance. */
    private suspend fun refreshWidget() {
        runCatching { de.taymaerz.foundlist.widget.refreshTodoWidget(context) }
        // no-op unless the user picked a folder in Settings, and throttled inside
        de.taymaerz.foundlist.util.AutoBackup.maybeWrite(context, this)
    }

    /** Encouragement line after completing a task: milestone when hit, else a varied toast. */
    suspend fun completionMessage(): String {
        val total = dao.completedCount()
        return de.taymaerz.foundlist.util.Encourage.milestone(total)
            ?: de.taymaerz.foundlist.util.Encourage.completion()
    }

    private fun roll(ts: Long, r: Recurrence): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        do {
            when (r) {
                Recurrence.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
                Recurrence.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                Recurrence.MONTHLY -> cal.add(Calendar.MONTH, 1)
                Recurrence.NONE -> return ts
            }
        } while (cal.timeInMillis <= System.currentTimeMillis())
        return cal.timeInMillis
    }

    companion object {
        /** When "not today" tasks come back: early morning tomorrow. */
        fun startOfTomorrow(now: Long = System.currentTimeMillis()): Long =
            Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 4)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
    }
}
