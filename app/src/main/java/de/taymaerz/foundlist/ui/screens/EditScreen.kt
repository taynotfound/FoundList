package de.taymaerz.foundlist.ui.screens

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import de.taymaerz.foundlist.data.Energy
import de.taymaerz.foundlist.data.Priority
import de.taymaerz.foundlist.data.Recurrence
import de.taymaerz.foundlist.data.Subtask
import de.taymaerz.foundlist.data.Template
import de.taymaerz.foundlist.data.Todo
import de.taymaerz.foundlist.data.TodoRepository
import de.taymaerz.foundlist.ui.theme.DoodleIcons
import de.taymaerz.foundlist.util.Focus
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(repo: TodoRepository, id: Long, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var loaded by remember { mutableStateOf(id == 0L) }
    var todo by remember { mutableStateOf(Todo(title = "")) }
    // a brand-new task has no id yet, so its steps live here until Save writes both
    val draftSteps = remember { mutableStateListOf<String>() }
    var newSub by remember { mutableStateOf("") }
    // steps of a saved task; querying todoId 0 for a new task simply stays empty
    val savedSteps by repo.subtasks(id).collectAsState(initial = emptyList())

    LaunchedEffect(id) {
        if (id != 0L) repo.byId(id)?.let { todo = it }
        loaded = true
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    // Leaving the screen saves too: typing a task and pressing back used to throw
    // the whole thing away, which for this app is the worst possible outcome.
    val persist: () -> Unit = {
        scope.launch {
            if (todo.title.isNotBlank()) {
                val savedId = repo.save(todo)
                draftSteps.forEachIndexed { i, title ->
                    repo.upsertSubtask(Subtask(todoId = savedId, title = title, position = i))
                }
                draftSteps.clear()
            }
            onDone()
        }
    }
    BackHandler { persist() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (id == 0L) "New task" else "Edit task") },
                navigationIcon = {
                    IconButton(onClick = persist) { Icon(DoodleIcons.Back, "Back") }
                },
            )
        },
        bottomBar = {
            Button(
                onClick = persist,
                enabled = todo.title.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) { Text("Save") }
        },
    ) { padding ->
        if (!loaded) return@Scaffold
        Column(
            Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = todo.title,
                onValueChange = { todo = todo.copy(title = it) },
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = todo.notes,
                onValueChange = { todo = todo.copy(notes = it) },
                label = { Text("Notes") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = todo.category,
                onValueChange = { todo = todo.copy(category = it) },
                label = { Text("Category") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Priority", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Priority.entries.forEachIndexed { i, p ->
                    SegmentedButton(
                        selected = todo.priority == p,
                        onClick = { todo = todo.copy(priority = p) },
                        shape = SegmentedButtonDefaults.itemShape(i, Priority.entries.size),
                    ) { Text(p.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }

            Text("Energy needed", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Energy.entries.forEachIndexed { i, e ->
                    SegmentedButton(
                        selected = todo.energy == e,
                        onClick = { todo = todo.copy(energy = e) },
                        shape = SegmentedButtonDefaults.itemShape(i, Energy.entries.size),
                    ) { Text(e.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }

            Text("List", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to "Today", true to "Later").forEachIndexed { i, (later, label) ->
                    SegmentedButton(
                        selected = todo.someday == later,
                        onClick = { todo = todo.copy(someday = later, deferredUntil = null) },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text(label) }
                }
            }

            Text("Repeats", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Recurrence.entries.forEachIndexed { i, r ->
                    SegmentedButton(
                        selected = todo.recurrence == r,
                        onClick = { todo = todo.copy(recurrence = r) },
                        shape = SegmentedButtonDefaults.itemShape(i, Recurrence.entries.size),
                    ) { Text(r.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }

            // smart date: type "next christmas", "in 3 days", "freitag"...
            var smartText by remember { mutableStateOf("") }
            val smartParsed = remember(smartText) { de.taymaerz.foundlist.util.SmartDate.parse(smartText) }
            OutlinedTextField(
                value = smartText,
                onValueChange = { smartText = it },
                label = { Text("Due (type it: \"next christmas\", \"in 3 days\", \"freitag\"…)") },
                singleLine = true,
                supportingText = smartParsed?.let {
                    { Text("→ " + DateFormat.format("EEE, dd MMM yyyy", it)) }
                },
                trailingIcon = smartParsed?.let {
                    {
                        TextButton(onClick = {
                            todo = todo.copy(dueAt = it)
                            smartText = ""
                        }) { Text("Set") }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showDatePicker = true }, Modifier.weight(1f)) {
                    Text(todo.dueAt?.let { DateFormat.getDateFormat(context).format(it) } ?: "Due date")
                }
                OutlinedButton(onClick = { showTimePicker = true }, Modifier.weight(1f), enabled = todo.dueAt != null) {
                    Text(todo.reminderAt?.let { DateFormat.format("HH:mm", it).toString() } ?: "Reminder")
                }
            }
            if (todo.dueAt != null) {
                TextButton(onClick = { todo = todo.copy(dueAt = null, reminderAt = null) }) { Text("Clear date & reminder") }
            }

            // --- steps: saved tasks edit live, a new task keeps a draft that is
            // written together with the task when Save/back is pressed ---
            Text("Steps", style = MaterialTheme.typography.labelLarge)
            if (id != 0L) {
                savedSteps.forEachIndexed { i, s ->
                    StepRow(
                        title = s.title,
                        done = s.done,
                        onToggle = { c -> scope.launch { repo.upsertSubtask(s.copy(done = c)) } },
                        onRemove = { scope.launch { repo.deleteSubtask(s) } },
                        onMoveUp = if (i > 0) ({ scope.launch { repo.moveStep(savedSteps, i, i - 1) } }) else null,
                        onMoveDown = if (i < savedSteps.lastIndex) ({ scope.launch { repo.moveStep(savedSteps, i, i + 1) } }) else null,
                    )
                }
                StepInput(value = newSub, label = "Add a small step", onValueChange = { newSub = it }) {
                    scope.launch {
                        repo.upsertSubtask(Subtask(todoId = id, title = newSub.trim(), position = savedSteps.size))
                        newSub = ""
                    }
                }

                // --- focus timer: kept as a deadline, so rotation and leaving survive,
                // and an alarm still tells you when it's over ---
                var focusLeft by remember { mutableStateOf(Focus.remainingSeconds(context)) }
                LaunchedEffect(Unit) {
                    while (true) {
                        kotlinx.coroutines.delay(1000)
                        focusLeft = Focus.remainingSeconds(context)
                    }
                }
                Text("Focus on this", style = MaterialTheme.typography.labelLarge)
                if (focusLeft > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(DoodleIcons.Timer, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("%d:%02d left".format(focusLeft / 60, focusLeft % 60), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { Focus.stop(context); focusLeft = 0 }) { Text("Stop") }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 25).forEach { m ->
                            OutlinedButton(onClick = {
                                Focus.start(context, m)
                                focusLeft = m * 60
                            }) { Text("$m min") }
                        }
                    }
                }
            } else {
                draftSteps.forEachIndexed { i, title ->
                    StepRow(
                        title = title,
                        done = null,
                        onToggle = null,
                        onRemove = { draftSteps.removeAt(i) },
                    )
                }
                StepInput(value = newSub, label = "Add a step (saved with the task)", onValueChange = { newSub = it }) {
                    draftSteps.add(newSub.trim())
                    newSub = ""
                }
            }

            // --- templates (carry their own steps) ---
            val templates by repo.templates.collectAsState(initial = emptyList())
            if (templates.isNotEmpty() && id == 0L) {
                Text("From template", style = MaterialTheme.typography.labelLarge)
                templates.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            todo = todo.copy(title = t.title, category = t.category, priority = t.priority, energy = t.energy, recurrence = t.recurrence)
                            draftSteps.clear()
                            draftSteps.addAll(decodeSteps(t.steps))
                        }, Modifier.weight(1f)) { Text(t.title, maxLines = 1) }
                        IconButton(onClick = { scope.launch { repo.deleteTemplate(t) } }) {
                            Icon(DoodleIcons.Delete, "Delete template", Modifier.size(16.dp))
                        }
                    }
                }
            }
            if (todo.title.isNotBlank()) {
                TextButton(onClick = { scope.launch {
                    val stepTitles = if (id == 0L) draftSteps.toList() else savedSteps.map { it.title }
                    repo.upsertTemplate(
                        Template(
                            title = todo.title, category = todo.category, priority = todo.priority,
                            energy = todo.energy, recurrence = todo.recurrence,
                            steps = encodeSteps(stepTitles),
                        )
                    )
                    android.widget.Toast.makeText(context, "Saved as template", android.widget.Toast.LENGTH_SHORT).show()
                } }) { Text("Save as template") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = todo.dueAt)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    todo = todo.copy(dueAt = state.selectedDateMillis)
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }

    if (showTimePicker) {
        val cal = Calendar.getInstance().apply { timeInMillis = todo.reminderAt ?: todo.dueAt ?: timeInMillis }
        val state = rememberTimePickerState(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Reminder time") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    val base = Calendar.getInstance().apply {
                        timeInMillis = todo.dueAt ?: System.currentTimeMillis()
                        set(Calendar.HOUR_OF_DAY, state.hour)
                        set(Calendar.MINUTE, state.minute)
                        set(Calendar.SECOND, 0)
                    }
                    todo = todo.copy(reminderAt = base.timeInMillis)
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } },
        )
    }
}

/** One step line: a checkbox for saved steps, a bullet for draft steps of a new task. */
@Composable
private fun StepRow(
    title: String,
    done: Boolean?,
    onToggle: ((Boolean) -> Unit)?,
    onRemove: () -> Unit,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (done != null && onToggle != null) {
            Checkbox(checked = done, onCheckedChange = onToggle)
        } else {
            Text("•", Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Text(
            title, Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            textDecoration = if (done == true) TextDecoration.LineThrough else null,
        )
        if (onMoveUp != null || onMoveDown != null) {
            IconButton(onClick = { onMoveUp?.invoke() }, enabled = onMoveUp != null, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.KeyboardArrowUp, "Move step up", Modifier.size(18.dp))
            }
            IconButton(onClick = { onMoveDown?.invoke() }, enabled = onMoveDown != null, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.KeyboardArrowDown, "Move step down", Modifier.size(18.dp))
            }
        }
        IconButton(onClick = onRemove) {
            Icon(DoodleIcons.Delete, "Remove step", Modifier.size(18.dp))
        }
    }
}

/** Text field with an "Add" action for a new step. */
@Composable
private fun StepInput(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    onAdd: () -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        trailingIcon = {
            if (value.isNotBlank()) TextButton(onClick = onAdd) { Text("Add") }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun encodeSteps(titles: List<String>): String =
    if (titles.isEmpty()) "" else org.json.JSONArray(titles).toString()

private fun decodeSteps(json: String): List<String> {
    if (json.isBlank()) return emptyList()
    return runCatching {
        val arr = org.json.JSONArray(json)
        (0 until arr.length()).map { arr.getString(it) }
    }.getOrDefault(emptyList())
}
