package de.taymaerz.foundlist.util

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

/** App preferences. SharedPreferences + Compose state, nothing fancier needed. */
object Prefs {
    enum class ThemeMode { SYSTEM, LIGHT, DARK }
    enum class Gamification { OFF, GENTLE, XP, HP_BAR, GARDEN }
    enum class Palette { DYNAMIC, TEAL, LAVENDER, FOREST, SUNSET, MONO }

    lateinit var themeMode: MutableState<ThemeMode>
    lateinit var palette: MutableState<Palette>
    lateinit var gamification: MutableState<Gamification>
    lateinit var handwritingFont: MutableState<Boolean>
    /** minutes the notification "snooze" button adds; user-selectable */
    lateinit var snoozeMinutes: MutableState<Int>
    /** epoch millis of the last successful export, 0 = never */
    lateinit var lastBackupAt: MutableState<Long>
    /** so the notification permission is asked once, not on every launch */
    lateinit var askedNotifications: MutableState<Boolean>
    lateinit var onboarded: MutableState<Boolean>
    /** SAF tree uri of the folder automatic backups go to, blank = off */
    lateinit var autoBackupUri: MutableState<String>
    /** epoch millis of the last automatic write, 0 = never */
    lateinit var lastAutoBackupAt: MutableState<Long>

    val snoozeLabel: String
        get() = if (snoozeMinutes.value % 60 == 0) "In ${snoozeMinutes.value / 60}h" else "In ${snoozeMinutes.value} min"

    fun init(context: Context) {
        val sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        themeMode = mutableStateOf(ThemeMode.valueOf(sp.getString("theme", "SYSTEM")!!))
        palette = mutableStateOf(Palette.valueOf(sp.getString("palette", "DYNAMIC")!!))
        gamification = mutableStateOf(Gamification.valueOf(sp.getString("gamification", "GENTLE")!!))
        handwritingFont = mutableStateOf(sp.getBoolean("handwriting", true))
        snoozeMinutes = mutableStateOf(sp.getInt("snoozeMinutes", 60))
        lastBackupAt = mutableStateOf(sp.getLong("lastBackupAt", 0L))
        askedNotifications = mutableStateOf(sp.getBoolean("askedNotifications", false))
        onboarded = mutableStateOf(sp.getBoolean("onboarded", false))
        autoBackupUri = mutableStateOf(sp.getString("autoBackupUri", "")!!)
        lastAutoBackupAt = mutableStateOf(sp.getLong("lastAutoBackupAt", 0L))
    }

    fun save(context: Context) {
        context.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit()
            .putString("theme", themeMode.value.name)
            .putString("palette", palette.value.name)
            .putString("gamification", gamification.value.name)
            .putBoolean("handwriting", handwritingFont.value)
            .putInt("snoozeMinutes", snoozeMinutes.value)
            .putLong("lastBackupAt", lastBackupAt.value)
            .putBoolean("askedNotifications", askedNotifications.value)
            .putBoolean("onboarded", onboarded.value)
            .putString("autoBackupUri", autoBackupUri.value)
            .putLong("lastAutoBackupAt", lastAutoBackupAt.value)
            .apply()
    }
}
