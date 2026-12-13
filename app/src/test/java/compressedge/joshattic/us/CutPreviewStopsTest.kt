package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutPreviewStopsTest {
    private val stops=CutPreviewStops(100f,320f,530f)

    @Test fun continuousDragPassesThroughDeckWithoutResetting() {
        assertEquals(-1f,stops.position(100f),0f)
        assertEquals(-.5f,stops.position(210f),0f)
        assertEquals(0f,stops.position(320f),0f)
        assertEquals(.5f,stops.position(425f),0f)
        assertEquals(1f,stops.position(530f),0f)
    }

    @Test fun stageClampsAtEndsAndSettlesToNearestStop() {
        assertEquals(-1f,stops.position(-30f),0f)
        assertEquals(1f,stops.position(900f),0f)
        assertEquals(CutScreen.FILM,stops.destination(170f))
        assertEquals(CutScreen.DECK,stops.destination(330f))
        assertEquals(CutScreen.DETAILS,stops.destination(500f))
        assertEquals(CutScreen.DECK,stops.destination(340f))
    }
}
