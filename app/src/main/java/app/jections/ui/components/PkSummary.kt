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
