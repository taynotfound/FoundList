package de.taymaerz.foundlist.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.taymaerz.foundlist.data.TodoRepository
import de.taymaerz.foundlist.ui.theme.DoodleIcons
import java.util.Calendar

/** Streak-free stats: totals, a weekday chart and a calm 8-week trend. No guilt. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(repo: TodoRepository, onBack: () -> Unit) {
    val completed by repo.completed.collectAsStateWithLifecycle(initialValue = emptyList())
    val open by repo.open.collectAsStateWithLifecycle(initialValue = emptyList())

    val byWeekday = IntArray(7)
    completed.forEach { t ->
        t.doneAt?.let {
            val dow = Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.DAY_OF_WEEK)
            byWeekday[(dow + 5) % 7]++ // Mon=0
        }
    }
    val max = byWeekday.max().coerceAtLeast(1)
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    val byCategory = completed.groupingBy { it.category.ifBlank { "(none)" } }.eachCount()
        .entries.sortedByDescending { it.value }.take(6)

    // last 8 weeks, oldest first - a trend, not a streak
    val weeks = 8
    val weekMillis = 7L * 24 * 60 * 60 * 1000
    val now = System.currentTimeMillis()
    val weekly = IntArray(weeks)
    completed.forEach { t ->
        t.doneAt?.let { at ->
            val ago = ((now - at) / weekMillis).toInt()
            if (ago in 0 until weeks) weekly[weeks - 1 - ago]++
        }
    }
    val weekMax = weekly.max().coerceAtLeast(1)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Statistics") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(DoodleIcons.Back, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Done", completed.size.toString(), Modifier.weight(1f))
                StatCard("Open", open.size.toString(), Modifier.weight(1f))
            }

            Text("Last 8 weeks", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(
                Modifier.fillMaxWidth().height(96.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = androidx.compose.ui.Alignment.Bottom,
            ) {
                weekly.forEachIndexed { i, n ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    ) {
                        Text(
                            n.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(2.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((8 + (n.toFloat() / weekMax) * 56).dp),
                        ) {}
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (i == weeks - 1) "now" else "${weeks - 1 - i}w",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Text("By weekday", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            days.forEachIndexed { i, d ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(d, Modifier.width(44.dp), style = MaterialTheme.typography.labelMedium)
                    LinearProgressIndicator(
                        progress = { byWeekday[i].toFloat() / max },
                        modifier = Modifier.weight(1f).height(8.dp),
                    )
                    Text(
                        "  ${byWeekday[i]}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (byCategory.isNotEmpty()) {
                Text("By category", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                byCategory.forEach { (cat, n) ->
                    Row {
                        Text(cat, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("$n", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
