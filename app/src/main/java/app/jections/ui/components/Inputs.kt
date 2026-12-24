package app.jections.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.jections.R
import app.jections.domain.FluidUnit
import app.jections.domain.HeightUnit
import app.jections.domain.Units
import app.jections.domain.Validators
import app.jections.domain.WeightUnit

private fun plain(v: Double, decimals: Int): String = Validators.plainNumber(v, decimals)

/**
 * Weight entry in the user's unit; reports kilograms, or null when blank. Invalid or out-of-range
 * text reports nothing through [onChange], so it never overwrites the last valid value; it is
 * signalled through [onInvalidChange] so the form can refuse to save. Stones use two fields
 * (st + lb) because that's how stone weights are written.
 */
@Composable
fun WeightInput(
    kg: Double?,
    unit: WeightUnit,
    onChange: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.field_weight),
    minKg: Double = 20.0,
    maxKg: Double = 450.0,
    onInvalidChange: (Boolean) -> Unit = {},
) {
    if (unit == WeightUnit.ST) {
        val initial = kg?.let(Units::kgToStoneLb)
        var st by remember(unit) { mutableStateOf(initial?.first?.toString().orEmpty()) }
        var lb by remember(unit) { mutableStateOf(initial?.second?.let { plain(it, 1) }.orEmpty()) }
        var lastEmitted by remember(unit) { mutableStateOf(kg) }
        LaunchedEffect(kg, unit) {
            if (kg != lastEmitted) {
                val parts = kg?.let(Units::kgToStoneLb)
                st = parts?.first?.toString().orEmpty()
                lb = parts?.second?.let { plain(it, 1) }.orEmpty()
                lastEmitted = kg
            }
        }
        val hasInput = st.isNotBlank() || lb.isNotBlank()
        val s = Validators.parseDecimal(st)
        val l = Validators.parseDecimal(lb)
        val parsedKg = if (!hasInput || (st.isNotBlank() && s == null) || (lb.isNotBlank() && l == null)) null
        else Units.stoneLbToKg((s ?: 0.0).toInt(), l ?: 0.0)
        val invalid = hasInput && (parsedKg == null || parsedKg !in minKg..maxKg)
        LaunchedEffect(invalid) { onInvalidChange(invalid) }
        fun emit() {
            val has = st.isNotBlank() || lb.isNotBlank()
            val sVal = Validators.parseDecimal(st)
            val lVal = Validators.parseDecimal(lb)
            val v = if (!has || (st.isNotBlank() && sVal == null) || (lb.isNotBlank() && lVal == null)) null
            else Units.stoneLbToKg((sVal ?: 0.0).toInt(), lVal ?: 0.0).takeIf { it in minKg..maxKg }
            if (has && v == null) return
            lastEmitted = v
            onChange(v)
        }
        Row(modifier) {
            NumberField(
                st,
                { st = it; emit() },
                label,
                Modifier.weight(1f),
                suffix = stringResource(R.string.unit_st),
                error = if (invalid) stringResource(R.string.error_number_range) else null,
                decimal = false,
            )
            Spacer(Modifier.width(8.dp))
            NumberField(lb, { lb = it; emit() }, stringResource(R.string.unit_lb), Modifier.weight(1f), suffix = stringResource(R.string.unit_lb))
        }
    } else {
        var text by remember(unit) { mutableStateOf(kg?.let { plain(Units.kgTo(unit, it), 1) }.orEmpty()) }
        var lastEmitted by remember(unit) { mutableStateOf(kg) }
        LaunchedEffect(kg, unit) {
            if (kg != lastEmitted) {
                text = kg?.let { plain(Units.kgTo(unit, it), 1) }.orEmpty()
                lastEmitted = kg
            }
        }
        val parsed = Validators.parseDecimal(text)
        val kgValue = parsed?.let { Units.toKg(unit, it) }
        val invalid = text.isNotBlank() && (kgValue == null || kgValue !in minKg..maxKg)
        LaunchedEffect(invalid) { onInvalidChange(invalid) }
        NumberField(
            text,
            {
                text = it
                val v = Validators.parseDecimal(it)?.let { p -> Units.toKg(unit, p) }?.takeIf { k -> k in minKg..maxKg }
                if (it.isBlank() || v != null) {
                    lastEmitted = v
                    onChange(v)
                }
            },
            label,
            modifier,
            suffix = stringResource(if (unit == WeightUnit.KG) R.string.unit_kg else R.string.unit_lb),
            error = if (invalid) stringResource(R.string.error_number_range) else null,
        )
    }
}

/** Height entry; reports inches under the same rules as [WeightInput]. Feet use two fields. */
@Composable
fun HeightInput(
    inches: Double?,
    unit: HeightUnit,
    onChange: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    onInvalidChange: (Boolean) -> Unit = {},
) {
    val label = stringResource(R.string.field_height)
    when (unit) {
        HeightUnit.FT -> {
            val initial = inches?.let(Units::inchesToFeetInches)
            var ft by remember(unit) { mutableStateOf(initial?.first?.toString().orEmpty()) }
            var inch by remember(unit) { mutableStateOf(initial?.second?.let { plain(it, 1) }.orEmpty()) }
            var lastEmitted by remember(unit) { mutableStateOf(inches) }
            LaunchedEffect(inches, unit) {
                if (inches != lastEmitted) {
                    val parts = inches?.let(Units::inchesToFeetInches)
                    ft = parts?.first?.toString().orEmpty()
                    inch = parts?.second?.let { plain(it, 1) }.orEmpty()
                    lastEmitted = inches
                }
            }
            val hasInput = ft.isNotBlank() || inch.isNotBlank()
            val f = Validators.parseDecimal(ft)
            val i = Validators.parseDecimal(inch)
            val parsedInches = if (!hasInput || f == null || (inch.isNotBlank() && i == null)) null
            else f.toInt() * 12 + (i ?: 0.0)
            val invalid = hasInput && (parsedInches == null || parsedInches !in 36.0..100.0)
            LaunchedEffect(invalid) { onInvalidChange(invalid) }
            fun emit() {
                val fVal = Validators.parseDecimal(ft)
                val iVal = Validators.parseDecimal(inch)
                val v = if (fVal == null || (inch.isNotBlank() && iVal == null)) null
                else (fVal.toInt() * 12 + (iVal ?: 0.0)).takeIf { it in 36.0..100.0 }
                if ((ft.isNotBlank() || inch.isNotBlank()) && v == null) return
                lastEmitted = v
                onChange(v)
            }
            Row(modifier) {
                NumberField(
                    ft,
                    { ft = it; emit() },
                    label,
                    Modifier.weight(1f),
                    suffix = stringResource(R.string.unit_ft),
                    error = if (invalid) stringResource(R.string.error_number_range) else null,
                    decimal = false,
                )
                Spacer(Modifier.width(8.dp))
                NumberField(inch, { inch = it; emit() }, stringResource(R.string.unit_in), Modifier.weight(1f), suffix = stringResource(R.string.unit_in))
            }
        }
        HeightUnit.CM, HeightUnit.IN -> {
            val toDisplay = { v: Double -> if (unit == HeightUnit.CM) Units.inchesToCm(v) else v }
            var text by remember(unit) { mutableStateOf(inches?.let { plain(toDisplay(it), 1) }.orEmpty()) }
            var lastEmitted by remember(unit) { mutableStateOf(inches) }
            LaunchedEffect(inches, unit) {
                if (inches != lastEmitted) {
                    text = inches?.let { plain(toDisplay(it), 1) }.orEmpty()
                    lastEmitted = inches
                }
            }
            val parsedInches = Validators.parseDecimal(text)?.let { x -> if (unit == HeightUnit.CM) Units.cmToInches(x) else x }
            val invalid = text.isNotBlank() && (parsedInches == null || parsedInches !in 36.0..100.0)
            LaunchedEffect(invalid) { onInvalidChange(invalid) }
            NumberField(
                text,
                {
                    text = it
                    val v = Validators.parseDecimal(it)
                        ?.let { x -> if (unit == HeightUnit.CM) Units.cmToInches(x) else x }
                        ?.takeIf { x -> x in 36.0..100.0 }
                    if (it.isBlank() || v != null) {
                        lastEmitted = v
                        onChange(v)
                    }
                },
                label,
                modifier,
                suffix = stringResource(if (unit == HeightUnit.CM) R.string.unit_cm else R.string.unit_in),
                error = if (invalid) stringResource(R.string.error_number_range) else null,
            )
        }
    }
}

/** Fluid entry; reports millilitres under the same rules as [WeightInput]. */
@Composable
fun FluidInput(
    ml: Double?,
    unit: FluidUnit,
    onChange: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    onInvalidChange: (Boolean) -> Unit = {},
) {
    var text by remember(unit) { mutableStateOf(ml?.let { plain(Units.mlTo(unit, it), 1) }.orEmpty()) }
    var lastEmitted by remember(unit) { mutableStateOf(ml) }
    LaunchedEffect(ml, unit) {
        if (ml != lastEmitted) {
            text = ml?.let { plain(Units.mlTo(unit, it), 1) }.orEmpty()
            lastEmitted = ml
        }
    }
    val parsedMl = Validators.parseDecimal(text)?.let { v -> Units.toMl(unit, v) }
    val invalid = text.isNotBlank() && (parsedMl == null || parsedMl !in 0.0..20_000.0)
    LaunchedEffect(invalid) { onInvalidChange(invalid) }
    NumberField(
        text,
        {
            text = it
            val v = Validators.parseDecimal(it)?.let { p -> Units.toMl(unit, p) }?.takeIf { x -> x in 0.0..20_000.0 }
            if (it.isBlank() || v != null) {
                lastEmitted = v
                onChange(v)
            }
        },
        stringResource(R.string.field_water),
        modifier,
        suffix = stringResource(if (unit == FluidUnit.ML) R.string.unit_ml else R.string.unit_floz),
        error = if (invalid) stringResource(R.string.error_number_range) else null,
    )
}
