package compressedge.joshattic.us

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class CutNameArrangementTest {
    @Test fun sourceOnlyHasNoExtraSeparator(){
        assertEquals("@name",CutNameArrangement(" _ ","_").pattern())
    }
    @Test fun affixesStayOnTheirDroppedSide(){
        val arrangement=CutNameArrangement(prefix="旅行_",suffix="_备份")
            .append(CutNameTag.RES,true).append(CutNameTag.FPS,false)
        assertEquals("旅行_@res_@name_备份_@fps",arrangement.pattern())
        assertEquals(arrangement,CutNameArrangement.from(arrangement.pattern()))
    }
    @Test fun missingSourceDataLeavesNoSeparatorsOrPlaceholder(){
        val v=CutOutputName.Values("test_shot.mp4","H264",1920,1080,30.0,1_000_000,"audio",2000,0,LocalDateTime.of(2025,12,1,0,0))
        assertEquals("test_shot",CutOutputName.stem("@shotdate_@name_@timecode",v))
        assertEquals("test_shot_01-02-03-04",CutOutputName.stem("@name_@timecode",v.copy(timecode="01:02:03;04")))
    }
    @Test fun existingAffixTokenAndPlainTextRoundTrip(){
        val rule="@YYYY-@MM-@dd_旅行_@name_@HH-@mm_备份"
        assertEquals(rule,CutNameArrangement.from(rule).pattern())
        assertEquals("导出日期_旅行",CutNameArrangement.label(CutNameArrangement.from(rule).prefix))
    }

    @Test fun globalUniqueMoveRemoveAndReorder(){
        val old=CutNameArrangement.from("旅行_@res_@fps_@name_@res_备份_@seq")
        assertEquals("旅行_@res_@fps_@name_备份_@seq",old.pattern())
        assertEquals(setOf(CutNameTag.RES,CutNameTag.FPS,CutNameTag.SEQ),old.used())
        val reordered=old.move(CutNameTag.RES,true,2)
        assertEquals("旅行_@fps_@res_@name_备份_@seq",reordered.pattern())
        val moved=reordered.move(CutNameTag.RES,false,0)
        assertEquals("旅行_@fps_@name_备份_@res_@seq",moved.pattern())
        assertEquals("旅行_@fps_@name_备份_@seq",moved.remove(CutNameTag.RES).pattern())
    }

    @Test fun legacyLiteralAndTokenSegmentsSurviveDeduplication(){
        val legacy=CutNameArrangement.from("@seq_夜景_@fps_中间文字_@name_备份_@seq_另一段_@name")
        assertEquals("@seq_夜景_@fps_中间文字_@name_备份_另一段",legacy.pattern())
    }

    @Test fun stalePersistedDuplicatesAreRemovedAtRenderWithoutEditing(){
        val v=CutOutputName.Values("test_shot.mp4","H264",1920,1080,30.0,1_000_000,"audio",2000,0,LocalDateTime.of(2025,12,1,0,0))
        assertEquals("1920x1080_test_shot_preset-1920x1080",
            CutOutputName.stem("@res_@name_@res_preset-@res",v))
    }
}
