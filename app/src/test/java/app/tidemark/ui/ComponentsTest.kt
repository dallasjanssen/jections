package app.tidemark.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Vaccines
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.tidemark.domain.WeightUnit
import app.tidemark.ui.components.EmptyState
import app.tidemark.ui.components.SegmentedSelector
import app.tidemark.ui.components.SwitchRow
import app.tidemark.ui.components.WeightInput
import app.tidemark.ui.theme.TidemarkTheme
import app.tidemark.data.Accent
import app.tidemark.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Smoke tests for the shared components, run on Robolectric so no device is needed. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class ComponentsTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `empty state shows its title, body and action`() {
        var clicked = false
        compose.setContent {
            TidemarkTheme(ThemeMode.LIGHT, Accent.TIDE) {
                EmptyState(Icons.Outlined.Vaccines, "No shots yet", "Log your first shot.",
                    actionLabel = "Log shot", onAction = { clicked = true })
            }
        }
        compose.onNodeWithText("No shots yet").assertIsDisplayed()
        compose.onNodeWithText("Log your first shot.").assertIsDisplayed()
        compose.onNodeWithText("Log shot").performClick()
        assertTrue(clicked)
    }

    @Test
    fun `segmented selector reports the chosen option`() {
        var selected = "A"
        compose.setContent {
            TidemarkTheme(ThemeMode.DARK, Accent.OCEAN) {
                SegmentedSelector(listOf("A", "B", "C"), selected, { it }, { selected = it })
            }
        }
        compose.onNodeWithText("B").performClick()
        assertEquals("B", selected)
    }

    @Test
    fun `tapping a switch row toggles it`() {
        compose.setContent {
            var checked by remember { mutableStateOf(false) }
            TidemarkTheme(ThemeMode.SYSTEM, Accent.MOSS) {
                SwitchRow("Remind me", checked, { checked = it }, subtitle = if (checked) "On" else "Off")
            }
        }
        compose.onNodeWithText("Off").assertIsDisplayed()
        compose.onNodeWithText("Remind me").performClick()
        compose.onNodeWithText("On").assertIsDisplayed()
    }

    @Test
    fun `weight input converts pounds to kilograms`() {
        var kg: Double? = null
        compose.setContent {
            TidemarkTheme(ThemeMode.LIGHT, Accent.TIDE) {
                WeightInput(null, WeightUnit.LB, { kg = it }, label = "Weight")
            }
        }
        compose.onNodeWithText("Weight").performTextInput("200")
        assertEquals(90.718, kg!!, 0.001)
    }

    @Test
    fun `weight input rejects implausible values`() {
        var kg: Double? = 1.0
        compose.setContent {
            TidemarkTheme(ThemeMode.LIGHT, Accent.TIDE) {
                WeightInput(null, WeightUnit.KG, { kg = it }, label = "Weight")
            }
        }
        compose.onNodeWithText("Weight").performTextInput("5")
        assertNull(kg)
    }

}
