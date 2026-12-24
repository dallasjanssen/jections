package app.jections.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.ui.components.SelectableChip
import app.jections.R
import app.jections.reminders.ReminderScheduler
import app.jections.ui.MainViewModel
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionCard
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.SwitchRow
import app.jections.ui.nav.Nav
import app.jections.ui.rememberFmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val leadTimes = listOf(5, 10, 15, 30, 60, 120, 1440)

@Composable
fun NotificationsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val fmt = rememberFmt()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var nextAt by remember { mutableStateOf<Long?>(null) }
    var hasPermission by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }
    var canExact by remember { mutableStateOf(vm.container.reminders.canScheduleExact()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    val reminder = data?.reminder

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        canExact = vm.container.reminders.canScheduleExact()
    }

    LaunchedEffect(data) { nextAt = vm.container.reminders.nextReminderAt() }

    ScreenScaffold(stringResource(R.string.settings_notifications), onBack = nav::back) { padding ->
        val r = reminder ?: return@ScreenScaffold
        var title by remember { mutableStateOf(r.title) }
        var message by remember { mutableStateOf(r.message) }
        LaunchedEffect(title, message) {
            if (title == r.title && message == r.message) return@LaunchedEffect
            delay(300)
            vm.container.settings.updateReminder { it.copy(title = title, message = message) }
        }
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
                SwitchRow(stringResource(R.string.notifications_enable), r.enabled, { want ->
                    scope.launch {
                        vm.container.settings.updateReminder { it.copy(enabled = want) }
                        if (want && Build.VERSION.SDK_INT >= 33 && !hasPermission) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }, stringResource(R.string.notifications_enable_help))
                if (r.enabled) {
                    if (!hasPermission) {
                        InfoNote(stringResource(R.string.notifications_permission_needed), Modifier.padding(16.dp))
                        TextButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= 33) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            Text(stringResource(R.string.notifications_grant))
                        }
                    }
                    if (!canExact) {
                        InfoNote(stringResource(R.string.notifications_inexact), Modifier.padding(16.dp))
                        TextButton(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()),
                                    )
                                }.onFailure {
                                    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)) }
                                }
                            }
                        }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(stringResource(R.string.notifications_allow_exact)) }
                    }
                    HorizontalDivider()
                    SectionHeader(stringResource(R.string.notifications_lead))
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        leadTimes.forEach { minutes ->
                            SelectableChip(r.leadTimeMinutes == minutes, {
                                scope.launch { vm.container.settings.updateReminder { it.copy(leadTimeMinutes = minutes) } }
                            }, label = {
                                Text(when {
                                    minutes >= 1440 -> androidx.compose.ui.res.pluralStringResource(R.plurals.days, minutes / 1440, minutes / 1440)
                                    minutes >= 60 -> androidx.compose.ui.res.pluralStringResource(R.plurals.hours, minutes / 60, minutes / 60)
                                    else -> androidx.compose.ui.res.pluralStringResource(R.plurals.minutes, minutes, minutes)
                                })
                            })
                        }
                    }
                    SectionHeader(stringResource(R.string.notifications_text))
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        OutlinedTextField(title, { v -> title = v.take(60) },
                            label = { Text(stringResource(R.string.notifications_title_field)) },
                            placeholder = { Text(stringResource(R.string.reminder_default_title)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(message, { v -> message = v.take(160) },
                            label = { Text(stringResource(R.string.notifications_message_field)) },
                            placeholder = { Text(stringResource(R.string.reminder_default_message)) },
                            modifier = Modifier.fillMaxWidth(), minLines = 2)
                        Spacer(Modifier.height(16.dp))
                        val preview = r.copy(title = title, message = message)
                        SectionCard(stringResource(R.string.notifications_preview)) {
                            Text(ReminderScheduler.title(context, preview), style = MaterialTheme.typography.titleSmall)
                            Text(ReminderScheduler.message(context, preview), style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            nextAt?.let { stringResource(R.string.notifications_next, fmt.dateTime(it)) }
                                ?: stringResource(R.string.notifications_next_none),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}
