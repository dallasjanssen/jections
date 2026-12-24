package app.tidemark.ui.screens.shots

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
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidemark.R
import app.tidemark.core.TrackerData
import app.tidemark.data.db.ShotEntity
import app.tidemark.ui.MainViewModel
import app.tidemark.ui.components.ContentColumn
import app.tidemark.ui.components.DoseBadge
import app.tidemark.ui.components.EmptyState
import app.tidemark.ui.components.ScreenScaffold
import app.tidemark.ui.nav.Nav
import app.tidemark.ui.nav.Routes
import app.tidemark.ui.rememberFmt

@Composable
fun ShotsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    ScreenScaffold(
        title = stringResource(R.string.nav_shots),
        onBack = null,
        actions = {
            IconButton(onClick = { nav.go(Routes.newShot(planned = true)) }) {
                Icon(Icons.AutoMirrored.Outlined.EventNote, stringResource(R.string.summary_plan_shot))
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { nav.go(Routes.newShot()) }, icon = { Icon(Icons.Default.Add, null) },
                text = { Text(stringResource(R.string.action_log_shot)) })
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        ContentColumn(padding) {
            if (d.shots.isEmpty()) {
                EmptyState(Icons.Outlined.Vaccines, stringResource(R.string.shots_empty_title), stringResource(R.string.shots_empty_body),
                    actionLabel = stringResource(R.string.action_log_shot), onAction = { nav.go(Routes.newShot()) })
                return@ContentColumn
            }
            val groups = d.shots.sortedByDescending { it.occurredAtEpochMs }.groupBy { fmt.localDate(it.occurredAtEpochMs) }
            LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                groups.forEach { (date, list) ->
                    item(key = "h$date") {
                        Text(fmt.dayHeader(date), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
                    }
                    items(list, key = { it.id }) { shot ->
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            ShotRow(shot, d, onClick = { nav.go(Routes.editShot(shot.id)) },
                                onMarkTaken = if (!shot.wasTaken) ({ vm.markTaken(shot.id) }) else null,
                                onTakeAgain = if (shot.wasTaken) ({ nav.go(Routes.copyShot(shot.id)) }) else null)
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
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
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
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
                    SuggestionChip(onClick = onClick, label = { Text(stringResource(R.string.shot_planned)) })
                }
            }
            val site = shot.injectionSiteId?.let { d.sitesById[it]?.name } ?: shot.siteName
            val parts = listOfNotNull(
                fmt.time(shot.occurredAtEpochMs),
                site,
                shot.painLevel?.let { stringResource(R.string.shot_pain_short, it) },
            )
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (shot.notes.isNotBlank()) {
                Text(shot.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onMarkTaken != null) TextButton(onClick = onMarkTaken) { Text(stringResource(R.string.action_mark_taken)) }
        else if (onTakeAgain != null) TextButton(onClick = onTakeAgain) { Text(stringResource(R.string.action_take_again)) }
    }
}
