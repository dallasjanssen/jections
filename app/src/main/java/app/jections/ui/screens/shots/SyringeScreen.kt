package app.jections.ui.screens.shots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.jections.R
import app.jections.domain.Reconstitution
import app.jections.domain.Reconstitution.Advisory
import app.jections.domain.Validators
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.NumberField
import app.jections.ui.components.ScreenScaffold
import app.jections.ui.components.SectionHeader
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.components.WarnNote
import app.jections.ui.rememberFmt

/** How the vial's strength is being supplied. */
private enum class StrengthMode { LABEL, RECONSTITUTE }

/**
 * Converts a prescribed dose in milligrams into the units marked on an insulin syringe.
 *
 * Deliberately stateless and standalone. An earlier design hung the concentration off each
 * medication, which is wrong for the way these vials are actually supplied: compounded strengths
 * change from vial to vial, so a stored figure is one refill away from being quietly out of date,
 * and a stale concentration here is a dosing error rather than a stale label.
 *
 * Nothing is saved and nothing is read from the database, which also means this screen is usable
 * for a vial that has never been set up as a medication.
 */
@Composable
fun SyringeScreen(onBack: () -> Unit) {
    val fmt = rememberFmt()
    // rememberSaveable so a rotation mid-sum does not silently empty the fields and leave a
    // half-entered calculation looking complete.
    var mode by rememberSaveable { mutableStateOf(StrengthMode.LABEL) }
    var concentrationText by rememberSaveable { mutableStateOf("") }
    var powderText by rememberSaveable { mutableStateOf("") }
    var diluentText by rememberSaveable { mutableStateOf("") }
    var doseText by rememberSaveable { mutableStateOf("") }

    val concentration = when (mode) {
        StrengthMode.LABEL -> Validators.parseDecimal(concentrationText)
        StrengthMode.RECONSTITUTE -> Reconstitution.concentrationMgPerMl(
            Validators.parseDecimal(powderText), Validators.parseDecimal(diluentText),
        )
    }
    val draw = Reconstitution.draw(Validators.parseDecimal(doseText), concentration)

    ScreenScaffold(
        title = stringResource(R.string.syringe_title),
        collapsedTitle = stringResource(R.string.syringe_short_title),
        onBack = onBack,
    ) { padding ->
        ContentColumn(padding) {
            Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
                InfoNote(stringResource(R.string.syringe_intro))

                SectionHeader(stringResource(R.string.syringe_strength_section), horizontalPadding = 0.dp)
                SegmentedSelector(
                    listOf(StrengthMode.LABEL, StrengthMode.RECONSTITUTE), mode,
                    label = {
                        stringResource(
                            if (it == StrengthMode.LABEL) R.string.syringe_mode_label
                            else R.string.syringe_mode_reconstitute,
                        )
                    },
                    onSelect = { mode = it },
                )
                Spacer(Modifier.height(12.dp))

                when (mode) {
                    StrengthMode.LABEL -> NumberField(
                        concentrationText, { concentrationText = it },
                        stringResource(R.string.syringe_concentration_label),
                        Modifier.fillMaxWidth(),
                        suffix = stringResource(R.string.syringe_mg_per_ml),
                    )

                    StrengthMode.RECONSTITUTE -> {
                        // Two fields rather than one, because this is the step where the error
                        // actually happens: the vial label states a total, the conversion needs a
                        // rate, and the two are the same number whenever a vial is made up to
                        // exactly 1 ml. Asking for both makes the division explicit.
                        NumberField(
                            powderText, { powderText = it },
                            stringResource(R.string.syringe_powder_label),
                            Modifier.fillMaxWidth(), suffix = stringResource(R.string.unit_mg),
                        )
                        Spacer(Modifier.height(8.dp))
                        NumberField(
                            diluentText, { diluentText = it },
                            stringResource(R.string.syringe_diluent_label),
                            Modifier.fillMaxWidth(), suffix = stringResource(R.string.unit_ml),
                        )
                        Spacer(Modifier.height(8.dp))
                        if (concentration != null) {
                            Text(
                                stringResource(R.string.syringe_computed_concentration, fmt.number(concentration, 3)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                stringResource(R.string.syringe_reconstitute_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                SectionHeader(stringResource(R.string.syringe_dose_section), horizontalPadding = 0.dp)
                NumberField(
                    doseText, { doseText = it },
                    stringResource(R.string.syringe_dose_label),
                    Modifier.fillMaxWidth(), suffix = stringResource(R.string.unit_mg),
                )

                SectionHeader(stringResource(R.string.syringe_result_section), horizontalPadding = 0.dp)
                if (draw == null) {
                    Text(
                        stringResource(R.string.syringe_result_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val unitsText = stringResource(R.string.syringe_result_units, fmt.number(draw.units, 2))
                    val volumeText = stringResource(R.string.syringe_result_volume, fmt.number(draw.volumeMl, 3))
                    // Read as one phrase rather than as two unrelated numbers, which is how a
                    // screen reader would otherwise announce a headline beside a smaller figure.
                    Row(
                        Modifier.fillMaxWidth().clearAndSetSemantics {
                            contentDescription = "$unitsText, $volumeText"
                        },
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(unitsText, style = MaterialTheme.typography.headlineMedium)
                        Text(
                            volumeText,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    // The U-100 assumption is stated beside the figure it governs, not in a help
                    // screen: a U-40 barrel read as U-100 under-draws by a factor of 2.5, and the
                    // only place that can be caught is while looking at the barrel.
                    Text(
                        stringResource(R.string.syringe_result_caption),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    draw.advisories.forEach { advisory ->
                        Spacer(Modifier.height(8.dp))
                        WarnNote(
                            stringResource(
                                when (advisory) {
                                    Advisory.EXCEEDS_SYRINGE -> R.string.syringe_adv_exceeds
                                    Advisory.VERY_SMALL_DRAW -> R.string.syringe_adv_small
                                    Advisory.CONCENTRATION_IMPLAUSIBLE -> R.string.syringe_adv_concentration
                                    Advisory.NOT_A_WHOLE_UNIT -> R.string.syringe_adv_fraction
                                },
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
                InfoNote(stringResource(R.string.syringe_check_label))
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
