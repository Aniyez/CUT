package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test

class CutTrimSelectionTest {
    @Test fun confirmedTrimSnapsToClosestPlayableEdgeAndReleasesCleanly(){
        fun snap(pos:Long,latched:CutTrimEdge?=null)=cutTrimPlaybackSnap(pos,1_000_000,2_960_000,latched,90_000,140_000)
        assertEquals(CutTrimEdge.START,snap(935_000))
        assertEquals(CutTrimEdge.END,snap(3_010_000))
        assertNull(snap(1_110_000))
        assertEquals(CutTrimEdge.START,snap(1_110_000,CutTrimEdge.START))
        assertNull(snap(1_160_000,CutTrimEdge.START))
        assertNull(snap(2_000_000))
    }
    @Test fun draggingEitherWayKeepsBothMarkedFrames(){
        assertEquals(5..20,cutTrimFrameSelection(5,20,60))
        assertEquals(5..20,cutTrimFrameSelection(20,5,60))
    }

    @Test fun twoFramesMinimumAtHeadAndTail(){
        assertEquals(0..1,cutTrimFrameSelection(0,0,60))
        assertEquals(58..59,cutTrimFrameSelection(59,59,60))
        assertEquals(0..0,cutTrimFrameSelection(0,0,1))
    }
    @Test fun playheadHitCoversFingerWidthButNotOtherFrames(){
        assertTrue(cutTrimFlagHit(180f,360f,24f))
        assertTrue(cutTrimFlagHit(203f,360f,24f))
        assertFalse(cutTrimFlagHit(205f,360f,24f))
    }

    @Test fun extendedHandleTargetsChooseTheNearestEdge(){
        assertEquals(CutTrimEdge.START,cutTrimHandleHit(44f,50f,65f,14f))
        assertEquals(CutTrimEdge.END,cutTrimHandleHit(75f,50f,65f,14f))
        assertNull(cutTrimHandleHit(83f,50f,65f,14f))
    }

    @Test fun movingEitherHandleRetainsAtLeastTwoFrames(){
        assertEquals(18..19,cutMoveTrimEdge(5,20,60,60,CutTrimEdge.START))
        assertEquals(5..6,cutMoveTrimEdge(5,20,0,60,CutTrimEdge.END))
        assertEquals(5..59,cutMoveTrimEdge(5,20,60,60,CutTrimEdge.END))
        assertEquals(0..0,cutMoveTrimEdge(0,1,0,1,CutTrimEdge.START))
    }
}
