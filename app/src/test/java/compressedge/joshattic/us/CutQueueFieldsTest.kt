package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutQueueFieldsTest {
    @Test fun sizeLosesEstimateMarkerWhenActualBytesArrive() {
        assertEquals("~2.5 MB",cutQueueBytesLabel(2_500_000,estimated=true))
        assertEquals("1.7 MB",cutQueueBytesLabel(1_700_000,estimated=false))
    }
    @Test fun appliesOneSemanticForKnownDirection() {
        assertEquals(CutQueueChange.DECREASE,cutQueueNumberChange(20_000_000,12_000_000))
        assertEquals(CutQueueChange.INCREASE,cutQueueNumberChange(0.7,1.8))
        assertEquals(CutQueueChange.NONE,cutQueueNumberChange(29.97,30.0,.05))
        assertEquals(CutQueueChange.NONE,cutQueueNumberChange(null,50))
        assertEquals(CutQueueChange.NONE,cutQueueNumberChange(300,null))
        assertEquals(CutQueueChange.NONE,cutQueueNumberChange(0,300))
    }
}
