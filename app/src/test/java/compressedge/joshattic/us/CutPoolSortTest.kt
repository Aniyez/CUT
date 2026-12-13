package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CutPoolSortTest {
    private data class Clip(val id:String,val duration:Long,val bytes:Long)

    @Test fun sortingIsPresentationOnlyAndKeepsTiesInImportOrder(){
        val clips=listOf(Clip("a",2_000,70),Clip("b",3_000,60),Clip("c",3_000,70))
        val duration=cutPoolPresentationOrder(clips,CutPoolSort.DURATION,Clip::duration,Clip::bytes)
        val size=cutPoolPresentationOrder(clips,CutPoolSort.SIZE,Clip::duration,Clip::bytes)
        assertEquals(listOf("b","c","a"),duration.map{it.id})
        assertEquals(listOf("a","c","b"),size.map{it.id})
        assertEquals(listOf("a","b","c"),clips.map{it.id})
        assertSame(clips,cutPoolPresentationOrder(clips,CutPoolSort.IMPORT,Clip::duration,Clip::bytes))
        assertSame(clips[1],duration[0])
    }
}
