package de.taymaerz.foundlist

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import de.taymaerz.foundlist.ui.FoundListApp as AppRoot
import de.taymaerz.foundlist.ui.theme.FoundListTheme
import de.taymaerz.foundlist.util.AutoBackup
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FoundListTheme {
                AppRoot(
                    startNewTask = intent?.action == "de.taymaerz.foundlist.NEW_TASK",
                    startTodoId = intent?.getLongExtra("todoId", 0L)?.takeIf { it > 0L },
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // leaving the app is the moment a backup is most likely to be the last one
        val repo = (application as FoundListApp).repository
        lifecycleScope.launch { AutoBackup.writeNow(this@MainActivity, repo) }
    }
}
