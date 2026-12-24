package app.tidemark.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnitsTest {

    @Test
    fun `pound and kilogram conversions round-trip`() {
        listOf(0.5, 45.0, 72.5, 180.0, 400.0).forEach { kg ->
            assertEquals(kg, Units.lbToKg(Units.kgToLb(kg)), 1e-9)
        }
        // 1 lb is exactly 0.45359237 kg.
        assertEquals(0.45359237, Units.lbToKg(1.0), 0.0)
        assertEquals(220.462, Units.kgToLb(100.0), 0.001)
    }

    @Test
    fun `stones split into whole stones and pounds`() {
        val (st, lb) = Units.kgToStoneLb(Units.lbToKg(200.0))
        assertEquals(14, st)
        assertEquals(4.0, lb, 0.05)
        assertEquals(Units.lbToKg(200.0), Units.stoneLbToKg(14, 4.0), 0.03)
    }

    @Test
    fun `stone rounding never reports fourteen pounds`() {
        // 13 st 13.97 lb rounds to 14.0 lb, which must carry into 14 st 0 lb.
        val kg = Units.stoneLbToKg(13, 13.97)
        val (st, lb) = Units.kgToStoneLb(kg)
        assertEquals(14, st)
        assertEquals(0.0, lb, 0.001)
    }

    @Test
    fun `height conversions round-trip and split into feet`() {
        assertEquals(170.18, Units.inchesToCm(67.0), 1e-9)
        assertEquals(67.0, Units.cmToInches(170.18), 1e-9)
        val (ft, inch) = Units.inchesToFeetInches(67.0)
        assertEquals(5, ft)
        assertEquals(7.0, inch, 1e-9)
    }

    @Test
    fun `feet rounding never reports twelve inches`() {
        val (ft, inch) = Units.inchesToFeetInches(71.97)
        assertEquals(6, ft)
        assertEquals(0.0, inch, 0.001)
    }

    @Test
    fun `fluid ounces convert both ways`() {
        assertEquals(29.5735295625, Units.toMl(FluidUnit.FL_OZ, 1.0), 1e-9)
        assertEquals(8.0, Units.mlTo(FluidUnit.FL_OZ, 236.5882365), 1e-9)
        assertEquals(500.0, Units.mlTo(FluidUnit.ML, 500.0), 0.0)
    }

    @Test
    fun `unit dispatch matches the direct conversions`() {
        val kg = 82.3
        assertEquals(kg, Units.kgTo(WeightUnit.KG, kg), 0.0)
        assertEquals(Units.kgToLb(kg), Units.kgTo(WeightUnit.LB, kg), 1e-12)
        assertEquals(Units.kgToStone(kg), Units.kgTo(WeightUnit.ST, kg), 1e-12)
        WeightUnit.entries.forEach { unit ->
            assertEquals(kg, Units.toKg(unit, Units.kgTo(unit, kg)), 1e-9)
        }
    }

    @Test
    fun `bmi uses kilograms and inches`() {
        // 70 kg at 170.18 cm (67 in) is 24.2.
        assertEquals(24.2, Units.bmi(70.0, 67.0)!!, 0.05)
        assertNull(Units.bmi(null, 67.0))
        assertNull(Units.bmi(70.0, null))
        assertNull(Units.bmi(0.0, 67.0))
        assertNull(Units.bmi(70.0, 0.0))
    }
}
