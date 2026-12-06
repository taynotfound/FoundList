package de.taymaerz.foundlist.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * The one network request in FoundList: asking GitHub for the latest release,
 * only when the button is tapped. Nothing is uploaded, nothing is tracked.
 */
object Updates {
    private const val LATEST = "https://api.github.com/repos/taynotfound/FoundList/releases/latest"
    private const val FALLBACK_URL = "https://github.com/taynotfound/FoundList/releases"

    sealed interface Result {
        data class UpToDate(val current: String) : Result
        data class Available(
            val current: String,
            val latest: String,
            val notes: String,
            val url: String,
        ) : Result

        data class Failed(val why: String) : Result
    }

    /** The version this install is running, e.g. "3.1.35". */
    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    }.getOrDefault("0")

    suspend fun check(context: Context): Result = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(LATEST).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "FoundList")
            }
            try {
                if (conn.responseCode != 200) {
                    Result.Failed("GitHub answered ${conn.responseCode}")
                } else {
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    val latest = json.optString("tag_name").removePrefix("v").trim()
                    val current = currentVersion(context)
                    if (latest.isNotBlank() && isNewer(latest, current)) {
                        Result.Available(
                            current = current,
                            latest = latest,
                            notes = json.optString("body").trim().take(600),
                            url = json.optString("html_url").ifBlank { FALLBACK_URL },
                        )
                    } else {
                        Result.UpToDate(current)
                    }
                }
            } finally {
                conn.disconnect()
            }
        }.getOrElse { Result.Failed(it.message ?: "no connection") }
    }

    fun open(context: Context, url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** true when [candidate] ("3.1.36") is a higher version than [current] ("3.1.30"). */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(s: String) = s.substringBefore('-').split('.').mapNotNull { it.trim().toIntOrNull() }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
