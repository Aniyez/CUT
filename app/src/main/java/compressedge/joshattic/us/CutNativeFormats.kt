package compressedge.joshattic.us

import android.media.MediaCodecInfo
import android.media.MediaCodecList

internal enum class CutContainer(val label:String,val ext:String,val mime:String,val codecs:List<CutCodec>){
    MP4("MP4","mp4","video/mp4",listOf(CutCodec.AVC,CutCodec.HEVC,CutCodec.AV1,CutCodec.APV,CutCodec.VP9,CutCodec.H263,CutCodec.MPEG4)),
    WEBM("WebM","webm","video/webm",listOf(CutCodec.VP8,CutCodec.VP9)),
    THREE_GP("3GP","3gp","video/3gpp",listOf(CutCodec.AVC,CutCodec.H263));

    val audioMimes:List<String> get()=when(this){
        MP4->listOf("audio/mp4a-latm","audio/opus")
        WEBM->listOf("audio/opus","audio/vorbis")
        THREE_GP->listOf("audio/mp4a-latm","audio/3gpp","audio/amr-wb")
    }
    fun audioModes()=CutAudioMode.entries.filter{it.encodedMime==null||it.encodedMime in audioMimes}
}

internal fun cutAvailableVideoEncoderMimes():Set<String> = runCatching{
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter{it.isEncoder}.flatMap{info->
        info.supportedTypes.filter{mime->
            mime.startsWith("video/")&&runCatching{
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface in info.getCapabilitiesForType(mime).colorFormats
            }.getOrDefault(false)
        }.map{it.lowercase(java.util.Locale.ROOT)}
    }.toSet()
}.getOrDefault(emptySet())

internal fun CutContainer.supportedCodecs(mimes:Set<String>):List<CutCodec> =
    codecs.filter{it.mime in mimes}.ifEmpty{
        if(this==CutContainer.MP4&&mimes.isEmpty())codecs.filter{it==CutCodec.AVC||it==CutCodec.HEVC}
        else emptyList()
    }

internal fun CutConfig.withContainer(format:CutContainer,available:List<CutCodec>):CutConfig{
    val selected=codec.takeIf{it in available}?:available.firstOrNull()?:return this
    val audio=format.audioModes()
    val audioDefault=if(format==CutContainer.WEBM)CutAudioMode.OPUS else CutAudioMode.AAC
    val chosen=when{
        audioMode !in audio->audioDefault
        container!=format&&format!=CutContainer.MP4&&audioMode==CutAudioMode.COPY->audioDefault
        else->audioMode
    }
    return copy(container=format,codec=selected,codecExplicit=format!=CutContainer.MP4||codecExplicit&&codec==selected,
        audioMode=chosen,resumeAudioMode=resumeAudioMode.takeIf{it in audio}?:audioDefault)
}
