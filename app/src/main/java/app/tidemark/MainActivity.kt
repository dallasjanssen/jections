package app.tidemark

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidemark.ui.MainViewModel
import app.tidemark.ui.nav.TidemarkNavHost
import app.tidemark.ui.theme.TidemarkTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            TidemarkTheme(settings.themeMode, settings.accent) {
                TidemarkNavHost(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.onForeground()
    }

    private fun handleIntent(intent: Intent?) {
        val dest = intent?.getStringExtra(EXTRA_DESTINATION) ?: return
        vm.pendingDestination.value = when (dest) {
            DEST_LOG_SHOT -> intent.getLongExtra(EXTRA_SHOT_ID, 0L).takeIf { it > 0 }
                ?.let { app.tidemark.ui.nav.Routes.editShot(it) } ?: app.tidemark.ui.nav.Routes.newShot()
            DEST_LEVELS -> app.tidemark.ui.nav.Routes.LEVELS
            else -> null
        }
        intent.removeExtra(EXTRA_DESTINATION)
    }

    companion object {
        const val EXTRA_DESTINATION = "destination"
        const val EXTRA_SHOT_ID = "shot_id"
        const val DEST_LOG_SHOT = "log_shot"
        const val DEST_LEVELS = "levels"
    }
}
