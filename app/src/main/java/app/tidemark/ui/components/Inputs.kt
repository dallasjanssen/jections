package app.tidemark.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tidemark.R
import app.tidemark.domain.FluidUnit
import app.tidemark.domain.HeightUnit
import app.tidemark.domain.Units
import app.tidemark.domain.Validators
import app.tidemark.domain.WeightUnit
import java.util.Locale

private fun plain(v: Double, decimals: Int): String =
    String.format(Locale.ROOT, "%.${decimals}f", v).trimEnd('0').trimEnd('.')

/**
 * Weight entry in the user's unit; reports kilograms (or null when blank/invalid). Stones use two
 * fields (st + lb) because that's how stone weights are written.
 */
@Composable
fun WeightInput(
    kg: Double?,
    unit: WeightUnit,
    onChange: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.field_weight),
) {
    if (unit == WeightUnit.ST) {
        val initial = kg?.let(Units::kgToStoneLb)
        var st by remember(unit) { mutableStateOf(initial?.first?.toString().orEmpty()) }
        var lb by remember(unit) { mutableStateOf(initial?.second?.let { plain(it, 1) }.orEmpty()) }
        fun emit() {
            val s = Validators.parseDecimal(st)
            val l = Validators.parseDecimal(lb) ?: 0.0
            onChange(if (s == null && lb.isBlank()) null else Units.stoneLbToKg((s ?: 0.0).toInt(), l).takeIf { it in 20.0..450.0 })
        }
        Row(modifier) {
            NumberField(st, { st = it; emit() }, label, Modifier.weight(1f), suffix = stringResource(R.string.unit_st), decimal = false)
            Spacer(Modifier.width(8.dp))
            NumberField(lb, { lb = it; emit() }, stringResource(R.string.unit_lb), Modifier.weight(1f), suffix = stringResource(R.string.unit_lb))
        }
    } else {
        var text by remember(unit) { mutableStateOf(kg?.let { plain(Units.kgTo(unit, it), 1) }.orEmpty()) }
        val parsed = Validators.parseDecimal(text)
        val kgValue = parsed?.let { Units.toKg(unit, it) }
        val invalid = text.isNotBlank() && (kgValue == null || kgValue !in 20.0..450.0)
        NumberField(
            text, { text = it; val v = Validators.parseDecimal(it)?.let { p -> Units.toKg(unit, p) }; onChange(v?.takeIf { k -> k in 20.0..450.0 }) },
            label, modifier,
            suffix = stringResource(if (unit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb),
            error = if (invalid) stringResource(R.string.error_number_range) else null,
        )
    }
}

/** Height entry; reports inches. Feet use two fields. */
@Composable
fun HeightInput(inches: Double?, unit: HeightUnit, onChange: (Double?) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.field_height)
    when (unit) {
        HeightUnit.FT -> {
            val initial = inches?.let(Units::inchesToFeetInches)
            var ft by remember(unit) { mutableStateOf(initial?.first?.toString().orEmpty()) }
            var inch by remember(unit) { mutableStateOf(initial?.second?.let { plain(it, 1) }.orEmpty()) }
            fun emit() {
                val f = Validators.parseDecimal(ft); val i = Validators.parseDecimal(inch) ?: 0.0
                onChange(if (f == null) null else (f.toInt() * 12 + i).takeIf { it in 36.0..100.0 })
            }
            Row(modifier) {
                NumberField(ft, { ft = it; emit() }, label, Modifier.weight(1f), suffix = stringResource(R.string.unit_ft), decimal = false)
                Spacer(Modifier.width(8.dp))
                NumberField(inch, { inch = it; emit() }, stringResource(R.string.unit_in), Modifier.weight(1f), suffix = stringResource(R.string.unit_in))
            }
        }
        HeightUnit.CM, HeightUnit.IN -> {
            val toDisplay = { v: Double -> if (unit == HeightUnit.CM) Units.inchesToCm(v) else v }
            var text by remember(unit) { mutableStateOf(inches?.let { plain(toDisplay(it), 1) }.orEmpty()) }
            NumberField(text, {
                text = it
                val v = Validators.parseDecimal(it)
                onChange(v?.let { x -> if (unit == HeightUnit.CM) Units.cmToInches(x) else x }?.takeIf { x -> x in 36.0..100.0 })
            }, label, modifier, suffix = stringResource(if (unit == HeightUnit.CM) R.string.unit_cm else R.string.unit_in))
        }
    }
}

/** Fluid entry; reports millilitres. */
@Composable
fun FluidInput(ml: Double?, unit: FluidUnit, onChange: (Double?) -> Unit, modifier: Modifier = Modifier) {
    var text by remember(unit) { mutableStateOf(ml?.let { plain(Units.mlTo(unit, it), 1) }.orEmpty()) }
    NumberField(text, {
        text = it
        onChange(Validators.parseDecimal(it)?.let { v -> Units.toMl(unit, v) }?.takeIf { v -> v in 0.0..20_000.0 })
    }, stringResource(R.string.field_water), modifier,
        suffix = stringResource(if (unit == FluidUnit.ML) R.string.unit_ml else R.string.unit_floz))
}
