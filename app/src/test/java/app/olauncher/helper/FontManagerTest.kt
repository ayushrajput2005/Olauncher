package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontManagerTest {

    @Test
    fun `catalog covers all requested font categories and recognizable fonts`() {
        val categories = FontManager.catalog.map { it.category }.toSet()
        assertTrue(FontCategory.DEFAULT in categories)
        assertTrue(FontCategory.MODERN_SANS in categories)
        assertTrue(FontCategory.MINIMALIST_SANS in categories)
        assertTrue(FontCategory.MONOSPACE in categories)
        assertTrue(FontCategory.SERIF in categories)
        assertTrue(FontCategory.ROUNDED in categories)
        assertTrue(FontCategory.CONDENSED in categories)
        assertTrue(FontCategory.DISPLAY in categories)

        val names = FontManager.catalog.map { it.displayName }.toSet()
        assertTrue("Roboto" in names)
        assertTrue("Inter" in names)
        assertTrue("Noto Sans" in names)
        assertTrue("JetBrains Mono" in names)
        assertTrue("IBM Plex Mono" in names)
        assertTrue("Fira Code" in names)
        assertTrue("Space Mono" in names)
    }

    @Test
    fun `findById falls back to default for unknown font id`() {
        val fallback = FontManager.findById("non_existent_font")
        assertEquals(FontManager.DEFAULT_FONT_ID, fallback.id)
    }

    @Test
    fun `isValidFontHeader validates TTF, OTF, and TTC headers and rejects invalid bytes`() {
        assertTrue(FontManager.isValidFontHeader(byteArrayOf(0x00, 0x01, 0x00, 0x00)))
        assertTrue(FontManager.isValidFontHeader("OTTO".toByteArray()))
        assertTrue(FontManager.isValidFontHeader("ttcf".toByteArray()))
        assertFalse(FontManager.isValidFontHeader("HTML".toByteArray()))
        assertFalse(FontManager.isValidFontHeader(byteArrayOf(0x00, 0x01)))
    }
}
