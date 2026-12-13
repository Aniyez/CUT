package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CutTimelineZoomTest {
    @Test fun zoomIsContinuousAndReachesRealFrameSpacing(){
        val maximum=cutMaximumTimelineZoom(600_000,24.0,360.0)
        assertTrue(maximum>8.0)
        assertEquals(1.0,cutContinuousZoom(1.0,.4f,maximum),0.0)
        assertEquals(24.0,cutContinuousZoom(6.0,4f,maximum),0.0)
        assertEquals(maximum,cutContinuousZoom(maximum,1.7f,maximum),0.0)
        val v=CutContinuousViewport(360.0,maximum,600_000,300_000.0)
        assertEquals(14.0,v.pixelsPerMs*1_000/24.0,.0001)
    }

    @Test fun playheadPreservesTimeAndDragDistanceScalesWithoutRenderedImageZoom(){
        val fit=CutContinuousViewport(1_000.0,1.0,10_000,6_000.0)
        val zoomed=CutContinuousViewport(1_000.0,4.0,10_000,6_000.0)
        assertEquals(500.0,fit.x(6_000.0),.001)
        assertEquals(500.0,fit.playheadX,.001)
        assertEquals(6_000.0,zoomed.time(zoomed.x(6_000.0)),.001)
        assertEquals(5_000.0,fit.drag(6_000.0,94.0),.001)
        assertEquals(5_750.0,zoomed.drag(6_000.0,94.0),.001)
    }
    @Test fun playheadStaysCenteredAtBothClipEndsAtEveryZoom(){
        for(zoom in listOf(1.0,2.5,80.0)){
            for(position in listOf(0.0,100.0,5_000.0,9_900.0,10_000.0)){
                val v=CutContinuousViewport(360.0,zoom,10_000L,position)
                assertEquals(180.0,v.x(position),.0001)
                assertEquals(position,v.time(v.playheadX),.0001)
            }
        }
    }
}
