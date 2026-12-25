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
import app.jections.data.db.VialEntity
import app.jections.domain.Validators
import app.jections.domain.Vials
import app.jections.ui.components.ContentColumn
import app.jections.ui.components.InfoNote
import app.jections.ui.components.deviationText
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
 * Nothing is saved, and the only thing read is [vials] -- passed in rather than fetched, so the
 * screen stays a pure function of its inputs. They are used for one purpose: to notice that the
 * strength being typed is unlike any vial on record. Without that the app holds both halves of the
 * commonest mis-entry and compares them never. The calculator still works with no vials at all,
 * which keeps it usable for a vial that was never set up.
 */
@Composable
fun SyringeScreen(onBack: () -> Unit, vials: List<VialEntity> = emptyList()) {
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
                    // screen. A U-40 barrel's mark is 0.025 mL rather than 0.01, so reading this
                    // figure on one delivers 2.5 times the dose, and the only place that can be
                    // caught is while looking at the barrel.
                    Text(
                        stringResource(R.string.syringe_result_caption),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // Rounding is advice, not an alarm. A barrel has no part-unit mark, so someone
                    // has to choose a whole one; giving them the consequence beats telling them to
                    // telephone a prescriber over a figure inside the preparation's own tolerance.
                    draw.rounding?.takeIf { !it.isWide }?.let { r ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(
                                R.string.syringe_round_advice,
                                r.units.toString(),
                                fmt.dose(r.deliveredMg),
                                deviationText(r.deviationFraction, fmt),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    draw.advisories.forEach { advisory ->
                        Spacer(Modifier.height(8.dp))
                        WarnNote(
                            when (advisory) {
                                Advisory.EXCEEDS_SYRINGE -> stringResource(R.string.syringe_adv_exceeds)
                                Advisory.VERY_SMALL_DRAW -> stringResource(R.string.syringe_adv_small)
                                Advisory.CONCENTRATION_IMPLAUSIBLE ->
                                    stringResource(R.string.syringe_adv_concentration)
                                Advisory.ROUNDING_IS_WIDE -> stringResource(
                                    R.string.syringe_adv_rounding_wide,
                                    deviationText(draw.rounding?.deviationFraction ?: 0.0, fmt),
                                )
                            },
                        )
                    }

                    // The calculator and the vial record hold the same number and, before this,
                    // compared it never -- which is what lets one physical vial give two different
                    // answers. The app cannot know which is right, so it asks.
                    val mismatch = concentration?.let { Vials.concentrationMismatch(it, vials) }
                    if (mismatch != null) {
                        Spacer(Modifier.height(8.dp))
                        WarnNote(
                            stringResource(
                                R.string.syringe_conc_mismatch,
                                mismatch.label,
                                fmt.number(mismatch.concentrationMgPerMl, 3),
                                fmt.number(concentration, 3),
                            ),
                        )
                    }

                    // More than one strength in the fridge, stated plainly.
                    //
                    // The mismatch check above cannot see this case: the typed figure is one of
                    // the strengths they keep, so it passes, and the screen then answers for that
                    // strength as though it were the only one. Naming both turns the result from
                    // "draw 25 units" into "draw 25 units from the 20 mg/ml vial", which is the
                    // claim the arithmetic actually supports.
                    val strengths = remember(vials) { Vials.strengthsOnHand(vials) }
                    if (strengths.isNotEmpty() && concentration != null) {
                        Spacer(Modifier.height(8.dp))
                        InfoNote(stringResource(
                            R.string.syringe_multiple_strengths,
                            strengths.joinToString(", ") { fmt.number(it, 3) },
                            fmt.number(concentration, 3),
                        ))
                    }
                }

                Spacer(Modifier.height(20.dp))
                InfoNote(stringResource(R.string.syringe_check_label))
                Spacer(Modifier.height(10.dp))
                // Stated as a consequence rather than as an assumption. The caption beside the
                // figure says the screen means U-100; it took a pharmacist reading this to point
                // out that a bare statement reads as reassurance, and that nothing here said what
                // to do if the barrel in hand is not one. The error runs one way -- a U-40 mark is
                // 2.5 times wider, so the same number drawn on one is 2.5 times the dose.
                InfoNote(stringResource(R.string.syringe_u40_warning))
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
