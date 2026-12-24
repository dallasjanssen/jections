package app.tidemark.ui.screens.settings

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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import app.tidemark.data.db.SideEffectDefinitionEntity
import app.tidemark.domain.Validators
import app.tidemark.ui.MainViewModel
import app.tidemark.ui.components.ConfirmDialog
import app.tidemark.ui.components.ContentColumn
import app.tidemark.ui.components.InfoNote
import app.tidemark.ui.components.ScreenScaffold
import app.tidemark.ui.components.errorText
import app.tidemark.ui.nav.Nav
import kotlinx.coroutines.launch

@Composable
fun SideEffectsScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<SideEffectDefinitionEntity?>(null) }
    var usedDays by remember { mutableIntStateOf(0) }

    ScreenScaffold(
        title = stringResource(R.string.settings_side_effects),
        onBack = nav::back,
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Default.Add, null) },
                text = { Text(stringResource(R.string.side_effects_add)) })
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        val ordered = d.sideEffectDefs.sortedBy { it.sortOrder }
        ContentColumn(padding) {
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)) {
                item { InfoNote(stringResource(R.string.side_effects_hint), Modifier.padding(16.dp)) }
                items(ordered, key = { it.id }) { def ->
                    val index = ordered.indexOf(def)
                    Column {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(def.name, Modifier.weight(1f))
                            IconButton(enabled = index > 0, onClick = {
                                scope.launch { vm.container.catalog.reorderSideEffects(ordered.toMutableList().also { it.add(index - 1, it.removeAt(index)) }) }
                            }) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.action_move_up)) }
                            IconButton(enabled = index < ordered.lastIndex, onClick = {
                                scope.launch { vm.container.catalog.reorderSideEffects(ordered.toMutableList().also { it.add(index + 1, it.removeAt(index)) }) }
                            }) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.action_move_down)) }
                            Switch(checked = def.visible, onCheckedChange = { want ->
                                scope.launch { vm.container.catalog.updateSideEffects(listOf(def.copy(visible = want))) }
                            })
                            if (!def.isBuiltIn) IconButton(onClick = {
                                scope.launch { usedDays = vm.container.catalog.dayCountForSideEffect(def.id); pendingDelete = def }
                            }) { Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete)) }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (adding) {
        var name by remember { mutableStateOf("") }
        val others = data?.sideEffectDefs.orEmpty().map { it.name }
        val error = Validators.name(name, others).takeIf { name.isNotBlank() }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.side_effects_add)) },
            text = {
                OutlinedTextField(name, { name = it.take(50) }, label = { Text(stringResource(R.string.field_name)) },
                    isError = error != null, supportingText = errorText(error)?.let { { Text(it) } }, singleLine = true)
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && error == null, onClick = {
                    scope.launch { vm.container.catalog.addSideEffect(name) }
                    adding = false
                }) { Text(stringResource(R.string.action_add)) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    pendingDelete?.let { def ->
        ConfirmDialog(
            stringResource(R.string.side_effects_delete_title, def.name),
            if (usedDays > 0) pluralStringResource(R.plurals.side_effects_delete_used, usedDays, usedDays)
            else stringResource(R.string.side_effects_delete_body),
            stringResource(R.string.action_delete),
            onConfirm = { scope.launch { vm.container.catalog.deleteSideEffect(def) } },
            onDismiss = { pendingDelete = null },
        )
    }
    Spacer(Modifier.height(0.dp))
}
