package app.jections.ui.screens.settings

import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jections.R
import app.jections.data.Catalog
import app.jections.data.db.InjectionSiteEntity
import app.jections.domain.RotationMode
import app.jections.domain.Validators
import app.jections.ui.MainViewModel
import app.jections.ui.components.StateSwitch
import app.jections.ui.components.ColorDot
import app.jections.ui.components.ColorSwatches
import app.jections.ui.components.ConfirmDialog
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.components.errorText
import app.jections.ui.nav.Nav
import kotlinx.coroutines.launch

/** Enable, reorder, rename and add injection sites; choose how the next site is recommended. */
@Composable
fun SitesScreen(vm: MainViewModel, nav: Nav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<InjectionSiteEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<InjectionSiteEntity?>(null) }
    var deleteShotCount by remember { mutableIntStateOf(0) }

    ScreenScaffold(
        title = stringResource(R.string.settings_sites),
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
            IconButton(onClick = { adding = true }) {
                Icon(Icons.Default.Add, stringResource(R.string.sites_add))
            }
        },
    ) { padding ->
        val d = data ?: return@ScreenScaffold
        val ordered = d.sites.sortedBy { it.sortOrder }
        val recommended = d.recommendedSiteId()
        ContentColumn(padding) {
            // 16dp, not 96: the 96 was clearance for a floating button that no longer sits
            // here, and it left a screenful of list ending in a band of nothing.
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
                item {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.sites_rotation_mode), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        SegmentedSelector(
                            RotationMode.entries, d.settings.rotationMode,
                            label = { stringResource(if (it == RotationMode.ORDERED) R.string.sites_mode_ordered else R.string.sites_mode_least_recent) },
                            onSelect = { mode -> vm.updateSettings { it.copy(rotationMode = mode) } },
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(if (d.settings.rotationMode == RotationMode.ORDERED) R.string.sites_mode_ordered_help else R.string.sites_mode_least_recent_help),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        InfoNote(stringResource(R.string.sites_hint))
                    }
                    SectionHeader(stringResource(R.string.sites_order))
                }
                items(ordered, key = { it.id }) { site ->
                    val index = ordered.indexOf(site)
                    // One line per site. Reorder, edit and delete used to sit on a second row of
                    // their own, which made every site 109dp tall -- four of them filled the screen
                    // on a phone, for a list whose whole purpose is to be seen in order. The four
                    // icon buttons collapse into one overflow, and only the control that shows
                    // state, the visibility switch, stays on the row.
                    var menu by remember { mutableStateOf(false) }
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ColorDot(site.colorHex, size = 14.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(site.name, style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val labels = listOfNotNull(
                                    if (site.id == recommended) stringResource(R.string.sites_next_up) else null,
                                    if (site.isUnknown) stringResource(R.string.sites_unknown_note) else null,
                                )
                                if (labels.isNotEmpty()) Text(labels.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(8.dp))
                            StateSwitch(checked = site.visible, onCheckedChange = { want ->
                                scope.launch { vm.container.catalog.updateSites(listOf(site.copy(visible = want))) }
                            })
                            Box {
                                IconButton(onClick = { menu = true }) {
                                    Icon(Icons.Default.MoreVert, stringResource(R.string.sites_actions, site.name))
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_move_up)) },
                                        leadingIcon = { Icon(Icons.Default.KeyboardArrowUp, null) },
                                        enabled = index > 0,
                                        onClick = {
                                            scope.launch { vm.container.catalog.reorderSites(ordered.toMutableList().also { it.add(index - 1, it.removeAt(index)) }) }
                                            menu = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_move_down)) },
                                        leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                                        enabled = index < ordered.lastIndex,
                                        onClick = {
                                            scope.launch { vm.container.catalog.reorderSites(ordered.toMutableList().also { it.add(index + 1, it.removeAt(index)) }) }
                                            menu = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_edit)) },
                                        leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                        onClick = { editing = site; menu = false },
                                    )
                                    if (!site.isBuiltIn) DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_delete)) },
                                        leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                        onClick = {
                                            scope.launch { deleteShotCount = vm.container.catalog.shotCountForSite(site.id); pendingDelete = site }
                                            menu = false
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

    if (adding || editing != null) {
        val site = editing
        val d = data
        var name by remember(site) { mutableStateOf(site?.name.orEmpty()) }
        var color by remember(site) { mutableStateOf(site?.colorHex ?: Catalog.dosePalette.first()) }
        val others = d?.sites.orEmpty().filter { it.id != site?.id }.map { it.name }
        val error = Validators.siteName(name, others).takeIf { name.isNotBlank() }
        AlertDialog(
            onDismissRequest = { adding = false; editing = null },
            title = { Text(stringResource(if (site == null) R.string.sites_add else R.string.sites_edit)) },
            text = {
                Column {
                    OutlinedTextField(name, { name = it.take(50) }, label = { Text(stringResource(R.string.field_name)) },
                        isError = error != null, supportingText = errorText(error)?.let { { Text(it) } }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                    ColorSwatches(Catalog.dosePalette, color, onSelect = { color = it })
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && error == null, onClick = {
                    scope.launch {
                        if (site == null) vm.container.catalog.addSite(name, color)
                        else vm.container.catalog.updateSites(listOf(site.copy(name = name.trim(), colorHex = color)))
                    }
                    adding = false; editing = null
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { adding = false; editing = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    pendingDelete?.let { site ->
        ConfirmDialog(
            stringResource(R.string.sites_delete_title, site.name),
            if (deleteShotCount > 0) pluralStringResource(R.plurals.sites_delete_body_used, deleteShotCount, deleteShotCount)
            else stringResource(R.string.sites_delete_body),
            stringResource(R.string.action_delete),
            onConfirm = { scope.launch { vm.container.catalog.deleteSite(site) } },
            onDismiss = { pendingDelete = null },
        )
    }
}
