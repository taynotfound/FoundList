package de.taymaerz.foundlist.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.compose.*
import androidx.navigation.NavGraph.Companion.findStartDestination
import de.taymaerz.foundlist.FoundListApp
import de.taymaerz.foundlist.ui.screens.EditScreen
import de.taymaerz.foundlist.ui.screens.HistoryScreen
import de.taymaerz.foundlist.ui.screens.SettingsScreen
import de.taymaerz.foundlist.ui.screens.StatsScreen
import de.taymaerz.foundlist.ui.screens.TodayScreen
import de.taymaerz.foundlist.ui.theme.DoodleIcons
import de.taymaerz.foundlist.util.AutoBackup
import de.taymaerz.foundlist.util.Prefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun FoundListApp(startNewTask: Boolean = false, startTodoId: Long? = null) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val repo = (context.applicationContext as FoundListApp).repository
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    LaunchedEffect(startNewTask) {
        if (startNewTask) nav.navigate("edit/0")
    }
    LaunchedEffect(startTodoId) {
        startTodoId?.let { nav.navigate("edit/$it") }
    }

    // A reminder you never allowed can't fire, and Android 13+ blocks them by default.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Prefs.askedNotifications.value &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Prefs.askedNotifications.value = true
            Prefs.save(context)
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // An empty list plus a configured backup folder is what a reinstall looks like.
    val scope = rememberCoroutineScope()
    var restoreJson by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (!Prefs.onboarded.value || AutoBackup.folder(context) == null) return@LaunchedEffect
        if (repo.open.first().isEmpty()) restoreJson = AutoBackup.readLatest(context)
    }

    val tabs = listOf(
        Triple("today", "Today", DoodleIcons.List),
        Triple("history", "History", DoodleIcons.History),
        Triple("settings", "Settings", DoodleIcons.Settings),
    )

    Scaffold(
        bottomBar = {
            if (route in tabs.map { it.first }) {
                NavigationBar {
                    tabs.forEach { (dest, label, icon) ->
                        NavigationBarItem(
                            selected = route == dest,
                            onClick = {
                                nav.navigate(dest) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(icon, label) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = "today") {
            composable("today") { TodayScreen(repo, padding, onEdit = { nav.navigate("edit/$it") }) }
            composable("history") { HistoryScreen(repo, padding, onEdit = { nav.navigate("edit/$it") }) }
            composable("settings") { SettingsScreen(repo, padding, onStats = { nav.navigate("stats") }) }
            composable("stats") { StatsScreen(repo, onBack = { nav.popBackStack() }) }
            composable("edit/{id}") { entry ->
                val id = entry.arguments?.getString("id")?.toLongOrNull() ?: 0L
                EditScreen(repo, id, onDone = { nav.popBackStack() })
            }
        }
    }

    if (!Prefs.onboarded.value) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Welcome to FoundList") },
            text = {
                Text(
                    "A few things that make it easier:\n\n" +
                        "• Break a task into steps - they stay on the task.\n" +
                        "• \"Just one thing\" shows the smallest next task.\n" +
                        "• Energy tags filter tasks you can do right now.\n" +
                        "• Everything optional is in Settings. Nothing punishes you."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Prefs.onboarded.value = true
                    Prefs.save(context)
                }) { Text("Got it") }
            },
        )
    }

    if (Prefs.onboarded.value) {
        restoreJson?.let { json ->
            AlertDialog(
                onDismissRequest = { restoreJson = null },
                title = { Text("Restore your backup?") },
                text = {
                    Text(
                        "FoundList found the automatic backup in the folder you picked, " +
                            "but this list is empty. Bring those tasks back?"
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        restoreJson = null
                        scope.launch { repo.importJson(json) }
                    }) { Text("Restore") }
                },
                dismissButton = {
                    TextButton(onClick = { restoreJson = null }) { Text("Start empty") }
                },
            )
        }
    }
}
