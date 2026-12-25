package app.jections.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.jections.R
import app.jections.domain.ValidationError
import app.jections.ui.parseColor

/** Standard screen frame: collapsing top bar with optional back arrow and actions. */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    /** Shorter title shown once the bar has collapsed, where there is less room. */
    collapsedTitle: String? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    // The floating action button sits over the content, so on a list whose rows carry their own
    // controls at the right edge -- a medication's switch, an injection site's edit button -- it
    // covers the very thing being reached for. Hide it while the user drags the content up and
    // bring it back as soon as they drag down, which is where a list's own actions are wanted
    // again. The threshold ignores the pixel-level jitter of a finger resting on the screen.
    var fabVisible by remember { mutableStateOf(true) }
    val fabScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Only a real drag counts. Laying the screen out dispatches scroll events of its
                // own, and reacting to those hid the button before the user had touched anything.
                if (source == NestedScrollSource.UserInput) {
                    if (available.y < -4f) fabVisible = false else if (available.y > 4f) fabVisible = true
                }
                return Offset.Zero
            }
        }
    }
    // A single-row app bar. The large bar spent 152dp, and the medium one 112dp, of every screen on
    // a header holding one word -- on a 384dp-wide phone that is a tenth of the screen before any
    // content. The small bar is 64dp and still fits the longest title the app produces, a full date
    // like "Wednesday, December 24, 2026", because the title sits beside the icons rather than
    // under them. It keeps Material's scroll behaviour.
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection).nestedScroll(fabScroll),
        topBar = {
            TopAppBar(
                title = {
                    val collapsed = collapsedTitle != null && scroll.state.collapsedFraction > 0.5f
                    Text(if (collapsed) collapsedTitle!! else title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = actions,
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            // Shown or not shown outright, rather than animated: AnimatedVisibility collapses to
            // nothing inside the Scaffold's button slot, and a graphicsLayer scale kept the button
            // out of the accessibility tree, which would cost a screen-reader user the action.
            if (fabVisible) floatingActionButton()
        },
        snackbarHost = snackbarHost,
        content = content,
    )
}

/** Keeps content readable on tablets and in landscape. */
@Composable
fun ContentColumn(padding: PaddingValues, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
        Column(modifier.widthIn(max = 720.dp).fillMaxWidth(), content = content)
    }
}

@Composable
fun SectionCard(
    title: String?,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cardModifier = modifier.fillMaxWidth()
    val body: @Composable ColumnScope.() -> Unit = {
        // 12dp, not Material's 16dp: these cards are stacked several to a screen and the inset is
        // paid twice on every one of them, top and bottom.
        Column(Modifier.padding(12.dp)) {
            if (title != null || trailing != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (title != null) {
                        Text(
                            title, style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                    }
                    trailing?.invoke()
                }
                Spacer(Modifier.padding(top = 6.dp))
            }
            content()
        }
    }
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
    val border = CardDefaults.outlinedCardBorder()
    if (onClick != null) Card(onClick = onClick, modifier = cardModifier, colors = colors, border = border, content = body)
    else Card(modifier = cardModifier, colors = colors, border = border, content = body)
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(icon, null, Modifier.padding(14.dp).size(28.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Spacer(Modifier.padding(top = 12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.padding(top = 4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.padding(top = 12.dp))
            androidx.compose.material3.FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun ColorDot(hex: String?, modifier: Modifier = Modifier, size: Dp = 12.dp) {
    Box(modifier.size(size).background(parseColor(hex, MaterialTheme.colorScheme.outline), CircleShape))
}

/** Dose pill: colored dot + "5 mg". Color is decorative; the text carries the meaning. */
@Composable
fun DoseBadge(text: String, hex: String?, modifier: Modifier = Modifier) {
    val c = parseColor(hex, MaterialTheme.colorScheme.primary)
    Row(
        modifier
            .background(c.copy(alpha = 0.14f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(c, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SettingsRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
    // onClick is deliberately last so that a trailing lambda means "what happens when tapped".
    // It used to sit before `trailing`, so every `SettingsRow(...) { nav.go(...) }` passed its
    // lambda as a @Composable that ran during composition: opening Settings then navigated to all
    // twelve of its sub-screens at once and grew the back stack until the app crashed on being
    // backgrounded. Keep any new @Composable slot above this parameter.
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        StateSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * Material's switch with a mark in the thumb: a check when on, a cross when off.
 *
 * Off and on do differ without it -- the thumb moves and the track changes colour -- but in a
 * list where everything is on, there is no neighbour to compare against and no absolute cue
 * saying which end means on. Two reviewers looking at the dark theme said they could not tell
 * whether their medications were switched on. The mark answers that from a single row.
 */
@Composable
fun StateSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true, modifier: Modifier = Modifier) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        thumbContent = {
            Icon(
                if (checked) Icons.Default.Check else Icons.Default.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}

@Composable
fun SectionHeader(text: String, horizontalPadding: Dp = 16.dp) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = horizontalPadding, end = horizontalPadding, top = 20.dp, bottom = 4.dp)
            // Marked as a heading so a screen reader can jump between sections. Without it the
            // Summary and Results screens are a single linear swipe through sixty-odd nodes, and
            // TalkBack's heading control does nothing at all.
            .semantics { heading() },
    )
}

/**
 * A filter chip whose selected state is carried by an outline as well as a fill. The fill alone
 * sat at about 1.1:1 against the surface in the light theme, so on several screens there was no
 * visible difference between a selected chip and an unselected one.
 */
@Composable
fun SelectableChip(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SelectableChipColors = FilterChipDefaults.filterChipColors(),
    leadingIcon: @Composable (() -> Unit)? = null,
    label: @Composable () -> Unit,
) {
    // Material fixes a chip at 32dp whatever the text setting, so at 200% the label is clipped
    // through the middle of the glyphs rather than being shortened: the site chips on the shot
    // form read "Abdome", "Left thi". The height follows the font scale, which keeps the chip a
    // chip at ordinary sizes and lets the word finish at large ones. Capped at 2.0, the largest
    // setting Android offers.
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier.height(FilterChipDefaults.Height * scale),
        enabled = enabled,
        colors = colors,
        leadingIcon = leadingIcon,
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            selectedBorderWidth = 2.dp,
        ),
    )
}

/**
 * A one-of-several choice: a segmented row while the labels fit it, a stacked list of radio rows
 * when they do not.
 *
 * Material's segmented button is a fixed 40dp tall and will not reflow. At a 150% font setting the
 * row clipped "Longest unused" to "Longest" -- a different instruction, with nothing to show a word
 * was missing -- and letting the label wrap made the segment draw through its own pill and over its
 * neighbour. Rather than guess from the font scale alone, the labels are measured against the width
 * actually available: "1M / 3M / 6M / All" still fits as segments at 200%, while "In order /
 * Longest unused" does not fit even at 100% on a narrow phone. Nothing is shrunk; the text stays
 * the size the reader asked for and the control changes shape around it.
 */
@Composable
fun <T> SegmentedSelector(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val labels = options.map { label(it) }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widest = labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
        // Every segment carries Material's horizontal padding; only the selected one carries the
        // check mark, so that is counted once rather than per segment.
        val needed = with(LocalDensity.current) { (widest.toDp() + 24.dp) * options.size + 26.dp }
        if (needed > maxWidth) {
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                options.forEachIndexed { i, o ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = o == selected, role = Role.RadioButton, onClick = { onSelect(o) })
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = o == selected, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(labels[i], style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            return@BoxWithConstraints
        }
        SegmentedRow(options, selected, labels, onSelect)
    }
}

@Composable
private fun <T> SegmentedRow(options: List<T>, selected: T, labels: List<String>, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, o ->
            SegmentedButton(
                selected = o == selected,
                onClick = { onSelect(o) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                // Material's check mark, restored. It was suppressed to save width, which left the
                // selected segment marked by fill alone -- measured at 1.6:1 on dark and 1.1:1 on
                // light, well under the 3:1 a non-text indicator needs, and invisible to anyone who
                // cannot separate the two greens.
            ) { Text(labels[i], maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    error: String? = null,
    decimal: Boolean = true,
) {
    // The unit goes in the label, not only in the suffix. Material hides a suffix while the field
    // is empty and unfocused, so every empty field read "Weight", "Protein", "Water" with no unit
    // anywhere -- and the level estimate is scaled by the weight entered, so a figure typed in the
    // wrong unit quietly corrupts it. Skipped where the label already is the unit.
    val labelled = if (suffix != null && !label.equals(suffix, ignoreCase = true)) "$label ($suffix)" else label
    OutlinedTextField(
        value = value,
        onValueChange = { v -> if (v.length <= 9 && v.all { it.isDigit() || (decimal && (it == '.' || it == ',')) }) onValueChange(v) },
        label = { Text(labelled) },
        suffix = suffix?.let { { Text(it) } },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * A note that wants a second look, as distinct from [InfoNote], which only informs.
 *
 * Styled like the flagged-symptom banner on the day screen rather than inventing a third
 * appearance, so that "stop and check this" looks the same wherever the app says it.
 */
@Composable
fun WarnNote(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
            .padding(12.dp)
            // Announced when it appears or changes, rather than waiting to be swiped onto.
            //
            // These banners carry the safety content: a draw that will not fit a syringe, a vial
            // that disagrees with what was typed, a dose already given today. They appear and
            // disappear as fields are edited, and a sighted reader catches that in peripheral
            // vision. Without a live region a screen-reader user editing a field is told nothing
            // at all, and reaches the warning only by swiping past the number it contradicts.
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Icon(Icons.Outlined.Warning, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
        Spacer(Modifier.width(10.dp))
        // bodyMedium, not bodySmall: the sentence saying a figure may be wrong was the smallest
        // text in a card whose headline figure is 24sp.
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

private fun colorName(hex: String): String = when (hex.uppercase()) {
    "#2BA59B" -> "Teal"
    "#3A86D4" -> "Blue"
    "#5B5FD6" -> "Indigo"
    "#8E52C9" -> "Purple"
    "#C2489A" -> "Magenta"
    "#E0604A" -> "Coral"
    "#D9922B" -> "Amber"
    "#6E9F2E" -> "Green"
    else -> hex
}

/** Swatch grid; selected swatch shows a check and is announced to screen readers. */
@Composable
fun ColorSwatches(colors: List<String>, selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        colors.forEach { hex ->
            val isSel = hex.equals(selected, ignoreCase = true)
            Box(
                Modifier.size(48.dp)
                    .selectable(selected = isSel, role = Role.RadioButton, onClick = { onSelect(hex) })
                    .semantics { contentDescription = colorName(hex) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(36.dp)
                        .background(parseColor(hex), CircleShape)
                        .then(if (isSel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSel) Icon(Icons.Default.Check, null, tint = Color.White)
                }
            }
        }
    }
}

@Composable
fun errorText(e: ValidationError?): String? = e?.let {
    stringResource(when (it) {
        ValidationError.DOSE_NOT_POSITIVE -> R.string.error_dose_not_positive
        ValidationError.DOSE_TOO_LARGE -> R.string.error_dose_too_large
        ValidationError.DOSE_DUPLICATE -> R.string.error_dose_duplicate
        ValidationError.NOTE_TOO_LONG -> R.string.error_note_too_long
        ValidationError.TAKEN_IN_FUTURE -> R.string.error_taken_in_future
        ValidationError.PAIN_OUT_OF_RANGE -> R.string.error_pain_range
        ValidationError.SITE_MISSING -> R.string.error_site_missing
        ValidationError.SITE_NAME_LENGTH -> R.string.error_site_name_length
        ValidationError.SITE_NAME_CHARACTERS -> R.string.error_site_name_characters
        ValidationError.NAME_DUPLICATE -> R.string.error_name_duplicate
        ValidationError.NAME_BLANK -> R.string.error_name_blank
        ValidationError.NAME_TOO_LONG -> R.string.error_name_too_long
        ValidationError.SEVERITY_OUT_OF_RANGE -> R.string.error_severity_range
        ValidationError.NUMBER_INVALID -> R.string.error_number_invalid
        ValidationError.NUMBER_OUT_OF_RANGE -> R.string.error_number_range
        ValidationError.NO_VISIBLE_MEDICATION -> R.string.error_no_visible_medication
    })
}

/** Simple state holder for a one-shot confirmation dialog. */
@Composable
fun <T> rememberPending(): androidx.compose.runtime.MutableState<T?> = remember { mutableStateOf<T?>(null) }


/**
 * A signed share of a dose rendered as "0.8% over" or "2% under".
 *
 * Direction is spelled out rather than left to a minus sign, because a sign in front of a dose is
 * exactly the sort of thing that gets read the wrong way round at a kitchen table.
 */
@Composable
fun deviationText(fraction: Double, fmt: app.jections.ui.Fmt): String {
    val pct = stringResource(
        app.jections.R.string.syringe_round_percent,
        fmt.number(kotlin.math.abs(fraction) * 100, 1),
    )
    return stringResource(
        if (fraction >= 0) app.jections.R.string.syringe_round_over
        else app.jections.R.string.syringe_round_under,
        pct,
    )
}
