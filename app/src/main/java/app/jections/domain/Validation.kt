package app.jections.domain

/** Validation problems. The UI maps each to a string resource, keeping this layer free of Android. */
enum class ValidationError {
    DOSE_NOT_POSITIVE,
    DOSE_TOO_LARGE,
    DOSE_DUPLICATE,
    NOTE_TOO_LONG,
    TAKEN_IN_FUTURE,
    PAIN_OUT_OF_RANGE,
    SITE_MISSING,
    SITE_NAME_LENGTH,
    SITE_NAME_CHARACTERS,
    NAME_DUPLICATE,
    NAME_BLANK,
    NAME_TOO_LONG,
    SEVERITY_OUT_OF_RANGE,
    NUMBER_INVALID,
    NUMBER_OUT_OF_RANGE,
    NO_VISIBLE_MEDICATION,
}

object Validators {
    const val MAX_NOTE_LENGTH = 300
    const val MAX_DOSE_MG = 1000.0
    const val MAX_NAME_LENGTH = 50
    private val SITE_NAME = Regex("^[\\p{L}\\p{N} /-]+$")

    /** Clock skew allowance so a shot logged "now" is never rejected as future. */
    const val FUTURE_TOLERANCE_MS = 60_000L

    fun dose(mg: Double?): ValidationError? = when {
        mg == null || mg.isNaN() -> ValidationError.NUMBER_INVALID
        mg <= 0.0 -> ValidationError.DOSE_NOT_POSITIVE
        mg > MAX_DOSE_MG -> ValidationError.DOSE_TOO_LARGE
        else -> null
    }

    /** Doses are compared at 0.001 mg so 2.5 and 2.50 count as duplicates. */
    fun newDose(mg: Double?, existing: Collection<Double>): ValidationError? =
        dose(mg) ?: if (existing.any { kotlin.math.abs(it - mg!!) < 0.0005 }) ValidationError.DOSE_DUPLICATE else null

    fun note(text: String): ValidationError? =
        if (text.length > MAX_NOTE_LENGTH) ValidationError.NOTE_TOO_LONG else null

    fun pain(level: Int?): ValidationError? =
        if (level != null && level !in 0..10) ValidationError.PAIN_OUT_OF_RANGE else null

    fun severity(level: Int): ValidationError? =
        if (level !in 1..10) ValidationError.SEVERITY_OUT_OF_RANGE else null

    fun shotTime(occurredAtMs: Long, wasTaken: Boolean, nowMs: Long): ValidationError? =
        if (wasTaken && occurredAtMs > nowMs + FUTURE_TOLERANCE_MS) ValidationError.TAKEN_IN_FUTURE else null

    /** Site names: 2–50 characters of letters, digits, spaces, hyphens and slashes; unique ignoring case. */
    fun siteName(name: String, otherNames: Collection<String>): ValidationError? {
        val n = name.trim()
        return when {
            n.length !in 2..50 -> ValidationError.SITE_NAME_LENGTH
            !SITE_NAME.matches(n) -> ValidationError.SITE_NAME_CHARACTERS
            otherNames.any { it.trim().equals(n, ignoreCase = true) } -> ValidationError.NAME_DUPLICATE
            else -> null
        }
    }

    /** Generic name check for medications and side effects. */
    fun name(name: String, otherNames: Collection<String>): ValidationError? {
        val n = name.trim()
        return when {
            n.isEmpty() -> ValidationError.NAME_BLANK
            n.length > MAX_NAME_LENGTH -> ValidationError.NAME_TOO_LONG
            otherNames.any { it.trim().equals(n, ignoreCase = true) } -> ValidationError.NAME_DUPLICATE
            else -> null
        }
    }

    /** Parses a locale-tolerant decimal ("72,5" or "72.5"). Returns null for blank or invalid input. */
    /**
     * Parses a number typed by a person, accepting both "1.5" and the "1,5" written in many
     * locales. When a string carries *both* separators the rightmost one is the decimal point and
     * the other is grouping, so "1,234.5" and "1.234,5" both read as 1234.5.
     *
     * A lone comma stays a decimal point, which is why no editable field is ever seeded with
     * grouped text -- see [app.jections.ui.components.plainNumber].
     */
    /**
     * Formats a number for an *editable* field: no grouping separators and no locale decimal
     * comma, so that [parseDecimal] reads back exactly what was written.
     *
     * Display text uses Format.number, which groups thousands ("1,368"). That string must never be
     * put into a text field: a comma reads back as a decimal point, so re-saving an untouched
     * field would turn 1,368 kcal into 1.368.
     */
    fun plainNumber(v: Double, decimals: Int = 1): String {
        val s = String.format(java.util.Locale.ROOT, "%.${decimals}f", v)
        // Trailing zeros are only padding after a decimal point. "100" must stay 100, not 1.
        return if ('.' in s) s.trimEnd('0').trimEnd('.') else s
    }

    fun parseDecimal(text: String): Double? {
        var t = text.trim()
        if (t.isEmpty()) return null
        val lastDot = t.lastIndexOf('.')
        val lastComma = t.lastIndexOf(',')
        t = when {
            // Both separators present: the rightmost is the decimal point, the other groups.
            lastDot >= 0 && lastComma >= 0 -> {
                val grouping = if (lastDot > lastComma) ',' else '.'
                t.replace(grouping.toString(), "").replace(',', '.')
            }
            // One kind, repeated: it cannot be a decimal point, so it groups.
            t.count { it == ',' } > 1 -> t.replace(",", "")
            t.count { it == '.' } > 1 -> t.replace(".", "")
            // A single comma stays a decimal point, for locales that write 1,5.
            else -> t.replace(',', '.')
        }
        return t.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    fun range(value: Double?, min: Double, max: Double): ValidationError? = when {
        value == null -> ValidationError.NUMBER_INVALID
        value < min || value > max -> ValidationError.NUMBER_OUT_OF_RANGE
        else -> null
    }
}
