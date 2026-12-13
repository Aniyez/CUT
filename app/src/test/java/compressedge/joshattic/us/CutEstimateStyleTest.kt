package compressedge.joshattic.us

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CutEstimateStyleTest {
    @Test fun estimatedColorShowsCompressionDegreeInsteadOfBinarySuccess(){
        val source=1000L
        val small=cutEstimatedSizeColor(source,200,Color.Gray)
        val medium=cutEstimatedSizeColor(source,650,Color.Gray)
        val near=cutEstimatedSizeColor(source,980,Color.Gray)
        assertTrue(small.green>small.red)
        assertTrue(medium.green>near.green)
        assertTrue(near.red>near.green)
        assertEquals(cutEstimatedSizeColor(source,1000,Color.Gray),cutEstimatedSizeColor(source,1100,Color.Gray))
        assertEquals(Color.Gray,cutEstimatedSizeColor(null,100,Color.Gray))
    }
}
