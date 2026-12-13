package compressedge.joshattic.us

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CutPoolOverflowTest {
    @Test fun singleClipNeverShowsCountEvenIfItsRowOverflows(){
        assertFalse(cutPoolNeedsCountFooter(0,1,190,100,6,6))
        assertFalse(cutPoolNeedsCountFooter(1,1,190,100,6,6))
    }

    @Test fun exactFitDoesNotCreateScrollingAndSmallerRowsRemoveFooter(){
        assertFalse(cutPoolNeedsCountFooter(3,1,100,324,6,6))
        assertTrue(cutPoolNeedsCountFooter(3,1,100,323,6,6))
        assertFalse(cutPoolNeedsCountFooter(3,1,99,323,6,6))
    }

    @Test fun gridUsesRowsRatherThanTileCount(){
        assertFalse(cutPoolNeedsCountFooter(8,4,60,140,5,5))
        assertTrue(cutPoolNeedsCountFooter(9,4,60,140,5,5))
        assertFalse(cutPoolNeedsCountFooter(9,4,0,140,5,5))
    }
}
