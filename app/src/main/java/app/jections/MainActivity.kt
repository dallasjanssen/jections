package app.jections

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.ui.MainViewModel
import app.jections.ui.nav.JectionsNavHost
import app.jections.ui.theme.JectionsTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            JectionsTheme(settings.themeMode, settings.accent) {
                JectionsNavHost(vm)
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
        if (intent == null) return
        if (intent.action == ACTION_SHOW_PERMISSIONS_RATIONALE ||
            intent.action == ACTION_VIEW_PERMISSION_USAGE
        ) {
            vm.pendingDestination.value = app.jections.ui.nav.Routes.PRIVACY
            intent.action = null
            return
        }
        val dest = intent.getStringExtra(EXTRA_DESTINATION) ?: return
        vm.pendingDestination.value = when (dest) {
            DEST_LOG_SHOT -> intent.getLongExtra(EXTRA_SHOT_ID, 0L).takeIf { it > 0 }
                ?.let { app.jections.ui.nav.Routes.editShot(it) } ?: app.jections.ui.nav.Routes.newShot()
            // Moving the date is planning a shot, or editing the one already planned.
            DEST_CHANGE_DATE -> intent.getLongExtra(EXTRA_SHOT_ID, 0L).takeIf { it > 0 }
                ?.let { app.jections.ui.nav.Routes.editShot(it) } ?: app.jections.ui.nav.Routes.newShot(planned = true)
            DEST_LEVELS -> app.jections.ui.nav.Routes.LEVELS
            else -> null
        }
        intent.removeExtra(EXTRA_DESTINATION)
        intent.removeExtra(EXTRA_SHOT_ID)
    }

    companion object {
        const val EXTRA_DESTINATION = "destination"
        const val EXTRA_SHOT_ID = "shot_id"
        const val DEST_LOG_SHOT = "log_shot"
        const val DEST_LEVELS = "levels"
        const val DEST_CHANGE_DATE = "change_date"
        private const val ACTION_SHOW_PERMISSIONS_RATIONALE = "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"
        private const val ACTION_VIEW_PERMISSION_USAGE = "android.intent.action.VIEW_PERMISSION_USAGE"
    }
}
