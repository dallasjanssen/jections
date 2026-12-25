package app.jections.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.toColorInt
import app.jections.R
import app.jections.domain.DueState
import app.jections.domain.FluidUnit
import app.jections.domain.HeightUnit
import app.jections.domain.NextShot
import app.jections.domain.Units
import app.jections.domain.WeightUnit
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.abs

/** Locale-aware display formatting. All inputs are storage units (kg, inches, ml, mg). */
class Fmt(private val context: Context) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun number(v: Double, maxDecimals: Int = 1, minDecimals: Int = 0): String =
        NumberFormat.getNumberInstance().apply {
            maximumFractionDigits = maxDecimals; minimumFractionDigits = minDecimals
            // HALF_UP, not Java's default HALF_EVEN. A volume of 0.0125 ml printed as "0.012",
            // because banker's rounding takes a tie to the even digit -- correct for summing a
            // ledger and wrong on a screen beside a syringe, where the figure is checked against
            // a hand calculator that rounds a half away from zero.
            roundingMode = java.math.RoundingMode.HALF_UP
        }.format(v)

    fun dose(mg: Double): String = context.getString(R.string.fmt_mg, number(mg, 3))
    fun level(mg: Double): String = context.getString(R.string.fmt_mg, number(mg, 2, 2))

    /**
     * The headline figure, rounded and marked approximate. Two decimals on a population estimate
     * claim a precision the model does not have, and a clinical reviewer found "10.87 mg" set in
     * the largest type on the screen reads as a blood measurement. Precision is kept by magnitude
     * so that a 0.25 mg semaglutide dose does not round away to nothing.
     */
    /**
     * A level as a share of where the current regimen settles, which is how the app states it.
     *
     * Milligrams are the dose's unit, and a clinician reading the app traced the consequence:
     * "11 mg on board, 10 mg dose, so I already have more than a dose in me and I will skip this
     * week." An amount in the body and a dose are not addable, and the collision is manufactured
     * entirely by printing both in mg. A share of the usual level cannot be mistaken for a dose,
     * and answers the question a patient actually has -- am I where I normally am -- which a
     * milligram figure never did.
     *
     * [steadyStateMg] null means there is no regimen to compare against yet; the caller falls
     * back to [levelApprox].
     */
    fun levelShare(mg: Double, steadyStateMg: Double?): String? {
        if (steadyStateMg == null || steadyStateMg <= 0.0) return null
        return context.getString(R.string.fmt_level_share, number(mg / steadyStateMg * 100, 0, 0))
    }

    /** A 0-10 score with its scale attached. A bare "5" was read as a count of days. */
    fun outOfTen(value: Double): String = context.getString(R.string.fmt_out_of_ten, number(value, 1))

    /**
     * The same rounding as [levelApprox] without the leading marker, for a sentence that already
     * says "About". "About ≈11 mg" says it twice.
     */
    fun levelRounded(mg: Double): String =
        context.getString(R.string.fmt_mg, number(mg, levelDecimals(mg), levelDecimals(mg)))

    private fun levelDecimals(mg: Double) = when {
        mg >= 10 -> 0
        mg >= 1 -> 1
        else -> 2
    }

    fun levelApprox(mg: Double): String {
        val decimals = levelDecimals(mg)
        return context.getString(R.string.fmt_mg_approx, number(mg, decimals, decimals))
    }

    fun weight(kg: Double, unit: WeightUnit): String = when (unit) {
        WeightUnit.KG -> context.getString(R.string.fmt_kg, number(kg, 1))
        WeightUnit.LB -> context.getString(R.string.fmt_lb, number(Units.kgToLb(kg), 1))
        WeightUnit.ST -> {
            val (st, lb) = Units.kgToStoneLb(kg)
            context.getString(R.string.fmt_st_lb, st, number(lb, 1))
        }
    }

    /** Signed change, e.g. "−4.2 lb". Stones are shown as pounds for small changes. */
    fun weightChange(kg: Double, unit: WeightUnit): String {
        val sign = if (kg > 0.0004) "+" else if (kg < -0.0004) "−" else ""
        val body = if (unit == WeightUnit.ST && abs(kg) < Units.stoneToKg(1.0)) {
            context.getString(R.string.fmt_lb, number(Units.kgToLb(abs(kg)), 1))
        } else weight(abs(kg), unit)
        return sign + body
    }

    fun weightValue(kg: Double, unit: WeightUnit): Double = Units.kgTo(unit, kg)
    fun weightUnitLabel(unit: WeightUnit): String = context.getString(when (unit) {
        WeightUnit.KG -> R.string.unit_kg; WeightUnit.LB -> R.string.unit_lb; WeightUnit.ST -> R.string.unit_st
    })

    fun height(inches: Double, unit: HeightUnit): String = when (unit) {
        HeightUnit.CM -> context.getString(R.string.fmt_cm, number(Units.inchesToCm(inches), 0))
        HeightUnit.IN -> context.getString(R.string.fmt_in, number(inches, 1))
        HeightUnit.FT -> {
            val (ft, inch) = Units.inchesToFeetInches(inches)
            context.getString(R.string.fmt_ft_in, ft, number(inch, 0))
        }
    }

    fun fluid(ml: Double, unit: FluidUnit): String = when (unit) {
        FluidUnit.ML -> context.getString(R.string.fmt_ml, number(ml, 0))
        FluidUnit.FL_OZ -> context.getString(R.string.fmt_floz, number(Units.mlTo(unit, ml), 1))
    }
    fun fluidUnitLabel(unit: FluidUnit) = context.getString(if (unit == FluidUnit.ML) R.string.unit_ml else R.string.unit_floz)

    fun kcal(v: Double) = context.getString(R.string.fmt_kcal, number(v, 0))
    fun grams(v: Double) = context.getString(R.string.fmt_g, number(v, 0))
    fun percent(v: Double) = context.getString(R.string.fmt_percent, number(v, 1).replace('-', '−'))

    fun date(d: LocalDate): String = d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    fun shortDate(d: LocalDate): String = DateFormat.format(DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "MMMd"),
        java.util.Date.from(d.atStartOfDay(zone).toInstant())).toString()
    fun dayHeader(d: LocalDate): String = DateFormat.format(DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEEMMMMdyyyy"),
        java.util.Date.from(d.atStartOfDay(zone).toInstant())).toString()
    /** "Thu, Dec 24", with the year only when it is not the current one. */
    fun dayHeaderShort(d: LocalDate): String = DateFormat.format(
        DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), if (d.year == LocalDate.now().year) "EEEMMMd" else "EEEMMMdyyyy"),
        java.util.Date.from(d.atStartOfDay(zone).toInstant()),
    ).toString()
    fun monthYear(d: LocalDate): String = DateFormat.format(DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "MMMMyyyy"),
        java.util.Date.from(d.atStartOfDay(zone).toInstant())).toString()
    fun time(ms: Long): String = DateFormat.getTimeFormat(context).format(java.util.Date(ms))
    fun dateTime(ms: Long): String = date(localDate(ms)) + " · " + time(ms)
    /** [dateTime] that can only wrap between the date and the time, never inside the time. */
    fun dateTimeKeepingTime(ms: Long): String = date(localDate(ms)) + "\u00A0· " + time(ms).replace(' ', '\u00A0')
    fun localDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /** "in 3 days", "in 5 h", "in 20 min", or the past equivalents. */
    fun relative(targetMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diff = targetMs - nowMs
        val a = abs(diff)
        val minutes = a / 60_000
        val hours = minutes / 60
        val days = hours / 24
        val res = context.resources
        val amount = when {
            days >= 2 -> res.getQuantityString(R.plurals.days, days.toInt(), days.toInt())
            hours >= 1 -> res.getQuantityString(R.plurals.hours, hours.toInt(), hours.toInt())
            else -> res.getQuantityString(R.plurals.minutes, minutes.toInt().coerceAtLeast(1), minutes.toInt().coerceAtLeast(1))
        }
        return context.getString(if (diff >= 0) R.string.fmt_relative_future else R.string.fmt_relative_past, amount)
    }

    fun dueHeadline(next: NextShot): String = context.getString(when (next.state) {
        DueState.UPCOMING -> R.string.due_upcoming
        DueState.SHOT_DAY -> R.string.due_shot_day
        DueState.PAST_DUE -> R.string.due_past_due
    })

    fun dueDetail(next: NextShot, nowMs: Long = System.currentTimeMillis()): String = when (next.state) {
        DueState.UPCOMING -> context.getString(R.string.due_upcoming_detail,
            context.resources.getQuantityString(R.plurals.days, next.daysUntil.toInt(), next.daysUntil.toInt()),
            date(localDate(next.dueAtEpochMs)))
        DueState.SHOT_DAY -> context.getString(R.string.due_shot_day_detail, time(next.dueAtEpochMs))
        DueState.PAST_DUE -> context.getString(R.string.due_past_due_detail,
            context.resources.getQuantityString(R.plurals.days, (-next.daysUntil).toInt(), (-next.daysUntil).toInt()))
    }
}

@Composable
fun rememberFmt(): Fmt {
    val context = LocalContext.current
    return androidx.compose.runtime.remember(context) { Fmt(context) }
}

fun parseColor(hex: String?, fallback: Color = Color.Gray): Color =
    hex?.let { runCatching { Color(it.toColorInt()) }.getOrNull() } ?: fallback

fun Color.toHex(): String = String.format("#%06X", 0xFFFFFF and android.graphics.Color.argb(
    (alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()))
