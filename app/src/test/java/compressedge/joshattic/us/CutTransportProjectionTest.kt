package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutTransportProjectionTest {
    private val first=5_000_000L
    private val last=6_958_333L

    @Test fun trimMapsFirstAndLastFrameWithoutSeekingOutside() {
        val range=CutTransportProjection(first,7_000_000L,1.0,false)
        assertEquals(2_000L,range.durationMs)
        assertEquals(0.0,range.elapsedMs(5_000.0,first,last),0.0)
        assertEquals(2_000.0,range.elapsedMs(6_958.0,first,last),0.0)
        assertEquals(5_000L,range.seekSourceMs(0.0,first,last))
        assertEquals(6_958L,range.seekSourceMs(2_000.0,first,last))
    }

    @Test fun reverseExchangesEndpointsAndSpeedKeepsSameSourceClock() {
        val range=CutTransportProjection(first,7_000_000L,.5,true)
        assertEquals(4_000L,range.durationMs)
        assertEquals(6_958L,range.seekSourceMs(0.0,first,last))
        assertEquals(6_000L,range.seekSourceMs(2_000.0,first,last))
        assertEquals(5_000L,range.seekSourceMs(4_000.0,first,last))
        assertEquals(2_000.0,range.elapsedMs(6_000.0,first,last),0.0)
    }
}
