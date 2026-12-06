package de.taymaerz.foundlist.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.taymaerz.foundlist.data.TodoRepository
import de.taymaerz.foundlist.ui.components.TodoCard
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(repo: TodoRepository, outerPadding: PaddingValues, onEdit: (Long) -> Unit) {
    val todos by repo.completed.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    Scaffold(
        modifier = Modifier.padding(bottom = outerPadding.calculateBottomPadding()),
        topBar = { TopAppBar(title = { Text("History") }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (todos.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Completed tasks show up here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                Modifier.padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(todos, key = { it.id }) { todo ->
                    TodoCard(
                        todo = todo,
                        onToggle = { scope.launch { repo.setDone(todo, false) } },
                        onClick = { onEdit(todo.id) },
                        onDelete = {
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
                        },
                    )
                }
            }
        }
    }
}
