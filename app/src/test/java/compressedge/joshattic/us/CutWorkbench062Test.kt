package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test

class CutWorkbench062Test {
    @Test fun doneReturnsToOpeningScreenWithoutResettingPreferences() {
        val running=CutUiState(screen=CutScreen.QUEUE,queue=CutQueue(1,emptyList()),
            position=mapOf("latest" to 4321L),tone=CutTone.BLUE_GRAY,list=true)
        assertSame(running,running.finishExportSession())
        val finished=running.copy(queue=running.queue?.copy(phase=CutQueuePhase.RESULT))
        assertEquals(CutScreen.QUEUE,finished.screen)
        val done=finished.finishExportSession()
        assertEquals(CutScreen.EMPTY,done.screen)
        assertNull(done.queue)
        assertTrue(done.position.isEmpty())
        assertEquals(CutTone.BLUE_GRAY,done.tone)
        assertTrue(done.list)
        assertEquals(finished.config,done.config)
    }

    @Test fun queueResultUsesTheActualOutputResolutionRegardlessOfOrientation() {
        assertEquals("480P",cutExportedResolutionLabel(854,480))
        assertEquals("480P",cutExportedResolutionLabel(480,854))
        assertEquals("1000×700",cutExportedResolutionLabel(1000,700))
    }
    @Test fun toolTrayUsesTheFinalHorizontalSlotAfterASwipeUp() {
        assertEquals(CutTool.TRIM,cutToolAt(20f,160f,55f,32f))
        assertEquals(CutTool.TRANSFORM,cutToolAt(60f,160f,55f,32f))
        assertEquals(CutTool.COLOR,cutToolAt(100f,160f,55f,32f))
        assertEquals(CutTool.AUDIO,cutToolAt(140f,160f,55f,32f))
        assertNull(cutToolAt(50f,160f,20f,32f))
        assertNull(cutToolAt(50f,160f,-55f,32f))
        assertNull(cutToolAt(180f,160f,55f,32f))
    }
    @Test fun reviewSampleRateNeverUpsamplesKnownSource() {
        assertNull(cutEncoderSampleRate(CutAudioMode.AAC,CutAudioRate.KHZ_48,44_100))
        assertEquals(44_100,cutEncoderSampleRate(CutAudioMode.AAC,CutAudioRate.KHZ_44_1,48_000))
        assertEquals(24_000,cutEncoderSampleRate(CutAudioMode.OPUS,CutAudioRate.KHZ_48,44_100))
        assertNull(cutEncoderSampleRate(CutAudioMode.COPY,CutAudioRate.KHZ_44_1,48_000))
        assertNull(cutEncoderSampleRate(CutAudioMode.AAC,CutAudioRate.KHZ_48,null))
    }
}
