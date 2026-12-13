package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test

class CutTransportEndTest {
    @Test fun portraitFilmFoldStopsAtA16By9ViewportAndLeavesOverflowForTheList() {
        val range=cutFilmFoldRange(400f,360f,true)
        assertEquals(135f,range,0f)
        assertEquals(135f,cutFilmFoldDrag(70f,-100f,range),0f)
        assertEquals(95f,cutFilmFoldDrag(135f,40f,range),0f)
        assertEquals(0f,cutFilmFoldDrag(10f,40f,range),0f)
        assertEquals(0f,cutFilmFoldRange(400f,360f,false),0f)
        assertEquals(0f,cutFilmFoldRange(400f,200f,true),0f)
    }

    @Test fun fullscreenUsesOrientationOfTheVisibleClipAndIsNotAnExportAction() {
        assertTrue(cutFullscreenLandscape(1920,1080))
        assertFalse(cutFullscreenLandscape(1080,1920))
        assertFalse(cutFullscreenLandscape(1080,1080))
        assertFalse(cutFullscreenLandscape(1920,0))
        assertTrue(cutAllowsFullscreen(CutScreen.DECK))
        assertTrue(cutAllowsFullscreen(CutScreen.FILM))
        assertTrue(cutAllowsFullscreen(CutScreen.DETAILS))
        assertFalse(cutAllowsFullscreen(CutScreen.REVIEW))
        assertFalse(cutAllowsFullscreen(CutScreen.SETUP))
        assertFalse(cutAllowsFullscreen(CutScreen.QUEUE))
    }


    @Test fun lastVisibleFrameDoesNotCountAsEndUntilPlayerEndsOrPlayheadReachesOutPoint() {
        assertFalse(cutTransportAtEnd(false,9_990L,10_000L))
        assertTrue(cutTransportAtEnd(true,9_990L,10_000L))
        assertTrue(cutTransportAtEnd(false,10_000L,10_000L))
        assertFalse(cutTransportAtEnd(false,0L,0L))
    }

    @Test fun portraitHorizontalSwitchUsesVisibleWidthWithViewportFloor() {
        assertEquals(240f,cutDeckSwipeWidth(400f,240f),0f)
        assertEquals(180f,cutDeckSwipeWidth(400f,90f),0f)
        assertTrue(cutDeckShouldTurn(70f,0f,cutDeckSwipeWidth(400f,240f),24f,920f))
        assertFalse(cutDeckShouldTurn(70f,0f,cutDeckSwipeWidth(400f,400f),24f,920f))
    }

    @Test fun eachClipSettlesAtItsOwnDeckFit() {
        assertEquals(.77f,cutDeckSettledScale(600f,600f),.0001f)
        assertEquals(1f,cutDeckSettledScale(600f,225f),0f)
    }
}
