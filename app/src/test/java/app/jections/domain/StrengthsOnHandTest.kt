package app.jections.domain

import app.jections.data.db.VialEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The check that names every strength in the fridge.
 *
 * Its reason for existing is the case [Vials.concentrationMismatch] cannot see: two strengths on
 * hand and the wrong vial in your hand. The typed figure is then a strength the user genuinely
 * keeps, so the mismatch check passes and the calculator answers correctly for the wrong vial.
 */
class StrengthsOnHandTest {

    private fun vial(id: Long, conc: Double, archived: Boolean = false) = VialEntity(
        id = id, label = "v$id", medicationId = null, medicationName = "",
        concentrationMgPerMl = conc, totalVolumeMl = 2.0, openedAtEpochMs = 1_000L * id,
        archived = archived, createdAtEpochMs = 1L, updatedAtEpochMs = 1L,
    )

    @Test
    fun `one strength says nothing`() {
        assertTrue(Vials.strengthsOnHand(listOf(vial(1, 20.0), vial(2, 20.0))).isEmpty())
    }

    @Test
    fun `two strengths are both reported, in order`() {
        assertEquals(
            listOf(5.0, 20.0),
            Vials.strengthsOnHand(listOf(vial(1, 20.0), vial(2, 5.0))),
        )
    }

    @Test
    fun `an archived vial is not in the fridge`() {
        // The whole claim is about what is on hand. A vial put away cannot be picked up by
        // mistake, and counting it would warn every user who has ever changed strength -- which
        // is most of them, since titration is the point of the app.
        assertTrue(
            Vials.strengthsOnHand(listOf(vial(1, 20.0), vial(2, 5.0, archived = true))).isEmpty(),
        )
    }

    @Test
    fun `a strength of zero is not a strength`() {
        assertTrue(Vials.strengthsOnHand(listOf(vial(1, 20.0), vial(2, 0.0))).isEmpty())
    }

    @Test
    fun `no vials at all`() {
        assertTrue(Vials.strengthsOnHand(emptyList()).isEmpty())
    }

    @Test
    fun `three strengths are all named`() {
        assertEquals(
            listOf(2.5, 5.0, 20.0),
            Vials.strengthsOnHand(listOf(vial(1, 20.0), vial(2, 2.5), vial(3, 5.0), vial(4, 5.0))),
        )
    }
}
