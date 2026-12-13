package compressedge.joshattic.us

import android.media.AudioFormat
import android.media.MediaFormat
import android.media.MediaCodecInfo.CodecProfileLevel

internal fun cutReadAudioInfo(format:MediaFormat,mime:String):CutAudioInfo {
    fun int(key:String)=runCatching{format.getInteger(key)}.getOrNull()?.takeIf{it>0}
    val declared=int("bits-per-sample")?:int("bit-depth")
    val pcmBits=if(mime=="audio/raw")when(int(MediaFormat.KEY_PCM_ENCODING)){
        AudioFormat.ENCODING_PCM_8BIT -> 8
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_32BIT,AudioFormat.ENCODING_PCM_FLOAT -> 32
        else -> null
    }else null
    return CutAudioInfo(mime,int(MediaFormat.KEY_CHANNEL_COUNT),int(MediaFormat.KEY_SAMPLE_RATE),
        (declared?:pcmBits)?.takeIf{it in 8..64},int(MediaFormat.KEY_BIT_RATE))
}

internal fun cutPositiveFormatInt(format:MediaFormat,key:String):Int? =
    runCatching{format.getInteger(key)}.getOrNull()?.takeIf{it>0}

internal fun cutVideoBitDepth(format:MediaFormat,mime:String):Int? {
    val declared=(cutPositiveFormatInt(format,"bit-depth")?:cutPositiveFormatInt(format,"bits-per-sample"))
        ?.takeIf{it in setOf(8,9,10,12,14,16)}
    val profile=cutPositiveFormatInt(format,MediaFormat.KEY_PROFILE)
    return declared ?: when {
        mime=="video/hevc"&&profile in setOf(CodecProfileLevel.HEVCProfileMain10,
            CodecProfileLevel.HEVCProfileMain10HDR10,CodecProfileLevel.HEVCProfileMain10HDR10Plus)->10
        // PQ/HLG alone and generic profile labels do not establish bit depth.
        else->null
    }
}
internal fun cutColorStandard(value:Int?):String?=when(value){
    MediaFormat.COLOR_STANDARD_BT709->"BT.709"
    MediaFormat.COLOR_STANDARD_BT601_PAL->"BT.601 PAL"
    MediaFormat.COLOR_STANDARD_BT601_NTSC->"BT.601 NTSC"
    MediaFormat.COLOR_STANDARD_BT2020->"BT.2020"
    else->null
}
internal fun cutColorTransfer(value:Int?):String?=when(value){
    MediaFormat.COLOR_TRANSFER_LINEAR->"Linear"
    MediaFormat.COLOR_TRANSFER_SDR_VIDEO->"SDR"
    MediaFormat.COLOR_TRANSFER_ST2084->"PQ（ST 2084）"
    MediaFormat.COLOR_TRANSFER_HLG->"HLG"
    else->null
}
internal fun cutColorRange(value:Int?):String?=when(value){
    MediaFormat.COLOR_RANGE_FULL->"Full"
    MediaFormat.COLOR_RANGE_LIMITED->"Limited"
    else->null
}
