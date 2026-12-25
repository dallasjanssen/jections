package app.jections.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import app.jections.R
import app.jections.data.db.MedicationTypeEntity
import app.jections.domain.pk.LevelEngine
import app.jections.domain.pk.TwoCompartmentCurve
import app.jections.ui.Fmt
import app.jections.data.toProfile

/**
 * One sentence of pharmacokinetics for a medication type, derived from the curve the app actually
 * draws with.
 *
 * It exists because there were two of these. The medication editor read `tmaxHours` and
 * `halfLifeHours` straight off the entity -- the label figures, which the two-compartment engine
 * does not use -- while the levels explainer read the fitted curve. For tirzepatide that printed
 * "peaks about 24 h, half-life about 5 days" on one screen and "peaks about 63 hours, 6.6 days" on
 * another. A reviewer measured the rendered chart's peak-to-trough ratio and worked out which
 * screen was lying; nobody should have to. The credibility of a modelled number rests on the app
 * quoting itself consistently, so there is now one place that says it.
 */
@Composable
fun PkSummaryText(
    type: MedicationTypeEntity,
    latestWeightKg: Double?,
    fmt: Fmt,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
) {
    val curve = remember(type, latestWeightKg) {
        LevelEngine(listOf(type.toProfile()), latestWeightKg).curveFor(type.id)
    }
    val bioavailability = fmt.number(type.bioavailability * 100, 0)
    val text = if (curve is TwoCompartmentCurve) {
        stringResource(
            R.string.levels_params_poppk, type.name, bioavailability,
            fmt.number(curve.peakTimeHours, 0),
            fmt.number(curve.concentrationTmaxHours, 0),
            fmt.number(curve.terminalHalfLifeHours / 24, 1),
        )
    } else {
        stringResource(
            R.string.levels_params, type.name, bioavailability,
            fmt.number(type.tmaxHours, 0), fmt.number(type.halfLifeHours / 24, 1),
        )
    }
    Text(text, style = style, color = color, modifier = modifier)
}

/**
 * What the estimated level is and is not, stated wherever the level is shown.
 *
 * The wording existed only on the summary card. A clinical reviewer then found the figure
 * travelling without it: the calendar's day panel and the results card both showed a level in
 * milligrams, on a chart whose gridlines land on common dose values, with nothing saying that an
 * amount in the body is not a dose. The misreading the wording was written to prevent -- "11 mg
 * on board against a 10 mg dose, so I will skip this week" -- was still available one tab over.
 * One composable so the three screens cannot drift apart again.
 *
 * @param reference the steady-state amount the share is taken against, or null when there is no
 *   model for this medication, in which case the share and its explanation are both omitted.
 */
@Composable
fun LevelCaveat(
    mg: Double,
    reference: Double?,
    fmt: Fmt,
    showAmount: Boolean = true,
    full: Boolean = true,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    // The short form on screens that are not about the level.
    //
    // The full block ran verbatim on four surfaces. It is correct, and that is exactly why
    // repeating it cost something: a reader who has met it twice stops reading it, so by the
    // fourth copy the caveat is scroll rather than caution -- and on the summary it pushed the
    // chart, the weight and the recent shots off the first screen. It stays in full where
    // someone has gone to look at levels; the calendar day card and the results card get the
    // one clause that does the real work, with the rest a tap away on either of those screens.
    if (!full) {
        Text(stringResource(R.string.levels_estimate_caveat), style = small, color = muted)
        return
    }
    if (reference != null) {
        if (showAmount) Text(stringResource(R.string.levels_in_body, fmt.levelRounded(mg)), style = small, color = muted)
        Text(stringResource(R.string.levels_usual_meaning), style = small, color = muted)
    }
    Text(stringResource(R.string.levels_estimate_caveat), style = small, color = muted)
}
