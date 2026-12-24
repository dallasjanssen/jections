package app.tidemark.ui.screens.settings

import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import app.tidemark.R
import app.tidemark.data.db.MedicationEntity
import app.tidemark.ui.MainViewModel
import app.tidemark.ui.components.ColorDot
import app.tidemark.ui.components.ConfirmDialog
import app.tidemark.ui.components.ContentColumn
import app.tidemark.ui.components.InfoNote
import app.tidemark.ui.components.ScreenScaffold
import app.tidemark.ui.nav.Nav
import app.tidemark.ui.nav.Routes
import app.tidemark.ui.rememberFmt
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
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { nav.go(Routes.editMedication(0)) }, icon = { Icon(Icons.Default.Add, null) },
                text = { Text(stringResource(R.string.medications_add)) })
        },
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbar) },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        ContentColumn(padding) {
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)) {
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
                                if (doses.isNotEmpty()) {
                                    Row(Modifier.padding(top = 4.dp)) {
                                        doses.take(8).forEach { dose ->
                                            ColorDot(dose.colorHex, modifier = Modifier.padding(end = 4.dp), size = 10.dp)
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Text(doses.joinToString(", ") { fmt.dose(it.strengthMg) }, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                            Switch(checked = m.visible, onCheckedChange = { want ->
                                scope.launch {
                                    if (!vm.container.catalog.setMedicationVisible(m, want)) snackbar.showSnackbar(lastVisibleMessage)
                                }
                            })
                            IconButton(onClick = { nav.go(Routes.editMedication(m.id)) }) {
                                Icon(Icons.Outlined.Edit, stringResource(R.string.action_edit))
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    shotCount = vm.container.catalog.shotCountForMedication(m.id)
                                    pendingDelete = m
                                }
                            }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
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
