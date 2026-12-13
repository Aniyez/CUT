package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutRetimeTimecodeTest{
    @Test fun durationAndFractionalRateFollowEditedSpeed(){
        assertEquals(CutDurationTimecode("00:04","029"),cutRetimeTimecode(2_250_000L,.5,59.94))
        assertEquals(CutDurationTimecode("00:01","014"),cutRetimeTimecode(3_000_000L,2.0,29.97))
    }

    @Test fun hoursAppearOnlyAfterCrossingOneHour(){
        assertEquals(CutDurationTimecode("59:59","023"),cutRetimeTimecode(3_599_999_999L,1.0,23.976))
        assertEquals(CutDurationTimecode("01:00:00","000"),cutRetimeTimecode(1_800_000_000L,.5,59.94))
    }
}
