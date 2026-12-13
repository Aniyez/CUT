package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutNameWrapTest {
    @Test fun droppingAcrossRowsUsesSourceNameAsDivider(){
        // [prefix] [one] [two]
        // [source] [suffix] [one]
        val cells=listOf(CutWrapCell(0,32f,18f),CutWrapCell(1,89f,18f),CutWrapCell(2,130f,18f),
            CutWrapCell(3,43f,55f),CutWrapCell(4,100f,55f),CutWrapCell(5,149f,55f))
        assertEquals(CutWrapSlot(true,1),cutWrapSlot(cells,104f,18f,2,1))
        assertEquals(CutWrapSlot(true,2),cutWrapSlot(cells,170f,18f,2,1))
        assertEquals(CutWrapSlot(true,2),cutWrapSlot(cells,20f,55f,2,1))
        assertEquals(CutWrapSlot(false,0),cutWrapSlot(cells,115f,56f,2,1))
        assertEquals(CutWrapSlot(false,1),cutWrapSlot(cells,175f,56f,2,1))
    }
}
