package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutDropIntentTest {
    @Test fun changeOnlyOnReleaseWithinTheCorrespondingTarget(){
        assertEquals(CutDropIntent.PLACE,cutDropIntent(false,true,false))
        assertEquals(CutDropIntent.PLACE,cutDropIntent(true,true,false))
        assertEquals(CutDropIntent.RETURN,cutDropIntent(true,false,true))
        assertEquals(CutDropIntent.KEEP,cutDropIntent(false,false,true))
        assertEquals(CutDropIntent.KEEP,cutDropIntent(true,false,false))
        assertEquals(CutDropIntent.KEEP,cutDropIntent(false,false,false))
    }
}
