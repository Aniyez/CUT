package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutPoolHeaderArrangementTest {
    @Test fun selectAllAndRemoveUseOneSlotAndClosingClearsIt(){
        assertEquals(CutPoolSelectionAction.NONE,cutPoolSelectionAction(false,false))
        assertEquals(CutPoolSelectionAction.SELECT_ALL,cutPoolSelectionAction(true,false))
        assertEquals(CutPoolSelectionAction.REMOVE,cutPoolSelectionAction(true,true))
        assertEquals(CutPoolSelectionAction.SELECT_ALL,cutPoolSelectionAction(true,false))
        assertEquals(CutPoolSelectionAction.NONE,cutPoolSelectionAction(false,true))
    }
    @Test fun regularPhoneKeepsTheRailInlineEvenWithSelectionActions(){
        assertEquals(CutPoolHeaderArrangement.INLINE,cutPoolHeaderArrangement(360f-24f,76f,160f,84f,12f))
    }

    @Test fun compactPhoneMovesTheRailBelowBeforeMovingViewButtons(){
        assertEquals(CutPoolHeaderArrangement.RAIL_BELOW,cutPoolHeaderArrangement(320f-24f,76f,160f,58f,12f))
        assertEquals(CutPoolHeaderArrangement.VIEW_AND_RAIL_BELOW,cutPoolHeaderArrangement(248f-24f,76f,160f,58f,12f))
    }
}
