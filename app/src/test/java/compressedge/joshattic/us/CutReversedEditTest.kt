package compressedge.joshattic.us

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CutReversedEditTest {
    @Test fun reversingIsAnEditAtOriginalSpeed(){
        val reversed=CutClipEdit(reversed=true).normalized(2_000_000)
        assertTrue(reversed.reversed)
        assertTrue(reversed.needsVideoEdit)
        assertFalse(reversed.changedSpeed)
        assertFalse(reversed.hasTrim)
        assertEquals(2_000L,reversed.outputDurationMs(2_000))
    }
    @Test fun reversesSourceIntervalsWithVariableFrameDurations(){
        val end=1000L
        val sourcePts=listOf(100L,250L,850L)
        val nextPts=sourcePts.drop(1)+end
        assertEquals(listOf(0L,150L,750L),nextPts.asReversed().map{cutReverseOutputPts(end,it)})
    }
    @Test fun reversesStereoSampleFramesNotChannelsOrBytes(){
        val bytes=byteArrayOf(1,2,3,4,5,6,7,8,9,10,11,12,0,0,0,0)
        cutReversePcmFrames(bytes,12,4)
        assertArrayEquals(byteArrayOf(9,10,11,12,5,6,7,8,1,2,3,4,0,0,0,0),bytes)
    }
}
