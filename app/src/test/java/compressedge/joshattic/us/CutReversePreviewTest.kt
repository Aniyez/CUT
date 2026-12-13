package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test

class CutReversePreviewTest{
    @Test fun aspectAndBitmapBudgetStayBounded(){
        assertEquals(960 to 540,cutReverseSize(3840,2160))
        assertEquals(540 to 960,cutReverseSize(2160,3840))
        assertEquals(320 to 240,cutReverseSize(320,240))
        assertEquals(720 to 540,cutReverseSize(1920,1440))
        for(rate in listOf(24,60,120,240)){
            val limit=cutReverseFrameLimit(rate)
            val (w,h)=cutReverseSize(3840,2160,limit)
            assertTrue(w*h*2L*(2L*limit+2)<=CUT_REVERSE_BITMAP_BUDGET)
            val (lowW,lowH)=cutReverseSize(3840,2160,limit,.65)
            assertTrue(lowW<w&&lowH<h)
            val longLimit=cutReverseFrameLimit(rate,2_000_000L)
            val (longW,longH)=cutReverseSize(3840,2160,longLimit)
            assertTrue(longW*longH*2L*(2L*longLimit+2)<=CUT_REVERSE_BITMAP_BUDGET)
        }
    }

    @Test fun nativeRateIsLimitedByTheDisplayNotFixedAtThirty(){
        assertEquals(24,cutReversePreviewRate(23.976,120.0))
        assertEquals(60,cutReversePreviewRate(59.94,120.0))
        assertEquals(120,cutReversePreviewRate(120.0,120.0))
        assertEquals(120,cutReversePreviewRate(240.0,120.0))
        for((source,rate) in listOf(60 to 60,120 to 120,240 to 120)){
            assertEquals(rate,(0 until source).map{cutReverseBucket(1_000_000L,it*1_000_000L/source,rate)}.distinct().size)
        }
    }

    @Test fun nearbyKeyframeBecomesTheCacheBoundaryWithoutUnboundedRewind(){
        assertEquals(8_800_000L,cutReverseRetainLower(9_000_000L,8_800_000L))
        assertEquals(8_000_000L,cutReverseRetainLower(9_000_001L,8_000_000L))
        assertEquals(9_000_000L,cutReverseRetainLower(9_000_000L,7_000_000L))
        assertEquals(9_000_000L,cutReverseRetainLower(9_000_000L,-1))
    }

    @Test fun oneTimeGridRejectsDuplicateOrForwardFramesAcrossWindows(){
        val origin=1_000_001L
        val rate=120
        for(slot in 0L..118L){
            val lower=cutReverseBucketLower(origin,slot,rate)
            assertEquals(slot,cutReverseBucket(origin,lower,rate))
            assertFalse(cutReverseCanPresent(lower,lower,origin,rate))
            assertFalse(cutReverseCanPresent(lower+1,lower,origin,rate))
            assertTrue(cutReverseCanPresent(lower,lower-1,origin,rate))
            assertFalse(cutReverseCanPresent(lower-1,lower,origin,rate))
        }
    }

    @Test fun absoluteMicrosecondDeadlinesKeepHighRateCadence(){
        var deadline=1_000_000L
        var previous=1_000_000L
        for(i in 1..120){
            val next=1_000_000L-i*1_000_000L/120
            deadline=cutReverseDeadlineUs(deadline,deadline+2_000L,previous-next)
            previous=next
        }
        assertEquals(2_000_000L,deadline)
        assertEquals(2_200_000L,cutReverseDeadlineUs(deadline,2_200_000L,8_333L))
    }
}
