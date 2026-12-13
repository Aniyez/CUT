package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutTimelineRulerTest {
    @Test fun majorsIncludeFiveSecondsAndTenMinutesWithoutFractionalSeconds(){
        val width=360.0
        assertEquals(5_000L,cutTimelineMajorInterval(CutContinuousViewport(width,1.0,22_000,9.0).pixelsPerMs,53.0))
        assertEquals(1_000L,cutTimelineMajorInterval(CutContinuousViewport(width,4.0,22_000,9.0).pixelsPerMs,53.0))
        assertEquals(60_000L,cutTimelineMajorInterval(CutContinuousViewport(width,1.0,300_000,9.0).pixelsPerMs,53.0))
        assertEquals(3_600_000L,cutTimelineMajorInterval(CutContinuousViewport(width,1.0,10_800_000,9.0).pixelsPerMs,53.0))
    }

    @Test fun labelsAreClockTimeAndDoNotChangeNotationAtFrameScale(){
        assertEquals("00:08",cutRulerClock(8_125L,false))
        assertEquals("01:00",cutRulerClock(60_000L,false))
        assertEquals("2:00:00",cutRulerClock(7_200_000L,true))
    }
}
