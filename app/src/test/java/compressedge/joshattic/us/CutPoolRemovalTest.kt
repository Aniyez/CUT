package compressedge.joshattic.us

import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito

class CutPoolRemovalTest {
    private val uri=Mockito.mock(Uri::class.java)
    private fun clip(id:String)=CutInput(uri=uri,id=id,name=id+".mp4",size=12_000,durationMs=2_000,
        width=1920,height=1080,fps=30.0,tracks=null,preview=null,mime="video/mp4",
        recordedAt=null,modifiedAt=null,relativePath=null,videoBps=0,audioHz=0)

    @Test fun preservesActiveClipAndOnlyDropsRemovedEditsAndPositions(){
        val a=clip("a");val b=clip("b");val c=clip("c")
        val initial=CutUiState(clips=listOf(a,b,c),focus=1,screen=CutScreen.FILM,list=true,columns=3,
            playing=true,mounted=true,position=mapOf("a" to 500L,"b" to 700L),
            overrides=mapOf("a" to CutOverride(rate=2.0),"b" to CutOverride(rate=3.0)),
            edits=mapOf("a" to CutClipEdit(),"b" to CutClipEdit()))
        val next=initial.withRemovedPoolClips(setOf("a","missing"))
        assertEquals(listOf(b,c),next.clips)
        assertEquals(b,next.current)
        assertEquals(0,next.focus)
        assertTrue(next.playing)
        assertTrue(next.mounted)
        assertTrue(next.list)
        assertEquals(3,next.columns)
        assertEquals(mapOf("b" to 700L),next.position)
        assertEquals(setOf("b"),next.overrides.keys)
        assertEquals(setOf("b"),next.edits.keys)
    }

    @Test fun removingCurrentStopsItsTransportAndChoosesNearestSurvivor(){
        val a=clip("a");val b=clip("b");val c=clip("c")
        val initial=CutUiState(clips=listOf(a,b,c),focus=1,screen=CutScreen.FILM,mounted=true,reversePlaying=true)
        val next=initial.withRemovedPoolClips(setOf("b"))
        assertEquals(c,next.current)
        assertEquals(a,initial.withRemovedPoolClips(setOf("b","c")).current)
        assertFalse(next.playing)
        assertFalse(next.mounted)
        assertFalse(next.reversePlaying)
    }

    @Test fun emptySelectionDoesNothingAndRemovingAllReturnsToEmptyWithoutChangingPreferences(){
        val config=CutConfig(rate=2.0)
        val initial=CutUiState(clips=listOf(clip("a")),screen=CutScreen.FILM,config=config,importGuide=true)
        assertSame(initial,initial.withRemovedPoolClips(emptySet()))
        val next=initial.withRemovedPoolClips(setOf("a"))
        assertEquals(CutScreen.EMPTY,next.screen)
        assertNull(next.current)
        assertEquals(config,next.config)
        assertFalse(next.importGuide)
    }

    @Test fun doesNotRemoveClipsUnderAnOpenToolOrDuringAnExport(){
        val initial=CutUiState(clips=listOf(clip("a")),screen=CutScreen.FILM)
        val editing=initial.copy(editTool=CutTool.TRIM)
        val exporting=initial.copy(queue=CutQueue(1,emptyList()))
        assertSame(editing,editing.withRemovedPoolClips(setOf("a")))
        assertSame(exporting,exporting.withRemovedPoolClips(setOf("a")))
    }
}
