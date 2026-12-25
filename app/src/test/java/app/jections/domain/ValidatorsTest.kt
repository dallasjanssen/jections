package app.jections.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ValidatorsTest {

    @Test
    fun `an editable field keeps whole numbers whole`() {
        // Regression: the helper trimmed trailing zeros unconditionally, so a protein of 100 g was
        // written into the field as "1" and saved back as 1 g.
        assertEquals("100", Validators.plainNumber(100.0, 0))
        assertEquals("2000", Validators.plainNumber(2000.0, 0))
        assertEquals("1368", Validators.plainNumber(1368.0, 0))
        assertEquals("0", Validators.plainNumber(0.0, 0))
    }

    @Test
    fun `an editable field drops only padding zeros after the point`() {
        assertEquals("93.4", Validators.plainNumber(93.4, 1))
        assertEquals("200", Validators.plainNumber(200.0, 1))
        assertEquals("2.5", Validators.plainNumber(2.5, 3))
    }

    @Test
    fun `what a field shows is what it reads back`() {
        for (v in listOf(0.0, 1.0, 100.0, 1368.0, 2000.0, 12345.0)) {
            assertEquals(v, Validators.parseDecimal(Validators.plainNumber(v, 0))!!, 1e-9)
        }
        for (v in listOf(0.5, 93.4, 196.0, 1234.5)) {
            assertEquals(v, Validators.parseDecimal(Validators.plainNumber(v, 1))!!, 1e-9)
        }
    }


    @Test
    fun `a grouped number is not mistaken for a decimal`() {
        // Regression: the day editor seeded its fields with Format.number, which groups thousands.
        // Saving an untouched day then read "1,368" kcal back as 1.368 and destroyed the value.
        assertEquals(1234.5, Validators.parseDecimal("1,234.5")!!, 1e-9)
        assertEquals(1234.5, Validators.parseDecimal("1.234,5")!!, 1e-9)
        assertEquals(1234567.0, Validators.parseDecimal("1,234,567")!!, 1e-9)
    }

    @Test
    fun `a lone comma is still a decimal point`() {
        // Many locales write 1,5 for one and a half; that must keep working.
        assertEquals(1.5, Validators.parseDecimal("1,5")!!, 1e-9)
        assertEquals(0.75, Validators.parseDecimal("0,75")!!, 1e-9)
        assertEquals(2.5, Validators.parseDecimal("2.5")!!, 1e-9)
    }


    @Test
    fun `dose must be a positive, plausible number`() {
        assertNull(Validators.dose(2.5))
        assertEquals(ValidationError.NUMBER_INVALID, Validators.dose(null))
        assertEquals(ValidationError.NUMBER_INVALID, Validators.dose(Double.NaN))
        assertEquals(ValidationError.DOSE_NOT_POSITIVE, Validators.dose(0.0))
        assertEquals(ValidationError.DOSE_NOT_POSITIVE, Validators.dose(-5.0))
        assertEquals(ValidationError.DOSE_TOO_LARGE, Validators.dose(1001.0))
        assertNull(Validators.dose(1000.0))
    }

    @Test
    fun `duplicate doses are detected regardless of trailing zeros`() {
        val existing = listOf(2.5, 5.0)
        assertEquals(ValidationError.DOSE_DUPLICATE, Validators.newDose(2.5, existing))
        assertEquals(ValidationError.DOSE_DUPLICATE, Validators.newDose(2.5000, existing))
        assertNull(Validators.newDose(2.51, existing))
        assertNull(Validators.newDose(7.5, existing))
    }

    @Test
    fun `notes are capped at 300 characters`() {
        assertNull(Validators.note("x".repeat(300)))
        assertEquals(ValidationError.NOTE_TOO_LONG, Validators.note("x".repeat(301)))
        assertNull(Validators.note(""))
    }

    @Test
    fun `pain and severity ranges`() {
        assertNull(Validators.pain(null))
        assertNull(Validators.pain(0))
        assertNull(Validators.pain(10))
        assertEquals(ValidationError.PAIN_OUT_OF_RANGE, Validators.pain(11))
        assertEquals(ValidationError.PAIN_OUT_OF_RANGE, Validators.pain(-1))
        assertNull(Validators.severity(1))
        assertNull(Validators.severity(10))
        assertEquals(ValidationError.SEVERITY_OUT_OF_RANGE, Validators.severity(0))
        assertEquals(ValidationError.SEVERITY_OUT_OF_RANGE, Validators.severity(11))
    }

    @Test
    fun `a taken shot cannot be in the future but a planned one can`() {
        val now = 1_700_000_000_000L
        assertNull(Validators.shotTime(now - 1000, wasTaken = true, nowMs = now))
        assertNull(Validators.shotTime(now + 30_000, wasTaken = true, nowMs = now)) // clock-skew tolerance
        assertEquals(ValidationError.TAKEN_IN_FUTURE, Validators.shotTime(now + 120_000, wasTaken = true, nowMs = now))
        assertNull(Validators.shotTime(now + 7 * 86_400_000L, wasTaken = false, nowMs = now))
    }

    @Test
    fun `site names accept letters digits spaces hyphens and slashes`() {
        assertNull(Validators.siteName("Left thigh", emptyList()))
        assertNull(Validators.siteName("Upper-left / inner", emptyList()))
        assertNull(Validators.siteName("Zone 3", emptyList()))
        assertEquals(ValidationError.SITE_NAME_LENGTH, Validators.siteName("a", emptyList()))
        assertEquals(ValidationError.SITE_NAME_LENGTH, Validators.siteName("x".repeat(51), emptyList()))
        assertEquals(ValidationError.SITE_NAME_CHARACTERS, Validators.siteName("Thigh (left)", emptyList()))
        assertEquals(ValidationError.SITE_NAME_CHARACTERS, Validators.siteName("Arm_left", emptyList()))
        assertEquals(ValidationError.NAME_DUPLICATE, Validators.siteName(" left arm ", listOf("Left arm")))
    }

    @Test
    fun `generic names reject blank duplicate and overlong values`() {
        assertNull(Validators.name("Nausea", listOf("Fatigue")))
        assertEquals(ValidationError.NAME_BLANK, Validators.name("   ", emptyList()))
        assertEquals(ValidationError.NAME_TOO_LONG, Validators.name("x".repeat(51), emptyList()))
        assertEquals(ValidationError.NAME_DUPLICATE, Validators.name("nausea", listOf("Nausea")))
    }

    @Test
    fun `decimals parse with either separator`() {
        assertEquals(72.5, Validators.parseDecimal("72.5")!!, 0.0)
        assertEquals(72.5, Validators.parseDecimal("72,5")!!, 0.0)
        assertEquals(72.0, Validators.parseDecimal(" 72 ")!!, 0.0)
        assertNull(Validators.parseDecimal(""))
        assertNull(Validators.parseDecimal("abc"))
        assertNull(Validators.parseDecimal("1e999"))
    }

    @Test
    fun `range check`() {
        assertNull(Validators.range(5.0, 0.0, 10.0))
        assertEquals(ValidationError.NUMBER_INVALID, Validators.range(null, 0.0, 10.0))
        assertEquals(ValidationError.NUMBER_INVALID, Validators.range(Double.NaN, 0.0, 10.0))
        assertEquals(ValidationError.NUMBER_INVALID, Validators.range(Double.POSITIVE_INFINITY, 0.0, 10.0))
        assertEquals(ValidationError.NUMBER_OUT_OF_RANGE, Validators.range(11.0, 0.0, 10.0))
    }
}
