package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class CutEditableChipTest {
    private val values=CutOutputName.Values("clip.mp4","H265",1920,1080,60.0,5_000_000,"AAC",1000,0,
        LocalDateTime.of(2026,12,10,10,0))

    @Test fun convertingDynamicChipFreesItAndKeepsCustomTextLiteral(){
        val fps=CutNameTag.FPS.rule
        val arrangement=CutNameArrangement().moveAtom(fps,false,0)
        assertEquals("clip_60fps",CutOutputName.stem(arrangement.pattern(),values))
        val literal=CutNameLiteral.encode("ABC_DEF_@fps%5F","deadbeef")
        val edited=arrangement.replaceAtom(fps,literal)
        assertFalse(CutNameTag.FPS in edited.used())
        assertEquals("clip_ABC_DEF_@fps%5F",CutOutputName.stem(edited.pattern(),values))
        assertEquals(edited,CutNameArrangement.from(edited.pattern()))
        val readded=edited.moveAtom(fps,false,1)
        assertEquals("clip_ABC_DEF_@fps%5F_60fps",CutOutputName.stem(readded.pattern(),values))
    }

    @Test fun reorderIncludesLiteralChipsAndOnlyOneRealToken(){
        val fps=CutNameTag.FPS.rule
        val literal=CutNameLiteral.encode("A_B","11111111")
        val initial=CutNameArrangement().moveAtom(literal,true,0).moveAtom(fps,true,1)
        val next=initial.moveAtom(fps,false,0).moveAtom(literal,false,1)
        assertEquals(emptyList<String>(),next.atoms(true))
        assertEquals(listOf(fps,literal),next.atoms(false))
        assertEquals("clip_60fps_A_B",CutOutputName.stem(next.pattern(),values))
    }

    @Test fun sourceAloneAcceptsDropsOnEitherSide(){
        val cells=listOf(CutWrapCell(0,70f,20f))
        assertEquals(CutWrapSlot(true,0),cutWrapSlot(cells,30f,20f,0,0,false))
        assertEquals(CutWrapSlot(false,0),cutWrapSlot(cells,100f,20f,0,0,false))
    }
}
