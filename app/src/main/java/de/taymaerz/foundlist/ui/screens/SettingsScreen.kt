package de.taymaerz.foundlist.ui.screens

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.taymaerz.foundlist.data.TodoRepository
import de.taymaerz.foundlist.reminders.Reminders
import de.taymaerz.foundlist.ui.theme.DoodleIcons
import de.taymaerz.foundlist.util.AutoBackup
import de.taymaerz.foundlist.util.Prefs
import de.taymaerz.foundlist.util.Updates
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(repo: TodoRepository, outerPadding: PaddingValues, onStats: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var notificationsAllowed by remember { mutableStateOf(Reminders.notificationsAllowed(context)) }
    var update by remember { mutableStateOf<Updates.Result?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    // system settings are where a denied permission actually gets fixed, so re-read on return
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = Reminders.notificationsAllowed(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationsAllowed = granted || Reminders.notificationsAllowed(context) }

    val askForNotifications = {
        Prefs.askedNotifications.value = true
        Prefs.save(context)
        val canAsk = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (canAsk) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // already denied (or pre-13 where notifications are on by default)
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            scope.launch {
                context.contentResolver.openOutputStream(it)?.use { out ->
                    out.write(repo.exportJson().toByteArray())
                }
                Prefs.lastBackupAt.value = System.currentTimeMillis()
                Prefs.save(context)
                Toast.makeText(context, "Exported ✔", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            scope.launch {
                val json = context.contentResolver.openInputStream(it)?.use { s -> s.readBytes().decodeToString() }
                val report = json?.let { j -> runCatching { repo.importJson(j) }.getOrNull() }
                val msg = when {
                    report == null -> "Couldn't read that file"
                    report.skipped == 0 && report.templates == 0 ->
                        "Imported ${report.imported} task${if (report.imported == 1) "" else "s"} ✔"
                    else ->
                        "Imported ${report.imported}, skipped ${report.skipped} already here" +
                            if (report.templates > 0) ", ${report.templates} template(s)" else ""
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        modifier = Modifier.padding(bottom = outerPadding.calculateBottomPadding()),
        topBar = { TopAppBar(title = { Text("Settings") }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Appearance", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

            Text("Theme", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Prefs.ThemeMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = Prefs.themeMode.value == m,
                        onClick = { Prefs.themeMode.value = m; Prefs.save(context) },
                        shape = SegmentedButtonDefaults.itemShape(i, Prefs.ThemeMode.entries.size),
                    ) { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }

            Text("Colors", style = MaterialTheme.typography.labelLarge)
            Prefs.Palette.entries.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { Prefs.palette.value = p; Prefs.save(context) }.padding(vertical = 4.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    RadioButton(selected = Prefs.palette.value == p, onClick = { Prefs.palette.value = p; Prefs.save(context) })
                    Text(
                        when (p) {
                            Prefs.Palette.DYNAMIC -> "Match wallpaper (Android 12+)"
                            Prefs.Palette.TEAL -> "Calm teal"
                            Prefs.Palette.LAVENDER -> "Lavender"
                            Prefs.Palette.FOREST -> "Forest"
                            Prefs.Palette.SUNSET -> "Sunset"
                            Prefs.Palette.MONO -> "Monochrome"
                        }
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(
                Modifier.fillMaxWidth().clickable {
                    Prefs.handwritingFont.value = !Prefs.handwritingFont.value; Prefs.save(context)
                },
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Handwriting font", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "The whole app in a hand-drawn script",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = Prefs.handwritingFont.value,
                    onCheckedChange = { Prefs.handwritingFont.value = it; Prefs.save(context) },
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Gamification", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text(
                "Choose how much game you want. Nothing ever punishes you.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Prefs.Gamification.entries.forEach { g ->
                Row(
                    Modifier.fillMaxWidth().clickable { Prefs.gamification.value = g; Prefs.save(context) }.padding(vertical = 4.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    RadioButton(selected = Prefs.gamification.value == g, onClick = { Prefs.gamification.value = g; Prefs.save(context) })
                    Column {
                        Text(
                            when (g) {
                                Prefs.Gamification.OFF -> "Off"
                                Prefs.Gamification.GENTLE -> "Gentle"
                                Prefs.Gamification.XP -> "XP & levels"
                                Prefs.Gamification.HP_BAR -> "HP bar"
                                Prefs.Gamification.GARDEN -> "Garden"
                            }
                        )
                        Text(
                            when (g) {
                                Prefs.Gamification.OFF -> "No game elements at all"
                                Prefs.Gamification.GENTLE -> "Kind words and small milestones"
                                Prefs.Gamification.XP -> "Tasks give XP, levels grow slowly"
                                Prefs.Gamification.HP_BAR -> "Overdue bites, done heals - never dies"
                                Prefs.Gamification.GARDEN -> "Each done task grows your garden"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Reminders", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

            // A reminder you never allowed can't fire. Show the state, offer the fix.
            SettingsRow(
                icon = { Icon(DoodleIcons.Bell, null) },
                title = if (notificationsAllowed) "Notifications: allowed" else "Notifications: blocked - tap to allow",
                onClick = askForNotifications,
            )
            if (Build.VERSION.SDK_INT >= 31 && !Reminders.exactAlarmsAllowed(context)) {
                SettingsRow(
                    icon = { Icon(DoodleIcons.Timer, null) },
                    title = "Allow exact reminder timing",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                    .setData(Uri.parse("package:${context.packageName}"))
                            )
                        }.onFailure {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            )
                        }
                    },
                )
            }
            SettingsRow(icon = { Icon(DoodleIcons.Sparkle, null) }, title = "Send a test reminder", onClick = {
                Reminders.test(context)
                Toast.makeText(context, "Test reminder in 10 seconds", Toast.LENGTH_SHORT).show()
            })

            Text(
                "How long the snooze button on a notification waits",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val snoozeChoices = listOf(15, 30, 60, 120)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                snoozeChoices.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = Prefs.snoozeMinutes.value == m,
                        onClick = { Prefs.snoozeMinutes.value = m; Prefs.save(context) },
                        shape = SegmentedButtonDefaults.itemShape(i, snoozeChoices.size),
                    ) { Text(if (m % 60 == 0) "${m / 60}h" else "${m}m") }
                }
            }
            Text(
                "On Android 12+ exact alarms can be turned off. Reminders still arrive, sometimes late.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Data", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

            SettingsRow(icon = { Icon(DoodleIcons.Stats, null) }, title = "Statistics", onClick = onStats)
            SettingsRow(icon = { Icon(DoodleIcons.Save, null) }, title = "Export backup (JSON)", onClick = {
                exportLauncher.launch("foundlist-backup.json")
            })
            SettingsRow(icon = { Icon(DoodleIcons.Import, null) }, title = "Import backup", onClick = {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            })
            Text(
                backupStatus(Prefs.lastBackupAt.value),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Export is a manual, forgettable action; a folder makes it automatic.
            val treeLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocumentTree()
            ) { tree ->
                tree?.let {
                    scope.launch {
                        if (!AutoBackup.setFolder(context, it)) {
                            snackbar.showSnackbar("Couldn't keep access to that folder")
                            return@launch
                        }
                        val wrote = AutoBackup.writeNow(context, repo)
                        snackbar.showSnackbar(
                            if (wrote) "Automatic backups on" else "Folder saved, but the first backup failed"
                        )
                    }
                }
            }
            SettingsRow(
                icon = { Icon(DoodleIcons.Save, null) },
                title = if (Prefs.autoBackupUri.value.isBlank()) {
                    "Automatic backup: off - pick a folder"
                } else {
                    "Automatic backup: on"
                },
                onClick = { treeLauncher.launch(null) },
            )
            if (Prefs.autoBackupUri.value.isNotBlank()) {
                Text(
                    "After each change FoundList writes ${AutoBackup.FILE_NAME} to " +
                        "\"${AutoBackup.folderName(context) ?: "the folder you picked"}\". " +
                        "A folder your own cloud syncs is a backup you never have to remember.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SettingsRow(
                    icon = { Icon(DoodleIcons.Import, null) },
                    title = "Restore from automatic backup",
                    onClick = {
                        scope.launch {
                            val json = AutoBackup.readLatest(context)
                            if (json == null) {
                                snackbar.showSnackbar("No backup in that folder yet")
                            } else {
                                repo.importJson(json)
                                snackbar.showSnackbar("Backup restored")
                            }
                        }
                    },
                )
                SettingsRow(
                    icon = { Icon(DoodleIcons.Sweep, null) },
                    title = "Stop automatic backups",
                    onClick = {
                        AutoBackup.clear(context)
                        Toast.makeText(context, "Automatic backups off", Toast.LENGTH_SHORT).show()
                    },
                )
            }
            SettingsRow(icon = { Icon(DoodleIcons.Sweep, null) }, title = "Clear completed tasks", onClick = {
                scope.launch {
                    // deleting finished tasks used to be silent and final; keep them for an undo
                    val cleared = repo.clearCompleted()
                    val res = snackbar.showSnackbar(
                        "Cleared ${cleared.todos.size} finished task${if (cleared.todos.size == 1) "" else "s"}",
                        actionLabel = "Undo",
                    )
                    if (res == SnackbarResult.ActionPerformed) repo.restore(cleared)
                }
            })
            SettingsRow(icon = { Icon(DoodleIcons.Bell, null) }, title = "Notification settings", onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            })
            // Sideloaded APKs never get an update prompt, so the app has to offer one itself.
            SettingsRow(
                icon = { Icon(DoodleIcons.Sparkle, null) },
                title = when (val s = update) {
                    null -> if (checkingUpdate) "Checking for updates…" else "Check for updates"
                    is Updates.Result.UpToDate -> "Up to date · v${s.current}"
                    is Updates.Result.Available -> "Update to v${s.latest} available - tap to open"
                    is Updates.Result.Failed -> "Couldn't check for updates - tap to retry"
                },
                onClick = {
                    when (val s = update) {
                        is Updates.Result.Available -> Updates.open(context, s.url)
                        else -> if (!checkingUpdate) {
                            scope.launch {
                                checkingUpdate = true
                                update = Updates.check(context)
                                checkingUpdate = false
                            }
                        }
                    }
                },
            )
            (update as? Updates.Result.Available)?.let { s ->
                if (s.notes.isNotBlank()) {
                    Text(
                        s.notes.lines().filter { it.isNotBlank() }.take(4).joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            (update as? Updates.Result.Failed)?.let { s ->
                Text(
                    "Still works offline: ${s.why}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SettingsRow(icon = { Icon(DoodleIcons.Code, null) }, title = "Source code", onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/taynotfound/FoundList")))
            })

            Text(
                "FoundList ${Updates.currentVersion(context)} · made with ♥ for brains that wander",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }
}

/** "Last backup 12 days ago" - the only safety net this app has, so make it visible. */
private fun backupStatus(lastBackupAt: Long): String {
    if (lastBackupAt == 0L) return "No backup yet. Export one and keep it somewhere safe."
    val days = ((System.currentTimeMillis() - lastBackupAt) / (24L * 60 * 60 * 1000)).toInt()
    return when {
        days <= 0 -> "Last backup: today"
        days == 1 -> "Last backup: yesterday"
        days < 60 -> "Last backup: $days days ago"
        else -> "Last backup: a long time ago - worth doing again"
    }
}

@Composable
private fun SettingsRow(icon: @Composable () -> Unit, title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon()
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}
