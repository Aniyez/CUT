package compressedge.joshattic.us

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CutCompressedNameTagTest{
    private val values=CutOutputName.Values("原片.mp4","H265",1920,1080,24.0,8_000_000,
        "AAC",3_000,0,LocalDateTime.of(2026,12,10,14,0))

    @Test fun compressedOnlyAppearsWhenTheUserAddsItAndWorksOnEitherSide(){
        assertEquals("原片",CutOutputName.stem("@name",values))
        assertEquals("压缩_原片",CutOutputName.stem("@compressed_@name",values))
        assertEquals("原片_压缩",CutOutputName.stem("@name_@compressed",values))
        assertEquals("压缩_原片",CutOutputName.stem("@compressed_@name_@compressed",values))
    }
    @Test fun atomCanMoveAndBeReleasedLikeOtherTags(){
        val key=CutNameTag.COMPRESSED.rule
        val placed=CutNameArrangement().moveAtom(key,true,0).moveAtom(key,false,0)
        assertEquals("@name_@compressed",placed.pattern())
        val removed=placed.replaceAtom(key,null)
        assertFalse(CutNameTag.COMPRESSED in removed.used())
        assertEquals("@name",removed.pattern())
    }
}
