package app.jections.data.backup

import app.jections.data.db.DayRecordEntity
import app.jections.data.db.DaySideEffectEntity
import app.jections.data.db.ShotEntity
import java.time.Instant
import java.time.ZoneId

/**
 * CSV export (RFC 4180 quoting, UTF-8, comma separated). Values are in storage units so a
 * spreadsheet never has to guess: kg, ml, mg, kcal, grams. Schema documented in docs/ARCHITECTURE.md.
 */
object CsvExporter {
    val SHOT_HEADER = listOf(
        "id", "occurred_at_utc", "occurred_at_local", "time_zone", "status", "medication", "medication_type",
        "dose_mg", "injection_site", "pain_0_10", "notes",
    )
    val DAY_HEADER = listOf(
        // fat_g sits between protein and carbs, matching the order the day form collects them.
        // It was missing here while present in the entity and in the JSON backup, so anyone who
        // logged fat and exported CSV lost that column with nothing said.
        "date", "weight_kg", "calories_kcal", "protein_g", "fat_g", "carbs_g", "fiber_g", "water_ml",
        "side_effects", "notes",
    )

    fun shots(rows: List<ShotEntity>): String = buildString {
        appendRow(SHOT_HEADER)
        rows.sortedBy { it.occurredAtEpochMs }.forEach { s ->
            val instant = Instant.ofEpochMilli(s.occurredAtEpochMs)
            val zone = runCatching { ZoneId.of(s.zoneId) }.getOrDefault(ZoneId.systemDefault())
            appendRow(listOf(
                s.id.toString(), instant.toString(), instant.atZone(zone).toLocalDateTime().toString(), zone.id,
                if (s.wasTaken) "taken" else "planned", s.medicationName, s.typeId, num(s.dosageStrengthMg),
                s.siteName.orEmpty(), s.painLevel?.toString().orEmpty(), s.notes,
            ))
        }
    }

    /** Side effects are written as "Name:severity" pairs joined with "; ". */
    fun days(records: List<DayRecordEntity>, effects: List<DaySideEffectEntity>): String = buildString {
        val byDate = effects.groupBy { it.date }
        appendRow(DAY_HEADER)
        records.sortedBy { it.date }.forEach { r ->
            appendRow(listOf(
                r.date, r.weightKg?.let(::num).orEmpty(), r.caloriesKcal?.let(::num).orEmpty(),
                r.proteinG?.let(::num).orEmpty(), r.fatG?.let(::num).orEmpty(),
                r.carbsG?.let(::num).orEmpty(), r.fiberG?.let(::num).orEmpty(), r.waterMl?.let(::num).orEmpty(),
                byDate[r.date].orEmpty().joinToString("; ") { "${it.name}:${it.severity}" }, r.notes,
            ))
        }
    }

    private fun num(v: Double): String =
        if (v == Math.rint(v)) v.toLong().toString() else "%.3f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')

    fun escape(field: String): String {
        // Guard against spreadsheet formula injection for user-entered text.
        val safe = if (field.isNotEmpty() && field[0] in "=+-@" && field.toDoubleOrNull() == null) "'$field" else field
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    private fun StringBuilder.appendRow(fields: List<String>) {
        fields.joinTo(this, ",") { escape(it) }
        append("\r\n")
    }
}
