package app.jections.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The contrast floor applied over a wallpaper-derived palette.
 *
 * This is the only part of the theme checkable without a device, and it is the part doing the
 * accessibility work: on the default accent the whole palette comes from the wallpaper, so every
 * hand-tuned token in Theme.kt is bypassed and this function is what remains.
 */
class ContrastTest {

    private val white = Color(0xFFFFFFFF)
    private val black = Color(0xFF000000)

    @Test
    fun `black on white is the maximum ratio`() {
        assertEquals(21.0, contrastRatio(black, white), 0.05)
    }

    @Test
    fun `a colour against itself is 1`() {
        assertEquals(1.0, contrastRatio(Color(0xFF7E8B89), Color(0xFF7E8B89)), 0.001)
    }

    @Test
    fun `the ratio does not depend on the order`() {
        val a = Color(0xFF7E8B89)
        assertEquals(contrastRatio(a, white), contrastRatio(white, a), 1e-9)
    }

    @Test
    fun `the token this was written for clears the floor`() {
        assertTrue(contrastRatio(Color(0xFF7E8B89), Color(0xFFF6F8F8)) >= 3.0)
    }

    @Test
    fun `the value it replaced did not`() {
        // #8E9B99 measured about 2.70:1 -- better than the 1.5 it replaced and still short.
        assertTrue(contrastRatio(Color(0xFF8E9B99), Color(0xFFF6F8F8)) < 3.0)
    }

    @Test
    fun `a colour already clearing the floor is returned untouched`() {
        val ok = Color(0xFF444444)
        assertEquals(ok, withMinContrast(ok, white, 3.0))
    }

    @Test
    fun `a too-light colour on a light surface is darkened until it passes`() {
        val faint = Color(0xFFE8ECEC)
        val fixed = withMinContrast(faint, white, 3.0)
        assertTrue(contrastRatio(fixed, white) >= 3.0)
        // Darkened, not lightened: moving it toward white would have made it worse.
        assertTrue(relativeLuminance(fixed) < relativeLuminance(faint))
    }

    @Test
    fun `a too-dark colour on a dark surface is lightened until it passes`() {
        val faint = Color(0xFF1A1F1E)
        val surface = Color(0xFF101413)
        val fixed = withMinContrast(faint, surface, 3.0)
        assertTrue(contrastRatio(fixed, surface) >= 3.0)
        assertTrue(relativeLuminance(fixed) > relativeLuminance(faint))
    }

    @Test
    fun `an impossible request returns the best available rather than failing`() {
        // 21:1 against a mid grey cannot be met from either end. The caller is drawing a border,
        // so the worst acceptable outcome is the most contrast obtainable -- not a crash, and not
        // the original colour unchanged.
        val mid = Color(0xFF808080)
        val fixed = withMinContrast(Color(0xFF7E8B89), mid, 21.0)
        assertTrue(contrastRatio(fixed, mid) > contrastRatio(Color(0xFF7E8B89), mid))
    }

    @Test
    fun `alpha is preserved`() {
        val translucent = Color(0x80E8ECEC)
        assertEquals(translucent.alpha, withMinContrast(translucent, white, 3.0).alpha, 1e-6f)
    }
}
