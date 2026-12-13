package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CutTimelineFrameMarksTest {
    @Test fun sourceFramesMapToTheSameLinearTimeRulerAtDifferentScales(){
        val table=checkNotNull(cutFrameIndexFrom(longArrayOf(0,41_000,83_300,131_700)))
        for(zoom in doubleArrayOf(1.0,3.0,15.0,23.4)){
            val view=CutContinuousViewport(360.0,zoom,200,84.0)
            val frameTime=table.timeUs(2)/1000.0
            assertEquals(frameTime,view.time(view.x(frameTime)),.001)
            assertEquals(2,table.nearestFrame((view.time(view.x(frameTime))*1_000).toLong()))
        }
    }

    @Test fun framePrecisionDoesNotDependOnZoomOrNominalFps(){
        val table=checkNotNull(cutFrameIndexFrom(longArrayOf(0,40_000,120_000,125_000)))
        assertEquals(1,table.nearestFrame(55_000))
        assertEquals(2,table.nearestFrame(100_000))
        assertEquals(3,table.step(2,1))
        assertTrue(CUT_SHORT_FRAME_INDEX_MS>=20L*60_000L)
    }
}
