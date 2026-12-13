package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test

class CutNativeFormatsTest{
    @Test fun containersExposeOnlyCompatibleInstalledEncoders(){
        val device=setOf(CutCodec.AVC.mime,CutCodec.HEVC.mime,CutCodec.VP8.mime,CutCodec.VP9.mime,CutCodec.AV1.mime,CutCodec.H263.mime,CutCodec.APV.mime)
        assertEquals(listOf(CutCodec.AVC,CutCodec.HEVC,CutCodec.AV1,CutCodec.APV,CutCodec.VP9,CutCodec.H263),CutContainer.MP4.supportedCodecs(device))
        assertEquals(listOf(CutCodec.VP8,CutCodec.VP9),CutContainer.WEBM.supportedCodecs(device))
        assertEquals(listOf(CutCodec.AVC,CutCodec.H263),CutContainer.THREE_GP.supportedCodecs(device))
        assertTrue(CutContainer.WEBM.supportedCodecs(setOf(CutCodec.AVC.mime)).isEmpty())
    }
    @Test fun formatSwitchSelectsValidCodecAndAudio(){
        val c=CutConfig().withContainer(CutContainer.WEBM,listOf(CutCodec.VP8))
        assertEquals(CutCodec.VP8,c.codec)
        assertEquals(CutAudioMode.OPUS,c.audioMode)
        assertTrue(c.codecExplicit)
        assertFalse(CutAudioMode.AAC in CutContainer.WEBM.audioModes())
        assertEquals(CutAudioMode.AAC,c.withContainer(CutContainer.THREE_GP,listOf(CutCodec.H263)).audioMode)
        assertEquals("clip_1.webm",CutOutputName.available("clip",listOf("clip.webm"),"webm"))
        assertEquals("clip.mp4",CutOutputName.available("clip",listOf("clip.webm")))
    }
}
