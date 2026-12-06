package de.taymaerz.foundlist.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.taymaerz.foundlist.data.Energy
import de.taymaerz.foundlist.data.Recurrence
import de.taymaerz.foundlist.data.Todo
import de.taymaerz.foundlist.data.TodoRepository
import de.taymaerz.foundlist.ui.components.TodoCard
import de.taymaerz.foundlist.ui.theme.DoodleIcons
import de.taymaerz.foundlist.util.Game
import de.taymaerz.foundlist.util.Prefs
import kotlinx.coroutines.launch
import java.util.Calendar

private fun startOfToday(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(repo: TodoRepository, outerPadding: PaddingValues, onEdit: (Long) -> Unit) {
    val todos by repo.open.collectAsStateWithLifecycle(initialValue = emptyList())
    // steps are searchable too, so "milk" finds the shopping task
    val allSteps by repo.allSubtasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val stepsByTodo = remember(allSteps) { allSteps.groupBy { it.todoId } }
    val doneToday by repo.completedSince(startOfToday()).collectAsStateWithLifecycle(initialValue = 0)
    val overdueCount by repo.overdueCount().collectAsStateWithLifecycle(initialValue = 0)
    val totalDone by repo.completedCountFlow().collectAsStateWithLifecycle(initialValue = 0)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var query by remember { mutableStateOf("") }
    var energyFilter by remember { mutableStateOf(Energy.ANY) }
    var justOne by remember { mutableStateOf(false) }
    var showLater by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val matches: (Todo) -> Boolean = { t ->
        (query.isBlank() || t.title.contains(query, true) || t.notes.contains(query, true) ||
            t.category.contains(query, true) ||
            stepsByTodo[t.id]?.any { it.title.contains(query, true) } == true) &&
            (energyFilter == Energy.ANY || t.energy == energyFilter || t.energy == Energy.ANY)
    }
    val filtered = todos.filter(matches)
    // Today = not parked in Later, not deferred to tomorrow
    val onToday = filtered.filter { !it.someday && (it.deferredUntil ?: 0L) <= now }
    val later = filtered.filter { it.someday || (it.deferredUntil ?: 0L) > now }

    // "Just one thing" picks the least-effort task first, then the soonest one
    val shown = if (justOne) {
        onToday.sortedWith(
            compareBy({ if (it.energy == Energy.LOW) 0 else 1 }, { it.dueAt ?: Long.MAX_VALUE })
        ).take(1)
    } else onToday
    val (overdue, current) = shown.partition { it.dueAt != null && it.dueAt < now }

    Scaffold(
        modifier = Modifier.padding(bottom = outerPadding.calculateBottomPadding()),
        topBar = { TopAppBar(title = { Text("Today") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onEdit(0L) },
                icon = { Icon(DoodleIcons.Add, null) },
                text = { Text("New task") },
                // Material3 clears the semantics inside the button, which leaves
                // TalkBack with an unlabelled control; name it, and tag it for tests.
                modifier = Modifier
                    .testTag("new-task")
                    .semantics { contentDescription = "New task" },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            GamificationHeader(doneToday, overdueCount, totalDone)

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search tasks and steps") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                FilterChip(
                    selected = energyFilter == Energy.LOW,
                    onClick = { energyFilter = if (energyFilter == Energy.LOW) Energy.ANY else Energy.LOW },
                    label = { Text("Low energy") },
                    leadingIcon = { Icon(DoodleIcons.Energy, null, Modifier.size(16.dp)) },
                )
                FilterChip(
                    selected = energyFilter == Energy.HIGH,
                    onClick = { energyFilter = if (energyFilter == Energy.HIGH) Energy.ANY else Energy.HIGH },
                    label = { Text("High energy") },
                )
                FilterChip(
                    selected = justOne,
                    onClick = { justOne = !justOne },
                    label = { Text("Just one thing") },
                )
            }

            if (doneToday > 0) {
                Text(
                    "You already did $doneToday thing${if (doneToday == 1) "" else "s"} today ✨",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (shown.isEmpty() && later.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (query.isBlank()) "Nothing to do right now.\nEnjoy the quiet, or add a task."
                        else "No tasks match your search.",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (overdue.isNotEmpty()) {
                        item {
                            Text(
                                "From earlier",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        items(overdue, key = { "o${it.id}" }) { todo ->
                            TaskRow(todo, repo, snackbar, onEdit, scope, later = false)
                        }
                        if (current.isNotEmpty()) {
                            item {
                                Text(
                                    "Now",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                    }
                    items(current, key = { it.id }) { todo ->
                        TaskRow(todo, repo, snackbar, onEdit, scope, later = false)
                    }

                    // --- Later: the calm end of the list, out of the way ---
                    if (later.isNotEmpty()) {
                        item {
                            TextButton(
                                onClick = { showLater = !showLater },
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                Text(
                                    (if (showLater) "Hide Later (" else "Later (") + later.size + ")",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                        }
                        if (showLater) {
                            items(later, key = { "l${it.id}" }) { todo ->
                                TaskRow(todo, repo, snackbar, onEdit, scope, later = true)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(80.dp)) } // FAB clearance
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskRow(
    todo: Todo,
    repo: TodoRepository,
    snackbar: SnackbarHostState,
    onEdit: (Long) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    later: Boolean,
) {
    val subtasks by repo.subtasks(todo.id).collectAsStateWithLifecycle(initialValue = emptyList())

    // delete always keeps an undo, steps included - the trash button used to be final
    val deleteWithUndo: () -> Unit = {
        scope.launch {
            val steps = repo.stepsOnce(todo.id)
            repo.delete(todo)
            val res = snackbar.showSnackbar("Deleted \u201C${todo.title}\u201D", actionLabel = "Undo")
            if (res == SnackbarResult.ActionPerformed) {
                val newId = repo.save(todo.copy(id = 0))
                steps.forEachIndexed { i, s ->
                    repo.upsertSubtask(s.copy(id = 0, todoId = newId, position = i))
                }
            }
        }
    }

    // gestures: swipe right = done, swipe left = delete (with undo)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    scope.launch {
                        repo.setDone(todo, true)
                        snackbar.showSnackbar(repo.completionMessage())
                    }
                    false // list update removes the row; don't dismiss visually
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    deleteWithUndo()
                    false
                }
                else -> false
            }
        },
        positionalThreshold = { it * 0.45f }, // deliberate swipes only
    )
    SwipeToDismissBox(
        state = dismissState,
        // artsy: every card leans a little, seeded by id - chaotic but sorted
        modifier = Modifier.graphicsLayer { rotationZ = ((todo.id * 37) % 5 - 2) * 0.35f },
        backgroundContent = {
            val target = dismissState.targetValue
            val engaged = target != SwipeToDismissBoxValue.Settled
            // visual feedback: surface tints toward the action color as you pull,
            // icon + label pop in once the swipe would trigger
            val bg by animateColorAsState(
                when (target) {
                    SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primaryContainer
                    SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surface
                },
                label = "swipeBg",
            )
            val scale by animateFloatAsState(if (engaged) 1.25f else 0.8f, label = "swipeScale")
            Row(
                Modifier.fillMaxSize()
                    .clip(MaterialTheme.shapes.medium)
                    .background(bg)
                    .padding(horizontal = 24.dp),
                horizontalArrangement = if (target == SwipeToDismissBoxValue.StartToEnd) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (target) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        Icon(
                            DoodleIcons.List, "Done",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("done!", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    SwipeToDismissBoxValue.EndToStart -> {
                        Text("delete", color = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(10.dp))
                        Icon(
                            DoodleIcons.Delete, "Delete",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                        )
                    }
                    else -> Unit
                }
            }
        },
    ) {
        TodoCard(
            todo = todo,
            subtaskProgress = if (subtasks.isEmpty()) null else subtasks.count { it.done } to subtasks.size,
            onToggle = { scope.launch {
                val wasOpen = !todo.done
                repo.setDone(todo, wasOpen)
                if (wasOpen) snackbar.showSnackbar(repo.completionMessage())
            } },
            onClick = { onEdit(todo.id) },
            onDelete = deleteWithUndo,
            onNotToday = {
                scope.launch {
                    repo.notToday(todo)
                    val res = snackbar.showSnackbar("Hidden until tomorrow", actionLabel = "Undo")
                    if (res == SnackbarResult.ActionPerformed) repo.save(todo)
                }
            },
            onMoveToLater = if (later) null else ({ scope.launch {
                repo.moveToLater(todo, true)
                val res = snackbar.showSnackbar("Moved to Later", actionLabel = "Undo")
                if (res == SnackbarResult.ActionPerformed) repo.save(todo)
            } }),
            onMoveToToday = if (later) ({ scope.launch {
                repo.moveToLater(todo, false)
                snackbar.showSnackbar("Back on Today")
            } }) else null,
            onSkipRound = if (todo.recurrence != Recurrence.NONE) ({ scope.launch {
                repo.skipRound(todo)
                snackbar.showSnackbar("Skipped this round, next one is already scheduled")
            } }) else null,
        )
    }
}

@Composable
private fun GamificationHeader(doneToday: Int, overdue: Int, totalDone: Int) {
    when (Prefs.gamification.value) {
        Prefs.Gamification.OFF, Prefs.Gamification.GENTLE -> Unit // gentle = snackbar milestones only
        Prefs.Gamification.XP -> {
            val xp = Game.xp(0, totalDone, 0)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(DoodleIcons.Sparkle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Level ${Game.level(xp)} · $xp XP",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                LinearProgressIndicator(
                    progress = { Game.levelProgress(xp) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
        Prefs.Gamification.HP_BAR -> {
            val hp = Game.hp(overdue, doneToday)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(DoodleIcons.Heart, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("HP $hp / 100", style = MaterialTheme.typography.labelLarge)
                }
                LinearProgressIndicator(
                    progress = { hp / 100f },
                    color = if (hp > 60) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
        Prefs.Gamification.GARDEN -> {
            Text(
                Game.garden(totalDone),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}
