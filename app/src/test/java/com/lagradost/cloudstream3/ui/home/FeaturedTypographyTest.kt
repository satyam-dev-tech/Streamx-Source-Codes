package com.lagradost.cloudstream3.ui.home

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturedTypographyTest {
    @Test
    fun relativeLineHeightReproducesOldFailureAndResolvesBeforeConversion() {
        val themeStyle = TextStyle(fontSize = 28.sp, lineHeight = 1.3.em)
        val density = Density(1f)
        val oldConversion = runCatching { with(density) { themeStyle.lineHeight.toDp() } }
        assertTrue(oldConversion.exceptionOrNull() is IllegalStateException)

        val style = themeStyle.resolveFeaturedTypography(28f, 36f)
        assertTrue(style.lineHeight.isSp)
        assertEquals(36.4f, style.lineHeight.value, .001f)
        for (fontScale in listOf(.85f, 1f, 1.3f, 2f)) {
            with(Density(2f, fontScale)) {
                val height = style.lineHeight.toDp() * 2
                assertEquals((36.4.sp.toDp() * 2).value, height.value, .01f)
                assertTrue(height.value.isFinite() && height.value > 0f)
            }
        }
    }

    @Test
    fun unspecifiedValuesFallBackToTheRoleDefaults() {
        val headline = TextStyle.Default.resolveFeaturedTypography(28f, 36f)
        assertEquals(28.sp, headline.fontSize)
        assertEquals(36.sp, headline.lineHeight)

        val metadata = TextStyle(lineHeight = 1.3.em).resolveFeaturedTypography(14f, 20f)
        assertEquals(14.sp, metadata.fontSize)
        assertEquals(18.2f, metadata.lineHeight.value, .001f)

        val blankMetadata = TextStyle.Default.resolveFeaturedTypography(14f, 20f)
        assertEquals(20.sp, blankMetadata.lineHeight)
    }

    @Test
    fun absoluteValuesStayIntactAndRelativeFontSizeUsesTheRoleDefault() {
        val absolute = TextStyle(fontSize = 30.sp, lineHeight = 38.sp).resolveFeaturedTypography(28f, 36f)
        assertEquals(30.sp, absolute.fontSize)
        assertEquals(38.sp, absolute.lineHeight)

        val relative = TextStyle(fontSize = 1.5.em, lineHeight = 1.25.em).resolveFeaturedTypography(14f, 20f)
        assertEquals(21.sp, relative.fontSize)
        assertEquals(26.25.sp, relative.lineHeight)
    }
}
