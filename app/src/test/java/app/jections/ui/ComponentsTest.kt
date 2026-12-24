package app.jections.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Vaccines
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import app.jections.data.Accent
import app.jections.data.ThemeMode
import app.jections.domain.FluidUnit
import app.jections.domain.HeightUnit
import app.jections.domain.WeightUnit
import app.jections.ui.components.EmptyState
import app.jections.ui.components.FluidInput
import app.jections.ui.components.HeightInput
import app.jections.ui.components.SegmentedSelector
import app.jections.ui.components.SwitchRow
import app.jections.ui.components.WeightInput
import app.jections.ui.theme.JectionsTheme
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
            JectionsTheme(ThemeMode.LIGHT, Accent.TIDE) {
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
            JectionsTheme(ThemeMode.DARK, Accent.OCEAN) {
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
            JectionsTheme(ThemeMode.SYSTEM, Accent.MOSS) {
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
            JectionsTheme(ThemeMode.LIGHT, Accent.TIDE) {
                WeightInput(null, WeightUnit.LB, { kg = it }, label = "Weight")
            }
        }
        compose.onNodeWithText("Weight", substring = true).performTextInput("200")
        assertEquals(90.718, kg!!, 0.001)
    }

    @Test
    fun `weight input rejects implausible values`() {
        var kg: Double? = 1.0
        var invalid = false
        compose.setContent {
            JectionsTheme(ThemeMode.LIGHT, Accent.TIDE) {
                WeightInput(null, WeightUnit.KG, { kg = it }, label = "Weight", onInvalidChange = { invalid = it })
            }
        }
        compose.onNodeWithText("Weight", substring = true).performTextInput("5")
        compose.waitForIdle()
        assertEquals(1.0, kg!!, 0.0)
        assertTrue(invalid)
    }

    @Test
    fun `weight input honors custom minKg and maxKg bounds`() {
        var kg: Double? = null
        compose.setContent {
            JectionsTheme(ThemeMode.LIGHT, Accent.TIDE) {
                WeightInput(null, WeightUnit.KG, { kg = it }, label = "Range", minKg = 0.2, maxKg = 25.0)
            }
        }
        compose.onNodeWithText("Range", substring = true).performTextInput("1.0")
        assertEquals(1.0, kg!!, 0.001)
        compose.onNodeWithText("That value looks out of range").assertDoesNotExist()

        compose.onNodeWithText("Range", substring = true).performTextClearance()
        compose.onNodeWithText("Range", substring = true).performTextInput("0.1")
        assertNull(kg)
        compose.onNodeWithText("That value looks out of range").assertIsDisplayed()
    }

    @Test
    fun `weight input clears text when reset externally`() {
        compose.setContent {
            var kg by remember { mutableStateOf<Double?>(80.0) }
            JectionsTheme(ThemeMode.LIGHT, Accent.TIDE) {
                Column {
                    WeightInput(kg, WeightUnit.KG, { kg = it }, label = "Weight")
                    TextButton(onClick = { kg = null }) { Text("Reset") }
                }
            }
        }
        compose.onNodeWithText("80").assertIsDisplayed()
        compose.onNodeWithText("Reset").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("80").assertDoesNotExist()
    }

    @Test
    fun `weight input in stones shows error for out-of-range value`() {
        var kg: Double? = 70.0
        compose.setContent {
            JectionsTheme(ThemeMode.LIGHT, Accent.TIDE) {
                WeightInput(null, WeightUnit.ST, { kg = it }, label = "Weight")
            }
        }
        compose.onNodeWithText("Weight", substring = true).performTextInput("1")
        assertEquals(70.0, kg!!, 0.0)
        compose.onNodeWithText("That value looks out of range").assertIsDisplayed()
    }

    @Test
    fun `height input shows error for out-of-range value`() {
        var inches: Double? = 68.0
        compose.setContent {
            JectionsTheme(ThemeMode.LIGHT, Accent.TIDE) {
                HeightInput(null, HeightUnit.CM, { inches = it })
            }
        }
        compose.onNodeWithText("Height", substring = true).performTextInput("10")
        assertEquals(68.0, inches!!, 0.0)
        compose.onNodeWithText("That value looks out of range").assertIsDisplayed()
    }

    @Test
    fun `fluid input shows error for out-of-range value`() {
        var ml: Double? = 500.0
        compose.setContent {
            JectionsTheme(ThemeMode.LIGHT, Accent.TIDE) {
                FluidInput(null, FluidUnit.ML, { ml = it })
            }
        }
        compose.onNodeWithText("Water", substring = true).performTextInput("50000")
        assertEquals(500.0, ml!!, 0.0)
        compose.onNodeWithText("That value looks out of range").assertIsDisplayed()
    }

}
