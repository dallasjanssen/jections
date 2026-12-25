package app.jections.data

import app.jections.data.backup.CsvExporter
import app.jections.data.db.DayRecordEntity
import app.jections.data.db.DaySideEffectEntity
import app.jections.data.db.ShotEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExporterTest {

    @Test
    fun `daily export carries every macro in its own column`() {
        val csv = CsvExporter.days(
            listOf(
                DayRecordEntity(date = "2026-01-02", notes = "ok", caloriesKcal = 1750.0, proteinG = 118.0,
                    fatG = 61.5, carbsG = 204.5, fiberG = 22.0, waterMl = 2100.0, weightKg = 93.4,
                    updatedAtEpochMs = 1),
            ),
            emptyList(),
        )
        val lines = csv.trim().split("\r\n")
        val header = lines[0].split(",")
        assertEquals(
            listOf("date", "weight_kg", "calories_kcal", "protein_g", "fat_g", "carbs_g", "fiber_g",
                "water_ml", "side_effects", "notes"),
            header,
        )
        val row = lines[1].split(",")
        assertEquals(header.size, row.size)
        assertEquals("204.5", row[header.indexOf("carbs_g")])
        assertEquals("22", row[header.indexOf("fiber_g")])
        // fat_g was absent from the header while the field existed on the record, so a day with
        // fat logged exported silently without it.
        assertEquals("61.5", row[header.indexOf("fat_g")])
    }

    private fun shot(notes: String = "", site: String? = "Left thigh") = ShotEntity(
        id = 1, occurredAtEpochMs = 1_767_225_600_000L, zoneId = "UTC", wasTaken = true,
        medicationId = 1, medicationName = "Zepbound", typeId = Catalog.TIRZEPATIDE,
        dosageStrengthMg = 7.5, dosageColorHex = "#2BA59B", injectionSiteId = 2, siteName = site,
        painLevel = 3, notes = notes, createdAtEpochMs = 0, updatedAtEpochMs = 0,
    )

    @Test
    fun `header and one row`() {
        val csv = CsvExporter.shots(listOf(shot()))
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(2, lines.size)
        assertEquals(CsvExporter.SHOT_HEADER.joinToString(","), lines[0])
        assertTrue(lines[1].contains("Zepbound"))
        assertTrue(lines[1].contains("7.5"))
        assertTrue(lines[1].contains("taken"))
        assertTrue(lines[1].contains("Left thigh"))
    }

    @Test
    fun `fields with commas quotes and newlines are quoted`() {
        val csv = CsvExporter.shots(listOf(shot(notes = "sore, a bit\nsaid \"ouch\"")))
        val body = csv.split("\r\n")[1]
        assertTrue(body.contains("\"sore, a bit\nsaid \"\"ouch\"\"\""))
    }

    @Test
    fun `leading formula characters are neutralised`() {
        assertEquals("'=SUM(A1)", CsvExporter.escape("=SUM(A1)"))
        assertEquals("'@cmd", CsvExporter.escape("@cmd"))
        // A negative number is data, not a formula, so it is left alone.
        assertEquals("-3.5", CsvExporter.escape("-3.5"))
        assertEquals("plain", CsvExporter.escape("plain"))
    }

    @Test
    fun `planned shots and missing fields are written as empty cells`() {
        val planned = shot(site = null).copy(wasTaken = false, painLevel = null, siteName = null, injectionSiteId = null)
        val row = CsvExporter.shots(listOf(planned)).split("\r\n")[1].split(",")
        assertEquals("planned", row[4])
        assertEquals("", row[8])
        assertEquals("", row[9])
    }

    @Test
    fun `daily rows join side effects as name and severity`() {
        val records = listOf(DayRecordEntity(date = "2026-01-02", notes = "ok", caloriesKcal = 1800.0, proteinG = 120.0, waterMl = 2000.0, weightKg = 92.4, updatedAtEpochMs = 0))
        val effects = listOf(
            DaySideEffectEntity(date = "2026-01-02", sideEffectId = 1, name = "Nausea", severity = 4),
            DaySideEffectEntity(date = "2026-01-02", sideEffectId = 2, name = "Fatigue", severity = 7),
        )
        val lines = CsvExporter.days(records, effects).trimEnd().split("\r\n")
        assertEquals(CsvExporter.DAY_HEADER.joinToString(","), lines[0])
        assertTrue(lines[1].contains("Nausea:4; Fatigue:7"))
        assertTrue(lines[1].contains("92.4"))
        assertTrue(lines[1].contains("1800"))
    }

    @Test
    fun `whole numbers are written without decimals`() {
        val row = CsvExporter.shots(listOf(shot().copy(dosageStrengthMg = 5.0))).split("\r\n")[1]
        assertTrue(row.contains(",5,"))
    }

    @Test
    fun `empty data still produces a header`() {
        assertEquals(CsvExporter.SHOT_HEADER.joinToString(","), CsvExporter.shots(emptyList()).trimEnd())
        assertEquals(CsvExporter.DAY_HEADER.joinToString(","), CsvExporter.days(emptyList(), emptyList()).trimEnd())
    }
}
