package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test

class CutRetimePointerTest{
    @Test fun originalAndBothLimitsHaveStableLocations(){
        assertEquals(0.0,cutRetimePointer(.25),1e-9)
        assertEquals(.5,cutRetimePointer(1.0),1e-9)
        assertEquals(1.0,cutRetimePointer(4.0),1e-9)
    }

    @Test fun pointerConvertsBackWithoutDroppingFractionalPrecision(){
        for(ratio in listOf(.25,.617283,1.0,1.9472,4.0)){
            assertEquals(ratio,cutRetimeRatio(cutRetimePointer(ratio)),1e-9)
        }
    }
}
