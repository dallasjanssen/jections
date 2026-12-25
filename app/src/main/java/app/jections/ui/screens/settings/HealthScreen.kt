package app.jections.ui.screens.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.health.HealthAvailability
import app.jections.health.HealthImportResult
import app.jections.health.HealthImporter
import app.jections.ui.MainViewModel
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SwitchRow
import app.jections.ui.nav.Nav
import app.jections.ui.rememberFmt
import kotlinx.coroutines.launch

/**
 * Optional import from Health Connect (calories, protein, water, weight). Read-only, on-device,
 * and never required: the app works the same without it.
 */
@Composable
fun HealthScreen(vm: MainViewModel, nav: Nav) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val fmt = rememberFmt()
    val scope = rememberCoroutineScope()
    val importer = vm.container.health
    var availability by remember { mutableStateOf(HealthAvailability.AVAILABLE) }
    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    var requestable by remember { mutableStateOf(importer.permissions) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { result ->
        granted = result
    }

    suspend fun refresh() {
        availability = importer.availability()
        requestable = importer.requestablePermissions()
        granted = importer.grantedPermissions()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { refresh() }
    }

    val dataGranted = granted.intersect(importer.permissions)
    val missingPermissions = requestable - granted

    // Format strings are read during composition (so a locale change recomposes) and formatted
    // later, when the import finishes.
    // A plural, so the count is only known when the import finishes. Resources come from
    // LocalContext, which is itself replaced on a locale change, so this recomposes too.
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    val importFailedFormat = stringResource(R.string.health_import_failed_format)
    val noPermissionText = stringResource(R.string.health_no_permission)
    val unsupportedText = stringResource(R.string.health_unsupported)

    val unavailableNote = when (availability) {
        HealthAvailability.NOT_INSTALLED -> stringResource(R.string.health_not_installed)
        HealthAvailability.UPDATE_REQUIRED -> stringResource(R.string.health_update_required)
        HealthAvailability.UNSUPPORTED -> stringResource(R.string.health_unsupported)
        HealthAvailability.AVAILABLE -> null
    }

    ScreenScaffold(stringResource(R.string.settings_health), onBack = nav::back) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.health_intro), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    InfoNote(stringResource(R.string.health_privacy_note))
                    if (unavailableNote != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(unavailableNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        if (availability != HealthAvailability.UNSUPPORTED) {
                            TextButton(onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW,
                                        "market://details?id=${HealthImporter.PROVIDER}".toUri()))
                                }
                            }) { Text(stringResource(R.string.health_open_store)) }
                        }
                    }
                }
                if (availability == HealthAvailability.AVAILABLE) {
                    HorizontalDivider()
                    Column(Modifier.padding(16.dp)) {
                        if (dataGranted.isEmpty()) {
                            Text(stringResource(R.string.health_no_permission), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { permissionLauncher.launch(requestable) }) {
                                Text(stringResource(R.string.health_grant))
                            }
                        } else {
                            Text(pluralStringResource(R.plurals.health_granted, dataGranted.size, dataGranted.size),
                                style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                            Button(
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        val result = importer.import()
                                        message = when (result) {
                                            is HealthImportResult.Success -> res.getQuantityString(
                                                R.plurals.health_import_success_format, result.daysChanged,
                                                result.daysChanged, fmt.date(result.from), fmt.date(result.to))
                                            HealthImportResult.NoPermission -> noPermissionText
                                            is HealthImportResult.Unavailable -> unsupportedText
                                            is HealthImportResult.Failed -> importFailedFormat.format(result.message)
                                        }
                                        if (result is HealthImportResult.Success) vm.checkMilestone()
                                        busy = false
                                        refresh()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                else Text(stringResource(R.string.health_import_now))
                            }
                            if (missingPermissions.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = { permissionLauncher.launch(requestable) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(R.string.health_manage_permissions))
                                }
                            }
                            message?.let {
                                Spacer(Modifier.height(8.dp))
                                Text(it, style = MaterialTheme.typography.bodyMedium)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                settings.healthLastImportMs?.let { stringResource(R.string.health_last_import, fmt.dateTime(it)) }
                                    ?: stringResource(R.string.health_never_imported),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                    SwitchRow(stringResource(R.string.health_auto), settings.healthAutoImport,
                        { v -> vm.updateSettings { it.copy(healthAutoImport = v) } }, stringResource(R.string.health_auto_help),
                        enabled = dataGranted.isNotEmpty())
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.health_window_help), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
