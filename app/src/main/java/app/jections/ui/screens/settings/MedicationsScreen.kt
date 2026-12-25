package app.jections.ui.screens.settings

import app.jections.data.Catalog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.data.db.MedicationEntity
import app.jections.ui.MainViewModel
import app.jections.ui.components.StateSwitch
import app.jections.ui.components.ColorDot
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.nav.Nav
import app.jections.ui.nav.Routes
import app.jections.ui.rememberFmt
import kotlinx.coroutines.launch

@Composable
fun MedicationsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val fmt = rememberFmt()
    val scope = rememberCoroutineScope()
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<MedicationEntity?>(null) }
    var shotCount by remember { mutableIntStateOf(0) }
    val lastVisibleMessage = stringResource(R.string.error_no_visible_medication)

    ScreenScaffold(
        title = stringResource(R.string.settings_medications),
        onBack = nav::back,
        // Add sits in the app bar, not on a floating button. These three screens are lists whose
        // rows carry their own controls at the right edge, which is exactly where a floating button
        // lands: on first sight of a full list it covered the bottom row's switch and overflow, and
        // the only way to reach them was to scroll -- a gesture whose whole purpose was to move a
        // button out of the way. Hiding it on scroll helped and did not fix the view the screen
        // opens on. In the bar the action is always reachable and never on top of anything.
        //
        // Summary and Shots keep their floating button: logging a shot is the app's primary action
        // and those rows have nothing at their right edge to cover.
        actions = {
            IconButton(onClick = { nav.go(Routes.editMedication(0)) }) {
                Icon(Icons.Default.Add, stringResource(R.string.medications_add))
            }
        },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        ContentColumn(padding) {
            // 16dp, not 96: the 96 was clearance for a floating button that no longer sits
            // here, and it left a screenful of list ending in a band of nothing.
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
                item {
                    InfoNote(stringResource(R.string.medications_hint), Modifier.padding(16.dp))
                }
                items(d.medications, key = { it.id }) { m ->
                    val doses = d.dosesFor(m.id)
                    Column {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.bodyLarge)
                                Text(d.typesById[m.typeId]?.name.orEmpty(), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                // Said on the row, not just implied by the switch being off. The
                                // row otherwise presents an authoritative-looking titration
                                // ladder for a molecule with no approved dosing anywhere, which
                                // is the part a reviewer or a regulator objects to -- a printed
                                // ladder normalises the thing whatever the toggle says.
                                if (m.typeId in Catalog.investigationalTypeIds) {
                                    Text(stringResource(R.string.medication_investigational),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error)
                                }
                                if (doses.isNotEmpty()) {
                                    // A flow, not a row: at a 200% font setting the summary had no
                                    // width left beside the swatches and was cut to "6 dose...".
                                    // Wrapped, the swatches keep their line and the text keeps its
                                    // meaning.
                                    // Dots on their own line, text beneath. Inline, the text began
                                    // wherever the swatches happened to end, so a list of nine
                                    // medications with different dose counts had four different
                                    // left edges down its third line -- a 41dp rag, and the most
                                    // visible rhythm failure on any screen in the app.
                                    Column(Modifier.padding(top = 4.dp)) {
                                        FlowRow(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            doses.take(8).forEach { dose ->
                                                ColorDot(dose.colorHex, modifier = Modifier.padding(end = 4.dp), size = 10.dp)
                                            }
                                        }
                                        // A count and a range, not the whole list. Spelled out, the
                                        // six tirzepatide strengths overran the row and were cut
                                        // mid-number -- "2.5 mg, 5 mg, 7.5" -- with no ellipsis to
                                        // show anything was missing. The full list is one tap away
                                        // in the editor.
                                        val sorted = doses.map { it.strengthMg }.sorted()
                                        Text(
                                            pluralStringResource(
                                                R.plurals.medication_dose_range, sorted.size, sorted.size,
                                                fmt.dose(sorted.first()), fmt.dose(sorted.last()),
                                            ),
                                            modifier = Modifier.padding(top = 2.dp),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            // The same anatomy as the injection sites: the one control that shows
                            // state stays on the row, and the rest go behind one overflow. This
                            // screen kept its three trailing buttons when Sites lost them, so two
                            // lists doing the same job in the same settings menu no longer look
                            // like they came from different apps -- and Delete is no longer a
                            // mis-tap away from Edit, which was the reason for the 8dp gap below.
                            Spacer(Modifier.width(8.dp))
                            StateSwitch(checked = m.visible, onCheckedChange = { want ->
                                scope.launch {
                                    if (!vm.container.catalog.setMedicationVisible(m, want)) snackbar.showSnackbar(lastVisibleMessage)
                                }
                            })
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { menu = true }) {
                                    Icon(Icons.Default.MoreVert, stringResource(R.string.medications_actions, m.name))
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_edit)) },
                                        leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                        onClick = { menu = false; nav.go(Routes.editMedication(m.id)) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_delete)) },
                                        leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                        onClick = {
                                            menu = false
                                            scope.launch {
                                                shotCount = vm.container.catalog.shotCountForMedication(m.id)
                                                pendingDelete = m
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    pendingDelete?.let { m ->
        ConfirmDialog(
            stringResource(R.string.medications_delete_title, m.name),
            if (shotCount > 0) pluralStringResource(R.plurals.medications_delete_body_used, shotCount, shotCount)
            else stringResource(R.string.medications_delete_body),
            stringResource(R.string.action_delete),
            onConfirm = {
                scope.launch {
                    if (!vm.container.catalog.deleteMedication(m)) snackbar.showSnackbar(lastVisibleMessage)
                }
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
