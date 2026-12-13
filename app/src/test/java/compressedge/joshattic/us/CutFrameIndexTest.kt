package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CutFrameIndexTest{
    @Test fun indexesPresentationOrderIncludingVariableFrameIntervals(){
        val frames=checkNotNull(cutFrameIndexFrom(longArrayOf(0,100_125,41_708,41_708,-1,75_100)))
        assertEquals(4,frames.count)
        assertEquals(0,frames.frameAt(41_700))
        assertEquals(1,frames.frameAt(41_708))
        assertEquals(2,frames.frameAt(89_000))
        assertEquals(75L,frames.targetMillis(2))
        assertEquals(3,frames.step(2,1))
        assertEquals(3,frames.step(3,1))
        assertEquals(0,frames.step(0,-1))
    }
    @Test fun dragMovesInDiscreteFramesAndMissingIndexDoesNotInventFrames(){
        assertEquals(0,cutTimelineFrameDelta(4f,14f))
        assertEquals(-1,cutTimelineFrameDelta(14f,14f))
        assertEquals(2,cutTimelineFrameDelta(-28f,14f))
        assertNull(cutFrameIndexFrom(longArrayOf(-1)))
    }
}
