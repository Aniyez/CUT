package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class CutCustomFilenameTest {
    private val values = CutOutputName.Values("原片 01.mp4", "H265", 1920, 1080, 24.0,
        5_000_000, "AAC", 2000, 0, LocalDateTime.of(2026, 12, 11, 12, 0))

    @Test fun separatorOnlyJoinsChipsAndNeverExpandsTokens() {
        val rule = "@codec_@name_@fps_@shotdate"
        assertEquals("H265@原片 01@24fps", CutOutputName.stem(rule, values, separator = "@"))
        assertEquals("H265-原片 01-24fps", CutOutputName.stem(rule, values, separator = "-"))
        assertEquals("H265007原片 0100724fps", CutOutputName.stem(rule, values, separator = "007"))
        assertEquals("H265@fps原片 01@fps24fps", CutOutputName.stem(rule, values, separator = "@fps"))
        assertEquals("H265原片 0124fps", CutOutputName.stem(rule, values, separator = ""))
    }

    @Test fun customSourceReplacesOnlyTheMiddleAndKeepsLiteralData() {
        val custom = CutOutputName.customStem("亲子_@fps.MP4", "mp4")
        assertEquals("H265-亲子_@fps-24fps", CutOutputName.stem("@codec_@name_@fps", values, custom, "-"))
        assertEquals("H265-原片 01-24fps", CutOutputName.stem("@codec_@name_@fps", values,
            CutOutputName.customStem("  ", "mp4"), "-"))
        assertEquals("原片 01", CutOutputName.stem("@name", values, separator = "007"))
        assertEquals("亲子_@fps_1.mp4", CutOutputName.available("亲子_@fps", listOf("亲子_@fps.MP4")))
    }

    @Test fun separatorInputDropsInvalidCharactersBeforeApplyingTheFourCharacterLimit() {
        assertFalse(CutOutputName.hasIllegalSeparatorChars("——"))
        assertFalse(CutOutputName.hasIllegalSeparatorChars("123456"))
        assertTrue(CutOutputName.hasIllegalSeparatorChars("a/?7"))
        assertEquals("——", CutOutputName.separatorInput("——"))
        assertEquals("A-@7", CutOutputName.separatorInput("A/-:@?789"))
        assertEquals("1234", CutOutputName.separatorInput("1/2:3?456"))
        assertEquals("", CutOutputName.separatorInput("/:*?"))
        assertEquals("🎞🎞🎞🎞", CutOutputName.separatorInput("🎞".repeat(5)))
    }

    @Test fun invalidSeparatorsNeverCreatePathsAndLongUnicodeFits() {
        assertEquals("__@", CutOutputName.cleanSeparator("/\\@"))
        assertEquals("A_B_C", CutOutputName.customStem("A/B\\C.webm", "webm"))
        assertEquals("——", CutOutputName.cleanSeparator("——"))
        assertEquals("一二三四", CutOutputName.cleanSeparator("一二三四五六七八九十"))
        val separator = "🎞".repeat(6)
        assertEquals("🎞".repeat(CutOutputName.MAX_SEPARATOR), CutOutputName.cleanSeparator(separator))
        val stem = CutOutputName.stem("@codec_@name_@fps", values, "片".repeat(180), separator)
        assertTrue(stem.toByteArray(Charsets.UTF_8).size <= 180)
        assertFalse(stem.contains('\uFFFD'))
    }
}
