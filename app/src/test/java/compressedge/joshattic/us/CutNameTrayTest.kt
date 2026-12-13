package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutNameTrayTest {
    @Test fun separatorFitsItsTextWithoutStealingTheDotsButton(){
        assertEquals(30,cutNameSeparatorWidth(300,30,6,40))
        assertEquals(120,cutNameSeparatorWidth(300,30,120,40))
        val separator=cutNameSeparatorWidth(300,30,380,40)
        assertEquals(260,separator)
        assertEquals(0,cutNameFirstRowCount(300-separator-12,listOf(30,42),6,28))
        assertEquals(300,cutNameSeparatorWidth(300,30,380,0))
    }
    @Test fun firstRowHasNoFixedFourChipLimit(){
        assertEquals(6,cutNameFirstRowCount(270,List(6){40},6,36))
        assertEquals(5,cutNameFirstRowCount(278,List(7){40},6,36))
    }
    @Test fun noEndButtonReservationWhenAllRemainingChipsFit(){
        assertEquals(4,cutNameFirstRowCount(156,listOf(30,42,24,42),6,36))
        assertEquals(0,cutNameFirstRowCount(0,emptyList(),6,36))
        assertEquals(3,cutNameFirstRowCount(210,listOf(43,43,43,43,43),6,36))
    }
}
