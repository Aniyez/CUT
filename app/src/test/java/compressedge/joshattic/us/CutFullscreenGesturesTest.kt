package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutFullscreenGesturesTest {
    @Test fun horizontalSeeksAndVerticalUsesWhereTheFingerStarted() {
        assertEquals(CutFullscreenAxis.SEEK,cutFullscreenAxis(-90f,10f,60f,300f))
        assertEquals(CutFullscreenAxis.BRIGHTNESS,cutFullscreenAxis(5f,-80f,70f,300f))
        assertEquals(CutFullscreenAxis.VOLUME,cutFullscreenAxis(-5f,80f,220f,300f))
    }

    @Test fun seekUsesTheWholeScreenWidthAndStopsAtTheClipBounds() {
        assertEquals(7_000L,cutFullscreenSeek(2_000L,200f,400f,10_000L))
        assertEquals(0L,cutFullscreenSeek(2_000L,-400f,400f,10_000L))
        assertEquals(10_000L,cutFullscreenSeek(2_000L,400f,400f,10_000L))
    }

    @Test fun draggingUpRaisesTheLevelWithoutExceedingTheEndpoints() {
        assertEquals(.75f,cutFullscreenLevel(.5f,-100f,500f),.0001f)
        assertEquals(0f,cutFullscreenLevel(.5f,500f,500f),0f)
        assertEquals(1f,cutFullscreenLevel(.5f,-500f,500f),0f)
    }
}
