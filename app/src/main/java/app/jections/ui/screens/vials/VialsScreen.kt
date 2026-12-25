package app.jections.ui.screens.vials

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.domain.Vials
import app.jections.ui.MainViewModel
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionCard
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.WarnNote
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt
import kotlin.math.abs

/**
 * Vials in use, with how much is left in each.
 *
 * Every figure on this screen is derived from the shot history at the moment it is drawn. Nothing
 * here is a stored counter, so a shot edited or deleted anywhere else in the app corrects these
 * numbers with no further action.
 */
@Composable
fun VialsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()

    ScreenScaffold(
        title = stringResource(R.string.vials_title),
        onBack = nav::back,
        // In the app bar rather than on a floating button, matching the other list screens here:
        // these rows carry their own controls, which is exactly where a floating button lands.
        actions = {
            IconButton(onClick = { nav.go(Routes.editVial(0)) }) {
                Icon(Icons.Default.Add, stringResource(R.string.vials_add))
            }
        },
    ) { padding ->
        val statuses = data?.vialStatuses.orEmpty()
        ContentColumn(padding) {
            if (statuses.isEmpty()) {
                Column(Modifier.padding(16.dp)) { InfoNote(stringResource(R.string.vials_empty)) }
                return@ContentColumn
            }
            val (inUse, finished) = statuses.partition { !it.vial.archived }
            LazyColumn(Modifier.fillMaxWidth()) {
                if (inUse.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.vials_in_use)) }
                    items(inUse, key = { it.vial.id }) { VialRow(it) { nav.go(Routes.editVial(it.vial.id)) } }
                }
                if (finished.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.vials_finished)) }
                    items(finished, key = { it.vial.id }) { VialRow(it) { nav.go(Routes.editVial(it.vial.id)) } }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun VialRow(status: Vials.Status, onClick: () -> Unit) {
    val fmt = rememberFmt()
    val v = status.vial
    SectionCard(title = null, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                v.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val badge = when {
                v.archived -> stringResource(R.string.vial_badge_archived)
                status.isEmpty -> stringResource(R.string.vial_badge_empty)
                else -> null
            }
            badge?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            stringResource(R.string.vial_summary_line, fmt.number(v.concentrationMgPerMl, 3), fmt.number(v.totalVolumeMl, 2)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { status.usedFraction },
            modifier = Modifier.fillMaxWidth(),
            // Material 1.3 draws a dot at the end of the track by default, which on a "how much
            // is left" bar reads as a mark on the scale rather than as decoration.
            drawStopIndicator = {},
        )
        Spacer(Modifier.height(6.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                // Clamped at zero here only. A vial holds no negative volume, so "-0.5 ml left"
                // is not a sentence about the world -- but the size of the discrepancy is the one
                // figure that says whether this is a rounding artefact or a missed entry, so the
                // banner below carries it rather than the domain's sign being thrown away.
                stringResource(R.string.vial_remaining, fmt.number(status.remainingMl.coerceAtLeast(0.0), 2)),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.vial_remaining_units, fmt.number(status.remainingUnits.coerceAtLeast(0.0), 0)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (status.shotCount > 0) {
            Text(
                pluralStringResource(R.plurals.vial_shots_drawn, status.shotCount, status.shotCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // The countdown is about medication going off, so an empty vial has nothing to count.
        //
        // A vial drawn down to nothing was still being given a red "Discard today", which attaches
        // urgency to an act nobody needs reminding of: the thing is empty, it goes in the bin, and
        // "Empty" is already on the row saying so. Red is the app's strongest signal and it was
        // spending it on the one case where no dose is at stake.
        val days = status.daysUntilDiscard
        if (days != null && !v.archived && status.remainingMl > 0.0) {
            Spacer(Modifier.height(4.dp))
            when {
                days < 0 -> {
                    val past = abs(days).toInt()
                    Text(
                        pluralStringResource(R.plurals.vial_discard_past, past, past),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                days == 0L -> Text(
                    stringResource(R.string.vial_discard_today),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                else -> Text(
                    pluralStringResource(R.plurals.vial_discard_in, days.toInt(), days.toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Not shown on a vial already put away: a finished vial is in the bin, the figure cannot
        // be acted on, and a red block on a record nobody can change reads as an accusation.
        if (status.isOverdrawn && !status.vial.archived) {
            Spacer(Modifier.height(8.dp))
            WarnNote(stringResource(
                R.string.vial_overdrawn,
                fmt.number(-status.remainingMl, 2),
                fmt.number(-status.remainingUnits, 0),
            ))
        }
    }
}
