package compressedge.joshattic.us

import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito

class CutImportGuideTest{
    private fun clip(id:String)=CutInput(
        uri=Mockito.mock(Uri::class.java),id=id,name="$id.mp4",size=1_000,durationMs=2_000,
        width=1920,height=1080,fps=30.0,tracks=null,preview=null,mime="video/mp4",
        recordedAt=null,modifiedAt=null,relativePath=null,videoBps=0,audioHz=0)

    @Test fun onlyFirstSuccessfulImportEnablesNewGuide(){
        val empty=CutUiState()
        assertFalse(empty.importGuide)
        assertSame(empty,empty.withImportedClips(emptyList(),guideSeen=false))
        val started=empty.withImportedClips(listOf(clip("first")),guideSeen=false)
        assertEquals(CutScreen.DECK,started.screen)
        assertTrue(started.importGuide)
        assertFalse(empty.withImportedClips(started.clips,guideSeen=true).importGuide)
    }

    @Test fun appendedImportDoesNotRestartGuideOrMoveCurrentSelection(){
        val first=clip("first")
        val started=CutUiState(clips=listOf(first),screen=CutScreen.FILM)
        val appended=started.withImportedClips(listOf(clip("second")),guideSeen=false)
        assertFalse(appended.importGuide)
        assertEquals(CutScreen.FILM,appended.screen)
        assertEquals(first,appended.current)
        assertEquals(2,appended.clips.size)
    }
}
