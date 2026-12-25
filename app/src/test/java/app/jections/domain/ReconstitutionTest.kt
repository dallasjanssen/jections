package app.jections.domain

import app.jections.domain.Reconstitution.Advisory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The arithmetic here is the one place in the app where a wrong answer is acted on with a needle,
 * so the cases are written as the numbers a person would actually be holding: a labelled vial, a
 * prescribed dose, and the units they would read off the barrel.
 */
class ReconstitutionTest {

    @Test
    fun `concentration is total milligrams over added millilitres`() {
        // The canonical compounded vial: 10 mg of powder made up with 2 mL of bacteriostatic water.
        assertEquals(5.0, Reconstitution.concentrationMgPerMl(10.0, 2.0)!!, 1e-12)
        assertEquals(2.5, Reconstitution.concentrationMgPerMl(5.0, 2.0)!!, 1e-12)
        assertEquals(10.0, Reconstitution.concentrationMgPerMl(20.0, 2.0)!!, 1e-12)
        // A single millilitre leaves concentration equal to the vial's contents, which is the
        // coincidence that makes the mg-per-vial mistake so easy to make.
        assertEquals(10.0, Reconstitution.concentrationMgPerMl(10.0, 1.0)!!, 1e-12)
    }

    @Test
    fun `concentration rejects absent, zero and negative inputs`() {
        assertNull(Reconstitution.concentrationMgPerMl(null, 2.0))
        assertNull(Reconstitution.concentrationMgPerMl(10.0, null))
        assertNull(Reconstitution.concentrationMgPerMl(0.0, 2.0))
        assertNull(Reconstitution.concentrationMgPerMl(10.0, 0.0))
        assertNull(Reconstitution.concentrationMgPerMl(-10.0, 2.0))
        assertNull(Reconstitution.concentrationMgPerMl(10.0, -2.0))
        assertNull(Reconstitution.concentrationMgPerMl(Double.NaN, 2.0))
        assertNull(Reconstitution.concentrationMgPerMl(10.0, Double.POSITIVE_INFINITY))
    }

    @Test
    fun `volume is dose over concentration`() {
        assertEquals(0.5, Reconstitution.volumeMl(2.5, 5.0)!!, 1e-12)
        assertEquals(0.25, Reconstitution.volumeMl(2.5, 10.0)!!, 1e-12)
        assertEquals(1.0, Reconstitution.volumeMl(5.0, 5.0)!!, 1e-12)
    }

    @Test
    fun `units are the volume at one hundred per millilitre`() {
        // 2.5 mg from a 5 mg/mL vial is half a millilitre, which is 50 on a U-100 barrel.
        assertEquals(50.0, Reconstitution.units(2.5, 5.0)!!, 1e-9)
        assertEquals(25.0, Reconstitution.units(2.5, 10.0)!!, 1e-9)
        assertEquals(5.0, Reconstitution.units(0.25, 5.0)!!, 1e-9)
        assertEquals(100.0, Reconstitution.units(5.0, 5.0)!!, 1e-9)
    }

    @Test
    fun `the mg-per-vial mistake halves the draw, which is the reason for the warning`() {
        // Someone with a 10 mg vial in 2 mL who types the vial total instead of the concentration.
        val correct = Reconstitution.units(2.5, 5.0)!!
        val mistaken = Reconstitution.units(2.5, 10.0)!!
        assertEquals(50.0, correct, 1e-9)
        assertEquals(25.0, mistaken, 1e-9)
        // Both are arithmetically fine and neither is flagged, which is precisely why the vial's
        // contents and diluent are entered separately rather than as a concentration.
        assertTrue(Reconstitution.draw(2.5, 5.0)!!.advisories.isEmpty())
        assertTrue(Reconstitution.draw(2.5, 10.0)!!.advisories.isEmpty())
    }

    @Test
    fun `dose and volume round-trip through the same concentration`() {
        listOf(0.25, 1.0, 2.5, 5.0, 7.5, 12.5, 15.0).forEach { mg ->
            listOf(0.5, 2.5, 5.0, 10.0, 20.0).forEach { conc ->
                val ml = Reconstitution.volumeMl(mg, conc)!!
                assertEquals(mg, Reconstitution.doseMgForVolumeMl(ml, conc)!!, 1e-9)
            }
        }
    }

    @Test
    fun `volume and units reject absent, zero and negative inputs`() {
        assertNull(Reconstitution.volumeMl(null, 5.0))
        assertNull(Reconstitution.volumeMl(2.5, null))
        assertNull(Reconstitution.volumeMl(0.0, 5.0))
        assertNull(Reconstitution.volumeMl(2.5, 0.0))
        assertNull(Reconstitution.volumeMl(-2.5, 5.0))
        assertNull(Reconstitution.volumeMl(2.5, -5.0))
        assertNull(Reconstitution.volumeMl(Double.NaN, 5.0))
        assertNull(Reconstitution.units(2.5, 0.0))
        assertNull(Reconstitution.unitsForVolumeMl(0.0))
        assertNull(Reconstitution.unitsForVolumeMl(null))
        assertNull(Reconstitution.doseMgForVolumeMl(0.0, 5.0))
    }

    @Test
    fun `draw returns null rather than an error while a field is half typed`() {
        assertNull(Reconstitution.draw(null, 5.0))
        assertNull(Reconstitution.draw(2.5, null))
        assertNull(Reconstitution.draw(null, null))
    }

    @Test
    fun `an ordinary draw carries no advisories`() {
        val d = Reconstitution.draw(2.5, 5.0)!!
        assertEquals(2.5, d.doseMg, 0.0)
        assertEquals(5.0, d.concentrationMgPerMl, 0.0)
        assertEquals(0.5, d.volumeMl, 1e-12)
        assertEquals(50.0, d.units, 1e-9)
        assertTrue(d.advisories.isEmpty())
    }

    @Test
    fun `a draw over one millilitre is flagged as not fitting the syringe`() {
        // 15 mg from a 5 mg/mL vial is 3 mL: three syringes, or the wrong vial.
        val d = Reconstitution.draw(15.0, 5.0)!!
        assertEquals(3.0, d.volumeMl, 1e-12)
        assertEquals(300.0, d.units, 1e-9)
        assertTrue(Advisory.EXCEEDS_SYRINGE in d.advisories)
        // Exactly 1 mL is the full barrel and still drawable, so it is not flagged.
        assertFalse(Advisory.EXCEEDS_SYRINGE in Reconstitution.draw(5.0, 5.0)!!.advisories)
    }

    @Test
    fun `a draw under two units is flagged as hard to measure`() {
        val d = Reconstitution.draw(0.25, 20.0)!!
        assertEquals(1.25, d.units, 1e-9)
        assertTrue(Advisory.VERY_SMALL_DRAW in d.advisories)
        // Two units is the smallest graduation, so it is the boundary rather than a problem.
        assertFalse(Advisory.VERY_SMALL_DRAW in Reconstitution.draw(0.2, 10.0)!!.advisories)
    }

    @Test
    fun `an implausible concentration is flagged without suppressing the figure`() {
        val tooStrong = Reconstitution.draw(2.5, 500.0)!!
        assertTrue(Advisory.CONCENTRATION_IMPLAUSIBLE in tooStrong.advisories)
        // The number is still produced: the advisory asks for a second look, it does not refuse.
        assertEquals(0.5, tooStrong.units, 1e-9)

        val tooWeak = Reconstitution.draw(2.5, 0.01)!!
        assertTrue(Advisory.CONCENTRATION_IMPLAUSIBLE in tooWeak.advisories)

        assertFalse(Advisory.CONCENTRATION_IMPLAUSIBLE in Reconstitution.draw(2.5, 0.1)!!.advisories)
        assertFalse(Advisory.CONCENTRATION_IMPLAUSIBLE in Reconstitution.draw(2.5, 100.0)!!.advisories)
    }

    @Test
    fun `a fractional draw is rounded for the user rather than raised as a warning`() {
        // 2.5 mg from a 7 mg/mL vial is 35.714... units, which no barrel is marked for. Drawing
        // 36 delivers 2.52 mg: 0.8% over, far inside the tolerance the preparation is made to.
        val d = Reconstitution.draw(2.5, 7.0)!!
        assertEquals(35.714285714, d.units, 1e-6)
        val r = d.rounding!!
        assertEquals(36, r.units)
        assertEquals(2.52, r.deliveredMg, 1e-9)
        assertEquals(0.008, r.deviationFraction, 1e-3)
        assertFalse(r.isWide)
        assertFalse(
            "a sub-1% rounding must not occupy the same red box as a sub-2-unit draw",
            Advisory.ROUNDING_IS_WIDE in d.advisories,
        )
    }

    @Test
    fun `a rounding that moves the dose more than five per cent is raised`() {
        // 0.14 mg at 20 mg/mL is 0.7 units; the nearest mark delivers 0.2 mg, 43% over.
        val d = Reconstitution.draw(0.14, 20.0)!!
        val r = d.rounding!!
        assertEquals(1, r.units)
        assertEquals(0.2, r.deliveredMg, 1e-9)
        assertTrue(r.isWide)
        assertTrue(Advisory.ROUNDING_IS_WIDE in d.advisories)
    }

    @Test
    fun `a draw under half a unit is left to the small-draw advisory`() {
        // Rounding to zero units would be worse counsel than saying nothing about rounding.
        val d = Reconstitution.draw(0.04, 20.0)!!
        assertEquals(0.2, d.units, 1e-9)
        assertNull(d.rounding)
        assertTrue(Advisory.VERY_SMALL_DRAW in d.advisories)
        assertFalse(Advisory.ROUNDING_IS_WIDE in d.advisories)
    }

    @Test
    fun `floating point does not make a whole-unit draw look fractional`() {
        // 0.3 mL is not representable in binary, so a remainder test would misfire here.
        listOf(1.5 to 5.0, 2.5 to 5.0, 0.3 to 1.0, 1.2 to 4.0, 0.7 to 10.0).forEach { (mg, conc) ->
            val d = Reconstitution.draw(mg, conc)!!
            assertFalse(
                "$mg mg at $conc mg/mL came out as ${d.units} units",
                d.rounding != null,
            )
        }
    }

    @Test
    fun `figures are kept unrounded so repeated use cannot drift`() {
        val d = Reconstitution.draw(2.5, 3.0)!!
        // 0.8333... mL, not 0.83: rounding here would turn 2.5 mg into 2.49 mg on the way back.
        assertEquals(0.8333333333333334, d.volumeMl, 1e-15)
        assertEquals(2.5, Reconstitution.doseMgForVolumeMl(d.volumeMl, 3.0)!!, 1e-12)
    }

    @Test
    fun `the unit convention is the U-100 definition`() {
        assertEquals(100.0, Reconstitution.UNITS_PER_ML, 0.0)
        // Stated as a check on the constant itself: one millilitre is one hundred units.
        assertEquals(100.0, Reconstitution.unitsForVolumeMl(1.0)!!, 1e-9)
    }

    @Test
    fun `absurdly large unit counts return null rounding instead of saturating to Int MAX_VALUE`() {
        assertNull(Reconstitution.rounding(1e15, 1e9, 0.0001))
    }
}
