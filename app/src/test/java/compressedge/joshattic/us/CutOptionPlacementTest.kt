package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutOptionPlacementTest{
    @Test fun bothColumnsAnchorAtTheInnerEdge(){
        assertEquals(36,cutOptionMenuX(90,360,140,14,4))
        assertEquals(184,cutOptionMenuX(270,360,140,14,4))
    }
    @Test fun widePopupsStillLeaveScreenGutters(){
        assertEquals(146,cutOptionMenuX(250,360,200,14,4))
        assertEquals(14,cutOptionMenuX(100,360,200,14,4))
        assertEquals(0,cutOptionMenuX(0,40,40,14,4))
    }
}
