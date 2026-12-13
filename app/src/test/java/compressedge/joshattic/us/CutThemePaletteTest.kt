package compressedge.joshattic.us

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CutThemePaletteTest {
    private fun contrast(a:Float,b:Float)=(maxOf(a,b)+.05f)/(minOf(a,b)+.05f)
    @Test fun persistedVariantsMigrateAndOnlyTwoChoicesAreShown(){
        assertEquals(listOf("灰色","蓝灰"),CutTone.entries.map{it.label})
        assertEquals(CutTone.NEUTRAL,cutStoredTone("SOFT"))
        assertEquals(CutTone.NEUTRAL,cutStoredTone(null))
        assertEquals(CutTone.NEUTRAL,cutStoredTone("LIGHT"))
        assertEquals(CutTone.BLUE_GRAY,cutStoredTone("BLUE_GRAY"))
    }
    @Test fun bothThemesKeepReadabilityForPrimaryAndSecondaryText(){
        for(tone in CutTone.entries){
            val p=cutPalette(tone)
            assertTrue(contrast(p.ink.luminance(),p.background.luminance())>=4.5f)
            assertTrue(contrast(p.ink.luminance(),p.accentInk.luminance())>=4.5f)
            assertTrue(contrast(p.secondary.luminance(),p.panel.luminance())>=4.5f)
            assertTrue(contrast(p.accent.luminance(),p.accentInk.luminance())>=4.5f)
        }
    }
    @Test fun blueGrayKeepsThe0731SurfaceAndAccentValues(){
        val p=cutPalette(CutTone.BLUE_GRAY)
        assertEquals(Color(0xFF0B0C0E),p.well)
        assertEquals(Color(0xFF131418),p.background)
        assertEquals(Color(0xFF181A20),p.card)
        assertEquals(Color(0xFF1C1E24),p.panel)
        assertTrue(p.well.luminance()<p.background.luminance())
        assertTrue(p.card.luminance()<p.panel.luminance())
        assertTrue(p.panel.luminance()<p.raised.luminance())
        assertEquals(Color(0xFFFF8C42),p.accent)
        assertTrue(contrast(p.sub.luminance(),p.preview.luminance())>=4.5f)
    }
    @Test fun neutralGrayUsesTheSpecifiedNoTintSurfacesAndMutedText(){
        val p=cutPalette(CutTone.NEUTRAL)
        assertEquals(Color(0xFF171717),p.well)
        assertEquals(Color(0xFF1F1F1F),p.background)
        assertEquals(Color(0xFF262626),p.card)
        assertEquals(p.card,p.panel)
        assertEquals(Color(0xFFE87D3E),p.accent)
        assertEquals(Color(0xFF787878),p.sub)
        // This requested muted token is about 3.94:1, not ordinary body text at 4.5:1.
        assertEquals(3.94f,contrast(p.sub.luminance(),p.preview.luminance()),.02f)
    }
}
