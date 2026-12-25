package app.jections.ui.screens.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.ui.components.SelectableChip
import app.jections.R
import app.jections.data.ReminderSettings
import app.jections.domain.FluidUnit
import app.jections.domain.HeightUnit
import app.jections.domain.WeightUnit
import app.jections.ui.MainViewModel
import app.jections.ui.components.HeightInput
import app.jections.ui.components.InfoNote
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.components.SwitchRow
import app.jections.ui.components.WeightInput
import app.jections.ui.rememberFmt
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Short, skippable setup: nothing here is required and no account exists. Every step can be
 * revisited in Settings, so "Skip setup" leaves a fully working app.
 */
@Composable
fun OnboardingScreen(vm: MainViewModel, onDone: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var accepted by rememberSaveable { mutableStateOf(false) }
    var alreadyTaking by rememberSaveable { mutableStateOf(true) }
    var medicationId by rememberSaveable { mutableStateOf<Long?>(null) }
    var doseMg by rememberSaveable { mutableStateOf<Double?>(null) }
    var currentWeight by rememberSaveable { mutableStateOf<Double?>(null) }
    var weightInvalid by rememberSaveable { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val reminder by vm.container.settings.reminder.collectAsStateWithLifecycle(ReminderSettings())
    fun hasNotificationPermission(): Boolean = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun setReminders(on: Boolean) {
        scope.launch { vm.container.settings.updateReminder { it.copy(enabled = on) } }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        setReminders(granted)
    }
    val steps = 5

    fun finish() {
        if (finishing) return
        finishing = true
        scope.launch {
            try {
                val today = LocalDate.now()
                currentWeight.takeIf { !weightInvalid }?.let { kg ->
                    vm.container.days.setWeight(today, kg)
                }
                vm.container.settings.update { s ->
                    s.copy(
                        onboardingDone = true,
                        disclaimerAcceptedAtMs = if (accepted) System.currentTimeMillis() else s.disclaimerAcceptedAtMs,
                        preferredMedicationId = medicationId ?: s.preferredMedicationId,
                        preferredDoseMg = if (medicationId != null) doseMg else s.preferredDoseMg,
                        weightStartKg = currentWeight.takeIf { !weightInvalid }?.let { s.weightStartKg ?: it } ?: s.weightStartKg,
                        weightStartDate = currentWeight.takeIf { !weightInvalid }?.let { s.weightStartDate ?: today.toString() } ?: s.weightStartDate,
                    )
                }
                onDone()
            } catch (t: Throwable) {
                finishing = false
                throw t
            }
        }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(24.dp).imePadding()) {
            LinearProgressIndicator(progress = { (step + 1f) / steps }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                AnimatedContent(step, label = "onboarding") { s ->
                    when (s) {
                        0 -> Column {
                            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
                            Text(stringResource(R.string.app_tagline), style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(24.dp))
                            Text(stringResource(R.string.onboarding_welcome_body), style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.height(24.dp))
                            InfoNote(stringResource(R.string.disclaimer_long))
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.not_affiliated_notice), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .toggleable(value = accepted, role = Role.Checkbox, onValueChange = { accepted = it }),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(accepted, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.onboarding_accept), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        1 -> Column {
                            Text(stringResource(R.string.onboarding_stage_title), style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(16.dp))
                            SegmentedSelector(listOf(true, false), alreadyTaking,
                                { stringResource(if (it) R.string.onboarding_already else R.string.onboarding_planning) },
                                { alreadyTaking = it })
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(if (alreadyTaking) R.string.onboarding_already_help else R.string.onboarding_planning_help),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        2 -> Column {
                            Text(stringResource(R.string.onboarding_medication_title), style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(R.string.optional), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(16.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                data?.medications.orEmpty().forEach { m ->
                                    SelectableChip(medicationId == m.id, { medicationId = m.id; doseMg = null }, label = { Text(m.name) })
                                }
                            }
                            medicationId?.let { id ->
                                Spacer(Modifier.height(16.dp))
                                Text(stringResource(R.string.field_dose), style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    data?.dosesFor(id).orEmpty().forEach { dose ->
                                        SelectableChip(doseMg == dose.strengthMg, { doseMg = dose.strengthMg }, label = { Text(fmt.dose(dose.strengthMg)) })
                                    }
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                            Text(pluralStringResource(R.plurals.onboarding_frequency, settings.daysBetweenShots, settings.daysBetweenShots), style = MaterialTheme.typography.titleSmall)
                            Slider(
                                value = settings.daysBetweenShots.toFloat(),
                                onValueChange = { v -> vm.updateSettings { it.copy(daysBetweenShots = v.toInt().coerceIn(1, 30)) } },
                                valueRange = 1f..30f, steps = 28,
                            )
                        }
                        3 -> Column {
                            Text(stringResource(R.string.onboarding_units_title), style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(16.dp))
                            SegmentedSelector(WeightUnit.entries, settings.weightUnit, { fmt.weightUnitLabel(it) },
                                { u -> vm.updateSettings { it.copy(weightUnit = u) } })
                            Spacer(Modifier.height(12.dp))
                            SegmentedSelector(HeightUnit.entries, settings.heightUnit,
                                { stringResource(when (it) { HeightUnit.CM -> R.string.unit_cm; HeightUnit.IN -> R.string.unit_in; HeightUnit.FT -> R.string.unit_ft }) },
                                { u -> vm.updateSettings { it.copy(heightUnit = u) } })
                            Spacer(Modifier.height(12.dp))
                            SegmentedSelector(FluidUnit.entries, settings.fluidUnit, { fmt.fluidUnitLabel(it) },
                                { u -> vm.updateSettings { it.copy(fluidUnit = u) } })
                            Spacer(Modifier.height(24.dp))
                            WeightInput(currentWeight, settings.weightUnit, { currentWeight = it }, Modifier.fillMaxWidth(),
                                label = stringResource(R.string.onboarding_current_weight), onInvalidChange = { weightInvalid = it })
                            Spacer(Modifier.height(12.dp))
                            HeightInput(settings.heightInches, settings.heightUnit, { v -> vm.updateSettings { it.copy(heightInches = v) } }, Modifier.fillMaxWidth())
                            Spacer(Modifier.height(12.dp))
                            WeightInput(settings.goalWeightKg, settings.weightUnit, { v -> vm.updateSettings { it.copy(goalWeightKg = v) } },
                                Modifier.fillMaxWidth(), label = stringResource(R.string.field_goal_weight))
                        }
                        else -> Column {
                            Text(stringResource(R.string.onboarding_reminders_title), style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(16.dp))
                            Text(stringResource(R.string.onboarding_reminders_body), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(16.dp))
                            // Permission granted before this step counts as opting in.
                            LaunchedEffect(Unit) {
                                if (Build.VERSION.SDK_INT >= 33 && hasNotificationPermission()) setReminders(true)
                            }
                            val remindersOn = reminder.enabled && hasNotificationPermission()
                            SwitchRow(
                                stringResource(if (remindersOn) R.string.onboarding_reminders_on else R.string.onboarding_enable_reminders),
                                remindersOn,
                                { want ->
                                    if (want && !hasNotificationPermission()) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    else setReminders(want)
                                },
                            )
                            Spacer(Modifier.height(24.dp))
                            Text(stringResource(R.string.onboarding_import_body), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { finish() },
                    enabled = !finishing && (step > 0 || accepted),
                ) { Text(stringResource(R.string.onboarding_skip)) }
                Spacer(Modifier.weight(1f))
                if (step > 0) OutlinedButton(onClick = { step-- }, enabled = !finishing) { Text(stringResource(R.string.action_back)) }
                Spacer(Modifier.height(0.dp))
                Button(
                    enabled = !finishing && (step > 0 || accepted),
                    onClick = { if (step == steps - 1) finish() else step++ },
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text(stringResource(if (step == steps - 1) R.string.action_done else R.string.action_continue)) }
            }
            if (step == 0 && !accepted) {
                Text(stringResource(R.string.onboarding_accept_required), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
