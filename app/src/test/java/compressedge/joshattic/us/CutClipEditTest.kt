package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CutClipEditTest {
    @Test fun switchedOffRetimeKeepsDraftAndPreservesTrimWithoutReverse() {
        val draft=CutClipEdit(startUs=2_000_000L,endUs=4_000_000L,speed=.5f,reversed=true,retimeOverride=false)
        assertTrue(draft.hasTrim)
        assertFalse(draft.changedSpeed)
        assertFalse(draft.effectiveReverse)
        assertEquals(2_000L,draft.outputDurationMs(10_000L))
        assertEquals(.5f,draft.speed,0f)
        val enabled=draft.copy(retimeOverride=true)
        assertTrue(enabled.effectiveReverse)
        assertEquals(4_000L,enabled.outputDurationMs(10_000L))
    }
    @Test fun switchedOffReverseDoesNotForceAnEditOnUntrimmedSource() {
        assertFalse(CutClipEdit(speed=2f,reversed=true,retimeOverride=false).needsVideoEdit)
        assertTrue(CutClipEdit(reversed=true).needsVideoEdit)
        assertTrue(CutClipEdit(retimeOverride=true).retimeEnabled)
    }
    @Test fun exclusiveTrimAndSpeedDetermineOutputLength() {
        val edit=CutClipEdit(startUs=5_000_000,endUs=8_000_000,speed=.5f)
        assertEquals(6000L,edit.outputDurationMs(10_000L))
        assertEquals(1500L,edit.copy(speed=2f).outputDurationMs(10_000L))
        assertEquals(2500L,edit.copy(endUs=null,speed=2f).outputDurationMs(10_000L))
    }
    @Test fun clampRangesAndRejectInvalidSpeed() {
        val edit=CutClipEdit(-42,20_000_000,Float.NaN).normalized(10_000_000)
        assertEquals(0L,edit.startUs)
        assertNull(edit.endUs)
        assertEquals(1f,edit.speed,0f)
    }
    @Test fun unlockedDimensionsNeverExceedSourceAndStayEven() {
        assertEquals(718 to 302,cutCustomDimensions(719,303,900,500,false))
        assertEquals(720 to 1080,cutCustomDimensions(720,1200,1921,1081,false))
    }
    @Test fun lockedDimensionsFitEachClipsOwnAspect() {
        assertEquals(1920 to 1080,cutCustomDimensions(3840,2160,1920,null,true))
        assertEquals(606 to 1080,cutCustomDimensions(2160,3840,null,1080,true))
        assertEquals(1920 to 1440,cutCustomDimensions(3840,2880,1920,null,true))
    }
}
