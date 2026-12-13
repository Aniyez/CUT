package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test

class CutTimelineTimingTest{
    @Test fun displayAdvancesBetweenDiscreteSamplesAt120Hz(){
        val dt=8_333_333L
        val a=cutDisplayClock(1_000.0,dt,1_000.0,1.0,3_000,true)
        val b=cutDisplayClock(a,dt,1_000.0,1.0,3_000,true)
        val c=cutDisplayClock(b,dt,1_020.0,1.0,3_000,true)
        assertTrue(a>1_000.0&&b>a&&c>b&&c<1_030.0)
    }

    @Test fun clockSnapsOnSeekHoldsDuringBufferingAndHonorsEnd(){
        assertEquals(500.0,cutDisplayClock(2_000.0,16_000_000,500.0,1.0,3_000,true),0.0)
        assertEquals(2_000.0,cutDisplayClock(2_000.0,16_000_000,2_000.0,1.0,3_000,false),0.0)
        assertEquals(3_000.0,cutDisplayClock(2_999.0,16_000_000,3_000.0,1.0,3_000,true),0.0)
        assertEquals(1_200.0,cutDisplayClock(1_000.0,5_000_000_000,null,2.0,3_000,true),0.0)
    }

    @Test fun outPointIsAnExtraStopBeyondLastPresentationTimestamp(){
        val frames=checkNotNull(cutFrameIndexFrom(longArrayOf(0,41_708,83_417)))
        val end=125L
        assertEquals(3,cutFrameStepIndex(frames,83.417,2,end,1))
        assertEquals(3,cutFrameStepIndex(frames,125.0,-1,end,1))
        assertEquals(2,cutFrameStepIndex(frames,125.0,-1,end,-1))
        assertEquals(1,cutFrameStepIndex(frames,80.5,-1,end,0))
    }

    @Test fun frameRulerUsesAdaptiveNominalTimecodeAndFrameSpacing(){
        assertNull(cutFrameRuler(24.0,.140,1.0))
        val standard=checkNotNull(cutFrameRuler(24.0,.15,1.0))
        assertEquals(12,standard.step)
        assertTrue(standard.fine)
        assertEquals("00:01:00",standard.label(24,false))
        assertEquals(":12",standard.label(36,false))
        val ntsc=checkNotNull(cutFrameRuler(30000.0/1001,.42,1.0))
        assertEquals(5,ntsc.step)
        assertEquals(1001.0,ntsc.timeMs(30L),.0001)
        assertEquals("00:01:00",ntsc.label(30,false))
        assertEquals(":05",ntsc.label(35,false))
        assertEquals(5_000L,cutTimelineMajorInterval(.013,64.0))
        assertEquals(600_000L,cutTimelineMajorInterval(.00011,64.0))
    }

    @Test fun scrubberMapsFullWidthWithoutZoomOrFrameSnapping(){
        assertEquals(0.0,cutScrubPosition(-5.0,320.0,2_000),0.0)
        assertEquals(1_000.0,cutScrubPosition(160.0,320.0,2_000),0.0)
        assertEquals(1_006.25,cutScrubPosition(161.0,320.0,2_000),.000001)
        assertEquals(2_000.0,cutScrubPosition(320.0,320.0,2_000),0.0)
        assertEquals(2_000.0,cutScrubPosition(420.0,320.0,2_000),0.0)
    }

    @Test fun timecodeHasThreeDigitFrameComponentAndUsesIndexedFrames(){
        assertEquals("00:00:00:012",cutTransportTimecode(500.0,24.0))
        assertEquals("01:02:03:012",cutTransportTimecode(3_723_500.0,24.0))
        val frames=checkNotNull(cutFrameIndexFrom(longArrayOf(0L,50_000L,200_000L,1_000_000L,1_040_000L)))
        assertEquals("00:00:00:002",cutTransportTimecode(220.0,24.0,frames))
        assertEquals("00:00:01:001",cutTransportTimecode(1_041.0,24.0,frames))
        assertEquals(958L,cutLastTimelineDecodeMs(1000L,24.0))
        assertEquals(958.333,cutPreviousTimelineFrameMs(1000.0,1000L,24.0,1),.001)
    }


    @Test fun reverseClockDecrementsSmoothlyAndStopsExactlyAtZero(){
        val first=cutReverseDisplayClock(20.0,8_333_333L,100L)
        val next=cutReverseDisplayClock(first,8_333_333L,100L)
        assertTrue(first in 11.0..12.0&&next in 3.0..4.0)
        assertEquals(0.0,cutReverseDisplayClock(next,8_333_333L,100L),0.0)
        assertEquals(0.0,cutReverseDisplayClock(0.0,33_333_333L,100L),0.0)
    }

}
