package app.jections.ui.screens.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.outlined.Vaccines
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.data.db.ShotEntity
import app.jections.domain.ShotSchedule
import app.jections.ui.components.ConfirmDialog
import java.time.ZoneId
import app.jections.R
import app.jections.core.TrackerData
import app.jections.ui.MainViewModel
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.DoseBadge
import app.jections.ui.components.EmptyState
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt

@Composable
fun ShotsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    var pendingTake by remember { mutableStateOf<Pair<ShotEntity, ShotEntity>?>(null) }
    ScreenScaffold(
        title = stringResource(R.string.nav_shots),
        onBack = null,
        actions = {
            IconButton(onClick = { nav.go(Routes.newShot(planned = true)) }) {
                Icon(Icons.AutoMirrored.Outlined.EventNote, stringResource(R.string.summary_plan_shot))
            }
            // In the app bar, not floating. The list's bottom padding cleared the FAB at the end
            // of the list but nothing stops a floating button covering the middle of it, and on
            // this screen it sat over a row's "Log again". The three settings lists moved their
            // Add here for the same reason, so all four now agree.
            IconButton(onClick = { nav.go(Routes.newShot()) }) {
                Icon(Icons.Default.Add, stringResource(R.string.action_log_shot))
            }
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        pendingTake?.let { (shot, clash) ->
            ConfirmDialog(
                title = stringResource(R.string.shot_same_day_confirm_title),
                text = stringResource(
                    R.string.shot_same_day_confirm_body,
                    fmt.dose(clash.dosageStrengthMg), clash.medicationName,
                    fmt.time(clash.occurredAtEpochMs),
                ),
                confirmLabel = stringResource(R.string.action_mark_taken),
                onConfirm = { vm.markTaken(shot.id); pendingTake = null },
                onDismiss = { pendingTake = null },
                destructive = false,
            )
        }
        ContentColumn(padding) {
            if (d.shots.isEmpty()) {
                EmptyState(Icons.Outlined.Vaccines, stringResource(R.string.shots_empty_title), stringResource(R.string.shots_empty_body),
                    actionLabel = stringResource(R.string.action_log_shot), onAction = { nav.go(Routes.newShot()) })
                return@ContentColumn
            }
            val sorted = d.shots.sortedByDescending { it.occurredAtEpochMs }
            // Flat, dense list with the date inline: weekly shots no longer cost one header per row.
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                items(sorted, key = { it.id }) { shot ->
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        ShotRow(shot, d, onClick = { nav.go(Routes.editShot(shot.id)) },
                            // Marking a planned shot taken writes a dose with no form in between,
                            // so it is the one logging path that can land a second dose on a day
                            // without ever showing what is already there. It asks first, and only
                            // when there is something to ask about.
                            onMarkTaken = if (!shot.wasTaken) ({
                                val clash = ShotSchedule.sameDayDose(
                                    shots = d.shots,
                                    occurredAtMs = System.currentTimeMillis(),
                                    zone = ZoneId.systemDefault(),
                                    medicationId = shot.medicationId,
                                    excludingShotId = shot.id,
                                )
                                if (clash == null) vm.markTaken(shot.id) else pendingTake = shot to clash
                            }) else null,
                            onTakeAgain = if (shot.wasTaken) ({ nav.go(Routes.copyShot(shot.id)) }) else null)
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

/**
 * The "Planned" marker, as plain text rather than a chip with its own click handler.
 *
 * Styled to read as a label; carries no action of its own, so it stays inside the row's merged
 * semantics and is announced together with the shot it belongs to.
 */
@Composable
private fun PlannedLabel() {
    Text(
        stringResource(R.string.shot_planned),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** One shot: dose badge, medication, time, site, pain and notes; planned shots are labelled. */
@Composable
fun ShotRow(
    shot: ShotEntity,
    d: TrackerData,
    onClick: () -> Unit,
    onMarkTaken: (() -> Unit)? = null,
    onTakeAgain: (() -> Unit)? = null,
) {
    val fmt = rememberFmt()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DoseBadge(fmt.dose(shot.dosageStrengthMg), shot.dosageColorHex)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(shot.medicationName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (!shot.wasTaken) {
                    Spacer(Modifier.width(6.dp))
                    // Not a chip with its own onClick. A clickable child forms its own semantics
                    // node and drops out of the row's merged text, so a screen reader announced the
                    // dose, the drug and the date of a planned shot with nothing saying it had not
                    // been given -- the single fact the label exists to carry.
                    PlannedLabel()
                }
            }
            val site = shot.injectionSiteId?.let { d.sitesById[it]?.name } ?: shot.siteName
            // The vial was captured on the form and shown nowhere afterwards, which made the one
            // field identifying the physical object in the fridge write-only. Someone handing over
            // mid-course needs it here, not three taps in.
            val vial = shot.vialId?.let { d.vialsById[it]?.label }
            val parts = listOfNotNull(
                fmt.dateTime(shot.occurredAtEpochMs),
                site,
                vial,
                shot.painLevel?.let { stringResource(R.string.shot_pain_short, it) },
            )
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (shot.notes.isNotBlank()) {
                Text(shot.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // Each row's action names its own shot. A column of eight identical "Log again" buttons is
        // navigable by sight and not by ear.
        val actionDesc = stringResource(
            R.string.shot_log_again_desc, fmt.dose(shot.dosageStrengthMg), shot.medicationName,
            fmt.date(fmt.localDate(shot.occurredAtEpochMs)),
        )
        if (onMarkTaken != null) {
            TextButton(onClick = onMarkTaken, modifier = Modifier.semantics { contentDescription = actionDesc }) {
                Text(stringResource(R.string.action_mark_taken))
            }
        } else if (onTakeAgain != null) {
            TextButton(onClick = onTakeAgain, modifier = Modifier.semantics { contentDescription = actionDesc }) {
                Text(stringResource(R.string.action_take_again))
            }
        }
    }
}
